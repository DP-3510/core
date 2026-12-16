package io.github.dp3510.core.registry;
// java
// mvn
// own
import io.github.dp3510.core.interfaces.registry.RegistryEntryState;
import io.github.dp3510.core.interfaces.registry.RegistryLockState;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

/**
 * Structured registry-operation log event of the universal logging
 * pipeline (ur-13, spec Part IX): the {@code data} payload carried by
 * the {@code LogEvent} emitted for EVERY registry mutation — entry
 * register/replace/remove (typed and keyed), lock-state transitions,
 * atomic mutation batches, registry-of-registries mutations
 * (register/unregister/complete-bootstrap/unlock-token issue) and
 * every denied-mutation outcome.
 *
 * <p>The event is emitted AFTER the registry monitor
 * ({@code MUTATION_LOCK}/{@code REGISTRIES_LOCK}) is released — the
 * DeferredResult-release invariant (T-0002) — through
 * {@code LogOutputModule.emitEvent}, so it flows through the same
 * interception -> processing -> routing stages as every other log
 * event and honors the per-status {@code *_OUT_PUT} toggles
 * (denied mutations carry {@link LogStatus#WARNING} and are gated by
 * {@code WARNING_OUT_PUT} like before).
 *
 * <p>{@link #getData()}-side marker: interceptors, processors and
 * router-internal policy distinguish registry-operation events from
 * routine log events via {@code event.getData() instanceof
 * RegistryOperationEvent} — {@code route()} itself takes no route
 * hint (review-ur-11), per-event targeting is router-internal policy.
 *
 * <p>The payload is deliberately lean: identifiers and outcomes only,
 * never the stored entry object — registry entries can hold live
 * payloads (for example {@code char[]} secrets) that must not leak
 * into log sinks. {@link #isDataOutput()} on the carrying
 * {@code LogEvent} stays {@code false} so the routed line remains
 * byte-identical to the pre-ur-13 output; the structured fields are
 * for pipeline consumers (audit interceptors), not console dumps.
 *
 * @since 2.0.0-beta
 */
public final class RegistryOperationEvent {

    // VARIABLES
    private final String REGISTRY_ID;
    private final RegistryOperationKind OPERATION;
    private final String ENTRY_ID;
    private final String OWNER;
    private final RegistryEntryState ENTRY_STATE;
    private final RegistryLockState LOCK_STATE;
    private final String DETAIL;
    private final boolean SUCCESS;
    private final LogStatus LOG_STATUS;

    // CONSTRUCTORS
    public RegistryOperationEvent(
        String registryId,
        RegistryOperationKind operation,
        String entryId,
        String owner,
        RegistryEntryState entryState,
        RegistryLockState lockState,
        String detail,
        boolean success,
        LogStatus logStatus
    ) {
        this.REGISTRY_ID = registryId;
        this.OPERATION = operation;
        this.ENTRY_ID = entryId;
        this.OWNER = owner;
        this.ENTRY_STATE = entryState;
        this.LOCK_STATE = lockState;
        this.DETAIL = detail;
        this.SUCCESS = success;
        this.LOG_STATUS = logStatus;
    }

    // GETTERS & SETTERS
    public String getRegistryId() { return this.REGISTRY_ID; }
    public RegistryOperationKind getOperation() { return this.OPERATION; }

    // human identifier of the mutated entry: the type name for TYPED_*
    // operations, the key for KEYED_* operations, the affected registry
    // id for registry-of-registries operations; null for registry-wide
    // transitions without an entry subject
    public String getEntryId() { return this.ENTRY_ID; }

    // caller-supplied ownership recorded verbatim into the entry
    // metadata; null for operations that carry no owner
    public String getOwner() { return this.OWNER; }

    // resulting entry state when the outcome determines it: ACTIVE after
    // a successful register/replace, REMOVED after a successful remove;
    // null for failed outcomes and non-entry operations
    public RegistryEntryState getEntryState() { return this.ENTRY_STATE; }

    // resulting lock state for successful lock transitions; null for
    // every other operation and for rejected transitions
    public RegistryLockState getLockState() { return this.LOCK_STATE; }

    // free-text audit detail (batch size, token binding, denial reason);
    // may be null
    public String getDetail() { return this.DETAIL; }

    // outcome mirrors the carrying LogEvent: success flag and severity
    public boolean isSuccess() { return this.SUCCESS; }
    public LogStatus getLogStatus() { return this.LOG_STATUS; }

}
