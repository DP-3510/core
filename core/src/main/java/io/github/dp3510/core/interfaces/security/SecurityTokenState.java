package io.github.dp3510.core.interfaces.security;
// java
// mvn
// core
// sdk
// own

/**
 * Lifecycle state of a token issued by {@link LxTokenManagerInt}.
 *
 * <p>The audit-fixed tri-state: consumption of a single-use token is a
 * {@link #REVOKED} transition with a distinguishing detail, not a fourth
 * state.
 *
 * @since 2.0.0-beta
 */
public enum SecurityTokenState {
    /**
     * The token may authorize operations until revoked or expired.
     */
    ACTIVE,

    /**
     * The token was revoked (explicitly, by target sweep, or consumed as
     * single-use); its stored secret is wiped and no new authorizations
     * are possible.
     */
    REVOKED,

    /**
     * The token reached its expiry instant; its stored secret is wiped and
     * no new authorizations are possible.
     */
    EXPIRED
}
