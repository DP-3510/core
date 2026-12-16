package io.github.dp3510.core.registry;
// java
// mvn
// own
import io.github.dp3510.core.interfaces.registry.LxRegistryEntryInt;
import io.github.dp3510.core.interfaces.registry.RegistryEntryState;

/**
 * Immutable metadata snapshot of one universal-registry entry; state
 * flips ({@code ACTIVE -> REMOVED} tombstone) are materialized as new
 * instances so readers never observe a torn entry. Implements
 * {@link LxRegistryEntryInt}.
 *
 * @since 2.0.0-beta
 */
public final class RegistryEntryModule implements LxRegistryEntryInt {

    // VARIABLES
    private final String ENTRY_ID;
    private final String REGISTRY_ID;
    private final Class<?> TYPE;
    private final String KEY;
    private final Object ENTRY;
    private final String OWNER;
    private final long REGISTERED_AT_MICROS;
    private final RegistryEntryState STATE;

    // CONSTRUCTORS
    public RegistryEntryModule(
        String entryId,
        String registryId,
        Class<?> type,
        String key,
        Object entry,
        String owner,
        long registeredAtMicros,
        RegistryEntryState state
    ) {
        this.ENTRY_ID = entryId;
        this.REGISTRY_ID = registryId;

        this.TYPE = type;
        this.KEY = key;
        this.ENTRY = entry;

        this.OWNER = owner;
        this.REGISTERED_AT_MICROS = registeredAtMicros;
        this.STATE = state;
    }

    // GETTERS & SETTERS
    @Override
    public String getEntryId() { return this.ENTRY_ID; }

    @Override
    public String getRegistryId() { return this.REGISTRY_ID; }

    @Override
    public Class<?> getType() { return this.TYPE; }

    @Override
    public String getKey() { return this.KEY; }

    @Override
    public Object getEntry() { return this.ENTRY; }

    @Override
    public String getOwner() { return this.OWNER; }

    @Override
    public long getRegisteredAtMicros() { return this.REGISTERED_AT_MICROS; }

    @Override
    public RegistryEntryState getState() { return this.STATE; }
}
