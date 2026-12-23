package io.github.dp3510.core.core;
// java
import java.net.http.HttpClient;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
// mvn
// own
import io.github.dp3510.core.interfaces.environment.LxSecretStoreInt;
import io.github.dp3510.core.interfaces.lifecycle.LxExecutableInt;
import io.github.dp3510.core.interfaces.registry.LxRegistryInt;
import io.github.dp3510.core.interfaces.registry.LxRegistryManagerInt;
import io.github.dp3510.core.interfaces.registry.RegistryBootstrapPhase;
import io.github.dp3510.core.registry.RegistryModule;
import io.github.dp3510.core.registry.RegistryMutationBatch;
import io.github.dp3510.core.tools.debugging.CoreOperationEvent;
import io.github.dp3510.core.tools.debugging.CoreOperationEventEmitter;
import io.github.dp3510.core.tools.debugging.CoreOperationKind;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

/**
 * Bootstrap transaction owner (lifecycle-hardening a-03): makes
 * {@link CoreStarterModule#processing} a transaction — a single-flight
 * claim, an ordered undo list, and pre-bootstrap snapshots of every
 * module-domain store, the secret-key set, the shared
 * {@code HttpClient} refs and the registry-window state.
 *
 * <p><b>Claim discipline.</b> {@link #begin()} runs a dedicated-monitor
 * check-and-set on {@link #BOOTSTRAP_IN_PROGRESS} (the SHUTDOWN_LOCK
 * pattern of {@code ShutdownControllerModule}): the monitor is held
 * only for the flag flip, never across snapshot capture or rollback, and
 * no {@link ProcessingResult} is constructed inside it (T-0002). A
 * concurrent {@code processing()} call is rejected with a WARNING result
 * — the in-flight bootstrap owns the lifecycle, so the loser must NOT
 * mark FAILED. Sequential re-runs after {@link #commit()}/
 * {@link #rollback(...)} release the claim are allowed; the idempotent
 * bootstrap pieces tolerate them.
 *
 * <p><b>Ordering invariants.</b> Rollback runs BEFORE the caller marks
 * the lifecycle FAILED: the a-02 {@code CoreLifecycleMutationGateModule}
 * denies module-domain mutations under FAILED/SHUTTING_DOWN/TERMINATED,
 * so every undo step executes while the state is still
 * NOT_STARTED/BASIC_STARTED. Compensations run in REVERSE record order;
 * the module-store snapshot restore is recorded FIRST inside
 * {@link #begin()} so it runs LAST — after every explicit side-effect
 * stop — because its diff must observe the final registry state.
 *
 * <p><b>Snapshot bound.</b> Snapshots cover the three module-domain
 * stores (typed + keyed entries, payload REFERENCES — restoring the
 * reference is correct, entries are live objects), the secret store's
 * KEY SET only (never values — {@code char[]} secret material must not
 * be duplicated into a rollback structure; pre-existing keys overwritten
 * during bootstrap are NOT restored, a documented bound), the three
 * {@code HttpClient} refs on the seeded {@code HttpClientModules}
 * instance, and nothing else. Size is O(seeded modules + builders) — a
 * small constant of live state, NOT O(history); this is not a window
 * scan.
 *
 * <p><b>Registry window close (F4 phase guard).</b> The window-close
 * compensation is armed by {@link CoreStarterModule} only after
 * {@code RegistryBootstrapModule.processing()} succeeds, and its
 * execution reads {@code manager.getBootstrapPhase()} first:
 * COMPLETED or TERMINATED means the window is already closed (a repeated
 * run, or the a-04 shutdown freeze) and is recorded as a success note —
 * post-a-04 {@code completeBootstrap()} rejects non-IN_PROGRESS phases,
 * so calling it there would be a spurious rollback failure. Only
 * IN_PROGRESS attempts the close through
 * {@code RegistryBootstrapModule.completeBootstrap()}; on failure it
 * falls back to {@code rootRegistry.requestLock()} +
 * {@code manager.completeBootstrap()} individually, and if BOTH fail the
 * step lands in the report as a rollback failure — the window stays open
 * and the FAILED lifecycle gate plus a-04/a-05 are the backstops, so
 * this step is REQUIRED, not best-effort.
 *
 * <p><b>Shutdown race (C-9 — pinned, not a bug).</b> A shutdown may begin
 * while bootstrap runs. Under SHUTTING_DOWN the a-02 gate denies the
 * store-restore and module-removal compensations: each denial is
 * captured into {@link BootstrapRollbackReport} as a WARNING
 * {@code CompensationFailure} — NO gate bypass, NO privileged channel,
 * NO retry loop. The caller's
 * {@code setCoreLifecycleStatus(FAILED, ...)} is then rejected by the
 * transition table (only SHUTTING_DOWN -> TERMINATED is permitted), so
 * the lifecycle correctly stays on the shutdown trajectory while the
 * bootstrap failure result is still returned to its caller.
 *
 * @since 2.0.0
 */
