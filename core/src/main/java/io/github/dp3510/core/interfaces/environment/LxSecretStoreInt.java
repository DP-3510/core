package io.github.dp3510.core.interfaces.environment;
// java
import java.util.Set;
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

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
