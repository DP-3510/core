package io.github.dp3510.core.security;
// java
// mvn
// own
import io.github.dp3510.core.interfaces.security.LxTokenInt;
import io.github.dp3510.core.interfaces.security.LxTokenScopeInt;
import io.github.dp3510.core.interfaces.security.LxTokenSecretInt;
import io.github.dp3510.core.interfaces.security.SecurityTokenState;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// AUD-002 TOK-01 / D-SEC-4: the issued token capability handle callers
// hold. It is a SNAPSHOT of id/type/owner/scope/expiry plus its own
// TokenSecretModule holding a defensive COPY of the proof material —
// the secret is reachable only as char[] copies through
// LxTokenSecretInt.useSecret, never as a String and never as the live
// record array. getState() is a live-ish read: when a TokenStateSource
// back-reference is wired (TokenManagerModule, TOK-03) it peeks the
// authoritative record state; otherwise it falls back to the cached
// snapshot. The authoritative state check always happens inside
// LxTokenManagerInt.validateToken — a forged handle with a copied id
// but no matching secret copy fails validation by construction.
public class TokenModule implements LxTokenInt {

    // VARIABLES
    private final String TOKEN_ID;
    private final String TOKEN_TYPE_ID;
    private final String OWNER;
    private final LxTokenScopeInt SCOPE;
    private final long ISSUED_AT_MICROS;
    private final Long EXPIRES_AT_MICROS;
    private final TokenSecretModule SECRET;
    private final TokenStateSource STATE_SOURCE;
    private final boolean PRIVILEGED_TYPE_TOKEN;
    private volatile SecurityTokenState STATE;

    // CONSTRUCTORS
    // package-private: handles are minted only by the token manager
    // (same package) so issuance stays the single linearized path
    TokenModule(
        String tokenId,
        String tokenTypeId,
        String owner,
        SecurityTokenState state,
        long issuedAtMicros,
        Long expiresAtMicros,
        LxTokenScopeInt scope,
        char[] secret,
        TokenStateSource stateSource,
        boolean privilegedTypeToken
    ) {
        this.TOKEN_ID = tokenId;
        this.TOKEN_TYPE_ID = tokenTypeId;
        this.OWNER = owner;
        this.STATE = state;
        this.ISSUED_AT_MICROS = issuedAtMicros;
        this.EXPIRES_AT_MICROS = expiresAtMicros;
        this.SCOPE = scope;
        this.SECRET = new TokenSecretModule(secret);
        this.STATE_SOURCE = stateSource;
        // FSR-03 F1: stamped by the issuing manager from the
        // registration-channel binding — never from type self-declared
        // SPI — so the registry capability boundary can trust it on
        // this concrete handle type alone
        this.PRIVILEGED_TYPE_TOKEN = privilegedTypeToken;
    }

    // GETTERS & SETTERS
    @Override
    public String getTokenId() { return this.TOKEN_ID; }

    @Override
    public String getTokenTypeId() { return this.TOKEN_TYPE_ID; }

    @Override
    public String getOwner() { return this.OWNER; }

    @Override
    public SecurityTokenState getState() {
        try {
            // live-ish read via the manager peek when wired; the cached
            // snapshot is the issuance-time fallback — the manager
            // never rewrites it, so a wired STATE_SOURCE is the only
            // channel that observes post-issuance transitions
            if (this.STATE_SOURCE != null) {
                SecurityTokenState peeked = this.STATE_SOURCE.peekState(this.TOKEN_ID);
                if (peeked != null)
                    return peeked;
            }

            return this.STATE;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while reading the token state [" + this.TOKEN_ID + "].", e);
            return this.STATE;
        }
    }

    @Override
    public long getIssuedAtMicros() { return this.ISSUED_AT_MICROS; }

    @Override
    public Long getExpiresAtMicros() { return this.EXPIRES_AT_MICROS; }

    @Override
    public LxTokenScopeInt getScope() { return this.SCOPE; }

    @Override
    public LxTokenSecretInt getSecret() { return this.SECRET; }

    // FSR-03 F1 capability stamp: true only when the issuing manager
    // bound this token's type id through the privileged registration
    // channel (registerPrivilegedTokenType). Concrete-class read — a
    // foreign LxTokenInt implementation cannot mint TokenModule
    // handles (package-private ctor), so the stamp cannot be forged;
    // protected registries require it IN ADDITION to the scope check
    public boolean isPrivilegedTypeToken() { return this.PRIVILEGED_TYPE_TOKEN; }

    // VALIDATORS

    // OTHER
    // package-private lifecycle helpers for TokenManagerModule (same
    // package): setState refreshes the cached snapshot (currently
    // unused — live reads go through the TokenStateSource peek) and
    // clearSecret() wipes the handle-side secret copy. clearSecret()
    // runs on EVERY terminal transition (revoke/expire/consume)
    // because TokenManagerModule tracks issued handles weakly and
    // wipes them inside TOKEN_LOCK; the record's master copy is wiped
    // separately under the same hold
    void setState(
        SecurityTokenState state
    ) {
        this.STATE = state;
    }

    void clearSecret() {
        this.SECRET.clear();
    }

    // TOOLS
    // package-private seam implemented by TokenManagerModule: a cheap
    // monitor-free state peek returning null when the record is absent
    // or unreadable, so getState() never pays a ProcessingResult/log
    // emission per read
    interface TokenStateSource {

        SecurityTokenState peekState(
            String tokenId
        );
    }
}
