package io.github.dp3510.core.registry;
// java
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
// mvn
// own
import io.github.dp3510.core.interfaces.registry.LxRegistryInt;
import io.github.dp3510.core.interfaces.registry.LxRegistryManagerInt;
import io.github.dp3510.core.interfaces.registry.RegistryBootstrapPhase;
import io.github.dp3510.core.interfaces.registry.RegistryLockState;
import io.github.dp3510.core.interfaces.registry.RootProtectionMode;
import io.github.dp3510.core.security.RootRegistrySecurityPolicyModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// registry-of-registries implementation: owns every universal registry,
// exposes registry enumeration and carries the bootstrap-phase marker
// (spec section 16); registry-set mutations are gated so the D-UR-2 root
// protection cannot be bypassed through the manager
//
// concurrency: a single monitor (REGISTRIES_LOCK) guards the registry map,
// the cached root identity and the bootstrap phase; critical sections only
// compute an outcome and the ProcessingResult is constructed AFTER the
// monitor is released — ProcessingResult construction prints through
// OUTPUT_LOCK and must never run inside a registry lock (T-0002 ABBA
// rule). Foreign LxRegistryInt SPI of caller-registered handles
// (isRoot/getLockState/getRegistryId) is NEVER invoked under
// REGISTRIES_LOCK: an EXACT RegistryModule (getClass() ==
// RegistryModule.class — subclasses are foreign code) may still be
// called inside the monitor under the documented manager -> registry
// ordering (MUTATION_LOCK is a leaf; a registry never calls back into
// the manager while the manager holds REGISTRIES_LOCK), while foreign
// handles are sampled outside the monitor and the mutation is
// re-verified by identity before it is applied
public class RegistryManagerModule implements LxRegistryManagerInt {

    // VARIABLES
    private final Object REGISTRIES_LOCK;

    private final LinkedHashMap<String, LxRegistryInt> REGISTRIES;
    private RegistryBootstrapPhase BOOTSTRAP_PHASE;
    private volatile RootProtectionMode PROTECTION_MODE;

    // cached root identity, guarded by REGISTRIES_LOCK: the root flag is
    // contractually stable for a registry's lifetime (LxRegistryInt), so
    // the single-root bookkeeping is maintained at register/unregister
    // time instead of scanning foreign isRoot() implementations inside
    // the monitor; ROOT_REGISTRY_ID mirrors the map key under which the
    // root was registered so no foreign getRegistryId() call is needed
    // while the lock is held
    private LxRegistryInt ROOT_REGISTRY;
    private String ROOT_REGISTRY_ID;

    // per-id registration generation, guarded by REGISTRIES_LOCK: bumped
    // on every successful REGISTRIES.put so the two-phase foreign
    // unregister can distinguish the registration it evaluated from a
    // later remove+re-register of the SAME instance (ABA) — identity
    // equality alone cannot; maintained for every id regardless of
    // registry type so the map stays coherent
    private final LinkedHashMap<String, Long> REGISTRY_GENERATIONS;
    private long NEXT_REGISTRY_GENERATION;

    // CONSTRUCTORS
    // the bootstrap phase always starts IN_PROGRESS; completeBootstrap()
    // performs the single allowed transition to COMPLETED
    public RegistryManagerModule() {
        this.REGISTRIES_LOCK = new Object();
        this.REGISTRIES = new LinkedHashMap<>();
        this.REGISTRY_GENERATIONS = new LinkedHashMap<>();
        this.NEXT_REGISTRY_GENERATION = 0;
        this.BOOTSTRAP_PHASE = RegistryBootstrapPhase.IN_PROGRESS;
    }

