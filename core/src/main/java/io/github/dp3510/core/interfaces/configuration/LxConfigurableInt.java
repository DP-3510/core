package io.github.dp3510.core.interfaces.configuration;
// java
// mvn
// own

/**
 * Marker contract for configurable modules: a module that carries (or can
 * be configured through) an {@link LxExecutionConfigurationInt} hierarchy.
 *
 * <p>Implemented by the built-in {@code *Module} classes
 * ({@code MainModule}, {@code ExecutionModule}, {@code PerformanceModule},
 * etc.). The interface is intentionally empty — the configuration contract
 * itself is expressed by {@link LxExecutionConfigurationInt} and its
 * aspect sub-interfaces.
 *
 * @since 2.0.0-beta
 */
public interface LxConfigurableInt {

}
