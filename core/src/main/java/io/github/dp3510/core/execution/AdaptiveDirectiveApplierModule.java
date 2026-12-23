package io.github.dp3510.core.execution;
// java
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReferenceArray;
import java.util.function.LongSupplier;
// mvn
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.execution.LxAdaptiveRuntimeStateInt;
import io.github.dp3510.core.interfaces.performance.LxAdaptiveDirectiveConsumerInt;
import io.github.dp3510.core.interfaces.performance.LxAdaptivePolicyInt;
import io.github.dp3510.core.interfaces.performance.LxPerformanceConstraintsInt;
import io.github.dp3510.core.modules.perf.models.AdaptiveDirective;
import io.github.dp3510.core.modules.perf.models.AdaptiveDirectiveTarget;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

/**
 * Adaptive directive application layer (s1 of
 * plan/adaptive-policy-targets) — the SOLE
 * {@link LxAdaptiveDirectiveConsumerInt} implementation and the ONLY
 * writer of applied-directive state. Registered as a typed module by
 * {@code ModuleManager.initWorkerPool()} under both
 * {@link LxAdaptiveRuntimeStateInt} (the read surface every effect path
 * consumes) and the concrete class (test/diagnostic lookup).
 *
 * <p>It is NOT {@code LxStartableInt}/{@code LxStoppableInt}: it owns
 * no threads; lifecycle = module registry presence.
 *
 * <p>State is bounded by construction: one immutable
 * {@link AppliedAdaptiveDirective} slot per
 * {@link AdaptiveDirectiveTarget} ordinal —
 * {@code O(AdaptiveDirectiveTarget.values().length)} = O(5), fixed.
 * {@code scopeId} is always global ({@code null}) today; a non-global
 * directive is REJECTED (see {@link #onAdaptiveDirective}), so no
 * per-scope map can ever grow. No queues, no histories, no id sets —
 * nothing else accumulates.
 *
 * <p>Write path: {@link #onAdaptiveDirective} runs on the
 * {@code perf-adaptive-engine} tick thread. It returns quickly, never
 * throws, isolates failures, holds no locks and no monitors —
 * {@code AtomicReferenceArray.set} is the only mutation. Determinism:
 * stale-at-birth directives are rejected; expired-in-flight directives
 * are filtered at every read; last push wins (the engine emits on a
 * single thread — a total order); structurally invalid directives
 * (null/expired/scoped) are rejected with an error result while
 * out-of-range values are CLAMPED to the apply table and applied —
 * directives are hints, the safe failure mode is the bound, not a
 * dropped signal.
 *
 * <p>Read path: every {@link LxAdaptiveRuntimeStateInt} getter calls
 * {@link #ensureConsumerRegistered()} first — that is what makes
 * registration self-healing across perf-module rebuilds — then reads
 * one slot. Expired slots are NOT proactively cleared (lazy — the next
 * accepted directive overwrites; the directive registry does the same
 * lazy purge). All reads are single volatile/atomic ops —
 * allocation-free, safe on the ~50 ms permit-wait loop and on
 * {@code MemoryManagerModule.sampleTick}.
 *
 * <p>Fail-safe: applier absent -> every consumer reads unconstrained
 * sentinels = pre-initiative behavior; applier present but engine dead
 * -> all slots expire -> unconstrained. The system can never get STUCK
 * in an adaptive value: the directive TTL guarantees every applied
 * directive self-disarms.
 *
 * <p>BATCH_SIZE note: {@link #getBatchSizeItems()} is consumed since
 * adaptive-policy-targets s10 by {@code ExecutionProfileResolverModule}
 * — each profile resolution reads the applied value once (quiet,
 * fail-safe) and min-clamps the resolved
 * {@code ExecutionProfile.batchSize} (configured==0/unbounded takes the
 * directive; configured>0 takes {@code min(configured, directive)} —
 * directives tighten, never raise the configured bound). The clamp is
 * baked into the immutable profile at resolution time, so it affects
 * subsequently resolved profiles only. CONCURRENCY keeps its live
 * consumer in {@code ExecutionWorkerPoolModule.resolveLiveCeiling()}.
 *
 * @since 2.0.0
 */
public class AdaptiveDirectiveApplierModule implements LxAdaptiveDirectiveConsumerInt, LxAdaptiveRuntimeStateInt {

