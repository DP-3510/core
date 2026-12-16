package io.github.dp3510.core.registry;
// java
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
// mvn
// own
import io.github.dp3510.core.interfaces.registry.LxRegistryEntryInt;
import io.github.dp3510.core.interfaces.registry.LxRegistryInt;
import io.github.dp3510.core.interfaces.registry.RegistryEntryState;
import io.github.dp3510.core.interfaces.registry.RegistryLockState;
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
// no-arg requestUnlock() is always rejected — UNLOCK requires a
// RegistryUnlockToken bound to this registry id, minted only through
// RegistryManagerModule.issueUnlockToken and handed out by the
// composition root (RegistryBootstrapModule.issueRootUnlockToken).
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
public class RegistryModule implements LxRegistryInt {

    // VARIABLES
    private final String REGISTRY_ID;
    private final boolean ROOT;

    private final Object MUTATION_LOCK;

    private RegistryLockState LOCK_STATE;
    private final LinkedHashMap<String, RegistryEntryModule> ENTRIES;
    private final LinkedHashMap<Class<?>, String> TYPED_INDEX;
    private final LinkedHashMap<String, String> KEYED_INDEX;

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
        this.REGISTRY_ID = registryId != null && !registryId.isEmpty() ? registryId : "not-set";
        this.ROOT = root;

        this.MUTATION_LOCK = new Object();
        this.LOCK_STATE = initialLockState != null ? initialLockState : RegistryLockState.UNLOCKED;

        this.ENTRIES = new LinkedHashMap<>();
        this.TYPED_INDEX = new LinkedHashMap<>();
        this.KEYED_INDEX = new LinkedHashMap<>();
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

