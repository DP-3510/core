package io.github.dp3510.core.modules;
// java
// mvn
// own
import io.github.dp3510.core.interfaces.configuration.LxConfigurableInt;

public class VaultModule implements LxConfigurableInt {
    
    public final boolean VAULT_USE;
    
    public final String VAULT_PROTOCOL;
    public final String VAULT_HOST;
    public final int VAULT_PORT;
    public final String VAULT_ADDR;

    public final boolean ARE_SET;

    public VaultModule() {
        this.VAULT_USE = false;

        this.VAULT_PROTOCOL = "not-set";
        this.VAULT_HOST = "not-set";
        this.VAULT_PORT = 0;

        this.VAULT_ADDR = 
        this.VAULT_PROTOCOL + "://" +
        this.VAULT_HOST + ":" +
        this.VAULT_PORT;
        
        this.ARE_SET = false;
    }

    public VaultModule(
        boolean VAULT_USE,
        String VAULT_PROTOCOL,
        String VAULT_HOST,
        int VAULT_PORT
    ) {
        this.VAULT_USE = VAULT_USE;

        this.VAULT_PROTOCOL = VAULT_PROTOCOL;
        this.VAULT_HOST = VAULT_HOST;
        this.VAULT_PORT = VAULT_PORT;

        this.VAULT_ADDR = 
        this.VAULT_PROTOCOL + "://" +
        this.VAULT_HOST + ":" +
        this.VAULT_PORT;
        
        this.ARE_SET = true;
    }
}