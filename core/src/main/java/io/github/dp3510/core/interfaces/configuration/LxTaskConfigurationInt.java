package io.github.dp3510.core.interfaces.configuration;
// java
// mvn
// own
import io.github.dp3510.core.execution.models.ExecutionStrategyType;

/**
 * Task-level configuration — the highest precedence level in the
 * resolution hierarchy task &gt; workload &gt; core defaults &gt; global
 * constraints. Attached via {@code LxTaskInt.getConfiguration()}; may be
 * absent ({@code null}) entirely.
 *
 * @since 2.0.0-beta
 */
public interface LxTaskConfigurationInt extends LxExecutionConfigurationInt {

    /**
     * Explicit execution-strategy request consumed by the strategy
     * selection rule (sections/04): {@code PARTITIONING} is selectable
     * ONLY when the task config requests it here AND the resolved data
     * strategy supports partitioning; {@code null} means unspecified and
     * auto-selection applies.
     *
     * <p>Task-level only by spec — deliberately NOT on the shared
     * {@link LxExecutionConfigurationInt} composite, so workload configs
     * cannot request a strategy the selection rule does not sanction.
     *
     * @return the requested {@link ExecutionStrategyType}, or
     *         {@code null} when unspecified
     */
    public ExecutionStrategyType getRequestedExecutionStrategy();
}