    // REGISTRY OF REGISTRIES
    // gate contract (binding, review-ur-01):
    // - IN_PROGRESS: any registration or unregistration is allowed, except a
    //   second root registry (exactly one root may ever exist);
    // - COMPLETED: only non-root registries may be registered or
    //   unregistered; registering a root-flagged registry is rejected;
    // - TERMINATED (lifecycle-hardening a-04): terminal post-shutdown
    //   marker latched by terminateRegistryManagement(); EVERY
    //   registry-set mutation is rejected inside REGISTRIES_LOCK (no
    //   TOCTOU — the phase is sampled in the same monitor hold as the
    //   mutation), reads stay open, completeBootstrap/
    //   selectProtectionMode can never resurrect or reconfigure the
    //   manager, and the phase-2 sweep freezes every registered
    //   RegistryModule's entry mutations (terminateMutations); foreign
    //   LxRegistryInt handles cannot be entry-frozen (no internal hook)
    //   — their register/unregister is still denied at TERMINATED, the
    //   documented residual bound of the trusted-JVM model (same class
    //   as the foreign-unregister TOCTOU acknowledged below);
    // - reserved-id invariant (audit F27/F40): the bootstrap root id
    //   LxRegistryManagerInt.ROOT_REGISTRY_ID may ONLY be carried by a
    //   root-flagged registry — a non-root impostor holding "core-root"
    //   would take the non-root unlock-token path while wearing the
    //   root identity. The reverse is deliberately NOT enforced: a
    //   dynamic L1/L2 composition root may install its own root
    //   registry under a different id (bounded by the single-root rule);
    // - unregisterRegistry on the root registry after COMPLETED is a
    //   root-registry mutation and is rejected unless the root registry's
    //   own getLockState() is UNLOCKED — the manager consults the registry
    //   lock state and never keeps a parallel gate
    @Override
    public ProcessingResult<Boolean> registerRegistry(
        LxRegistryInt registry
    ) {
        try {
            if (registry == null)
                return rejectOperation(LogStatus.ERROR, "Variable [registry] is null.", RegistryOperationKind.REGISTRY_REGISTER, null, null);

            String registryId = registry.getRegistryId();
            if (registryId == null || registryId.isEmpty())
                return rejectOperation(LogStatus.ERROR, "Variable [registry id] is null or empty.", RegistryOperationKind.REGISTRY_REGISTER, null, null);

            // foreign SPI sample taken before the monitor: isRoot() is
            // contractually stable for the registry lifetime, so the
            // pre-lock read is authoritative for the locked checks below
            // and for the operation-event detail after the release
            boolean registryIsRoot = registry.isRoot();

            DeferredResult<Boolean> result = new DeferredResult<>();

            synchronized (this.REGISTRIES_LOCK) {
                applyRegisterRegistry(registry, registryId, registryIsRoot, result);
            }

            return toOperationResult(result, RegistryOperationKind.REGISTRY_REGISTER, registryId, registryIsRoot ? "root-registry" : null);
        }
        catch (Exception e) {
            return failOperation(LogStatus.EXCEPTION, "Exception while registering a registry.", e, RegistryOperationKind.REGISTRY_REGISTER, null, null);
        }
    }

    @Override
    public ProcessingResult<Boolean> unregisterRegistry(
        String registryId
    ) {
        try {
            if (registryId == null || registryId.isEmpty())
                return rejectOperation(LogStatus.ERROR, "Variable [registry id] is null or empty.", RegistryOperationKind.REGISTRY_UNREGISTER, registryId, null);

            DeferredResult<Boolean> result = new DeferredResult<>();

            // two-phase unregistration: the handle and the bootstrap phase
            // are captured under a brief REGISTRIES_LOCK hold; EXACT
            // RegistryModule instances keep the fully atomic path inside
            // the monitor (the base implementation's SPI reads and the
            // UNLOCKED-consume are covered by the manager -> registry
            // ordering), while foreign LxRegistryInt handles AND
            // RegistryModule SUBCLASSES — whose overridden SPI methods
            // are foreign code — are evaluated AFTER the release and the
            // removal is re-verified by identity in a second hold
            LxRegistryInt foreignRegistry = null;
            Long foreignGeneration = null;

            synchronized (this.REGISTRIES_LOCK) {
                LxRegistryInt registry = this.REGISTRIES.get(registryId);

                if (registry == null) {
                    result.reject(LogStatus.ERROR, "The registry [" + registryId + "] is unknown.");
                }
                else if (registry.getClass() == RegistryModule.class) {
                    applyUnregisterRegistryModule(registryId, (RegistryModule) registry, result);
                }
                else {
                    // handle AND registration generation captured in the
                    // same hold: the generation lets the second hold
                    // detect a remove+re-register of the SAME instance
                    // (ABA) that identity equality cannot distinguish
                    foreignRegistry = registry;
                    foreignGeneration = this.REGISTRY_GENERATIONS.get(registryId);
                }
            }

            if (foreignRegistry != null) {
                // foreign SPI outside the monitor: isRoot() is
                // contractually stable for the registry lifetime;
                // getLockState() is sampled once whenever the root flag is
                // set because the COMPLETED gate is re-evaluated under the
                // second hold and the phase may have advanced meanwhile —
                // for foreign implementations the UNLOCKED check and the
                // removal are therefore NOT atomic (the acknowledged
                // residual window; only an exact RegistryModule keeps
                // the atomic lockIfUnlocked path above)
                boolean foreignIsRoot = foreignRegistry.isRoot();
                RegistryLockState foreignLockState = null;
                if (foreignIsRoot)
                    foreignLockState = foreignRegistry.getLockState();

                synchronized (this.REGISTRIES_LOCK) {
                    applyUnregisterRegistryForeign(registryId, foreignRegistry, foreignGeneration, foreignIsRoot, foreignLockState, result);
                }
            }

            return toOperationResult(result, RegistryOperationKind.REGISTRY_UNREGISTER, registryId, null);
        }
        catch (Exception e) {
            return failOperation(LogStatus.EXCEPTION, "Exception while unregistering registry [" + registryId + "].", e, RegistryOperationKind.REGISTRY_UNREGISTER, registryId, null);
        }
    }

