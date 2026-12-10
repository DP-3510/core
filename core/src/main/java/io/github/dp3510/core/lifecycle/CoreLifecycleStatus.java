package io.github.dp3510.core.lifecycle;
// java
import java.time.ZonedDateTime;
// mvn
// own

public final class CoreLifecycleStatus {

    private final CoreLifecycleState STATE;
    private final String MESSAGE;
    private final ZonedDateTime CREATED_AT;

    public CoreLifecycleStatus(
        CoreLifecycleState state,
        String message
    ) {
        this.STATE = state == null ? CoreLifecycleState.NOT_STARTED : state;
        this.MESSAGE = message == null ? "not-set" : message;
        this.CREATED_AT = ZonedDateTime.now();
    }

    public CoreLifecycleState getState() { return this.STATE; }
    public String getMessage() { return this.MESSAGE; }
    public ZonedDateTime getCreatedAt() { return this.CREATED_AT; }
}
