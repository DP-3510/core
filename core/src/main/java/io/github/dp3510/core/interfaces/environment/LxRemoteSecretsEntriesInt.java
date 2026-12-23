package io.github.dp3510.core.interfaces.environment;
// java
import java.net.http.HttpClient;
import java.util.List;
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

/**
 * Remote secrets entries contract (secret-zero s1): fetches a secrets
 * payload (for example from Vault) as a list of {@link RemoteSecretEntry}
 * carriers whose secret values are wipeable {@code char[]} — never
 * {@code String}-materialized {@link tools.jackson.databind.JsonNode}
 * values.
 *
 * <p>This is the String-minimizing sibling of
 * {@link LxRemoteSecretsSourceInt}: the response body travels as
 * {@code byte[]}, secret field values are copied out of the streaming
 * JSON parser directly into caller-owned {@code char[]}, and request
 * {@code String}s (URI + token header) are the only accepted residual,
 * held solely inside the immutable {@link HttpRequest} for the duration
 * of one send attempt.
 *
 * <p>Implementations resolve the endpoint address from {@code fullPathKey}
 * and the access token from {@code tokenKey} via the provided
 * {@link LxSecretStoreInt}; the credentials are read through the
 * secret-safe {@code openHandle} mechanism (an {@code LxSecretHandleInt}
 * destroyed after use), never as a plain string.
 *
 * @since 2.0.0
 */
public interface LxRemoteSecretsEntriesInt {

    /**
     * Fetches the remote secrets document as wipeable entries.
     *
     * @param client the {@link HttpClient} to use for the request
     * @param secretManager the secret store resolving {@code tokenKey}
     * @param fullPathKey environment key holding the full remote path to
     *        the secrets document
     * @param tokenKey environment key holding the access token used for
     *        authentication
     * @return the secret entries; the result data is {@code null} when the
     *         remote document does not contain the secrets object node
     *         (the Vault {@code /data/data} equivalent) — callers MUST
     *         distinguish "node absent" ({@code null} data) from "node
     *         present but empty" (empty list). Every returned entry's
     *         {@code char[]} is owned by the caller, which MUST wipe all
     *         entries (including unused/extra ones) after use; an error
     *         {@link ProcessingResult} is returned on transport, parsing
     *         or authentication failure
     */
    public ProcessingResult<List<RemoteSecretEntry>> fetchSecretEntries(
        HttpClient client,
        LxSecretStoreInt secretManager,
        String fullPathKey,
        String tokenKey
    );
}
