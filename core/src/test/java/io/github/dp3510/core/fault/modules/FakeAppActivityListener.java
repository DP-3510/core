package io.github.dp3510.core.fault.modules;
// java
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
// mvn
// own
import io.github.dp3510.core.fault.FaultPolicy;
import io.github.dp3510.core.interfaces.lifecycle.LxAppActivityListenerInt;

// mat-09a fault-injection harness — LxAppActivityListenerInt fake:
// records every activity change and optionally injects a fault through
// a FaultPolicy (propagated via sneakyThrow, so checked Exceptions work).
public final class FakeAppActivityListener implements LxAppActivityListenerInt {

    // VARIABLES
    private final List<Boolean> ACTIVE_CHANGES;
    private final List<String> REASONS;
    private volatile FaultPolicy faultPolicy;

    // CONSTRUCTORS
    public FakeAppActivityListener(

    ) {
        this.ACTIVE_CHANGES = new CopyOnWriteArrayList<>();
        this.REASONS = new CopyOnWriteArrayList<>();
    }

    // FAULT HOOKS
    public void setFaultPolicy(
        FaultPolicy policy
    ) {
        this.faultPolicy = policy;
    }

    // RECORDING
    public List<Boolean> getActiveChanges() {
        return this.ACTIVE_CHANGES;
    }

    public List<String> getReasons() {
        return this.REASONS;
    }

    // LxAppActivityListenerInt
    @Override
    public void onAppActivityChanged(
        boolean active,
        String reason
    ) {
        FaultPolicy policy = this.faultPolicy;
        if (policy != null && policy.shouldFire())
            FaultPolicy.sneakyThrow(policy.createThrowable());

        this.ACTIVE_CHANGES.add(active);
        this.REASONS.add(reason);
    }
}
