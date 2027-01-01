package io.github.dp3510.core.modules;
// java
// mvn
// own
import io.github.dp3510.core.interfaces.configuration.LxConfigurableInt;

// root protection config module (section 03 §2 D1) — process-wide settings for
// the core-root protection domain, built once at bootstrap from the
// ROOT_PROTECTION_* variables and latched by the registry manager at
// completeBootstrap(). ROOT_PROTECTION_MODE carries the validated
// RootProtectionMode name (STRICT_PROTECTION is the fail-safe default);
// ROOT_PROTECTION_MAX_ACTIVE_TOKENS is the centralized active-token limit
// enforced by the token infrastructure under both modes.
public class RootProtectionModule implements LxConfigurableInt {

    public final String ROOT_PROTECTION_MODE;                  // mode name, STRICT_PROTECTION or DYNAMIC_ACCESS
    public final int ROOT_PROTECTION_MAX_ACTIVE_TOKENS;         // active root-token cap, >= 1

    public final boolean ARE_SET;

    public RootProtectionModule() {
        this.ROOT_PROTECTION_MODE = "STRICT_PROTECTION";
        this.ROOT_PROTECTION_MAX_ACTIVE_TOKENS = 8;

        this.ARE_SET = false;
    }

    public RootProtectionModule(
        String ROOT_PROTECTION_MODE,
        int ROOT_PROTECTION_MAX_ACTIVE_TOKENS
    ) {
        this.ROOT_PROTECTION_MODE = ROOT_PROTECTION_MODE;
        this.ROOT_PROTECTION_MAX_ACTIVE_TOKENS = ROOT_PROTECTION_MAX_ACTIVE_TOKENS;

        this.ARE_SET = true;
    }
}
