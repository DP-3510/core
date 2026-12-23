package io.github.dp3510.core.core;
// java
// mvn
// own
import io.github.dp3510.core.interfaces.environment.LxEnvironmentInt;
import io.github.dp3510.core.lifecycle.TerminalKeepAliveModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class CoreBootstrapModule {

    // single-flight claim for start() (known-issues ws-a): the
    // BootstrapTransactionModule claim inside CoreStarterModule already
    // rejects a concurrent processing(), but start() also owns the
    // post-core terminal-start tail — two racing start() calls must not
    // interleave there either. Same dedicated-monitor check-and-set
    // pattern as BOOTSTRAP_IN_PROGRESS: the monitor covers ONLY the flag
    // flip, never the bootstrap work, and no ProcessingResult is
    // constructed inside it (T-0002). The claim is released on EVERY
    // exit so a sequential re-run stays allowed
    private static final Object BOOTSTRAP_START_LOCK = new Object();
    private static boolean BOOTSTRAP_START_IN_PROGRESS = false;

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
        // the monitor covers ONLY the flag flip; the rejection result is
        // built after the block so logging/emission never runs under the
        // lock (T-0002). A loser gets a WARNING result — the in-flight
        // bootstrap owns the lifecycle trajectory, so the rejection must
        // NOT mark FAILED and must NOT engage the failsafe keep-alive
        boolean claimAcquired = false;

        synchronized (BOOTSTRAP_START_LOCK) {
            if (!BOOTSTRAP_START_IN_PROGRESS) {
                BOOTSTRAP_START_IN_PROGRESS = true;
                claimAcquired = true;
            }
        }

        if (!claimAcquired)
            return ProcessingResult.errorWithoutOutput(LogStatus.WARNING, "Core bootstrap was rejected because a core bootstrap is already in progress.");

        try {
            CoreStarterModule coreStarter = new CoreStarterModule(appVersion, environment);
            ProcessingResult<Boolean> coreStartResult = coreStarter.processingWithResult();

            if (!coreStartResult.getSuccess()) {
                // a WARNING-status failure is the bootstrap transaction's
                // single-flight rejection (a direct CoreStarterModule
                // processing() won the claim): propagate it unchanged —
                // contention is not a bootstrap failure, so the failsafe
                // terminal keep-alive must not engage for it
                if (coreStartResult.getLogStatus() == LogStatus.WARNING)
                    return coreStartResult;

                ProcessingResult<Boolean> bootstrapFailureResult = ProcessingResult.error(LogStatus.ERROR, "Cannot complete core bootstrap because core startup failed.");
                tryFailsafeTerminalKeepAlive(bootstrapFailureResult.getMessage());
                return bootstrapFailureResult;
            }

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
            ProcessingResult<Boolean> bootstrapExceptionResult = ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing core bootstrap.", e);
            tryFailsafeTerminalKeepAlive(bootstrapExceptionResult.getMessage());
            return bootstrapExceptionResult;
        }
        finally {
            // the claim is released on EVERY exit — success, failure or
            // an escaped Throwable — so a later sequential bootstrap is
            // never wedged by a leaked flag
            synchronized (BOOTSTRAP_START_LOCK) {
                BOOTSTRAP_START_IN_PROGRESS = false;
            }
        }
    }

    // failsafe mode (MAIN_MODULE_FAILSAFE_MODE, default false): on a core
    // bootstrap failure the process must not die without operator access,
    // so the TERMINAL module is initialized NON-DAEMON and started
    // regardless of the startTerminal flag — the non-daemon input loop then
    // pins JVM exit exactly like an interactive session. The flag is read
    // from the environment at failure time so it still applies when
    // MainModule itself failed to build (the environment is seeded first);
    // any parse problem falls back to the default (off). The original
    // failure ProcessingResult is returned unchanged — upper layers still
    // see the failure honestly. The keep-alive itself is delegated to
    // TerminalKeepAliveModule.ensureNonDaemonTerminalAlive (shared with the
    // shutdown suppression layer): an existing inactive terminal is
    // upgraded to non-daemon IN PLACE so its command registry survives,
    // and an already-active session is a no-op success. LIMITATION: a
    // caller that invokes
    // System.exit() on the failure result still exits the process —
    // failsafe keeps the JVM alive only when the caller returns normally.
    // A terminal failure here is logged and swallowed so it never masks
    // the original bootstrap failure.
    private void tryFailsafeTerminalKeepAlive(
        String failureMessage
    ) {
        try {
            ProcessingResult<Boolean> failsafeModeResult = this.environment == null
                ? null
                : this.environment.parseBoolean("MAIN_MODULE_FAILSAFE_MODE", false);

            if (failsafeModeResult == null ||
                !failsafeModeResult.getSuccess() ||
                !failsafeModeResult.getData()
            )
                return;

            // the shared keep-alive helper owns the terminal lifecycle:
            // it initializes or upgrades the TERMINAL module to non-daemon
            // in place (preserving its command registry), marks
            // KEEP_ALIVE_TERMINAL_ENGAGED before start(), and is a no-op
            // success when a session is already active
            ProcessingResult<Boolean> keepAliveResult = TerminalKeepAliveModule.ensureNonDaemonTerminalAlive();

            if (keepAliveResult.getSuccess()) {
                ProcessingResult.error(LogStatus.WARNING, "Core bootstrap failed but failsafe mode [MAIN_MODULE_FAILSAFE_MODE=true] kept the terminal alive for operator access. Failure [" + failureMessage + "].");
            }
            else {
                ProcessingResult.error(LogStatus.WARNING, "Core bootstrap failed and failsafe mode [MAIN_MODULE_FAILSAFE_MODE=true] is set, but the terminal keep-alive failed. Failure [" + failureMessage + "].");
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while applying failsafe mode after core bootstrap failure.", e);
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
