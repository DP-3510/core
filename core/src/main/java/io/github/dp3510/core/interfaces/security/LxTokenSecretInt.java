package io.github.dp3510.core.interfaces.security;
// java
// mvn
// core
// sdk
// own

/**
 * Controlled token-secret access contract with a defined data lifetime.
 *
 * <p>The secret material is exposed to callers ONLY as a private
 * {@code char[]} copy inside {@link #useSecret(TokenSecretAction)}; the
 * copy is zeroed in {@code finally} and the action MUST NOT retain it.
 * No {@code String} is ever created for the secret. {@link #clear()} is
 * the terminal wipe ({@code Arrays.fill(secret,'\\0')} plus a cleared
 * flag), is idempotent, and is linearized on the secret's own monitor
 * against concurrent {@link #useSecret(TokenSecretAction)} calls.
 *
 * <p>JVM limitation (documented, not hidden): {@code char[]} discipline
 * cannot defeat {@code String} intermediates the JVM/GC may retain, heap
 * dumps, or reflection.
 *
 * @since 2.0.0-beta
 */
public interface LxTokenSecretInt {

    /**
     * Invokes {@code action} with a private copy of the secret; the copy
     * is zeroed in {@code finally} and is a no-op when the secret is
     * cleared.
     *
     * <p>When invoked by the token manager during
     * {@link LxTokenManagerInt#validateToken}, {@code useSecret} runs
     * OUTSIDE the manager's internal lock; the action's verdict is
     * honored only if the token record's identity, state and version
     * epoch are unchanged at the commit point — implementations MUST
     * NOT assume atomicity with the validation commit.
     *
     * @param action the consumer of the secret copy
     */
    public void useSecret(
        TokenSecretAction action
    );

    /**
     * Wipes the stored secret ({@code Arrays.fill(secret,'\\0')}) and sets
     * the cleared flag; idempotent; linearized on the secret's own
     * monitor against concurrent {@link #useSecret(TokenSecretAction)}
     * calls.
     */
    public void clear();

    /**
     * @return {@code true} after {@link #clear()} has run
     */
    public boolean isCleared();

    /**
     * Consumer of a private secret copy. The received {@code char[]} MUST
     * NOT be retained by the action — it is zeroed when the action
     * returns.
     */
    public interface TokenSecretAction {

        /**
         * Executes with the private secret copy. When reached through
         * {@link #useSecret} during token validation, the action runs
         * outside the token manager's internal lock and its result is
         * honored only if the record state/version is unchanged at
         * commit — do not assume atomicity with the validation commit.
         *
         * @param secret the private {@code char[]} copy; zeroed after
         *        this method returns or throws
         */
        public void execute(
            char[] secret
        );
    }
}