public final class BootstrapTransactionModule {

    // VARIABLES
    private static final Object BOOTSTRAP_LOCK = new Object();
    private static boolean BOOTSTRAP_IN_PROGRESS = false;

    private static final String STORE_RESTORE_STEP = "module-store-snapshot-restore";
    private static final String SECRET_RESTORE_STEP = "secret-key-diff";
    private static final String HTTP_CLIENT_RESTORE_STEP = "http-client-modules";

    private final List<NamedCompensation> COMPENSATIONS;
    private final List<StoreSnapshot> STORE_SNAPSHOTS;
    private final Set<String> SECRET_KEY_SNAPSHOT;
    private final ModuleManagerModule.HttpClientModules HTTP_CLIENT_MODULES;
    private final HttpClient SNAPSHOT_CUSTOM_HTTP_CLIENT;
    private final HttpClient SNAPSHOT_DEFAULT_HTTP_CLIENT;
    private final HttpClient SNAPSHOT_TRUST_EVERY_ONE_HTTP_CLIENT;
    private boolean FINISHED;

    // CONSTRUCTORS
    private BootstrapTransactionModule(
        List<StoreSnapshot> storeSnapshots,
        Set<String> secretKeySnapshot,
        ModuleManagerModule.HttpClientModules httpClientModules,
        HttpClient customHttpClient,
        HttpClient defaultHttpClient,
        HttpClient trustEveryOneHttpClient
    ) {
        this.COMPENSATIONS = new ArrayList<>();
        this.STORE_SNAPSHOTS = storeSnapshots;
        this.SECRET_KEY_SNAPSHOT = secretKeySnapshot;
        this.HTTP_CLIENT_MODULES = httpClientModules;
        this.SNAPSHOT_CUSTOM_HTTP_CLIENT = customHttpClient;
        this.SNAPSHOT_DEFAULT_HTTP_CLIENT = defaultHttpClient;
        this.SNAPSHOT_TRUST_EVERY_ONE_HTTP_CLIENT = trustEveryOneHttpClient;
        this.FINISHED = false;
    }

    // BOOTSTRAP CLAIM
    // single-flight check-and-set: the monitor covers ONLY the flag
    // flip; snapshot capture and every rollback step run outside it.
    // Rejection returns a WARNING result — the caller emits it and must
    // NOT mark the lifecycle FAILED (the in-flight bootstrap owns it)
    public static ProcessingResult<BootstrapTransactionModule> begin() {
        // the monitor covers ONLY the flag flip — no ProcessingResult is
        // constructed inside it (T-0002); the rejection result is built
        // after the block so logging/emission never runs under the lock
        boolean claimAcquired = false;

        synchronized (BOOTSTRAP_LOCK) {
            if (!BOOTSTRAP_IN_PROGRESS) {
                BOOTSTRAP_IN_PROGRESS = true;
                claimAcquired = true;
            }
        }

        if (!claimAcquired)
            return ProcessingResult.errorWithoutOutput(LogStatus.WARNING, "Core bootstrap was rejected because a core bootstrap is already in progress.");

        try {
            ModuleManagerModule moduleRegistry = (ModuleManagerModule) ModuleManager.getModuleRegistry();

            List<StoreSnapshot> storeSnapshots = new ArrayList<>(3);
            storeSnapshots.add(StoreSnapshot.capture(moduleRegistry.getRegistryStore(), Set.of(ModuleManagerModule.REGISTRY_MANAGER_KEY)));
            storeSnapshots.add(StoreSnapshot.capture(moduleRegistry.getBuilderRegistry().getRegistryStore(), Set.of()));
            storeSnapshots.add(StoreSnapshot.capture(moduleRegistry.getModuleFactoryRegistry().getRegistryStore(), Set.of()));

            Set<String> secretKeySnapshot = new LinkedHashSet<>();
            LxSecretStoreInt secretManager = ModuleManager.getSecretManager();
            if (secretManager != null && secretManager.keySet() != null)
                secretKeySnapshot.addAll(secretManager.keySet());

            ModuleManagerModule.HttpClientModules httpClientModules = ModuleManager.getModule(ModuleManagerModule.HttpClientModules.class);
            HttpClient customHttpClient = httpClientModules != null ? httpClientModules.getCustomHttpClient() : null;
            HttpClient defaultHttpClient = httpClientModules != null ? httpClientModules.getDefaultHttpClient() : null;
            HttpClient trustEveryOneHttpClient = httpClientModules != null ? httpClientModules.getTrustEveryOneHttpClient() : null;

            BootstrapTransactionModule transaction = new BootstrapTransactionModule(
                storeSnapshots,
                secretKeySnapshot,
                httpClientModules,
                customHttpClient,
                defaultHttpClient,
                trustEveryOneHttpClient
            );

            // the store snapshot restore is recorded FIRST so reverse-order
            // execution runs it LAST — after every explicit side-effect
            // compensation — because its diff must observe the final
            // registry state (spec section design, EXECUTION ORDER)
            transaction.recordCompensation(STORE_RESTORE_STEP, transaction::restoreModuleStores);

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The core bootstrap transaction was opened.", transaction);
        }
        catch (Throwable t) {
            // never leak the claim on an escaped failure during capture
            synchronized (BOOTSTRAP_LOCK) {
                BOOTSTRAP_IN_PROGRESS = false;
            }

            return ProcessingResult.errorWithoutOutput(LogStatus.EXCEPTION, "Cannot open the core bootstrap transaction.", t);
        }
    }

