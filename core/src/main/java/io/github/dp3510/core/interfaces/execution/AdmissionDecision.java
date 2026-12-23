package io.github.dp3510.core.interfaces.execution;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

/**
 * Allocation-free admission decision (lifecycle-hardening c-03): the
 * result type of {@link LxAdmissionPolicyInt#evaluate} and
 * {@link LxAdmissionPolicyInt#evaluateWithDefer}. The ADMIT path
 * returns the shared {@link #ADMIT} singleton; every rejection kind
 * returns a per-kind {@link AdmissionRejection} SINGLETON created once
 * — {@code evaluate} never allocates on ANY path (no
 * {@link ProcessingResult} construction, no logging, no I/O), so it is
 * safe to call under heap exhaustion on every submit/dispatch.
 *
 * <p>Callers that must surface a {@link ProcessingResult} error (e.g.
 * {@code WorkerPoolInt.submit}, {@code startCommand},
 * {@code CommandInputStreamModule.writeLine}) construct their result at
 * THEIR boundary — rejection is the rare path and that allocation is
 * acceptable and stays outside the hot ADMIT path.
 *
 * @since 2.0.0
 */
public abstract class AdmissionDecision {

    /**
     * The shared admit singleton — the ONLY value {@code evaluate}
     * returns for admitted work; compare with {@code ==} or
     * {@link #isAdmitted()}.
     */
    public static final AdmissionDecision ADMIT = new AdmissionDecision() {
    };

    private AdmissionDecision() {
    }

    /**
     * @return {@code true} only for the {@link #ADMIT} singleton
     */
    public boolean isAdmitted() {
        return this == ADMIT;
    }

    /**
     * @return the {@link RejectionKind} for a rejection decision, or
     *         {@code null} for {@link #ADMIT}
     */
    public RejectionKind getRejectionKind() {
        return null;
    }

    /**
     * @return the preallocated constant reason string for a rejection
     *         decision, or {@code null} for {@link #ADMIT}
     */
    public String getRejectionReason() {
        return null;
    }

    /**
     * Rejection taxonomy (lifecycle-hardening c-03, R2-3): every kind
     * maps to exactly ONE preallocated {@link AdmissionRejection}
     * singleton so even EMERGENCY-path rejects allocate nothing.
     */
    public enum RejectionKind {
        /** Degraded state (PRESSURE/EMERGENCY) or a lifecycle state that does not accept new work. */
        DEGRADED,
        /** Core lifecycle is SHUTTING_DOWN / TERMINATED / FAILED. */
        SHUTTING_DOWN,
        /** The policy itself failed internally (fail-closed for non-control-plane work). */
        POLICY,
        /** A bounded PRESSURE defer elapsed without the state recovering. */
        DEFER_TIMEOUT,
        /** The calling thread was interrupted while deferring. */
        INTERRUPTED
    }

    /**
     * A rejection decision: immutable, per-kind singleton, carrying a
     * compile-time-constant reason string. Instances are created once
     * as {@code static final} fields — {@code evaluate} returns the
     * singleton, never {@code new}.
     */
    public static final class AdmissionRejection extends AdmissionDecision {

        // CONSTANTS — preallocated reason strings (compile-time
        // constants; the rejection path must stay allocation-free even
        // under EMERGENCY heap exhaustion)
        private static final String REASON_DEGRADED =
            "admission rejected: the runtime is degraded or its lifecycle does not accept new work";
        private static final String REASON_SHUTTING_DOWN =
            "admission rejected: the core lifecycle is shutting down or already terminated";
        private static final String REASON_POLICY =
            "admission rejected by the admission policy";
        private static final String REASON_DEFER_TIMEOUT =
            "admission rejected: the bounded degraded-state defer elapsed without recovery";
        private static final String REASON_INTERRUPTED =
            "admission rejected: the deferred admission wait was interrupted";

        // per-kind singletons — created once at class init
        public static final AdmissionRejection DEGRADED =
            new AdmissionRejection(RejectionKind.DEGRADED, REASON_DEGRADED);
        public static final AdmissionRejection SHUTTING_DOWN =
            new AdmissionRejection(RejectionKind.SHUTTING_DOWN, REASON_SHUTTING_DOWN);
        public static final AdmissionRejection POLICY =
            new AdmissionRejection(RejectionKind.POLICY, REASON_POLICY);
        public static final AdmissionRejection DEFER_TIMEOUT =
            new AdmissionRejection(RejectionKind.DEFER_TIMEOUT, REASON_DEFER_TIMEOUT);
        public static final AdmissionRejection INTERRUPTED =
            new AdmissionRejection(RejectionKind.INTERRUPTED, REASON_INTERRUPTED);

        private final RejectionKind kind;
        private final String reason;

        private AdmissionRejection(
            RejectionKind kind,
            String reason
        ) {
            this.kind = kind;
            this.reason = reason;
        }

        @Override
        public RejectionKind getRejectionKind() {
            return this.kind;
        }

        @Override
        public String getRejectionReason() {
            return this.reason;
        }

        @Override
        public String toString() {
            return "AdmissionRejection{" + this.kind + ": " + this.reason + "}";
        }
    }
}
