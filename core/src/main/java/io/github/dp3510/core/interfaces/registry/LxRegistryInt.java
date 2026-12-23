package io.github.dp3510.core.interfaces.registry;
// java
import java.util.Set;
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

/**
 * Universal registry contract: typed and keyed entry storage with metadata
 * and a per-registry {@link RegistryLockState} LOCK/UNLOCK mutation gate.
 *
 * <p>Every entry-mutating operation ({@code register}, {@code replace},
 * {@code remove}) returns a {@link ProcessingResult} and MUST be rejected
 * while the registry is {@link RegistryLockState#LOCKED}. The lock-state
 * transitions {@link #requestUnlock()} and {@link #requestLock()} are exempt
 * from this rejection rule — they are the unlock mechanism itself — and a
 * transition request for the already-active state is an idempotent success.
 * Read operations are not gated by the lock state.
 *
 * <p>Entries may be registered by {@link Class} type, by {@code String} key,
 * or under both; {@link LxRegistryEntryInt} exposes whichever identifiers
 * were supplied. The {@code owner} argument is caller-supplied ownership
 * (owning layer, module key or service id) recorded verbatim into the entry
 * metadata.
 *
 * <p>Thread safety is an implementation concern; the contract fixes the
 * lock-state gate but not the concurrency mechanism behind them.
 *
 * <p>Implementations may additionally carry a terminal mutation freeze
 * beyond the lock-state gate (lifecycle-hardening a-04): the universal
 * {@code RegistryModule} latches a {@code MUTATIONS_TERMINATED} flag via
 * its implementation-only {@code terminateMutations()} during shutdown,
 * after which every entry mutation is rejected — token and privileged
 * batch notwithstanding — while reads and lock-state transitions stay
 * open. That freeze is implementation detail, not part of this
 * contract; foreign implementations cannot be entry-frozen by the
 * registry manager, only denied at registry-set level.
 *
 * <p>The registry manager samples {@link #getRegistryId()} and
 * {@link #isRoot()} once at registration and relies on their lifetime
 * stability for its root-protection bookkeeping; an implementation that
 * violates that stability voids the manager's single-root and
 * reserved-id guarantees.
 *
 * @since 2.0.0-beta
 */
public interface LxRegistryInt {

    // REGISTRY IDENTITY
    /**
     * The stable identifier of this registry for its whole lifetime; the
     * registry manager samples it once at registration and uses it as the
     * registry-map key.
     *
     * @return the stable identifier of this registry
     */
    public String getRegistryId();

    /**
     * {@code isRoot} is declared by the registry itself at construction and
     * is the single source of truth for root-registry protection; it never
     * changes during the registry lifetime. The registry manager samples it
     * once at registration and caches the root identity, so an
     * implementation whose flag changes voids root-protection bookkeeping.
     *
     * @return {@code true} if this registry carries the root-registry flag
     */
    public boolean isRoot();

    // LOCK STATE & TRANSITIONS
    /**
     * The lock state is the single mutation gate: while {@code LOCKED} every
     * {@code register}/{@code replace}/{@code remove} operation MUST be
     * rejected. UNLOCK privilege enforcement (who may call
     * {@link #requestUnlock()}, atomicity of the UNLOCK -&gt; mutate -&gt;
     * LOCK window) is an implementation concern; the contract only fixes the
     * transition request shape.
     *
     * @return the current {@link RegistryLockState}
     */
    public RegistryLockState getLockState();

    /**
     * Requests a transition to {@link RegistryLockState#UNLOCKED}.
     *
     * @return the resulting lock state on success; an error
     *         {@link ProcessingResult} when the transition is not permitted
     */
    public ProcessingResult<RegistryLockState> requestUnlock();

    /**
     * Requests a transition back to {@link RegistryLockState#LOCKED}.
     *
     * @return the resulting lock state on success
     */
    public ProcessingResult<RegistryLockState> requestLock();

    // TYPED ENTRIES
    /**
     * Registers an entry under its {@link Class} type.
     *
     * @param owner caller-supplied ownership recorded verbatim into the
     *        entry metadata
     * @param type the type key of the entry
     * @param entry the entry instance
     * @return {@code true} when the entry was stored; an error
     *         {@link ProcessingResult} when the registry is LOCKED, the
     *         type is already registered, or arguments are invalid
     */
    public <T> ProcessingResult<Boolean> register(
        String owner,
        Class<T> type,
        T entry
    );

    /**
     * Replaces the entry stored under {@code type}, or registers it when no
     * entry exists for that type yet.
     *
     * @param owner caller-supplied ownership recorded verbatim
     * @param type the type key of the entry
     * @param entry the new entry instance
     * @return {@code true} when the entry was stored; an error
     *         {@link ProcessingResult} when the registry is LOCKED or
     *         arguments are invalid
     */
    public <T> ProcessingResult<Boolean> replace(
        String owner,
        Class<T> type,
        T entry
    );