    // COMPENSATION REGISTRATION
    // each bootstrap step records the undo for the side effects it
    // started OUTSIDE the three module stores (threads, controllers,
    // secrets, HttpClient refs, the registry window); store-entry
    // mutations are already covered by the snapshot restore recorded in
    // begin(). Recording after FINISHED is a silent no-op
    public void recordCompensation(
        String stepName,
        LxExecutableInt compensation
    ) {
        try {
            if (this.FINISHED || compensation == null)
                return;

            this.COMPENSATIONS.add(new NamedCompensation(stepName, compensation));
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while recording the bootstrap compensation [" + stepName + "].", e);
        }
    }

    // COMMIT / ABORT
    // both success exits (full STARTED and the !CORE_AUTO_START early
    // return) commit: the undo list and snapshots are discarded and the
    // single-flight claim is released for a later sequential run
    public void commit() {
        synchronized (BOOTSTRAP_LOCK) {
            if (this.FINISHED)
                return;

            this.FINISHED = true;
            this.COMPENSATIONS.clear();
            this.STORE_SNAPSHOTS.clear();
            BOOTSTRAP_IN_PROGRESS = false;
        }
    }

    // abort releases the claim WITHOUT running rollback — the unused
    // safety path for callers that must unwind the claim only
    public void abort() {
        synchronized (BOOTSTRAP_LOCK) {
            if (this.FINISHED)
                return;

            this.FINISHED = true;
            this.COMPENSATIONS.clear();
            this.STORE_SNAPSHOTS.clear();
            BOOTSTRAP_IN_PROGRESS = false;
        }
    }

    // ROLLBACK
    // runs every recorded compensation in REVERSE record order with
    // per-step isolation (a failed compensation is logged and recorded,
    // never aborts the rest — the executeShutdownSequence discipline),
    // then the built-in restores: secret-key diff and HttpClient refs.
    // The claim is ALWAYS released, even on an escaped Throwable — a
    // leaked BOOTSTRAP_IN_PROGRESS would wedge every later bootstrap.
    // Never throws: every failure lands in the returned report
    public BootstrapRollbackReport rollback(
        String failedStep,
        ProcessingResult<?> originalFailure
    ) {
        return rollback(failedStep, originalFailure, null);
    }

