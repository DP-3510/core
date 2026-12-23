package io.github.dp3510.core.secrets;
// java
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Set;
// mvn
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.environment.LxSecretStoreInt;
import io.github.dp3510.core.interfaces.lifecycle.LxTeardownInt;
import io.github.dp3510.core.interfaces.lifecycle.TeardownOwnership;
import io.github.dp3510.core.registry.RegistryModule;
import io.github.dp3510.core.security.OwnerCredentialSecurityPolicyModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// ur-07: the secret store now runs ON the universal registry system — the
// secrets live in a dedicated NON-ROOT RegistryModule (own MUTATION_LOCK
// domain, consumer-owned and never LOCKed because secret loading and
// mutation legitimately continue after the core bootstrap window closes).
// The copy-on-put / zero-on-replace discipline is serialized on SECRET_LOCK:
// the universal store swaps entry references atomically but cannot zero the
// displaced char[] itself, so every fetch-or-mutate sequence that touches a
// stored array stays inside the one consumer-side monitor — a stored array
// is never zeroed while a copy is being made and a replaced or removed
// array is always wiped before release. REMOVED tombstones retain the same
// (already zeroed) char[] reference, so no secret material survives removal.
//
// lifecycle-hardening b-03: implements LxTeardownInt so the shutdown
// teardown walk releases every stored char[] on NON-exiting shutdowns.
// stop() wipes each stored array IN PLACE under SECRET_LOCK — it never
// calls clear() (store remove ops are denied once the a-04 registry
// freeze lands) and never calls ensureRegistryStoreRegistered() (a
// registerConsumerRegistryStore mutation the freeze/lifecycle gate may
// deny); wiped entries remain as zeroed tombstones, consistent with the
// REMOVED-tombstone semantics above. Post-stop every entry point fails
// closed: mutating/accessing methods return an error result and the
// void use-family no-ops quietly after a one-time WARNING.
public class SecretManagerModule implements LxSecretStoreInt, LxTeardownInt {

    // VARIABLES
    private static final String SECRET_STORE_ID = "core-secret-registry";
    private static final String OWNER_SECRET_MANAGER = "secret-manager-module";

    private final RegistryModule SECRET_STORE;
    private final Object SECRET_LOCK;

    // lifecycle-hardening b-03: set inside SECRET_LOCK by stop() after
    // the in-place wipe; every entry point checks it FIRST so no call
    // reaches ensureRegistryStoreRegistered() (a registry mutation the
    // post-terminal gates deny) or touches a wiped array
    private volatile boolean STOPPED;
    // one-time WARNING latch for the void use-family no-op path — the
    // first post-stop use()/useAndClear() reports the refusal once
    private volatile boolean USE_STOP_WARNING_EMITTED;

    // reg-2 (audit F30): the owner credential bound to the secret store's
    // OwnerCredentialSecurityPolicyModule — an unforgeable identity object
    // minted privately per instance; every store access below presents it
    // through the credential-carrying RegistryModule overloads, so raw
    // store references obtained WITHOUT this module (the registry
    // manager's getRegistry("core-secret-registry") path) are denied by
    // the policy for every operation kind
    private final Object STORE_CREDENTIAL;

    // CONSTRUCTORS
    public SecretManagerModule() {
        this.STORE_CREDENTIAL = new Object();
        this.SECRET_STORE = new RegistryModule(SECRET_STORE_ID, false, new OwnerCredentialSecurityPolicyModule(this.STORE_CREDENTIAL));
        this.SECRET_LOCK = new Object();
        this.STOPPED = false;
        this.USE_STOP_WARNING_EMITTED = false;
    }

    // GETTERS & SETTERS
    // ur-07: the universal-registry store backing the secrets; exposed for
    // the same reason as ModuleManagerModule.getRegistryStore (tests and
    // bootstrap wiring may inspect the concrete store). DANGEROUS-USE
    // CONTRACT (ur-16 hardening note): RegistryModule.get(key) returns the
    // LIVE stored char[] with no copy, and direct replace/remove calls
    // bypass SECRET_LOCK entirely — mutating through this store voids the
    // zero-discipline this module guarantees. Test/bootstrap inspection
    // only; production code must go through the LxSecretStoreInt methods.
    // reg-2 (audit F30): the store now carries an OwnerCredentialSecurityPolicyModule,
    // so every entry point on the returned reference is policy-gated —
    // reads, writes, lock transitions and listings all require the owner
    // credential this module holds privately; callers without it observe
    // only empty/null/denied outcomes.
    // lifecycle-hardening c-07: the live stored char[] is reachable ONLY
    // through the credentialed store.get — and storeAccessCredential() is
    // package-private, so the mutable-array exposure is confined to this
    // package (the module itself and same-package tests); foreign packages
    // get SECURITY denials (pinned by SecretManagerModuleTest). The
    // sanctioned cross-module-boundary container for secret material is
    // LxSecretHandleInt via LxSecretStoreInt.openHandle — see
    // docs/core/secret-lifecycle.md
    public RegistryModule getRegistryStore() { return this.SECRET_STORE; }

