package io.github.dp3510.core.interfaces.modules;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

public interface LxModuleFactoryInt<T> {

    public ProcessingResult<T> create();
}
