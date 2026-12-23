package io.github.dp3510.core.lifecycle;
// java
import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
// mvn
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.core.ModuleManagerModule;
import io.github.dp3510.core.core.ModuleRegistryEntry;
import io.github.dp3510.core.interfaces.lifecycle.LxStoppableInt;
import io.github.dp3510.core.interfaces.lifecycle.TeardownOwnership;
import io.github.dp3510.core.interfaces.performance.LxPerfModuleInt;
import io.github.dp3510.core.interfaces.performance.LxPerformanceMonitorInt;
import io.github.dp3510.core.lifecycle.models.TeardownCandidate;
import io.github.dp3510.core.tools.debugging.CoreOperationEvent;
import io.github.dp3510.core.tools.debugging.CoreOperationEventEmitter;
import io.github.dp3510.core.tools.debugging.CoreOperationKind;
import io.github.dp3510.core.tools.debugging.FileLoggingControllerModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// Registry-driven shutdown teardown walk (lifecycle-hardening b-02).
// Package-private helper owned by the "teardown-walk" step of
// ShutdownControllerModule.executeShutdownSequence — chosen over
// private statics on ShutdownControllerModule so the controller stays
// readable and the walk algorithm is independently testable in this
// package.
//
// ALGORITHM: snapshot → classify → order → invoke.
//   1. ModuleManager.peekModuleRegistry() — quiet NON-building fetch;
//      an absent registry means the walk is a no-op success (never
//      lazily construct ModuleManagerModule during JVM exit).
//   2. registry.snapshotModules() — immutable, bounded O(registry
//      size); reads stay live under the a-04 freeze (deny-mutation-
//      only), and stop() is invoked OUTSIDE every registry monitor.
//   3. TeardownCandidate.of(...) classifies each entry; non-stoppable
//      modules produce no candidate, EXTERNAL is audit-only.
//   4. Order: APP candidates FIRST, then CORE_INFRA — consumers release
//      their holds on core infrastructure (progress sessions, tokens,
//      senders) while it is still alive. Within one class:
//      teardownOrder() ascending, then registrationSeq DESCENDING
//      (LIFO — last registered stops first, mirroring construction).
//      List.sort is stable; the comparator is a total order on the
//      candidate fields so stability is not load-bearing.
//   5. stop() per candidate with per-module failure isolation — one
//      module's failure never aborts the walk.
//
// IDENTITY: one module registered under both a typed class and a keyed
// name (fixed-root pairs) produces two snapshot rows — candidates are
// deduplicated by INSTANCE (IdentityHashMap) so stop() runs exactly
// once per shutdown; on a duplicate the row with the LATER
// registrationSeq wins the ordering slot.
//
// EXPLICIT-STEP EXCLUSIONS (documented b-02 decision): modules whose
// stop() is owned by a dedicated later step of
// executeShutdownSequence are never walk candidates —
//   - ShutdownControllerModule itself (self: stop() IS the sequence —
//     explicit self-exclusion regardless of registration shape),
//   - FileLoggingControllerModule (explicit last-teardown step: it
//     must outlive every other teardown so their final log lines
//     flush; b-02 chose explicit-step ownership ONLY — it does NOT
//     become a walk candidate even though it implements
//     LxStoppableInt),
//   - LxPerformanceMonitorInt / LxPerfModuleInt (explicit steps: the
//     perf pipeline must stay alive THROUGH the walk and the freeze
//     slot so teardown logging and perf recording still flow — the
//     ordering rationale of the pinned sequence).
// Perf ENGINES (e.g. MemoryManagerModule) are NOT excluded: the walk
// may stop() them and perfModule.stop() may stop() them again — that
// is exactly why the b-01 idempotent-stop contract is mandatory.
//
// FREEZE CONTRACT: teardown stop() implementations MUST NOT perform
// module-registry mutations (a-04 terminateMutations would deny them
// anyway); reads are always permitted. Declared policy per the b-02
// registry-mutation audit table.
//
// FAILURE SEMANTICS: a walk-level escape (snapshot throwing) maps to
// one emitShutdownResult + failed step; per-candidate failures set
// the failed flag without aborting. A candidate returning a WARNING
// result is non-fatal via isFailedStep. A candidate throwing Error
// propagates to runShutdown's catch — same contract as the pre-walk
// inline steps.
//
// IMPLEMENTOR AUDIT (for b-08 docs): which core modules opted into
// LxTeardownInt/LxStoppableInt teardown participation is tracked by
// the b-03 step — as of b-02 NO core module implements LxTeardownInt
// yet, so every stoppable module is classified CORE_INFRA order 0 via
// the TeardownCandidate undeclared-ownership default until b-03 lands
// its per-module ownership/order hints.
final class TeardownWalkModule {

