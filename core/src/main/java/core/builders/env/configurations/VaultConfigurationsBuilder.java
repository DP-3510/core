package core.builders.env.configurations;
// java
// spring
// own
import core.tools.debugging.ProcessingResult;
import core.tools.debugging.ProcessingResult.LogStatus;
import core.tools.Parse;
import core.configs.VaultConfigurations;

public class VaultConfigurationsBuilder {

    private VaultConfigurations tryToBuild() {
        ProcessingResult<Boolean> vaultUseResult = Parse.toBoolean("VAULT_USE", System.getenv("VAULT_USE"));
        
        ProcessingResult<String> vaultProtocolResult = Parse.toString("VAULT_PROTOCOL", System.getenv("VAULT_PROTOCOL"));
        ProcessingResult<String> vaultHostResult = Parse.toString("VAULT_HOST", System.getenv("VAULT_HOST"));
        ProcessingResult<Integer> vaultPortResult = Parse.toPort("VAULT_PORT", System.getenv("VAULT_PORT"));
        
        if (vaultUseResult.getSuccess() && 
            vaultProtocolResult.getSuccess() && 
            vaultHostResult.getSuccess() && 
            vaultPortResult.getSuccess()
        )
            return new VaultConfigurations(
                vaultUseResult.getData(), 
                vaultProtocolResult.getData(), 
                vaultHostResult.getData(), 
                vaultPortResult.getData()
            );

        return null;
    }

    public ProcessingResult<VaultConfigurations> processing() {
        try {
            VaultConfigurations VAULT_CONFIGURATIONS = tryToBuild();
            
            if (VAULT_CONFIGURATIONS == null)
                return ProcessingResult.error(LogStatus.ERROR, "Failed built VAULT_CONFIGURATIONS module.");

            return ProcessingResult.success(LogStatus.INFO, "VAULT_CONFIGURATIONS module was built successfully.", VAULT_CONFIGURATIONS);

        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building VAULT_CONFIGURATIONS module", e);
        }
    }
}
