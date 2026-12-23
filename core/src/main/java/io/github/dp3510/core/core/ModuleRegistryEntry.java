package io.github.dp3510.core.core;
// java
// mvn
// own

/**
 * Immutable read-only view of one ACTIVE module-registry entry,
 * captured by {@link ModuleManagerModule#snapshotModules()}.
 *
 * <p>One snapshot row per registry entry — a module stored under both a
 * typed class and a keyed name (the fixed-root pairs) produces two rows
 * with the same {@link #getModule()} instance; the consumer of the
 * snapshot (the shutdown teardown walk) is responsible for
 * instance-level deduplication if it needs it.
 *
 * <p>{@link #getRegistrationSeq()} is the entry's position in the
 * snapshot, which follows the store's registration order; consumers that
 * need LIFO teardown order sort on it descending.
 *
 * <p>This is a registry-metadata carrier for lifecycle internals, not a
 * consumer contract.
 *
 * @since 2.0.0
 */
public final class ModuleRegistryEntry {

    // VARIABLES
    private final String KEY;
    private final Class<?> TYPE;
    private final Object MODULE;
    private final String OWNER;
    private final long REGISTRATION_SEQ;

    // CONSTRUCTORS
    public ModuleRegistryEntry(
        String key,
        Class<?> type,
        Object module,
        String owner,
        long registrationSeq
    ) {
        this.KEY = key;
        this.TYPE = type;
        this.MODULE = module;
        this.OWNER = owner;
        this.REGISTRATION_SEQ = registrationSeq;
    }

    // GETTERS & SETTERS
    /**
     * @return the keyed registry key of the entry, or {@code null} for
     *         typed-only entries
     */
    public String getKey() { return this.KEY; }

    /**
     * @return the {@link Class} the entry was registered under, or
     *         {@code null} for keyed-only entries
     */
    public Class<?> getType() { return this.TYPE; }

    /**
     * @return the resolved registry identity used for audit and
     *         candidate classification: the keyed key when present,
     *         otherwise the type name; {@code null} only when neither
     *         key nor type exists (defensive — the store never produces
     *         such an entry)
     */
    public String getRegistryKey() {
        if (this.KEY != null)
            return this.KEY;

        return this.TYPE != null ? this.TYPE.getName() : null;
    }

    /**
     * @return the registered module instance
     */
    public Object getModule() { return this.MODULE; }

    /**
     * @return the ownership label recorded at registration time
     *         (caller-supplied, e.g. {@code "core-module-registry"})
     */
    public String getOwner() { return this.OWNER; }

    /**
     * @return the entry's position in the snapshot, in store registration
     *         order starting at {@code 0}
     */
    public long getRegistrationSeq() { return this.REGISTRATION_SEQ; }
}
