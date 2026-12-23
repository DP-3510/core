package io.github.dp3510.core.interfaces.environment;
// java
import java.util.Arrays;
import java.util.Objects;
// mvn
// own

/**
 * A single remote secret entry (secret-zero s1): the JSON field name
 * plus the secret value as a wipeable {@code char[]}.
 *
 * <p>{@link #key()} is a configuration identifier (for example
 * {@code KEY_STORE_PWD}) — a key name, NOT secret material — and is safe
 * to log or compare. {@link #secret()} is the secret value itself: the
 * entry takes OWNERSHIP of the array it was constructed with, exposes it
 * live through {@link #secret()}, and the caller MUST wipe it via
 * {@link #wipe()} after its last legitimate use (the secret store
 * defensive-copies on {@code put}, so wiping the entry never corrupts
 * stored state). {@link #wipe()} is idempotent.
 *
 * @since 2.0.0
 */
public final class RemoteSecretEntry {

    private final String key;
    private char[] secret;

    /**
     * @param key the secret's field name — a configuration identifier,
     *        not secret material
     * @param secret the secret value; the entry takes ownership of this
     *        array — the caller must not retain, reuse or wipe it
     *        independently
     */
    public RemoteSecretEntry(
        String key,
        char[] secret
    ) {
        this.key = Objects.requireNonNull(key, "key");
        this.secret = Objects.requireNonNull(secret, "secret");
    }

    /**
     * @return the secret's field name — a configuration identifier, safe
     *         to log or compare
     */
    public String key() {
        return this.key;
    }

    /**
     * @return the live secret array — caller-owned wipeable material;
     *         {@code null} after {@link #wipe()}
     */
    public char[] secret() {
        return this.secret;
    }

    /**
     * Zeroes the secret array and drops the reference. Idempotent.
     */
    public void wipe() {
        if (this.secret != null) {
            Arrays.fill(this.secret, '\0');
            this.secret = null;
        }
    }
}
