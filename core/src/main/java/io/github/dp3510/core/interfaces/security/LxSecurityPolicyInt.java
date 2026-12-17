package io.github.dp3510.core.interfaces.security;
// java
// mvn
// core
// sdk
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

/**
 * Pluggable security-policy SPI: decides whether a presented
 * {@code authorization} credential may perform a given
 * {@link SecurityOperationKind} on a given {@link LxModuleSecInt} target.
 *
 * <p>An {@link LxModuleSecInt} implementation owns a policy instance (or
 * {@code null}, which implies {@link ModuleProtectionState#UNPROTECTED}
 * semantics) and delegates every {@link LxModuleSecInt#checkPermission}
 * decision to it. The infrastructure token manager is one possible
 * credential validator behind a policy, not the contract itself; policies
 * may understand any credential type ({@link LxTokenInt} for token
 * policies, {@code null} for open policies) and may deny with
 * {@link io.github.dp3510.core.tools.debugging.LogStatus#SECURITY} or
 * {@link io.github.dp3510.core.tools.debugging.LogStatus#WARNING}.
 *
 * @since 2.0.0-beta
 */
public interface LxSecurityPolicyInt {

    /**
     * @return the stable identifier of this policy
     */
    public String getPolicyId();

    /**
     * Decides whether {@code authorization} (any credential type the
     * policy understands) may perform {@code operation} on {@code target}.
     *
     * @param operation the gated operation kind
     * @param target the protected object the operation is attempted on
     * @param authorization the presented credential, or {@code null}
     *        when none is presented
     * @return {@code true} when the operation is authorized; an error
     *         {@link ProcessingResult} when denied — the caller MUST NOT
     *         execute the operation on an error result
     */
    public ProcessingResult<Boolean> authorize(
        SecurityOperationKind operation,
        LxModuleSecInt target,
        Object authorization
    );
}
