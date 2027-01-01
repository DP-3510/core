package io.github.dp3510.core.registry;
// java
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
// mvn
// own
import io.github.dp3510.core.core.ModuleManagerModule;
import io.github.dp3510.core.interfaces.registry.LxRegistryEntryInt;
import io.github.dp3510.core.interfaces.registry.LxRegistryInt;
import io.github.dp3510.core.interfaces.registry.LxRegistryMutationGateInt;
import io.github.dp3510.core.interfaces.registry.RegistryEntryState;
import io.github.dp3510.core.interfaces.registry.RegistryLockState;
import io.github.dp3510.core.interfaces.security.LxModuleSecInt;
import io.github.dp3510.core.interfaces.security.LxSecurityPolicyInt;
import io.github.dp3510.core.interfaces.security.LxTokenInt;
import io.github.dp3510.core.interfaces.security.LxTokenScopeInt;
import io.github.dp3510.core.interfaces.security.ModuleProtectionState;
import io.github.dp3510.core.interfaces.security.SecurityOperationKind;
import io.github.dp3510.core.lifecycle.CoreLifecycleStatus;
import io.github.dp3510.core.security.OpenSecurityPolicyModule;
import io.github.dp3510.core.security.TokenModule;
import io.github.dp3510.core.terminal.TerminalModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// universal registry implementation: typed and keyed entry storage with
// metadata, a per-registry LOCK/UNLOCK mutation gate and REMOVED tombstones;
// every mutating operation returns ProcessingResult and is rejected while
// the registry is LOCKED
//
// concurrency: a single monitor (MUTATION_LOCK) guards the lock state, both
// entry indexes and the entry metadata map; critical sections only compute
// an outcome and the ProcessingResult is constructed AFTER the monitor is
// released — ProcessingResult construction prints through OUTPUT_LOCK and
// must never run inside a registry lock (T-0002 ABBA rule)
//
// ur-04 root protection (D-UR-2, no exceptions): on a ROOT registry the
// no-arg requestUnlock() is always rejected — UNLOCK requires an
// LxTokenInt credential whose scope binds this registry id and permits
// the operation, issued through the universal token infrastructure
// (sec-03, D-SEC-8: the retired specialized unlock-token class is
// subsumed by the registered "registry-unlock" token type) and handed
// out by the composition root
// (RegistryBootstrapModule.issueRootUnlockToken).
// Non-root registries keep the unprivileged contract transition: their
// LOCK/UNLOCK is a consumer-owned coordination domain, not the protected
// boundary. Root lock/unlock transitions and root batch mutations report
// LogStatus.WARNING (security events) instead of INFO
//
// atomicity: mutateUnlocked() runs a whole RegistryMutationBatch inside
// ONE MUTATION_LOCK hold — the temporary internal UNLOCK -> ops -> restore
// is never observable (getLockState and every mutation block on the same
// monitor) and the batch is all-or-nothing via pre-batch snapshots, so no
// interleaving observer can see a half-transition or a partial batch.
// The all-or-nothing guarantee covers BOTH failure shapes (review-ur-04):
// an op rejection AND any unexpected exception mid-window restore the
// snapshots plus the prior lock state before an error result — the
// registry is never left silently UNLOCKED with a partial batch; the
// caller-owned op list is defensively copied inside the lock (F4).
// lockIfUnlocked() gives the registry manager an atomic UNLOCKED-consume
// for the root-unregister gate, closing the TOCTOU window named in
// review-ur-02
//
// rgp-4a root mutation gate: a persistently-UNLOCKED root authorizes NO
// direct entry mutation — the six apply* entry bodies reject
// ROOT && !IN_PRIVILEGED_BATCH before the LOCK_STATE check, so every
// root entry mutation must present the token inside mutateUnlocked's
// atomic window. IN_PRIVILEGED_BATCH is set inside applyUnlockedBatch
// after token validation passes and cleared on EVERY exit path
// (success, op rejection, rollback, unexpected throwable), and it is
// only ever read/written under MUTATION_LOCK
//
// lifecycle-hardening a-02/a-04: two independent lifecycle denials run
// inside every apply* entry-mutation body, in the pinned order
// (a-02 mutation gate -> a-04 MUTATIONS_TERMINATED whitelist ->
// ROOT/IN_PRIVILEGED_BATCH -> LOCK_STATE). The a-02 gate is the
// store-level module-domain lifecycle denial (FAILED/SHUTTING_DOWN/
// TERMINATED core state); MUTATIONS_TERMINATED is the registry-local
// terminal freeze latched by terminateMutations() during the manager's
// shutdown sweep — it denies EVERY mutation ("terminal beats token"),
// except the CoreLifecycleStatus + TERMINAL fixed-root whitelist pair.
//
// sec-02 security contract adoption (D-SEC-3): the registry exposes its
// LxModuleSecInt surface through getSecurityContract() — a delegating
// view, because the frozen LxRegistryInt/LxModuleSecInt requestLock()
// signatures clash on the ProcessingResult generic (documented on the
// view class). The default OpenSecurityPolicyModule permits everything,
// so non-root behavior is identical; sec-03 migrated the privileged
// paths to LxTokenInt and selective policies such as
// TokenAuthorizationPolicyModule plug in through the ctor overload
//
// subclassing posture (sec-mgr-1/sec-mgr-2): RegistryManagerModule
// dispatches its atomic unregister path on the EXACT base type
// (getClass() == RegistryModule.class) — a subclass or any override of
// isRoot()/getLockState()/lockIfUnlocked()/getRegistryId() is foreign
// code and takes the two-phase unregister path, which has no atomic
// UNLOCKED-consume
public class RegistryModule implements LxRegistryInt {

    // VARIABLES
    // bound on retained REMOVED tombstones per registry (audit M4):
    // tombstones keep only metadata — entryId/type/key/owner/timestamp —
    // the payload reference is dropped at tombstone creation, and the
    // oldest tombstones are evicted once the count exceeds the cap, so a
    // churned keyed store stays O(active entries + cap) instead of
    // O(registrations ever); only read/written under MUTATION_LOCK
    public static final int MAX_REMOVED_TOMBSTONES = 1024;

    private final String REGISTRY_ID;
    private final boolean ROOT;

    private final Object MUTATION_LOCK;

    private RegistryLockState LOCK_STATE;
    private boolean IN_PRIVILEGED_BATCH;
    private final LinkedHashMap<String, RegistryEntryModule> ENTRIES;
    private final LinkedHashMap<Class<?>, String> TYPED_INDEX;
    private final LinkedHashMap<String, String> KEYED_INDEX;
    private final Map<Class<?>, String> TYPED_ENTRY_IDS = new ConcurrentHashMap<>();
    private int REMOVED_TOMBSTONE_COUNT;

    private final LxSecurityPolicyInt SECURITY_POLICY;
    private final LxModuleSecInt SECURITY_CONTRACT;

    // lifecycle-hardening a-02: the optional lifecycle-aware mutation
    // gate consulted INSIDE MUTATION_LOCK by every apply* entry-mutation
    // body (and therefore by every op of a RegistryMutationBatch). Null
    // means permit-all — ungated stores are byte-for-byte unchanged.
    // Volatile because installMutationGate may run post-construction on
    // consumer stores while mutators are already active; the compare-
    // and-set itself runs under MUTATION_LOCK
    private volatile LxRegistryMutationGateInt MUTATION_GATE;

    // lifecycle-hardening a-04: terminal entry-mutation freeze, guarded
    // by MUTATION_LOCK like IN_PRIVILEGED_BATCH. Set once by the
    // impl-only terminateMutations() (driven by the registry manager's
    // terminateRegistryManagement sweep at shutdown slot-3) and never
    // cleared in production — latched, no outgoing transition. While
    // set, every apply* entry-mutation body rejects typed+keyed writes
    // for root and non-root alike, direct mutations AND batch ops alike
    // ("terminal beats token": the privileged-batch flag does NOT
    // override it), with ONE whitelist mirroring
    // CoreLifecycleMutationGateModule — CoreLifecycleStatus-typed ops
    // and the TERMINAL fixed-root pair (TerminalModule.class typed /
    // TERMINAL_KEY keyed) stay permitted so the post-sequence
    // markLifecycleStatus(TERMINATED) and the keep-alive terminal
    // re-arm can still land. Reads and lock-state transitions are
    // unaffected; clearForTests resets the flag for test cycles
    private boolean MUTATIONS_TERMINATED;

    // CONSTRUCTORS
    // default initial state is UNLOCKED: the bootstrap availability window
    // (spec section 16) is owned by ur-03/ur-04, which may seed a LOCKED
    // registry through the three-argument constructor
    public RegistryModule(
        String registryId,
        boolean root
    ) {
        this(registryId, root, RegistryLockState.UNLOCKED);
    }

    public RegistryModule(
        String registryId,
        boolean root,
        RegistryLockState initialLockState
    ) {
        this(registryId, root, initialLockState, null);
    }

    // sec-02 policy injection point (section 02, interface point 2):
    // sec-03 selects the root registry's token-authorized policy through
    // this overload; a null policy falls back to the open default
    public RegistryModule(
        String registryId,
        boolean root,
        LxSecurityPolicyInt securityPolicy
    ) {
        this(registryId, root, RegistryLockState.UNLOCKED, securityPolicy);
    }

    public RegistryModule(
        String registryId,
        boolean root,
        RegistryLockState initialLockState,
        LxSecurityPolicyInt securityPolicy
    ) {
        this(registryId, root, initialLockState, securityPolicy, null);
    }

    // lifecycle-hardening a-02 additive overload: installs the mutation
    // gate at construction time; a null gate is identical to the
    // four-argument constructor (permit-all). Post-construction
    // installation for stores built before the gate exists goes through
    // installMutationGate instead
    public RegistryModule(
        String registryId,
        boolean root,
        RegistryLockState initialLockState,
        LxSecurityPolicyInt securityPolicy,
        LxRegistryMutationGateInt mutationGate
    ) {
        this.REGISTRY_ID = registryId != null && !registryId.isEmpty() ? registryId : "not-set";
        this.ROOT = root;

        this.MUTATION_LOCK = new Object();
        this.LOCK_STATE = initialLockState != null ? initialLockState : RegistryLockState.UNLOCKED;

        this.ENTRIES = new LinkedHashMap<>();
        this.TYPED_INDEX = new LinkedHashMap<>();
        this.KEYED_INDEX = new LinkedHashMap<>();
        this.REMOVED_TOMBSTONE_COUNT = 0;

        this.SECURITY_POLICY = securityPolicy != null ? securityPolicy : new OpenSecurityPolicyModule();
        this.SECURITY_CONTRACT = new SecurityContractView();
        this.MUTATION_GATE = mutationGate;
    }

    // MUTATION GATE INSTALLATION (lifecycle-hardening a-02)
    // impl-only — deliberately NOT on LxRegistryInt: gate installation is
    // a composition-root concern, not a consumer contract. Consulted
    // inside MUTATION_LOCK by every apply* entry-mutation body, so the
    // lifecycle check and the mutation share one monitor hold — no
    // TOCTOU window between "lifecycle permits" and "entry written".
    // Single-assignment semantics: the FIRST installed gate wins — a
    // second install carrying a DIFFERENT gate instance is rejected with
    // a WARNING log while the incumbent keeps gating; re-installing the
    // SAME instance is an idempotent no-op and a null gate is rejected
    // outright (the field's null default already means permit-all). The
    // module-domain stores (MODULE_STORE + builder/factory stores) get
    // the core gate inside ModuleManagerModule's ctor BEFORE the instance
    // is published through ModuleManager.registry(), so no foreign
    // pre-install window exists on them (C-2); on any other store a
    // foreign pre-installed gate simply stays — terminal protection
    // there is the a-04 terminateMutations sweep, which applies
    // regardless of gate presence
    public void installMutationGate(
        LxRegistryMutationGateInt mutationGate
    ) {
        try {
            if (mutationGate == null) {
                ProcessingResult.error(LogStatus.WARNING, "Cannot install a null mutation gate on registry [" + this.REGISTRY_ID + "]; the store keeps its current gate.");
                return;
            }

            boolean installed = false;
            boolean rejectedDifferentGate = false;

            // the compare-and-set runs under MUTATION_LOCK so two
            // concurrent installers cannot both observe "no gate" and
            // overwrite each other; the outcome is emitted AFTER the
            // monitor release (T-0002)
            synchronized (this.MUTATION_LOCK) {
                LxRegistryMutationGateInt currentGate = this.MUTATION_GATE;

                if (currentGate == null) {
                    this.MUTATION_GATE = mutationGate;
                    installed = true;
                }
                else if (currentGate != mutationGate) {
                    rejectedDifferentGate = true;
                }
            }

            if (rejectedDifferentGate)
                ProcessingResult.error(LogStatus.WARNING, "Registry [" + this.REGISTRY_ID + "] already has a mutation gate installed; the first gate wins and the new gate was rejected.");
            else if (!installed)
                ProcessingResult.success(LogStatus.INFO, "The mutation gate of registry [" + this.REGISTRY_ID + "] is already the requested instance; the install was a no-op.");
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while installing the mutation gate on registry [" + this.REGISTRY_ID + "].", e);
        }
    }

