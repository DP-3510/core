package io.github.dp3510.core.tools.security;
// java
import java.util.Arrays;
// mvn
// own
import io.github.dp3510.core.interfaces.security.LxSecretHandleInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// lifecycle-hardening c-07: default LxSecretHandleInt — the dedicated
// container for secret material crossing module boundaries. The material
// is copied defensively in at construction (the caller's array is never
// retained or aliased), copied OUT only through copyTo (the caller owns
// and must wipe the target), and terminally wiped + released by destroy().
// Immutable after construction except for the destroy transition; the
// monitor is the handle instance itself and every ProcessingResult is
// built AFTER monitor release (T-0002). JVM erasure limits are identical
// to every char[] discipline — see docs/core/secret-lifecycle.md.
public class SecretHandleModule implements LxSecretHandleInt {

    // VARIABLES
    private final String SECRET_ID;

    // nulled by destroy() — every access is guarded by DESTROYED under
    // the instance monitor so copyTo can never observe a half-wiped or
    // released array
    private char[] SECRET;
    private volatile boolean DESTROYED;

    // CONSTRUCTORS
    public SecretHandleModule(
        String secretId,
        char[] secret
    ) {
        char[] secretCopy = new char[0];
        boolean destroyed = true;
        try {
            if (secret == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [secret] is null.");
            }
            else {
                // defensive copy in: the caller's array is never retained,
                // so post-construction mutation of the source cannot
                // alter the handle
                secretCopy = Arrays.copyOf(secret, secret.length);
                destroyed = false;
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while storing the secret handle material.", e);
        }

        this.SECRET_ID = secretId;
        this.SECRET = secretCopy;
        this.DESTROYED = destroyed;
    }

    // GETTERS & SETTERS
    @Override
    public String getSecretId() { return this.SECRET_ID; }

    @Override
    public boolean isDestroyed() { return this.DESTROYED; }

    // IMPL
    @Override
    public ProcessingResult<Boolean> copyTo(
        char[] target
    ) {
        try {
            if (target == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [target] is null.");
                return ProcessingResult.error(LogStatus.ERROR, "Cannot copy the secret because variable [target] is null.");
            }

            // the copy decision is computed inside the monitor and the
            // ProcessingResult is built AFTER release (T-0002); a
            // concurrent destroy() either completes before the copy
            // (copyTo then fails) or after it (the copied region stays
            // intact — the caller owns it)
            String failure = null;
            synchronized (this) {
                if (this.DESTROYED)
                    failure = "destroyed";
                else if (target.length < this.SECRET.length)
                    failure = "target-too-small";
                else
                    System.arraycopy(this.SECRET, 0, target, 0, this.SECRET.length);
            }

            if ("destroyed".equals(failure))
                return ProcessingResult.error(LogStatus.ERROR, "Cannot copy the secret [" + this.SECRET_ID + "] because the handle is destroyed.");

            if ("target-too-small".equals(failure))
                return ProcessingResult.error(LogStatus.ERROR, "Cannot copy the secret [" + this.SECRET_ID + "] because the target buffer is too small.");

            return ProcessingResult.success(LogStatus.INFO, "Secret [" + this.SECRET_ID + "] was copied out of the handle.", Boolean.TRUE);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while copying the secret [" + this.SECRET_ID + "] out of the handle.", e);
        }
    }

    @Override
    public int length() {
        synchronized (this) {
            return this.DESTROYED || this.SECRET == null ? 0 : this.SECRET.length;
        }
    }

    @Override
    public ProcessingResult<Boolean> destroy() {
        try {
            boolean alreadyDestroyed;
            synchronized (this) {
                alreadyDestroyed = this.DESTROYED;
                if (!alreadyDestroyed) {
                    // wipe first, release second, both inside the monitor —
                    // a racing copyTo either copies the intact array
                    // before the wipe or observes DESTROYED after it
                    if (this.SECRET != null)
                        Arrays.fill(this.SECRET, '\0');
                    this.SECRET = null;
                    this.DESTROYED = true;
                }
            }

            if (alreadyDestroyed)
                return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The secret handle [" + this.SECRET_ID + "] was already destroyed.", true);

            return ProcessingResult.success(LogStatus.INFO, "Secret handle [" + this.SECRET_ID + "] was destroyed.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while destroying the secret handle [" + this.SECRET_ID + "].", e);
        }
    }
}
