package io.github.dp3510.core.interfaces.security;
// java
// mvn
// core
// sdk
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

/**
 * Extensible token-type SPI: issuance rules, active-token limits, secret
 * length, default TTL, single-use flag, issuance-time scope validation,
 * and a usage-time authorization hook.
 *
 * <p>User-defined token types are first-class: any consumer registers a
 * type through {@link LxTokenManagerInt#registerTokenType} and then
 * issues tokens through the same {@link LxTokenManagerInt#issueToken};
 * issuance rules, tracking, revocation, limits, expiration, scope and
 * owner validation, audit, and {@code char[]} sanitization are inherited
 * uniformly.
 *
 * @since 2.0.0-beta
 */
public interface LxTokenTypeInt {

    /**
     * @return the stable identifier of this token type
     */
    public String getTypeId();

    /**
     * @return the maximum number of concurrently ACTIVE tokens of this
     *         type; {@code <= 0} means unlimited
     */
    public int getMaxActiveTokens();

    /**
     * @return the secret length in characters; {@code <= 0} means the
     *         token manager default (32)
     */
    public int getSecretLengthChars();

    /**
     * @return the default token lifetime in microseconds, or {@code null}
     *         when issued tokens have no expiry by default
     */
    public Long getDefaultTtlMicros();

    /**
     * @return {@code true} when a token of this type is consumed
     *         (transitioned to {@link SecurityTokenState#REVOKED} with a
     *         consumption detail) on its first successful
     *         {@link LxTokenManagerInt#validateToken}
     */
    public boolean isSingleUse();

    /**
     * Issuance-channel policy (FSR-03 / SEC-004): {@code true} — the
     * default — allows tokens of this type to be minted through the
     * public {@link LxTokenManagerInt#issueToken} path; {@code false}
     * restricts issuance to the token manager implementation's
     * privileged channel (the composition root), so in-process callers
     * holding only the {@link LxTokenManagerInt} surface cannot mint
     * credentials of this type.
     *
     * <p>The value is read ONCE at {@link LxTokenManagerInt#registerTokenType}
     * registration and bound into the registration holder, exactly like
     * the other cheap policy scalars — a type returning different values
     * per call sees the registration-time verdict.
     *
     * @return {@code true} when public issuance is permitted
     */
    public default boolean isPubliclyIssuable() {
        return true;
    }

    /**
     * Issuance-time scope validation: the target must exist and the
     * operations must be sane for this type.
     *
     * @param scope the candidate {@link LxTokenScopeInt}
     * @return {@code true} when the scope is acceptable; an error
     *         {@link ProcessingResult} when rejected
     */
    public ProcessingResult<Boolean> validateScope(
        LxTokenScopeInt scope
    );

    /**
     * Usage-time policy hook evaluated during
     * {@link LxTokenManagerInt#validateToken} after scope checks pass;
     * may return {@code null} data or rely on the default scope-only
     * decision.
     *
     * <p>Accuracy contract: the token manager invokes this hook OUTSIDE
     * its internal lock during {@code validateToken}; implementations
     * may block (only their own call stalls) but MUST NOT assume
     * atomicity with the validation commit — the manager revalidates
     * the token record's identity, state and version epoch under its
     * lock before honoring the verdict, so a concurrent lifecycle
     * transition denies the validation regardless of this hook's
     * result.
     *
     * @param token the token being validated
     * @param operation the operation kind being authorized
     * @param targetSecurityId the target the operation would run on
     * @return {@code true} when the use is authorized; an error
     *         {@link ProcessingResult} when denied
     */
    public ProcessingResult<Boolean> authorizeUse(
        LxTokenInt token,
        SecurityOperationKind operation,
        String targetSecurityId
    );
}
