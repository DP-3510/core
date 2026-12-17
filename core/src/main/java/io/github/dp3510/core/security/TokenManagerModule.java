package io.github.dp3510.core.security;
// java
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
// mvn
// core
import io.github.dp3510.core.core.ModuleManager;
// own
import io.github.dp3510.core.interfaces.security.LxTokenInt;
import io.github.dp3510.core.interfaces.security.LxTokenManagerInt;
import io.github.dp3510.core.interfaces.security.LxTokenScopeInt;
import io.github.dp3510.core.interfaces.security.LxTokenSecretInt;
import io.github.dp3510.core.interfaces.security.LxTokenTypeInt;
import io.github.dp3510.core.interfaces.security.SecurityOperationKind;
import io.github.dp3510.core.interfaces.security.SecurityTokenState;
import io.github.dp3510.core.registry.RegistryModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// AUD-002 TOK-03 / D-SEC-5/D-SEC-6: the centralized token store +
// issuance path. Mirrors SecretManagerModule: one dedicated NON-ROOT
// RegistryModule (TOKEN_STORE, id "core-token-registry") holds
// TokenRecordModule payloads keyed by the public token id, and a single
// TOKEN_LOCK monitor serializes ALL token-store access, the TOKEN_TYPES
// registry and every lifecycle transition. Lock ordering is strictly
// TOKEN_LOCK -> MUTATION_LOCK (leaf), the proven SECRET_LOCK ->
// MUTATION_LOCK order — no ABBA cycle because registry locks never call
// upward.
//
// T-0002: every critical section fills a private DeferredResult (or a
// transitioned-record list) and every ProcessingResult / TokenOperationEvent
// is constructed AFTER the monitor release. Audit events never carry
// secret material and never interpolate it into DETAIL.
//
// issuance is atomic under TOKEN_LOCK: type lookup -> validateScope ->
// lazy expiry pass -> active count < type limit -> unique id -> secret
// generation -> record insert -> handle build. ANY failure after the
// record exists triggers compensating cleanup (record removed, master
// secret wiped, manager-side transient char[] copies zeroed) so failed
// issuance leaves no partial token.
//
// validateToken / revokeToken / revokeTokensForTarget (TOK-04) run the
// same TOKEN_LOCK discipline: the full validation pipeline and every
// ACTIVE->REVOKED transition linearize inside the one monitor, so
// revoke-vs-validate and consume-vs-validate races resolve
// unambiguously (D-SEC-6). Secret material is compared as char[]
// inside the lock hold and is never retained, logged or Stringified.
public class TokenManagerModule implements LxTokenManagerInt, TokenModule.TokenStateSource {

    // VARIABLES
    private static final String TOKEN_STORE_ID = "core-token-registry";
    private static final String OWNER_TOKEN_MANAGER = "token-manager-module";
    private static final int TOKEN_ID_GENERATION_ATTEMPTS = 16;
    private static final SecureRandom ID_RANDOM = new SecureRandom();

    private final RegistryModule TOKEN_STORE;
    private final Object TOKEN_LOCK;
    private final Map<String, LxTokenTypeInt> TOKEN_TYPES;
    private final Set<String> PRIVILEGED_REVOKERS;

    // CONSTRUCTORS
    public TokenManagerModule() {
        this.TOKEN_STORE = new RegistryModule(TOKEN_STORE_ID, false);
        this.TOKEN_LOCK = new Object();
        this.TOKEN_TYPES = new HashMap<>();
        this.PRIVILEGED_REVOKERS = new HashSet<>();
    }

    // GETTERS & SETTERS
    // the universal-registry store backing the token records; exposed for
    // the same reason as SecretManagerModule.getRegistryStore (tests and
    // bootstrap wiring may inspect the concrete store). DANGEROUS-USE
    // CONTRACT: RegistryModule.get(key) returns the LIVE stored record
    // with no copy, and direct replace/remove calls bypass TOKEN_LOCK
    // entirely — mutating through this store voids the wipe-on-transition
    // discipline this module guarantees. Test/bootstrap inspection only;
    // production code must go through the LxTokenManagerInt methods
    public RegistryModule getRegistryStore() { return this.TOKEN_STORE; }

    // VALIDATORS

    // TOKEN TYPES
    @Override
    public ProcessingResult<Boolean> registerTokenType(
        LxTokenTypeInt type
    ) {
        DeferredResult<Boolean> deferred = new DeferredResult<>();
        String typeId = type != null ? type.getTypeId() : null;

        try {
            if (type == null || typeId == null || typeId.isEmpty())
                deferred.reject(LogStatus.ERROR, "Cannot register the token type because variable [type] is null or has no type id.", "invalid-type");
            else {
                synchronized (this.TOKEN_LOCK) {
                    if (this.TOKEN_TYPES.containsKey(typeId))
                        deferred.reject(LogStatus.WARNING, "Cannot register the token type [" + typeId + "] because it is already registered.", "duplicate-type");
                    else {
                        this.TOKEN_TYPES.put(typeId, type);
                        deferred.complete(true, LogStatus.INFO, "The token type [" + typeId + "] was registered.", null, Boolean.TRUE);
                    }
                }
            }

            return toOperationResult(deferred, TokenOperationKind.TOKEN_TYPE_REGISTERED, null, typeId, null, null);
        }
        catch (Exception e) {
            return failTokenOperation(LogStatus.EXCEPTION, "Exception while registering the token type [" + typeId + "].", e, TokenOperationKind.TOKEN_TYPE_REGISTERED, null, typeId, null, null);
        }
    }

