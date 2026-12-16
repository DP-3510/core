package io.github.dp3510.core.secrets;
// java
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
// mvn
// own
import io.github.dp3510.core.interfaces.environment.LxSecretStoreInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class SecretManagerModule implements LxSecretStoreInt {

    // VARIABLES
    private final ConcurrentHashMap<String, char[]> SECRETS;

    // CONSTRUCTORS
    public SecretManagerModule() {
        this.SECRETS = new ConcurrentHashMap<>();
    }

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

            if (secret == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [secret] is null.");
                return ProcessingResult.error(LogStatus.ERROR, "Cannot store the secret because variable [secret] is null.");
            }

            // All accesses that fetch or mutate a stored array are serialized on
            // the map monitor, so a stored array is never zeroed while a copy is
            // being made and a replaced array is always wiped before release.
            synchronized (this.SECRETS) {
                char[] replacedSecret = this.SECRETS.put(key, Arrays.copyOf(secret, secret.length));
                if (replacedSecret != null)
                    Arrays.fill(replacedSecret, '\0');
            }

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

            return this.SECRETS.containsKey(key);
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

            // ProcessingResult construction logs, so the fetch+copy outcome is
            // computed inside the monitor and the result is built after release
            // (no ProcessingResult inside any lock, per T-0002).
            char[] secretCopy = null;
            synchronized (this.SECRETS) {
                char[] secret = this.SECRETS.get(key);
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

            synchronized (this.SECRETS) {
                char[] secret = this.SECRETS.remove(key);
                if (secret != null)
                    Arrays.fill(secret, '\0');
            }

            return ProcessingResult.success(LogStatus.INFO, "Secret [" + key + "] was removed.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while removing secret [" + key + "].", e);
        }
    }

    @Override
    public Set<String> keySet() {
        try {
            return new LinkedHashSet<>(this.SECRETS.keySet());
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while fetching the secret key set.", e);
            return new LinkedHashSet<>();
        }
    }

    @Override
    public void clear() {
        try {
            synchronized (this.SECRETS) {
                for (String key : this.SECRETS.keySet()) {
                    char[] secret = this.SECRETS.remove(key);
                    if (secret != null)
                        Arrays.fill(secret, '\0');
                }
            }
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

            char[] secretCopy;
            synchronized (this.SECRETS) {
                char[] secret = this.SECRETS.get(key);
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

            char[] secretCopy;
            synchronized (this.SECRETS) {
                char[] secret = this.SECRETS.remove(key);
                if (secret == null)
                    return;

                secretCopy = Arrays.copyOf(secret, secret.length);
                Arrays.fill(secret, '\0');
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
}
