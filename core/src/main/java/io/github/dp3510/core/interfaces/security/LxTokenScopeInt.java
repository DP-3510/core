package io.github.dp3510.core.interfaces.security;
// java
import java.util.Set;
// mvn
// core
// sdk
// own

/**
 * Per-token permitted-operation model: binds a token to a single target
 * security id and a set of {@link SecurityOperationKind} values it may
 * authorize on that target.
 *
 * <p>For tokens issued by the core token manager the stored scope is an
 * immutable snapshot taken at issuance; {@link #permits} may be invoked
 * outside the token manager's internal lock during
 * {@link LxTokenManagerInt#validateToken}.
 *
 * @since 2.0.0-beta
 */
public interface LxTokenScopeInt {

    /**
     * @return the single {@link LxModuleSecInt#getSecurityId()} this
     *         token is bound to
     */
    public String getTargetSecurityId();

    /**
     * @return the {@link SecurityOperationKind} values this token may
     *         authorize on the bound target
     */
    public Set<SecurityOperationKind> getPermittedOperations();

    /**
     * @param operation the operation kind to test
     * @param targetSecurityId the target the operation would run on
     * @return {@code true} when {@code targetSecurityId} equals the bound
     *         target AND {@code operation} is in the permitted set
     */
    public boolean permits(
        SecurityOperationKind operation,
        String targetSecurityId
    );
}
