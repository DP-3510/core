package io.github.dp3510.core.configs;
// java
// mvn
// own
import io.github.dp3510.core.tools.CoreVersion;

public class MainConfigurations {

    public final String CORE_VERSION = CoreVersion.get();
    
    public volatile boolean CORE_AUTO_START;
    public volatile boolean IS_APP_ACTIVE;

    public final String APP_NAME;

    public final boolean ARE_SET;

    public MainConfigurations() {
        this.CORE_AUTO_START = false;
        this.IS_APP_ACTIVE = false;

        this.APP_NAME = "not-set";
        
        this.ARE_SET = false;
    }

    public MainConfigurations(
        boolean CORE_AUTO_START, 
        boolean IS_APP_ACTIVE, 
        String APP_NAME
    ) {
        this.CORE_AUTO_START = CORE_AUTO_START;
        this.IS_APP_ACTIVE = IS_APP_ACTIVE;

        this.APP_NAME = APP_NAME;
        
        this.ARE_SET = true;
    }
}