    // TERMINAL ENTRY-MUTATION FREEZE (lifecycle-hardening a-04)
    // impl-only — deliberately NOT on LxRegistryInt: the freeze is driven
    // by the composition root through RegistryManagerModule
    // .terminateRegistryManagement(), which sweeps every registered
    // RegistryModule at shutdown slot-3. Idempotent: the first call
    // latches MUTATIONS_TERMINATED under MUTATION_LOCK and later calls
    // succeed with a WARNING "already terminated". The flag is checked
    // inside MUTATION_LOCK by every apply* entry-mutation body, so the
    // freeze and any in-flight mutation share one monitor hold — no
    // TOCTOU between "mutations still open" and "entry written". The
    // whitelist (CoreLifecycleStatus typed ops + the TERMINAL fixed-root
    // pair) stays writable so the lifecycle can still record TERMINATED
    // and the keep-alive terminal can re-arm; see isTerminateWhitelistPermitted
    public ProcessingResult<Boolean> terminateMutations() {
        try {
            DeferredResult<Boolean> result = new DeferredResult<>();
            boolean alreadyTerminated = false;

            synchronized (this.MUTATION_LOCK) {
                if (this.MUTATIONS_TERMINATED) {
                    alreadyTerminated = true;
                    result.complete(true, LogStatus.WARNING, "The entry mutations of registry [" + this.REGISTRY_ID + "] are already terminated.", Boolean.TRUE);
                }
                else {
                    this.MUTATIONS_TERMINATED = true;
                    result.complete(true, LogStatus.INFO, "The entry mutations of registry [" + this.REGISTRY_ID + "] were terminated.", Boolean.TRUE);
                }
            }

            // emitted AFTER MUTATION_LOCK release (T-0002); a repeated
            // freeze reports WARNING through the deferred outcome
            return toOperationResult(result, RegistryOperationKind.MANAGEMENT_TERMINATED, null, null, null, alreadyTerminated ? "already-terminated" : "mutations-terminated");
        }
        catch (Exception e) {
            return failOperation(LogStatus.EXCEPTION, "Exception while terminating entry mutations of registry [" + this.REGISTRY_ID + "].", e, RegistryOperationKind.MANAGEMENT_TERMINATED, null, null, null);
        }
    }