    // LOCK STATE & TRANSITIONS
    // transitions are atomic under MUTATION_LOCK and idempotent: requesting
    // the already-active state succeeds and reports the current state.
    // D-UR-2 privilege rule: on a ROOT registry the contract no-arg
    // requestUnlock() is ALWAYS rejected — root UNLOCK requires the
    // RegistryUnlockToken overload below; requestLock() stays unprivileged
    // because locking only ever restricts mutations. Root transitions are
    // security events and report LogStatus.WARNING instead of INFO
    @Override
    public ProcessingResult<RegistryLockState> requestUnlock() {
        try {
            if (this.ROOT)
                return rejectOperation(LogStatus.WARNING, "The root registry [" + this.REGISTRY_ID + "] requires a RegistryUnlockToken to be UNLOCKED.", RegistryOperationKind.REQUEST_UNLOCK, null, null, "root-unlock-requires-token");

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
    // must be non-null and bound to THIS registry id; a token minted for
    // another registry is rejected. Non-root registries accept a null
    // token (equivalent to the no-arg transition) but still reject a
    // foreign-bound token
    public ProcessingResult<RegistryLockState> requestUnlock(
        RegistryUnlockToken unlockToken
    ) {
        try {
            if (!isUnlockTokenApplicable(unlockToken))
                return rejectOperation(LogStatus.WARNING, "The registry [" + this.REGISTRY_ID + "] rejected UNLOCK because the RegistryUnlockToken is missing or bound to another registry.", RegistryOperationKind.REQUEST_UNLOCK, null, null, "unlock-token-rejected");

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
        try {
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
    // ROOT registry requires a RegistryUnlockToken bound to its id
    public ProcessingResult<Boolean> mutateUnlocked(
        RegistryUnlockToken unlockToken,
        RegistryMutationBatch mutations
    ) {
        try {
            if (mutations == null || mutations.getMutations().isEmpty())
                return rejectOperation(LogStatus.ERROR, "Cannot mutate registry [" + this.REGISTRY_ID + "] because the mutation batch is null or empty.", RegistryOperationKind.MUTATION_BATCH, null, null, "empty-or-null-batch");

            DeferredResult<Boolean> result = new DeferredResult<>();

            synchronized (this.MUTATION_LOCK) {
                applyUnlockedBatch(unlockToken, mutations, result);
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
        try {
            if (!validateTypedMutationArgs(type, entry))
                return rejectOperation(LogStatus.ERROR, "Wrong input args.", RegistryOperationKind.TYPED_REGISTER, typedEntryName(type), owner, null);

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
        try {
            if (!validateTypedMutationArgs(type, entry))
                return rejectOperation(LogStatus.ERROR, "Wrong input args.", RegistryOperationKind.TYPED_REPLACE, typedEntryName(type), owner, null);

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
        try {
            if (type == null)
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
        try {
            if (type == null)
                return rejectOperation(LogStatus.ERROR, "Variable [entry type] is null.", RegistryOperationKind.TYPED_REMOVE, null, null, null);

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
        try {
            if (type == null)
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
        try {
            if (type == null)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot require typed entry because variable [entry type] is null.");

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
        try {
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
        try {
            if (!validateKeyedMutationArgs(key, entry))
                return rejectOperation(LogStatus.ERROR, "Wrong input args.", RegistryOperationKind.KEYED_REGISTER, key, owner, null);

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
        try {
            if (!validateKeyedMutationArgs(key, entry))
                return rejectOperation(LogStatus.ERROR, "Wrong input args.", RegistryOperationKind.KEYED_REPLACE, key, owner, null);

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
        try {
            if (key == null)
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
        try {
            if (key == null || type == null)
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
        try {
            if (key == null || key.isEmpty())
                return rejectOperation(LogStatus.ERROR, "Variable [entry key] is null or empty.", RegistryOperationKind.KEYED_REMOVE, key, null, null);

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
        try {
            if (key == null)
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
        try {
            if (key == null || key.isEmpty())
                return ProcessingResult.error(LogStatus.ERROR, "Cannot require keyed entry because variable [entry key] is null or empty.");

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
        try {
            if (key == null || key.isEmpty())
                return ProcessingResult.error(LogStatus.ERROR, "Cannot require keyed entry because variable [entry key] is null or empty.");

            if (type == null)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot require keyed entry [" + key + "] because variable [entry type] is null.");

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
        try {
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
        try {
            if (type == null)
                return ProcessingResult.error(LogStatus.ERROR, "Variable [entry type] is null.");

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
        try {
            if (key == null || key.isEmpty())
                return ProcessingResult.error(LogStatus.ERROR, "Variable [entry key] is null or empty.");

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
        try {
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
        try {
            if (mutations == null || mutations.getMutations().isEmpty())
                return;

            DeferredResult<Boolean> result = new DeferredResult<>();

            synchronized (this.MUTATION_LOCK) {
                applyUnlockedBatch(null, mutations, result);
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
    // call this; it mirrors the ModuleManagerModule.resetForTests discipline
    public void clearForTests() {
        try {
            synchronized (this.MUTATION_LOCK) {
                this.ENTRIES.clear();
                this.TYPED_INDEX.clear();
                this.KEYED_INDEX.clear();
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
    // requires a token bound to this registry id; a foreign-bound token is
    // rejected for any registry. Op argument validation is pure (no
    // logging) because this runs inside MUTATION_LOCK — T-0002 forbids
    // ProcessingResult here
    private void applyUnlockedBatch(
        RegistryUnlockToken unlockToken,
        RegistryMutationBatch mutations,
        DeferredResult<Boolean> result
    ) {
        if (this.ROOT && !isUnlockTokenApplicable(unlockToken)) {
            result.reject(LogStatus.WARNING, "The root registry [" + this.REGISTRY_ID + "] rejected the mutation batch because the RegistryUnlockToken is missing or bound to another registry.");
            return;
        }

        if (!this.ROOT && unlockToken != null && !this.REGISTRY_ID.equals(unlockToken.getRegistryId())) {
            result.reject(LogStatus.WARNING, "The registry [" + this.REGISTRY_ID + "] rejected the mutation batch because the RegistryUnlockToken is bound to another registry.");
            return;
        }

        RegistryLockState priorState = this.LOCK_STATE;

        // all-or-nothing snapshots: LinkedHashMap copy preserves order and
        // is cheap relative to the batch it protects
        LinkedHashMap<String, RegistryEntryModule> entriesSnapshot = new LinkedHashMap<>(this.ENTRIES);
        LinkedHashMap<Class<?>, String> typedIndexSnapshot = new LinkedHashMap<>(this.TYPED_INDEX);
        LinkedHashMap<String, String> keyedIndexSnapshot = new LinkedHashMap<>(this.KEYED_INDEX);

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

    // token applicability: ROOT always requires a non-null token bound to
    // this registry id; non-root accepts null (unprivileged transition) but
    // rejects a token bound to a different registry
    private boolean isUnlockTokenApplicable(
        RegistryUnlockToken unlockToken
    ) {
        try {
            if (this.ROOT)
                return unlockToken != null && this.REGISTRY_ID.equals(unlockToken.getRegistryId());

            return unlockToken == null || this.REGISTRY_ID.equals(unlockToken.getRegistryId());
        }
        catch (Exception e) {
            return false;
        }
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
        if (existing != null)
            this.ENTRIES.remove(entryId);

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

        if (existing != null && existing.getState() != RegistryEntryState.ACTIVE)
            this.ENTRIES.remove(entryId);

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

        // tombstone: the ACTIVE entry is replaced by a REMOVED snapshot so
        // getEntry/getEntries keep the metadata trail while every read path
        // (indexes + state check) already treats it as gone; RAM note —
        // tombstones (and the entry payload they retain) accumulate for the
        // registry lifetime with no eviction yet; a bounded tombstone policy
        // is a ur-04+ concern if profiling shows it matters
        RegistryEntryModule tombstone = new RegistryEntryModule(
            registryEntry.getEntryId(),
            registryEntry.getRegistryId(),
            registryEntry.getType(),
            registryEntry.getKey(),
            registryEntry.getEntry(),
            registryEntry.getOwner(),
            registryEntry.getRegisteredAtMicros(),
            RegistryEntryState.REMOVED
        );

        this.ENTRIES.put(indexedEntryId, tombstone);

        result.complete(true, LogStatus.INFO, "The typed entry [" + type.getName() + "] was removed from registry [" + this.REGISTRY_ID + "].", Boolean.TRUE);
    }

    private void applyKeyedRegister(
        String owner,
        String key,
        Object entry,
        DeferredResult<Boolean> result
    ) {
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
        if (existing != null)
            this.ENTRIES.remove(entryId);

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
        if (this.LOCK_STATE == RegistryLockState.LOCKED) {
            result.reject(LogStatus.WARNING, "The registry [" + this.REGISTRY_ID + "] is LOCKED; the keyed entry [" + key + "] cannot be replaced.");
            return;
        }

        // contract upsert semantics — see applyTypedReplace
        String entryId = keyedEntryId(key);
        RegistryEntryModule existing = this.ENTRIES.get(entryId);

        if (existing != null && existing.getState() != RegistryEntryState.ACTIVE)
            this.ENTRIES.remove(entryId);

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

        // tombstone — same retention/RAM note as applyTypedRemove
        RegistryEntryModule tombstone = new RegistryEntryModule(
            registryEntry.getEntryId(),
            registryEntry.getRegistryId(),
            registryEntry.getType(),
            registryEntry.getKey(),
            registryEntry.getEntry(),
            registryEntry.getOwner(),
            registryEntry.getRegisteredAtMicros(),
            RegistryEntryState.REMOVED
        );

        this.ENTRIES.put(indexedEntryId, tombstone);

        result.complete(true, LogStatus.INFO, "The keyed entry [" + key + "] was removed from registry [" + this.REGISTRY_ID + "].", Boolean.TRUE);
    }

    // TOOLS
    private String typedEntryId(
        Class<?> type
    ) {
        return this.REGISTRY_ID + ":type:" + type.getName();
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
