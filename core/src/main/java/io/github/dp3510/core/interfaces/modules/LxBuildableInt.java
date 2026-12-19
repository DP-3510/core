package io.github.dp3510.core.interfaces.modules;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

/**
 * Buildable contract: a factory-style unit that produces an instance of
 * {@code T} through a single {@link #build()} call.
 *
 * <p>Implemented by the {@code *Builder} classes under
 * {@code builders/} (HTTP client builders, environment module builders,
 * etc.).
 *
 * @param <T> the type produced by {@link #build()}
 * @since 2.0.0-beta
 */
public interface LxBuildableInt<T> {

    /**
     * Builds the instance.
     *
     * @return the built instance; an error {@link ProcessingResult} when
     *         construction fails or required configuration is missing
     */
    public ProcessingResult<T> build();

    /**
     * Builds the instance from factory defaults, ignoring the configured
     * environment. Used by the default-preset fallback
     * ({@code CORE_DEFAULT_PRESET_FALLBACK}) when {@link #build()} fails.
     *
     * <p>The default implementation reports that no default preset is
     * supported, so builders without a meaningful default stay unchanged.
     *
     * @return the default-preset instance; an error {@link ProcessingResult}
     *         when the builder does not support a default preset or the
     *         default build fails
     */
    default ProcessingResult<T> buildDefaultPreset() {
        return ProcessingResult.error(LogStatus.ERROR, "The builder does not support building a default preset.");
    }
}
