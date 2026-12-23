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

                // no terminal yet: the keep-alive bypass installs it
                // non-daemon — initTerminalForKeepAlive skips the facade
                // lifecycle rejection because keep-alive is the sanctioned
                // post-terminal path (the store gate whitelists only the
                // TERMINAL pair); it no-ops when a terminal appeared
                // between the read and the call, in which case the
                // generic inactive path below still applies the upgrade
                if (terminal == null) {
                    ModuleManager.initTerminalForKeepAlive(false);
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

    // PRODUCTION TEARDOWN SEAM (lifecycle-hardening a-03/a-03-b-03
    // shared seam): disengages a keep-alive-engaged terminal session for
    // BOTH bootstrap rollback (BootstrapTransactionModule's
    // terminal-keep-alive compensation) and the shutdown teardown walk —
    // ONE mechanism, two callers; b-03 wraps this in LxTeardownInt when
    // it lands. Idempotent per the LxStoppableInt discipline: a
    // never-engaged keep-alive returns success-without-output
    // (data=false), and the bounded stopAndWait never blocks
    // indefinitely. A NORMAL terminal session is never stopped — when
    // NORMAL_TERMINAL_SESSION_ESTABLISHED is latched a real operator
    // session owns the terminal and the keep-alive disengage is a
    // success no-op. The KEEP_ALIVE_TERMINAL_ENGAGED marker itself is a
    // one-way session latch by design and is NOT cleared here: it
    // records that a keep-alive engagement was observed, which the
    // shutdown suppression layer still needs to interpret later session
    // state honestly
    public static ProcessingResult<Boolean> stopTeardown() {
        synchronized (KEEP_ALIVE_LOCK) {
            try {
                if (!ModuleManager.isKeepAliveTerminalEngaged())
                    return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The terminal keep-alive was not engaged.", false);

                // a normal operator session owns the terminal now — the
                // keep-alive disengage must not kill it
                if (ModuleManager.isNormalTerminalSessionEstablished())
                    return ProcessingResult.successWithoutOutput(LogStatus.INFO, "A normal terminal session is established; the keep-alive disengage is a no-op.", true);

                TerminalModule terminal = ModuleManager.getTerminal();

                if (terminal == null || !terminal.fetchTerminalEnabled())
                    return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The keep-alive terminal session is not active; there is nothing to stop.", true);

                if (!terminal.stopAndWait(STOP_AND_WAIT_TIMEOUT_MS))
                    return ProcessingResult.error(LogStatus.ERROR, "Cannot disengage the terminal keep-alive; the terminal thread did not stop in time.");

                return ProcessingResult.success(LogStatus.INFO, "The terminal keep-alive session was disengaged.", true);
            }
            catch (Exception e) {
                return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while disengaging the terminal keep-alive.", e);
            }
        }
    }
}
