package io.github.dp3510.core.modules;
// java
// mvn
// own
import io.github.dp3510.core.interfaces.configuration.LxConfigurableInt;

// security config module — process-wide settings for the core token
// infrastructure, built once at bootstrap from the SECURITY_* variables.
// SECURITY_TOKEN_SECRET_LENGTH_CHARS is the manager-default secret length
// (chars) used when a registered LxTokenTypeInt reports a non-positive
// getSecretLengthChars(); SECURITY_TOKEN_ID_GENERATION_ATTEMPTS is the
// collision-retry budget for public token id generation. Both are resolved
// lazily by the token manager's lock-free issuance phase, so an absent
// module reproduces the previous hardcoded defaults exactly.
public class SecurityModule implements LxConfigurableInt {

    public final int SECURITY_TOKEN_SECRET_LENGTH_CHARS;        // manager-default token secret length, >= 16
    public final int SECURITY_TOKEN_ID_GENERATION_ATTEMPTS;     // token id collision-retry budget, >= 1

    public final boolean ARE_SET;

    public SecurityModule() {
        this.SECURITY_TOKEN_SECRET_LENGTH_CHARS = 32;
        this.SECURITY_TOKEN_ID_GENERATION_ATTEMPTS = 16;

        this.ARE_SET = false;
    }

    public SecurityModule(
        int SECURITY_TOKEN_SECRET_LENGTH_CHARS,
        int SECURITY_TOKEN_ID_GENERATION_ATTEMPTS
    ) {
        this.SECURITY_TOKEN_SECRET_LENGTH_CHARS = SECURITY_TOKEN_SECRET_LENGTH_CHARS;
        this.SECURITY_TOKEN_ID_GENERATION_ATTEMPTS = SECURITY_TOKEN_ID_GENERATION_ATTEMPTS;

        this.ARE_SET = true;
    }
}
