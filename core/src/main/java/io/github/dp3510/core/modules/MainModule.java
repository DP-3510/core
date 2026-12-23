package io.github.dp3510.core.modules;
// java
// mvn
// own
import io.github.dp3510.core.interfaces.configuration.LxConfigurableInt;
import io.github.dp3510.core.core.CoreVersion;

public class MainModule implements LxConfigurableInt {

    public final String CORE_VERSION = CoreVersion.get();

    public volatile boolean CORE_AUTO_START;
    public volatile boolean IS_APP_ACTIVE;

    public final String APP_NAME;
    public final boolean FAILSAFE_MODE;
    // MAIN_MODULE_NEVER_TERMINATE_MODE parsed once at build time (audit B6a);
    // read by CoreStarterModule and ShutdownControllerModule instead of an
    // ad-hoc call-time env read so the effective value is visible in stats
    public final boolean NEVER_TERMINATE_MODE;

    public final boolean ARE_SET;

    public MainModule() {
        this.CORE_AUTO_START = false;
        this.IS_APP_ACTIVE = false;

        this.APP_NAME = "not-set";
        this.FAILSAFE_MODE = false;
        this.NEVER_TERMINATE_MODE = false;

        this.ARE_SET = false;
    }

    public MainModule(
        boolean CORE_AUTO_START,
        boolean IS_APP_ACTIVE,
        String APP_NAME
    ) {
        this(CORE_AUTO_START, IS_APP_ACTIVE, APP_NAME, false);
    }

    public MainModule(
        boolean CORE_AUTO_START,
        boolean IS_APP_ACTIVE,
        String APP_NAME,
        boolean FAILSAFE_MODE
    ) {
        this(CORE_AUTO_START, IS_APP_ACTIVE, APP_NAME, FAILSAFE_MODE, false);
    }

    public MainModule(
        boolean CORE_AUTO_START,
        boolean IS_APP_ACTIVE,
        String APP_NAME,
        boolean FAILSAFE_MODE,
        boolean NEVER_TERMINATE_MODE
    ) {
        this.CORE_AUTO_START = CORE_AUTO_START;
        this.IS_APP_ACTIVE = IS_APP_ACTIVE;

        this.APP_NAME = APP_NAME;
        this.FAILSAFE_MODE = FAILSAFE_MODE;
        this.NEVER_TERMINATE_MODE = NEVER_TERMINATE_MODE;

        this.ARE_SET = true;
    }
}