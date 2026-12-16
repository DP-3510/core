package io.github.dp3510.core.interfaces.lifecycle;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

// app-activity signal contract — the listener/notification layer over the
// IS_APP_ACTIVE flag; the flag itself remains the single source of truth,
// this contract adds subscription and programmatic activation/deactivation
public interface LxAppActivityInt {

    public boolean isAppActive();

    // returns the subscription id
    public ProcessingResult<String> subscribe(
        LxAppActivityListenerInt listener
    );

    public ProcessingResult<Boolean> unsubscribe(
        String subscriptionId
    );

    // programmatic stop path (used by the $ stop command path)
    public ProcessingResult<Boolean> requestDeactivation(
        String reason
    );

    public ProcessingResult<Boolean> requestActivation();
}