    public BootstrapRollbackReport rollback(
        String failedStep,
        ProcessingResult<?> originalFailure,
        Throwable cause
    ) {
        // a committed/aborted transaction has no undo state — a stray
        // rollback call is a no-op report, never a second undo pass
        // (commit() already discarded the compensations and snapshots)
        if (this.FINISHED) {
            String finishedOriginalMessage = originalFailure != null ? originalFailure.getMessage() : (cause != null ? cause.getMessage() : null);
            LogStatus finishedOriginalStatus = originalFailure != null && originalFailure.getLogStatus() != null
                ? originalFailure.getLogStatus()
                : (cause != null ? LogStatus.EXCEPTION : LogStatus.ERROR);

            return new BootstrapRollbackReport(
                failedStep,
                finishedOriginalMessage,
                finishedOriginalStatus,
                originalFailure != null ? originalFailure.getStackTrace() : null,
                new ArrayList<>(),
                new ArrayList<>(),
                0,
                0
            );
        }

        List<BootstrapRollbackReport.CompensationFailure> failures = new ArrayList<>();
        List<String> notes = new ArrayList<>();
        int runCount = 0;
        int failedCount = 0;

        try {
            // 1 — recorded compensations, reverse record order; the
            // store snapshot restore (recorded first) therefore runs
            // last among them, after every side-effect stop
            for (int i = this.COMPENSATIONS.size() - 1; i >= 0; i--) {
                NamedCompensation compensation = this.COMPENSATIONS.get(i);
                runCount++;

                try {
                    ProcessingResult<Boolean> compensationResult = compensation.COMPENSATION.execute();

                    if (compensationResult == null || !Boolean.TRUE.equals(compensationResult.getSuccess())) {
                        failedCount++;
                        failures.add(new BootstrapRollbackReport.CompensationFailure(
                            compensation.STEP_NAME,
                            compensationResult != null && compensationResult.getMessage() != null
                                ? compensationResult.getMessage()
                                : "The compensation returned no result.",
                            compensationResult != null && compensationResult.getLogStatus() != null
                                ? compensationResult.getLogStatus()
                                : LogStatus.ERROR
                        ));
                        ProcessingResult.error(LogStatus.WARNING, "The bootstrap rollback compensation [" + compensation.STEP_NAME + "] failed" + (compensationResult != null && compensationResult.getMessage() != null ? ": " + compensationResult.getMessage() : "."));
                    }
                    else if (compensationResult.getMessage() != null) {
                        // success notes are the spec'd observability —
                        // the F4 "window already COMPLETED/TERMINATED"
                        // already-closed cases land here so the report
                        // records WHY no close was attempted
                        notes.add("[" + compensation.STEP_NAME + "] " + compensationResult.getMessage());
                    }
                }
                catch (Throwable t) {
                    failedCount++;
                    failures.add(new BootstrapRollbackReport.CompensationFailure(compensation.STEP_NAME, t.getMessage(), LogStatus.EXCEPTION));
                    ProcessingResult.error(LogStatus.EXCEPTION, "Exception while running the bootstrap rollback compensation [" + compensation.STEP_NAME + "].", t);
                }
            }

            // 2 — secret store: remove every key present now but absent
            // from the snapshot key set (key NAMES only — values are
            // char[] secret material and are never touched here)
            runCount++;
            ProcessingResult<Boolean> secretRestoreResult = restoreSecretKeys();
            collectStepResult(SECRET_RESTORE_STEP, secretRestoreResult, failures);
            if (secretRestoreResult == null || !Boolean.TRUE.equals(secretRestoreResult.getSuccess()))
                failedCount++;
            else if (secretRestoreResult.getMessage() != null)
                notes.add("[" + SECRET_RESTORE_STEP + "] " + secretRestoreResult.getMessage());

            // 3 — restore the three shared HttpClient refs on the
            // snapshotted HttpClientModules instance (quiet field
            // restore — no facade events during rollback)
            runCount++;
            ProcessingResult<Boolean> httpClientRestoreResult = restoreHttpClients();
            collectStepResult(HTTP_CLIENT_RESTORE_STEP, httpClientRestoreResult, failures);
            if (httpClientRestoreResult == null || !Boolean.TRUE.equals(httpClientRestoreResult.getSuccess()))
                failedCount++;
            else if (httpClientRestoreResult.getMessage() != null)
                notes.add("[" + HTTP_CLIENT_RESTORE_STEP + "] " + httpClientRestoreResult.getMessage());
        }
        finally {
            // the claim is released on EVERY exit — success, failure or
            // an escaped Throwable — so a later sequential bootstrap is
            // never wedged by a leaked flag
            synchronized (BOOTSTRAP_LOCK) {
                this.FINISHED = true;
                this.COMPENSATIONS.clear();
                this.STORE_SNAPSHOTS.clear();
                BOOTSTRAP_IN_PROGRESS = false;
            }
        }

        String originalMessage = originalFailure != null ? originalFailure.getMessage() : (cause != null ? cause.getMessage() : null);
        LogStatus originalStatus = originalFailure != null && originalFailure.getLogStatus() != null
            ? originalFailure.getLogStatus()
            : (cause != null ? LogStatus.EXCEPTION : LogStatus.ERROR);
        String originalStackTrace = originalFailure != null ? originalFailure.getStackTrace() : null;

        BootstrapRollbackReport report = new BootstrapRollbackReport(
            failedStep,
            originalMessage,
            originalStatus,
            originalStackTrace,
            failures,
            notes,
            runCount,
            failedCount
        );

        // emitted once per rollback (spec: CoreOperationKind
        // .BOOTSTRAP_ROLLBACK); subject = failed step, detail = report
        // summary + the preserved original stack-trace text — never
        // secret material. Emission failure must not mask the report
        try {
            String detail = report.summary()
                + (originalStackTrace != null ? " | original stack trace: " + originalStackTrace : "");

            CoreOperationEventEmitter.emit(
                false,
                LogStatus.WARNING,
                "The core bootstrap rollback for step [" + failedStep + "] completed: " + report.summary(),
                null,
                null,
                new CoreOperationEvent(CoreOperationKind.BOOTSTRAP_ROLLBACK, failedStep, detail, false, LogStatus.WARNING)
            );
        }
        catch (Throwable ignored) {
            // the rollback report is the contract — event emission is best-effort
        }

        return report;
    }

