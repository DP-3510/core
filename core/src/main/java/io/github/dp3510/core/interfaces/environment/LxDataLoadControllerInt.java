package io.github.dp3510.core.interfaces.environment;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

/**
 * Data/secrets loading orchestration contract: runs the environment and
 * remote loading steps for plain data and for secrets.
 *
 * <p>Implemented by {@code DataLoadControllerModule}. The core-level
 * implementation of {@link #loadEnvData()} and
 * {@link #loadRemoteData()} is a no-op success — the core has no
 * environment or remote data of its own; the hooks exist for upper layers
 * to override. {@link #loadEnvSecrets()} loads network secrets from the
 * environment; {@link #loadRemoteSecrets()} loads Vault secret coordinates
 * and then remote network secrets.
 *
 * @since 1.5.0
 */
public interface LxDataLoadControllerInt {

    /**
     * Loads plain data from the process environment.
     *
     * @return {@code true} on success; the core implementation always
     *         succeeds as a no-op
     */
    public ProcessingResult<Boolean> loadEnvData();

    /**
     * Loads plain data from a remote source.
     *
     * @return {@code true} on success; the core implementation always
     *         succeeds as a no-op
     */
    public ProcessingResult<Boolean> loadRemoteData();

    /**
     * Loads secrets from the process environment (network credentials).
     *
     * @return {@code true} when all environment secrets were loaded; an
     *         error {@link ProcessingResult} when a loader failed
     */
    public ProcessingResult<Boolean> loadEnvSecrets();

    /**
     * Loads secrets from remote sources: first Vault secret coordinates,
     * then remote network secrets.
     *
     * @return {@code true} when all remote secrets were loaded; an error
     *         {@link ProcessingResult} when a loader failed
     */
    public ProcessingResult<Boolean> loadRemoteSecrets();
}