    // CONSTANTS
    private static final int TARGET_COUNT = AdaptiveDirectiveTarget.values().length;
    // apply-side clamp table (s1 spec): directives are hints — out-of-range
    // values clamp to the bound and apply, never reject
    private static final int MIN_PRIORITY_LEVEL = 1;
    private static final int MAX_PRIORITY_LEVEL = 10;
    private static final int MIN_HEAP_PERCENT = 1;
    private static final int MAX_HEAP_PERCENT = 100;
    // far above any sane adaptive delay, far below permit-wait-scale
    // pathologies. s6 promoted the operator-facing bound to
    // PERF_ADAPTIVE_MAX_SCHEDULING_DELAY_MILLIS read live through
    // LxPerformanceConstraintsInt.getAdaptiveMaxSchedulingDelayMillis();
    // this constant is retained as the DISARMED default — applied when
    // the perf plane / constraints contract is absent or reports 0
    // (unconstrained). NOTE: absent perf plane = this built-in cap,
    // NOT "unbounded"
    private static final long MAX_SCHEDULING_DELAY_MILLIS = 30_000L;
    private static final long MIN_SCHEDULING_DELAY_MILLIS = 0L;
    // throttle for ensureConsumerRegistered retries — one registration
    // call per policy instance per second at most
    private static final long REGISTER_RETRY_NANOS = TimeUnit.SECONDS.toNanos(1L);

    // VARIABLES
    // bounded state: O(5) slots indexed by target.ordinal() — the enum
    // is append-only pinned (ordinals are load-bearing); one immutable
    // snapshot per slot, last-push-wins via plain set()
    private final AtomicReferenceArray<AppliedAdaptiveDirective> APPLIED =
        new AtomicReferenceArray<>(TARGET_COUNT);
    // monotonic accepted-application counter — diagnostics/tests only
    private final AtomicLong APPLIED_VERSION = new AtomicLong(0L);
    // last policy instance we registered the consumer on — a module
    // rebuild upserts a NEW AdaptivePolicyEngineModule whose consumer
    // slot is null, so instance identity is the heal trigger
    private volatile LxAdaptivePolicyInt REGISTERED_POLICY;
    private volatile long LAST_REGISTER_ATTEMPT_NANOS;
    // monotonic clock seam (s7 test determinism — same pattern as
    // PriorityAwareWorkerQueue's nanoTime): expiry checks and
    // appliedAt stamps read through it so tests can advance time
    // without sleeping; production always System::nanoTime
    private final LongSupplier nanoTime;

    // CONSTRUCTORS
    // trivial by design — no ModuleManager reads, no logging: ModuleManager
    // constructs it OUTSIDE the registry monitor exactly like the worker
    // pool (T-0002 discipline)
    public AdaptiveDirectiveApplierModule() {
        this(System::nanoTime);
    }

    // package-private test seam — deterministic expiry tests inject a
    // controllable clock; the public no-arg ctor remains the only
    // production entry point
    AdaptiveDirectiveApplierModule(
        LongSupplier nanoTime
    ) {
        if (nanoTime == null)
            throw new NullPointerException("nanoTime");

        this.nanoTime = nanoTime;
    }

    // WRITE PATH — LxAdaptiveDirectiveConsumerInt
    // invoked on the perf-adaptive-engine tick thread; pure lock-free
    // steps, no monitors, no ProcessingResult inside any lock (there are
    // none), never throws
    @Override
    public ProcessingResult<Boolean> onAdaptiveDirective(
        AdaptiveDirective directive
    ) {
        try {
            if (directive == null || directive.getTarget() == null)
                return ProcessingResult.error(LogStatus.WARNING, "Adaptive directive rejected: null directive or null target.");

            String scopeId = directive.getScopeId();

            if (scopeId != null && !scopeId.isEmpty())
                return ProcessingResult.error(LogStatus.WARNING, "Adaptive directive rejected: scoped directives are unsupported; only the global scope is applied.");

            long nowNanos = this.nanoTime.getAsLong();

            if (directive.getExpiresAtNanos() <= nowNanos)
                return ProcessingResult.error(LogStatus.WARNING, "Adaptive directive rejected: expired at birth.");

            long clampedValue = clampSuggestedValue(directive.getTarget(), directive.getSuggestedValue(), resolveMaxSchedulingDelayMillis());

            this.APPLIED.set(
                directive.getTarget().ordinal(),
                new AppliedAdaptiveDirective(
                    directive.getTarget(),
                    clampedValue,
                    directive.getReason(),
                    directive.getExpiresAtNanos(),
                    nowNanos,
                    directive.getPriority()
                )
            );
            this.APPLIED_VERSION.incrementAndGet();

            return ProcessingResult.success(LogStatus.INFO, "Adaptive directive applied for target [" + directive.getTarget() + "] value [" + clampedValue + "].", Boolean.TRUE);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while applying adaptive directive.", e);
        }
    }

    // READ PATH — LxAdaptiveRuntimeStateInt
    // every getter self-heals the consumer registration first, then a
    // single atomic slot read; expired slots yield the unconstrained
    // sentinel (lazy — never proactively cleared)
    @Override
    public int getConcurrencyCeiling() {
        AppliedAdaptiveDirective slot = readLiveSlot(AdaptiveDirectiveTarget.CONCURRENCY);

        return slot == null ? 0 : toIntValue(slot.getSuggestedValue());
    }

