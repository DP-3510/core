package io.github.dp3510.core.interfaces.security;
// java
// mvn
// core
// sdk
// own

/**
 * The common operations a {@link LxSecurityPolicyInt} can gate.
 *
 * <p>Every protected operation of an {@link LxModuleSecInt} implementation
 * is classified into one of these kinds before it reaches
 * {@link LxModuleSecInt#checkPermission}; the same kinds are used as the
 * permitted-operation set of {@link LxTokenScopeInt}.
 *
 * @since 2.0.0-beta
 */
public enum SecurityOperationKind {
    /**
     * Read-only access to the protected object.
     */
    READ,

    /**
     * Mutating access to the protected object.
     */
    WRITE,

    /**
     * Transition of the protected object into the locked state.
     */
    LOCK,

    /**
     * Transition of the protected object into the unlocked state.
     */
    UNLOCK,

    /**
     * Transition of the protected object into the protected state.
     */
    PROTECT,

    /**
     * Transition of the protected object into the unprotected state.
     */
    UNPROTECT
}
