package io.github.dp3510.core.interfaces.secrets;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

/**
 * Data/secrets loading orchestration contract: runs the variables and
 * remote loading steps for plain data and for secrets.
 *
 * <p>Implemented by {@code DataLoadControllerModule}. The core-level
 * implementation of {@link #loadVarData()} and
 * {@link #loadRemoteData()} is a no-op success — the core has no
 * variables or remote data of its own; the hooks exist for upper layers
 * to override. {@link #loadVarSecrets()} loads network secrets from the
 * variables; {@link #loadRemoteSecrets()} loads Vault secret coordinates
 * and then remote network secrets.
 *
 * @since 1.5.0
 */
public interface LxDataLoadControllerInt {

    /**
     * Loads plain data from the process variables.
     *
     * @return {@code true} on success; the core implementation always
     *         succeeds as a no-op
     */
    public ProcessingResult<Boolean> loadVarData();

    /**
     * Loads plain data from a remote source.
     *
     * @return {@code true} on success; the core implementation always
     *         succeeds as a no-op
     */
    public ProcessingResult<Boolean> loadRemoteData();

    /**
     * Loads secrets from the process variables (network credentials).
     *
     * @return {@code true} when all variable secrets were loaded; an
     *         error {@link ProcessingResult} when a loader failed
     */
    public ProcessingResult<Boolean> loadVarSecrets();

    /**
     * Loads secrets from remote sources: first Vault secret coordinates,
     * then remote network secrets.
     *
     * @return {@code true} when all remote secrets were loaded; an error
     *         {@link ProcessingResult} when a loader failed
     */
    public ProcessingResult<Boolean> loadRemoteSecrets();
}
