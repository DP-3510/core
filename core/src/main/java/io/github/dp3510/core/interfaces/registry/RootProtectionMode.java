package io.github.dp3510.core.interfaces.registry;
// java
// mvn
// own

/**
 * Root-protection mode of the {@code core-root} registry (section 03 D1/D2):
 * the mode is selected once inside {@code RegistryBootstrapModule.completeBootstrap()}
 * and latched into the registry manager; both modes keep token presentation
 * mandatory for every root mutation and differ only in the token issuance/availability
 * policy.
 *
 * @since 2.0.0-beta
 */
public enum RootProtectionMode {
    /**
     * Fail-safe default: token issuance is restricted to the bootstrap window
     * ({@link RegistryBootstrapPhase#IN_PROGRESS}); after bootstrap completion
     * no new root tokens can be issued. Every root mutation still requires a
     * valid token.
     */
    STRICT_PROTECTION,

    /**
     * Token issuance stays available after bootstrap under the centralized
     * issuance policy; every root mutation still requires a valid token.
     */
    DYNAMIC_ACCESS
}
