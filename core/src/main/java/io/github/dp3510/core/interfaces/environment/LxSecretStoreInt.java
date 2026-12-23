package io.github.dp3510.core.interfaces.environment;
// java
import java.util.Arrays;
import java.util.Set;
// mvn
// own
import io.github.dp3510.core.interfaces.security.LxSecretHandleInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.security.SecretHandleModule;

/**
 * Secret store contract: in-memory storage of sensitive values as
 * {@code char[]} so they can be zeroed after use.
 *
 * <p>Implemented by {@code SecretManagerModule}, which synchronizes all
 * access on an internal lock. {@link #put(String, char[])} stores a
 * defensive copy of the given array and {@link #get(String)} returns a
 * defensive copy of the stored array, so callers never share a mutable
 * buffer with the store. The {@code use}/{@code useAndClear} methods hand
 * the action a private copy and zero both the copy and (for
 * {@code useAndClear}) the stored secret afterwards, so actions never
 * observe a torn or reused buffer.
 *
 * @since 2.0.0-beta
 */
public interface LxSecretStoreInt {

    /**
     * Stores a secret under {@code key}.
     *
     * @param key the secret key
     * @param secret the secret value; a defensive copy is stored
     * @return {@code true} when stored; an error {@link ProcessingResult}
     *         on invalid arguments
     */
    public ProcessingResult<Boolean> put(
        String key,
        char[] secret
    );

    /**
     * @param key the secret key
     * @return {@code true} when a secret is stored under {@code key}
     */
    public boolean exist(
        String key
    );

    /**
     * @param key the secret key
     * @return the stored secret array, or an error
     *         {@link ProcessingResult} when absent
     */
    public ProcessingResult<char[]> get(
        String key
    );

    /**
     * Removes and zeroes the secret stored under {@code key}.
     *
     * @param key the secret key
     * @return {@code true} when a secret was removed; an error
     *         {@link ProcessingResult} when absent or on invalid arguments
     */
    public ProcessingResult<Boolean> remove(
        String key
    );

    /**
     * @return the set of stored secret keys
     */
    public Set<String> keySet();

    /**
     * Removes and zeroes every stored secret.
     */
    public void clear();

    /**
     * Runs {@code action} with a private copy of the stored secret; the
     * copy is zeroed after the action returns. The stored secret itself is
     * kept.
     *
     * @param key the secret key
     * @param action the consumer of the secret copy; may be {@code null},
     *        in which case nothing happens
     */
    public void use(
        String key,
        SecretAction action
    );

    /**
     * Like {@link #use(String, SecretAction)} but additionally removes and
     * zeroes the stored secret — single-read semantics for one-shot
     * credentials.
     *
     * @param key the secret key
     * @param action the consumer of the secret copy; may be {@code null},
     *        in which case nothing happens
     */
    public void useAndClear(
        String key,
        SecretAction action
    );

    /**
     * Opens an {@link LxSecretHandleInt} for the stored secret — the
     * dedicated container for secret material crossing module boundaries
     * (lifecycle-hardening c-07). The default implementation wraps the
     * defensive copy returned by {@link #get(String)}: the handle never
     * aliases the stored array, and the fetched buffer is wiped before
     * this method returns. The caller owns the handle and MUST call
     * {@link LxSecretHandleInt#destroy()} after its last legitimate use.
     *
     * @param key the secret key
     * @return the opened handle, or an error {@link ProcessingResult}
     *         when the secret is absent or cannot be fetched
     */
    public default ProcessingResult<LxSecretHandleInt> openHandle(
        String key
    ) {
        ProcessingResult<char[]> fetched = get(key);
        if (!fetched.getSuccess())
            return ProcessingResult.error(fetched.getLogStatus(), "Cannot open a secret handle for [" + key + "] because the secret could not be fetched.");

        char[] secretCopy = fetched.getData();
        if (secretCopy == null)
            return ProcessingResult.error(ProcessingResult.LogStatus.ERROR, "Cannot open a secret handle for [" + key + "] because the fetched secret is null.");

        try {
            // get() hands the caller an OWNED copy; the handle keeps its
            // own defensive copy, so the fetched buffer is wiped here
            return ProcessingResult.success(ProcessingResult.LogStatus.INFO, "Secret handle for [" + key + "] was opened.", new SecretHandleModule(key, secretCopy));
        }
        finally {
            Arrays.fill(secretCopy, '\0');
        }
    }

    /**
     * Callback contract for {@link #use(String, SecretAction)} and
     * {@link #useAndClear(String, SecretAction)}.
     *
     * @since 2.0.0-beta
     */
    public interface SecretAction {

        /**
         * Consumes the secret copy. The array is zeroed by the caller after
         * this method returns; implementations must not retain it.
         *
         * @param secret a private copy of the stored secret
         */
        public void execute(
            char[] secret
        );
    }
}
