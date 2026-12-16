package io.github.dp3510.core.interfaces.modules;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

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
}
