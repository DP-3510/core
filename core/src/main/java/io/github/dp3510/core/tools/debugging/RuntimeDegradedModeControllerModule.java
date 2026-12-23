package io.github.dp3510.core.tools.debugging;
// java
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryPoolMXBean;
import java.lang.management.MemoryType;
import java.lang.management.MemoryUsage;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
// mvn
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.core.RuntimeDegradedState;
import io.github.dp3510.core.interfaces.lifecycle.LxTeardownInt;
import io.github.dp3510.core.interfaces.lifecycle.TeardownOwnership;
import io.github.dp3510.core.interfaces.runtime.LxDegradedModeInt;
import io.github.dp3510.core.lifecycle.CoreLifecycleState;
import io.github.dp3510.core.modules.RuntimeResilienceConfigurationsModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// default LxDegradedModeInt implementation (lifecycle-hardening c-01):
// owns the NORMAL -> PRESSURE -> EMERGENCY state machine plus graded
// recovery, the bounded heap-probe daemon and the epoch/generation
// guard that makes premature resume impossible.
//
// STATE STORAGE — allocation-free reads: getState()/isDegraded() are a
// single AtomicReference read of an immutable (state, epoch) snapshot;
// shed guards call them on hot paths under real heap exhaustion and
// must never allocate (T-0002). Every mutation is a CAS on the
// (state, epoch) PAIR, so a probe tick racing an upward transition can
// never apply a stale downgrade.
//
// EPOCH/GENERATION GUARD: every UPWARD transition (NORMAL->PRESSURE,
// PRESSURE->EMERGENCY, and any manual reportMemoryPressure /
// reportOutOfMemory / transitionTo upward request — including a
// re-latch at the same top state) increments the epoch. The recovery
// streak records the epoch it started in and is valid ONLY while the
// epoch is unchanged; an OOM landing mid-streak bumps the epoch and
// voids the in-flight streak, so EMERGENCY->NORMAL can never complete
// on pre-OOM samples.
//
// PROBE OWNERSHIP: the controller runs ONE bounded daemon thread
// ("runtime-degraded-mode-probe") that STARTS AT MODULE REGISTRATION
// (constructor) and ticks continuously INCLUDING WHILE NORMAL — it is
// the SOLE AUTOMATIC producer of PRESSURE and the SOLE driver of
// requestRecoveryEvaluation(); a lazy start would make PRESSURE
// unreachable (causality deadlock). Every
// RUNTIME_RESILIENCE_RECOVERY_PROBE_INTERVAL_MS it samples heap through
// the injected MemoryPressureProbeInt seam (allocation-cheap MXBean
// reads, no logging inside the probe):
//   - NORMAL and used% >= RUNTIME_RESILIENCE_PRESSURE_HEAP_PERCENT
//     -> PRESSURE (one bounded CORE log line per transition);
//   - degraded and used% < RUNTIME_RESILIENCE_RECOVERY_HEAP_THRESHOLD_PERCENT
//     -> advance the consecutive-recovery streak; at
//     RUNTIME_RESILIENCE_RECOVERY_PROBE_COUNT AND lifecycle not in
//     {SHUTTING_DOWN, TERMINATED, FAILED} step down ONE level
//     (EMERGENCY->PRESSURE->NORMAL, streak resets — each step needs its
//     own qualifying streak); any probe at/above threshold or a failed
//     sample resets the streak to zero (never premature resume).
//   - reportMemoryPressure(context) remains as the documented MANUAL
//     producer hook — NOT the automatic path; no caller is required.
//
// SHUTDOWN INTERACTION: recovery evaluations consult the injected
// CoreLifecycleState supplier (ModuleManager.getCoreLifecycleState()
// mirror); SHUTTING_DOWN/TERMINATED/FAILED refuse recovery and EMERGENCY
// is sticky for the session — degraded state never clears automatically
// during shutdown.
//
// TRUST BOUND (mirrors LxDegradedModeInt javadoc): upward transitions
// are unauthenticated by design (degradation only sheds work — audit
// F44); downgrades are controller-only through the epoch-guarded
// recovery path, and transitionTo rejects every downward target.
//
// TEARDOWN: implements planner-B's LxTeardownInt (ownership CORE_INFRA)
// so the shutdown walk stops the probe; stop() interrupts the thread
// and joins it bounded (min(probe interval, 5s)). getState() never
// blocks on the probe — state stays readable post-stop.
//
// RELOAD PATH: the probe re-resolves the effective
// RuntimeResilienceConfigurationsModule through the injected supplier
// on EVERY tick, so an env edit + rb-modules rebuild (or a direct
// module replacement) takes effect on the next tick without restart —
// this is the documented reload path for the probe knobs.
public final class RuntimeDegradedModeControllerModule implements LxDegradedModeInt, LxTeardownInt {

