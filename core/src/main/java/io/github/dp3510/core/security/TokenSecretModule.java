package io.github.dp3510.core.security;
// java
import java.security.SecureRandom;
import java.util.Arrays;
// mvn
// core
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.modules.SecurityModule;
// own
import io.github.dp3510.core.interfaces.security.LxTokenSecretInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// AUD-002 TOK-01 / D-SEC-4: the controlled token-secret holder. The proof
// material lives ONLY as a char[] that is copied defensively on
// construction, handed out exclusively as a private copy inside
// useSecret (zeroed in finally, even when the action throws) and wiped
// terminally by clear(). No String is ever created for the secret —
// generation draws from a char alphabet via SecureRandom and comparison
// is a hand-rolled constant-time loop. clear() is linearized on the
// secret array's own monitor against concurrent useSecret calls, so a
// copy is never taken while the wipe is in progress. JVM limitation
// (documented, not hidden): char[] discipline cannot defeat String
// intermediates the JVM/GC may retain, heap dumps, or reflection — the
// canonical cross-area statement now lives in
// docs/core/secret-lifecycle.md.
public class TokenSecretModule implements LxTokenSecretInt {

    // VARIABLES
    private static final int DEFAULT_SECRET_LENGTH_CHARS = 32;
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final char[] SECRET_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789".toCharArray();

    private final char[] SECRET;
    private volatile boolean CLEARED;

    // CONSTRUCTORS
    public TokenSecretModule(
        char[] secret
    ) {
        char[] secretCopy = new char[0];
        boolean cleared = true;
        try {
            if (secret == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [secret] is null.");
            }
            else {
                // defensive copy in: the caller's array is never retained
                secretCopy = Arrays.copyOf(secret, secret.length);
                cleared = false;
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while storing the token secret.", e);
        }

        this.SECRET = secretCopy;
        this.CLEARED = cleared;
    }

    // GETTERS & SETTERS

    // VALIDATORS

    // IMPL
    @Override
    public void useSecret(
        LxTokenSecretInt.TokenSecretAction action
    ) {
        try {
            if (action == null)
                return;

            char[] secretCopy;
            synchronized (this.SECRET) {
                // no-op once cleared: a wiped secret is never resurrected
                // into a fresh copy, and the copy can never observe a
                // half-wiped array because clear() wipes under the same
                // monitor
                if (this.CLEARED)
                    return;

                secretCopy = Arrays.copyOf(this.SECRET, this.SECRET.length);
            }

            try {
                action.execute(secretCopy);
            }
            finally {
                Arrays.fill(secretCopy, '\0');
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while using the token secret.", e);
        }
    }

    @Override
    public void clear() {
        try {
            synchronized (this.SECRET) {
                // idempotent terminal wipe: fill first, flag second, both
                // inside the secret's own monitor
                if (this.CLEARED)
                    return;

                Arrays.fill(this.SECRET, '\0');
                this.CLEARED = true;
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while clearing the token secret.", e);
        }
    }

    @Override
    public boolean isCleared() {
        return this.CLEARED;
    }

    // TOOLS
    // package-private helpers shared by TokenManagerModule (issuance,
    // validation) — same-package only, never part of the public contract

    // SecureRandom over a char alphabet; a char[] is returned directly so
    // no String representation of the secret is ever created. A
    // non-positive length falls back to the manager default.
    static char[] generate(
        int lengthChars
    ) {
        try {
            int length = lengthChars > 0 ? lengthChars : DEFAULT_SECRET_LENGTH_CHARS;
            char[] secret = new char[length];
            for (int i = 0; i < length; i++)
                secret[i] = SECRET_ALPHABET[RANDOM.nextInt(SECRET_ALPHABET.length)];

            return secret;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while generating the token secret.", e);
            return new char[0];
        }
    }

    // security-module env wiring: the manager-default secret length is
    // resolved lazily from the latched SecurityModule so issuance honors
    // SECURITY_TOKEN_SECRET_LENGTH_CHARS; an absent module (or a failed
    // lookup) reproduces the built-in DEFAULT_SECRET_LENGTH_CHARS
    // fail-safe. TokenManagerModule calls this from its lock-free
    // issuance phase — NEVER under TOKEN_LOCK — because the module
    // registry read must not nest inside the token monitor
    static int resolveDefaultSecretLengthChars() {
        try {
            SecurityModule securityModule = ModuleManager.getModule(SecurityModule.class);

            if (securityModule != null && securityModule.SECURITY_TOKEN_SECRET_LENGTH_CHARS > 0)
                return securityModule.SECURITY_TOKEN_SECRET_LENGTH_CHARS;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving the default token secret length.", e);
        }

        return DEFAULT_SECRET_LENGTH_CHARS;
    }

    // length-mismatch safe constant-time compare: the loop always runs to
    // the longer length and the length difference is folded into the
    // result, so neither content nor length short-circuits the scan
    static boolean constantTimeEquals(
        char[] left,
        char[] right
    ) {
        try {
            if (left == right)
                return true;

            if (left == null || right == null)
                return false;

            int length = Math.max(left.length, right.length);
            int difference = left.length ^ right.length;
            for (int i = 0; i < length; i++) {
                char leftChar = i < left.length ? left[i] : '\0';
                char rightChar = i < right.length ? right[i] : '\0';
                difference |= leftChar ^ rightChar;
            }

            return difference == 0;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while comparing token secrets.", e);
            return false;
        }
    }
}
