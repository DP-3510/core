package io.github.dp3510.core.interfaces.security;
// java
// mvn
// core
// sdk
// own

/**
 * The issued token capability handle held by callers.
 *
 * <p>The token id is a public identifier and is NEVER the secret; the
 * proof material is reachable only through {@link #getSecret()} as
 * {@code char[]} copies. {@link #getState()} is a live-ish read via the
 * token manager — the authoritative state check always happens inside
 * {@link LxTokenManagerInt#validateToken}.
 *
 * @since 2.0.0-beta
 */
public interface LxTokenInt {

    /**
     * @return the public token identifier; NOT secret material
     */
    public String getTokenId();

    /**
     * @return the {@link LxTokenTypeInt#getTypeId()} this token was
     *         issued under
     */
    public String getTokenTypeId();

    /**
     * @return the caller-supplied owner recorded at issuance
     */
    public String getOwner();

    /**
     * @return the current {@link SecurityTokenState}; a live-ish read via
     *         the token manager — authoritative validation is performed
     *         inside {@link LxTokenManagerInt#validateToken}
     */
    public SecurityTokenState getState();

    /**
     * @return the issuance instant in microseconds since the epoch
     */
    public long getIssuedAtMicros();

    /**
     * @return the expiry instant in microseconds since the epoch, or
     *         {@code null} when the token has no expiry
     */
    public Long getExpiresAtMicros();

    /**
     * @return the {@link LxTokenScopeInt} binding this token to its
     *         target and permitted operations
     */
    public LxTokenScopeInt getScope();

    /**
     * @return the {@link LxTokenSecretInt} proof material; the secret is
     *         exposed only as {@code char[]} copies via
     *         {@link LxTokenSecretInt#useSecret}. During
     *         {@link LxTokenManagerInt#validateToken} this accessor is
     *         invoked outside the token manager's internal lock and its
     *         result is honored only if the record state/version is
     *         unchanged at the commit point.
     */
    public LxTokenSecretInt getSecret();
}
