package io.github.dp3510.core.lifecycle;
// java
// mvn
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.terminal.TerminalModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// shared non-daemon terminal keep-alive (failsafe-survivable-modes):
// guarantees a started, NON-DAEMON terminal session so the JVM stays alive
// for operator access after a bootstrap failure. Single-flight — the whole
// check-upgrade-start sequence runs under KEEP_ALIVE_LOCK so concurrent
// callers cannot double-start or race the daemon-mode upgrade. The
// engagement is IN-PLACE: an existing inactive terminal is upgraded via
// TerminalModule.ensureNonDaemon() instead of being replaced, so commands
// registered on its command registry (for example by L2 setters) survive.
// KEEP_ALIVE_TERMINAL_ENGAGED is marked BEFORE start() on every engaging
// path so TerminalModule.start() does not record a normal session.
public class TerminalKeepAliveModule {

    // VARIABLES
    private static final Object KEEP_ALIVE_LOCK = new Object();
    // bounded wait for a previous terminal thread to die before the
    // daemon-mode upgrade; stop() alone does not join the read loop
    private static final long STOP_AND_WAIT_TIMEOUT_MS = 5000;

    // CONSTRUCTORS
    private TerminalKeepAliveModule(

    ) {

    }

    // OTHER
    public static ProcessingResult<Boolean> ensureNonDaemonTerminalAlive() {
        synchronized (KEEP_ALIVE_LOCK) {
            try {
                TerminalModule terminal = ModuleManager.getTerminal();

                // no terminal yet: initTerminal(false) builds it
                // non-daemon; it no-ops when a terminal appeared between
                // the read and the call, in which case the generic
                // inactive path below still applies the upgrade
                if (terminal == null) {
                    ModuleManager.initTerminal(false);
                    terminal = ModuleManager.getTerminal();
                }

                if (terminal == null)
                    return ProcessingResult.error(LogStatus.ERROR, "Cannot keep the terminal alive, the TERMINAL module could not be initialized.");

                // an already-active session is never replaced or re-moded:
                // keep-alive is a no-op success and engages nothing
                if (terminal.fetchTerminalEnabled())
                    return ProcessingResult.success(LogStatus.INFO, "The terminal session is already active; the keep-alive is a no-op.", true);

                // inactive session: join the previous read loop first —
                // stop() interrupts but does not wait, and ensureNonDaemon
                // rejects while the thread is still alive
                if (!terminal.stopAndWait(STOP_AND_WAIT_TIMEOUT_MS))
                    return ProcessingResult.error(LogStatus.ERROR, "Cannot keep the terminal alive, the previous terminal thread did not stop in time.");

                ProcessingResult<Boolean> nonDaemonResult = terminal.ensureNonDaemon();
                if (!nonDaemonResult.getSuccess())
                    return ProcessingResult.error(LogStatus.ERROR, "Cannot keep the terminal alive, " + nonDaemonResult.getMessage());

                // mark BEFORE start() so the real-start hook in
                // TerminalModule.start() records this as a keep-alive
                // session, not a normal terminal session
                ModuleManager.setKeepAliveTerminalEngaged(true);

                ProcessingResult<Boolean> startResult = terminal.start();
                // the "already running" early return reports success with
                // data=false — only a real start (data=true) counts as an
                // engaged keep-alive session
                if (!startResult.getSuccess() || startResult.getData() == null || !startResult.getData())
                    return ProcessingResult.error(LogStatus.ERROR, "Cannot keep the terminal alive, the terminal failed to start.");

                return ProcessingResult.success(LogStatus.MESSAGE, "The non-daemon terminal was kept alive for operator access.", true);
            }
            catch (Exception e) {
                return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while ensuring the non-daemon terminal keep-alive.", e);
            }
        }
    }
}