    /**
     * Returns the entry registered under {@code type}, or {@code null} when
     * none exists.
     *
     * @param type the type key of the entry; a literal {@code null} is
     *        ambiguous with the {@code String}-keyed overload and MUST be
     *        cast by the caller
     * @return the stored entry or {@code null}
     */
    public <T> T get(
        Class<T> type
    );

    /**
     * Removes the entry registered under {@code type}.
     *
     * @param type the type key of the entry
     * @return {@code true} when an entry was removed; an error
     *         {@link ProcessingResult} when the registry is LOCKED or no
     *         entry exists
     */
    public ProcessingResult<Boolean> remove(
        Class<?> type
    );

    /**
     * @param type the type key of the entry
     * @return {@code true} when an entry is registered under {@code type}
     */
    public boolean exists(
        Class<?> type
    );

    /**
     * Returns the entry registered under {@code type} or fails when absent.
     *
     * @param type the type key of the entry
     * @return the stored entry; an error {@link ProcessingResult} when none
     *         exists
     */
    public <T> ProcessingResult<T> require(
        Class<T> type
    );

    /**
     * All returned sets preserve registration order (LinkedHashSet
     * semantics).
     *
     * @return the registered type keys in registration order
     */
    public Set<Class<?>> getRegisteredTypes();

    // KEYED ENTRIES
    /**
     * Registers an entry under a {@code String} key.
     *
     * @param owner caller-supplied ownership recorded verbatim
     * @param key the key of the entry
     * @param entry the entry instance
     * @return {@code true} when the entry was stored; an error
     *         {@link ProcessingResult} when the registry is LOCKED, the key
     *         is already registered, or arguments are invalid
     */
    public ProcessingResult<Boolean> register(
        String owner,
        String key,
        Object entry
    );

    /**
     * Replaces the entry stored under {@code key}, or registers it when no
     * entry exists for that key yet.
     *
     * @param owner caller-supplied ownership recorded verbatim
     * @param key the key of the entry
     * @param entry the new entry instance
     * @return {@code true} when the entry was stored; an error
     *         {@link ProcessingResult} when the registry is LOCKED or
     *         arguments are invalid
     */
    public ProcessingResult<Boolean> replace(
        String owner,
        String key,
        Object entry
    );

    /**
     * Returns the entry registered under {@code key}, or {@code null} when
     * none exists.
     *
     * @param key the key of the entry
     * @return the stored entry or {@code null}
     */
    public Object get(
        String key
    );

    /**
     * Typed-keyed accessor: fetches a keyed entry and verifies its stored
     * type in one call, mirroring
     * {@code LxModuleRegistryInt.requireModule(String, Class)}.
     *
     * @param key the key of the entry
     * @param type the expected type of the stored entry
     * @return the stored entry cast to {@code T}, or {@code null} when no
     *         entry exists; behavior on stored-type mismatch is defined by
     *         the implementation
     */
    public <T> T get(
        String key,
        Class<T> type
    );

    /**
     * Removes the entry registered under {@code key}.
     *
     * @param key the key of the entry
     * @return {@code true} when an entry was removed; an error
     *         {@link ProcessingResult} when the registry is LOCKED or no
     *         entry exists
     */
    public ProcessingResult<Boolean> remove(
        String key
    );

    /**
     * @param key the key of the entry
     * @return {@code true} when an entry is registered under {@code key}
     */
    public boolean exists(
        String key
    );

    /**
     * Returns the entry registered under {@code key} or fails when absent.
     *
     * @param key the key of the entry
     * @return the stored entry; an error {@link ProcessingResult} when none
     *         exists
     */
    public ProcessingResult<Object> require(
        String key
    );

    /**
     * Returns the entry registered under {@code key} with a type check, or
     * fails when absent or mistyped.
     *
     * @param key the key of the entry
     * @param type the expected type of the stored entry
     * @return the stored entry cast to {@code T}; an error
     *         {@link ProcessingResult} when none exists or the stored type
     *         does not match
     */
    public <T> ProcessingResult<T> require(
        String key,
        Class<T> type
    );

    /**
     * All returned sets preserve registration order (LinkedHashSet
     * semantics).
     *
     * @return the registered keys in registration order
     */
    public Set<String> getRegisteredKeys();

    // ENTRY METADATA
    /**
     * Returns the metadata snapshot of the entry registered under
     * {@code type}.
     *
     * @param type the type key of the entry
     * @return the {@link LxRegistryEntryInt} snapshot; an error
     *         {@link ProcessingResult} when no entry exists
     */
    public ProcessingResult<LxRegistryEntryInt> getEntry(
        Class<?> type
    );

    /**
     * Returns the metadata snapshot of the entry registered under
     * {@code key}.
     *
     * @param key the key of the entry
     * @return the {@link LxRegistryEntryInt} snapshot; an error
     *         {@link ProcessingResult} when no entry exists
     */
    public ProcessingResult<LxRegistryEntryInt> getEntry(
        String key
    );

    /**
     * @return metadata snapshots of all entries, ACTIVE and REMOVED
     *         tombstones alike, in registration order
     */
    public Set<LxRegistryEntryInt> getEntries();
}
