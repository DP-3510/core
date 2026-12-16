package io.github.dp3510.core.interfaces.registry;
// java
// mvn
// own

/**
 * Read-only metadata view of one registry entry.
 *
 * <p>An entry registered by type exposes a {@code null} key, an entry
 * registered by key exposes a {@code null} type, and an entry registered
 * under both exposes both.
 *
 * <p>Snapshots are immutable: state flips ({@link RegistryEntryState#ACTIVE}
 * -&gt; {@link RegistryEntryState#REMOVED} tombstone) are materialized as new
 * instances so readers never observe a torn entry.
 *
 * @since 2.0.0-beta
 */
public interface LxRegistryEntryInt {

    /**
     * @return the unique identifier of this entry
     */
    public String getEntryId();

    /**
     * @return the id of the {@link LxRegistryInt} that owns this entry
     */
    public String getRegistryId();

    /**
     * @return the {@link Class} type key of the entry, or {@code null} when
     *         the entry was registered by key only
     */
    public Class<?> getType();

    /**
     * @return the {@code String} key of the entry, or {@code null} when the
     *         entry was registered by type only
     */
    public String getKey();

    /**
     * @return the registered entry instance
     */
    public Object getEntry();

    /**
     * Caller-supplied at {@code register}/{@code replace} time and recorded
     * verbatim; {@code registeredAtMicros} is epoch microseconds.
     *
     * @return the ownership label of the entry
     */
    public String getOwner();

    /**
     * @return the registration timestamp in epoch microseconds
     */
    public long getRegisteredAtMicros();

    /**
     * @return the lifecycle {@link RegistryEntryState} of this snapshot
     */
    public RegistryEntryState getState();
}
