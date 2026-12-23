package io.github.dp3510.core.interfaces.terminal;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

/**
 * Secret input contract (lifecycle-hardening c-05): masked interactive
 * entry of secret material as {@code char[]} — NEVER {@code String} —
 * so the terminal secret lane can feed
 * {@code CommandInputStreamModule.writeSecret(char[])} without
 * materializing the value as an immutable, un-wipeable string.
 *
 * <p>Implemented by {@code SecretInputModule} (terminal/tools) and
 * replaceable through the standard typed-module path —
 * {@code ModuleManager.getSecretInput()} resolves the registered
 * instance and falls back to a shared default when the entry is absent.
 *
 * <p><b>Ownership contract:</b> {@link #readSecret(char[], int)} returns
 * a FRESH defensive {@code char[]} owned by the caller; the
 * implementation zeroes its own internal accumulation buffer before
 * returning on EVERY exit path (success, error, interrupt, EOF). The
 * caller owns the returned array and MUST wipe it after use —
 * {@code CommandInputStreamModule.writeSecret(char[])} already applies
 * consume-and-destroy semantics (the input array is zeroed before the
 * call returns, success or failure).
 *
 * <p><b>Residual (documented):</b> when
 * {@link #isInteractiveSecretInputAvailable()} is {@code false} the
 * caller falls back to the ordinary line path with a loud warning —
 * the implementation genuinely cannot run the masked lane and the
 * value may remain in {@code String}/{@code byte[]} residuals (see
 * docs/core/module-security.md and the c-07 JVM-erasure notes).
 * Piped/non-TTY input is NOT such a case: the default
 * {@code SecretInputModule} reports the lane as available on pipes
 * and reads them through the same {@code char[]} lane — only echo
 * suppression degrades (best-effort, warned).
 *
 * @since 2.0.0
 */
public interface LxSecretInputInt {

    /**
     * @return a stable identifier for this secret-input implementation
     *         (diagnostics/stats surface only — never carries secret
     *         material)
     */
    public String getSecretInputId();

    /**
     * Prompt + masked read of one secret line.
     *
     * <p>The returned {@code char[]} is a fresh defensive copy owned by
     * the caller; the implementation wipes its internal buffers before
     * returning. NO {@code String} is ever constructed from the secret
     * characters — including inside error messages (errors report the
     * reason only, never the content).
     *
     * @param prompt optional prompt text displayed before the masked
     *        read; {@code null} or empty means the caller already
     *        rendered its own prompt — the implementation must NOT echo
     *        secret characters under any circumstance (mask glyphs such
     *        as {@code '*'} are the only permitted feedback)
     * @param maxLength maximum accepted secret length in chars;
     *        enforced DURING accumulation — an over-length entry is
     *        rejected with an error result and every buffer is wiped,
     *        never silently truncated
     * @return the secret as a caller-owned {@code char[]} on success;
     *         an error {@link ProcessingResult} on EOF, interrupt,
     *         cancellation, over-length input or unavailable interactive
     *         input — error messages never contain secret content
     */
    public ProcessingResult<char[]> readSecret(
        char[] prompt,
        int maxLength
    );

    /**
     * @return {@code true} when the masked secret lane can run — the
     *         byte loop has no TTY dependency, so console AND
     *         piped/non-TTY input both qualify (echo suppression is
     *         best-effort and degrades to a warning); {@code false}
     *         only when this implementation genuinely cannot read —
     *         the caller then falls back to the ordinary line path
     *         with a warning (documented residual)
     */
    public boolean isInteractiveSecretInputAvailable();
}