    // VARIABLES
    // pinned cross-class + intra-class order; see class header
    private static final Comparator<TeardownCandidate> WALK_ORDER = new Comparator<TeardownCandidate>() {
        @Override
        public int compare(
            TeardownCandidate first,
            TeardownCandidate second
        ) {
            int phase = Integer.compare(ownershipPhase(first.getOwnership()), ownershipPhase(second.getOwnership()));
            if (phase != 0)
                return phase;

            int order = Integer.compare(first.getTeardownOrder(), second.getTeardownOrder());
            if (order != 0)
                return order;

            // LIFO within equal hints: last registered stops first
            return Long.compare(second.getRegistrationSeq(), first.getRegistrationSeq());
        }
    };

    // CONSTRUCTORS
    private TeardownWalkModule(

    ) {
    }

    // WALK
    // returns true when the walk itself or any candidate stop()
    // contributed a failure — the caller folds it into stepsFailed
    // exactly like every other shutdown step
    static boolean run() {
        ModuleManagerModule registry = ModuleManager.peekModuleRegistry();

        if (registry == null)
            return false;

        List<ModuleRegistryEntry> entries;

        try {
            entries = registry.snapshotModules();
        }
        catch (Exception e) {
            ShutdownControllerModule.emitShutdownResult(false, LogStatus.EXCEPTION, "Exception while snapshotting the module registry for the teardown walk.", null, e, "shutdown-step", "teardown-walk-snapshot");
            return true;
        }

        if (entries == null || entries.isEmpty())
            return false;

        // classify → dedupe by instance → collect; EXTERNAL and
        // explicit-step-owned modules never reach the invoke loop
        Map<Object, TeardownCandidate> candidatesByInstance = new IdentityHashMap<Object, TeardownCandidate>();
        int externalCount = 0;
        int explicitStepOwnedCount = 0;

        for (ModuleRegistryEntry entry : entries) {
            if (entry == null || entry.getModule() == null)
                continue;

            Object module = entry.getModule();

            // explicit-step-owned modules are skipped BEFORE
            // classification: they are deliberately not teardown
            // candidates, so they must not trigger the undeclared-
            // ownership WARNING audit either
            if (isExplicitStepOwned(module)) {
                explicitStepOwnedCount++;
                continue;
            }

            TeardownCandidate candidate = TeardownCandidate.of(module, entry.getRegistryKey(), entry.getType(), entry.getRegistrationSeq());

            if (candidate == null)
                continue;

            if (candidate.getOwnership() == TeardownOwnership.EXTERNAL) {
                externalCount++;
                emitAuditEvent(candidate, "external-ownership", "Teardown walk skips module [" + auditSubject(candidate) + "] — EXTERNAL ownership is never invoked.");
                continue;
            }

            TeardownCandidate previous = candidatesByInstance.get(module);
            if (previous == null || candidate.getRegistrationSeq() > previous.getRegistrationSeq())
                candidatesByInstance.put(module, candidate);
        }

        List<TeardownCandidate> candidates = new ArrayList<TeardownCandidate>(candidatesByInstance.values());
        candidates.sort(WALK_ORDER);

        int invoked = 0;
        int failures = 0;

        for (TeardownCandidate candidate : candidates) {
            invoked++;

            // audit BEFORE invoking so a throwing stop() still leaves a
            // trail; one event per candidate, no unconditional INFO line
            // per module beyond this structured event
            emitAuditEvent(candidate, candidate.getOwnership().name(), "Teardown walk stopping module [" + auditSubject(candidate) + "] (ownership [" + candidate.getOwnership() + "], order [" + candidate.getTeardownOrder() + "]).");

            ProcessingResult<Boolean> stopResult;

            try {
                stopResult = ((LxStoppableInt) candidate.getModule()).stop();
            }
            catch (Exception e) {
                failures++;
                ShutdownControllerModule.emitShutdownResult(false, LogStatus.EXCEPTION, "Exception while stopping module [" + auditSubject(candidate) + "] during the teardown walk.", null, e, auditSubject(candidate), candidate.getOwnership().name());
                continue;
            }

            if (ShutdownControllerModule.isFailedStep(stopResult)) {
                failures++;
                emitFailedStopResult(candidate, stopResult);
            }
        }

        // one summary line — per-module detail lives in the structured
        // events above, never in unconditional per-module log lines
        ProcessingResult.success(LogStatus.INFO, "Teardown walk completed; invoked [" + invoked + "] modules, [" + failures + "] failures" + (externalCount > 0 ? ", [" + externalCount + "] external skipped" : "") + (explicitStepOwnedCount > 0 ? ", [" + explicitStepOwnedCount + "] explicit-step owned skipped" : "") + ".");

        return failures > 0;
    }

