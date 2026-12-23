package io.github.dp3510.core.security;
// java
import java.lang.ref.WeakReference;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
// mvn
// core
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.lifecycle.LxTeardownInt;
import io.github.dp3510.core.interfaces.lifecycle.TeardownOwnership;
import io.github.dp3510.core.modules.SecurityModule;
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
// issuance runs in two phases (AUD-SEC-003b / D-TSM-03 + FINAL-SEC-001):
// ALL user SPI — the TOKEN_TYPES holder read, the PUBLICLY_ISSUABLE
// issuance gate, the scope normalization getters that build the
// immutable snapshot FIRST, type.validateScope evaluated ON the snapshot
// and the per-call getMaxActiveTokens policy read — executes BEFORE
// TOKEN_LOCK is taken, in that fixed order; inside the monitor only the
// holder-identity recheck, the lazy expiry pass, the atomic
// active-count/insert check, unique id + secret generation and the
// record/handle build remain. ANY failure after the record exists
// triggers compensating cleanup (record removed, master secret wiped,
// manager-side transient char[] copies zeroed) so failed issuance
// leaves no partial token.
//
// validateToken / revokeToken / revokeTokensForTarget (TOK-04) run the
// same TOKEN_LOCK discipline: every ACTIVE->REVOKED transition
// linearizes inside the one monitor, so revoke-vs-validate and
// consume-vs-validate races resolve unambiguously (D-SEC-6).
// validateToken itself is TWO-PHASE (AUD-SEC-003c / D-TSM-04): phase A
// previews lock-free — record+holder read under a brief hold, then the
// VERSION epoch capture, scope permits, authorizeUse and the
// constant-time secret compare
// (against a wiped-in-finally copySecret snapshot) all run with NO
// monitor held; phase B commits inside TOKEN_LOCK re-fetching the
// record and re-verifying object identity + the VERSION epoch + ACTIVE
// state before consulting the preview verdicts in denial order. ZERO
// user SPI executes inside the commit hold. Secret material is
// compared as char[] and is never retained, logged or Stringified.
//
// lifecycle-hardening b-03: implements LxTeardownInt so the shutdown
// teardown walk zeroes every stored token secret and issued-handle copy
// on NON-exiting shutdowns (core-secret-registry is covered separately
// by SecretManagerModule). Post-stop issuance/registration fail fast;
// validate/revoke on wiped records already fail closed through the
// existing state + constant-time compare paths.
public class TokenManagerModule implements LxTokenManagerInt, TokenModule.TokenStateSource, LxTeardownInt {

    // VARIABLES
    private static final String TOKEN_STORE_ID = "core-token-registry";
    private static final String OWNER_TOKEN_MANAGER = "token-manager-module";
    private static final int TOKEN_ID_GENERATION_ATTEMPTS = 16;
    private static final SecureRandom ID_RANDOM = new SecureRandom();

    // FSR-03 / SEC-004 anti-squat: type ids reserved for privileged
    // (composition-root) registration — the public registerTokenType
    // rejects them so foreign code cannot win the id BEFORE the
    // bootstrap path registers the real type (first-wins would then
    // hand the privileged issuance channel to a hostile type policy).
    // Registration under a reserved id goes through the impl-only
    // registerPrivilegedTokenType, the same cast-gated trust model as
    // registerPrivilegedRevoker
    private static final Set<String> RESERVED_TYPE_IDS = Set.of(
        RegistryUnlockTokenTypeModule.TYPE_ID
    );

    private final RegistryModule TOKEN_STORE;
    private final Object TOKEN_LOCK;

    // reg-2 (audit F30): the owner credential bound to the token store's
    // OwnerCredentialSecurityPolicyModule — an unforgeable identity object
    // minted privately per instance; every store access below presents it
    // through the credential-carrying RegistryModule overloads, so raw
    // store references obtained WITHOUT this module (the registry
    // manager's getRegistry("core-token-registry") path) are denied by
    // the policy for every operation kind — including the record reads
    // that would otherwise expose TokenRecordModule secret material
    private final Object STORE_CREDENTIAL;
    private final Map<String, RegisteredTokenType> TOKEN_TYPES;
    private final Set<String> PRIVILEGED_REVOKERS;

    // F29 handle-side wipe tracking: every minted TokenModule is
    // registered here WEAKLY, keyed by the public token id, so every
    // terminal transition (revoke/expire/consume) can clear the
    // handle's own secret copy — the manager otherwise keeps no
    // reference to issued handles. Entries are dropped on wipe and
    // phantom/cleared refs are purged inside sweepExpiredLocked, so
    // the map stays bounded by live issued tokens
    private final Map<String, WeakReference<TokenModule>> ISSUED_HANDLES;

    // lifecycle-hardening b-03: set inside TOKEN_LOCK by stop() after
    // the all-state secret sweep; issuance/registration entry points
    // check it FIRST so a post-terminal call never reaches
    // ensureRegistryStoreRegistered() (a registry mutation the
    // a-02/a-04 gates may deny) or mints material into a wiped store
    private volatile boolean STOPPED;

    // CONSTRUCTORS
    public TokenManagerModule() {
        this.STORE_CREDENTIAL = new Object();
        this.TOKEN_STORE = new RegistryModule(TOKEN_STORE_ID, false, new OwnerCredentialSecurityPolicyModule(this.STORE_CREDENTIAL));
        this.TOKEN_LOCK = new Object();
        this.TOKEN_TYPES = new HashMap<>();
        this.PRIVILEGED_REVOKERS = new HashSet<>();
        this.ISSUED_HANDLES = new HashMap<>();
        this.STOPPED = false;
    }

    // GETTERS & SETTERS
    // the universal-registry store backing the token records; exposed for
    // the same reason as SecretManagerModule.getRegistryStore (tests and
    // bootstrap wiring may inspect the concrete store). DANGEROUS-USE
    // CONTRACT: RegistryModule.get(key) returns the LIVE stored record
    // with no copy, and direct replace/remove calls bypass TOKEN_LOCK
    // entirely — mutating through this store voids the wipe-on-transition
    // discipline this module guarantees. Test/bootstrap inspection only;
    // production code must go through the LxTokenManagerInt methods.
    // reg-2 (audit F30): the store now carries an OwnerCredentialSecurityPolicyModule,
    // so every entry point on the returned reference is policy-gated —
    // reads, writes, lock transitions and listings all require the owner
    // credential this module holds privately; callers without it observe
    // only empty/null/denied outcomes
    public RegistryModule getRegistryStore() { return this.TOKEN_STORE; }

    // reg-2 test support — package-private on purpose: same-package tests
    // exercise the credential-carrying store overloads to verify owner
    // flows and the raw-store denial boundary; foreign packages cannot
    // reach the credential, which is what keeps the F30 gate meaningful
    Object storeAccessCredential() { return this.STORE_CREDENTIAL; }

