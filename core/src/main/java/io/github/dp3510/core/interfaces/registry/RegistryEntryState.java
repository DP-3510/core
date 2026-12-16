package io.github.dp3510.core.interfaces.registry;
// java
// mvn
// own

/**
 * Lifecycle state of a single {@link LxRegistryEntryInt} snapshot;
 * {@link #ACTIVE} entries are live in the registry, {@link #REMOVED}
 * entries are retained only as tombstone metadata.
 *
 * @since 2.0.0-beta
 */
public enum RegistryEntryState {
    /**
     * The entry is live in the registry.
     */
    ACTIVE,

    /**
     * The entry was removed; the snapshot is retained only as tombstone
     * metadata.
     */
    REMOVED
}
