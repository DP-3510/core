package io.github.dp3510.core.core;
// java
// mvn
// own
import io.github.dp3510.core.interfaces.environment.LxEnvironmentInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class CoreBootstrapModule {

    private final String appVersion;
    private final LxEnvironmentInt environment;
    private final boolean startTerminal;

    private CoreBootstrapModule(
        Builder builder
    ) {
        this.appVersion = builder.appVersion;
        this.environment = builder.environment;
        this.startTerminal = builder.startTerminal;
    }

    public static Builder builder() {
        return new Builder();
    }

    public ProcessingResult<Boolean> start() {
        try {
            CoreStarterModule coreStarter = new CoreStarterModule(appVersion, environment);
            ProcessingResult<Boolean> coreStartResult = coreStarter.processingWithResult();

            if (!coreStartResult.getSuccess())
                return ProcessingResult.error(LogStatus.ERROR, "Cannot complete core bootstrap because core startup failed.");

            if (startTerminal) {
                ModuleManager.initTerminal();

                if (ModuleManager.getTerminal() == null)
                    return ProcessingResult.error(LogStatus.ERROR, "Cannot complete core bootstrap because the TERMINAL module is null.");

                ModuleManager.getTerminal().start();

                ProcessingResult.success(LogStatus.CORE, "Core bootstrap completed and the terminal session was started.");
            }

            return coreStartResult;
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing core bootstrap.", e);
        }
    }

    public static class Builder {

        private String appVersion;
        private LxEnvironmentInt environment = ModuleManager.getEnvironment();
        private boolean startTerminal;

        public Builder appVersion(
            String appVersion
        ) {
            this.appVersion = appVersion;
            return this;
        }

        public Builder environment(
            LxEnvironmentInt environment
        ) {
            if (environment != null)
                this.environment = environment;

            return this;
        }

        public Builder property(
            String key,
            String value
        ) {
            this.environment = this.environment.with(key, value);
            return this;
        }

        public Builder startTerminal(
            boolean startTerminal
        ) {
            this.startTerminal = startTerminal;
            return this;
        }

        public CoreBootstrapModule build() {
            return new CoreBootstrapModule(this);
        }
    }
}
