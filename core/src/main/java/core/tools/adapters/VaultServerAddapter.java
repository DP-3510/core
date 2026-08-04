package core.tools.adapters;
// java
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
// mvn
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
// own
import core.tools.debugging.ProcessingResult;
import core.tools.debugging.ProcessingResult.LogStatus;
import core.configs.VaultConfigurations;
import core.main.ModuleManager;
import core.secrets.SecretManager;


public class VaultServerAddapter {

    public ProcessingResult<JsonNode> fetchSecrets(
            HttpClient httpClient,
            SecretManager secretManager,
            String fullPathKey,
            String tokenKey
    ) {

        VaultConfigurations vaultConfigurations = ModuleManager.getVaultConfigurations();
        ObjectMapper objectMapper = ModuleManager.getObjectMapper();

        if (httpClient == null)
            return ProcessingResult.error(LogStatus.ERROR,
                    "Can`t fetch vault secrets, httpClient is null.");

        if (objectMapper == null)
            return ProcessingResult.error(LogStatus.ERROR,
                    "Can`t fetch vault secret, objectMapper is null.");

        if (vaultConfigurations == null)
            return ProcessingResult.error(LogStatus.ERROR,
                    "Can`t fetch vault secret, VAULT_CONFIGURATIONS module is null.");

        if (!vaultConfigurations.VAULT_USE)
            return ProcessingResult.error(LogStatus.WARNING,
                    "Current VAULT_CONFIGURATIONS module doesn`t support vault interaction.");

        if (secretManager == null)
            return ProcessingResult.error(LogStatus.ERROR,
                    "Can`t fetch vault secret, vaultSecretManager is null.");

        final JsonNode[] result = new JsonNode[1];
        final boolean[] ok = new boolean[1];

        secretManager.use(fullPathKey, new SecretManager.SecretAction() {
            @Override
            public void execute(char[] token) {

                secretManager.use(tokenKey, new SecretManager.SecretAction() {
                    @Override
                    public void execute(char[] path) {

                        try {
                            String currentUri =
                                vaultConfigurations.VAULT_ADDR + new String(path);

                            HttpRequest request = HttpRequest.newBuilder()
                                .uri(new URI(currentUri))
                                .header("X-Vault-Token", new String(token))
                                .GET()
                            .build();

                            HttpResponse<String> response = httpClient.send(request, BodyHandlers.ofString());

                            if (response.statusCode() != 200) {
                                ok[0] = false;
                                return;
                            }

                            JsonNode dataNode = objectMapper.readTree(response.body()).at("/data/data");

                            result[0] = dataNode;
                            ok[0] = true;

                        } catch (Exception e) {
                            ok[0] = false;
                        }
                    }
                });
            }
        });

        if (!ok[0] || result[0] == null)
            return ProcessingResult.error(LogStatus.ERROR,"Failed send request to vault status code [unknown].");

        return ProcessingResult.success(LogStatus.INFO, "Secrets were fetched successfully.", result[0]);
    }
}