    // REGISTRY WINDOW CLOSE (F4 phase guard — recorded by the caller
    // right after RegistryBootstrapModule.processing() succeeds, so it
    // only exists when THIS bootstrap opened or re-entered the window)
    public ProcessingResult<Boolean> closeRegistryWindow() {
        try {
            LxRegistryManagerInt registryManager = ModuleManager.getRegistryManager();

            if (registryManager == null)
                return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The registry bootstrap window was not opened; there is nothing to close.", true);

            RegistryBootstrapPhase phase = registryManager.getBootstrapPhase();

            // already closed — a repeated starter run, a step that
            // completed the window itself, or the a-04 TERMINATED freeze:
            // success note, NO call (post-a-04 completeBootstrap rejects
            // non-IN_PROGRESS phases and would be a spurious failure)
            if (phase == RegistryBootstrapPhase.COMPLETED || phase == RegistryBootstrapPhase.TERMINATED)
                return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The registry bootstrap window was already closed (phase [" + phase + "]).", true);

            ProcessingResult<RegistryBootstrapPhase> closeResult = new RegistryBootstrapModule().completeBootstrap();
            if (closeResult != null && Boolean.TRUE.equals(closeResult.getSuccess()))
                return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The registry bootstrap window was closed during rollback.", true);

            // fallback: lock the root and flip the phase individually —
            // the composed path failed, so each half is attempted on its
            // own before the step is declared failed
            LxRegistryInt rootRegistry = registryManager.getRootRegistry();
            if (rootRegistry != null) {
                ProcessingResult<?> lockResult = rootRegistry.requestLock();
                if (lockResult == null || !Boolean.TRUE.equals(lockResult.getSuccess()))
                    return ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "The registry bootstrap window could not be closed during rollback because the root registry LOCK failed" + (lockResult != null && lockResult.getMessage() != null ? ": " + lockResult.getMessage() : "."));
            }

            ProcessingResult<RegistryBootstrapPhase> phaseResult = registryManager.completeBootstrap();
            if (phaseResult != null && Boolean.TRUE.equals(phaseResult.getSuccess()))
                return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The registry bootstrap window was closed during rollback through the fallback path.", true);

            return ProcessingResult.errorWithoutOutput(
                LogStatus.ERROR,
                "The registry bootstrap window could not be closed during rollback" + (phaseResult != null && phaseResult.getMessage() != null ? ": " + phaseResult.getMessage() : ".")
            );
        }
        catch (Throwable t) {
            return ProcessingResult.errorWithoutOutput(LogStatus.EXCEPTION, "Exception while closing the registry bootstrap window during rollback.", t);
        }
    }

    // INTERNAL — module-store snapshot restore: per store a snapshot-vs-
    // current diff becomes ONE RegistryMutationBatch applied through
    // mutateUnlocked (atomic all-or-nothing; the stores are non-root
    // UNLOCKED consumer stores so a null token suffices). The diff is
    // computed OUTSIDE MUTATION_LOCK from getRegisteredTypes/Keys reads;
    // bootstrap is single-flight so no legitimate concurrent writer
    // exists and a lost race degrades to the batch's own rejection
    private ProcessingResult<Boolean> restoreModuleStores() {
        try {
            List<String> failedStores = new ArrayList<>();

            for (StoreSnapshot snapshot : this.STORE_SNAPSHOTS) {
                RegistryMutationBatch batch = snapshot.diffBatch();

                if (batch == null)
                    continue;

                ProcessingResult<Boolean> mutationResult = snapshot.STORE.mutateUnlocked(null, batch);

                if (mutationResult == null || !Boolean.TRUE.equals(mutationResult.getSuccess()))
                    failedStores.add(snapshot.STORE.getRegistryId() + (mutationResult != null && mutationResult.getMessage() != null ? ": " + mutationResult.getMessage() : ""));
            }

            if (!failedStores.isEmpty())
                return ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "The module store snapshot restore failed for: " + String.join("; ", failedStores));

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The module store snapshots were restored.", true);
        }
        catch (Throwable t) {
            return ProcessingResult.errorWithoutOutput(LogStatus.EXCEPTION, "Exception while restoring the module store snapshots.", t);
        }
    }

    // INTERNAL — secret-key diff: remove() every key present now but
    // absent from the snapshot; a pre-existing key OVERWRITTEN during
    // bootstrap is NOT restored (documented bound — values are char[]
    // secret material that must not be duplicated into a rollback
    // structure; env/remote loaders only add coordinates in practice)
    private ProcessingResult<Boolean> restoreSecretKeys() {
        try {
            LxSecretStoreInt secretManager = ModuleManager.getSecretManager();

            if (secretManager == null)
                return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The secret store is not registered; there are no bootstrap-added secret keys to remove.", true);

            List<String> failedKeys = new ArrayList<>();
            int removedCount = 0;

            for (String key : secretManager.keySet()) {
                if (this.SECRET_KEY_SNAPSHOT.contains(key))
                    continue;

                ProcessingResult<Boolean> removeResult = secretManager.remove(key);
                if (removeResult != null && Boolean.TRUE.equals(removeResult.getSuccess())) {
                    removedCount++;
                }
                else {
                    failedKeys.add(key);
                }
            }

            if (!failedKeys.isEmpty())
                return ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "The secret-key rollback could not remove [" + failedKeys.size() + "] bootstrap-added key(s): " + String.join(", ", failedKeys));

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The secret store was restored; [" + removedCount + "] bootstrap-added key(s) removed.", true);
        }
        catch (Throwable t) {
            return ProcessingResult.errorWithoutOutput(LogStatus.EXCEPTION, "Exception while restoring the secret-key snapshot.", t);
        }
    }

    // INTERNAL — HttpClient refs: written back onto the SNAPSHOTTED
    // HttpClientModules instance through its own quiet setters, so the
    // restore is correct whether the bootstrap mutated the seeded
    // instance's fields or replaced the typed entry (the store restore
    // already returned the snapshot instance to the registry).
    //
    // okhttp-http-clients s7 (s6 follow-up — dead-restore/leak fix):
    // placeHttpClient() shuts down EVERY displaced client during the
    // bootstrap rebuild, so a snapshot client that was displaced by
    // buildHttpClientsWithResult() is already terminated by rollback
    // time — writing it back would install a corpse that rejects every
    // send. A terminated snapshot is therefore SKIPPED and the slot
    // keeps its current (bootstrap-built, still live) client: strictly
    // better than a dead ref, and not a leak because the slot still owns
    // the client.
    //
    // Symmetrically, the quiet setters discard a displaced ref WITHOUT
    // shutdown, so any client the restore itself displaces — a
    // bootstrap-built client or a foreign fixture swapped in mid-
    // bootstrap — is shut down here; otherwise every failed bootstrap
    // would leak the OkHttp executor, dispatcher queue and connection
    // pool of the client it built.
    private ProcessingResult<Boolean> restoreHttpClients() {
        try {
            if (this.HTTP_CLIENT_MODULES == null)
                return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The HttpClientModules holder was not registered at bootstrap begin; there are no client refs to restore.", true);

            HttpClient currentCustom = this.HTTP_CLIENT_MODULES.getCustomHttpClient();
            HttpClient restoredCustom = resolveRestoredHttpClient(currentCustom, this.SNAPSHOT_CUSTOM_HTTP_CLIENT);
            if (restoredCustom != currentCustom) {
                this.HTTP_CLIENT_MODULES.setCustomHttpClient(restoredCustom);
                shutdownDisplacedHttpClient(currentCustom);
            }

            HttpClient currentDefault = this.HTTP_CLIENT_MODULES.getDefaultHttpClient();
            HttpClient restoredDefault = resolveRestoredHttpClient(currentDefault, this.SNAPSHOT_DEFAULT_HTTP_CLIENT);
            if (restoredDefault != currentDefault) {
                this.HTTP_CLIENT_MODULES.setDefaultHttpClient(restoredDefault);
                shutdownDisplacedHttpClient(currentDefault);
            }

            HttpClient currentTrustEveryOne = this.HTTP_CLIENT_MODULES.getTrustEveryOneHttpClient();
            HttpClient restoredTrustEveryOne = resolveRestoredHttpClient(currentTrustEveryOne, this.SNAPSHOT_TRUST_EVERY_ONE_HTTP_CLIENT);
            if (restoredTrustEveryOne != currentTrustEveryOne) {
                this.HTTP_CLIENT_MODULES.setTrustEveryOneHttpClient(restoredTrustEveryOne);
                shutdownDisplacedHttpClient(currentTrustEveryOne);
            }

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The shared HttpClient references were restored.", true);
        }
        catch (Throwable t) {
            return ProcessingResult.errorWithoutOutput(LogStatus.EXCEPTION, "Exception while restoring the shared HttpClient references.", t);
        }
    }

    // per-slot restore decision: a TERMINATED snapshot is a dead restore —
    // keep the currently held (live) client instead; a live or absent
    // snapshot is written back verbatim (null clears the slot)
    private static HttpClient resolveRestoredHttpClient(
        HttpClient current,
        HttpClient snapshot
    ) {
        if (snapshot != null && isTerminated(snapshot))
            return current;

        return snapshot;
    }

    // an HttpClient that cannot report termination is treated as LIVE —
    // preserving the snapshot-restore contract is safer than skipping a
    // restore on a reporting failure
    private static boolean isTerminated(
        HttpClient httpClient
    ) {
        try {
            return httpClient.isTerminated();
        }
        catch (Throwable t) {
            return false;
        }
    }

    // shutdownNow — NOT shutdown() — matches the placeHttpClient rebuild
    // semantics: rollback is an abort context where graceful drain could
    // wedge on a hung exchange, and the displaced client is unreachable
    // once the quiet setter returns. A shutdown failure is WARNING-only —
    // it must never fail the rollback
    private static void shutdownDisplacedHttpClient(
        HttpClient httpClient
    ) {
        if (httpClient == null)
            return;

        try {
            httpClient.shutdownNow();
        }
        catch (Throwable t) {
            ProcessingResult.error(LogStatus.WARNING, "Exception while shutting down the displaced HTTP client during bootstrap rollback.", t);
        }
    }

    // INTERNAL — records a built-in restore step's outcome into the
    // failure list using the same shape as a compensation failure
    private static void collectStepResult(
        String stepName,
        ProcessingResult<Boolean> stepResult,
        List<BootstrapRollbackReport.CompensationFailure> failures
    ) {
        if (stepResult == null || Boolean.TRUE.equals(stepResult.getSuccess()))
            return;

        failures.add(new BootstrapRollbackReport.CompensationFailure(
            stepName,
            stepResult.getMessage() != null ? stepResult.getMessage() : "The rollback step returned no result.",
            stepResult.getLogStatus() != null ? stepResult.getLogStatus() : LogStatus.ERROR
        ));
    }

    // INTERNAL TYPES
    private static final class NamedCompensation {

        private final String STEP_NAME;
        private final LxExecutableInt COMPENSATION;

        private NamedCompensation(
            String stepName,
            LxExecutableInt compensation
        ) {
            this.STEP_NAME = stepName;
            this.COMPENSATION = compensation;
        }

    }

    // typed+keyed entry snapshot of ONE RegistryModule store: payload
    // REFERENCES only (live objects — restoring the reference is the
    // correct semantics, entries are never copied). PROTECTED_KEYS are
    // excluded from the diff entirely: the MODULE_STORE snapshot protects
    // REGISTRY_MANAGER_KEY because the registry manager is process-level
    // infrastructure, not a bootstrap-scoped module — rollback CLOSES its
    // window through the phase-guarded compensation (phase COMPLETED,
    // root LOCKED) instead of removing the manager and orphaning every
    // consumer store registered into it. diffBatch() computes the
    // snapshot-vs-current delta OUTSIDE MUTATION_LOCK and returns a
    // single all-or-nothing batch, or null when the store already equals
    // its snapshot
    private static final class StoreSnapshot {

        private final RegistryModule STORE;
        private final Map<Class<?>, Object> TYPED_ENTRIES;
        private final Map<String, Object> KEYED_ENTRIES;
        private final Set<String> PROTECTED_KEYS;

        private StoreSnapshot(
            RegistryModule store,
            Map<Class<?>, Object> typedEntries,
            Map<String, Object> keyedEntries,
            Set<String> protectedKeys
        ) {
            this.STORE = store;
            this.TYPED_ENTRIES = typedEntries;
            this.KEYED_ENTRIES = keyedEntries;
            this.PROTECTED_KEYS = protectedKeys;
        }

        private static StoreSnapshot capture(
            RegistryModule store,
            Set<String> protectedKeys
        ) {
            Map<Class<?>, Object> typedEntries = new LinkedHashMap<>();
            Map<String, Object> keyedEntries = new LinkedHashMap<>();

            for (Class<?> type : store.getRegisteredTypes()) {
                Object entry = store.get(type);
                if (entry != null)
                    typedEntries.put(type, entry);
            }

            for (String key : store.getRegisteredKeys()) {
                if (protectedKeys.contains(key))
                    continue;

                Object entry = store.get(key);
                if (entry != null)
                    keyedEntries.put(key, entry);
            }

            return new StoreSnapshot(store, typedEntries, keyedEntries, protectedKeys);
        }

        private RegistryMutationBatch diffBatch() {
            Map<Class<?>, Object> currentTyped = currentTypedEntries();
            Map<String, Object> currentKeyed = currentKeyedEntries();

            RegistryMutationBatch batch = new RegistryMutationBatch();
            int opCount = 0;
            String owner = this.STORE.getRegistryId();

            // entries added during bootstrap are removed; entries whose
            // payload changed are replaced with the snapshot reference;
            // REPLACE is an upsert, so it also re-adds snapshot entries
            // the bootstrap removed
            for (Class<?> type : currentTyped.keySet()) {
                if (!this.TYPED_ENTRIES.containsKey(type)) {
                    batch.addTypedRemove(type);
                    opCount++;
                }
                else if (this.TYPED_ENTRIES.get(type) != currentTyped.get(type)) {
                    batch.addTypedReplace(owner, type, this.TYPED_ENTRIES.get(type));
                    opCount++;
                }
            }

            for (Map.Entry<Class<?>, Object> snapshotEntry : this.TYPED_ENTRIES.entrySet()) {
                if (!currentTyped.containsKey(snapshotEntry.getKey())) {
                    batch.addTypedReplace(owner, snapshotEntry.getKey(), snapshotEntry.getValue());
                    opCount++;
                }
            }

            for (String key : currentKeyed.keySet()) {
                if (this.PROTECTED_KEYS.contains(key))
                    continue;

                if (!this.KEYED_ENTRIES.containsKey(key)) {
                    batch.addKeyedRemove(key);
                    opCount++;
                }
                else if (this.KEYED_ENTRIES.get(key) != currentKeyed.get(key)) {
                    batch.addKeyedReplace(owner, key, this.KEYED_ENTRIES.get(key));
                    opCount++;
                }
            }

            for (Map.Entry<String, Object> snapshotEntry : this.KEYED_ENTRIES.entrySet()) {
                if (!currentKeyed.containsKey(snapshotEntry.getKey())) {
                    batch.addKeyedReplace(owner, snapshotEntry.getKey(), snapshotEntry.getValue());
                    opCount++;
                }
            }

            return opCount == 0 ? null : batch;
        }

        private Map<Class<?>, Object> currentTypedEntries() {
            Map<Class<?>, Object> current = new LinkedHashMap<>();

            for (Class<?> type : this.STORE.getRegisteredTypes()) {
                Object entry = this.STORE.get(type);
                if (entry != null)
                    current.put(type, entry);
            }

            return current;
        }

        private Map<String, Object> currentKeyedEntries() {
            Map<String, Object> current = new LinkedHashMap<>();

            for (String key : this.STORE.getRegisteredKeys()) {
                Object entry = this.STORE.get(key);
                if (entry != null)
                    current.put(key, entry);
            }

            return current;
        }

    }

    // TEST SUPPORT — test-scoped only, not a production API: releases a
    // leaked claim so a failed test cannot wedge every later bootstrap in
    // the same JVM. Production code must never call this; rollback() and
    // commit() are the only claim-release paths
    public static void resetForTests() {
        synchronized (BOOTSTRAP_LOCK) {
            BOOTSTRAP_IN_PROGRESS = false;
        }
    }

}