    // CONSTANTS
    private static final String PROBE_THREAD_NAME = "runtime-degraded-mode-probe";
    private static final long PROBE_JOIN_CAP_MS = 5000L;
    private static final long UNKNOWN_HEAP_SAMPLE = -1L;

    // absent-module defaults — mirrors RuntimeResilienceConfigurationsModule()
    private static final RuntimeResilienceConfigurationsModule ABSENT_DEFAULTS =
        new RuntimeResilienceConfigurationsModule();

    // allocation-free ordinal -> enum decode for the hot read path
    // (RuntimeDegradedState.values() allocates a fresh array per call)
    private static final RuntimeDegradedState[] STATE_VALUES = RuntimeDegradedState.values();

    // VARIABLES — state machine
    private final AtomicReference<DegradedSnapshot> SNAPSHOT =
        new AtomicReference<>(new DegradedSnapshot(RuntimeDegradedState.NORMAL, 0));

    // VARIABLES — injected seams (default wiring resolves live through
    // ModuleManager so module replacement / env rebuilds are picked up
    // per tick; tests inject scripted fakes)
    private final MemoryPressureProbeInt memoryProbe;
    private final Supplier<CoreLifecycleState> lifecycleStateSupplier;
    private final Supplier<RuntimeResilienceConfigurationsModule> configurationsSupplier;

    // VARIABLES — recovery streak (guarded by RECOVERY_LOCK; only the
    // probe thread and requestRecoveryEvaluation callers mutate it)
    private final Object RECOVERY_LOCK = new Object();
    private int recoveryStreak;
    private int recoveryStreakEpoch;

    // VARIABLES — probe daemon
    private volatile Thread probeThread;
    private volatile boolean probeStopRequested;
    private volatile long lastProbeIntervalMs = 30000L;

    // VARIABLES — observability counters (stats command + tests)
    private final AtomicLong probeTickCount = new AtomicLong(0L);
    private final AtomicLong upwardTransitionCount = new AtomicLong(0L);
    private final AtomicLong downwardTransitionCount = new AtomicLong(0L);

    // CONSTRUCTORS
    // production wiring: heap probe via MXBean, lifecycle via the
    // a-01 ModuleManager mirror, configuration via the latched
    // resilience module with absent-module defaults. The probe daemon
    // starts here — at module registration — and ticks while NORMAL.
    public RuntimeDegradedModeControllerModule() {
        this(
            new DefaultMemoryPressureProbe(),
            ModuleManager::getCoreLifecycleState,
            ModuleManager::getRuntimeResilienceConfigurations
        );
    }

    // test/wiring seam: identical behavior with injected fakes; the
    // probe still starts at construction (registration) so tests can
    // assert it is alive while NORMAL and drive scripted heap samples
    public RuntimeDegradedModeControllerModule(
        MemoryPressureProbeInt memoryProbe,
        Supplier<CoreLifecycleState> lifecycleStateSupplier,
        Supplier<RuntimeResilienceConfigurationsModule> configurationsSupplier
    ) {
        this.memoryProbe = memoryProbe == null ? new DefaultMemoryPressureProbe() : memoryProbe;
        this.lifecycleStateSupplier = lifecycleStateSupplier == null
            ? () -> CoreLifecycleState.STARTED
            : lifecycleStateSupplier;
        this.configurationsSupplier = configurationsSupplier == null
            ? () -> ABSENT_DEFAULTS
            : configurationsSupplier;

        startProbe();
    }

    // LxDegradedModeInt — allocation-free reads
    @Override
    public RuntimeDegradedState getState() {
        return SNAPSHOT.get().state;
    }

    @Override
    public boolean isDegraded() {
        return getState() != RuntimeDegradedState.NORMAL;
    }

