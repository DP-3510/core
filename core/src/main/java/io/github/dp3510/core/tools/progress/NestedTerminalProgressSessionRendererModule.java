package io.github.dp3510.core.tools.progress;
// java
// mvn
// own
import io.github.dp3510.core.interfaces.terminal.LxTerminalProgressRendererInt;
import io.github.dp3510.core.terminal.tools.TerminalFooterLine;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// per-session renderer facade: adapts the single-line
// LxTerminalProgressRendererInt contract of one TerminalProgressModule session onto
// the shared TerminalProgressDisplayControllerModule so every session frame becomes
// one row of the single composite footer block; the facade never touches the
// console controller or the transient footer controller directly
public class NestedTerminalProgressSessionRendererModule implements LxTerminalProgressRendererInt {

    // VARIABLES
    private final TerminalProgressDisplayControllerModule DISPLAY_CONTROLLER;
    private final String SESSION_ID;

    // the session stays live until its final commit path ran; a stray frame
    // after that must not resurrect the session row in the composite block
    private volatile boolean sessionFinalized;

    // CONSTRUCTORS
    public NestedTerminalProgressSessionRendererModule(
        TerminalProgressDisplayControllerModule displayController,
        String sessionId
    ) {
        this.DISPLAY_CONTROLLER = displayController;
        this.SESSION_ID = sessionId;
        this.sessionFinalized = false;
    }

    // GETTERS
    public String fetchSessionId() { return this.SESSION_ID; }

    public TerminalProgressDisplayControllerModule fetchDisplayController() { return this.DISPLAY_CONTROLLER; }

    @Override
    public boolean isLive() {
        try {
            if (this.sessionFinalized || this.DISPLAY_CONTROLLER == null || this.DISPLAY_CONTROLLER.fetchBackendRenderer() == null)
                return false;

            return this.DISPLAY_CONTROLLER.fetchBackendRenderer().isLive();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while checking nested terminal progress session renderer liveness.", e);
            return false;
        }
    }

    @Override
    public int fetchTerminalWidth() {
        try {
            if (this.DISPLAY_CONTROLLER == null || this.DISPLAY_CONTROLLER.fetchBackendRenderer() == null)
                return TerminalProgressLineBuilderModule.resolveDefaultTerminalWidth();

            return this.DISPLAY_CONTROLLER.fetchBackendRenderer().fetchTerminalWidth();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while fetching nested terminal progress session renderer width.", e);
            return TerminalProgressLineBuilderModule.resolveDefaultTerminalWidth();
        }
    }

    @Override
    public String fetchRendererName() {
        try {
            if (this.DISPLAY_CONTROLLER == null || this.DISPLAY_CONTROLLER.fetchBackendRenderer() == null)
                return "nested-terminal-progress-session";

            return this.DISPLAY_CONTROLLER.fetchBackendRenderer().fetchRendererName();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while fetching nested terminal progress session renderer name.", e);
            return "nested-terminal-progress-session";
        }
    }

    // IMPL
    @Override
    public ProcessingResult<Boolean> render(
        TerminalFooterLine footerLine
    ) {
        try {
            if (this.DISPLAY_CONTROLLER == null)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot render nested terminal progress session because the display controller is null.");

            if (this.SESSION_ID == null)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot render nested terminal progress session because the session id is null.");

            return this.DISPLAY_CONTROLLER.renderSessionFrame(this.SESSION_ID, footerLine);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while rendering nested terminal progress session frame.", e);
        }
    }

    @Override
    public ProcessingResult<Boolean> commitFinal(
        TerminalFooterLine footerLine
    ) {
        try {
            if (this.DISPLAY_CONTROLLER == null)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot commit nested terminal progress session final frame because the display controller is null.");

            if (this.SESSION_ID == null)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot commit nested terminal progress session final frame because the session id is null.");

            // the final commit path is terminal for this session regardless of
            // the display outcome, so the finalized flag is always set
            this.sessionFinalized = true;

            return this.DISPLAY_CONTROLLER.commitSessionFinal(this.SESSION_ID, footerLine);
        }
        catch (Exception e) {
            this.sessionFinalized = true;
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while committing nested terminal progress session final frame.", e);
        }
    }
}
