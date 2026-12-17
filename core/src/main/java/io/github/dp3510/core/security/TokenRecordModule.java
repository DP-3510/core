package io.github.dp3510.core.security;
// java
import java.util.Arrays;
// mvn
// own
import io.github.dp3510.core.interfaces.security.LxTokenScopeInt;
import io.github.dp3510.core.interfaces.security.SecurityTokenState;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// AUD-002 TOK-01 / D-SEC-4: the STORED token record — the single source
// of truth for lifecycle, held as the payload of a keyed entry in the
// token store registry (TokenManagerModule, TOK-03). Parallel to
// TokenModule but for the manager's store: immutable id/type/owner/
// scope/timestamps plus a volatile STATE and the master char[] SECRET.
// The master array is package-private and NEVER exposed outside this
// package: copySecret() hands out defensive copies for handle
// construction, secretForValidation() is the raw array reserved for
// the constant-time compare inside TOKEN_LOCK, and wipeSecret() is the
// terminal Arrays.fill on revoke/expire/consume/failed-issuance.
public class TokenRecordModule {

    // VARIABLES
    private final String TOKEN_ID;
    private final String TOKEN_TYPE_ID;
    private final String OWNER;
    private final LxTokenScopeInt SCOPE;
    private final long ISSUED_AT_MICROS;
    private final Long EXPIRES_AT_MICROS;
    private final char[] SECRET;
    private volatile SecurityTokenState STATE;

    // CONSTRUCTORS
    // package-private: records are created only by the token manager's
    // issuance path so the master secret never leaves the package
    TokenRecordModule(
        String tokenId,
        String tokenTypeId,
        String owner,
        SecurityTokenState state,
        long issuedAtMicros,
        Long expiresAtMicros,
        LxTokenScopeInt scope,
        char[] secret
    ) {
        this.TOKEN_ID = tokenId;
        this.TOKEN_TYPE_ID = tokenTypeId;
        this.OWNER = owner;
        this.STATE = state;
        this.ISSUED_AT_MICROS = issuedAtMicros;
        this.EXPIRES_AT_MICROS = expiresAtMicros;
        this.SCOPE = scope;
        this.SECRET = secret == null ? new char[0] : Arrays.copyOf(secret, secret.length);
    }

    // GETTERS & SETTERS
    public String getTokenId() { return this.TOKEN_ID; }
    public String getTokenTypeId() { return this.TOKEN_TYPE_ID; }
    public String getOwner() { return this.OWNER; }
    public LxTokenScopeInt getScope() { return this.SCOPE; }
    public long getIssuedAtMicros() { return this.ISSUED_AT_MICROS; }
    public Long getExpiresAtMicros() { return this.EXPIRES_AT_MICROS; }

    // the record's own lifecycle state; live-ish reads on the issued
    // handle go through TokenModule.getState() -> TokenStateSource
    public SecurityTokenState getState() { return this.STATE; }

    // VALIDATORS

    // OTHER
    // package-private lifecycle transition under the caller's TOKEN_LOCK
    // linearization; no validation here — the manager decides which
    // transitions are legal
    void setState(
        SecurityTokenState state
    ) {
        this.STATE = state;
    }

    // defensive copy for handle construction: the issued TokenModule
    // receives its own independent proof material
    char[] copySecret() {
        return Arrays.copyOf(this.SECRET, this.SECRET.length);
    }

    // raw master array for the constant-time secret compare inside
    // TOKEN_LOCK only — never returned to callers, never logged
    char[] secretForValidation() {
        return this.SECRET;
    }

    // terminal wipe on revoke/expire/consume/failed-issuance; idempotent
    // by nature (filling an already-zeroed array is a no-op)
    void wipeSecret() {
        try {
            Arrays.fill(this.SECRET, '\0');
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while wiping the token record secret [" + this.TOKEN_ID + "].", e);
        }
    }

    // TOOLS
}
