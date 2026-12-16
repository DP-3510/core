package io.github.dp3510.core.interfaces.configuration;
// java
// mvn
// own
import io.github.dp3510.core.execution.models.DataStrategyType;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.interfaces.execution.LxDataSourceInt;

// dataset + strategy + reload aspect; getSource()/getSourceId() identify the
// consumer-implemented LxDataSourceInt
public interface LxDataConfigurationInt {

    public DataStrategyType getDataStrategy();

    public String getSourceId();

    // may return null when only the source id is set
    public LxDataSourceInt getSource();

    public boolean isReloadPerTask();

    public boolean isReloadPerCycle();

    public boolean isDataReusedAcrossTasks();

    public ProcessingResult<Boolean> validate();
}
