package io.github.dp3510.core.interfaces.environment;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

public interface LxDataLoadControllerInt {

    public ProcessingResult<Boolean> loadEnvData();
    public ProcessingResult<Boolean> loadRemoteData();

    public ProcessingResult<Boolean> loadEnvSecrets();
    public ProcessingResult<Boolean> loadRemoteSecrets();
}