    @Override
    public int getWorkerPriorityLevel() {
        AppliedAdaptiveDirective slot = readLiveSlot(AdaptiveDirectiveTarget.WORKER_PRIORITY);

        return slot == null ? 0 : toIntValue(slot.getSuggestedValue());
    }

    @Override
    public int getSchedulingDelayMillis() {
        AppliedAdaptiveDirective slot = readLiveSlot(AdaptiveDirectiveTarget.SCHEDULING_DELAY);

        if (slot == null)
            return 0;

        // s6 K2 read-path clamp — min(stored, live ceiling): covers the
        // operator LOWERING PERF_ADAPTIVE_MAX_SCHEDULING_DELAY_MILLIS
        // after a larger directive was already applied; the stored slot
        // is not rewritten (immutability preserved), the effective
        // answer tightens immediately. Absent/0 constraints -> the
        // 30 000 built-in cap, never unbounded
        return toIntValue(Math.min(slot.getSuggestedValue(), resolveMaxSchedulingDelayMillis()));
    }

    @Override
    public int getMemoryThresholdHeapPercent() {
        AppliedAdaptiveDirective slot = readLiveSlot(AdaptiveDirectiveTarget.MEMORY_THRESHOLD);

        return slot == null ? 0 : toIntValue(slot.getSuggestedValue());
    }

    @Override
    public int getBatchSizeItems() {
        AppliedAdaptiveDirective slot = readLiveSlot(AdaptiveDirectiveTarget.BATCH_SIZE);

        return slot == null ? 0 : toIntValue(slot.getSuggestedValue());
    }

    @Override
    public long getAppliedDirectiveVersion() {
        ensureConsumerRegistered();

        return this.APPLIED_VERSION.get();
    }

    // slot read shared by all target getters: registration heal first,
    // then one atomic load; null slot or expired -> unconstrained sentinel
    private AppliedAdaptiveDirective readLiveSlot(
        AdaptiveDirectiveTarget target
    ) {
        ensureConsumerRegistered();

        AppliedAdaptiveDirective slot = this.APPLIED.get(target.ordinal());

        if (slot == null || slot.getExpiresAtNanos() <= this.nanoTime.getAsLong())
            return null;

        return slot;
    }

