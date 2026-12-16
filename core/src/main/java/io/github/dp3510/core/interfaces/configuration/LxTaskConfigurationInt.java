package io.github.dp3510.core.interfaces.configuration;
// java
// mvn
// own
import io.github.dp3510.core.execution.models.ExecutionStrategyType;

// task-level configuration — highest precedence in the resolution hierarchy
// task > workload > core defaults > global constraints; attached via
// LxTaskInt.getConfiguration(), may be absent (null) entirely
public interface LxTaskConfigurationInt extends LxExecutionConfigurationInt {

    // explicit execution-strategy request consumed by the §4.6 selection
    // rule (sections/04): PARTITIONING is selectable ONLY when the task
    // config requests it here AND the resolved data strategy supports
    // partitioning; null = unspecified (auto-selection applies).
    // Task-level only by spec — deliberately NOT on the shared
    // LxExecutionConfigurationInt composite, so workload configs cannot
    // request a strategy the selection rule does not sanction
    public ExecutionStrategyType getRequestedExecutionStrategy();
}
