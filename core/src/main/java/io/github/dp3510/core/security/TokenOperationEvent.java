package io.github.dp3510.core.security;
// java
// mvn
// own
import io.github.dp3510.core.interfaces.security.SecurityTokenState;
import io.github.dp3510.core.tools.debugging.LogEvent;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

/**
 * Structured token-operation log event of the universal logging
 * pipeline (AUD-002 D-SEC-7): the {@code data} payload carried by the
 * {@code LogEvent} emitted for EVERY token lifecycle outcome —
 * issuance, type registration, validation success/denial, revocation,
 * expiration (lazy or swept) and single-use consumption.
 *
 * <p>The event is emitted AFTER the token-store monitor
 * ({@code TOKEN_LOCK}) is released — the DeferredResult-release
 * invariant (T-0002) — through {@code LogOutputModule.emitEvent}, so
 * it flows through the same interception -> processing -> routing
 * stages as every other log event and honors the per-status
 * {@code *_OUT_PUT} toggles (denied validations carry
 * {@link LogStatus#WARNING}/{@link LogStatus#SECURITY} and are gated
 * by the matching toggles like before).
 *
 * <p>{@link LogEvent#getData()}-side marker: interceptors, processors
 * and router-internal policy distinguish token-operation events from
 * routine log events via {@code event.getData() instanceof
 * TokenOperationEvent} — {@code route()} itself takes no route hint
 * (review-ur-11 precedent), per-event targeting is router-internal
 * policy.
 *
 * <p>The payload is deliberately lean: identifiers and outcomes only,
 * never the secret material and never the token handle or record
 * object — tokens carry {@code char[]} proof material that must not
 * leak into log sinks (same discipline as
 * {@code RegistryOperationEvent}'s no-entry-object rule). Secret
 * fields are {@code char[]} by contract and {@code String} secrets
 * must never be created for comparison or transfer; this event adds
 * no secret-carrying field of any kind. {@link LogEvent#isDataOutput()}
 * on the carrying {@code LogEvent} stays {@code false} so the routed
 * line remains byte-identical to the pre-event output; the structured
 * fields are for pipeline consumers (audit interceptors), not console
 * dumps.
 *
 * @since 2.0.0-beta
 */
public final class TokenOperationEvent {

    // VARIABLES
    private final String TOKEN_ID;
    private final String TOKEN_TYPE_ID;
    private final String OWNER;
    private final String TARGET_SECURITY_ID;
    private final SecurityTokenState TOKEN_STATE;
    private final TokenOperationKind OPERATION;
    private final String DETAIL;
    private final boolean SUCCESS;
    private final LogStatus LOG_STATUS;

    // CONSTRUCTORS
    public TokenOperationEvent(
        String tokenId,
        String tokenTypeId,
        String owner,
        String targetSecurityId,
        SecurityTokenState tokenState,
        TokenOperationKind operation,
        String detail,
        boolean success,
        LogStatus logStatus
    ) {
        this.TOKEN_ID = tokenId;
        this.TOKEN_TYPE_ID = tokenTypeId;
        this.OWNER = owner;
        this.TARGET_SECURITY_ID = targetSecurityId;
        this.TOKEN_STATE = tokenState;
        this.OPERATION = operation;
        this.DETAIL = detail;
        this.SUCCESS = success;
        this.LOG_STATUS = logStatus;
    }

    // GETTERS & SETTERS
    public String getTokenId() { return this.TOKEN_ID; }
    public String getTokenTypeId() { return this.TOKEN_TYPE_ID; }

    // caller-supplied ownership recorded verbatim at issuance; null
    // for operations that carry no owner (type registration)
    public String getOwner() { return this.OWNER; }

    // security id of the bound target the operation was authorized
    // against or denied for; null for operations without a target
    // subject (issuance, type registration, sweeps)
    public String getTargetSecurityId() { return this.TARGET_SECURITY_ID; }

    // resulting token state when the outcome determines it: ACTIVE
    // after issuance/validation, REVOKED after revoke/consume, EXPIRED
    // after expiration; null for failed outcomes and operations that
    // carry no state transition
    public SecurityTokenState getTokenState() { return this.TOKEN_STATE; }

    public TokenOperationKind getOperation() { return this.OPERATION; }

    // free-text audit detail (denial reason, sweep batch size, consume
    // marker); may be null — must never carry secret material
    public String getDetail() { return this.DETAIL; }

    // outcome mirrors the carrying LogEvent: success flag and severity
    public boolean isSuccess() { return this.SUCCESS; }
    public LogStatus getLogStatus() { return this.LOG_STATUS; }

}
