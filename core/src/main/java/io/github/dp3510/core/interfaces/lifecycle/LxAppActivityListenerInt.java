package io.github.dp3510.core.interfaces.lifecycle;
// java
// mvn
// own

/**
 * App-activity listener contract kept minimal; implementations MUST NOT
 * block — they are expected to set flags / cancel tokens only.
 *
 * <p>The callback is invoked synchronously by the app-activity controller
 * on the thread that triggered the activity change.
 *
 * @since 2.0.0-beta
 */
public interface LxAppActivityListenerInt {

    /**
     * Called when the app-activity state changes.
     *
     * @param active the new activity state
     * @param reason human-readable reason for the change, may be
     *        {@code null}
     */
    public void onAppActivityChanged(
        boolean active,
        String reason
    );
}
