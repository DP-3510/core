package io.github.dp3510.core.interfaces.registry;
// java
// mvn
// own

/**
 * Mutation gate state of a single {@link LxRegistryInt}; a
 * {@link #LOCKED} registry rejects every mutating operation until an
 * explicit UNLOCK transition succeeds (root-registry protection has no
 * exceptions, D-UR-2).
 *
 * @since 2.0.0-beta
 */
public enum RegistryLockState {
    /**
     * Mutations are permitted.
     */
    UNLOCKED,

    /**
     * Every mutating operation is rejected until {@code requestUnlock}
     * succeeds.
     */
    LOCKED
}