    // VALIDATORS

    // TOKEN TYPES
    @Override
    public ProcessingResult<Boolean> registerTokenType(
        LxTokenTypeInt type
    ) {
        return registerTokenTypeInternal(type, false);
    }

    // IMPL — impl-only privileged registration (NOT part of
    // LxTokenManagerInt): identical to registerTokenType except that
    // RESERVED_TYPE_IDS may be bound — the composition root uses it for
    // the "registry-unlock" type so foreign code cannot squat the
    // reserved id through the public path first. Same cast-gated trust
    // model as registerPrivilegedRevoker: reachable only by callers
    // holding the concrete TokenManagerModule inside the trusted JVM
    public ProcessingResult<Boolean> registerPrivilegedTokenType(
        LxTokenTypeInt type
    ) {
        return registerTokenTypeInternal(type, true);
    }

    private ProcessingResult<Boolean> registerTokenTypeInternal(
        LxTokenTypeInt type,
        boolean privilegedRegistration
    ) {
        DeferredResult<Boolean> deferred = new DeferredResult<>();
        String typeId = null;

        try {
            // FSR-03 F2: the type-id read is foreign SPI — it runs
            // INSIDE the try so a throwing getTypeId() converts to a
            // clean error result instead of escaping raw (same
            // pinned-read discipline as validateToken's token id)
            typeId = type != null ? type.getTypeId() : null;

            // lifecycle-hardening b-03: fail fast post-stop — before any
            // registry access or type-policy SPI use
            if (this.STOPPED)
                deferred.reject(LogStatus.ERROR, "Cannot register the token type because the token manager is stopped.", "manager-stopped");
            else if (type == null || typeId == null || typeId.isEmpty())
                deferred.reject(LogStatus.ERROR, "Cannot register the token type because variable [type] is null or has no type id.", "invalid-type");
            else if (!privilegedRegistration && RESERVED_TYPE_IDS.contains(typeId))
                deferred.reject(LogStatus.SECURITY, "Cannot register the token type [" + typeId + "] because the type id is reserved for privileged registration.", "reserved-type-id");
            else {
                // AUD-SEC-003a / D-TSM-02: the cheap type-policy scalars
                // are read ONCE here, before TOKEN_LOCK, and bound into
                // the registration holder — issuance and validation then
                // use plain field reads with zero SPI under the monitor.
                // getMaxActiveTokens is deliberately NOT bound (D-TSM-03):
                // RegistryUnlockTokenTypeModule resolves the latched
                // RootProtectionModule limit lazily per call
                // FSR-03: isPubliclyIssuable joins the bound policy
                // scalars — read ONCE here so the issuance gate never
                // re-invokes that SPI (a shifting impl sees the
                // registration-time verdict)
                // FSR-03 F1: PRIVILEGED binds the REGISTRATION CHANNEL,
                // not a type self-declaration — only types bound through
                // registerPrivilegedTokenType stamp their issued handles
                // as privileged-capable; a public registration can never
                // gain the root UNLOCK/WRITE capability regardless of
                // the type's SPI claims
                RegisteredTokenType registeredType = new RegisteredTokenType(
                    type,
                    type.getSecretLengthChars(),
                    type.getDefaultTtlMicros(),
                    type.isSingleUse(),
                    type.isPubliclyIssuable(),
                    privilegedRegistration
                );

                synchronized (this.TOKEN_LOCK) {
                    // lifecycle-hardening b-03/b-07: STOPPED re-check
                    // under TOKEN_LOCK — same stale-read window as
                    // issueTokenLocked; a registration committed after
                    // the shutdown sweep must not land in a stopped
                    // manager
                    if (this.STOPPED)
                        deferred.reject(LogStatus.ERROR, "Cannot register the token type because the token manager is stopped.", "manager-stopped");
                    else if (this.TOKEN_TYPES.containsKey(typeId))
                        deferred.reject(LogStatus.WARNING, "Cannot register the token type [" + typeId + "] because it is already registered.", "duplicate-type");
                    else {
                        this.TOKEN_TYPES.put(typeId, registeredType);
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

            RegisteredTokenType registered = null;
            synchronized (this.TOKEN_LOCK) {
                registered = this.TOKEN_TYPES.get(typeId);
            }

            LxTokenTypeInt type = registered != null ? registered.TYPE : null;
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
        return issueTokenInternal(tokenTypeId, owner, scope, false);
    }

    // IMPL — impl-only privileged issuance (NOT part of
    // LxTokenManagerInt): identical to issueToken except that types
    // whose bound isPubliclyIssuable flag is false may still be minted
    // — the composition root uses it for the "registry-unlock" root
    // credential through RegistryBootstrapModule.issueRootUnlockToken.
    // Same cast-gated trust model as registerPrivilegedRevoker:
    // reachable only by callers holding the concrete TokenManagerModule
    // inside the trusted JVM
    public ProcessingResult<LxTokenInt> issuePrivilegedToken(
        String tokenTypeId,
        String owner,
        LxTokenScopeInt scope
    ) {
        return issueTokenInternal(tokenTypeId, owner, scope, true);
    }

    private ProcessingResult<LxTokenInt> issueTokenInternal(
        String tokenTypeId,
        String owner,
        LxTokenScopeInt scope,
        boolean privilegedIssuance
    ) {
        DeferredResult<LxTokenInt> deferred = new DeferredResult<>();
        List<TokenRecordModule> expiredRecords = new ArrayList<>();

        try {
            // lifecycle-hardening b-03: fail fast post-stop — no new
            // token material may be minted into a wiped store
            if (this.STOPPED)
                deferred.reject(LogStatus.ERROR, "Cannot issue the token because the token manager is stopped.", "manager-stopped");
            else if (tokenTypeId == null || tokenTypeId.isEmpty())
                deferred.reject(LogStatus.ERROR, "Cannot issue the token because variable [tokenTypeId] is null or empty.", "missing-type-id");
            else if (scope == null)
                deferred.reject(LogStatus.ERROR, "Cannot issue the token because variable [scope] is null.", "missing-scope");
            else {
                ensureRegistryStoreRegistered();

                // AUD-SEC-003b / D-TSM-03 phase A: every user SPI call
                // (holder read, PUBLICLY_ISSUABLE gate, scope snapshot
                // normalization, validateScope(snapshot), getMaxActiveTokens)
                // runs with NO monitor held; a null plan
                // means the deferred outcome was already rejected
                IssuancePlan plan = prepareIssuancePlan(tokenTypeId, scope, deferred, privilegedIssuance);
                if (plan != null) {
                    synchronized (this.TOKEN_LOCK) {
                        issueTokenLocked(tokenTypeId, owner, plan, deferred, expiredRecords);
                    }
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

    // VALIDATION — TOK-04 / D-SEC-4/D-SEC-6 + AUD-SEC-003c / D-TSM-04:
    // two-phase protocol. Phase A (prepareValidationPreview) runs with
    // NO monitor held: a brief TOKEN_LOCK read fetches the record and
    // its type holder, cheap early-outs reject unknown/non-ACTIVE
    // records without user SPI, then the record VERSION epoch, the
    // scope verdict, authorizeUse and the constant-time secret compare
    // (against a copySecret snapshot wiped in finally) all execute
    // lock-free. Phase B (commitValidation) re-enters TOKEN_LOCK,
    // re-fetches the record and re-verifies identity + VERSION + ACTIVE
    // state — any interleaved transition linearizes as "state-changed" —
    // then performs lazy expiry, the cheap built-in rechecks and the
    // preview verdicts in denial order, and the single-use consume.
    // The presented handle's token id and secret accessor are invoked
    // exactly once and pinned into locals so a hostile LxTokenInt
    // cannot split the claimed id across store fetches and audit
    // fields. Every outcome emits TOKEN_VALIDATED /
    // TOKEN_VALIDATION_DENIED post-lock; a single-use success
    // additionally emits TOKEN_CONSUMED.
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
            // the presented handle's token id is pinned into ONE local:
            // foreign LxTokenInt getters may return different values per
            // call, and every store fetch, audit field and SPI-visible
            // decision must agree on the same claimed id
            String tokenId = token != null ? token.getTokenId() : null;

            if (token == null || tokenId == null || tokenId.isEmpty())
                deferred.reject(LogStatus.ERROR, "Cannot validate the token because variable [token] is null or has no token id.", "missing-token");
            else if (operation == null)
                deferred.reject(LogStatus.ERROR, "Cannot validate the token [" + tokenId + "] because variable [operation] is null.", "missing-operation");
            else if (targetSecurityId == null || targetSecurityId.isEmpty())
                deferred.reject(LogStatus.ERROR, "Cannot validate the token [" + tokenId + "] because variable [targetSecurityId] is null or empty.", "missing-target");
            else {
                // best-effort audit fields from the presented handle;
                // the locked sections overwrite them with the
                // authoritative record values when the record exists
                context.tokenId = tokenId;
                context.tokenTypeId = token.getTokenTypeId();
                context.owner = token.getOwner();

                ensureRegistryStoreRegistered();

                // phase A: lock-free preview — fills the deferred
                // outcome directly on the cheap early-outs, otherwise
                // returns the ValidationPreview consumed by phase B
                ValidationPreview preview = prepareValidationPreview(token, tokenId, operation, targetSecurityId, deferred, context);
                if (preview != null) {
                    synchronized (this.TOKEN_LOCK) {
                        commitValidation(preview, token, tokenId, operation, targetSecurityId, deferred, expiredRecords, consumedRecords, context);
                    }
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
                TokenRecordModule record = this.TOKEN_STORE.get(tokenId, TokenRecordModule.class, this.STORE_CREDENTIAL);
                if (record != null) {
                    found = true;
                    state = record.getState();
                    if (state == SecurityTokenState.ACTIVE && isTimeExpired(record, currentTimeMicros())) {
                        // lazy expiry transition: state flip + master
                        // secret wipe + issued-handle wipe inside
                        // TOKEN_LOCK, audit post-lock
                        record.setState(SecurityTokenState.EXPIRED);
                        record.wipeSecret();
                        wipeIssuedHandleSecretLocked(tokenId);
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
                for (String key : this.TOKEN_STORE.getRegisteredKeys(this.STORE_CREDENTIAL)) {
                    TokenRecordModule record = this.TOKEN_STORE.get(key, TokenRecordModule.class, this.STORE_CREDENTIAL);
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

                for (String key : this.TOKEN_STORE.getRegisteredKeys(this.STORE_CREDENTIAL)) {
                    TokenRecordModule record = this.TOKEN_STORE.get(key, TokenRecordModule.class, this.STORE_CREDENTIAL);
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
            // lifecycle-hardening b-03: post-stop every record is
            // already wiped — the sweep is a clean no-op success
            if (this.STOPPED)
                return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The token manager is stopped; the expired token sweep was skipped.", 0);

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

            TokenRecordModule record = this.TOKEN_STORE.get(tokenId, TokenRecordModule.class, this.STORE_CREDENTIAL);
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
    // AUD-SEC-003b / D-TSM-03 phase A — runs with NO monitor held: a
    // brief TOKEN_LOCK read fetches the registration holder, then every
    // user SPI call executes lock-free in a fixed order: the scope
    // normalization getters build the immutable TokenScopeModule
    // snapshot FIRST (read once, fail-closed "scope-rejected" on a
    // null/empty normalized value before any further SPI), then
    // validateScope and the per-call getMaxActiveTokens policy read —
    // validateScope evaluates the SNAPSHOT itself so the validated
    // value IS the stored value (FINAL-SEC-001). Returns null when the
    // deferred outcome was already rejected; a null-holder plan still
    // enters the locked section so the inside-lock recheck emits the
    // authoritative "unknown-type"/"type-changed" rejection
    private IssuancePlan prepareIssuancePlan(
        String tokenTypeId,
        LxTokenScopeInt scope,
        DeferredResult<LxTokenInt> deferred,
        boolean privilegedIssuance
    ) {
        RegisteredTokenType holder;
        synchronized (this.TOKEN_LOCK) {
            holder = this.TOKEN_TYPES.get(tokenTypeId);
        }

        if (holder == null)
            return new IssuancePlan(null, null, 0, 0, 0);

        // FSR-03 / SEC-004: a type bound with isPubliclyIssuable ==
        // false (the "registry-unlock" root credential) is minted only
        // through the impl-only privileged channel — the public
        // issueToken path fails closed HERE, before any further user
        // SPI runs, so in-process callers holding only the
        // LxTokenManagerInt surface cannot forge the credential. The
        // verdict reads the registration-time bound scalar, never live
        // type SPI
        if (!privilegedIssuance && !holder.PUBLICLY_ISSUABLE) {
            deferred.reject(LogStatus.SECURITY, "Cannot issue the token of type [" + tokenTypeId + "] because the token type does not permit issuance through the public token manager path.", "type-not-issuable");
            return null;
        }

        LxTokenTypeInt type = holder.TYPE;

        // AUD-SEC-001 / D-TSM-01 + FINAL-SEC-001: normalize the
        // caller-supplied scope into the built-in immutable
        // TokenScopeModule snapshot FIRST — the two getters are user
        // SPI and therefore run here, outside the monitor, exactly
        // once per call, so no later read can observe different
        // values. A null or empty normalized target/operation set is
        // malformed input: fail closed with the same "scope-rejected"
        // detail BEFORE any further user SPI runs. The SAME snapshot
        // instance is bound to the record, the handle AND the
        // validateScope verdict below, so a shifting or mutable foreign
        // scope can never split the issuance decision from the stored
        // privileges
        TokenScopeModule scopeSnapshot = new TokenScopeModule(
            scope.getTargetSecurityId(),
            scope.getPermittedOperations()
        );
        if (scopeSnapshot.getTargetSecurityId() == null
            || scopeSnapshot.getTargetSecurityId().isEmpty()
            || scopeSnapshot.getPermittedOperations() == null
            || scopeSnapshot.getPermittedOperations().isEmpty()) {
            deferred.reject(LogStatus.ERROR, "Cannot issue the token of type [" + tokenTypeId + "] because the scope was rejected.", "scope-rejected");
            return null;
        }

        // issuance-time scope validation delegated to the type policy —
        // the SNAPSHOT is evaluated, never the foreign caller-supplied
        // object, closing the validate-vs-store TOCTOU
        ProcessingResult<Boolean> scopeResult = type.validateScope(scopeSnapshot);
        if (scopeResult == null || !scopeResult.getSuccess()) {
            LogStatus scopeStatus = scopeResult != null ? scopeResult.getLogStatus() : LogStatus.ERROR;
            deferred.reject(scopeStatus, "Cannot issue the token of type [" + tokenTypeId + "] because the scope was rejected.", "scope-rejected");
            return null;
        }

        // per-call policy read: RegistryUnlockTokenTypeModule resolves
        // the latched RootProtectionModule limit lazily, so the value
        // is fetched once per issueToken call BEFORE the lock — only
        // the policy VALUE leaves the monitor; the count-vs-limit
        // check itself stays atomic inside
        int maxActiveTokens = type.getMaxActiveTokens();

        // security-module env wiring: the manager-default secret length
        // and the token-id retry budget are resolved ONCE here, lock-free,
        // so the locked issuance section never touches the module
        // registry (TOKEN_LOCK -> module-store ordering stays out of the
        // lock graph); an absent SecurityModule reproduces the previous
        // hardcoded defaults through the resolvers' fail-safe paths
        int defaultSecretLengthChars = TokenSecretModule.resolveDefaultSecretLengthChars();
        int idGenerationAttempts = resolveTokenIdGenerationAttempts();

        return new IssuancePlan(holder, scopeSnapshot, maxActiveTokens, defaultSecretLengthChars, idGenerationAttempts);
    }

    // the atomic issuance section — phase B of the D-TSM-03 two-phase
    // protocol; runs strictly inside TOKEN_LOCK fed by the lock-free
    // IssuancePlan; fills the DeferredResult and NEVER constructs a
    // ProcessingResult or emits an event here (T-0002). Compensating
    // cleanup removes the record and wipes the master secret on ANY
    // post-insert failure
    private void issueTokenLocked(
        String tokenTypeId,
        String owner,
        IssuancePlan plan,
        DeferredResult<LxTokenInt> deferred,
        List<TokenRecordModule> expiredRecords
    ) {
        // lifecycle-hardening b-03/b-07: STOPPED re-check under
        // TOKEN_LOCK — the pre-lock volatile read in issueTokenInternal
        // can be stale by the time this commit runs; without it an
        // issuance that passed the fast-path gate before stop() would
        // mint a live record + handle into an already-swept store whose
        // secrets are then never wiped
        if (this.STOPPED) {
            deferred.reject(LogStatus.ERROR, "Cannot issue the token because the token manager is stopped.", "manager-stopped");
            return;
        }

        // holder-identity recheck: the registration the pre-lock SPI
        // ran against must still be the live one. No unregister exists
        // and re-registration of the same id is rejected, so a mismatch
        // means the type appeared inside the pre-lock/lock gap and its
        // policy was never evaluated — reject instead of issuing under
        // an unverified holder
        RegisteredTokenType registered = this.TOKEN_TYPES.get(tokenTypeId);
        if (registered == null) {
            deferred.reject(LogStatus.ERROR, "Cannot issue the token because the token type [" + tokenTypeId + "] is not registered.", "unknown-type");
            return;
        }
        if (registered != plan.HOLDER) {
            deferred.reject(LogStatus.ERROR, "Cannot issue the token of type [" + tokenTypeId + "] because the token type registration changed during issuance.", "type-changed");
            return;
        }

        // lazy expiry pass: due ACTIVE records of ANY type transition to
        // EXPIRED with secret wipe inside this same lock hold, so the
        // active count below is computed on the post-transition state
        sweepExpiredLocked(currentTimeMicros(), expiredRecords);

        // active-token limit: count = ACTIVE && !timeExpired, computed
        // inside TOKEN_LOCK so concurrent issuance cannot bypass it;
        // only the policy VALUE was pre-read in phase A — the
        // check-and-insert atomicity is preserved bit-for-bit
        if (plan.MAX_ACTIVE_TOKENS > 0 && countActiveTokensLocked(tokenTypeId) >= plan.MAX_ACTIVE_TOKENS) {
            deferred.reject(LogStatus.WARNING, "Cannot issue the token of type [" + tokenTypeId + "] because the active token limit [" + plan.MAX_ACTIVE_TOKENS + "] is reached.", "limit-reached");
            return;
        }

        // unique public id — collision-checked against the live store;
        // the retry budget was resolved lock-free into the plan so this
        // section performs no module-registry read under TOKEN_LOCK
        String tokenId = generateUniqueTokenIdLocked(plan);
        if (tokenId == null) {
            deferred.reject(LogStatus.ERROR, "Cannot issue the token of type [" + tokenTypeId + "] because a unique token id could not be generated.", "id-generation-failed");
            return;
        }

        // secret generation — a null or empty char[] is an issuance
        // failure, never an empty-secret token (generate() returns
        // char[0] on internal failure). A non-positive type-declared
        // length falls back to the security-module manager default
        // resolved into the plan (SECURITY_TOKEN_SECRET_LENGTH_CHARS,
        // or the built-in 32 when the module is absent)
        char[] secret = TokenSecretModule.generate(registered.SECRET_LENGTH_CHARS > 0 ? registered.SECRET_LENGTH_CHARS : plan.DEFAULT_SECRET_LENGTH_CHARS);
        if (secret == null || secret.length == 0) {
            deferred.reject(LogStatus.ERROR, "Cannot issue the token of type [" + tokenTypeId + "] because the secret generation failed.", "secret-generation-failed");
            return;
        }

        long issuedAtMicros = currentTimeMicros();
        Long ttlMicros = registered.DEFAULT_TTL_MICROS;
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
            plan.SCOPE_SNAPSHOT,
            secret
        );
        Arrays.fill(secret, '\0');

        // record insert — the universal keyed store rejects a duplicate
        // ACTIVE key; on rejection only the master secret needs wiping
        // because nothing was stored
        ProcessingResult<Boolean> insertResult = this.TOKEN_STORE.register(OWNER_TOKEN_MANAGER, tokenId, record, this.STORE_CREDENTIAL);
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
                plan.SCOPE_SNAPSHOT,
                handleSecret,
                this,
                registered.PRIVILEGED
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
            // token — the record is removed and its master secret wiped.
            // F16: the compensating remove result is checked — a failed
            // remove would leave the wiped record stored, so it is
            // logged instead of silently ignored (best-effort cleanup;
            // the issuance rejection below still stands either way)
            ProcessingResult<Boolean> removeResult = this.TOKEN_STORE.remove(tokenId, this.STORE_CREDENTIAL);
            if (removeResult == null || !removeResult.getSuccess())
                ProcessingResult.error(LogStatus.ERROR, "Cannot issue the token [" + tokenId + "] because the compensating token store remove failed.");
            record.wipeSecret();
            deferred.reject(LogStatus.ERROR, "Cannot issue the token [" + tokenId + "] because the token handle could not be built.", "handle-build-failed");
            return;
        }

        // F29: register the minted handle so every later terminal
        // transition (revoke/expire/consume) wipes its private secret
        // copy under the same TOKEN_LOCK discipline — tracking starts
        // only here, so the compensating paths above never hold a
        // handle reference and need no handle wipe
        trackIssuedHandleLocked(tokenId, handle);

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

        TokenRecordModule record = this.TOKEN_STORE.get(tokenId, TokenRecordModule.class, this.STORE_CREDENTIAL);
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
        wipeIssuedHandleSecretLocked(tokenId);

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
        for (String key : this.TOKEN_STORE.getRegisteredKeys(this.STORE_CREDENTIAL)) {
            TokenRecordModule record = this.TOKEN_STORE.get(key, TokenRecordModule.class, this.STORE_CREDENTIAL);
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
            wipeIssuedHandleSecretLocked(record.getTokenId());
            revokedRecords.add(record);
        }

        // active tokens for the target exist but none were revocable
        // by this revoker — a permission denial, not a silent no-op
        if (bulk.matched > 0 && revokedRecords.isEmpty())
            bulk.denied = true;
    }

    // AUD-SEC-003c / D-TSM-04 phase A — the lock-free validation
    // preview: a brief TOKEN_LOCK read fetches the stored record and
    // its registration holder, then the monitor is released BEFORE any
    // user SPI runs. Cheap early-outs (unknown record, non-ACTIVE
    // state) reject directly into the deferred outcome so dead tokens
    // never reach authorizeUse/useSecret; a due-but-ACTIVE record still
    // previews because its lazy expiry transition must be performed by
    // the phase-B commit. Returns null when the deferred outcome was
    // already rejected; otherwise the ValidationPreview carries the
    // record, holder, captured VERSION epoch and every SPI verdict
    private ValidationPreview prepareValidationPreview(
        LxTokenInt token,
        String tokenId,
        SecurityOperationKind operation,
        String targetSecurityId,
        DeferredResult<Boolean> deferred,
        AuditContext context
    ) {
        TokenRecordModule record;
        RegisteredTokenType holder;
        synchronized (this.TOKEN_LOCK) {
            record = this.TOKEN_STORE.get(tokenId, TokenRecordModule.class, this.STORE_CREDENTIAL);
            holder = record != null ? this.TOKEN_TYPES.get(record.getTokenTypeId()) : null;
        }

        if (record == null) {
            deferred.reject(LogStatus.WARNING, "Cannot validate the token [" + tokenId + "] because no such token is registered.", "unknown-token");
            return null;
        }

        // authoritative identity for the audit event comes from the
        // stored record, never from the presented handle snapshot
        context.tokenTypeId = record.getTokenTypeId();
        context.owner = record.getOwner();

        // non-ACTIVE is terminal: reject without running user SPI. A
        // due-but-ACTIVE record proceeds — phase B performs the lazy
        // expiry transition inside the commit hold
        if (record.getState() != SecurityTokenState.ACTIVE) {
            deferred.reject(LogStatus.WARNING, "Cannot validate the token [" + tokenId + "] because its state is [" + record.getState() + "].", "not-active");
            return null;
        }

        ValidationPreview preview = new ValidationPreview(record, holder);

        // capture the state epoch and the scope verdict with NO monitor
        // held; the commit phase re-verifies the epoch under TOKEN_LOCK
        // so any interleaved transition denies "state-changed"
        preview.VERSION = record.getVersion();
        LxTokenScopeInt scope = record.getScope();
        preview.SCOPE_PERMITS = scope != null && scope.permits(operation, targetSecurityId);

        // usage-time type policy hook — user SPI with NO monitor held;
        // a null holder (unregistered type id, reachable only through
        // the documented getRegistryStore escape) leaves the verdict
        // null and the commit emits "unknown-type" instead
        if (holder != null)
            preview.AUTHORIZE_RESULT = holder.TYPE.authorizeUse(token, operation, targetSecurityId);

        // constant-time secret match against a master SNAPSHOT taken
        // lock-free: the record's live array is never exposed to
        // user-reachable code and the snapshot is wiped in finally. A
        // concurrent wipe implies a setState transition, which bumps
        // VERSION and makes the commit recheck deny "state-changed" —
        // so a true verdict is only honored when no transition
        // interleaved between preview and commit
        char[] masterSnapshot = record.copySecret();
        try {
            LxTokenSecretInt presentedSecret = token.getSecret();
            if (presentedSecret != null) {
                presentedSecret.useSecret(new LxTokenSecretInt.TokenSecretAction() {
                    @Override
                    public void execute(
                        char[] secretCopy
                    ) {
                        preview.SECRET_MATCHED = TokenSecretModule.constantTimeEquals(masterSnapshot, secretCopy);
                    }
                });
            }
        }
        finally {
            Arrays.fill(masterSnapshot, '\0');
        }

        return preview;
    }

    // AUD-SEC-003c / D-TSM-04 phase B — the validation commit: runs
    // strictly inside TOKEN_LOCK fed by the lock-free ValidationPreview
    // and fills the DeferredResult, the expired/consumed record lists
    // and the audit context; NEVER constructs a ProcessingResult or
    // emits an event here (T-0002). ZERO user SPI executes in this
    // hold — only built-in record/holder field reads — so the epoch
    // recheck is the linearization point: record identity + VERSION +
    // ACTIVE state are re-verified before any preview verdict is
    // consulted, in the original denial order
    private void commitValidation(
        ValidationPreview preview,
        LxTokenInt token,
        String tokenId,
        SecurityOperationKind operation,
        String targetSecurityId,
        DeferredResult<Boolean> deferred,
        List<TokenRecordModule> expiredRecords,
        List<TokenRecordModule> consumedRecords,
        AuditContext context
    ) {
        TokenRecordModule record = this.TOKEN_STORE.get(tokenId, TokenRecordModule.class, this.STORE_CREDENTIAL);
        if (record == null) {
            deferred.reject(LogStatus.WARNING, "Cannot validate the token [" + tokenId + "] because no such token is registered.", "unknown-token");
            return;
        }

        // authoritative identity for the audit event comes from the
        // stored record, never from the presented handle snapshot
        context.tokenTypeId = record.getTokenTypeId();
        context.owner = record.getOwner();

        // epoch recheck — ALL THREE required: the SAME record object at
        // the SAME version. The identity check closes the
        // getRegistryStore()-replace-same-key misuse where a different
        // record could coincidentally share the version; any interleaved
        // revoke/consume/expiry transition bumps VERSION
        if (record != preview.RECORD || record.getVersion() != preview.VERSION) {
            deferred.reject(LogStatus.WARNING, "Cannot validate the token [" + tokenId + "] because its state changed during validation.", "state-changed");
            return;
        }

        // belt: a transition landing between the phase-A state read and
        // its version capture is invisible to the version recheck alone
        // (the captured version already reflects it) — re-verify ACTIVE
        SecurityTokenState state = record.getState();
        if (state != SecurityTokenState.ACTIVE) {
            deferred.reject(LogStatus.WARNING, "Cannot validate the token [" + tokenId + "] because its state is [" + state + "].", "not-active");
            return;
        }

        // lazy expiry inside THIS hold: a due ACTIVE record transitions
        // to EXPIRED + secret wipe and denies — the same linearization
        // as every other lifecycle transition
        if (isTimeExpired(record, currentTimeMicros())) {
            record.setState(SecurityTokenState.EXPIRED);
            record.wipeSecret();
            wipeIssuedHandleSecretLocked(tokenId);
            expiredRecords.add(record);
            deferred.reject(LogStatus.WARNING, "Cannot validate the token [" + tokenId + "] because its state is [EXPIRED].", "not-active");
            return;
        }

        // cheap built-in rechecks with NO user SPI: the scope permits
        // verdict on the immutable snapshot and the registration holder
        // identity — TOKEN_TYPES never unregisters and re-registration
        // is rejected, so a mismatch means the documented store escape
        // was used. The permits() dispatch is safe under TOKEN_LOCK
        // because a stored record's SCOPE is always the built-in
        // immutable TokenScopeModule snapshot bound at issuance
        // (D-TSM-01 normalization) and TokenRecordModule's ctor is
        // package-private with the manager as sole caller — foreign
        // LxTokenScopeInt code can never reach this call
        LxTokenScopeInt scope = record.getScope();
        boolean scopePermits = scope != null && scope.permits(operation, targetSecurityId);
        RegisteredTokenType registered = this.TOKEN_TYPES.get(record.getTokenTypeId());
        if (registered != preview.HOLDER) {
            deferred.reject(LogStatus.ERROR, "Cannot validate the token [" + tokenId + "] because the token type [" + record.getTokenTypeId() + "] registration changed during validation.", "type-changed");
            return;
        }
        if (registered == null) {
            deferred.reject(LogStatus.ERROR, "Cannot validate the token [" + tokenId + "] because the token type [" + record.getTokenTypeId() + "] is not registered.", "unknown-type");
            return;
        }

        // preview verdicts in the original denial order: scope, then
        // type policy, then the secret compare — the compare already
        // ran lock-free against a snapshot, and reaching this point
        // proves no transition interleaved, so its verdict is current
        if (!preview.SCOPE_PERMITS || !scopePermits) {
            deferred.reject(LogStatus.WARNING, "Cannot validate the token [" + tokenId + "] because the scope does not permit operation [" + operation + "] on target [" + targetSecurityId + "].", "scope-denied");
            return;
        }

        ProcessingResult<Boolean> authorizeResult = preview.AUTHORIZE_RESULT;
        if (authorizeResult == null || !authorizeResult.getSuccess()) {
            LogStatus policyStatus = authorizeResult != null ? authorizeResult.getLogStatus() : LogStatus.ERROR;
            deferred.reject(policyStatus, "Cannot validate the token [" + tokenId + "] because the token type [" + record.getTokenTypeId() + "] usage policy denied the operation.", "type-policy-denied");
            return;
        }

        if (!preview.SECRET_MATCHED) {
            deferred.reject(LogStatus.SECURITY, "Cannot validate the token [" + tokenId + "] because the secret does not match.", "secret-mismatch");
            return;
        }

        // single-use consume inside THIS hold — atomic with the
        // epoch-verified authorization: ACTIVE->REVOKED + master-secret
        // wipe linearize identically to revokeToken (consume is a
        // revocation with a distinguishing audit detail, not a fourth
        // state), and the handle's own secret copy is wiped so the
        // consumed credential cannot be replayed. wipeIssuedHandle-
        // SecretLocked covers the tracked issued handle; the extra
        // instanceof clear also covers a presented TokenModule that is
        // not the tracked instance (e.g. a same-package forged handle)
        if (registered.SINGLE_USE) {
            record.setState(SecurityTokenState.REVOKED);
            record.wipeSecret();
            consumedRecords.add(record);
            wipeIssuedHandleSecretLocked(tokenId);
            if (token instanceof TokenModule)
                ((TokenModule) token).clearSecret();
        }

        deferred.complete(true, LogStatus.INFO, "The token [" + tokenId + "] was validated for operation [" + operation + "] on target [" + targetSecurityId + "].", null, Boolean.TRUE);
    }

    // lazy expiry transition shared by issueToken / getTokenState /
    // getTokenIds / sweepExpiredTokens / revokeToken /
    // revokeTokensForTarget / validateToken commit: every ACTIVE
    // record whose expiresAtMicros is due flips to EXPIRED and has
    // its master secret AND its issued handle's secret copy wiped —
    // all inside the caller's TOKEN_LOCK hold; the transitioned
    // records are collected for post-lock TOKEN_EXPIRED audit events
    private void sweepExpiredLocked(
        long nowMicros,
        List<TokenRecordModule> expiredRecords
    ) {
        // F29 boundedness: drop tracking entries whose handle was
        // GC'd or already cleared through another path — runs on every
        // locked lifecycle pass so ISSUED_HANDLES cannot grow past
        // the set of live issued handles
        purgeIssuedHandleRefsLocked();

        for (String key : this.TOKEN_STORE.getRegisteredKeys(this.STORE_CREDENTIAL)) {
            TokenRecordModule record = this.TOKEN_STORE.get(key, TokenRecordModule.class, this.STORE_CREDENTIAL);
            if (record == null)
                continue;

            if (record.getState() != SecurityTokenState.ACTIVE)
                continue;

            if (!isTimeExpired(record, nowMicros))
                continue;

            record.setState(SecurityTokenState.EXPIRED);
            record.wipeSecret();
            wipeIssuedHandleSecretLocked(record.getTokenId());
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
        for (String key : this.TOKEN_STORE.getRegisteredKeys(this.STORE_CREDENTIAL)) {
            TokenRecordModule record = this.TOKEN_STORE.get(key, TokenRecordModule.class, this.STORE_CREDENTIAL);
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
    // is a String identifier, never secret material. The retry budget
    // arrives via the lock-free IssuancePlan — the module registry is
    // never read while TOKEN_LOCK is held
    private String generateUniqueTokenIdLocked(
        IssuancePlan plan
    ) {
        int idGenerationAttempts = plan != null && plan.ID_GENERATION_ATTEMPTS > 0 ? plan.ID_GENERATION_ATTEMPTS : TOKEN_ID_GENERATION_ATTEMPTS;

        for (int attempt = 0; attempt < idGenerationAttempts; attempt++) {
            String tokenId = "tok-" + Long.toUnsignedString(ID_RANDOM.nextLong(), 36) + Long.toUnsignedString(ID_RANDOM.nextLong(), 36);
            if (!this.TOKEN_STORE.exists(tokenId, this.STORE_CREDENTIAL))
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
        // lifecycle-hardening b-03: post-stop the registration attempt
        // is skipped entirely — registerConsumerRegistryStore is a
        // registry mutation the a-02/a-04 shutdown gates may deny, and
        // an unregistered-or-frozen store still serves the credential-
        // gated reads the remaining paths need. Issuance/registration
        // never reach this point post-stop (they fail fast on STOPPED)
        if (this.STOPPED)
            return;

        ModuleManager.registerConsumerRegistryStore(this.TOKEN_STORE);
    }

    // IMPL — impl-only privileged-revoker registry (NOT part of
    // LxTokenManagerInt): the composition root registers
    // administrative revoker principals allowed to revoke tokens they
    // do not own. Registration is linearized under TOKEN_LOCK and is
    // idempotent — re-registering the same principal is a success.
    // FINAL-SEC-003 Model A: the revoker string is a TRUSTED CLAIM —
    // no authentication is performed; the authorized production caller
    // is the composition root (RegistryBootstrapModule is the designated
    // site for privileged-revoker registration alongside
    // issueRootUnlockToken). Same cast-gated trust model as
    // registerPrivilegedTokenType: reachable only by callers holding
    // the concrete TokenManagerModule inside the trusted JVM
    public ProcessingResult<Boolean> registerPrivilegedRevoker(
        String revoker
    ) {
        try {
            // lifecycle-hardening b-03: fail fast post-stop — the
            // privileged channel is closed with the public one
            if (this.STOPPED)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot register the privileged revoker because the token manager is stopped.");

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

    // security-module env wiring: the token-id collision-retry budget is
    // resolved lazily from the latched SecurityModule so issuance honors
    // SECURITY_TOKEN_ID_GENERATION_ATTEMPTS; an absent module (or a
    // failed lookup) reproduces the built-in TOKEN_ID_GENERATION_ATTEMPTS
    // fail-safe. Called ONLY from the lock-free issuance phase — never
    // under TOKEN_LOCK — same module-registry ordering rule as
    // TokenSecretModule.resolveDefaultSecretLengthChars
    static int resolveTokenIdGenerationAttempts() {
        try {
            SecurityModule securityModule = ModuleManager.getModule(SecurityModule.class);

            if (securityModule != null && securityModule.SECURITY_TOKEN_ID_GENERATION_ATTEMPTS > 0)
                return securityModule.SECURITY_TOKEN_ID_GENERATION_ATTEMPTS;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving the token id generation attempts.", e);
        }

        return TOKEN_ID_GENERATION_ATTEMPTS;
    }

    // F29: register the freshly minted handle so every later terminal
    // transition can wipe its private secret copy; keyed by the public
    // token id — one handle per issued record, and ids are unique, so
    // put can never displace a live tracking entry. Runs strictly
    // inside the caller's TOKEN_LOCK hold
    private void trackIssuedHandleLocked(
        String tokenId,
        TokenModule handle
    ) {
        this.ISSUED_HANDLES.put(tokenId, new WeakReference<>(handle));
    }

    // lifecycle-hardening b-03 — teardown ownership: the token
    // authority is core infrastructure; teardownOrder -10 places the
    // secret sweep adjacent to SecretManagerModule (also -10 — LIFO
    // tie-break stops the token authority first among equals) and EARLY
    // in CORE_INFRA so every consumer releases token handles before
    // the store is wiped
    @Override
    public TeardownOwnership teardownOwnership() {
        return TeardownOwnership.CORE_INFRA;
    }

    @Override
    public int teardownOrder() {
        return -10;
    }

    // lifecycle-hardening b-03 — shutdown secret sweep: under ONE
    // TOKEN_LOCK hold, every stored TokenRecordModule's master secret
    // and every issued TokenModule handle copy are zeroed through the
    // existing char[] wipe paths — for ALL states (wipeSecret is
    // idempotent; expired/revoked/consumed records are already zeroed,
    // re-wiping is a no-op). NO state transitions run: a shutdown must
    // not emit per-token audit events, so the sweep counts records and
    // released handle-tracking entries and emits ONE summary result
    // AFTER the lock releases (T-0002 DeferredResult discipline — only
    // field wipes happen inside the monitor, and TOKEN_LOCK stays a
    // leaf: no ModuleManager/registry-mutating calls inside, only
    // credential-carrying store READS plus object-field mutation — the
    // same sanctioned category as TokenRecordModule.wipeSecret).
    // ISSUED_HANDLES.clear() then drops any remaining weak refs
    // deterministically. Idempotent: the STOPPED flag inside the same
    // hold makes a second call a success no-op, and a racing
    // issueToken either completes its commit before the wipe (its
    // record is then swept too — the loop re-reads the live key set
    // under the hold) or observes STOPPED and fails fast.
    @Override
    public ProcessingResult<Boolean> stop() {
        int wipedRecords = 0;
        int releasedHandleRefs = 0;
        boolean swept = false;

        synchronized (this.TOKEN_LOCK) {
            if (!this.STOPPED) {
                int handleRefsBefore = this.ISSUED_HANDLES.size();

                for (String key : this.TOKEN_STORE.getRegisteredKeys(this.STORE_CREDENTIAL)) {
                    TokenRecordModule record = this.TOKEN_STORE.get(key, TokenRecordModule.class, this.STORE_CREDENTIAL);
                    if (record == null)
                        continue;

                    record.wipeSecret();
                    wipedRecords++;

                    String tokenId = record.getTokenId();
                    if (tokenId != null)
                        wipeIssuedHandleSecretLocked(tokenId);
                }

                // phantom/cleared refs that never matched a record are
                // released too; the map is bounded by live handles but
                // clearing makes the release deterministic
                this.ISSUED_HANDLES.clear();
                releasedHandleRefs = handleRefsBefore;
                this.STOPPED = true;
                swept = true;
            }
        }

        if (!swept)
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The token manager was already stopped.", true);

        // ONE summary line — identifiers and counts only, never secret
        // material; emitted outside TOKEN_LOCK per T-0002
        return ProcessingResult.success(LogStatus.INFO, "The token manager shutdown secret sweep completed; records [" + wipedRecords + "], issued-handle refs [" + releasedHandleRefs + "].", true);
    }

    // F29: terminal-transition wipe of the ISSUED handle's own secret
    // copy — the record's master array is wiped separately by the
    // caller; this clears the defensive copy retained inside the
    // TokenModule so a kept LxTokenInt reference cannot keep live
    // proof material after REVOKED/EXPIRED/CONSUMED. Runs inside the
    // caller's TOKEN_LOCK hold; TokenModule.clearSecret() is
    // terminal+idempotent under the secret's own monitor (T-0002: no
    // ProcessingResult or audit event is constructed on the success
    // path — the only log emission is the exceptional catch inside
    // TokenSecretModule.clear, same discipline as record.wipeSecret).
    // The tracking entry is dropped on wipe so ISSUED_HANDLES stays
    // bounded; a missing or phantom entry is a no-op
    private void wipeIssuedHandleSecretLocked(
        String tokenId
    ) {
        try {
            if (tokenId == null)
                return;

            WeakReference<TokenModule> reference = this.ISSUED_HANDLES.remove(tokenId);
            if (reference == null)
                return;

            TokenModule handle = reference.get();
            if (handle != null)
                handle.clearSecret();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while wiping the issued handle secret [" + tokenId + "].", e);
        }
    }

    // F29 boundedness: drop tracking entries whose handle was GC'd
    // (phantom weak reference) or whose secret was already cleared
    // through another path (e.g. a package-private clearSecret call);
    // invoked at the top of sweepExpiredLocked so it piggybacks on
    // every locked lifecycle pass under TOKEN_LOCK
    private void purgeIssuedHandleRefsLocked() {
        try {
            Iterator<Map.Entry<String, WeakReference<TokenModule>>> iterator = this.ISSUED_HANDLES.entrySet().iterator();
            while (iterator.hasNext()) {
                Map.Entry<String, WeakReference<TokenModule>> entry = iterator.next();
                TokenModule handle = entry.getValue().get();
                if (handle == null || handle.getSecret().isCleared())
                    iterator.remove();
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while purging the issued handle references.", e);
        }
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

    // AUD-SEC-003b / D-TSM-03: lock-free phase-A carrier for issuance —
    // the registration holder read plus every user SPI result
    // (validateScope verdict, per-call active limit, normalized scope
    // snapshot) captured BEFORE TOKEN_LOCK; the locked section only
    // rechecks holder identity and consumes these values. A null
    // HOLDER means the type was unregistered at phase-A read time —
    // the locked recheck then emits "unknown-type" or "type-changed"
    private static final class IssuancePlan {

        private final RegisteredTokenType HOLDER;
        private final TokenScopeModule SCOPE_SNAPSHOT;
        private final int MAX_ACTIVE_TOKENS;
        // security-module values resolved lock-free in phase A: the
        // manager-default secret length (0 only on the null-holder
        // early-out plan, which never reaches secret generation) and
        // the token-id retry budget (falls back to the built-in
        // constant inside generateUniqueTokenIdLocked when non-positive)
        private final int DEFAULT_SECRET_LENGTH_CHARS;
        private final int ID_GENERATION_ATTEMPTS;

        private IssuancePlan(
            RegisteredTokenType holder,
            TokenScopeModule scopeSnapshot,
            int maxActiveTokens,
            int defaultSecretLengthChars,
            int idGenerationAttempts
        ) {
            this.HOLDER = holder;
            this.SCOPE_SNAPSHOT = scopeSnapshot;
            this.MAX_ACTIVE_TOKENS = maxActiveTokens;
            this.DEFAULT_SECRET_LENGTH_CHARS = defaultSecretLengthChars;
            this.ID_GENERATION_ATTEMPTS = idGenerationAttempts;
        }

    }

    // AUD-SEC-003c / D-TSM-04: lock-free phase-A carrier for validation —
    // the previewed record and its registration holder plus the
    // captured VERSION epoch and every user-SPI verdict (scope permits,
    // authorizeUse result, secret match) gathered BEFORE TOKEN_LOCK;
    // the commit phase re-verifies record identity + VERSION + ACTIVE
    // state under the monitor and then consults these verdicts in
    // denial order. VERSION/SCOPE_PERMITS/AUTHORIZE_RESULT/
    // SECRET_MATCHED are filled during the preview; RECORD and HOLDER
    // are fixed at the brief lock read
    private static final class ValidationPreview {

        private final TokenRecordModule RECORD;
        private final RegisteredTokenType HOLDER;
        private int VERSION;
        private boolean SCOPE_PERMITS;
        private ProcessingResult<Boolean> AUTHORIZE_RESULT;
        private boolean SECRET_MATCHED;

        private ValidationPreview(
            TokenRecordModule record,
            RegisteredTokenType holder
        ) {
            this.RECORD = record;
            this.HOLDER = holder;
        }

    }

    // AUD-SEC-003a / D-TSM-02: registration-time binding of the cheap
    // LxTokenTypeInt policy scalars. SECRET_LENGTH_CHARS,
    // DEFAULT_TTL_MICROS, SINGLE_USE and PUBLICLY_ISSUABLE (FSR-03) are
    // read ONCE in registerTokenType (outside TOKEN_LOCK) so issuance
    // never re-invokes that SPI under the monitor — a type impl
    // returning different values per call sees the registration-time
    // values. getMaxActiveTokens is deliberately NOT bound here: the
    // registry-unlock type resolves the latched RootProtectionModule
    // limit lazily per call (D-TSM-03). TYPE stays live for the
    // pre-lock validateScope on issuance and the lock-free authorizeUse
    // preview on validation (D-TSM-04).
    // FSR-03 F1: PRIVILEGED records the REGISTRATION CHANNEL (true only
    // for registerPrivilegedTokenType) — it is stamped onto every
    // issued TokenModule handle and is the capability signal the
    // registry protection boundary trusts for root UNLOCK/WRITE
    private static final class RegisteredTokenType {

        private final LxTokenTypeInt TYPE;
        private final int SECRET_LENGTH_CHARS;
        private final Long DEFAULT_TTL_MICROS;
        private final boolean SINGLE_USE;
        private final boolean PUBLICLY_ISSUABLE;
        private final boolean PRIVILEGED;

        private RegisteredTokenType(
            LxTokenTypeInt type,
            int secretLengthChars,
            Long defaultTtlMicros,
            boolean singleUse,
            boolean publiclyIssuable,
            boolean privileged
        ) {
            this.TYPE = type;
            this.SECRET_LENGTH_CHARS = secretLengthChars;
            this.DEFAULT_TTL_MICROS = defaultTtlMicros;
            this.SINGLE_USE = singleUse;
            this.PUBLICLY_ISSUABLE = publiclyIssuable;
            this.PRIVILEGED = privileged;
        }

    }
}
