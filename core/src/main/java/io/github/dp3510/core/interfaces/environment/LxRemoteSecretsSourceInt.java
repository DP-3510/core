package io.github.dp3510.core.interfaces.environment;
// java
import java.net.http.HttpClient;
// mvn
import tools.jackson.databind.JsonNode;
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

/**
 * Remote secrets source contract: fetches a secrets payload (for example
 * from Vault or a config service) as a {@link JsonNode} tree using a
 * caller-supplied {@link HttpClient} and authenticating through the secret
 * store.
 *
 * <p>Implementations resolve the endpoint address from {@code fullPathKey}
 * and the access token from {@code tokenKey} via the provided
 * {@link LxSecretStoreInt}; the credentials are read through the
 * secret-safe {@code openHandle} mechanism (an {@code LxSecretHandleInt}
 * destroyed after use), never as a plain string.
 *
 * @since 2.0.0-beta
 */
public interface LxRemoteSecretsSourceInt {

    /**
     * Fetches the remote secrets document.
     *
     * @param client the {@link HttpClient} to use for the request
     * @param secretManager the secret store resolving {@code tokenKey}
     * @param fullPathKey environment key holding the full remote path to
     *        the secrets document
     * @param tokenKey environment key holding the access token used for
     *        authentication
     * @return the secrets payload as a {@link JsonNode}; an error
     *         {@link ProcessingResult} on transport, parsing or
     *         authentication failure
     */
    public ProcessingResult<JsonNode> fetchSecrets(
        HttpClient client,
        LxSecretStoreInt secretManager,
        String fullPathKey,
        String tokenKey
    );
}