    // reg-2 test support — package-private on purpose: same-package tests
    // exercise the credential-carrying store overloads to verify owner
    // flows and the raw-store denial boundary; foreign packages cannot
    // reach the credential, which is what keeps the F30 gate meaningful
    Object storeAccessCredential() { return this.STORE_CREDENTIAL; }

    // IMPL
    @Override
    public ProcessingResult<Boolean> put(
        String key,
        char[] secret
    ) {
        try {
            // lifecycle-hardening b-03: fail closed after stop() — the
            // check runs before ensureRegistryStoreRegistered() so a
            // post-terminal call never attempts a denied registry
            // mutation; no secret material appears in the message
            if (this.STOPPED)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot store the secret because the secret store is stopped.");

            if (key == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [key] is null.");
                return ProcessingResult.error(LogStatus.ERROR, "Cannot store the secret because variable [key] is null.");
            }

            // the universal keyed store rejects empty keys, so the former
            // ConcurrentHashMap semantics of storing under "" cannot be
            // preserved — reject up front instead of silently storing nothing
            if (key.isEmpty()) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [key] is empty.");
                return ProcessingResult.error(LogStatus.ERROR, "Cannot store the secret because variable [key] is empty.");
            }

            if (secret == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [secret] is null.");
                return ProcessingResult.error(LogStatus.ERROR, "Cannot store the secret because variable [secret] is null.");
            }

            ensureRegistryStoreRegistered();

            // All accesses that fetch or mutate a stored array are serialized on
            // SECRET_LOCK, so a stored array is never zeroed while a copy is
            // being made and a replaced array is always wiped before release.
            // The universal replace() is an upsert, which matches the former
            // ConcurrentHashMap.put overwrite semantics exactly.
            // the store op result is honored: a rejected replace (LOCKED
            // store) must neither zero the still-ACTIVE replaced array nor
            // report success — the displaced array is wiped only after the
            // swap actually happened
            // the defensive copy is hoisted out of the replace() argument
            // so it can be wiped on EVERY failure exit: a rejected replace
            // or a thrown exception would otherwise strand the staged
            // secret material. On success ownership transfers to the
            // store (which holds the live array) — it is NOT wiped here
            char[] secretCopy = Arrays.copyOf(secret, secret.length);
            ProcessingResult<Boolean> storeResult = null;
            boolean storeAccepted = false;
            try {
                synchronized (this.SECRET_LOCK) {
                    char[] replacedSecret = (char[]) this.SECRET_STORE.get(key, this.STORE_CREDENTIAL);
                    storeResult = this.SECRET_STORE.replace(OWNER_SECRET_MANAGER, key, secretCopy, this.STORE_CREDENTIAL);
                    if (storeResult.getSuccess()) {
                        storeAccepted = true;
                        if (replacedSecret != null)
                            Arrays.fill(replacedSecret, '\0');
                    }
                }
            }
            finally {
                if (!storeAccepted)
                    Arrays.fill(secretCopy, '\0');
            }

            if (!storeResult.getSuccess())
                return ProcessingResult.error(storeResult.getLogStatus(), "Cannot store the secret [" + key + "] because the secret registry store rejected the mutation.");

            return ProcessingResult.success(LogStatus.INFO, "Secret [" + key + "] was stored.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while storing secret [" + key + "].", e);
        }
    }

    @Override
    public boolean exist(
        String key
    ) {
        try {
            // post-stop every stored array is zeroed — nothing is
            // usable, so existence reports false without touching the
            // (possibly frozen) store
            if (this.STOPPED || key == null)
                return false;

            ensureRegistryStoreRegistered();

            return this.SECRET_STORE.exists(key, this.STORE_CREDENTIAL);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while checking secret existence [" + key + "].", e);
            return false;
        }
    }

    // Secrets stored here are process-scoped and may be used for the application lifetime.
    @Override
    public ProcessingResult<char[]> get(
        String key
    ) {
        try {
            if (this.STOPPED)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot fetch the secret because the secret store is stopped.");

            if (key == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [key] is null.");
                return ProcessingResult.error(LogStatus.ERROR, "Cannot fetch the secret because variable [key] is null.");
            }

            ensureRegistryStoreRegistered();

            // ProcessingResult construction logs, so the fetch+copy outcome is
            // computed inside the monitor and the result is built after release
            // (no ProcessingResult inside any lock, per T-0002).
            char[] secretCopy = null;
            synchronized (this.SECRET_LOCK) {
                char[] secret = (char[]) this.SECRET_STORE.get(key, this.STORE_CREDENTIAL);
                if (secret != null)
                    secretCopy = Arrays.copyOf(secret, secret.length);
            }

            if (secretCopy == null)
                return ProcessingResult.error(LogStatus.WARNING, "Secret [" + key + "] is not stored.");

            return ProcessingResult.success(LogStatus.INFO, "Secret [" + key + "] was fetched.", secretCopy);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while fetching secret [" + key + "].", e);
        }
    }

    @Override
    public ProcessingResult<Boolean> remove(
        String key
    ) {
        try {
            // post-stop the wipe already zeroed every array and store
            // remove ops are denied post-freeze — removal is a no-op
            // success, matching clear()'s post-stop contract
            if (this.STOPPED)
                return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The secret store is stopped; the secret was not removed.", true);

            if (key == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [key] is null.");
                return ProcessingResult.error(LogStatus.ERROR, "Cannot remove the secret because variable [key] is null.");
            }

            ensureRegistryStoreRegistered();

            // the universal remove() rejects an absent entry and returns no
            // payload, so the live array is fetched first inside SECRET_LOCK
            // (no other store access can interleave) and zeroed only after a
            // SUCCESSFUL removal — a rejected remove (LOCKED store) leaves
            // the still-ACTIVE array untouched and is reported as a failure
            ProcessingResult<Boolean> removeResult = null;
            synchronized (this.SECRET_LOCK) {
                char[] secret = (char[]) this.SECRET_STORE.get(key, this.STORE_CREDENTIAL);
                if (secret != null) {
                    removeResult = this.SECRET_STORE.remove(key, this.STORE_CREDENTIAL);
                    if (removeResult.getSuccess())
                        Arrays.fill(secret, '\0');
                }
            }

            if (removeResult != null && !removeResult.getSuccess())
                return ProcessingResult.error(removeResult.getLogStatus(), "Cannot remove the secret [" + key + "] because the secret registry store rejected the mutation.");

            return ProcessingResult.success(LogStatus.INFO, "Secret [" + key + "] was removed.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while removing secret [" + key + "].", e);
        }
    }

    @Override
    public Set<String> keySet() {
        try {
            // post-stop entries are zeroed tombstones — report an empty
            // key set rather than enumerating unusable keys
            if (this.STOPPED)
                return new LinkedHashSet<>();

            ensureRegistryStoreRegistered();

            return new LinkedHashSet<>(this.SECRET_STORE.getRegisteredKeys(this.STORE_CREDENTIAL));
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while fetching the secret key set.", e);
            return new LinkedHashSet<>();
        }
    }

    @Override
    public void clear() {
        try {
            // post-stop the in-place wipe already zeroed every array and
            // store remove ops are denied post-freeze — clearing is a
            // no-op success per the b-03 contract
            if (this.STOPPED)
                return;

            ensureRegistryStoreRegistered();

            // every array is zeroed only after its removal succeeded; a
            // rejected remove (LOCKED store) keeps the still-ACTIVE array
            // intact and is reported once after the sweep
            boolean removalRejected = false;
            synchronized (this.SECRET_LOCK) {
                for (String key : this.SECRET_STORE.getRegisteredKeys(this.STORE_CREDENTIAL)) {
                    char[] secret = (char[]) this.SECRET_STORE.get(key, this.STORE_CREDENTIAL);
                    if (secret == null)
                        continue;

                    ProcessingResult<Boolean> removeResult = this.SECRET_STORE.remove(key, this.STORE_CREDENTIAL);
                    if (removeResult.getSuccess())
                        Arrays.fill(secret, '\0');
                    else
                        removalRejected = true;
                }
            }

            if (removalRejected)
                ProcessingResult.error(LogStatus.ERROR, "The secret store was not fully cleared because the secret registry store rejected a removal.");
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while clearing the secret store.", e);
        }
    }

    @Override
    public void use(
        String key,
        SecretAction action
    ) {
        try {
            if (key == null || action == null)
                return;

            // void contract: post-stop use no-ops quietly with a single
            // WARNING — never throws, never runs the action on a zeroed
            // array
            if (this.STOPPED) {
                emitUseStoppedWarningOnce();
                return;
            }

            ensureRegistryStoreRegistered();

            char[] secretCopy;
            synchronized (this.SECRET_LOCK) {
                char[] secret = (char[]) this.SECRET_STORE.get(key, this.STORE_CREDENTIAL);
                if (secret == null)
                    return;

                secretCopy = Arrays.copyOf(secret, secret.length);
            }

            try {
                action.execute(secretCopy);
            }
            finally {
                Arrays.fill(secretCopy, '\0');
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while using secret [" + key + "].", e);
        }
    }

    @Override
    public void useAndClear(
        String key,
        SecretAction action
    ) {
        try {
            if (key == null || action == null)
                return;

            // same post-stop contract as use(): quiet no-op + one-time
            // WARNING, the action never observes a zeroed array
            if (this.STOPPED) {
                emitUseStoppedWarningOnce();
                return;
            }

            ensureRegistryStoreRegistered();

            // the stored array is zeroed only after a SUCCESSFUL removal; a
            // rejected remove (LOCKED store) keeps the still-ACTIVE array
            // intact, the action is not executed and the failure is reported
            char[] secretCopy = null;
            boolean removalRejected = false;
            synchronized (this.SECRET_LOCK) {
                char[] secret = (char[]) this.SECRET_STORE.get(key, this.STORE_CREDENTIAL);
                if (secret == null)
                    return;

                ProcessingResult<Boolean> removeResult = this.SECRET_STORE.remove(key, this.STORE_CREDENTIAL);
                if (removeResult.getSuccess()) {
                    secretCopy = Arrays.copyOf(secret, secret.length);
                    Arrays.fill(secret, '\0');
                }
                else {
                    removalRejected = true;
                }
            }

            if (removalRejected) {
                ProcessingResult.error(LogStatus.ERROR, "Cannot use and clear secret [" + key + "] because the secret registry store rejected the removal.");
                return;
            }

            try {
                action.execute(secretCopy);
            }
            finally {
                Arrays.fill(secretCopy, '\0');
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while using and clearing secret [" + key + "].", e);
        }
    }

    // INTERNAL
    // ur-07: the secret store self-registers with the registry-of-registries
    // lazily on first use — the seeded module instance predates the bootstrap
    // window and consumer-created instances may appear after it closed;
    // registration is idempotent and a no-op while the bootstrap manager is
    // not open
    private void ensureRegistryStoreRegistered() {
        ModuleManager.registerConsumerRegistryStore(this.SECRET_STORE);
    }

    // lifecycle-hardening b-03 — teardown ownership: the secret store is
    // core infrastructure shared by every consumer; teardownOrder -10
    // places the wipe adjacent to TokenManagerModule (-10, LIFO tie-break
    // stops the token authority first) and BEFORE every producer that
    // could still hold a secret reference during teardown — both are
    // secret authorities and stop together early in CORE_INFRA
    @Override
    public TeardownOwnership teardownOwnership() {
        return TeardownOwnership.CORE_INFRA;
    }

    @Override
    public int teardownOrder() {
        return -10;
    }

    // lifecycle-hardening b-03 — shutdown wipe: zeroes every stored
    // char[] IN PLACE under SECRET_LOCK. Deliberately does NOT call
    // ensureRegistryStoreRegistered() (a registerConsumerRegistryStore
    // mutation the a-02 lifecycle gate / a-04 freeze may deny during
    // shutdown) and does NOT call clear() (store remove ops are denied
    // post-freeze): reads plus object-field mutation only — the same
    // sanctioned category as TokenRecordModule.wipeSecret. Wiped entries
    // stay as zeroed tombstones (REMOVED-tombstone semantics). A racing
    // use()/useAndClear() either completes its copy before the wipe
    // (legitimately in-flight) or observes the zeroed array after
    // (fail-closed); SECRET_LOCK is a leaf monitor and stop() makes no
    // ModuleManager/registry-mutating calls inside it. Idempotent:
    // the second call returns success without re-iterating.
    @Override
    public ProcessingResult<Boolean> stop() {
        if (this.STOPPED)
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The secret store was already stopped.", true);

        int wipedEntries = 0;
        boolean swept = false;

        synchronized (this.SECRET_LOCK) {
            if (!this.STOPPED) {
                for (String key : this.SECRET_STORE.getRegisteredKeys(this.STORE_CREDENTIAL)) {
                    char[] secret = (char[]) this.SECRET_STORE.get(key, this.STORE_CREDENTIAL);
                    if (secret == null)
                        continue;

                    Arrays.fill(secret, '\0');
                    wipedEntries++;
                }

                this.STOPPED = true;
                swept = true;
            }
        }

        if (!swept)
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The secret store was already stopped.", true);

        // ONE summary line — key names are never paired with material and
        // no secret bytes are logged
        return ProcessingResult.success(LogStatus.INFO, "The secret store shutdown wipe completed; entries [" + wipedEntries + "].", true);
    }

    // one-time WARNING for the void use-family post-stop no-op; the
    // latch keeps a stopped store from flooding the sinks on repeated
    // calls while still surfacing the refusal once
    private void emitUseStoppedWarningOnce() {
        try {
            if (this.USE_STOP_WARNING_EMITTED)
                return;

            this.USE_STOP_WARNING_EMITTED = true;
            ProcessingResult.error(LogStatus.WARNING, "The secret store is stopped; the secret use request was ignored.");
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while reporting the stopped secret store use refusal.", e);
        }
    }
}
