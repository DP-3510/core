package core.loaders.remote.secrets;
// java
import java.net.http.HttpClient;
import java.net.http.HttpResponse;
// spring
import com.fasterxml.jackson.databind.JsonNode;
// own
import core.tools.debugging.ProcessingResult;
import core.tools.debugging.ProcessingResult.LogStatus;
import core.tools.adapters.VaultServerAddapter;
import core.configs.NetworkConfigurations;
import core.configs.VaultConfigurations;
import core.configs.ClientsConfigurations;
import core.main.ModuleManager;
import core.secrets.SecretManager;

public class NetworkSecretsLoader {
    
    private HttpResponse<String> response;
    private JsonNode dataNode;

    private HttpClient setClient() {
        ClientsConfigurations clientsConfigurations = ModuleManager.getClientsConfigurations();
        
        if (clientsConfigurations == null)
            return null;

        if (ModuleManager.getCustomHttpClient() == null && ModuleManager.getTrustEveryOneHttpClient() == null)
            return null;

        HttpClient httpClient = ModuleManager.getCustomHttpClient();

        if (httpClient == null)
            httpClient = ModuleManager.getTrustEveryOneHttpClient();

        return httpClient;
    }

    private ProcessingResult readResponse(JsonNode dataNode) {
        try {
            if (response.statusCode() != 200) {                
                return ProcessingResult.error(LogStatus.ERROR,"Failed retrive data from Vault.");
            }

            if (dataNode.isMissingNode()) {                
                return ProcessingResult.error(LogStatus.ERROR,"Vault response doesn't contain the [/data/data] node.");
            }

            this.dataNode = dataNode;
            return ProcessingResult.success(LogStatus.INFO, "Vault`s response contain data.");
        } 
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION,"Failed read response from Vault", e);
        }
    }

    private String requireText(JsonNode node, String key) {
        JsonNode value = node.get(key);
        if (value == null || value.isNull()) {
            ProcessingResult.error(LogStatus.ERROR,"Missing secret [" + key + "] in Vault response.");
            return "";
        }
        return value.asText();
    }

    private void putSecrets() {
        SecretManager secretManager = ModuleManager.getSecreManager();

        secretManager.put("KEY_STORE_PWD", requireText(dataNode, "KEY_STORE_PWD").toCharArray());
        secretManager.put("TRUST_STORE_PWD", requireText(dataNode, "TRUST_STORE_PWD").toCharArray());
    }

    public void processing() {
        try {
            NetworkConfigurations networkConfigurations = ModuleManager.getNetworkConfigurations();
            VaultConfigurations vaultConfigurations = ModuleManager.getVaultConfigurations();

            if (networkConfigurations != null && networkConfigurations.SSL_ENABLED) {

                if (vaultConfigurations != null || !vaultConfigurations.VAULT_USE) {
                    ProcessingResult.error(LogStatus.ERROR, "Vault usage is signed as false.");
                    return;
                }

                SecretManager secretManager = ModuleManager.getSecreManager();

                if (secretManager.exist("NTW_VAULT_SECRET_PATH") && secretManager.exist("NTW_VAULT_SECRET_TOKEN")) {
                    VaultServerAddapter vaultServerAdapter = new VaultServerAddapter();

                    ProcessingResult<JsonNode> fetchSecretResult = 
                    vaultServerAdapter.fetchSecrets(setClient(), secretManager, "NTW_VAULT_SECRET_PATH", "NTW_VAULT_SECRET_TOKEN");

                    if (!fetchSecretResult.getSuccess())
                        return;

                    if (readResponse(fetchSecretResult.getData()).getSuccess()) 
                        putSecrets();                    
                    
                    secretManager.remove("NTW_VAULT_SECRET_PATH");
                    secretManager.remove("NTW_VAULT_SECRET_TOKEN");                    
                }
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while loading network secrets", e);
        }
    }    
}