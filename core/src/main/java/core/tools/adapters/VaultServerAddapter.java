package core.tools.adapters;
// java
import java.net.http.HttpClient;
// mvn
import com.fasterxml.jackson.databind.JsonNode;
// own
import core.secrets.SecretManager;
import core.tools.debugging.ProcessingResult;

@Deprecated(since = "1.4.5", forRemoval = true)
public class VaultServerAddapter extends VaultServerAdapter {

    public VaultServerAddapter() {
        super();
    }

    @Override
    public ProcessingResult<JsonNode> fetchSecrets(
        HttpClient client,
        SecretManager secretManager,
        String fullPathKey,
        String tokenKey
    ) {
        return super.fetchSecrets(client, secretManager, fullPathKey, tokenKey);
    }
}
