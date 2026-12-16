package io.github.dp3510.core.interfaces.lifecycle;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

/**
 * App-activity signal contract — the listener/notification layer over the
 * {@code IS_APP_ACTIVE} flag; the flag itself remains the single source of
 * truth, this contract adds subscription and programmatic
 * activation/deactivation.
 *
 * <p>Implemented by {@code AppActivityControllerModule}. The current
 * implementation notifies listeners synchronously on the calling thread;
 * listeners must therefore be non-blocking (see
 * {@link LxAppActivityListenerInt}).
 *
 * @since 2.0.0-beta
 */
public interface LxAppActivityInt {

    /**
     * @return {@code true} while the application is in the active state
     */
    public boolean isAppActive();

    /**
     * Subscribes a listener to app-activity changes.
     *
     * @param listener the listener to subscribe; must not be {@code null}
     * @return the subscription id on success; an error
     *         {@link ProcessingResult} on invalid arguments
     */
    public ProcessingResult<String> subscribe(
        LxAppActivityListenerInt listener
    );

    /**
     * Removes a previously created subscription.
     *
     * @param subscriptionId the id returned by {@link #subscribe}
     * @return {@code true} when the subscription was removed; an error
     *         {@link ProcessingResult} (WARNING) when the id is unknown
     */
    public ProcessingResult<Boolean> unsubscribe(
        String subscriptionId
    );

    /**
     * Programmatic stop path (used by the {@code $ stop} command path).
     *
     * @param reason human-readable reason recorded for listeners
     * @return {@code true} when the deactivation was applied; an error
     *         {@link ProcessingResult} on failure
     */
    public ProcessingResult<Boolean> requestDeactivation(
        String reason
    );

    /**
     * Programmatically re-activates the application after a deactivation.
     *
     * @return {@code true} when the activation was applied; an error
     *         {@link ProcessingResult} on failure
     */
    public ProcessingResult<Boolean> requestActivation();
}
