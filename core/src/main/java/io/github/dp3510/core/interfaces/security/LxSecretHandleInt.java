package io.github.dp3510.core.interfaces.security;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

/**
 * Dedicated container contract for secret material crossing module
 * boundaries (lifecycle-hardening c-07).
 *
 * <p>{@code char[]} remains the wire/storage representation inside the
 * secret store ({@code LxSecretStoreInt}), but a bare {@code char[]} handed
 * from one module to another relies on every call site re-implementing the
 * same defensive-copy + wipe discipline. A handle centralizes that
 * discipline: the material is copied in defensively at construction,
 * copied OUT only through {@link #copyTo(char[])} (the caller owns and must
 * wipe the target buffer), and terminally wiped by {@link #destroy()}.
 *
 * <p>Handles never alias the stored secret — mutating the source array
 * after construction cannot alter the handle, and {@code destroy()} cannot
 * touch the store. The default producer is
 * {@code LxSecretStoreInt.openHandle(String)}.
 *
 * <p>JVM erasure limits apply exactly as for every {@code char[]}
 * discipline: {@code String} intermediates the JVM/GC may retain, heap
 * dumps, and reflection are outside the wipe guarantee — see
 * {@code docs/core/secret-lifecycle.md}.
 *
 * @since 2.0.0
 */
public interface LxSecretHandleInt {

    /**
     * @return the non-secret identifier this handle was opened under
     *         (typically the secret-store key); never carries secret
     *         material and stays readable after {@link #destroy()}
     */
    public String getSecretId();

    /**
     * Copies the secret material into {@code target}. The target must be
     * at least {@link #length()} chars; the caller takes ownership of the
     * copied region and must wipe the buffer after use. Fails on a
     * destroyed handle, a {@code null} target, or a too-small target.
     *
     * @param target the caller-owned destination buffer
     * @return {@code true} when the copy completed
     */
    public ProcessingResult<Boolean> copyTo(
        char[] target
    );

    /**
     * @return the secret length in chars, or {@code 0} once destroyed
     */
    public int length();

    /**
     * Wipes the held material and invalidates the handle; idempotent —
     * repeated calls succeed without re-wiping.
     *
     * @return {@code true} when the handle is destroyed (already or now)
     */
    public ProcessingResult<Boolean> destroy();

    /**
     * @return {@code true} after {@link #destroy()} completed
     */
    public boolean isDestroyed();
}