    @Override
    public ProcessingResult<LxTokenTypeInt> requireTokenType(
        String typeId
    ) {
        try {
            if (typeId == null || typeId.isEmpty()) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [typeId] is null or empty.");
                return ProcessingResult.error(LogStatus.ERROR, "Cannot require the token type because variable [typeId] is null or empty.");
            }

            LxTokenTypeInt type;
            synchronized (this.TOKEN_LOCK) {
                type = this.TOKEN_TYPES.get(typeId);
            }

            if (type == null)
                return ProcessingResult.error(LogStatus.WARNING, "The token type [" + typeId + "] is not registered.");

            return ProcessingResult.success(LogStatus.INFO, "The token type [" + typeId + "] was required.", type);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while requiring the token type [" + typeId + "].", e);
        }
    }

    // ISSUANCE
    @Override
    public ProcessingResult<LxTokenInt> issueToken(
        String tokenTypeId,
        String owner,
        LxTokenScopeInt scope
    ) {
        DeferredResult<LxTokenInt> deferred = new DeferredResult<>();
        List<TokenRecordModule> expiredRecords = new ArrayList<>();

        try {
            if (tokenTypeId == null || tokenTypeId.isEmpty())
                deferred.reject(LogStatus.ERROR, "Cannot issue the token because variable [tokenTypeId] is null or empty.", "missing-type-id");
            else if (scope == null)
                deferred.reject(LogStatus.ERROR, "Cannot issue the token because variable [scope] is null.", "missing-scope");
            else {
                ensureRegistryStoreRegistered();

                synchronized (this.TOKEN_LOCK) {
                    issueTokenLocked(tokenTypeId, owner, scope, deferred, expiredRecords);
                }
            }

            // post-lock: lazy-expiry audit events first, then the
            // issuance outcome event — T-0002 DeferredResult discipline
            emitExpiredTokenEvents(expiredRecords, "lazy");

            LxTokenInt issuedToken = deferred.getData();
            return toOperationResult(deferred, TokenOperationKind.TOKEN_ISSUED, issuedToken != null ? issuedToken.getTokenId() : null, tokenTypeId, owner, null);
        }
        catch (Exception e) {
            emitExpiredTokenEvents(expiredRecords, "lazy");
            return failTokenOperation(LogStatus.EXCEPTION, "Exception while issuing the token of type [" + tokenTypeId + "].", e, TokenOperationKind.TOKEN_ISSUED, null, tokenTypeId, owner, null);
        }
    }

    // REVOCATION — TOK-04 / D-SEC-6: ACTIVE->REVOKED + record-secret
    // wipe inside TOKEN_LOCK is the linearization point for "new
    // authorizations". The revoker must equal the record owner or be a
    // registered privileged revoker (composition root — see
    // registerPrivilegedRevoker). Every outcome emits exactly one
    // TOKEN_REVOKED event post-lock.
    @Override
    public ProcessingResult<Boolean> revokeToken(
        String tokenId,
        String revoker
    ) {
        DeferredResult<Boolean> deferred = new DeferredResult<>();
        List<TokenRecordModule> expiredRecords = new ArrayList<>();
        AuditContext context = new AuditContext();

        try {
            if (tokenId == null || tokenId.isEmpty())
                deferred.reject(LogStatus.ERROR, "Cannot revoke the token because variable [tokenId] is null or empty.", "missing-token-id");
            else if (revoker == null || revoker.isEmpty())
                deferred.reject(LogStatus.ERROR, "Cannot revoke the token [" + tokenId + "] because variable [revoker] is null or empty.", "missing-revoker");
            else {
                context.tokenId = tokenId;

                ensureRegistryStoreRegistered();

                synchronized (this.TOKEN_LOCK) {
                    revokeTokenLocked(tokenId, revoker, deferred, expiredRecords, context);
                }
            }

            // post-lock: lazy-expiry audit events first, then the
            // revocation outcome event — T-0002 DeferredResult discipline
            emitExpiredTokenEvents(expiredRecords, "lazy");

            return toOperationResult(deferred, TokenOperationKind.TOKEN_REVOKED, context.tokenId, context.tokenTypeId, context.owner, context.targetSecurityId);
        }
        catch (Exception e) {
            emitExpiredTokenEvents(expiredRecords, "lazy");
            return failTokenOperation(LogStatus.EXCEPTION, "Exception while revoking the token [" + tokenId + "].", e, TokenOperationKind.TOKEN_REVOKED, context.tokenId, context.tokenTypeId, context.owner, context.targetSecurityId);
        }
    }

    // bulk revocation: every ACTIVE record whose scope binds
    // targetSecurityId and that the revoker is permitted to revoke
    // (owner match or privileged revoker) transitions to REVOKED with
    // secret wipe inside TOKEN_LOCK; one TOKEN_REVOKED event per
    // revoked record is emitted post-lock — the same per-record audit
    // discipline as sweepExpiredTokens' TOKEN_EXPIRED events
    @Override
    public ProcessingResult<Boolean> revokeTokensForTarget(
        String targetSecurityId,
        String revoker
    ) {
        List<TokenRecordModule> expiredRecords = new ArrayList<>();
        List<TokenRecordModule> revokedRecords = new ArrayList<>();
        BulkRevocation bulk = new BulkRevocation();

        try {
            if (targetSecurityId == null || targetSecurityId.isEmpty()) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [targetSecurityId] is null or empty.");
                return ProcessingResult.error(LogStatus.ERROR, "Cannot revoke the tokens because variable [targetSecurityId] is null or empty.");
            }

            if (revoker == null || revoker.isEmpty()) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [revoker] is null or empty.");
                return ProcessingResult.error(LogStatus.ERROR, "Cannot revoke the tokens for target [" + targetSecurityId + "] because variable [revoker] is null or empty.");
            }

            ensureRegistryStoreRegistered();

            synchronized (this.TOKEN_LOCK) {
                revokeTokensForTargetLocked(targetSecurityId, revoker, expiredRecords, revokedRecords, bulk);
            }

            // post-lock audit: lazy-expiry events first, then one
            // TOKEN_REVOKED event per revoked record
            emitExpiredTokenEvents(expiredRecords, "lazy");
            emitRevokedTokenEvents(revokedRecords, "target");

            if (bulk.denied)
                return TokenOperationEventEmitter.emit(
                    false,
                    LogStatus.SECURITY,
                    "Access denied.",
                    null,
                    null,
                    new TokenOperationEvent(
                        null,
                        null,
                        revoker,
                        targetSecurityId,
                        null,
                        TokenOperationKind.TOKEN_REVOKED,
                        "revoker-not-permitted",
                        false,
                        LogStatus.SECURITY
                    )
                );

            return ProcessingResult.success(LogStatus.INFO, "The tokens for target [" + targetSecurityId + "] were revoked: [" + revokedRecords.size() + "] token(s).", Boolean.TRUE);
        }
        catch (Exception e) {
            emitExpiredTokenEvents(expiredRecords, "lazy");
            emitRevokedTokenEvents(revokedRecords, "target");
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while revoking the tokens for target [" + targetSecurityId + "].", e);
        }
    }

    // VALIDATION — TOK-04 / D-SEC-4/D-SEC-6: the full authorization
    // pipeline under TOKEN_LOCK: record exists -> state ACTIVE (lazy
    // expiry transition inside the same hold) -> scope permits ->
    // type authorizeUse -> constant-time char[] secret match ->
    // single-use consume. The presented handle's secret copy is
    // confined to the useSecret action INSIDE the lock hold; the
    // record's live master array is compared there only — never
    // retained, logged or Stringified. Every outcome emits
    // TOKEN_VALIDATED / TOKEN_VALIDATION_DENIED post-lock; a
    // single-use success additionally emits TOKEN_CONSUMED.
    @Override
    public ProcessingResult<Boolean> validateToken(
        LxTokenInt token,
        SecurityOperationKind operation,
        String targetSecurityId
    ) {
        DeferredResult<Boolean> deferred = new DeferredResult<>();
        List<TokenRecordModule> expiredRecords = new ArrayList<>();
        List<TokenRecordModule> consumedRecords = new ArrayList<>();
        AuditContext context = new AuditContext();

        try {
            if (token == null || token.getTokenId() == null || token.getTokenId().isEmpty())
                deferred.reject(LogStatus.ERROR, "Cannot validate the token because variable [token] is null or has no token id.", "missing-token");
            else if (operation == null)
                deferred.reject(LogStatus.ERROR, "Cannot validate the token [" + token.getTokenId() + "] because variable [operation] is null.", "missing-operation");
            else if (targetSecurityId == null || targetSecurityId.isEmpty())
                deferred.reject(LogStatus.ERROR, "Cannot validate the token [" + token.getTokenId() + "] because variable [targetSecurityId] is null or empty.", "missing-target");
            else {
                // best-effort audit fields from the presented handle;
                // the locked section overwrites them with the
                // authoritative record values when the record exists
                context.tokenId = token.getTokenId();
                context.tokenTypeId = token.getTokenTypeId();
                context.owner = token.getOwner();

                ensureRegistryStoreRegistered();

                synchronized (this.TOKEN_LOCK) {
                    validateTokenLocked(token, operation, targetSecurityId, deferred, expiredRecords, consumedRecords, context);
                }
            }

            // post-lock: lazy-expiry and consume audit events first,
            // then the validation outcome event — T-0002 discipline
            emitExpiredTokenEvents(expiredRecords, "lazy");
            emitConsumedTokenEvents(consumedRecords);

            TokenOperationKind outcomeKind = deferred.success ? TokenOperationKind.TOKEN_VALIDATED : TokenOperationKind.TOKEN_VALIDATION_DENIED;
            return toOperationResult(deferred, outcomeKind, context.tokenId, context.tokenTypeId, context.owner, targetSecurityId);
        }
        catch (Exception e) {
            emitExpiredTokenEvents(expiredRecords, "lazy");
            emitConsumedTokenEvents(consumedRecords);
            return failTokenOperation(LogStatus.EXCEPTION, "Exception while validating the token [" + context.tokenId + "].", e, TokenOperationKind.TOKEN_VALIDATION_DENIED, context.tokenId, context.tokenTypeId, context.owner, targetSecurityId);
        }
    }

    // STATE & MAINTENANCE
    @Override
    public ProcessingResult<SecurityTokenState> getTokenState(
        String tokenId
    ) {
        List<TokenRecordModule> expiredRecords = new ArrayList<>();

        try {
            if (tokenId == null || tokenId.isEmpty()) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [tokenId] is null or empty.");
                return ProcessingResult.error(LogStatus.ERROR, "Cannot fetch the token state because variable [tokenId] is null or empty.");
            }

            ensureRegistryStoreRegistered();

            SecurityTokenState state = null;
            boolean found = false;
            synchronized (this.TOKEN_LOCK) {
                TokenRecordModule record = this.TOKEN_STORE.get(tokenId, TokenRecordModule.class);
                if (record != null) {
                    found = true;
                    state = record.getState();
                    if (state == SecurityTokenState.ACTIVE && isTimeExpired(record, currentTimeMicros())) {
                        // lazy expiry transition: state flip + master
                        // secret wipe inside TOKEN_LOCK, audit post-lock
                        record.setState(SecurityTokenState.EXPIRED);
                        record.wipeSecret();
                        expiredRecords.add(record);
                        state = SecurityTokenState.EXPIRED;
                    }
                }
            }

            emitExpiredTokenEvents(expiredRecords, "lazy");

            if (!found)
                return ProcessingResult.error(LogStatus.WARNING, "The token [" + tokenId + "] is not registered.");

            return ProcessingResult.success(LogStatus.INFO, "The token [" + tokenId + "] state is [" + state + "].", state);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while fetching the token state [" + tokenId + "].", e);
        }
    }

    @Override
    public int getActiveTokenCount(
        String tokenTypeId
    ) {
        try {
            if (tokenTypeId == null || tokenTypeId.isEmpty()) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [tokenTypeId] is null or empty.");
                return 0;
            }

            ensureRegistryStoreRegistered();

            int count = 0;
            long nowMicros = currentTimeMicros();
            synchronized (this.TOKEN_LOCK) {
                for (String key : this.TOKEN_STORE.getRegisteredKeys()) {
                    TokenRecordModule record = this.TOKEN_STORE.get(key, TokenRecordModule.class);
                    if (record == null)
                        continue;

                    if (!tokenTypeId.equals(record.getTokenTypeId()))
                        continue;

                    if (record.getState() != SecurityTokenState.ACTIVE)
                        continue;

                    if (isTimeExpired(record, nowMicros))
                        continue;

                    count++;
                }
            }

            return count;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while counting the active tokens of type [" + tokenTypeId + "].", e);
            return 0;
        }
    }

    @Override
    public Set<String> getTokenIds(
        SecurityTokenState state
    ) {
        List<TokenRecordModule> expiredRecords = new ArrayList<>();

        try {
            if (state == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [state] is null.");
                return new LinkedHashSet<>();
            }

            ensureRegistryStoreRegistered();

            Set<String> tokenIds = new LinkedHashSet<>();
            synchronized (this.TOKEN_LOCK) {
                // lazy expiry first so EXPIRED listings include records
                // that are due but not yet transitioned
                sweepExpiredLocked(currentTimeMicros(), expiredRecords);

                for (String key : this.TOKEN_STORE.getRegisteredKeys()) {
                    TokenRecordModule record = this.TOKEN_STORE.get(key, TokenRecordModule.class);
                    if (record != null && record.getState() == state)
                        tokenIds.add(record.getTokenId());
                }
            }

            emitExpiredTokenEvents(expiredRecords, "lazy");

            return tokenIds;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while listing the token ids of state [" + state + "].", e);
            return new LinkedHashSet<>();
        }
    }

    @Override
    public ProcessingResult<Integer> sweepExpiredTokens() {
        List<TokenRecordModule> expiredRecords = new ArrayList<>();

        try {
            ensureRegistryStoreRegistered();

            synchronized (this.TOKEN_LOCK) {
                sweepExpiredLocked(currentTimeMicros(), expiredRecords);
            }

            emitExpiredTokenEvents(expiredRecords, "sweep");

            return ProcessingResult.success(LogStatus.INFO, "The expired token sweep transitioned [" + expiredRecords.size() + "] token(s) to EXPIRED.", expiredRecords.size());
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while sweeping the expired tokens.", e);
        }
    }

    // TOKEN STATE SOURCE (TokenModule.TokenStateSource seam)
    // monitor-free live-ish peek for the issued handle's getState():
    // takes only the registry's leaf MUTATION_LOCK through store.get —
    // never TOKEN_LOCK, so a handle read can never deadlock against a
    // lifecycle transition and never pays a ProcessingResult/log per
    // read. Returns null when the record is absent or unreadable, and
    // reports EXPIRED for a due-but-not-yet-transitioned record without
    // mutating it — the authoritative transition stays inside
    // TOKEN_LOCK on the next locked operation
    @Override
    public SecurityTokenState peekState(
        String tokenId
    ) {
        try {
            if (tokenId == null)
                return null;

            ensureRegistryStoreRegistered();

            TokenRecordModule record = this.TOKEN_STORE.get(tokenId, TokenRecordModule.class);
            if (record == null)
                return null;

            SecurityTokenState state = record.getState();
            if (state == SecurityTokenState.ACTIVE && isTimeExpired(record, currentTimeMicros()))
                return SecurityTokenState.EXPIRED;

            return state;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while peeking the token state [" + tokenId + "].", e);
            return null;
        }
    }

    // OTHER
    // the atomic issuance section — runs strictly inside TOKEN_LOCK;
    // fills the DeferredResult and NEVER constructs a ProcessingResult
    // or emits an event here (T-0002). Compensating cleanup removes the
    // record and wipes the master secret on ANY post-insert failure
    private void issueTokenLocked(
        String tokenTypeId,
        String owner,
        LxTokenScopeInt scope,
        DeferredResult<LxTokenInt> deferred,
        List<TokenRecordModule> expiredRecords
    ) {
        // type lookup
        LxTokenTypeInt type = this.TOKEN_TYPES.get(tokenTypeId);
        if (type == null) {
            deferred.reject(LogStatus.ERROR, "Cannot issue the token because the token type [" + tokenTypeId + "] is not registered.", "unknown-type");
            return;
        }

        // issuance-time scope validation delegated to the type policy
        ProcessingResult<Boolean> scopeResult = type.validateScope(scope);
        if (scopeResult == null || !scopeResult.getSuccess()) {
            LogStatus scopeStatus = scopeResult != null ? scopeResult.getLogStatus() : LogStatus.ERROR;
            deferred.reject(scopeStatus, "Cannot issue the token of type [" + tokenTypeId + "] because the scope was rejected.", "scope-rejected");
            return;
        }

        // lazy expiry pass: due ACTIVE records of ANY type transition to
        // EXPIRED with secret wipe inside this same lock hold, so the
        // active count below is computed on the post-transition state
        sweepExpiredLocked(currentTimeMicros(), expiredRecords);

        // active-token limit: count = ACTIVE && !timeExpired, computed
        // inside TOKEN_LOCK so concurrent issuance cannot bypass it
        int maxActiveTokens = type.getMaxActiveTokens();
        if (maxActiveTokens > 0 && countActiveTokensLocked(tokenTypeId) >= maxActiveTokens) {
            deferred.reject(LogStatus.WARNING, "Cannot issue the token of type [" + tokenTypeId + "] because the active token limit [" + maxActiveTokens + "] is reached.", "limit-reached");
            return;
        }

        // unique public id — collision-checked against the live store
        String tokenId = generateUniqueTokenIdLocked();
        if (tokenId == null) {
            deferred.reject(LogStatus.ERROR, "Cannot issue the token of type [" + tokenTypeId + "] because a unique token id could not be generated.", "id-generation-failed");
            return;
        }

        // secret generation — a null or empty char[] is an issuance
        // failure, never an empty-secret token (generate() returns
        // char[0] on internal failure)
        char[] secret = TokenSecretModule.generate(type.getSecretLengthChars());
        if (secret == null || secret.length == 0) {
            deferred.reject(LogStatus.ERROR, "Cannot issue the token of type [" + tokenTypeId + "] because the secret generation failed.", "secret-generation-failed");
            return;
        }

        long issuedAtMicros = currentTimeMicros();
        Long ttlMicros = type.getDefaultTtlMicros();
        Long expiresAtMicros = ttlMicros == null ? null : issuedAtMicros + ttlMicros;

        // the record ctor copies the generated array; the manager-side
        // transient is wiped immediately so only the master copy inside
        // the stored record retains the proof material
        TokenRecordModule record = new TokenRecordModule(
            tokenId,
            tokenTypeId,
            owner,
            SecurityTokenState.ACTIVE,
            issuedAtMicros,
            expiresAtMicros,
            scope,
            secret
        );
        Arrays.fill(secret, '\0');

        // record insert — the universal keyed store rejects a duplicate
        // ACTIVE key; on rejection only the master secret needs wiping
        // because nothing was stored
        ProcessingResult<Boolean> insertResult = this.TOKEN_STORE.register(OWNER_TOKEN_MANAGER, tokenId, record);
        if (insertResult == null || !insertResult.getSuccess()) {
            record.wipeSecret();
            deferred.reject(LogStatus.ERROR, "Cannot issue the token [" + tokenId + "] because the token store rejected the record insert.", "store-rejected");
            return;
        }

        // handle build — TokenSecretModule takes its own defensive copy
        // of the record secret, so the manager-side transient copy is
        // wiped in finally on every path
        char[] handleSecret = record.copySecret();
        TokenModule handle = null;
        try {
            handle = new TokenModule(
                tokenId,
                tokenTypeId,
                owner,
                SecurityTokenState.ACTIVE,
                issuedAtMicros,
                expiresAtMicros,
                scope,
                handleSecret,
                this
            );
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building the token handle [" + tokenId + "].", e);
        }
        finally {
            Arrays.fill(handleSecret, '\0');
        }

        if (handle == null) {
            // compensating cleanup: failed issuance leaves no partial
            // token — the record is removed and its master secret wiped
            this.TOKEN_STORE.remove(tokenId);
            record.wipeSecret();
            deferred.reject(LogStatus.ERROR, "Cannot issue the token [" + tokenId + "] because the token handle could not be built.", "handle-build-failed");
            return;
        }

        deferred.complete(true, LogStatus.INFO, "The token [" + tokenId + "] of type [" + tokenTypeId + "] was issued.", null, handle);
    }

    // the atomic single-token revocation section — runs strictly
    // inside TOKEN_LOCK; fills the DeferredResult and the audit
    // context, never constructs a ProcessingResult or emits an event
    // here (T-0002)
    private void revokeTokenLocked(
        String tokenId,
        String revoker,
        DeferredResult<Boolean> deferred,
        List<TokenRecordModule> expiredRecords,
        AuditContext context
    ) {
        // lazy expiry pass first so a due record reports EXPIRED and
        // is no longer revocable, never a stale ACTIVE
        sweepExpiredLocked(currentTimeMicros(), expiredRecords);

        TokenRecordModule record = this.TOKEN_STORE.get(tokenId, TokenRecordModule.class);
        if (record == null) {
            deferred.reject(LogStatus.WARNING, "Cannot revoke the token [" + tokenId + "] because no such token is registered.", "unknown-token");
            return;
        }

        // authoritative identity for the audit event comes from the
        // stored record
        context.tokenTypeId = record.getTokenTypeId();
        context.owner = record.getOwner();
        LxTokenScopeInt scope = record.getScope();
        context.targetSecurityId = scope != null ? scope.getTargetSecurityId() : null;

        if (record.getState() != SecurityTokenState.ACTIVE) {
            deferred.reject(LogStatus.WARNING, "Cannot revoke the token [" + tokenId + "] because its state is [" + record.getState() + "].", "not-active");
            return;
        }

        if (!isRevokerPermitted(record, revoker)) {
            deferred.reject(LogStatus.SECURITY, "Access denied.", "revoker-not-permitted");
            return;
        }

        record.setState(SecurityTokenState.REVOKED);
        record.wipeSecret();

        deferred.complete(true, LogStatus.INFO, "The token [" + tokenId + "] was revoked.", null, Boolean.TRUE);
    }

    // the atomic bulk-revocation section — runs strictly inside
    // TOKEN_LOCK; revokes every ACTIVE record bound to the target
    // that the revoker owns or is privileged for. bulk.matched counts
    // ALL active target-bound records (permitted or not) so the caller
    // can distinguish "nothing to revoke" from "stranger denied"
    private void revokeTokensForTargetLocked(
        String targetSecurityId,
        String revoker,
        List<TokenRecordModule> expiredRecords,
        List<TokenRecordModule> revokedRecords,
        BulkRevocation bulk
    ) {
        sweepExpiredLocked(currentTimeMicros(), expiredRecords);

        boolean privileged = this.PRIVILEGED_REVOKERS.contains(revoker);
        for (String key : this.TOKEN_STORE.getRegisteredKeys()) {
            TokenRecordModule record = this.TOKEN_STORE.get(key, TokenRecordModule.class);
            if (record == null)
                continue;

            if (record.getState() != SecurityTokenState.ACTIVE)
                continue;

            LxTokenScopeInt scope = record.getScope();
            if (scope == null || !targetSecurityId.equals(scope.getTargetSecurityId()))
                continue;

            bulk.matched++;

            if (!privileged && !revoker.equals(record.getOwner()))
                continue;

            record.setState(SecurityTokenState.REVOKED);
            record.wipeSecret();
            revokedRecords.add(record);
        }

        // active tokens for the target exist but none were revocable
        // by this revoker — a permission denial, not a silent no-op
        if (bulk.matched > 0 && revokedRecords.isEmpty())
            bulk.denied = true;
    }

    // the atomic validation section — runs strictly inside TOKEN_LOCK;
    // fills the DeferredResult, the expired/consumed record lists and
    // the audit context. Denials are ordered cheapest-to-dearest so a
    // forged handle never reaches the secret compare once an earlier
    // gate fails; the compare itself is confined to this hold
    private void validateTokenLocked(
        LxTokenInt token,
        SecurityOperationKind operation,
        String targetSecurityId,
        DeferredResult<Boolean> deferred,
        List<TokenRecordModule> expiredRecords,
        List<TokenRecordModule> consumedRecords,
        AuditContext context
    ) {
        String tokenId = token.getTokenId();
        TokenRecordModule record = this.TOKEN_STORE.get(tokenId, TokenRecordModule.class);
        if (record == null) {
            deferred.reject(LogStatus.WARNING, "Cannot validate the token [" + tokenId + "] because no such token is registered.", "unknown-token");
            return;
        }

        // authoritative identity for the audit event comes from the
        // stored record, never from the presented handle snapshot
        context.tokenTypeId = record.getTokenTypeId();
        context.owner = record.getOwner();

        // state gate with lazy expiry: a due ACTIVE record transitions
        // to EXPIRED + secret wipe inside THIS lock hold, so the deny
        // linearizes against concurrent revocation and issuance
        SecurityTokenState state = record.getState();
        if (state == SecurityTokenState.ACTIVE && isTimeExpired(record, currentTimeMicros())) {
            record.setState(SecurityTokenState.EXPIRED);
            record.wipeSecret();
            expiredRecords.add(record);
            state = SecurityTokenState.EXPIRED;
        }

        if (state != SecurityTokenState.ACTIVE) {
            deferred.reject(LogStatus.WARNING, "Cannot validate the token [" + tokenId + "] because its state is [" + state + "].", "not-active");
            return;
        }

        // scope gate on the RECORD's bound scope — a forged handle's
        // own scope snapshot is never consulted
        LxTokenScopeInt scope = record.getScope();
        if (scope == null || !scope.permits(operation, targetSecurityId)) {
            deferred.reject(LogStatus.WARNING, "Cannot validate the token [" + tokenId + "] because the scope does not permit operation [" + operation + "] on target [" + targetSecurityId + "].", "scope-denied");
            return;
        }

        LxTokenTypeInt type = this.TOKEN_TYPES.get(record.getTokenTypeId());
        if (type == null) {
            deferred.reject(LogStatus.ERROR, "Cannot validate the token [" + tokenId + "] because the token type [" + record.getTokenTypeId() + "] is not registered.", "unknown-type");
            return;
        }

        // usage-time type policy hook; a null result fails closed
        ProcessingResult<Boolean> authorizeResult = type.authorizeUse(token, operation, targetSecurityId);
        if (authorizeResult == null || !authorizeResult.getSuccess()) {
            LogStatus policyStatus = authorizeResult != null ? authorizeResult.getLogStatus() : LogStatus.ERROR;
            deferred.reject(policyStatus, "Cannot validate the token [" + tokenId + "] because the token type [" + record.getTokenTypeId() + "] usage policy denied the operation.", "type-policy-denied");
            return;
        }

        // constant-time secret match: the presented handle's proof
        // material reaches the compare ONLY as the private copy inside
        // useSecret, and the record's live master array is used inside
        // this same TOKEN_LOCK hold — never retained past the action,
        // never logged, never converted to String. A null/cleared
        // handle secret leaves secretMatched false (fail-closed)
        final boolean[] secretMatched = new boolean[1];
        LxTokenSecretInt presentedSecret = token.getSecret();
        if (presentedSecret != null) {
            presentedSecret.useSecret(new LxTokenSecretInt.TokenSecretAction() {
                @Override
                public void execute(
                    char[] secretCopy
                ) {
                    secretMatched[0] = TokenSecretModule.constantTimeEquals(record.secretForValidation(), secretCopy);
                }
            });
        }

        if (!secretMatched[0]) {
            deferred.reject(LogStatus.SECURITY, "Cannot validate the token [" + tokenId + "] because the secret does not match.", "secret-mismatch");
            return;
        }

        // single-use consume inside the SAME lock hold as the
        // authorization check: ACTIVE->REVOKED + master-secret wipe
        // linearize identically to revokeToken (consume is a
        // revocation with a distinguishing audit detail, not a fourth
        // state), and the presented handle's own secret copy is wiped
        // so the consumed credential cannot be replayed
        if (type.isSingleUse()) {
            record.setState(SecurityTokenState.REVOKED);
            record.wipeSecret();
            consumedRecords.add(record);
            if (token instanceof TokenModule)
                ((TokenModule) token).clearSecret();
        }

        deferred.complete(true, LogStatus.INFO, "The token [" + tokenId + "] was validated for operation [" + operation + "] on target [" + targetSecurityId + "].", null, Boolean.TRUE);
    }

    // lazy expiry transition shared by issueToken / getTokenState /
    // getTokenIds / sweepExpiredTokens: every ACTIVE record whose
    // expiresAtMicros is due flips to EXPIRED and has its master secret
    // wiped — all inside the caller's TOKEN_LOCK hold; the transitioned
    // records are collected for post-lock TOKEN_EXPIRED audit events
    private void sweepExpiredLocked(
        long nowMicros,
        List<TokenRecordModule> expiredRecords
    ) {
        for (String key : this.TOKEN_STORE.getRegisteredKeys()) {
            TokenRecordModule record = this.TOKEN_STORE.get(key, TokenRecordModule.class);
            if (record == null)
                continue;

            if (record.getState() != SecurityTokenState.ACTIVE)
                continue;

            if (!isTimeExpired(record, nowMicros))
                continue;

            record.setState(SecurityTokenState.EXPIRED);
            record.wipeSecret();
            expiredRecords.add(record);
        }
    }

    // ACTIVE && !timeExpired count for ONE type, inside TOKEN_LOCK —
    // the limit check and the record insert are one atomic section
    private int countActiveTokensLocked(
        String tokenTypeId
    ) {
        int count = 0;
        long nowMicros = currentTimeMicros();
        for (String key : this.TOKEN_STORE.getRegisteredKeys()) {
            TokenRecordModule record = this.TOKEN_STORE.get(key, TokenRecordModule.class);
            if (record == null)
                continue;

            if (!tokenTypeId.equals(record.getTokenTypeId()))
                continue;

            if (record.getState() != SecurityTokenState.ACTIVE)
                continue;

            if (isTimeExpired(record, nowMicros))
                continue;

            count++;
        }

        return count;
    }

    // collision-checked public id generation inside TOKEN_LOCK; the id
    // is a String identifier, never secret material
    private String generateUniqueTokenIdLocked() {
        for (int attempt = 0; attempt < TOKEN_ID_GENERATION_ATTEMPTS; attempt++) {
            String tokenId = "tok-" + Long.toUnsignedString(ID_RANDOM.nextLong(), 36) + Long.toUnsignedString(ID_RANDOM.nextLong(), 36);
            if (!this.TOKEN_STORE.exists(tokenId))
                return tokenId;
        }

        return null;
    }

    // post-lock audit: one TOKEN_EXPIRED event per transitioned record;
    // identifiers and outcomes only — never secret material
    private void emitExpiredTokenEvents(
        List<TokenRecordModule> expiredRecords,
        String detail
    ) {
        try {
            for (int i = 0; i < expiredRecords.size(); i++) {
                TokenRecordModule record = expiredRecords.get(i);
                TokenOperationEventEmitter.emit(
                    true,
                    LogStatus.INFO,
                    "The token [" + record.getTokenId() + "] expired.",
                    null,
                    null,
                    new TokenOperationEvent(
                        record.getTokenId(),
                        record.getTokenTypeId(),
                        record.getOwner(),
                        null,
                        SecurityTokenState.EXPIRED,
                        TokenOperationKind.TOKEN_EXPIRED,
                        detail,
                        true,
                        LogStatus.INFO
                    )
                );
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while emitting the expired token events.", e);
        }
    }

    // post-lock audit: one TOKEN_REVOKED event per revoked record;
    // identifiers and outcomes only — never secret material
    private void emitRevokedTokenEvents(
        List<TokenRecordModule> revokedRecords,
        String detail
    ) {
        try {
            for (int i = 0; i < revokedRecords.size(); i++) {
                TokenRecordModule record = revokedRecords.get(i);
                LxTokenScopeInt scope = record.getScope();
                TokenOperationEventEmitter.emit(
                    true,
                    LogStatus.INFO,
                    "The token [" + record.getTokenId() + "] was revoked.",
                    null,
                    null,
                    new TokenOperationEvent(
                        record.getTokenId(),
                        record.getTokenTypeId(),
                        record.getOwner(),
                        scope != null ? scope.getTargetSecurityId() : null,
                        SecurityTokenState.REVOKED,
                        TokenOperationKind.TOKEN_REVOKED,
                        detail,
                        true,
                        LogStatus.INFO
                    )
                );
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while emitting the revoked token events.", e);
        }
    }

    // post-lock audit: one TOKEN_CONSUMED event per single-use record
    // consumed by a successful validation; consumption is a revocation
    // with a distinguishing detail, not a fourth token state
    private void emitConsumedTokenEvents(
        List<TokenRecordModule> consumedRecords
    ) {
        try {
            for (int i = 0; i < consumedRecords.size(); i++) {
                TokenRecordModule record = consumedRecords.get(i);
                LxTokenScopeInt scope = record.getScope();
                TokenOperationEventEmitter.emit(
                    true,
                    LogStatus.INFO,
                    "The token [" + record.getTokenId() + "] was consumed.",
                    null,
                    null,
                    new TokenOperationEvent(
                        record.getTokenId(),
                        record.getTokenTypeId(),
                        record.getOwner(),
                        scope != null ? scope.getTargetSecurityId() : null,
                        SecurityTokenState.REVOKED,
                        TokenOperationKind.TOKEN_CONSUMED,
                        "consumed",
                        true,
                        LogStatus.INFO
                    )
                );
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while emitting the consumed token events.", e);
        }
    }

    // ur-07 precedent: the token store self-registers with the
    // registry-of-registries lazily on first use — idempotent and a
    // no-op while the bootstrap manager is not open
    private void ensureRegistryStoreRegistered() {
        ModuleManager.registerConsumerRegistryStore(this.TOKEN_STORE);
    }

    // IMPL — impl-only privileged-revoker registry (NOT part of
    // LxTokenManagerInt): the composition root registers
    // administrative revoker principals allowed to revoke tokens they
    // do not own. Registration is linearized under TOKEN_LOCK and is
    // idempotent — re-registering the same principal is a success
    public ProcessingResult<Boolean> registerPrivilegedRevoker(
        String revoker
    ) {
        try {
            if (revoker == null || revoker.isEmpty()) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [revoker] is null or empty.");
                return ProcessingResult.error(LogStatus.ERROR, "Cannot register the privileged revoker because variable [revoker] is null or empty.");
            }

            boolean added;
            synchronized (this.TOKEN_LOCK) {
                added = this.PRIVILEGED_REVOKERS.add(revoker);
            }

            if (!added)
                return ProcessingResult.success(LogStatus.INFO, "The privileged revoker [" + revoker + "] was already registered.", Boolean.TRUE);

            return ProcessingResult.success(LogStatus.INFO, "The privileged revoker [" + revoker + "] was registered.", Boolean.TRUE);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while registering the privileged revoker [" + revoker + "].", e);
        }
    }

    // TOOLS
    // owner-or-privileged revocation rule (D-SEC-6): the revoker must
    // equal the record owner verbatim or be a registered privileged
    // revoker string; runs inside the caller's TOKEN_LOCK hold
    private boolean isRevokerPermitted(
        TokenRecordModule record,
        String revoker
    ) {
        try {
            if (revoker == null)
                return false;

            if (revoker.equals(record.getOwner()))
                return true;

            return this.PRIVILEGED_REVOKERS.contains(revoker);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while checking the revoker permission.", e);
            return false;
        }
    }

    private boolean isTimeExpired(
        TokenRecordModule record,
        long nowMicros
    ) {
        Long expiresAtMicros = record.getExpiresAtMicros();
        return expiresAtMicros != null && nowMicros >= expiresAtMicros;
    }

    private long currentTimeMicros() {
        return System.currentTimeMillis() * 1000L;
    }

    // every token lifecycle outcome is emitted as ONE structured
    // TokenOperationEvent through the log event pipeline; these helpers
    // run strictly AFTER TOKEN_LOCK release (DeferredResult pattern) or
    // on pre-lock rejection paths holding no monitor, preserving T-0002.
    // The resulting token state is derived from the operation kind and
    // the outcome via stateOnSuccess — failed outcomes carry no state
    private <T> ProcessingResult<T> toOperationResult(
        DeferredResult<T> result,
        TokenOperationKind operation,
        String tokenId,
        String tokenTypeId,
        String owner,
        String targetSecurityId
    ) {
        return TokenOperationEventEmitter.emit(
            result.success,
            result.logStatus,
            result.message,
            result.data,
            null,
            new TokenOperationEvent(
                tokenId,
                tokenTypeId,
                owner,
                targetSecurityId,
                operation.stateOnSuccess(result.success),
                operation,
                result.detail,
                result.success,
                result.logStatus
            )
        );
    }

    private <T> ProcessingResult<T> failTokenOperation(
        LogStatus logStatus,
        String message,
        Throwable cause,
        TokenOperationKind operation,
        String tokenId,
        String tokenTypeId,
        String owner,
        String targetSecurityId
    ) {
        return TokenOperationEventEmitter.emit(
            false,
            logStatus,
            message,
            null,
            cause,
            new TokenOperationEvent(
                tokenId,
                tokenTypeId,
                owner,
                targetSecurityId,
                null,
                operation,
                null,
                false,
                logStatus
            )
        );
    }

    // INTERNAL TYPES
    // deferred outcome carrier: critical sections fill it under
    // TOKEN_LOCK and the ProcessingResult / audit event are built only
    // after the monitor is released. detail is the free-text audit
    // reason — identifiers and outcomes only, never secret material
    private static final class DeferredResult<T> {

        private boolean success;
        private LogStatus logStatus;
        private String message;
        private String detail;
        private T data;

        public void complete(
            boolean success,
            LogStatus logStatus,
            String message,
            String detail,
            T data
        ) {
            this.success = success;
            this.logStatus = logStatus;
            this.message = message;
            this.detail = detail;
            this.data = data;
        }

        public void reject(
            LogStatus logStatus,
            String message,
            String detail
        ) {
            complete(false, logStatus, message, detail, null);
        }

        public T getData() {
            return this.data;
        }

    }

    // audit-field carrier filled inside TOKEN_LOCK with the
    // authoritative record values so post-lock event construction
    // never touches store state (T-0002); pre-lock arg rejections
    // leave the handle-supplied best-effort values in place
    private static final class AuditContext {

        private String tokenId;
        private String tokenTypeId;
        private String owner;
        private String targetSecurityId;

    }

    // bulk-revocation outcome carrier: matched counts every ACTIVE
    // record bound to the target (permitted or not) so the caller can
    // distinguish "nothing to revoke" from "stranger denied"
    private static final class BulkRevocation {

        private int matched;
        private boolean denied;

    }
}