    // diagnostics/test read of the terminal freeze — sampled under
    // MUTATION_LOCK like getLockState; production callers should not
    // need it (the denial is enforced inside the apply* bodies)
    public boolean areMutationsTerminated() {
        try {
            synchronized (this.MUTATION_LOCK) {
                return this.MUTATIONS_TERMINATED;
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while reading the mutation-termination state of registry [" + this.REGISTRY_ID + "].", e);
            return true;
        }
    }

    // GETTERS & SETTERS
    @Override
    public String getRegistryId() { return this.REGISTRY_ID; }

    @Override
    public boolean isRoot() { return this.ROOT; }

    @Override
    public RegistryLockState getLockState() {
        try {
            synchronized (this.MUTATION_LOCK) {
                return this.LOCK_STATE;
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while reading lock state of registry [" + this.REGISTRY_ID + "].", e);
            return RegistryLockState.LOCKED;
        }
    }

    // SECURITY CONTRACT (sec-02)
    // the LxModuleSecInt surface of THIS registry — a stable per-instance
    // view delegating to the same LOCK_STATE/MUTATION_LOCK machinery;
    // see SecurityContractView for why a view is used instead of a
    // direct implements clause
    public LxModuleSecInt getSecurityContract() { return this.SECURITY_CONTRACT; }

    // VALIDATORS
    private boolean validateTypedMutationArgs(
        Class<?> type,
        Object entry
    ) {
        try {
            if (type == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [entry type] is null.");
                return false;
            }

            if (entry == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [entry] is null.");
                return false;
            }

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating typed entry arguments.", e);
            return false;
        }
    }

    private boolean validateKeyedMutationArgs(
        String key,
        Object entry
    ) {
        try {
            if (key == null || key.isEmpty()) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [entry key] is null or empty.");
                return false;
            }

            if (entry == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [entry] is null.");
                return false;
            }

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating keyed entry arguments.", e);
            return false;
        }
    }

    // SECURITY GATE (sec-02, D-SEC-3)
    // the single pre-execution gate of the security contract: delegates
    // the decision to this registry's LxSecurityPolicyInt with the
    // security-contract view as the protected-object argument, so
    // target.getSecurityId() resolves to this registry id. The default
    // OpenSecurityPolicyModule permits everything quietly, so gating the
    // legacy entry points below preserves behavior exactly; sec-03
    // swaps the root registry's policy for token authorization
    public ProcessingResult<Boolean> checkPermission(
        SecurityOperationKind operation,
        Object authorization
    ) {
        try {
            if (operation == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [security operation] is null.");
                return ProcessingResult.error(LogStatus.ERROR, "Cannot check permission because variable [security operation] is null.");
            }

            return this.SECURITY_POLICY.authorize(operation, this.SECURITY_CONTRACT, authorization);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while checking permission on registry [" + this.REGISTRY_ID + "].", e);
        }
    }

    // LOCK STATE & TRANSITIONS
    // transitions are atomic under MUTATION_LOCK and idempotent: requesting
    // the already-active state succeeds and reports the current state.
    // D-UR-2 privilege rule: on a ROOT registry the contract no-arg
    // requestUnlock() is ALWAYS rejected — root UNLOCK requires the
    // LxTokenInt overload below; requestLock() stays unprivileged
    // because locking only ever restricts mutations. Root transitions are
    // security events and report LogStatus.WARNING instead of INFO
    @Override
    public ProcessingResult<RegistryLockState> requestUnlock() {
        try {
            ProcessingResult<Boolean> permission = checkPermission(SecurityOperationKind.UNLOCK, null);
            if (!permission.getSuccess())
                return rejectOperation(permission.getLogStatus(), permission.getMessage(), RegistryOperationKind.REQUEST_UNLOCK, null, null, "permission-denied");

            if (this.ROOT)
                return rejectOperation(LogStatus.WARNING, "The root registry [" + this.REGISTRY_ID + "] requires a valid unlock token to be UNLOCKED.", RegistryOperationKind.REQUEST_UNLOCK, null, null, "root-unlock-requires-token");

            DeferredResult<RegistryLockState> result = new DeferredResult<>();

            synchronized (this.MUTATION_LOCK) {
                applyLockTransition(RegistryLockState.UNLOCKED, result);
            }

            return toOperationResult(result, RegistryOperationKind.REQUEST_UNLOCK, null, null, RegistryLockState.UNLOCKED, null);
        }
        catch (Exception e) {
            return failOperation(LogStatus.EXCEPTION, "Exception while requesting UNLOCK on registry [" + this.REGISTRY_ID + "].", e, RegistryOperationKind.REQUEST_UNLOCK, null, null, null);
        }
    }

    // privileged UNLOCK (impl-only, not on LxRegistryInt — the contract
    // delegates privilege enforcement to the implementation): the token
    // is an LxTokenInt whose scope must bind THIS registry id and permit
    // UNLOCK; authorization itself is the security policy's decision
    // (TokenAuthorizationPolicyModule validates through
    // LxTokenManagerInt.validateToken, the open default permits). A
    // token scoped to another registry is rejected. Non-root registries
    // accept a null token (equivalent to the no-arg transition) but
    // still reject a foreign-scoped token
    public ProcessingResult<RegistryLockState> requestUnlock(
        LxTokenInt unlockToken
    ) {
        try {
            ProcessingResult<Boolean> permission = checkPermission(SecurityOperationKind.UNLOCK, unlockToken);
            if (!permission.getSuccess())
                return rejectOperation(permission.getLogStatus(), permission.getMessage(), RegistryOperationKind.REQUEST_UNLOCK, null, null, "permission-denied");

            if (!isUnlockTokenApplicable(SecurityOperationKind.UNLOCK, unlockToken))
                return rejectOperation(LogStatus.WARNING, "The registry [" + this.REGISTRY_ID + "] rejected UNLOCK because the token is missing, foreign-scoped or does not permit UNLOCK.", RegistryOperationKind.REQUEST_UNLOCK, null, null, "unlock-token-rejected");

            DeferredResult<RegistryLockState> result = new DeferredResult<>();

            synchronized (this.MUTATION_LOCK) {
                applyLockTransition(RegistryLockState.UNLOCKED, result);
            }

            return toOperationResult(result, RegistryOperationKind.REQUEST_UNLOCK, null, null, RegistryLockState.UNLOCKED, null);
        }
        catch (Exception e) {
            return failOperation(LogStatus.EXCEPTION, "Exception while requesting UNLOCK on registry [" + this.REGISTRY_ID + "].", e, RegistryOperationKind.REQUEST_UNLOCK, null, null, null);
        }
    }

    // reg-2 (F48/F30): credential-carrying impl overload — NOT part of
    // LxRegistryInt. An LxTokenInt credential keeps the privileged path
    // and is delegated to requestUnlock(LxTokenInt) so the token is
    // policy-validated exactly once; any other credential is authorized
    // by the policy first and then follows the same structural rules as
    // the no-arg transition — ROOT still requires a bound token while a
    // non-root registry treats an authorized non-token credential like
    // the unprivileged contract transition (the sensitive stores rely on
    // this for their owner credential)
    public ProcessingResult<RegistryLockState> requestUnlock(
        Object authorization
    ) {
        try {
            if (authorization instanceof LxTokenInt)
                return requestUnlock((LxTokenInt) authorization);

            ProcessingResult<Boolean> permission = checkPermission(SecurityOperationKind.UNLOCK, authorization);
            if (!permission.getSuccess())
                return rejectOperation(permission.getLogStatus(), permission.getMessage(), RegistryOperationKind.REQUEST_UNLOCK, null, null, "permission-denied");

            if (this.ROOT)
                return rejectOperation(LogStatus.WARNING, "The root registry [" + this.REGISTRY_ID + "] requires a valid unlock token to be UNLOCKED.", RegistryOperationKind.REQUEST_UNLOCK, null, null, "root-unlock-requires-token");

            DeferredResult<RegistryLockState> result = new DeferredResult<>();

            synchronized (this.MUTATION_LOCK) {
                applyLockTransition(RegistryLockState.UNLOCKED, result);
            }

            return toOperationResult(result, RegistryOperationKind.REQUEST_UNLOCK, null, null, RegistryLockState.UNLOCKED, null);
        }
        catch (Exception e) {
            return failOperation(LogStatus.EXCEPTION, "Exception while requesting UNLOCK on registry [" + this.REGISTRY_ID + "].", e, RegistryOperationKind.REQUEST_UNLOCK, null, null, null);
        }
    }

    @Override
    public ProcessingResult<RegistryLockState> requestLock() {
        return requestLock(null);
    }

    // reg-2 (F48/F30): credential-carrying impl overload — NOT part of
    // LxRegistryInt; the contract no-arg transition is this method with
    // a null credential. The LOCK policy decision is resolved BEFORE
    // MUTATION_LOCK (T-0002): checkPermission runs policy code and
    // constructs ProcessingResult, both forbidden inside the registry
    // monitor — same discipline as mutateUnlocked
    public ProcessingResult<RegistryLockState> requestLock(
        Object authorization
    ) {
        try {
            ProcessingResult<Boolean> permission = checkPermission(SecurityOperationKind.LOCK, authorization);
            if (!permission.getSuccess())
                return rejectOperation(permission.getLogStatus(), permission.getMessage(), RegistryOperationKind.REQUEST_LOCK, null, null, "permission-denied");

            DeferredResult<RegistryLockState> result = new DeferredResult<>();

            synchronized (this.MUTATION_LOCK) {
                applyLockTransition(RegistryLockState.LOCKED, result);
            }

            return toOperationResult(result, RegistryOperationKind.REQUEST_LOCK, null, null, RegistryLockState.LOCKED, null);
        }
        catch (Exception e) {
            return failOperation(LogStatus.EXCEPTION, "Exception while requesting LOCK on registry [" + this.REGISTRY_ID + "].", e, RegistryOperationKind.REQUEST_LOCK, null, null, null);
        }
    }

    // ATOMIC MUTATION WINDOW (ur-04)
    // executes a whole RegistryMutationBatch inside ONE MUTATION_LOCK hold:
    // the registry is internally UNLOCKED for the batch and its prior lock
    // state is restored before the monitor is released, so no observer can
    // see the UNLOCKED window and no concurrent mutation or transition can
    // interleave — this is the atomic UNLOCK -> mutate -> LOCK the spec
    // requires, replacing the racy three-call sequence. The batch is
    // all-or-nothing: the first failing op rolls back every earlier op
    // from pre-batch snapshots. Privilege mirrors requestUnlock(token): a
    // ROOT registry requires an LxTokenInt scoped to its id that permits
    // WRITE
    public ProcessingResult<Boolean> mutateUnlocked(
        LxTokenInt unlockToken,
        RegistryMutationBatch mutations
    ) {
        try {
            if (mutations == null || mutations.getMutations().isEmpty())
                return rejectOperation(LogStatus.ERROR, "Cannot mutate registry [" + this.REGISTRY_ID + "] because the mutation batch is null or empty.", RegistryOperationKind.MUTATION_BATCH, null, null, "empty-or-null-batch");

            ProcessingResult<Boolean> permission = checkPermission(SecurityOperationKind.WRITE, unlockToken);
            if (!permission.getSuccess())
                return rejectOperation(permission.getLogStatus(), permission.getMessage(), RegistryOperationKind.MUTATION_BATCH, null, null, "permission-denied");

            // final-sec-002: the token applicability decision is a pure
            // function of (WRITE, token, REGISTRY_ID) — ROOT and
            // REGISTRY_ID are final and no registry state is involved,
            // so it is resolved BEFORE MUTATION_LOCK exactly like
            // requestUnlock(token); a foreign LxTokenInt/LxTokenScopeInt
            // implementation must never run its getScope()/permits()
            // code inside the registry monitor. The boolean is handed to
            // applyUnlockedBatch, which keeps the identical denial
            // messages and event details
            boolean tokenApplicable = isUnlockTokenApplicable(SecurityOperationKind.WRITE, unlockToken);

            DeferredResult<Boolean> result = new DeferredResult<>();

            synchronized (this.MUTATION_LOCK) {
                applyUnlockedBatch(unlockToken, tokenApplicable, mutations, result);
            }

            return toOperationResult(result, RegistryOperationKind.MUTATION_BATCH, null, null, null, mutations.getMutations().size() + " operation(s)");
        }
        catch (Exception e) {
            return failOperation(LogStatus.EXCEPTION, "Exception while applying an unlocked mutation batch on registry [" + this.REGISTRY_ID + "].", e, RegistryOperationKind.MUTATION_BATCH, null, null, null);
        }
    }

    // registry-manager coordination (ur-04): atomically consumes an
    // UNLOCKED state by transitioning UNLOCKED -> LOCKED under
    // MUTATION_LOCK; returns true only when the registry WAS unlocked —
    // this closes the TOCTOU window where a concurrent requestLock could
    // land between the manager's lock-state check and the root removal,
    // and leaves a removed root LOCKED so stale references cannot mutate
    public boolean lockIfUnlocked() {
        try {
            synchronized (this.MUTATION_LOCK) {
                if (this.LOCK_STATE != RegistryLockState.UNLOCKED)
                    return false;

                this.LOCK_STATE = RegistryLockState.LOCKED;
                return true;
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while consuming the UNLOCKED state of registry [" + this.REGISTRY_ID + "].", e);
            return false;
        }
    }

    // TYPED ENTRIES
    @Override
    public <T> ProcessingResult<Boolean> register(
        String owner,
        Class<T> type,
        T entry
    ) {
        return register(owner, type, entry, null);
    }

    // reg-2 (F48/F30): credential-carrying impl overload — NOT part of
    // LxRegistryInt; the contract mutation is this method with a null
    // credential. The WRITE policy decision is resolved BEFORE
    // MUTATION_LOCK (T-0002), but ONLY for non-root registries: a ROOT
    // registry rejects every direct entry mutation structurally inside
    // apply* regardless of policy, so consulting the policy first could
    // only change the denial shape — the rgp-4a WARNING contract is
    // preserved by skipping it. A policy denial is reported through the
    // standard operation-event path
    public <T> ProcessingResult<Boolean> register(
        String owner,
        Class<T> type,
        T entry,
        Object authorization
    ) {
        try {
            if (!validateTypedMutationArgs(type, entry))
                return rejectOperation(LogStatus.ERROR, "Wrong input args.", RegistryOperationKind.TYPED_REGISTER, typedEntryName(type), owner, null);

            if (!this.ROOT) {
                ProcessingResult<Boolean> permission = checkPermission(SecurityOperationKind.WRITE, authorization);
                if (!permission.getSuccess())
                    return rejectOperation(permission.getLogStatus(), permission.getMessage(), RegistryOperationKind.TYPED_REGISTER, typedEntryName(type), owner, "permission-denied");
            }

            DeferredResult<Boolean> result = new DeferredResult<>();

            synchronized (this.MUTATION_LOCK) {
                applyTypedRegister(owner, type, entry, result);
            }

            return toOperationResult(result, RegistryOperationKind.TYPED_REGISTER, type.getName(), owner, null, null);
        }
        catch (Exception e) {
            return failOperation(LogStatus.EXCEPTION, "Exception while registering typed entry in registry [" + this.REGISTRY_ID + "].", e, RegistryOperationKind.TYPED_REGISTER, typedEntryName(type), owner, null);
        }
    }

    @Override
    public <T> ProcessingResult<Boolean> replace(
        String owner,
        Class<T> type,
        T entry
    ) {
        return replace(owner, type, entry, null);
    }

    // reg-2 (F48/F30): credential-carrying impl overload — see
    // register(owner, type, entry, authorization)
    public <T> ProcessingResult<Boolean> replace(
        String owner,
        Class<T> type,
        T entry,
        Object authorization
    ) {
        try {
            if (!validateTypedMutationArgs(type, entry))
                return rejectOperation(LogStatus.ERROR, "Wrong input args.", RegistryOperationKind.TYPED_REPLACE, typedEntryName(type), owner, null);

            if (!this.ROOT) {
                ProcessingResult<Boolean> permission = checkPermission(SecurityOperationKind.WRITE, authorization);
                if (!permission.getSuccess())
                    return rejectOperation(permission.getLogStatus(), permission.getMessage(), RegistryOperationKind.TYPED_REPLACE, typedEntryName(type), owner, "permission-denied");
            }

            DeferredResult<Boolean> result = new DeferredResult<>();

            synchronized (this.MUTATION_LOCK) {
                applyTypedReplace(owner, type, entry, result);
            }

            return toOperationResult(result, RegistryOperationKind.TYPED_REPLACE, type.getName(), owner, null, null);
        }
        catch (Exception e) {
            return failOperation(LogStatus.EXCEPTION, "Exception while replacing typed entry in registry [" + this.REGISTRY_ID + "].", e, RegistryOperationKind.TYPED_REPLACE, typedEntryName(type), owner, null);
        }
    }

    @Override
    public <T> T get(
        Class<T> type
    ) {
        return get(type, null);
    }

    // reg-2 (F48): credential-carrying impl overload — NOT part of
    // LxRegistryInt; the contract read is this method with a null
    // credential. The READ policy decision is resolved BEFORE
    // MUTATION_LOCK (T-0002): checkPermission runs policy code and
    // constructs ProcessingResult, both forbidden inside the registry
    // monitor. A denied read returns the same shape as an absent entry
    // (null) — the policy already emitted the SECURITY denial, so the
    // read stays quiet; callers that must distinguish denial from
    // absence use the ProcessingResult-returning require/getEntry
    public <T> T get(
        Class<T> type,
        Object authorization
    ) {
        try {
            if (type == null)
                return null;

            ProcessingResult<Boolean> permission = checkPermission(SecurityOperationKind.READ, authorization);
            if (!permission.getSuccess())
                return null;

            synchronized (this.MUTATION_LOCK) {
                RegistryEntryModule registryEntry = this.ENTRIES.get(typedEntryId(type));
                if (registryEntry == null || registryEntry.getState() != RegistryEntryState.ACTIVE)
                    return null;

                Object entry = registryEntry.getEntry();
                if (entry == null)
                    return null;

                return type.cast(entry);
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while fetching typed entry from registry [" + this.REGISTRY_ID + "].", e);
            return null;
        }
    }

    @Override
    public ProcessingResult<Boolean> remove(
        Class<?> type
    ) {
        return remove(type, null);
    }

    // reg-2 (F48/F30): credential-carrying impl overload — see
    // register(owner, type, entry, authorization)
    public ProcessingResult<Boolean> remove(
        Class<?> type,
        Object authorization
    ) {
        try {
            if (type == null)
                return rejectOperation(LogStatus.ERROR, "Variable [entry type] is null.", RegistryOperationKind.TYPED_REMOVE, null, null, null);

            if (!this.ROOT) {
                ProcessingResult<Boolean> permission = checkPermission(SecurityOperationKind.WRITE, authorization);
                if (!permission.getSuccess())
                    return rejectOperation(permission.getLogStatus(), permission.getMessage(), RegistryOperationKind.TYPED_REMOVE, typedEntryName(type), null, "permission-denied");
            }

            DeferredResult<Boolean> result = new DeferredResult<>();

            synchronized (this.MUTATION_LOCK) {
                applyTypedRemove(type, result);
            }

            return toOperationResult(result, RegistryOperationKind.TYPED_REMOVE, type.getName(), null, null, null);
        }
        catch (Exception e) {
            return failOperation(LogStatus.EXCEPTION, "Exception while removing typed entry from registry [" + this.REGISTRY_ID + "].", e, RegistryOperationKind.TYPED_REMOVE, typedEntryName(type), null, null);
        }
    }

    @Override
    public boolean exists(
        Class<?> type
    ) {
        return exists(type, null);
    }

    // reg-2 (F48): credential-carrying impl overload — see
    // get(Class, Object); a denied existence check returns false, the
    // same shape as an absent entry
    public boolean exists(
        Class<?> type,
        Object authorization
    ) {
        try {
            if (type == null)
                return false;

            ProcessingResult<Boolean> permission = checkPermission(SecurityOperationKind.READ, authorization);
            if (!permission.getSuccess())
                return false;

            synchronized (this.MUTATION_LOCK) {
                return this.TYPED_INDEX.containsKey(type);
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while checking typed entry in registry [" + this.REGISTRY_ID + "].", e);
            return false;
        }
    }

    @Override
    public <T> ProcessingResult<T> require(
        Class<T> type
    ) {
        return require(type, null);
    }

    // reg-2 (F48): credential-carrying impl overload — see
    // get(Class, Object). A READ denial is propagated as a quiet error
    // result carrying the policy's log status and message — the policy
    // already emitted the SECURITY denial, so the result must not log a
    // second line; denial stays distinguishable from absence because
    // the status is SECURITY, not the ERROR of a missing entry
    public <T> ProcessingResult<T> require(
        Class<T> type,
        Object authorization
    ) {
        try {
            if (type == null)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot require typed entry because variable [entry type] is null.");

            ProcessingResult<Boolean> permission = checkPermission(SecurityOperationKind.READ, authorization);
            if (!permission.getSuccess())
                return ProcessingResult.errorWithoutOutput(permission.getLogStatus(), permission.getMessage());

            T entry;
            synchronized (this.MUTATION_LOCK) {
                RegistryEntryModule registryEntry = this.ENTRIES.get(typedEntryId(type));
                entry = registryEntry != null && registryEntry.getState() == RegistryEntryState.ACTIVE ? type.cast(registryEntry.getEntry()) : null;
            }

            if (entry == null)
                return ProcessingResult.error(LogStatus.ERROR, "The required typed entry [" + type.getName() + "] is not registered in registry [" + this.REGISTRY_ID + "].");

            return ProcessingResult.success(LogStatus.INFO, "The required typed entry [" + type.getName() + "] was retrieved from registry [" + this.REGISTRY_ID + "].", entry);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while requiring typed entry from registry [" + this.REGISTRY_ID + "].", e);
        }
    }

    @Override
    public Set<Class<?>> getRegisteredTypes() {
        return getRegisteredTypes(null);
    }

    // reg-2 (F48): credential-carrying impl overload — see
    // get(Class, Object); a denied listing returns an empty set, the
    // same shape as an empty registry
    public Set<Class<?>> getRegisteredTypes(
        Object authorization
    ) {
        try {
            ProcessingResult<Boolean> permission = checkPermission(SecurityOperationKind.READ, authorization);
            if (!permission.getSuccess())
                return new LinkedHashSet<>();

            synchronized (this.MUTATION_LOCK) {
                return new LinkedHashSet<>(this.TYPED_INDEX.keySet());
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while listing registered types of registry [" + this.REGISTRY_ID + "].", e);
            return new LinkedHashSet<>();
        }
    }

    // KEYED ENTRIES
    @Override
    public ProcessingResult<Boolean> register(
        String owner,
        String key,
        Object entry
    ) {
        return register(owner, key, entry, null);
    }

    // reg-2 (F48/F30): credential-carrying impl overload — see
    // register(owner, type, entry, authorization)
    public ProcessingResult<Boolean> register(
        String owner,
        String key,
        Object entry,
        Object authorization
    ) {
        try {
            if (!validateKeyedMutationArgs(key, entry))
                return rejectOperation(LogStatus.ERROR, "Wrong input args.", RegistryOperationKind.KEYED_REGISTER, key, owner, null);

            if (!this.ROOT) {
                ProcessingResult<Boolean> permission = checkPermission(SecurityOperationKind.WRITE, authorization);
                if (!permission.getSuccess())
                    return rejectOperation(permission.getLogStatus(), permission.getMessage(), RegistryOperationKind.KEYED_REGISTER, key, owner, "permission-denied");
            }

            DeferredResult<Boolean> result = new DeferredResult<>();

            synchronized (this.MUTATION_LOCK) {
                applyKeyedRegister(owner, key, entry, result);
            }

            return toOperationResult(result, RegistryOperationKind.KEYED_REGISTER, key, owner, null, null);
        }
        catch (Exception e) {
            return failOperation(LogStatus.EXCEPTION, "Exception while registering keyed entry in registry [" + this.REGISTRY_ID + "].", e, RegistryOperationKind.KEYED_REGISTER, key, owner, null);
        }
    }

    @Override
    public ProcessingResult<Boolean> replace(
        String owner,
        String key,
        Object entry
    ) {
        return replace(owner, key, entry, null);
    }

    // reg-2 (F48/F30): credential-carrying impl overload — see
    // register(owner, type, entry, authorization)
    public ProcessingResult<Boolean> replace(
        String owner,
        String key,
        Object entry,
        Object authorization
    ) {
        try {
            if (!validateKeyedMutationArgs(key, entry))
                return rejectOperation(LogStatus.ERROR, "Wrong input args.", RegistryOperationKind.KEYED_REPLACE, key, owner, null);

            if (!this.ROOT) {
                ProcessingResult<Boolean> permission = checkPermission(SecurityOperationKind.WRITE, authorization);
                if (!permission.getSuccess())
                    return rejectOperation(permission.getLogStatus(), permission.getMessage(), RegistryOperationKind.KEYED_REPLACE, key, owner, "permission-denied");
            }

            DeferredResult<Boolean> result = new DeferredResult<>();

            synchronized (this.MUTATION_LOCK) {
                applyKeyedReplace(owner, key, entry, result);
            }

            return toOperationResult(result, RegistryOperationKind.KEYED_REPLACE, key, owner, null, null);
        }
        catch (Exception e) {
            return failOperation(LogStatus.EXCEPTION, "Exception while replacing keyed entry in registry [" + this.REGISTRY_ID + "].", e, RegistryOperationKind.KEYED_REPLACE, key, owner, null);
        }
    }

    @Override
    public Object get(
        String key
    ) {
        return get(key, (Object) null);
    }

    // reg-2 (F48): credential-carrying impl overload — see
    // get(Class, Object); a denied read returns null, the same shape as
    // an absent entry
    public Object get(
        String key,
        Object authorization
    ) {
        try {
            if (key == null)
                return null;

            ProcessingResult<Boolean> permission = checkPermission(SecurityOperationKind.READ, authorization);
            if (!permission.getSuccess())
                return null;

            synchronized (this.MUTATION_LOCK) {
                RegistryEntryModule registryEntry = this.ENTRIES.get(keyedEntryId(key));
                if (registryEntry == null || registryEntry.getState() != RegistryEntryState.ACTIVE)
                    return null;

                return registryEntry.getEntry();
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while fetching keyed entry [" + key + "] from registry [" + this.REGISTRY_ID + "].", e);
            return null;
        }
    }

    @Override
    public <T> T get(
        String key,
        Class<T> type
    ) {
        return get(key, type, null);
    }

    // reg-2 (F48): credential-carrying impl overload — see
    // get(Class, Object); a denied read returns null, the same shape as
    // an absent entry
    public <T> T get(
        String key,
        Class<T> type,
        Object authorization
    ) {
        try {
            if (key == null || type == null)
                return null;

            ProcessingResult<Boolean> permission = checkPermission(SecurityOperationKind.READ, authorization);
            if (!permission.getSuccess())
                return null;

            synchronized (this.MUTATION_LOCK) {
                RegistryEntryModule registryEntry = this.ENTRIES.get(keyedEntryId(key));
                if (registryEntry == null || registryEntry.getState() != RegistryEntryState.ACTIVE)
                    return null;

                Object entry = registryEntry.getEntry();
                if (entry == null || !type.isInstance(entry))
                    return null;

                return type.cast(entry);
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while fetching keyed entry [" + key + "] from registry [" + this.REGISTRY_ID + "].", e);
            return null;
        }
    }

    @Override
    public ProcessingResult<Boolean> remove(
        String key
    ) {
        return remove(key, null);
    }

    // reg-2 (F48/F30): credential-carrying impl overload — see
    // register(owner, type, entry, authorization)
    public ProcessingResult<Boolean> remove(
        String key,
        Object authorization
    ) {
        try {
            if (key == null || key.isEmpty())
                return rejectOperation(LogStatus.ERROR, "Variable [entry key] is null or empty.", RegistryOperationKind.KEYED_REMOVE, key, null, null);

            if (!this.ROOT) {
                ProcessingResult<Boolean> permission = checkPermission(SecurityOperationKind.WRITE, authorization);
                if (!permission.getSuccess())
                    return rejectOperation(permission.getLogStatus(), permission.getMessage(), RegistryOperationKind.KEYED_REMOVE, key, null, "permission-denied");
            }

            DeferredResult<Boolean> result = new DeferredResult<>();

            synchronized (this.MUTATION_LOCK) {
                applyKeyedRemove(key, result);
            }

            return toOperationResult(result, RegistryOperationKind.KEYED_REMOVE, key, null, null, null);
        }
        catch (Exception e) {
            return failOperation(LogStatus.EXCEPTION, "Exception while removing keyed entry from registry [" + this.REGISTRY_ID + "].", e, RegistryOperationKind.KEYED_REMOVE, key, null, null);
        }
    }

    @Override
    public boolean exists(
        String key
    ) {
        return exists(key, null);
    }

    // reg-2 (F48): credential-carrying impl overload — see
    // get(Class, Object); a denied existence check returns false, the
    // same shape as an absent entry
    public boolean exists(
        String key,
        Object authorization
    ) {
        try {
            if (key == null)
                return false;

            ProcessingResult<Boolean> permission = checkPermission(SecurityOperationKind.READ, authorization);
            if (!permission.getSuccess())
                return false;

            synchronized (this.MUTATION_LOCK) {
                return this.KEYED_INDEX.containsKey(key);
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while checking keyed entry in registry [" + this.REGISTRY_ID + "].", e);
            return false;
        }
    }

    @Override
    public ProcessingResult<Object> require(
        String key
    ) {
        return require(key, (Object) null);
    }

    // reg-2 (F48): credential-carrying impl overload — see
    // require(Class, Object); a READ denial is propagated as a quiet
    // error result carrying the policy's log status and message
    public ProcessingResult<Object> require(
        String key,
        Object authorization
    ) {
        try {
            if (key == null || key.isEmpty())
                return ProcessingResult.error(LogStatus.ERROR, "Cannot require keyed entry because variable [entry key] is null or empty.");

            ProcessingResult<Boolean> permission = checkPermission(SecurityOperationKind.READ, authorization);
            if (!permission.getSuccess())
                return ProcessingResult.errorWithoutOutput(permission.getLogStatus(), permission.getMessage());

            Object entry;
            synchronized (this.MUTATION_LOCK) {
                RegistryEntryModule registryEntry = this.ENTRIES.get(keyedEntryId(key));
                entry = registryEntry != null && registryEntry.getState() == RegistryEntryState.ACTIVE ? registryEntry.getEntry() : null;
            }

            if (entry == null)
                return ProcessingResult.error(LogStatus.ERROR, "The required keyed entry [" + key + "] is not registered in registry [" + this.REGISTRY_ID + "].");

            return ProcessingResult.success(LogStatus.INFO, "The required keyed entry [" + key + "] was retrieved from registry [" + this.REGISTRY_ID + "].", entry);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while requiring keyed entry from registry [" + this.REGISTRY_ID + "].", e);
        }
    }

    @Override
    public <T> ProcessingResult<T> require(
        String key,
        Class<T> type
    ) {
        return require(key, type, null);
    }

    // reg-2 (F48): credential-carrying impl overload — see
    // require(Class, Object); a READ denial is propagated as a quiet
    // error result carrying the policy's log status and message
    public <T> ProcessingResult<T> require(
        String key,
        Class<T> type,
        Object authorization
    ) {
        try {
            if (key == null || key.isEmpty())
                return ProcessingResult.error(LogStatus.ERROR, "Cannot require keyed entry because variable [entry key] is null or empty.");

            if (type == null)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot require keyed entry [" + key + "] because variable [entry type] is null.");

            ProcessingResult<Boolean> permission = checkPermission(SecurityOperationKind.READ, authorization);
            if (!permission.getSuccess())
                return ProcessingResult.errorWithoutOutput(permission.getLogStatus(), permission.getMessage());

            Object entry;
            synchronized (this.MUTATION_LOCK) {
                RegistryEntryModule registryEntry = this.ENTRIES.get(keyedEntryId(key));
                entry = registryEntry != null && registryEntry.getState() == RegistryEntryState.ACTIVE ? registryEntry.getEntry() : null;
            }

            if (entry == null)
                return ProcessingResult.error(LogStatus.ERROR, "The required keyed entry [" + key + "] is not registered in registry [" + this.REGISTRY_ID + "].");

            if (!type.isInstance(entry))
                return ProcessingResult.error(LogStatus.ERROR, "The required keyed entry [" + key + "] has type [" + entry.getClass().getName() + "], expected [" + type.getName() + "].");

            return ProcessingResult.success(LogStatus.INFO, "The required keyed entry [" + key + "] was retrieved from registry [" + this.REGISTRY_ID + "].", type.cast(entry));
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while requiring keyed entry [" + key + "] from registry [" + this.REGISTRY_ID + "].", e);
        }
    }

    @Override
    public Set<String> getRegisteredKeys() {
        return getRegisteredKeys(null);
    }

    // reg-2 (F48): credential-carrying impl overload — see
    // getRegisteredTypes(Object); a denied listing returns an empty set,
    // the same shape as an empty registry
    public Set<String> getRegisteredKeys(
        Object authorization
    ) {
        try {
            ProcessingResult<Boolean> permission = checkPermission(SecurityOperationKind.READ, authorization);
            if (!permission.getSuccess())
                return new LinkedHashSet<>();

            synchronized (this.MUTATION_LOCK) {
                return new LinkedHashSet<>(this.KEYED_INDEX.keySet());
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while listing registered keys of registry [" + this.REGISTRY_ID + "].", e);
            return new LinkedHashSet<>();
        }
    }

    // ENTRY METADATA
    // getEntry returns the stored snapshot in any state, so a REMOVED
    // tombstone stays queryable; getEntries returns every known entry
    // (ACTIVE plus REMOVED tombstones) in registration order
    @Override
    public ProcessingResult<LxRegistryEntryInt> getEntry(
        Class<?> type
    ) {
        return getEntry(type, null);
    }

    // reg-2 (F48): credential-carrying impl overload — see
    // require(Class, Object); a READ denial is propagated as a quiet
    // error result carrying the policy's log status and message
    public ProcessingResult<LxRegistryEntryInt> getEntry(
        Class<?> type,
        Object authorization
    ) {
        try {
            if (type == null)
                return ProcessingResult.error(LogStatus.ERROR, "Variable [entry type] is null.");

            ProcessingResult<Boolean> permission = checkPermission(SecurityOperationKind.READ, authorization);
            if (!permission.getSuccess())
                return ProcessingResult.errorWithoutOutput(permission.getLogStatus(), permission.getMessage());

            LxRegistryEntryInt entry;
            synchronized (this.MUTATION_LOCK) {
                entry = this.ENTRIES.get(typedEntryId(type));
            }

            if (entry == null)
                return ProcessingResult.error(LogStatus.ERROR, "The entry metadata for typed entry [" + type.getName() + "] is not registered in registry [" + this.REGISTRY_ID + "].");

            return ProcessingResult.success(LogStatus.INFO, "The entry metadata for typed entry [" + type.getName() + "] was retrieved from registry [" + this.REGISTRY_ID + "].", entry);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while fetching entry metadata from registry [" + this.REGISTRY_ID + "].", e);
        }
    }

    @Override
    public ProcessingResult<LxRegistryEntryInt> getEntry(
        String key
    ) {
        return getEntry(key, null);
    }

    // reg-2 (F48): credential-carrying impl overload — see
    // getEntry(Class, Object)
    public ProcessingResult<LxRegistryEntryInt> getEntry(
        String key,
        Object authorization
    ) {
        try {
            if (key == null || key.isEmpty())
                return ProcessingResult.error(LogStatus.ERROR, "Variable [entry key] is null or empty.");

            ProcessingResult<Boolean> permission = checkPermission(SecurityOperationKind.READ, authorization);
            if (!permission.getSuccess())
                return ProcessingResult.errorWithoutOutput(permission.getLogStatus(), permission.getMessage());

            LxRegistryEntryInt entry;
            synchronized (this.MUTATION_LOCK) {
                entry = this.ENTRIES.get(keyedEntryId(key));
            }

            if (entry == null)
                return ProcessingResult.error(LogStatus.ERROR, "The entry metadata for keyed entry [" + key + "] is not registered in registry [" + this.REGISTRY_ID + "].");

            return ProcessingResult.success(LogStatus.INFO, "The entry metadata for keyed entry [" + key + "] was retrieved from registry [" + this.REGISTRY_ID + "].", entry);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while fetching entry metadata from registry [" + this.REGISTRY_ID + "].", e);
        }
    }

    @Override
    public Set<LxRegistryEntryInt> getEntries() {
        return getEntries(null);
    }

    // reg-2 (F48): credential-carrying impl overload — see
    // getRegisteredTypes(Object); a denied listing returns an empty set,
    // the same shape as an empty registry
    public Set<LxRegistryEntryInt> getEntries(
        Object authorization
    ) {
        try {
            ProcessingResult<Boolean> permission = checkPermission(SecurityOperationKind.READ, authorization);
            if (!permission.getSuccess())
                return new LinkedHashSet<>();

            synchronized (this.MUTATION_LOCK) {
                return new LinkedHashSet<LxRegistryEntryInt>(this.ENTRIES.values());
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while listing entries of registry [" + this.REGISTRY_ID + "].", e);
            return new LinkedHashSet<>();
        }
    }

    // BOOTSTRAP SEEDING — construction-time atomic batch apply that runs
    // the same UNLOCK -> ops -> restore window as mutateUnlocked but NEVER
    // constructs a ProcessingResult: the deferred outcome is filled under
    // MUTATION_LOCK and deliberately discarded. Required because the
    // seeding caller (ModuleManagerModule.seedDefaults) runs while the
    // owning registry is still under construction — a ProcessingResult
    // there would recurse through ModuleManager.getDebuggingModule ->
    // registry() -> constructor (StackOverflow). Entry metadata is still
    // recorded verbatim; only the log emission is skipped, which is safe
    // because a seed batch is well-formed by construction and a failure
    // (practically unreachable on an UNLOCKED non-root store) leaves the
    // pre-batch state restored by the shared rollback path
    public void applySeedBatch(
        RegistryMutationBatch mutations
    ) {
        applySeedBatch(mutations, null);
    }

    // reg-2 review B1 (audit F30): credential-carrying impl overload —
    // NOT part of any contract. The batch performs WRITE-kind mutations,
    // so it resolves the WRITE policy decision BEFORE MUTATION_LOCK
    // exactly like the gated register/replace/remove paths (T-0002); a
    // denied batch returns silently after the policy already emitted
    // its SECURITY outcome. ROOT registries skip the policy consult for
    // the same reason the direct mutations do — the structural
    // token-applicability gate inside applyUnlockedBatch remains the
    // authoritative denial. The sanctioned construction-time caller
    // (ModuleManagerModule.seedDefaults on the open-policy MODULE_STORE)
    // passes a null credential which OpenSecurityPolicyModule permits
    // through successWithoutOutput — quiet, so the no-ProcessingResult-
    // emission discipline the constructor requires is preserved; a
    // restrictive policy (OwnerCredentialSecurityPolicyModule on the
    // sensitive stores) denies the batch before any state is touched.
    // lifecycle-hardening a-04: the ops funnel through the same apply*
    // bodies, so a MUTATIONS_TERMINATED store rejects the seed batch
    // per-op — acceptable because seeding is a construction-time
    // activity that always precedes the shutdown freeze
    public void applySeedBatch(
        RegistryMutationBatch mutations,
        Object authorization
    ) {
        try {
            if (mutations == null || mutations.getMutations().isEmpty())
                return;

            if (!this.ROOT) {
                ProcessingResult<Boolean> permission = checkPermission(SecurityOperationKind.WRITE, authorization);
                if (!permission.getSuccess())
                    return;
            }

            DeferredResult<Boolean> result = new DeferredResult<>();

            // the seed path always passes a null token, so the
            // applicability resolution below touches no LxTokenInt SPI —
            // computing it here keeps applyUnlockedBatch free of any
            // in-lock token code (final-sec-002)
            boolean tokenApplicable = isUnlockTokenApplicable(SecurityOperationKind.WRITE, null);

            synchronized (this.MUTATION_LOCK) {
                applyUnlockedBatch(null, tokenApplicable, mutations, result);
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while applying the seed batch on registry [" + this.REGISTRY_ID + "].", e);
        }
    }

    // TEST SUPPORT — test-scoped only, not part of LxRegistryInt: clears
    // every entry (ACTIVE and REMOVED tombstones alike) and both indexes in
    // ONE critical section, so a reset leaves no tombstone RAM or metadata
    // trail behind; the lock state is untouched. Production code must never
    // call this; it mirrors the ModuleManagerModule.resetForTests discipline.
    // lifecycle-hardening a-02 BY DESIGN: this path clears the maps
    // directly under MUTATION_LOCK and does NOT funnel through the apply*
    // bodies, so the mutation gate is deliberately NOT consulted — a
    // test-scoped full wipe must work in every lifecycle state (the
    // ModuleManagerModule.resetForTests reseed depends on it)
    public void clearForTests() {
        clearForTests(null);
    }

    // reg-2 review B1 (audit F30): credential-carrying impl overload —
    // NOT part of any contract. A full wipe is a WRITE-class mutation,
    // so it resolves the WRITE policy decision BEFORE MUTATION_LOCK
    // (T-0002) and a denial returns silently after the policy's SECURITY
    // outcome; ROOT registries keep the structural-only gate like the
    // other mutations. Test resets on open-policy stores (the
    // ModuleManagerModule.resetForTests consumers) pass a null
    // credential which the open policy permits quietly; on the
    // sensitive stores the owner credential is required, so a foreign
    // reference can no longer purge SECRET_STORE or TOKEN_STORE
    public void clearForTests(
        Object authorization
    ) {
        try {
            if (!this.ROOT) {
                ProcessingResult<Boolean> permission = checkPermission(SecurityOperationKind.WRITE, authorization);
                if (!permission.getSuccess())
                    return;
            }

            synchronized (this.MUTATION_LOCK) {
                this.ENTRIES.clear();
                this.TYPED_INDEX.clear();
                this.KEYED_INDEX.clear();
                this.REMOVED_TOMBSTONE_COUNT = 0;
                // lifecycle-hardening a-04 test-support semantics: the
                // terminal freeze is reset together with the entries so a
                // resetForTests cycle gets a clean, mutable registry —
                // production code never reaches this path
                this.MUTATIONS_TERMINATED = false;
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while clearing registry [" + this.REGISTRY_ID + "] for tests.", e);
        }
    }

    // INTERNAL — lock-guarded mutation bodies; they only fill the deferred
    // outcome and never construct a ProcessingResult inside MUTATION_LOCK
    // shared transition body: idempotent same-state success; root
    // transitions report WARNING (security event), non-root report INFO
    private void applyLockTransition(
        RegistryLockState targetState,
        DeferredResult<RegistryLockState> result
    ) {
        LogStatus transitionStatus = this.ROOT ? LogStatus.WARNING : LogStatus.INFO;

        if (this.LOCK_STATE == targetState) {
            result.complete(true, transitionStatus, "The registry [" + this.REGISTRY_ID + "] is already " + targetState + ".", this.LOCK_STATE);
            return;
        }

        this.LOCK_STATE = targetState;
        result.complete(true, transitionStatus, "The registry [" + this.REGISTRY_ID + "] was transitioned to " + targetState + ".", this.LOCK_STATE);
    }

    // atomic UNLOCK -> mutate -> LOCK window: runs under MUTATION_LOCK for
    // the whole batch so no observer can see the temporary UNLOCKED state
    // and no mutation/transition can interleave; the prior lock state is
    // restored on every exit path, making the window invisible.
    // All-or-nothing has TWO rollback triggers (review-ur-04 F2): a rejected
    // op restores the pre-batch snapshots, and ANY unexpected throwable
    // mid-window restores the same snapshots AND the prior lock state
    // before reporting an EXCEPTION result, so a failure can never leave
    // the registry silently UNLOCKED with a partially applied batch. The
    // op list is defensively copied inside the lock because the caller
    // keeps the RegistryMutationBatch reference and may mutate its live op
    // list concurrently (F4). Privilege mirrors requestUnlock(token): ROOT
    // requires a token scoped to this registry id and permitting WRITE; a
    // foreign-scoped token is rejected for any registry. The applicability
    // decision itself is resolved by the CALLER before MUTATION_LOCK
    // (final-sec-002) — the check is a pure function of (operation, token,
    // REGISTRY_ID) with no registry state, so running foreign
    // LxTokenInt/LxTokenScopeInt code inside the monitor would let a
    // hostile implementation serialize every registry operation; only
    // the precomputed boolean is consumed here. Op argument
    // validation is pure (no logging) because this runs inside
    // MUTATION_LOCK — T-0002 forbids ProcessingResult here
    private void applyUnlockedBatch(
        LxTokenInt unlockToken,
        boolean tokenApplicable,
        RegistryMutationBatch mutations,
        DeferredResult<Boolean> result
    ) {
        if (this.ROOT && !tokenApplicable) {
            result.reject(LogStatus.WARNING, "The root registry [" + this.REGISTRY_ID + "] rejected the mutation batch because the token is missing, foreign-scoped or does not permit WRITE.");
            return;
        }

        if (!this.ROOT && unlockToken != null && !tokenApplicable) {
            result.reject(LogStatus.WARNING, "The registry [" + this.REGISTRY_ID + "] rejected the mutation batch because the token is foreign-scoped or does not permit WRITE.");
            return;
        }

        RegistryLockState priorState = this.LOCK_STATE;

        // all-or-nothing snapshots: LinkedHashMap copy preserves order and
        // is cheap relative to the batch it protects
        LinkedHashMap<String, RegistryEntryModule> entriesSnapshot = new LinkedHashMap<>(this.ENTRIES);
        LinkedHashMap<Class<?>, String> typedIndexSnapshot = new LinkedHashMap<>(this.TYPED_INDEX);
        LinkedHashMap<String, String> keyedIndexSnapshot = new LinkedHashMap<>(this.KEYED_INDEX);

        // rgp-4a: from this point until the finally below the batch ops
        // are the ONLY authorized entry mutations on a ROOT registry; the
        // flag is cleared on every exit — success, op rejection, rollback
        // and unexpected throwable alike — so a failed or finished batch
        // never leaves direct mutation authorized
        this.IN_PRIVILEGED_BATCH = true;

        try {
            // defensive copy of the caller-owned op list (F4): external
            // add/remove during the window cannot tear the iteration —
            // worst case is a torn copy that fails validation and rolls
            // back, never a partial apply
            List<RegistryMutationBatch.Mutation> ops = new ArrayList<>(mutations.getMutations());

            if (this.LOCK_STATE == RegistryLockState.LOCKED)
                this.LOCK_STATE = RegistryLockState.UNLOCKED;

            for (int i = 0; i < ops.size(); i++) {
                RegistryMutationBatch.Mutation op = ops.get(i);
                DeferredResult<Boolean> opResult = new DeferredResult<>();

                if (!isMutationArgsValid(op)) {
                    opResult.reject(LogStatus.ERROR, "The mutation [" + i + "] of the batch has invalid arguments.");
                }
                else {
                    applyMutation(op, opResult);
                }

                if (!opResult.success) {
                    rollbackMutationBatch(entriesSnapshot, typedIndexSnapshot, keyedIndexSnapshot, priorState);

                    result.reject(opResult.logStatus, "The mutation batch on registry [" + this.REGISTRY_ID + "] failed at operation [" + i + "] of [" + ops.size() + "]: " + opResult.message);
                    return;
                }
            }

            this.LOCK_STATE = priorState;

            result.complete(true, this.ROOT ? LogStatus.WARNING : LogStatus.INFO, "The mutation batch of [" + ops.size() + "] operation(s) was applied to registry [" + this.REGISTRY_ID + "].", Boolean.TRUE);
        }
        catch (Throwable t) {
            // unexpected failure mid-window (F2): restore ALL THREE stores
            // and the prior lock state — the registry must never be left
            // silently UNLOCKED with a partial batch; Errors still propagate
            // after the rollback so fatal conditions are not swallowed
            rollbackMutationBatch(entriesSnapshot, typedIndexSnapshot, keyedIndexSnapshot, priorState);

            if (t instanceof Error)
                throw (Error) t;

            result.reject(LogStatus.EXCEPTION, "The mutation batch on registry [" + this.REGISTRY_ID + "] failed with an unexpected exception.", t);
        }
        finally {
            this.IN_PRIVILEGED_BATCH = false;
        }
    }

    // restores the three entry stores and the prior lock state from the
    // pre-batch snapshots — shared by the op-rejection path and the
    // exception path of applyUnlockedBatch so every failure exit leaves
    // the registry exactly as the batch found it
    private void rollbackMutationBatch(
        LinkedHashMap<String, RegistryEntryModule> entriesSnapshot,
        LinkedHashMap<Class<?>, String> typedIndexSnapshot,
        LinkedHashMap<String, String> keyedIndexSnapshot,
        RegistryLockState priorState
    ) {
        this.ENTRIES.clear();
        this.ENTRIES.putAll(entriesSnapshot);
        this.TYPED_INDEX.clear();
        this.TYPED_INDEX.putAll(typedIndexSnapshot);
        this.KEYED_INDEX.clear();
        this.KEYED_INDEX.putAll(keyedIndexSnapshot);
        this.LOCK_STATE = priorState;
        recountRemovedTombstones();
    }

    // TOOLS — tombstone window maintenance; must be called only under
    // MUTATION_LOCK. evictOverflowTombstones drops the OLDEST REMOVED
    // entries first (ENTRIES is insertion-ordered, and a re-registration
    // removes its tombstone before appending the fresh ACTIVE entry, so
    // tombstones always sit at their original registration position)
    private void evictOverflowTombstones() {
        while (this.REMOVED_TOMBSTONE_COUNT > MAX_REMOVED_TOMBSTONES) {
            String oldestTombstoneId = null;

            for (Map.Entry<String, RegistryEntryModule> entryPair : this.ENTRIES.entrySet()) {
                if (entryPair.getValue().getState() == RegistryEntryState.REMOVED) {
                    oldestTombstoneId = entryPair.getKey();
                    break;
                }
            }

            if (oldestTombstoneId == null) {
                // count drift guard: never loop on an inconsistent counter
                this.REMOVED_TOMBSTONE_COUNT = 0;
                return;
            }

            this.ENTRIES.remove(oldestTombstoneId);
            this.REMOVED_TOMBSTONE_COUNT--;
        }
    }

    private void recountRemovedTombstones() {
        int tombstoneCount = 0;

        for (RegistryEntryModule registryEntry : this.ENTRIES.values()) {
            if (registryEntry.getState() == RegistryEntryState.REMOVED)
                tombstoneCount++;
        }

        this.REMOVED_TOMBSTONE_COUNT = tombstoneCount;
    }

    private void applyMutation(
        RegistryMutationBatch.Mutation op,
        DeferredResult<Boolean> result
    ) {
        switch (op.KIND) {
            case TYPED_REGISTER:
                applyTypedRegister(op.OWNER, op.TYPE, op.ENTRY, result);
                return;

            case TYPED_REPLACE:
                applyTypedReplace(op.OWNER, op.TYPE, op.ENTRY, result);
                return;

            case TYPED_REMOVE:
                applyTypedRemove(op.TYPE, result);
                return;

            case KEYED_REGISTER:
                applyKeyedRegister(op.OWNER, op.KEY, op.ENTRY, result);
                return;

            case KEYED_REPLACE:
                applyKeyedReplace(op.OWNER, op.KEY, op.ENTRY, result);
                return;

            case KEYED_REMOVE:
                applyKeyedRemove(op.KEY, result);
                return;
        }
    }

    // pure argument check for batch ops — mirrors validateTyped/KeyedMutationArgs
    // but MUST NOT log: it runs inside MUTATION_LOCK where constructing a
    // ProcessingResult would violate T-0002
    private boolean isMutationArgsValid(
        RegistryMutationBatch.Mutation op
    ) {
        try {
            switch (op.KIND) {
                case TYPED_REGISTER:
                case TYPED_REPLACE:
                    return op.TYPE != null && op.ENTRY != null;

                case TYPED_REMOVE:
                    return op.TYPE != null;

                case KEYED_REGISTER:
                case KEYED_REPLACE:
                    return op.KEY != null && !op.KEY.isEmpty() && op.ENTRY != null;

                case KEYED_REMOVE:
                    return op.KEY != null && !op.KEY.isEmpty();
            }

            return false;
        }
        catch (Exception e) {
            return false;
        }
    }

    // token applicability (sec-03): ROOT always requires a non-null
    // LxTokenInt whose scope binds this registry id AND permits the
    // requested operation AND whose type was bound through the token
    // manager's privileged registration channel (FSR-03 F1 — scope
    // permissions alone never grant the root UNLOCK/WRITE capability,
    // so a foreign publicly-registered type with a permissive scope
    // cannot unlock root); non-root accepts null (unprivileged
    // transition) but rejects a token that is foreign-scoped or lacks
    // the operation. The scope read is a pure snapshot access — free of
    // secret material and of registry state (ROOT and REGISTRY_ID are
    // final), so callers resolve it BEFORE MUTATION_LOCK (final-sec-002):
    // a foreign LxTokenInt/LxTokenScopeInt implementation may run
    // arbitrary code in getScope()/permits() and must never do so while
    // holding the registry monitor; exceptions still fail closed here
    private boolean isUnlockTokenApplicable(
        SecurityOperationKind operation,
        LxTokenInt unlockToken
    ) {
        try {
            if (this.ROOT)
                return unlockToken != null
                    && isTokenApplicableToRegistry(operation, unlockToken)
                    && isPrivilegedTypeTokenAuthorized(unlockToken);

            return unlockToken == null || isTokenApplicableToRegistry(operation, unlockToken);
        }
        catch (Exception e) {
            return false;
        }
    }

    // FSR-03 F1 capability boundary: on a ROOT registry the presented
    // credential must be a manager-minted TokenModule handle stamped
    // isPrivilegedTypeToken() — the stamp is written at issuance from
    // the REGISTRATION CHANNEL binding (registerPrivilegedTokenType),
    // never from type self-declared SPI, and cannot be forged because
    // TokenModule's constructor is package-private (foreign LxTokenInt
    // implementations are not TokenModule instances and fail closed).
    // Non-root registries keep the scope-only structural check: their
    // lock is a consumer-owned coordination domain, and custom token
    // types retain every non-root capability. Runs lock-free before
    // MUTATION_LOCK like the scope check; every failure denies
    private boolean isPrivilegedTypeTokenAuthorized(
        LxTokenInt unlockToken
    ) {
        try {
            return unlockToken instanceof TokenModule
                && ((TokenModule) unlockToken).isPrivilegedTypeToken();
        }
        catch (Exception e) {
            return false;
        }
    }

    // scope binding check: the token's LxTokenScopeInt must name THIS
    // registry id as its target and list the operation among its
    // permitted kinds; a null scope or a forged handle without scope
    // fails closed
    private boolean isTokenApplicableToRegistry(
        SecurityOperationKind operation,
        LxTokenInt unlockToken
    ) {
        try {
            LxTokenScopeInt scope = unlockToken.getScope();

            return scope != null && scope.permits(operation, this.REGISTRY_ID);
        }
        catch (Exception e) {
            return false;
        }
    }

    // lifecycle-hardening a-02: the mutation-gate consult shared by the
    // six apply* bodies — MUST run under MUTATION_LOCK and MUST stay
    // allocation-free: the gate contract (LxRegistryMutationGateInt)
    // forbids ProcessingResult construction, lock acquisition and
    // foreign SPI inside the registry monitor (T-0002 + final-sec-002),
    // so this is a single volatile read plus the gate call. A null gate
    // means permit-all — ungated stores are byte-for-byte unchanged.
    // type carries the typed-entry Class (null for keyed ops), key the
    // keyed-entry String (null for typed ops)
    private boolean isEntryMutationPermitted(
        Class<?> type,
        String key
    ) {
        LxRegistryMutationGateInt gate = this.MUTATION_GATE;

        return gate == null || gate.permitsEntryMutation(this.REGISTRY_ID, type, key);
    }

    // lifecycle-hardening a-04: the MUTATIONS_TERMINATED whitelist,
    // mirroring CoreLifecycleMutationGateModule's unconditional permits —
    // MUST run under MUTATION_LOCK and stay allocation-free like
    // isEntryMutationPermitted. A TYPED op whose type is
    // CoreLifecycleStatus stays permitted so the post-sequence
    // markLifecycleStatus(TERMINATED) can still land on a frozen store
    // (gating it would deadlock the lifecycle machine: TERMINATED could
    // never be recorded once the store froze); the TERMINAL fixed-root
    // pair — typed TerminalModule or keyed TERMINAL_KEY — stays
    // permitted so keep-alive's post-freeze terminal re-arm survives
    // (orchestrator ruling mirroring the a-02 gate whitelist). Keyed ops
    // and every other typed op stay denied; IN_PRIVILEGED_BATCH/token
    // does NOT override the flag for non-whitelisted ops — "token AND
    // phase both required": TERMINATED removes the phase half
    // unconditionally
    private boolean isTerminateWhitelistPermitted(
        Class<?> type,
        String key
    ) {
        return type == CoreLifecycleStatus.class
            || type == TerminalModule.class
            || ModuleManagerModule.TERMINAL_KEY.equals(key);
    }

    // signatures take Class<?>/Object (not generics) so the ur-04 batch
    // dispatcher can feed them Mutation payloads; the public generic
    // register/replace simply delegate
    private void applyTypedRegister(
        String owner,
        Class<?> type,
        Object entry,
        DeferredResult<Boolean> result
    ) {
        // lifecycle-hardening a-02: the mutation-gate check is the
        // FIRST lifecycle check in every apply* body — pinned order is
        // lifecycle gate -> (a-04 MUTATIONS_TERMINATED) -> ROOT/
        // IN_PRIVILEGED_BATCH -> LOCK_STATE; the consult shares this
        // MUTATION_LOCK hold so a lifecycle latch can never interleave
        // between the check and the write (no TOCTOU)
        if (!isEntryMutationPermitted(type, null)) {
            result.reject(LogStatus.WARNING, "The registry [" + this.REGISTRY_ID + "] rejected the typed entry [" + type.getName() + "] mutation because the installed mutation gate denied it.");
            return;
        }

        // lifecycle-hardening a-04: terminal freeze — pinned check order
        // is lifecycle gate -> MUTATIONS_TERMINATED (+whitelist) ->
        // ROOT/IN_PRIVILEGED_BATCH -> LOCK_STATE; the flag is read under
        // this same MUTATION_LOCK hold so the freeze can never interleave
        // between the check and the write
        if (this.MUTATIONS_TERMINATED && !isTerminateWhitelistPermitted(type, null)) {
            result.reject(LogStatus.WARNING, "The registry [" + this.REGISTRY_ID + "] rejected the typed entry [" + type.getName() + "] mutation because its entry mutations are terminated.");
            return;
        }

        if (this.ROOT && !this.IN_PRIVILEGED_BATCH) {
            result.reject(LogStatus.WARNING, "The root registry [" + this.REGISTRY_ID + "] rejects direct entry mutation; root mutations require mutateUnlocked(token, batch).");
            return;
        }

        if (this.LOCK_STATE == RegistryLockState.LOCKED) {
            result.reject(LogStatus.WARNING, "The registry [" + this.REGISTRY_ID + "] is LOCKED; the typed entry [" + type.getName() + "] cannot be registered.");
            return;
        }

        String entryId = typedEntryId(type);
        RegistryEntryModule existing = this.ENTRIES.get(entryId);

        if (existing != null && existing.getState() == RegistryEntryState.ACTIVE) {
            result.reject(LogStatus.WARNING, "The typed entry [" + type.getName() + "] is already registered in registry [" + this.REGISTRY_ID + "].");
            return;
        }

        // a REMOVED tombstone is replaced by a fresh ACTIVE entry; remove+put
        // moves it to the end so getEntries reflects the latest registration
        // order instead of the tombstone's stale position
        if (existing != null) {
            this.ENTRIES.remove(entryId);

            if (existing.getState() == RegistryEntryState.REMOVED)
                this.REMOVED_TOMBSTONE_COUNT--;
        }

        RegistryEntryModule registryEntry = new RegistryEntryModule(
            entryId,
            this.REGISTRY_ID,
            type,
            null,
            entry,
            owner,
            currentTimeMicros(),
            RegistryEntryState.ACTIVE
        );

        this.ENTRIES.put(entryId, registryEntry);
        this.TYPED_INDEX.put(type, entryId);

        result.complete(true, LogStatus.INFO, "The typed entry [" + type.getName() + "] was registered in registry [" + this.REGISTRY_ID + "].", Boolean.TRUE);
    }

    private void applyTypedReplace(
        String owner,
        Class<?> type,
        Object entry,
        DeferredResult<Boolean> result
    ) {
        // lifecycle-hardening a-02: mutation gate first — see applyTypedRegister
        if (!isEntryMutationPermitted(type, null)) {
            result.reject(LogStatus.WARNING, "The registry [" + this.REGISTRY_ID + "] rejected the typed entry [" + type.getName() + "] mutation because the installed mutation gate denied it.");
            return;
        }

        // lifecycle-hardening a-04: terminal freeze — see applyTypedRegister
        if (this.MUTATIONS_TERMINATED && !isTerminateWhitelistPermitted(type, null)) {
            result.reject(LogStatus.WARNING, "The registry [" + this.REGISTRY_ID + "] rejected the typed entry [" + type.getName() + "] mutation because its entry mutations are terminated.");
            return;
        }

        if (this.ROOT && !this.IN_PRIVILEGED_BATCH) {
            result.reject(LogStatus.WARNING, "The root registry [" + this.REGISTRY_ID + "] rejects direct entry mutation; root mutations require mutateUnlocked(token, batch).");
            return;
        }

        if (this.LOCK_STATE == RegistryLockState.LOCKED) {
            result.reject(LogStatus.WARNING, "The registry [" + this.REGISTRY_ID + "] is LOCKED; the typed entry [" + type.getName() + "] cannot be replaced.");
            return;
        }

        // contract upsert semantics: replace stores the entry whether an
        // ACTIVE entry exists (in-place update, original order position kept)
        // or not (absent or REMOVED tombstone -> fresh registration at the
        // end of the order); only register() rejects an existing ACTIVE entry
        String entryId = typedEntryId(type);
        RegistryEntryModule existing = this.ENTRIES.get(entryId);

        if (existing != null && existing.getState() != RegistryEntryState.ACTIVE) {
            this.ENTRIES.remove(entryId);

            if (existing.getState() == RegistryEntryState.REMOVED)
                this.REMOVED_TOMBSTONE_COUNT--;
        }

        RegistryEntryModule registryEntry = new RegistryEntryModule(
            entryId,
            this.REGISTRY_ID,
            type,
            null,
            entry,
            owner,
            currentTimeMicros(),
            RegistryEntryState.ACTIVE
        );

        this.ENTRIES.put(entryId, registryEntry);
        this.TYPED_INDEX.put(type, entryId);

        result.complete(true, LogStatus.INFO, "The typed entry [" + type.getName() + "] was stored in registry [" + this.REGISTRY_ID + "].", Boolean.TRUE);
    }

    private void applyTypedRemove(
        Class<?> type,
        DeferredResult<Boolean> result
    ) {
        // lifecycle-hardening a-02: mutation gate first — see applyTypedRegister
        if (!isEntryMutationPermitted(type, null)) {
            result.reject(LogStatus.WARNING, "The registry [" + this.REGISTRY_ID + "] rejected the typed entry [" + type.getName() + "] mutation because the installed mutation gate denied it.");
            return;
        }

        // lifecycle-hardening a-04: terminal freeze — see applyTypedRegister
        if (this.MUTATIONS_TERMINATED && !isTerminateWhitelistPermitted(type, null)) {
            result.reject(LogStatus.WARNING, "The registry [" + this.REGISTRY_ID + "] rejected the typed entry [" + type.getName() + "] mutation because its entry mutations are terminated.");
            return;
        }

        if (this.ROOT && !this.IN_PRIVILEGED_BATCH) {
            result.reject(LogStatus.WARNING, "The root registry [" + this.REGISTRY_ID + "] rejects direct entry mutation; root mutations require mutateUnlocked(token, batch).");
            return;
        }

        if (this.LOCK_STATE == RegistryLockState.LOCKED) {
            result.reject(LogStatus.WARNING, "The registry [" + this.REGISTRY_ID + "] is LOCKED; the typed entry [" + type.getName() + "] cannot be removed.");
            return;
        }

        String entryId = typedEntryId(type);
        String indexedEntryId = this.TYPED_INDEX.remove(type);

        if (indexedEntryId == null) {
            result.reject(LogStatus.ERROR, "The typed entry [" + type.getName() + "] is not registered in registry [" + this.REGISTRY_ID + "].");
            return;
        }

        RegistryEntryModule registryEntry = this.ENTRIES.get(indexedEntryId);
        if (registryEntry == null) {
            result.reject(LogStatus.ERROR, "The typed entry [" + type.getName() + "] is not registered in registry [" + this.REGISTRY_ID + "].");
            return;
        }

        // tombstone: the ACTIVE entry is replaced by a REMOVED metadata
        // snapshot so getEntry/getEntries keep the audit trail while every
        // read path (indexes + state check) already treats it as gone; the
        // payload reference is dropped (audit M4 — a tombstone must not
        // retain the removed object graph) and the bounded tombstone
        // window below caps how many may accumulate
        RegistryEntryModule tombstone = new RegistryEntryModule(
            registryEntry.getEntryId(),
            registryEntry.getRegistryId(),
            registryEntry.getType(),
            registryEntry.getKey(),
            null,
            registryEntry.getOwner(),
            registryEntry.getRegisteredAtMicros(),
            RegistryEntryState.REMOVED
        );

        this.ENTRIES.put(indexedEntryId, tombstone);
        this.REMOVED_TOMBSTONE_COUNT++;
        evictOverflowTombstones();

        result.complete(true, LogStatus.INFO, "The typed entry [" + type.getName() + "] was removed from registry [" + this.REGISTRY_ID + "].", Boolean.TRUE);
    }

    private void applyKeyedRegister(
        String owner,
        String key,
        Object entry,
        DeferredResult<Boolean> result
    ) {
        // lifecycle-hardening a-02: mutation gate first — see applyTypedRegister
        if (!isEntryMutationPermitted(null, key)) {
            result.reject(LogStatus.WARNING, "The registry [" + this.REGISTRY_ID + "] rejected the keyed entry [" + key + "] mutation because the installed mutation gate denied it.");
            return;
        }

        // lifecycle-hardening a-04: terminal freeze — see applyTypedRegister
        if (this.MUTATIONS_TERMINATED && !isTerminateWhitelistPermitted(null, key)) {
            result.reject(LogStatus.WARNING, "The registry [" + this.REGISTRY_ID + "] rejected the keyed entry [" + key + "] mutation because its entry mutations are terminated.");
            return;
        }

        if (this.ROOT && !this.IN_PRIVILEGED_BATCH) {
            result.reject(LogStatus.WARNING, "The root registry [" + this.REGISTRY_ID + "] rejects direct entry mutation; root mutations require mutateUnlocked(token, batch).");
            return;
        }

        if (this.LOCK_STATE == RegistryLockState.LOCKED) {
            result.reject(LogStatus.WARNING, "The registry [" + this.REGISTRY_ID + "] is LOCKED; the keyed entry [" + key + "] cannot be registered.");
            return;
        }

        String entryId = keyedEntryId(key);
        RegistryEntryModule existing = this.ENTRIES.get(entryId);

        if (existing != null && existing.getState() == RegistryEntryState.ACTIVE) {
            result.reject(LogStatus.WARNING, "The keyed entry [" + key + "] is already registered in registry [" + this.REGISTRY_ID + "].");
            return;
        }

        // tombstone re-registration moves to the end — see applyTypedRegister
        if (existing != null) {
            this.ENTRIES.remove(entryId);

            if (existing.getState() == RegistryEntryState.REMOVED)
                this.REMOVED_TOMBSTONE_COUNT--;
        }

        RegistryEntryModule registryEntry = new RegistryEntryModule(
            entryId,
            this.REGISTRY_ID,
            null,
            key,
            entry,
            owner,
            currentTimeMicros(),
            RegistryEntryState.ACTIVE
        );

        this.ENTRIES.put(entryId, registryEntry);
        this.KEYED_INDEX.put(key, entryId);

        result.complete(true, LogStatus.INFO, "The keyed entry [" + key + "] was registered in registry [" + this.REGISTRY_ID + "].", Boolean.TRUE);
    }

    private void applyKeyedReplace(
        String owner,
        String key,
        Object entry,
        DeferredResult<Boolean> result
    ) {
        // lifecycle-hardening a-02: mutation gate first — see applyTypedRegister
        if (!isEntryMutationPermitted(null, key)) {
            result.reject(LogStatus.WARNING, "The registry [" + this.REGISTRY_ID + "] rejected the keyed entry [" + key + "] mutation because the installed mutation gate denied it.");
            return;
        }

        // lifecycle-hardening a-04: terminal freeze — see applyTypedRegister
        if (this.MUTATIONS_TERMINATED && !isTerminateWhitelistPermitted(null, key)) {
            result.reject(LogStatus.WARNING, "The registry [" + this.REGISTRY_ID + "] rejected the keyed entry [" + key + "] mutation because its entry mutations are terminated.");
            return;
        }

        if (this.ROOT && !this.IN_PRIVILEGED_BATCH) {
            result.reject(LogStatus.WARNING, "The root registry [" + this.REGISTRY_ID + "] rejects direct entry mutation; root mutations require mutateUnlocked(token, batch).");
            return;
        }

        if (this.LOCK_STATE == RegistryLockState.LOCKED) {
            result.reject(LogStatus.WARNING, "The registry [" + this.REGISTRY_ID + "] is LOCKED; the keyed entry [" + key + "] cannot be replaced.");
            return;
        }

        // contract upsert semantics — see applyTypedReplace
        String entryId = keyedEntryId(key);
        RegistryEntryModule existing = this.ENTRIES.get(entryId);

        if (existing != null && existing.getState() != RegistryEntryState.ACTIVE) {
            this.ENTRIES.remove(entryId);

            if (existing.getState() == RegistryEntryState.REMOVED)
                this.REMOVED_TOMBSTONE_COUNT--;
        }

        RegistryEntryModule registryEntry = new RegistryEntryModule(
            entryId,
            this.REGISTRY_ID,
            null,
            key,
            entry,
            owner,
            currentTimeMicros(),
            RegistryEntryState.ACTIVE
        );

        this.ENTRIES.put(entryId, registryEntry);
        this.KEYED_INDEX.put(key, entryId);

        result.complete(true, LogStatus.INFO, "The keyed entry [" + key + "] was stored in registry [" + this.REGISTRY_ID + "].", Boolean.TRUE);
    }

    private void applyKeyedRemove(
        String key,
        DeferredResult<Boolean> result
    ) {
        // lifecycle-hardening a-02: mutation gate first — see applyTypedRegister
        if (!isEntryMutationPermitted(null, key)) {
            result.reject(LogStatus.WARNING, "The registry [" + this.REGISTRY_ID + "] rejected the keyed entry [" + key + "] mutation because the installed mutation gate denied it.");
            return;
        }

        // lifecycle-hardening a-04: terminal freeze — see applyTypedRegister
        if (this.MUTATIONS_TERMINATED && !isTerminateWhitelistPermitted(null, key)) {
            result.reject(LogStatus.WARNING, "The registry [" + this.REGISTRY_ID + "] rejected the keyed entry [" + key + "] mutation because its entry mutations are terminated.");
            return;
        }

        if (this.ROOT && !this.IN_PRIVILEGED_BATCH) {
            result.reject(LogStatus.WARNING, "The root registry [" + this.REGISTRY_ID + "] rejects direct entry mutation; root mutations require mutateUnlocked(token, batch).");
            return;
        }

        if (this.LOCK_STATE == RegistryLockState.LOCKED) {
            result.reject(LogStatus.WARNING, "The registry [" + this.REGISTRY_ID + "] is LOCKED; the keyed entry [" + key + "] cannot be removed.");
            return;
        }

        String entryId = keyedEntryId(key);
        String indexedEntryId = this.KEYED_INDEX.remove(key);

        if (indexedEntryId == null) {
            result.reject(LogStatus.ERROR, "The keyed entry [" + key + "] is not registered in registry [" + this.REGISTRY_ID + "].");
            return;
        }

        RegistryEntryModule registryEntry = this.ENTRIES.get(indexedEntryId);
        if (registryEntry == null) {
            result.reject(LogStatus.ERROR, "The keyed entry [" + key + "] is not registered in registry [" + this.REGISTRY_ID + "].");
            return;
        }

        // tombstone — same metadata-only retention and bounded window as
        // applyTypedRemove (audit M4): the payload reference is dropped
        RegistryEntryModule tombstone = new RegistryEntryModule(
            registryEntry.getEntryId(),
            registryEntry.getRegistryId(),
            registryEntry.getType(),
            registryEntry.getKey(),
            null,
            registryEntry.getOwner(),
            registryEntry.getRegisteredAtMicros(),
            RegistryEntryState.REMOVED
        );

        this.ENTRIES.put(indexedEntryId, tombstone);
        this.REMOVED_TOMBSTONE_COUNT++;
        evictOverflowTombstones();

        result.complete(true, LogStatus.INFO, "The keyed entry [" + key + "] was removed from registry [" + this.REGISTRY_ID + "].", Boolean.TRUE);
    }

    // TOOLS
    // typed entry ids are pure functions of (registry id, type): every
    // gated read resolves one, so the concatenated id is cached per
    // Class — Class keys are bounded by the type universe, and the
    // cache is consulted both inside and outside MUTATION_LOCK
    private String typedEntryId(
        Class<?> type
    ) {
        return this.TYPED_ENTRY_IDS.computeIfAbsent(type,
            t -> this.REGISTRY_ID + ":type:" + t.getName());
    }

    private String keyedEntryId(
        String key
    ) {
        return this.REGISTRY_ID + ":key:" + key;
    }

    private long currentTimeMicros() {
        return System.currentTimeMillis() * 1000L;
    }

    // ur-13: every mutation outcome is emitted as ONE structured
    // RegistryOperationEvent through the log event pipeline; these helpers
    // run strictly AFTER MUTATION_LOCK release (DeferredResult pattern) or
    // on pre-lock rejection paths holding no monitor, preserving T-0002 —
    // the pipeline write acquires OUTPUT_LOCK under the same caller locks a
    // plain ProcessingResult construction would
    private <T> ProcessingResult<T> toOperationResult(
        DeferredResult<T> result,
        RegistryOperationKind operation,
        String entryId,
        String owner,
        RegistryLockState lockState,
        String detail
    ) {
        return RegistryOperationEventEmitter.emit(
            result.success,
            result.logStatus,
            result.message,
            result.data,
            result.cause,
            new RegistryOperationEvent(
                this.REGISTRY_ID,
                operation,
                entryId,
                owner,
                operation.entryStateOnSuccess(result.success),
                result.success ? lockState : null,
                detail,
                result.success,
                result.logStatus
            )
        );
    }

    private <T> ProcessingResult<T> rejectOperation(
        LogStatus logStatus,
        String message,
        RegistryOperationKind operation,
        String entryId,
        String owner,
        String detail
    ) {
        return RegistryOperationEventEmitter.emit(
            false,
            logStatus,
            message,
            null,
            null,
            new RegistryOperationEvent(
                this.REGISTRY_ID,
                operation,
                entryId,
                owner,
                null,
                null,
                detail,
                false,
                logStatus
            )
        );
    }

    private <T> ProcessingResult<T> failOperation(
        LogStatus logStatus,
        String message,
        Throwable cause,
        RegistryOperationKind operation,
        String entryId,
        String owner,
        String detail
    ) {
        return RegistryOperationEventEmitter.emit(
            false,
            logStatus,
            message,
            null,
            cause,
            new RegistryOperationEvent(
                this.REGISTRY_ID,
                operation,
                entryId,
                owner,
                null,
                null,
                detail,
                false,
                logStatus
            )
        );
    }

    private String typedEntryName(
        Class<?> type
    ) {
        return type != null ? type.getName() : null;
    }

    // SECURITY CONTRACT VIEW (sec-02, D-SEC-3)
    // RegistryModule cannot implement LxModuleSecInt directly: the
    // frozen contracts clash on requestLock() — LxRegistryInt declares
    // ProcessingResult<RegistryLockState> requestLock() while
    // LxModuleSecInt declares ProcessingResult<ModuleProtectionState>
    // requestLock(); identical erasure with incompatible generics, and
    // the raw-type escape is rejected by -Xlint:all -Werror plus typed
    // call sites. This view IS the registry's security surface: every
    // call delegates to the same LOCK_STATE/MUTATION_LOCK machinery, so
    // the registry remains the single protected object and the
    // linearization domain is unchanged. ModuleProtectionState is
    // mapped from RegistryLockState and UNPROTECTED is never reported —
    // the lock domain always exists
    private final class SecurityContractView implements LxModuleSecInt {

        // GETTERS & SETTERS
        @Override
        public String getSecurityId() { return REGISTRY_ID; }

        @Override
        public ModuleProtectionState getProtectionState() {
            return toModuleProtectionState(getLockState());
        }

        @Override
        public LxSecurityPolicyInt getSecurityPolicy() { return SECURITY_POLICY; }

        // TRANSITIONS
        // every transition funnels through checkPermission first (the
        // contract gate), then delegates to the existing registry
        // transition machinery so root token rules, idempotence and
        // event emission are preserved verbatim; results are re-wrapped
        // quietly because the delegated call already emitted its own
        // pipeline event and log line
        @Override
        public ProcessingResult<ModuleProtectionState> requestLock() {
            try {
                ProcessingResult<Boolean> permission = RegistryModule.this.checkPermission(SecurityOperationKind.LOCK, null);
                if (!permission.getSuccess())
                    return toSecurityResultError(permission);

                return toSecurityResult(RegistryModule.this.requestLock());
            }
            catch (Exception e) {
                return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while requesting LOCK through the security contract of registry [" + REGISTRY_ID + "].", e);
            }
        }

        @Override
        public ProcessingResult<ModuleProtectionState> requestUnlock(
            Object authorization
        ) {
            try {
                // an LxTokenInt credential keeps its privileged path
                // (sec-03): the delegated requestUnlock(LxTokenInt) runs
                // the checkPermission gate itself, so the view must NOT
                // pre-check it — a second validation would consume a
                // single-use token twice and double-emit token audit
                // events (review-sec-02 note: the credential must reach
                // the token-aware inner gate, not the null-credential
                // no-arg path)
                if (authorization instanceof LxTokenInt)
                    return toSecurityResult(RegistryModule.this.requestUnlock((LxTokenInt) authorization));

                ProcessingResult<Boolean> permission = RegistryModule.this.checkPermission(SecurityOperationKind.UNLOCK, authorization);
                if (!permission.getSuccess())
                    return toSecurityResultError(permission);

                // any other credential falls back to the contract
                // transition carrying the SAME credential (reg-2): the
                // inner requestUnlock(Object) re-runs the policy gate
                // with it, so an owner-credential store can be unlocked
                // through the security view while a null credential
                // behaves exactly like the no-arg path
                return toSecurityResult(RegistryModule.this.requestUnlock(authorization));
            }
            catch (Exception e) {
                return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while requesting UNLOCK through the security contract of registry [" + REGISTRY_ID + "].", e);
            }
        }

        @Override
        public ProcessingResult<ModuleProtectionState> requestProtect(
            Object authorization
        ) {
            try {
                ProcessingResult<Boolean> permission = RegistryModule.this.checkPermission(SecurityOperationKind.PROTECT, authorization);
                if (!permission.getSuccess())
                    return toSecurityResultError(permission);

                // PROTECT maps to the LOCKED transition: a protected
                // registry's safe state is LOCKED; UNLOCK stays
                // available through requestUnlock. reg-2 review N1: the
                // SAME credential is forwarded to the inner LOCK gate —
                // dropping it would re-check LOCK with null and deny an
                // authorized owner-credential caller (requestUnlock
                // forwards identically)
                return toSecurityResult(RegistryModule.this.requestLock(authorization));
            }
            catch (Exception e) {
                return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while requesting PROTECT through the security contract of registry [" + REGISTRY_ID + "].", e);
            }
        }

        @Override
        public ProcessingResult<ModuleProtectionState> requestUnprotect(
            Object authorization
        ) {
            try {
                ProcessingResult<Boolean> permission = RegistryModule.this.checkPermission(SecurityOperationKind.UNPROTECT, authorization);
                if (!permission.getSuccess())
                    return toSecurityResultError(permission);

                // a registry's lock domain always exists — it can never
                // become UNPROTECTED (D-SEC-3), so the transition is
                // refused even when the policy authorizes the operation
                return ProcessingResult.error(LogStatus.WARNING, "The registry [" + REGISTRY_ID + "] cannot be unprotected; its lock domain always exists.");
            }
            catch (Exception e) {
                return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while requesting UNPROTECT through the security contract of registry [" + REGISTRY_ID + "].", e);
            }
        }

        // PRE-EXECUTION GATE
        @Override
        public ProcessingResult<Boolean> checkPermission(
            SecurityOperationKind operation,
            Object authorization
        ) {
            return RegistryModule.this.checkPermission(operation, authorization);
        }

        // TOOLS
        private ModuleProtectionState toModuleProtectionState(
            RegistryLockState lockState
        ) {
            return lockState == RegistryLockState.LOCKED ? ModuleProtectionState.LOCKED : ModuleProtectionState.UNLOCKED;
        }

        // quiet re-wrap of a delegated transition outcome: the inner call
        // already emitted its pipeline event and log line, so the typed
        // adapter must not emit a second one; the data payload is mapped
        // RegistryLockState -> ModuleProtectionState
        private ProcessingResult<ModuleProtectionState> toSecurityResult(
            ProcessingResult<RegistryLockState> transition
        ) {
            if (transition == null || !Boolean.TRUE.equals(transition.getSuccess()))
                return toSecurityResultError(transition);

            return ProcessingResult.successWithoutOutput(transition.getLogStatus(), transition.getMessage(), toModuleProtectionState(transition.getData()));
        }

        private ProcessingResult<ModuleProtectionState> toSecurityResultError(
            ProcessingResult<?> result
        ) {
            LogStatus logStatus = result != null && result.getLogStatus() != null ? result.getLogStatus() : LogStatus.ERROR;
            String message = result != null ? result.getMessage() : "The security transition was denied.";

            return ProcessingResult.errorWithoutOutput(logStatus, message);
        }

    }

    // INTERNAL TYPES
    // deferred outcome carrier: critical sections fill it under MUTATION_LOCK
    // and the ProcessingResult is built only after the monitor is released
    private static final class DeferredResult<T> {

        private boolean success;
        private LogStatus logStatus;
        private String message;
        private T data;
        private Throwable cause;

        public void complete(
            boolean success,
            LogStatus logStatus,
            String message,
            T data
        ) {
            this.success = success;
            this.logStatus = logStatus;
            this.message = message;
            this.data = data;
            this.cause = null;
        }

        public void reject(
            LogStatus logStatus,
            String message
        ) {
            complete(false, logStatus, message, null);
        }

        // throwable-carrying rejection (F2): the cause is attached to the
        // ProcessingResult AFTER the monitor is released so the stack trace
        // is preserved without constructing a result inside MUTATION_LOCK
        public void reject(
            LogStatus logStatus,
            String message,
            Throwable cause
        ) {
            complete(false, logStatus, message, null);
            this.cause = cause;
        }

    }
}