    // INTERNAL
    // APP consumers stop before CORE_INFRA providers; EXTERNAL never
    // reaches the sort (filtered at classification) and maps to the
    // CORE_INFRA phase defensively
    private static int ownershipPhase(
        TeardownOwnership ownership
    ) {
        return ownership == TeardownOwnership.APP ? 0 : 1;
    }

    // modules whose stop() is owned by a dedicated later step of
    // executeShutdownSequence — see the class header for the rationale
    // of each exclusion; keep this list in sync with buildShutdownSteps()
    private static boolean isExplicitStepOwned(
        Object module
    ) {
        return module instanceof ShutdownControllerModule
            || module instanceof FileLoggingControllerModule
            || module instanceof LxPerformanceMonitorInt
            || module instanceof LxPerfModuleInt;
    }

    // the registry key is the preferred audit subject; a keyed-only
    // defensive null falls back to the module class name so the event
    // subject is never null
    private static String auditSubject(
        TeardownCandidate candidate
    ) {
        String key = candidate.getRegistryKey();
        if (key != null)
            return key;

        Object module = candidate.getModule();
        return module != null ? module.getClass().getName() : "unknown";
    }

    // one structured SHUTDOWN_STEP event per audit point — emitted
    // through the same CoreOperationEventEmitter pipeline as every
    // other shutdown outcome; the returned quiet result is discarded
    // because the walk reports through its own summary/failure path
    private static void emitAuditEvent(
        TeardownCandidate candidate,
        String detail,
        String message
    ) {
        CoreOperationEventEmitter.emit(
            true,
            LogStatus.INFO,
            message,
            null,
            null,
            new CoreOperationEvent(CoreOperationKind.SHUTDOWN_STEP, auditSubject(candidate), detail, true, LogStatus.INFO)
        );
    }

    // a candidate stop() that returned a non-WARNING failure result:
    // fold the result's own severity/message into the emitShutdownResult
    // pattern so the failure carries the module's reported status
    private static void emitFailedStopResult(
        TeardownCandidate candidate,
        ProcessingResult<Boolean> stopResult
    ) {
        LogStatus status = stopResult != null ? stopResult.getLogStatus() : null;
        if (status == null)
            status = LogStatus.ERROR;

        String message = stopResult != null ? stopResult.getMessage() : null;
        if (message == null)
            message = "The teardown walk stop of module [" + auditSubject(candidate) + "] failed.";

        ShutdownControllerModule.emitShutdownResult(false, status, message, null, null, auditSubject(candidate), candidate.getOwnership().name());
    }
}