    // LxDegradedModeInt — manual pressure producer (NOT the automatic
    // path; the probe covers that). Upward-only, epoch-bumping.
    @Override
    public ProcessingResult<Boolean> reportMemoryPressure(
        String context
    ) {
        RuntimeDegradedState reached = escalateTo(
            RuntimeDegradedState.PRESSURE,
            "manual memory-pressure report" + (context == null || context.isEmpty() ? "" : " [" + context + "]")
        );

        return ProcessingResult.successWithoutOutput(
            LogStatus.INFO,
            "Runtime degraded-mode memory-pressure report evaluated; state is [" + reached + "].",
            isDegraded()
        );
    }

    // LxDegradedModeInt — delegates to RuntimeDegradedModeModule, which
    // owns the one-report-per-EMERGENCY-entry bound and the preallocated
    // emergency fallbacks; the module latches EMERGENCY through
    // tryLatchEmergency on its synchronized check-and-set path, so this
    // delegation cannot recurse back into itself
    @Override
    public ProcessingResult<Boolean> reportOutOfMemory(
        String context,
        OutOfMemoryError error
    ) {
        return RuntimeDegradedModeModule.reportOutOfMemory(context, error);
    }

    // LxDegradedModeInt — ONE recovery-evaluation step; the production
    // driver is the probe daemon (sole driver), external callers get
    // the same epoch-guarded, threshold-gated, lifecycle-gated step —
    // a single call can never downgrade by itself
    @Override
    public ProcessingResult<Boolean> requestRecoveryEvaluation() {
        RuntimeResilienceConfigurationsModule configurations = resolveConfigurations();
        long heapUsedPercent = safeHeapUsedPercent();

        if (heapUsedPercent == UNKNOWN_HEAP_SAMPLE)
            return ProcessingResult.errorWithoutOutput(
                LogStatus.WARNING,
                "The degraded-mode recovery evaluation was skipped because the heap probe sample failed."
            );

        evaluateRecovery(heapUsedPercent, configurations);

        return ProcessingResult.successWithoutOutput(
            LogStatus.INFO,
            "The degraded-mode recovery evaluation completed; state is [" + getState() + "].",
            isDegraded()
        );
    }

