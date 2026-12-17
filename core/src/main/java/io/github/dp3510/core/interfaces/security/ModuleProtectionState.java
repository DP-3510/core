package io.github.dp3510.core.interfaces.security;
// java
// mvn
// core
// sdk
// own

/**
 * Protection state of an object implementing {@link LxModuleSecInt}.
 *
 * <p>{@link #UNPROTECTED} is the default for functional modules: protection
 * is strictly opt-in, so protecting management mechanisms can never freeze
 * modules that do not participate. {@link #LOCKED} and
 * {@link #UNLOCKED} are the active states of a protected object.
 *
 * @since 2.0.0-beta
 */
public enum ModuleProtectionState {
    /**
     * Protection is not enabled for this object; the security contract is
     * either not implemented or reports no gating.
     */
    UNPROTECTED,

    /**
     * The object is protected and locked; operations gated by
     * {@link LxModuleSecInt#checkPermission} are rejected until an
     * authorized unlock transition succeeds.
     */
    LOCKED,

    /**
     * The object is protected and unlocked; authorized operations may
     * proceed until a lock transition succeeds.
     */
    UNLOCKED
}
