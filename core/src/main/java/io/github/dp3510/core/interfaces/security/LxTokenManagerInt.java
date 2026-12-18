package io.github.dp3510.core.interfaces.security;
// java
import java.util.Set;
// mvn
// core
// sdk
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

/**
 * Centralized token issuance, tracking, validation, and revocation
 * surface.
 *
 * <p>All lifecycle transitions are linearized under the implementation's
 * single token lock: the active-token limit check and record insert in
 * {@link #issueToken} are one atomic section; {@link #revokeToken} and
 * {@link #revokeTokensForTarget} transition {@code ACTIVE -&gt;
 * REVOKED} and wipe the record secret inside the same lock that
 * {@link #validateToken} uses for its state check — whoever acquires the
 * lock first wins, so revocation blocks NEW authorizations after the
 * linearization point but never yanks in-flight work.
 *
 * <p>Expiration is lazy: an expired {@code ACTIVE} record transitions to
 * {@link SecurityTokenState#EXPIRED} with secret wipe on the next state
 * read, validation, issuance, or {@link #sweepExpiredTokens} pass.
 * Revoked and expired records release their active-token slot
 * automatically.
 *
 * @since 2.0.0-beta
 */
public interface LxTokenManagerInt {

    // TOKEN TYPES
    /**
     * Registers a token type. Re-registration of an existing
     * {@link LxTokenTypeInt#getTypeId()} is an implementation-defined
     * rejection.
     *
     * @param type the token type to register
     * @return {@code true} on success; an error {@link ProcessingResult}
     *         when the type is invalid or already registered
     */
    public ProcessingResult<Boolean> registerTokenType(
        LxTokenTypeInt type
    );

    /**
     * @param typeId the token type identifier
     * @return the registered {@link LxTokenTypeInt}; an error
     *         {@link ProcessingResult} when no such type is registered
     */
    public ProcessingResult<LxTokenTypeInt> requireTokenType(
        String typeId
    );

    // ISSUANCE
    /**
     * Issues a token in two phases: ALL user SPI — the scope
     * normalization getters (snapshot built FIRST),
     * {@link LxTokenTypeInt#validateScope} evaluated on that snapshot,
     * and {@link LxTokenTypeInt#getMaxActiveTokens} — runs
     * OUTSIDE the token lock; inside the lock only the holder-identity
     * recheck, the lazy expiry pass, the atomic active-count check +
     * record insert, secret generation and handle build remain. ANY
     * failure after insert removes the record and wipes both secret
     * copies — failed issuance leaves no partial token.
     *
     * @param tokenTypeId the registered token type
     * @param owner the caller-supplied owner recorded verbatim
     * @param scope the {@link LxTokenScopeInt} binding target and
     *        permitted operations
     * @return the issued {@link LxTokenInt}; an error
     *         {@link ProcessingResult} when issuance is rejected —
     *         including when the type's
     *         {@link LxTokenTypeInt#isPubliclyIssuable()} is
     *         {@code false} (privileged types mint only through the
     *         implementation's composition-root channel)
     */
    public ProcessingResult<LxTokenInt> issueToken(
        String tokenTypeId,
        String owner,
        LxTokenScopeInt scope
    );

    // REVOCATION
    /**
     * Transitions a token {@code ACTIVE -&gt; REVOKED} and wipes its
     * record secret inside the token lock; this is the linearization
     * point for "new authorizations". The revoker must equal the token
     * owner or be a registered privileged revoker string (composition
     * root).
     *
     * @param tokenId the public token identifier
     * @param revoker the revoking principal
     * @return {@code true} on success; an error {@link ProcessingResult}
     *         when the token is absent, not ACTIVE, or the revoker is
     *         not permitted
     */
    public ProcessingResult<Boolean> revokeToken(
        String tokenId,
        String revoker
    );

    /**
     * Revokes every ACTIVE token bound to {@code targetSecurityId}; same
     * linearization and revoker rules as {@link #revokeToken}.
     *
     * @param targetSecurityId the {@link LxModuleSecInt#getSecurityId()}
     *        whose tokens are revoked
     * @param revoker the revoking principal
     * @return {@code true} on success; an error {@link ProcessingResult}
     *         when the revoker is not permitted
     */
    public ProcessingResult<Boolean> revokeTokensForTarget(
        String targetSecurityId,
        String revoker
    );

    // VALIDATION
    /**
     * Full validation pipeline: record exists → state ACTIVE and not
     * expired (lazy expiry transition) → scope permits
     * {@code (operation, targetSecurityId)} → type
     * {@link LxTokenTypeInt#authorizeUse} passes → constant-time secret
     * match against the presented handle → single-use consume when the
     * type requires it. Emits {@code TOKEN_VALIDATED} /
     * {@code TOKEN_VALIDATION_DENIED} audit events post-lock.
     *
     * <p>Accuracy contract: all user SPI —
     * {@link LxTokenTypeInt#authorizeUse} and the presented handle's
     * {@link LxTokenInt#getSecret}/{@link LxTokenSecretInt#useSecret} —
     * runs OUTSIDE the token lock in a lock-free preview; the commit
     * inside the lock re-verifies the record identity, state and
     * version epoch before honoring the verdicts, so a concurrent
     * lifecycle transition denies the validation as
     * {@code state-changed}.
     *
     * @param token the presented {@link LxTokenInt} handle
     * @param operation the {@link SecurityOperationKind} being
     *        authorized
     * @param targetSecurityId the target the operation would run on
     * @return {@code true} when authorized; an error
     *         {@link ProcessingResult} on any denial — the operation
     *         MUST NOT execute
     */
    public ProcessingResult<Boolean> validateToken(
        LxTokenInt token,
        SecurityOperationKind operation,
        String targetSecurityId
    );

    // STATE & MAINTENANCE
    /**
     * @param tokenId the public token identifier
     * @return the current {@link SecurityTokenState} (performing the
     *         lazy expiry transition when due); an error
     *         {@link ProcessingResult} when no such token exists
     */
    public ProcessingResult<SecurityTokenState> getTokenState(
        String tokenId
    );

    /**
     * @param tokenTypeId the token type identifier
     * @return the number of records in {@link SecurityTokenState#ACTIVE}
     *         state that are not expired
     */
    public int getActiveTokenCount(
        String tokenTypeId
    );

    /**
     * @param state the state filter
     * @return the token ids in the given state, in registration order
     */
    public Set<String> getTokenIds(
        SecurityTokenState state
    );

    /**
     * Explicit lazy-expiry maintenance: transitions every expired
     * {@code ACTIVE} record to {@link SecurityTokenState#EXPIRED} with
     * secret wipe under the token lock.
     *
     * @return the number of tokens transitioned to EXPIRED
     */
    public ProcessingResult<Integer> sweepExpiredTokens();
}
