package io.github.dp3510.core.registry;
// java
// mvn
// own
import io.github.dp3510.core.interfaces.registry.RegistryEntryState;

/**
 * Operation kind of a {@link RegistryOperationEvent}: one value per
 * registry mutation entry point so audit consumers can classify every
 * registry change without parsing the message text.
 *
 * @since 2.0.0-beta
 */
public enum RegistryOperationKind {

    // ENTRY MUTATIONS (RegistryModule)
    /** Typed {@code register(owner, Class, entry)}. */
    TYPED_REGISTER,
    /** Typed {@code replace(owner, Class, entry)} (upsert semantics). */
    TYPED_REPLACE,
    /** Typed {@code remove(Class)}. */
    TYPED_REMOVE,
    /** Keyed {@code register(owner, key, entry)}. */
    KEYED_REGISTER,
    /** Keyed {@code replace(owner, key, entry)} (upsert semantics). */
    KEYED_REPLACE,
    /** Keyed {@code remove(key)}. */
    KEYED_REMOVE,

    // LOCK-STATE TRANSITIONS (RegistryModule)
    /** {@code requestLock()} transition request. */
    REQUEST_LOCK,
    /** {@code requestUnlock()} / {@code requestUnlock(token)} transition request. */
    REQUEST_UNLOCK,
    /** {@code mutateUnlocked(token, batch)} atomic mutation window. */
    MUTATION_BATCH,

    // REGISTRY-OF-REGISTRIES MUTATIONS (RegistryManagerModule)
    /** {@code registerRegistry(registry)}. */
    REGISTRY_REGISTER,
    /** {@code unregisterRegistry(registryId)}. */
    REGISTRY_UNREGISTER,
    /** {@code completeBootstrap()} phase transition. */
    BOOTSTRAP_COMPLETE,
    /** {@code issueUnlockToken(registryId)} capability mint. */
    UNLOCK_TOKEN_ISSUED;

    // HELPERS — outcome-derived states shared by the emitters
    public boolean isEntryMutation(
    ) {
        return this == TYPED_REGISTER
            || this == TYPED_REPLACE
            || this == TYPED_REMOVE
            || this == KEYED_REGISTER
            || this == KEYED_REPLACE
            || this == KEYED_REMOVE;
    }

    // resulting entry state for a successful entry mutation; null for
    // non-entry operations and for every failed outcome
    public RegistryEntryState entryStateOnSuccess(
        boolean success
    ) {
        if (!success || !isEntryMutation())
            return null;

        return this == TYPED_REMOVE || this == KEYED_REMOVE
            ? RegistryEntryState.REMOVED
            : RegistryEntryState.ACTIVE;
    }

}
