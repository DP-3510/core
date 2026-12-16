package io.github.dp3510.core.interfaces.execution;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

// cycle termination condition role — consumer/global implementations decide
// when the cycle loop ends early; evaluated once per cycle by the cycle
// controller. Return data=true to terminate the loop.
public interface LxCycleTerminationConditionInt {

    public ProcessingResult<Boolean> shouldTerminate(
        LxExecutionCycleInt cycle,
        LxExecutionContextInt context
    );
}
