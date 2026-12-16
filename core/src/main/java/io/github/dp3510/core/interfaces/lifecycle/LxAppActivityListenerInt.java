package io.github.dp3510.core.interfaces.lifecycle;
// java
// mvn
// own

// app-activity listener contract kept minimal; implementations must not
// block — they set flags / cancel tokens
public interface LxAppActivityListenerInt {

    public void onAppActivityChanged(
        boolean active,
        String reason
    );
}