    // applied values are clamped at write time into int-safe ranges for
    // every target (see clampSuggestedValue), so the narrowing cast is
    // exact; defensive floor for a foreign slot construction
    private static int toIntValue(
        long value
    ) {
        return value > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) value;
    }

    // apply-side clamp table — NEVER rejects; a wildly out-of-range
    // value clamps to the bound and applies (directives are hints; the
    // safe failure mode is the bound, not a dropped signal).
    // maxSchedulingDelayMillis is the LIVE K2 ceiling resolved by the
    // caller (write path) — instance method because the ceiling is a
    // per-call live read, not a constant
    private static long clampSuggestedValue(
        AdaptiveDirectiveTarget target,
        long suggestedValue,
        long maxSchedulingDelayMillis
    ) {
        switch (target) {
            case CONCURRENCY:
                // worker/permit units — consumers min() against their
                // static ceilings; <1 clamps up to 1
                return suggestedValue < 1L ? 1L : suggestedValue;

            case BATCH_SIZE:
                // items — consumed by ExecutionProfileResolverModule
                // at profile-resolution time (see class javadoc)
                return suggestedValue < 1L ? 1L : suggestedValue;

            case WORKER_PRIORITY:
                // Thread priority scale 1..10
                return Math.min(MAX_PRIORITY_LEVEL, Math.max(MIN_PRIORITY_LEVEL, suggestedValue));

            case MEMORY_THRESHOLD:
                // heap-used percent 1..100
                return Math.min(MAX_HEAP_PERCENT, Math.max(MIN_HEAP_PERCENT, suggestedValue));

            case SCHEDULING_DELAY:
                // milliseconds — <=0 means "no added delay" sentinel;
                // negative clamps to the sentinel, upper bound is the
                // LIVE K2 ceiling capped at Integer range (the read
                // surface is int; the stored long can never exceed it)
                return Math.min(
                    Math.min(maxSchedulingDelayMillis, Integer.MAX_VALUE),
                    Math.max(MIN_SCHEDULING_DELAY_MILLIS, suggestedValue)
                );

            default:
                // enum is append-only pinned; an unknown future target
                // applies unclamped — consumers re-clamp at read time
                return suggestedValue;
        }
    }

    // s6 K2 — live scheduling-delay ceiling through the cross-plane
    // contract seam (never a concrete perf-module dependency): quiet
    // ModuleManager.getModule lookup, absent module / <=0 getter
    // (unconstrained) / a throwing foreign implementation all fall back
    // to the built-in MAX_SCHEDULING_DELAY_MILLIS cap — the safe
    // failure mode is the bound, never unbounded. Re-read on EVERY
    // directive application and EVERY delay read, so a
    // performance-tuning-module rebuild takes effect on the next
    // engine emission / next task dequeue (the PerformanceConstraintsModule
    // implementation itself re-reads the registered tuning module per
    // call). Runs on caller threads OUTSIDE every monitor — same F31
    // discipline as the worker pool's permit loop; cost is one CHM
    // lookup + one contract call per read, the same class as the
    // existing ensureConsumerRegistered lookup
    private long resolveMaxSchedulingDelayMillis() {
        try {
            if (!ModuleManager.existModule(LxPerformanceConstraintsInt.class))
                return MAX_SCHEDULING_DELAY_MILLIS;

            LxPerformanceConstraintsInt constraints = ModuleManager.getModule(LxPerformanceConstraintsInt.class);

            if (constraints == null)
                return MAX_SCHEDULING_DELAY_MILLIS;

            long ceiling = constraints.getAdaptiveMaxSchedulingDelayMillis();

            return ceiling > 0L ? ceiling : MAX_SCHEDULING_DELAY_MILLIS;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving the adaptive scheduling-delay ceiling; using the built-in cap.", e);
            return MAX_SCHEDULING_DELAY_MILLIS;
        }
    }

    // lazy, idempotent, throttled consumer registration — invoked by
    // every read (the pool permit loop, the memory-manager consult, the
    // s3/s5 reads) so registration self-heals across perf-module
    // rebuilds: a rebuilt AdaptivePolicyEngineModule is a NEW instance
    // whose DIRECTIVE_CONSUMER slot is null, and
    // REGISTERED_POLICY != new instance triggers re-registration on the
    // next read. registerDirectiveConsumer is idempotent-by-design
    // (volatile set), so a racing double register is harmless. Runs on
    // CALLER threads (worker threads, memory-manager daemon), never
    // inside permitGate/admissionGate/REGISTRY_LOCK/POLICY_LOCK — at
    // most one registration call per policy instance per >=1 s.
    // Deliberately NOT called from onAdaptiveDirective — it IS the
    // callback; re-entering registerDirectiveConsumer on the engine
    // thread is pointless.
    private void ensureConsumerRegistered() {
        try {
            LxAdaptivePolicyInt policy = ModuleManager.getModule(LxAdaptivePolicyInt.class);

            if (policy == null)
                return; // perf plane absent — stay unregistered

            if (this.REGISTERED_POLICY == policy)
                return; // stable — zero further work

            // monotonic clock seam (s7) — same supplier the expiry
            // checks and appliedAt stamps read, so tests can advance
            // the throttle deterministically; production is
            // System::nanoTime via the no-arg ctor
            long now = this.nanoTime.getAsLong();

            if (now - this.LAST_REGISTER_ATTEMPT_NANOS < REGISTER_RETRY_NANOS)
                return; // throttled retry

            this.LAST_REGISTER_ATTEMPT_NANOS = now;

            ProcessingResult<Boolean> result = policy.registerDirectiveConsumer(this);

            if (result != null && result.getSuccess() != null && result.getSuccess())
                this.REGISTERED_POLICY = policy;
            // failure -> REGISTERED_POLICY stays stale -> retried after throttle
        }
        catch (Exception e) {
            // registration is best-effort — a throwing policy must never
            // break a read path; the throttle bounds retry cost
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while ensuring the adaptive directive consumer registration.", e);
        }
    }

    // immutable applied-directive snapshot — package-private for tests;
    // NOT a public model, the LxAdaptiveRuntimeStateInt contract is the
    // only read surface
    static final class AppliedAdaptiveDirective {

        private final AdaptiveDirectiveTarget target;
        private final long suggestedValue;
        private final String reason;
        private final long expiresAtNanos;
        private final long appliedAtNanos;
        private final int priority;

        AppliedAdaptiveDirective(
            AdaptiveDirectiveTarget target,
            long suggestedValue,
            String reason,
            long expiresAtNanos,
            long appliedAtNanos,
            int priority
        ) {
            this.target = target;
            this.suggestedValue = suggestedValue;
            this.reason = reason;
            this.expiresAtNanos = expiresAtNanos;
            this.appliedAtNanos = appliedAtNanos;
            this.priority = priority;
        }

        AdaptiveDirectiveTarget getTarget() { return this.target; }
        long getSuggestedValue() { return this.suggestedValue; }
        String getReason() { return this.reason; }
        long getExpiresAtNanos() { return this.expiresAtNanos; }
        long getAppliedAtNanos() { return this.appliedAtNanos; }
        int getPriority() { return this.priority; }
    }
}