    @Override
    public LxRegistryInt getRegistry(
        String registryId
    ) {
        try {
            if (registryId == null)
                return null;

            synchronized (this.REGISTRIES_LOCK) {
                return this.REGISTRIES.get(registryId);
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while fetching registry [" + registryId + "].", e);
            return null;
        }
    }

    @Override
    public ProcessingResult<LxRegistryInt> requireRegistry(
        String registryId
    ) {
        try {
            if (registryId == null || registryId.isEmpty())
                return ProcessingResult.error(LogStatus.ERROR, "Cannot require registry because variable [registry id] is null or empty.");

            LxRegistryInt registry;
            synchronized (this.REGISTRIES_LOCK) {
                registry = this.REGISTRIES.get(registryId);
            }

            if (registry == null)
                return ProcessingResult.error(LogStatus.ERROR, "The required registry [" + registryId + "] is not registered.");

            return ProcessingResult.success(LogStatus.INFO, "The required registry [" + registryId + "] was retrieved.", registry);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while requiring registry [" + registryId + "].", e);
        }
    }

    @Override
    public Set<String> getRegistryIds() {
        try {
            synchronized (this.REGISTRIES_LOCK) {
                return new LinkedHashSet<>(this.REGISTRIES.keySet());
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while listing registry ids.", e);
            return new LinkedHashSet<>();
        }
    }

    @Override
    public LxRegistryInt getRootRegistry() {
        try {
            // the cached root identity is authoritative: the root flag is
            // contractually stable and every registration funnels through
            // applyRegisterRegistry, so no foreign isRoot() scan is needed
            synchronized (this.REGISTRIES_LOCK) {
                return this.ROOT_REGISTRY;
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while fetching the root registry.", e);
            return null;
        }
    }

    // BOOTSTRAP PHASE
    // the phase transitions IN_PROGRESS -> COMPLETED exactly once, and
    // COMPLETED -> TERMINATED exactly once via terminateRegistryManagement
    // (lifecycle-hardening a-04); completeBootstrap is permitted ONLY
    // while IN_PROGRESS — a TERMINATED (or otherwise non-IN_PROGRESS)
    // phase is rejected with a WARNING ProcessingResult. The
    // root-registry LOCK transition that the
    // spec ties to bootstrap completion is owned by ur-04 and lives in
    // RegistryBootstrapModule.completeBootstrap — this step only tracks
    // the phase marker
    @Override
    public RegistryBootstrapPhase getBootstrapPhase() {
        try {
            synchronized (this.REGISTRIES_LOCK) {
                return this.BOOTSTRAP_PHASE;
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while reading the bootstrap phase.", e);
            return RegistryBootstrapPhase.COMPLETED;
        }
    }

    @Override
    public ProcessingResult<RegistryBootstrapPhase> completeBootstrap() {
        try {
            DeferredResult<RegistryBootstrapPhase> result = new DeferredResult<>();

            synchronized (this.REGISTRIES_LOCK) {
                // lifecycle-hardening a-04: the transition is permitted
                // ONLY from IN_PROGRESS — anything-not-COMPLETED used to
                // flip to COMPLETED, which would have wrongly allowed
                // TERMINATED -> COMPLETED once the enum grew
                if (this.BOOTSTRAP_PHASE != RegistryBootstrapPhase.IN_PROGRESS) {
                    result.reject(LogStatus.WARNING, "The bootstrap phase cannot be completed because it is already " + this.BOOTSTRAP_PHASE + ".");
                }
                else {
                    this.BOOTSTRAP_PHASE = RegistryBootstrapPhase.COMPLETED;
                    result.complete(true, LogStatus.CORE, "The bootstrap phase was completed.", this.BOOTSTRAP_PHASE);
                }
            }

            return toOperationResult(result, RegistryOperationKind.BOOTSTRAP_COMPLETE, null, null);
        }
        catch (Exception e) {
            return failOperation(LogStatus.EXCEPTION, "Exception while completing the bootstrap phase.", e, RegistryOperationKind.BOOTSTRAP_COMPLETE, null, null);
        }
    }

    // ROOT PROTECTION MODE (RGP-2, section 03 D1/D2)
    // the mode is selected exactly once while BOOTSTRAP_PHASE is
    // IN_PROGRESS and latched into PROTECTION_MODE; same-mode re-selection
    // is idempotent so a failed completeBootstrap() retry is not rejected,
    // a different mode is WARNING-rejected ("mode fixed after selection")
    // and any selection after COMPLETED is rejected ("no runtime
    // re-selection"). selectProtectionMode exists ONLY on the concrete
    // class — it is deliberately not part of LxRegistryManagerInt, so the
    // composition root selects the mode through an explicit implementation
    // cast (same trust model as the fixed-root store bypass). getProtectionMode is a
    // read contract on the interface; isRootTokenIssuancePermitted is the
    // impl-only issuance-policy query consumed by the token layer
    public ProcessingResult<RootProtectionMode> selectProtectionMode(
        RootProtectionMode mode
    ) {
        try {
            if (mode == null)
                return rejectOperation(LogStatus.ERROR, "Cannot select the root protection mode because variable [mode] is null.", RegistryOperationKind.PROTECTION_MODE_SELECTED, null, null);

            DeferredResult<RootProtectionMode> result = new DeferredResult<>();

            synchronized (this.REGISTRIES_LOCK) {
                applySelectProtectionMode(mode, result);
            }

            return toOperationResult(result, RegistryOperationKind.PROTECTION_MODE_SELECTED, null, mode.name());
        }
        catch (Exception e) {
            return failOperation(LogStatus.EXCEPTION, "Exception while selecting the root protection mode [" + mode + "].", e, RegistryOperationKind.PROTECTION_MODE_SELECTED, null, null);
        }
    }

    @Override
    public RootProtectionMode getProtectionMode() {
        try {
            return this.PROTECTION_MODE;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while reading the root protection mode.", e);
            return null;
        }
    }

    // impl-only — consumed by the token layer (ASSUMPTION-B3): issuance is
    // permitted for the whole bootstrap window in both modes, and after
    // COMPLETED only under DYNAMIC_ACCESS; PROTECTION_MODE == null can only
    // occur while IN_PROGRESS, so the first clause covers it
    public boolean isRootTokenIssuancePermitted() {
        try {
            RegistryBootstrapPhase phase;
            synchronized (this.REGISTRIES_LOCK) {
                phase = this.BOOTSTRAP_PHASE;
            }

            if (phase == RegistryBootstrapPhase.IN_PROGRESS)
                return true;

            // lifecycle-hardening a-04: TERMINATED is denied
            // unconditionally — "token AND phase both required", and the
            // terminal phase removes the phase half even under
            // DYNAMIC_ACCESS; the clause structure already yields false
            // for TERMINATED (it is neither IN_PROGRESS nor
            // COMPLETED+ DYNAMIC_ACCESS), pinned here explicitly so a
            // future phase reorder cannot silently reopen issuance
            if (phase == RegistryBootstrapPhase.TERMINATED)
                return false;

            return phase == RegistryBootstrapPhase.COMPLETED
                && this.PROTECTION_MODE == RootProtectionMode.DYNAMIC_ACCESS;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while checking the root token issuance permission.", e);
            return false;
        }
    }

    // TERMINAL REGISTRY-MANAGEMENT FREEZE (lifecycle-hardening a-04)
    // impl-only — deliberately NOT on LxRegistryManagerInt (an interface
    // addition would break foreign implementers; BC break avoided), same
    // cast trust model as selectProtectionMode. a-05 owns the CALL SITE
    // inside ShutdownControllerModule slot-3; this step delivers only
    // the seam. Two phases:
    //   phase 1 under REGISTRIES_LOCK latches BOOTSTRAP_PHASE =
    //   TERMINATED (idempotent — an already-TERMINATED manager succeeds
    //   with WARNING) and snapshots the registry entries in the SAME
    //   hold, so the phase sample and the frozen registry set are
    //   atomic: every register/unregister path evaluates
    //   BOOTSTRAP_PHASE inside REGISTRIES_LOCK, hence no new registry
    //   can appear after the latch (no TOCTOU);
    //   phase 2 OUTSIDE the lock sweeps the snapshot: every EXACT
    //   RegistryModule (getClass() == RegistryModule.class — subclasses
    //   are foreign code) gets terminateMutations(), which acquires the
    //   registry's leaf MUTATION_LOCK — safe outside REGISTRIES_LOCK and
    //   consistent with the documented manager -> registry ordering.
    //   Foreign LxRegistryInt handles cannot be entry-frozen (no
    //   internal hook) and are counted as skipped; their
    //   register/unregister is still denied at TERMINATED — the
    //   documented residual bound of the trusted-JVM model.
    //   Individual freeze failures are collected, never fatal: the
    //   TERMINATED flag is already latched so no NEW registration can
    //   appear, and shutdown must not block on a per-registry freeze —
    //   failures surface in the result detail at WARNING.
    // ONE RegistryOperationEvent (MANAGEMENT_TERMINATED) is emitted
    // after the sweep; its detail carries "N registries frozen,
    // M foreign skipped" plus any freeze failures
    public ProcessingResult<Boolean> terminateRegistryManagement() {
        try {
            List<Map.Entry<String, LxRegistryInt>> snapshot = new ArrayList<>();
            boolean wasAlreadyTerminated = false;

            synchronized (this.REGISTRIES_LOCK) {
                wasAlreadyTerminated = this.BOOTSTRAP_PHASE == RegistryBootstrapPhase.TERMINATED;
                if (!wasAlreadyTerminated)
                    this.BOOTSTRAP_PHASE = RegistryBootstrapPhase.TERMINATED;

                snapshot.addAll(this.REGISTRIES.entrySet());
            }

            // phase 2 — outside REGISTRIES_LOCK (see method comment)
            int frozenCount = 0;
            int foreignSkippedCount = 0;
            List<String> freezeFailures = new ArrayList<>();

            for (Map.Entry<String, LxRegistryInt> registryEntry : snapshot) {
                LxRegistryInt registry = registryEntry.getValue();

                if (registry.getClass() != RegistryModule.class) {
                    foreignSkippedCount++;
                    continue;
                }

                ProcessingResult<Boolean> freezeResult = ((RegistryModule) registry).terminateMutations();
                if (freezeResult != null && Boolean.TRUE.equals(freezeResult.getSuccess())) {
                    frozenCount++;
                }
                else {
                    freezeFailures.add(registryEntry.getKey()
                        + (freezeResult != null && freezeResult.getMessage() != null ? ": " + freezeResult.getMessage() : ""));
                }
            }

            String detail = frozenCount + " registries frozen, " + foreignSkippedCount + " foreign skipped"
                + (freezeFailures.isEmpty() ? "" : ", " + freezeFailures.size() + " freeze failure(s): " + String.join("; ", freezeFailures));

            DeferredResult<Boolean> result = new DeferredResult<>();

            if (freezeFailures.isEmpty()) {
                result.complete(
                    true,
                    wasAlreadyTerminated ? LogStatus.WARNING : LogStatus.INFO,
                    wasAlreadyTerminated
                        ? "Registry management was already TERMINATED; " + detail + "."
                        : "Registry management was terminated; " + detail + ".",
                    Boolean.TRUE
                );
            }
            else {
                // per-registry freeze failures are reported but never
                // fatal — the latched TERMINATED flag already denies
                // every NEW registry-set mutation
                result.complete(
                    true,
                    LogStatus.WARNING,
                    "Registry management was terminated with " + freezeFailures.size() + " freeze failure(s); " + detail + ".",
                    Boolean.TRUE
                );
            }

            return toOperationResult(result, RegistryOperationKind.MANAGEMENT_TERMINATED, null, detail);
        }
        catch (Exception e) {
            return failOperation(LogStatus.EXCEPTION, "Exception while terminating registry management.", e, RegistryOperationKind.MANAGEMENT_TERMINATED, null, null);
        }
    }

    // UNLOCK PRIVILEGE (ur-04, D-UR-2 -> sec-03, D-SEC-8)
    // the specialized unlock-token mint is REMOVED: issuance moved to the
    // universal token infrastructure — LxTokenManagerInt.issueToken under
    // the registered "registry-unlock" token type
    // (RegistryUnlockTokenTypeModule), reachable through
    // ModuleManager.getTokenManager() and the composition root
    // (RegistryBootstrapModule.issueRootUnlockToken). No parallel token
    // system remains

    // BOOTSTRAP WIRING
    // convenience factory covering the "root registry self-registration"
    // deliverable of ur-02: builds a manager, installs a fresh root
    // RegistryModule while the phase is still IN_PROGRESS and returns the
    // wired manager; ur-03 replaces this ad-hoc wiring with the real
    // CoreStarter bootstrap boundary. rgp-4b (review-sec-03 O-1): the
    // factory-built root carries RootRegistrySecurityPolicyModule, so
    // every privileged operation is token-validated through
    // LxTokenManagerInt.validateToken while the unprivileged LOCK
    // transition stays open — callers needing a different policy build
    // the RegistryModule directly and register it themselves
    public static ProcessingResult<RegistryManagerModule> createWithRootRegistry(
        String rootRegistryId
    ) {
        try {
            if (rootRegistryId == null || rootRegistryId.isEmpty())
                return ProcessingResult.error(LogStatus.ERROR, "Variable [root registry id] is null or empty.");

            RegistryManagerModule manager = new RegistryManagerModule();
            RegistryModule rootRegistry = new RegistryModule(rootRegistryId, true, new RootRegistrySecurityPolicyModule());

            ProcessingResult<Boolean> registrationResult = manager.registerRegistry(rootRegistry);
            if (!registrationResult.getSuccess())
                return ProcessingResult.error(registrationResult.getLogStatus(), "Cannot create the registry manager because the root registry [" + rootRegistryId + "] was not registered: " + registrationResult.getMessage());

            return ProcessingResult.success(LogStatus.INFO, "The registry manager was created with root registry [" + rootRegistryId + "].", manager);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while creating the registry manager with root registry [" + rootRegistryId + "].", e);
        }
    }

    // INTERNAL — lock-guarded mutation bodies; they only fill the deferred
    // outcome and never construct a ProcessingResult inside REGISTRIES_LOCK
    private void applyRegisterRegistry(
        LxRegistryInt registry,
        String registryId,
        boolean registryIsRoot,
        DeferredResult<Boolean> result
    ) {
        // lifecycle-hardening a-04: TERMINATED denies EVERY registry-set
        // mutation — checked before the reserved-id rule so the denial
        // reason is lifecycle, not identity; the phase is read inside
        // this same REGISTRIES_LOCK hold so there is no TOCTOU window
        // between "phase permits" and "registry stored"
        if (this.BOOTSTRAP_PHASE == RegistryBootstrapPhase.TERMINATED) {
            result.reject(LogStatus.WARNING, "Registry management is terminated; the registry [" + registryId + "] cannot be registered.", "registry-management-terminated");
            return;
        }

        // reserved-id invariant (audit F27/F40): checked before every
        // other rule so the violation is always reported as SECURITY,
        // in both bootstrap phases; the root flag was sampled before the
        // monitor and is contractually stable, so no foreign isRoot()
        // call runs inside REGISTRIES_LOCK
        if (LxRegistryManagerInt.ROOT_REGISTRY_ID.equals(registryId) && !registryIsRoot) {
            result.reject(LogStatus.SECURITY, "The registry [" + registryId + "] uses the reserved root registry id and requires the root flag.");
            return;
        }

        if (this.REGISTRIES.containsKey(registryId)) {
            result.reject(LogStatus.WARNING, "The registry [" + registryId + "] is already registered.");
            return;
        }

        if (registryIsRoot) {
            if (this.BOOTSTRAP_PHASE == RegistryBootstrapPhase.COMPLETED) {
                result.reject(LogStatus.WARNING, "The registry [" + registryId + "] is root-flagged; root registry registration is closed after bootstrap COMPLETED.");
                return;
            }

            // single-root rule against the cached identity: at most one
            // root may ever exist, and ROOT_REGISTRY_ID was captured at
            // the existing root's registration so no foreign
            // getRegistryId() call is needed for the message
            if (this.ROOT_REGISTRY != null) {
                result.reject(LogStatus.WARNING, "The registry [" + registryId + "] is root-flagged; a root registry [" + this.ROOT_REGISTRY_ID + "] is already registered.");
                return;
            }
        }

        this.REGISTRIES.put(registryId, registry);
        this.REGISTRY_GENERATIONS.put(registryId, ++this.NEXT_REGISTRY_GENERATION);

        if (registryIsRoot) {
            this.ROOT_REGISTRY = registry;
            this.ROOT_REGISTRY_ID = registryId;
        }

        result.complete(true, LogStatus.INFO, "The registry [" + registryId + "] was registered.", Boolean.TRUE);
    }

    // EXACT RegistryModule unregister body, executed inside
    // REGISTRIES_LOCK: the dispatch guarantees registry.getClass() ==
    // RegistryModule.class, so every call below resolves to the base
    // implementation (subclass overrides would be foreign code and take
    // the two-phase path instead); the documented manager -> registry
    // ordering (MUTATION_LOCK is a leaf) then applies and no foreign SPI
    // runs under the monitor
    private void applyUnregisterRegistryModule(
        String registryId,
        RegistryModule registry,
        DeferredResult<Boolean> result
    ) {
        // lifecycle-hardening a-04: TERMINATED denies the unregister
        // before any root/lock evaluation — inside this same
        // REGISTRIES_LOCK hold, so the phase sample and the (denied)
        // mutation decision are atomic
        if (this.BOOTSTRAP_PHASE == RegistryBootstrapPhase.TERMINATED) {
            result.reject(LogStatus.WARNING, "Registry management is terminated; the registry [" + registryId + "] cannot be unregistered.", "registry-management-terminated");
            return;
        }

        // root unregister after bootstrap is a root-registry mutation: it
        // is rejected unless the root registry's own lock state is
        // UNLOCKED; during IN_PROGRESS the initial availability window
        // allows it. ur-04 TOCTOU fix: for RegistryModule instances the
        // UNLOCKED check and the LOCK consume are ONE atomic step
        // (lockIfUnlocked under the registry's MUTATION_LOCK), so a
        // concurrent requestLock cannot land between check and removal —
        // and the removed root is left LOCKED so stale references cannot
        // keep mutating it
        if (registry.isRoot() && this.BOOTSTRAP_PHASE == RegistryBootstrapPhase.COMPLETED) {
            if (!registry.lockIfUnlocked()) {
                result.reject(LogStatus.WARNING, "The root registry [" + registryId + "] is LOCKED; it cannot be unregistered after bootstrap COMPLETED.");
                return;
            }
        }

        this.REGISTRIES.remove(registryId);
        this.REGISTRY_GENERATIONS.remove(registryId);
        clearRegisteredRoot(registryId);

        result.complete(true, LogStatus.INFO, "The registry [" + registryId + "] was unregistered.", Boolean.TRUE);
    }

    // foreign LxRegistryInt unregister body, executed inside the SECOND
    // REGISTRIES_LOCK hold after the handle's isRoot()/getLockState()
    // reads already ran outside the monitor; it performs map bookkeeping
    // only and never invokes foreign SPI. The identity AND generation
    // re-verification close the check-then-act window opened by
    // evaluating the foreign reads between the two holds — including the
    // ABA case where the same instance was removed and re-registered
    // under the same id while the foreign reads were in flight
    private void applyUnregisterRegistryForeign(
        String registryId,
        LxRegistryInt registry,
        Long expectedGeneration,
        boolean isRoot,
        RegistryLockState lockState,
        DeferredResult<Boolean> result
    ) {
        // lifecycle-hardening a-04: TERMINATED denies the unregister
        // before the generation re-verification and root/lock
        // evaluation — inside this second REGISTRIES_LOCK hold; the
        // phase is latched with no outgoing transitions, so a TERMINATED
        // observed here can never have been non-TERMINATED at capture
        if (this.BOOTSTRAP_PHASE == RegistryBootstrapPhase.TERMINATED) {
            result.reject(LogStatus.WARNING, "Registry management is terminated; the registry [" + registryId + "] cannot be unregistered.", "registry-management-terminated");
            return;
        }

        LxRegistryInt current = this.REGISTRIES.get(registryId);

        if (current == null) {
            result.reject(LogStatus.ERROR, "The registry [" + registryId + "] is unknown.");
            return;
        }

        if (current != registry
            || expectedGeneration == null
            || !expectedGeneration.equals(this.REGISTRY_GENERATIONS.get(registryId))) {
            result.reject(LogStatus.WARNING, "The registry [" + registryId + "] changed while its unregistration was evaluated.");
            return;
        }

        // same root-unregister gate as the RegistryModule path, evaluated
        // against the CURRENT bootstrap phase; for foreign implementations
        // the UNLOCKED sample is not atomic with the removal — the
        // residual TOCTOU window acknowledged for non-RegistryModule
        // registries (their own lock transitions never synchronized on
        // REGISTRIES_LOCK anyway)
        if (isRoot
            && this.BOOTSTRAP_PHASE == RegistryBootstrapPhase.COMPLETED
            && lockState != RegistryLockState.UNLOCKED) {
            result.reject(LogStatus.WARNING, "The root registry [" + registryId + "] is LOCKED; it cannot be unregistered after bootstrap COMPLETED.");
            return;
        }

        this.REGISTRIES.remove(registryId);
        this.REGISTRY_GENERATIONS.remove(registryId);
        clearRegisteredRoot(registryId);

        result.complete(true, LogStatus.INFO, "The registry [" + registryId + "] was unregistered.", Boolean.TRUE);
    }

    // REGISTRIES_LOCK-guarded: drops the cached root identity when the
    // unregistered id carried it; ROOT_REGISTRY_ID mirrors the map key so
    // the comparison needs no foreign getRegistryId() call
    private void clearRegisteredRoot(
        String registryId
    ) {
        if (registryId.equals(this.ROOT_REGISTRY_ID)) {
            this.ROOT_REGISTRY = null;
            this.ROOT_REGISTRY_ID = null;
        }
    }

    // lock-guarded protection-mode selection body; only fills the deferred
    // outcome and never constructs a ProcessingResult inside
    // REGISTRIES_LOCK (T-0002)
    private void applySelectProtectionMode(
        RootProtectionMode mode,
        DeferredResult<RootProtectionMode> result
    ) {
        // lifecycle-hardening a-04: mode selection is permitted ONLY
        // while IN_PROGRESS — the old COMPLETED-only rejection would
        // have let a TERMINATED manager re-latch or keep its mode
        // selectable; TERMINATED (and any future non-IN_PROGRESS phase)
        // is rejected here
        if (this.BOOTSTRAP_PHASE != RegistryBootstrapPhase.IN_PROGRESS) {
            result.reject(LogStatus.WARNING, "The root protection mode cannot be selected because the bootstrap phase is " + this.BOOTSTRAP_PHASE + ".");
            return;
        }

        if (this.PROTECTION_MODE != null) {
            if (this.PROTECTION_MODE == mode) {
                result.complete(true, LogStatus.INFO, "The root protection mode [" + mode + "] was already selected.", this.PROTECTION_MODE);
                return;
            }

            result.reject(LogStatus.WARNING, "The root protection mode [" + this.PROTECTION_MODE + "] is already selected; re-selection with a different mode is rejected.");
            return;
        }

        this.PROTECTION_MODE = mode;

        result.complete(true, LogStatus.INFO, "The root protection mode [" + mode + "] was selected.", this.PROTECTION_MODE);
    }

    // ur-13: every registry-of-registries mutation outcome is emitted as
    // ONE structured RegistryOperationEvent through the log event pipeline;
    // these helpers run strictly AFTER REGISTRIES_LOCK release
    // (DeferredResult pattern) or on pre-lock rejection paths holding no
    // monitor, preserving T-0002. The manager itself has no registry id —
    // the affected registry id travels as the event entry id
    private <T> ProcessingResult<T> toOperationResult(
        DeferredResult<T> result,
        RegistryOperationKind operation,
        String entryId,
        String detail
    ) {
        return RegistryOperationEventEmitter.emit(
            result.success,
            result.logStatus,
            result.message,
            result.data,
            null,
            new RegistryOperationEvent(
                null,
                operation,
                entryId,
                null,
                null,
                null,
                result.detail != null ? result.detail : detail,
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
        String detail
    ) {
        return RegistryOperationEventEmitter.emit(
            false,
            logStatus,
            message,
            null,
            null,
            new RegistryOperationEvent(
                null,
                operation,
                entryId,
                null,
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
        String detail
    ) {
        return RegistryOperationEventEmitter.emit(
            false,
            logStatus,
            message,
            null,
            cause,
            new RegistryOperationEvent(
                null,
                operation,
                entryId,
                null,
                null,
                null,
                detail,
                false,
                logStatus
            )
        );
    }

    // INTERNAL TYPES
    // deferred outcome carrier: critical sections fill it under
    // REGISTRIES_LOCK and the ProcessingResult is built only after the
    // monitor is released
    private static final class DeferredResult<T> {

        private boolean success;
        private LogStatus logStatus;
        private String message;
        private T data;
        // lifecycle-hardening a-04: optional per-outcome audit detail
        // (e.g. "registry-management-terminated") set by reject(...) so a
        // single call site can report different denial reasons; null
        // falls back to the caller-supplied detail in toOperationResult
        private String detail;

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
            this.detail = null;
        }

        public void reject(
            LogStatus logStatus,
            String message
        ) {
            complete(false, logStatus, message, null);
        }

        public void reject(
            LogStatus logStatus,
            String message,
            String detail
        ) {
            complete(false, logStatus, message, null);
            this.detail = detail;
        }

    }
}
