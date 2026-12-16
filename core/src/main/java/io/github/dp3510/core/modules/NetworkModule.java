package io.github.dp3510.core.modules;
// java
// mvn
// own
import io.github.dp3510.core.interfaces.configuration.LxConfigurableInt;

public class NetworkModule implements LxConfigurableInt {
    
    public final int APP_PORT;
    
    public final boolean SSL_ENABLED;
    public final String SSL_CONTEXT_NAME;
    
    public final String TLS_VERSION;
    public final boolean mTLS_ENABLED;
    
    public final String KEY_STORE_PATH;
    public final String KEY_STORE_TYPE;
    
    public final String TRUST_STORE_PATH;
    public final String TRUST_STORE_TYPE;
    
    public final String KEY_STORE_ALIAS;

    public final boolean ARE_SET;

    public NetworkModule() {
        this.APP_PORT = 0;
        this.SSL_ENABLED = false;
        this.SSL_CONTEXT_NAME = "not-set";

        this.TLS_VERSION = "not-set";
        this.mTLS_ENABLED = false;

        this.KEY_STORE_PATH = "not-set";
        this.KEY_STORE_TYPE = "not-set";

        this.TRUST_STORE_PATH = "not-set";
        this.TRUST_STORE_TYPE = "not-set";

        this.KEY_STORE_ALIAS = "not-set";
        
        this.ARE_SET = false;
    }

    public NetworkModule(
        int APP_PORT, 
        boolean SSL_ENABLED, 
        String SSL_CONTEXT_NAME,
        
        String TLS_VERSION, 
        boolean mTLS_ENABLED, 
        
        String KEY_STORE_PATH, 
        String KEY_STORE_TYPE,
        
        String TRUST_STORE_PATH, 
        String TRUST_STORE_TYPE, 
        
        String KEY_STORE_ALIAS
    ) {
        this.APP_PORT = APP_PORT;
        this.SSL_ENABLED = SSL_ENABLED;
        this.SSL_CONTEXT_NAME = SSL_CONTEXT_NAME;

        this.TLS_VERSION = TLS_VERSION;
        this.mTLS_ENABLED = mTLS_ENABLED;

        this.KEY_STORE_PATH = KEY_STORE_PATH;
        this.KEY_STORE_TYPE = KEY_STORE_TYPE;

        this.TRUST_STORE_PATH = TRUST_STORE_PATH;
        this.TRUST_STORE_TYPE = TRUST_STORE_TYPE;

        this.KEY_STORE_ALIAS = KEY_STORE_ALIAS;
        
        this.ARE_SET = true;
    }
}