    // LxDegradedModeInt — guarded transition: upward targets apply
    // immediately (monotonic, epoch-bumping); downward targets are
    // ALWAYS rejected — downgrades are controller-only through the
    // probe's epoch-guarded recovery path; same-state is idempotent
    @Override
    public ProcessingResult<RuntimeDegradedState> transitionTo(
        RuntimeDegradedState target,
        String reason
    ) {
        try {
            if (target == null)
                return ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "Cannot transition the degraded state to a null target.");

            RuntimeDegradedState current = getState();

            if (target == current)
                return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The degraded state is already [" + target + "].", target);

            if (target.worseThan(current)) {
                RuntimeDegradedState reached = escalateTo(target, reason);
                return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The degraded state transitioned to [" + reached + "].", reached);
            }

            // downward target — the ONLY downgrade path is the probe's
            // epoch-guarded recovery evaluation; no public API performs
            // one (trust bound, see LxDegradedModeInt javadoc)
            return ProcessingResult.errorWithoutOutput(
                LogStatus.WARNING,
                "Cannot transition the degraded state from [" + current + "] down to [" + target + "]: downgrades are controller-only through the epoch-guarded recovery path."
            );
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while transitioning the degraded state.", e);
        }
    }

    // INTERNAL — allocation-free emergency latch for the OOM hot path
    // (RuntimeDegradedModeModule's synchronized check-and-set calls this
    // INSIDE its monitor: no ProcessingResult, no logging, no string
    // building — T-0002). Returns true ONLY when THIS call performed the
    // NORMAL/PRESSURE -> EMERGENCY transition (first detection); a
    // re-latch at EMERGENCY still bumps the epoch so fresh OOM evidence
    // voids any in-flight recovery streak, and returns false.
    boolean tryLatchEmergency() {
        while (true) {
            DegradedSnapshot snapshot = SNAPSHOT.get();
            boolean firstDetection = snapshot.state != RuntimeDegradedState.EMERGENCY;

            if (SNAPSHOT.compareAndSet(snapshot, new DegradedSnapshot(RuntimeDegradedState.EMERGENCY, snapshot.epoch + 1))) {
                this.upwardTransitionCount.incrementAndGet();
                return firstDetection;
            }
        }
    }

    // INTERNAL — test-scoped reset mirroring
    // ModuleManager.resetOutOfMemoryDetectedForTests: restores NORMAL
    // and epoch 0 so tests can simulate a recovered runtime mid-test.
    // The probe keeps running (it is the seeded shared instance); the
    // streak is cleared under RECOVERY_LOCK.
    public void resetForTests() {
        SNAPSHOT.set(new DegradedSnapshot(RuntimeDegradedState.NORMAL, 0));

        synchronized (this.RECOVERY_LOCK) {
            this.recoveryStreak = 0;
            this.recoveryStreakEpoch = 0;
        }
    }

    // STATS SURFACE — read-only counters for RuntimeResilienceStatsCommand
    // and tests; never blocks on the probe
    public long getProbeTickCount() { return this.probeTickCount.get(); }
    public long getUpwardTransitionCount() { return this.upwardTransitionCount.get(); }
    public long getDownwardTransitionCount() { return this.downwardTransitionCount.get(); }
    public int getRecoveryEpoch() { return SNAPSHOT.get().epoch; }
    public int getRecoveryStreak() {
        synchronized (this.RECOVERY_LOCK) {
            return this.recoveryStreak;
        }
    }
    public boolean isProbeRunning() {
        Thread thread = this.probeThread;
        return thread != null && thread.isAlive() && !this.probeStopRequested;
    }

    // LxTeardownInt — the probe daemon stops during the shutdown
    // teardown walk; state remains readable post-stop
    @Override
    public TeardownOwnership teardownOwnership() {
        return TeardownOwnership.CORE_INFRA;
    }

    @Override
    public ProcessingResult<Boolean> stop() {
        try {
            // lifecycle-hardening c-02: teardown releases any still-held
            // emergency memory reserve — allocation-free and idempotent,
            // so a shutdown without a prior OOM returns the committed
            // bytes to the heap for the remaining teardown work
            MemoryReserveModule.releaseForEmergency();

            this.probeStopRequested = true;

            Thread thread = this.probeThread;
            if (thread != null) {
                thread.interrupt();

                // bounded join: min(probe interval, 5s) — the interrupt
                // wakes the sleep immediately, so the join is normally
                // sub-millisecond; the cap only bounds a probe stuck
                // inside a pathological MXBean call
                long joinTimeoutMs = Math.min(Math.max(1L, this.lastProbeIntervalMs), PROBE_JOIN_CAP_MS);

                try {
                    thread.join(joinTimeoutMs);
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The runtime degraded-mode controller was stopped.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while stopping the runtime degraded-mode controller.", e);
        }
    }

    // TRANSITIONS — upward-only CAS on the (state, epoch) pair. A
    // request at-or-below the current rank is a no-op returning the
    // current state WITHOUT bumping the epoch (only genuine upward
    // requests — including a re-latch request at the top state —
    // invalidate in-flight recovery streaks). Every applied transition
    // emits ONE bounded CORE log line, never per probe tick.
    private RuntimeDegradedState escalateTo(
        RuntimeDegradedState target,
        String reason
    ) {
        while (true) {
            DegradedSnapshot snapshot = SNAPSHOT.get();

            if (target.rank() < snapshot.state.rank())
                return snapshot.state;

            if (SNAPSHOT.compareAndSet(snapshot, new DegradedSnapshot(target, snapshot.epoch + 1))) {
                this.upwardTransitionCount.incrementAndGet();

                ProcessingResult.success(
                    LogStatus.CORE,
                    "Core runtime degraded state transitioned [" + snapshot.state + "] -> [" + target + "]" + (reason == null || reason.isEmpty() ? "." : ": " + reason + ".")
                );

                return target;
            }
        }
    }

    // RECOVERY — one epoch-guarded evaluation step shared by the probe
    // tick and requestRecoveryEvaluation(). Caller passes an already
    // sampled heap percentage; the lifecycle/shutdown refusal, the
    // streak bookkeeping and the single-level CAS downgrade all run
    // under RECOVERY_LOCK so concurrent evaluations serialize.
    private void evaluateRecovery(
        long heapUsedPercent,
        RuntimeResilienceConfigurationsModule configurations
    ) {
        synchronized (this.RECOVERY_LOCK) {
            CoreLifecycleState lifecycleState = safeLifecycleState();

            // SHUTTING_DOWN/TERMINATED/FAILED: recovery refused,
            // EMERGENCY sticky for the session — resource release must
            // not depend on heap recovery
            if (isRecoveryRefusedLifecycle(lifecycleState)) {
                resetRecoveryStreak();
                return;
            }

            RuntimeDegradedState state = getState();
            if (state == RuntimeDegradedState.NORMAL) {
                resetRecoveryStreak();
                return;
            }

            // at/above the recovery threshold: never premature resume
            if (heapUsedPercent >= configurations.RUNTIME_RESILIENCE_RECOVERY_HEAP_THRESHOLD_PERCENT) {
                resetRecoveryStreak();
                return;
            }

            // epoch guard: the streak is valid ONLY inside the epoch it
            // started in — an upward transition (incl. a re-latch OOM)
            // bumps the epoch and voids the in-flight streak
            DegradedSnapshot snapshot = SNAPSHOT.get();
            if (snapshot.epoch != this.recoveryStreakEpoch) {
                this.recoveryStreak = 0;
                this.recoveryStreakEpoch = snapshot.epoch;
            }

            this.recoveryStreak++;

            if (this.recoveryStreak < configurations.RUNTIME_RESILIENCE_RECOVERY_PROBE_COUNT)
                return;

            // streak complete — step down ONE level; a lost CAS means
            // an upward transition landed mid-decision, which also
            // bumped the epoch: discard the streak either way
            this.recoveryStreak = 0;

            if (tryStepDown(snapshot)) {
                this.downwardTransitionCount.incrementAndGet();

                ProcessingResult.success(
                    LogStatus.CORE,
                    "Core runtime degraded state stepped down [" + snapshot.state + "] -> [" + stepDown(snapshot.state) + "] after " + configurations.RUNTIME_RESILIENCE_RECOVERY_PROBE_COUNT + " consecutive qualifying recovery probes."
                );
            }
        }
    }

    // single-level downgrade CAS on the exact (state, epoch) snapshot —
    // succeeds only while neither an upward transition nor another
    // evaluation has moved the pair; the epoch is PRESERVED across a
    // downgrade so the next upward transition still invalidates cleanly
    private boolean tryStepDown(
        DegradedSnapshot expected
    ) {
        RuntimeDegradedState lower = stepDown(expected.state);
        if (lower == null)
            return false;

        return SNAPSHOT.compareAndSet(expected, new DegradedSnapshot(lower, expected.epoch));
    }

    private static RuntimeDegradedState stepDown(
        RuntimeDegradedState state
    ) {
        if (state == RuntimeDegradedState.EMERGENCY)
            return RuntimeDegradedState.PRESSURE;

        if (state == RuntimeDegradedState.PRESSURE)
            return RuntimeDegradedState.NORMAL;

        return null;
    }

    private void resetRecoveryStreak() {
        this.recoveryStreak = 0;
    }

    private static boolean isRecoveryRefusedLifecycle(
        CoreLifecycleState lifecycleState
    ) {
        return lifecycleState == CoreLifecycleState.SHUTTING_DOWN
            || lifecycleState == CoreLifecycleState.TERMINATED
            || lifecycleState == CoreLifecycleState.FAILED;
    }

    // PROBE DAEMON — starts at module registration (constructor),
    // ticks continuously INCLUDING WHILE NORMAL, exits on stop(), on
    // SHUTTING_DOWN/TERMINATED (checked each tick) or with the JVM
    // (daemon). The interval is re-resolved every tick so a rebuilt
    // configurations module takes effect without restart.
    private void startProbe() {
        synchronized (this) {
            if (this.probeThread != null)
                return;

            Thread thread = new Thread(this::probeLoop, PROBE_THREAD_NAME);
            thread.setDaemon(true);
            this.probeThread = thread;
            thread.start();
        }
    }

    private void probeLoop() {
        try {
            while (!this.probeStopRequested) {
                RuntimeResilienceConfigurationsModule configurations = resolveConfigurations();
                this.lastProbeIntervalMs = Math.max(1L, configurations.RUNTIME_RESILIENCE_RECOVERY_PROBE_INTERVAL_MS);

                sleepInterruptibly(this.lastProbeIntervalMs);

                if (this.probeStopRequested)
                    break;

                CoreLifecycleState lifecycleState = safeLifecycleState();
                if (lifecycleState == CoreLifecycleState.SHUTTING_DOWN
                    || lifecycleState == CoreLifecycleState.TERMINATED)
                    break;

                probeTick(configurations);
                this.probeTickCount.incrementAndGet();
            }
        }
        catch (Throwable ignored) {
            // the probe must never take the JVM down — a daemon thread
            // dying silently is strictly better than an escaping error
        }
    }

    // one probe tick: NORMAL + heap at/above the pressure threshold is
    // the SOLE AUTOMATIC PRESSURE producer; degraded states run the
    // shared epoch-guarded recovery evaluation
    private void probeTick(
        RuntimeResilienceConfigurationsModule configurations
    ) {
        long heapUsedPercent = safeHeapUsedPercent();
        if (heapUsedPercent == UNKNOWN_HEAP_SAMPLE) {
            synchronized (this.RECOVERY_LOCK) {
                resetRecoveryStreak();
            }
            return;
        }

        if (getState() == RuntimeDegradedState.NORMAL) {
            if (heapUsedPercent >= configurations.RUNTIME_RESILIENCE_PRESSURE_HEAP_PERCENT)
                escalateTo(
                    RuntimeDegradedState.PRESSURE,
                    "heap probe: used " + heapUsedPercent + "% >= pressure threshold " + configurations.RUNTIME_RESILIENCE_PRESSURE_HEAP_PERCENT + "%"
                );

            return;
        }

        evaluateRecovery(heapUsedPercent, configurations);
    }

    private void sleepInterruptibly(
        long millis
    ) {
        try {
            Thread.sleep(millis);
        }
        catch (InterruptedException e) {
            // stop() interrupts the sleep — the loop condition re-checks
            // probeStopRequested and exits; spurious interrupts just
            // shorten one tick, which is harmless
            Thread.currentThread().interrupt();
        }
    }

    // SEAM RESOLUTION — never throws, never returns null; a failing
    // supplier degrades to the absent-module defaults so the probe
    // keeps ticking with documented safe values
    private RuntimeResilienceConfigurationsModule resolveConfigurations() {
        try {
            RuntimeResilienceConfigurationsModule configurations = this.configurationsSupplier.get();
            return configurations != null ? configurations : ABSENT_DEFAULTS;
        }
        catch (Throwable ignored) {
            return ABSENT_DEFAULTS;
        }
    }

    private CoreLifecycleState safeLifecycleState() {
        try {
            CoreLifecycleState state = this.lifecycleStateSupplier.get();
            // a-01 landed: the supplier is the ModuleManager mirror; a
            // null read (pre-bootstrap window) is treated as STARTED —
            // recovery gating only refuses the terminal shutdown states
            return state != null ? state : CoreLifecycleState.STARTED;
        }
        catch (Throwable ignored) {
            return CoreLifecycleState.STARTED;
        }
    }

    private long safeHeapUsedPercent() {
        try {
            return this.memoryProbe.heapUsedPercent();
        }
        catch (Throwable ignored) {
            return UNKNOWN_HEAP_SAMPLE;
        }
    }

    // INTERNAL TYPES
    // immutable (state, epoch) pair — the CAS domain of every
    // transition; epoch is an int per the c-01 spec (wraps only after
    // 2^31 upward transitions, unreachable in practice)
    private static final class DegradedSnapshot {

        private final RuntimeDegradedState state;
        private final int epoch;

        private DegradedSnapshot(
            RuntimeDegradedState state,
            int epoch
        ) {
            this.state = state;
            this.epoch = epoch;
        }
    }

    // heap-pressure probe seam — long heapUsedPercent() returning the
    // summed heap-pool used percentage (0..100+), or a negative value
    // when the sample is unavailable
    public interface MemoryPressureProbeInt {

        public long heapUsedPercent();
    }

    // default probe: MemoryMXBean/MemoryPoolMXBean MemoryUsage
    // getUsed()/getMax() summed over HEAP pools; allocation-cheap, no
    // logging, safe to call every probe tick under heap pressure
    public static final class DefaultMemoryPressureProbe implements MemoryPressureProbeInt {

        @Override
        public long heapUsedPercent() {
            try {
                long usedBytes = 0L;
                long maxBytes = 0L;

                for (MemoryPoolMXBean pool : ManagementFactory.getMemoryPoolMXBeans()) {
                    if (pool.getType() != MemoryType.HEAP)
                        continue;

                    MemoryUsage usage = pool.getUsage();
                    if (usage == null || usage.getMax() <= 0L)
                        continue;

                    usedBytes += usage.getUsed();
                    maxBytes += usage.getMax();
                }

                if (maxBytes <= 0L)
                    return UNKNOWN_HEAP_SAMPLE;

                return usedBytes * 100L / maxBytes;
            }
            catch (Throwable ignored) {
                return UNKNOWN_HEAP_SAMPLE;
            }
        }
    }
}
