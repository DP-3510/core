package io.github.dp3510.core.security;
// java
// mvn
// own
import io.github.dp3510.core.interfaces.security.SecurityTokenState;

/**
 * Operation kind of a {@link TokenOperationEvent}: one value per token
 * lifecycle entry point so audit consumers can classify every token
 * change without parsing the message text.
 *
 * @since 2.0.0-beta
 */
public enum TokenOperationKind {

    // TOKEN LIFECYCLE (TokenManagerModule)
    /** {@code issueToken(...)} capability mint. */
    TOKEN_ISSUED,
    /** {@code registerTokenType(...)} type-policy registration. */
    TOKEN_TYPE_REGISTERED,
    /** {@code validateToken(...)} successful authorization. */
    TOKEN_VALIDATED,
    /** {@code validateToken(...)} denied authorization (scope, state,
     *  type policy or secret mismatch). */
    TOKEN_VALIDATION_DENIED,
    /** {@code revokeToken(...)} / {@code revokeTokensForTarget(...)}
     *  revocation transition. */
    TOKEN_REVOKED,
    /** Lazy or swept {@code ACTIVE -> EXPIRED} transition. */
    TOKEN_EXPIRED,
    /** Single-use token consumed by a successful validation
     *  (revocation with a distinguishing detail, not a fourth state). */
    TOKEN_CONSUMED;

    // HELPERS — outcome-derived states shared by the emitters
    // resulting token state for a successful outcome; null for failed
    // outcomes and for operations that carry no state transition
    public SecurityTokenState stateOnSuccess(
        boolean success
    ) {
        if (!success)
            return null;

        if (this == TOKEN_ISSUED || this == TOKEN_VALIDATED)
            return SecurityTokenState.ACTIVE;

        if (this == TOKEN_REVOKED || this == TOKEN_CONSUMED)
            return SecurityTokenState.REVOKED;

        if (this == TOKEN_EXPIRED)
            return SecurityTokenState.EXPIRED;

        return null;
    }

}
