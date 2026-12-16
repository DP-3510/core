package io.github.dp3510.core.interfaces.environment;
// java
import java.net.http.HttpClient;
// mvn
import tools.jackson.databind.JsonNode;
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

public interface LxRemoteSecretsSourceInt {

    public ProcessingResult<JsonNode> fetchSecrets(
        HttpClient client,
        LxSecretStoreInt secretManager,
        String fullPathKey,
        String tokenKey
    );
}
