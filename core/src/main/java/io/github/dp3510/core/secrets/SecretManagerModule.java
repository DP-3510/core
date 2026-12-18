package io.github.dp3510.core.secrets;
// java
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Set;
// mvn
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.environment.LxSecretStoreInt;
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
// (already zeroed) char[] reference, so no secret material survives removal
public class SecretManagerModule implements LxSecretStoreInt {

    // VARIABLES
    private static final String SECRET_STORE_ID = "core-secret-registry";
    private static final String OWNER_SECRET_MANAGER = "secret-manager-module";

    private final RegistryModule SECRET_STORE;
    private final Object SECRET_LOCK;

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
    // only empty/null/denied outcomes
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
            ProcessingResult<Boolean> storeResult;
            synchronized (this.SECRET_LOCK) {
                char[] replacedSecret = (char[]) this.SECRET_STORE.get(key, this.STORE_CREDENTIAL);
                storeResult = this.SECRET_STORE.replace(OWNER_SECRET_MANAGER, key, Arrays.copyOf(secret, secret.length), this.STORE_CREDENTIAL);
                if (storeResult.getSuccess() && replacedSecret != null)
                    Arrays.fill(replacedSecret, '\0');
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
            if (key == null)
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
}
