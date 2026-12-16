package io.github.dp3510.core.execution.models;
// java
// mvn
// own

/**
 * Batch distribution mode from the batch configuration aspect
 * ({@code LxBatchConfigurationInt#getBatchDistributionMode}).
 *
 * <p>Currently resolved into {@link LxExecutionProfileInt} only; no
 * built-in strategy module branches on the specific constant yet.
 *
 * @since 2.0.0-beta
 */
public enum BatchDistributionMode {
    DYNAMIC,
    STATIC,
    ADAPTIVE
}
