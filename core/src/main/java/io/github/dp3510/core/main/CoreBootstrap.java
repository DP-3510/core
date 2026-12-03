package io.github.dp3510.core.main;
// java
// mvn
// own
import io.github.dp3510.core.tools.Environment;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class CoreBootstrap {

    private final String appVersion;
    private final Environment environment;
    private final boolean startTerminal;

    private CoreBootstrap(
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
            CoreStarter coreStarter = new CoreStarter(appVersion, environment);
            ProcessingResult<Boolean> coreStartResult = coreStarter.processing();

            if (!coreStartResult.getSuccess())
                return ProcessingResult.error(LogStatus.ERROR, "Cannot finish core bootstrap because core startup failed.");

            if (startTerminal) {
                ModuleManager.initTerminal();

                if (ModuleManager.getTerminal() == null)
                    return ProcessingResult.error(LogStatus.ERROR, "Cannot finish core bootstrap because TERMINAL module is null.");

                ModuleManager.getTerminal().start();
            }

            return ProcessingResult.success(LogStatus.MESSAGE, "Core bootstrap completed successfully.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing core bootstrap.", e);
        }
    }

    public static class Builder {

        private String appVersion;
        private Environment environment = Environment.system();
        private boolean startTerminal;

        public Builder appVersion(
            String appVersion
        ) {
            this.appVersion = appVersion;
            return this;
        }

        public Builder environment(
            Environment environment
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

        public CoreBootstrap build() {
            return new CoreBootstrap(this);
        }
    }
}
