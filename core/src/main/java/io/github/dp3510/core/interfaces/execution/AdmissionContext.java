package io.github.dp3510.core.interfaces.execution;
// java
// mvn
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.core.RuntimeDegradedState;
import io.github.dp3510.core.interfaces.runtime.LxDegradedModeInt;
import io.github.dp3510.core.lifecycle.CoreLifecycleState;

/**
 * Immutable point-in-time snapshot handed to
 * {@link LxAdmissionPolicyInt#evaluate} (lifecycle-hardening c-03).
 * Carries everything the policy needs so evaluation itself performs
 * only volatile/field reads — no registry lookups, no logging, no I/O.
 *
 * <p>Construct via {@link #snapshot(String, String, boolean)} at the
 * gate call site (one small allocation per admitted-or-rejected
 * decision input — the allocation-free guarantee covers the DECISION
 * path inside {@code evaluate}, which returns singletons and never
 * constructs a {@code ProcessingResult}).
 *
 * @since 2.0.0
 */
public final class AdmissionContext {

    // WORK-KIND vocabulary (pinned by the c-03 spec)
    public static final String WORK_KIND_WORKLOAD = "WORKLOAD";
    public static final String WORK_KIND_TERMINAL_COMMAND = "TERMINAL_COMMAND";
    // INTENTIONALLY RESERVED (prod-audit L-4): the default admission
    // policy sheds this kind under PRESSURE like WORKLOAD, but NO core
    // caller currently consults it — NetworkRequestSenderModule
    // deliberately opts out of LxAdmissionPolicyInt (see its
    // ADMISSION-CONTROL EXEMPTION note: bootstrap fetches run under
    // planner-A gating and EMERGENCY only latches post-bootstrap).
    // The kind stays in the vocabulary + policy table so embedders
    // that DO gate egress can pass it; wiring a core caller is a
    // deliberate future decision, not an omission
    public static final String WORK_KIND_NETWORK_REQUEST = "NETWORK_REQUEST";
    public static final String WORK_KIND_INTERNAL = "INTERNAL";

    private final RuntimeDegradedState degradedState;
    private final CoreLifecycleState lifecycleState;
    private final String workKind;
    private final String workId;
    private final boolean controlPlane;

    public AdmissionContext(
        RuntimeDegradedState degradedState,
        CoreLifecycleState lifecycleState,
        String workKind,
        String workId,
        boolean controlPlane
    ) {
        this.degradedState = degradedState;
        this.lifecycleState = lifecycleState;
        this.workKind = workKind;
        this.workId = workId;
        this.controlPlane = controlPlane;
    }

    /**
     * Captures the CURRENT degraded + lifecycle state through
     * {@link ModuleManager} — the degraded state resolves through the
     * polymorphic {@link LxDegradedModeInt} seam and falls back to the
     * legacy {@code OUT_OF_MEMORY_DETECTED} boolean when no degraded
     * module is registered (same absent-module semantics as the shed
     * guards); the lifecycle state is the a-01
     * {@link ModuleManager#getCoreLifecycleState()} volatile mirror.
     *
     * @param workKind one of the {@code WORK_KIND_*} constants
     * @param workId caller-chosen work identifier (may be {@code null})
     * @param controlPlane {@code true} only for caller-side-classified
     *        control-plane work (gc/stats/shutdown/help) — NEVER
     *        command-supplied metadata
     */
    public static AdmissionContext snapshot(
        String workKind,
        String workId,
        boolean controlPlane
    ) {
        return new AdmissionContext(
            resolveDegradedState(),
            ModuleManager.getCoreLifecycleState(),
            workKind,
            workId,
            controlPlane
        );
    }

    private static RuntimeDegradedState resolveDegradedState() {
        try {
            LxDegradedModeInt degradedMode = ModuleManager.getDegradedMode();

            if (degradedMode != null)
                return degradedMode.getState();

            // absent degraded module — mirror the shed-guard fallback:
            // the legacy boolean maps to EMERGENCY (maximum shedding)
            return ModuleManager.isOutOfMemoryDetected()
                ? RuntimeDegradedState.EMERGENCY
                : RuntimeDegradedState.NORMAL;
        }
        catch (RuntimeException e) {
            // a broken degraded-mode module must not break admission —
            // fail toward shedding, never toward silent admit
            return RuntimeDegradedState.EMERGENCY;
        }
    }

    // GETTERS
    public RuntimeDegradedState getDegradedState() { return this.degradedState; }
    public CoreLifecycleState getLifecycleState() { return this.lifecycleState; }
    public String getWorkKind() { return this.workKind; }
    public String getWorkId() { return this.workId; }
    public boolean isControlPlane() { return this.controlPlane; }
}
