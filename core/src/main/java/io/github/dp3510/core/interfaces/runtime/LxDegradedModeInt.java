package io.github.dp3510.core.interfaces.runtime;
// java
// mvn
// own
import io.github.dp3510.core.core.RuntimeDegradedState;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

/**
 * Degraded-mode contract (lifecycle-hardening c-01): the polymorphic
 * surface behind {@code ModuleManager.getDegradedMode()} through which
 * the runtime's memory-pressure state machine
 * ({@link RuntimeDegradedState}: {@code NORMAL -> PRESSURE ->
 * EMERGENCY} plus graded recovery) is observed and driven. The default
 * implementation is {@code RuntimeDegradedModeControllerModule};
 * L1/L2 layers may substitute their own policy through the standard
 * typed-module replace path.
 *
 * <p><b>Trust bound (pinned):</b> {@link #reportMemoryPressure(String)},
 * {@link #reportOutOfMemory(String, OutOfMemoryError)} and
 * {@link #transitionTo(RuntimeDegradedState, String)} with an upward
 * target are intentionally UNAUTHENTICATED — any in-JVM caller can
 * force degradation (same trust bound as
 * {@code ModuleManager.setOutOfMemoryDetected}, audit F44). This is
 * deliberate: the JVM is a single trust domain and degradation is the
 * SAFE direction (it only sheds work). DOWNGRADES are different — they
 * are controller-only, reachable solely through the probe's
 * epoch-guarded recovery path; no public API performs a downgrade.
 * {@link #transitionTo(RuntimeDegradedState, String)} rejects every
 * downward target, and {@link #requestRecoveryEvaluation()} can only
 * step down after the configured number of CONSECUTIVE qualifying
 * heap samples inside an unchanged epoch — a single call can never
 * resume a degraded runtime by itself.
 *
 * <p>{@link #getState()} and {@link #isDegraded()} MUST be
 * allocation-free volatile reads — shed guards call them on hot paths
 * under real heap exhaustion (T-0002 spirit: no
 * {@link ProcessingResult} construction inside the state check).
 *
 * @since 2.0.0
 */
public interface LxDegradedModeInt {

    /**
     * @return the current {@link RuntimeDegradedState}; a single
     *         volatile read, allocation-free, never blocks on the
     *         recovery probe
     */
    public RuntimeDegradedState getState();

    /**
     * @return {@code true} when {@link #getState()} is not
     *         {@link RuntimeDegradedState#NORMAL}; allocation-free
     */
    public boolean isDegraded();

    /**
     * MANUAL pressure producer hook: drives the state machine toward
     * {@link RuntimeDegradedState#PRESSURE}. This is NOT the automatic
     * path — the controller's bounded heap-probe daemon is the sole
     * AUTOMATIC producer of PRESSURE. Documented callers are components
     * that detect pressure without an {@link OutOfMemoryError} (for
     * example worker-pool rejection storms or file-sink saturation
     * counters); no caller is required for correctness.
     *
     * <p>Unauthenticated per the trust bound above: upward transitions
     * are always permitted and bump the recovery epoch, voiding any
     * in-flight recovery streak.
     *
     * @param context free-text description of the pressure source
     *        (may be {@code null})
     * @return a {@link ProcessingResult} whose data is the degraded
     *         flag after the call
     */
    public ProcessingResult<Boolean> reportMemoryPressure(
        String context
    );

    /**
     * Reports a caught {@link OutOfMemoryError} and drives the state
     * machine to {@link RuntimeDegradedState#EMERGENCY}. The default
     * implementation delegates to
     * {@code RuntimeDegradedModeModule.reportOutOfMemory}, which owns
     * the one-report-per-EMERGENCY-entry bound and the preallocated
     * emergency fallbacks.
     *
     * <p>Unauthenticated per the trust bound above.
     *
     * @param context free-text description of the operation that OOM'd
     *        (may be {@code null})
     * @param error the caught {@link OutOfMemoryError}
     * @return the bounded {@link ProcessingResult} produced by the
     *         emergency-report path
     */
    public ProcessingResult<Boolean> reportOutOfMemory(
        String context,
        OutOfMemoryError error
    );

    /**
     * Performs ONE recovery-evaluation step: samples the injected heap
     * probe and, when the used percentage stays below the configured
     * recovery threshold, advances the epoch-guarded consecutive-probe
     * streak; reaching the configured streak length steps the state down
     * exactly one level. The production driver is the controller's own
     * probe daemon — external callers may invoke this as an additional
     * evaluation but a single call can never downgrade by itself.
     *
     * <p>Recovery evaluations are REFUSED while the core lifecycle
     * reports {@code SHUTTING_DOWN}, {@code TERMINATED} or
     * {@code FAILED}: degraded state never clears automatically during
     * shutdown — resource release must not depend on heap recovery.
     *
     * @return a {@link ProcessingResult} whose data is the degraded
     *         flag after the evaluation
     */
    public ProcessingResult<Boolean> requestRecoveryEvaluation();

    /**
     * Guarded transition request. Upward targets
     * ({@link RuntimeDegradedState#PRESSURE} /
     * {@link RuntimeDegradedState#EMERGENCY} from a lower state) are
     * applied immediately — monotonic upward, epoch-bumping, never
     * skipping DOWN. Downward targets are ALWAYS rejected: downgrades
     * are controller-only, reachable solely through the probe's
     * epoch-guarded recovery path (see the trust bound in the class
     * javadoc). A same-state request is an idempotent success.
     *
     * @param target the requested target state
     * @param reason free-text reason recorded in the transition log
     *        (may be {@code null})
     * @return success with the reached {@link RuntimeDegradedState};
     *         an error {@link ProcessingResult} for {@code null}
     *         targets or any downward request
     */
    public ProcessingResult<RuntimeDegradedState> transitionTo(
        RuntimeDegradedState target,
        String reason
    );
}
