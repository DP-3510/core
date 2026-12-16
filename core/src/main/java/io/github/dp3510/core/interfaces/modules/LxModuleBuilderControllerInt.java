package io.github.dp3510.core.interfaces.modules;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

public interface LxModuleBuilderControllerInt {

    public ProcessingResult<Boolean> buildLxModules();
    public ProcessingResult<Boolean> buildLxTools();
}
