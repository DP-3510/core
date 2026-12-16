package io.github.dp3510.core.interfaces.configuration;
// java
// mvn
// own

/**
 * Workload-level configuration — defaults for all aspects of an
 * {@link LxExecutionConfigurationInt}. Attached via
 * {@code LxWorkloadInt.getConfiguration()}; may be absent ({@code null})
 * entirely.
 *
 * @since 2.0.0-beta
 */
public interface LxWorkloadConfigurationInt extends LxExecutionConfigurationInt {
}
