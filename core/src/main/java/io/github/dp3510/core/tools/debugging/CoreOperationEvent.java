package io.github.dp3510.core.tools.debugging;
// java
// mvn
// core
// sdk
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

/**
 * Structured core-management log event of the universal logging
 * pipeline (section 03 D7): the {@code data} payload carried by the
 * {@code LogEvent} emitted for EVERY non-registry, non-token core
 * infrastructure management outcome — module-registry facade
 * mutations, fixed-root stores, lifecycle/bootstrap state changes,
 * shutdown steps and root-protection denials.
 *
 * <p>The event is emitted AFTER the caller's monitor is released —
 * the DeferredResult-release invariant (T-0002) — through
 * {@code LogOutputModule.emitEvent}, so it flows through the same
 * interception -> processing -> routing stages as every other log
 * event. Unlike routine {@code ProcessingResult} emissions it always
 * carries {@link LogEventCategory#CORE}: the dedicated CORE-event
 * channel config gates display, never the per-status {@code *_OUT_PUT}
 * toggles, and the event is created regardless of display config.
 *
 * <p>{@link LogEvent#getData()}-side marker: interceptors, processors
 * and router-internal policy distinguish core-management events from
 * routine log events via {@code event.getData() instanceof
 * CoreOperationEvent} — {@code route()} itself takes no route hint,
 * per-event targeting is router-internal policy.
 *
 * <p>The payload is deliberately lean: the operation kind, a subject
 * identifier (module type name, module key, registry id or lifecycle
 * state) and a free-text detail — never module instances, registry
 * entries or any secret material (same discipline as
 * {@code RegistryOperationEvent}'s no-entry-object rule). Secret
 * fields are {@code char[]} by contract and must never be interpolated
 * into {@link #getDetail()}. {@link LogEvent#isDataOutput()} on the
 * carrying {@code LogEvent} stays {@code false} so the routed line
 * remains byte-identical to the pre-migration output; the structured
 * fields are for pipeline consumers (audit interceptors), not console
 * dumps.
 *
 * @since 2.0.0-beta
 */
public final class CoreOperationEvent {

    // VARIABLES
    private final CoreOperationKind KIND;
    private final String SUBJECT;
    private final String DETAIL;
    private final boolean SUCCESS;
    private final LogStatus LOG_STATUS;

    // CONSTRUCTORS
    public CoreOperationEvent(
        CoreOperationKind kind,
        String subject,
        String detail,
        boolean success,
        LogStatus logStatus
    ) {
        this.KIND = kind;
        this.SUBJECT = subject;
        this.DETAIL = detail;
        this.SUCCESS = success;
        this.LOG_STATUS = logStatus;
    }

    // GETTERS & SETTERS
    public CoreOperationKind getKind() { return this.KIND; }

    // human identifier of the affected management subject: the module
    // type name for typed placements, the module key for keyed/fixed-root
    // operations, the registry id or lifecycle state name otherwise;
    // may be null for subject-less announcements
    public String getSubject() { return this.SUBJECT; }

    // free-text audit detail (denial reason, step name, batch size);
    // may be null — must never carry secret material
    public String getDetail() { return this.DETAIL; }

    // outcome mirrors the carrying LogEvent: success flag and severity
    public boolean isSuccess() { return this.SUCCESS; }
    public LogStatus getLogStatus() { return this.LOG_STATUS; }

}
