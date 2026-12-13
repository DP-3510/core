package io.github.dp3510.core.tools.progress;
// java
// mvn
// own
import io.github.dp3510.core.interfaces.LxTerminalProgressControllerInt;
import io.github.dp3510.core.interfaces.LxTerminalProgressInt;
import io.github.dp3510.core.interfaces.LxTerminalProgressRendererInt;
import io.github.dp3510.core.interfaces.LxTerminalProgressRendererResolverInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class TerminalProgressController implements LxTerminalProgressControllerInt {

    // VARIABLES
    private final Object CONTROLLER_LOCK;
    private final LxTerminalProgressRendererResolverInt RENDERER_RESOLVER;
    private final TerminalProgressLineBuilder LINE_BUILDER;

    private volatile TerminalProgress activeProgress;
    private long nextProgressId;

    // CONSTRUCTORS
    public TerminalProgressController() {
        this(new TerminalProgressRendererResolver(), new TerminalProgressLineBuilder());
    }

    public TerminalProgressController(
        LxTerminalProgressRendererResolverInt rendererResolver,
        TerminalProgressLineBuilder lineBuilder
    ) {
        this.CONTROLLER_LOCK = new Object();
        this.RENDERER_RESOLVER = rendererResolver == null ? new TerminalProgressRendererResolver() : rendererResolver;
        this.LINE_BUILDER = lineBuilder == null ? new TerminalProgressLineBuilder() : lineBuilder;

        this.activeProgress = null;
        this.nextProgressId = 0;
    }

    // VALIDATORS
    private boolean validateInputArgs(
        String progressName
    ) {
        try {
            if (progressName == null || progressName.trim().isEmpty()) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [progressName] is null or empty.");
                return false;
            }

            if (containsUnsafeControlCharacters(progressName)) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [progressName] contains control characters.");
                return false;
            }

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating terminal progress controller input arguments.", e);
            return false;
        }
    }

    private boolean validateInputArgs(
        String progressName,
        long totalSteps
    ) {
        try {
            if (!validateInputArgs(progressName))
                return false;

            if (totalSteps < 1) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [totalSteps] has an invalid value [" + totalSteps + "].");
                return false;
            }

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating terminal progress controller step input arguments.", e);
            return false;
        }
    }

    private boolean validateInputArgs(
        String progressName,
        String progressDescription
    ) {
        try {
            if (!validateInputArgs(progressName))
                return false;

            if (!validateProgressDescriptionInputArg(progressDescription))
                return false;

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating terminal progress controller description input arguments.", e);
            return false;
        }
    }

    private boolean validateInputArgs(
        String progressName,
        long totalSteps,
        String progressDescription
    ) {
        try {
            if (!validateInputArgs(progressName, totalSteps))
                return false;

            if (!validateProgressDescriptionInputArg(progressDescription))
                return false;

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating terminal progress controller step description input arguments.", e);
            return false;
        }
    }

    private boolean validateProgressDescriptionInputArg(
        String progressDescription
    ) {
        try {
            if (progressDescription == null)
                return true;

            if (progressDescription.trim().isEmpty())
                return true;

            if (containsUnsafeControlCharacters(progressDescription)) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [progressDescription] contains control characters.");
                return false;
            }

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating terminal progress description input argument.", e);
            return false;
        }
    }

    // IMPL
    @Override
    public ProcessingResult<LxTerminalProgressInt> startProgress(
        String progressName
    ) {
        return startProgress(progressName, null);
    }

    @Override
    public ProcessingResult<LxTerminalProgressInt> startProgress(
        String progressName,
        String progressDescription
    ) {
        try {
            if (!validateInputArgs(progressName, progressDescription))
                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");

            return startProgressInternal(progressName, TerminalProgressMode.PERCENT, 0, progressDescription);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while starting terminal progress.", e);
        }
    }

    @Override
    public ProcessingResult<LxTerminalProgressInt> startStepProgress(
        String progressName,
        long totalSteps
    ) {
        return startStepProgress(progressName, totalSteps, null);
    }

    @Override
    public ProcessingResult<LxTerminalProgressInt> startStepProgress(
        String progressName,
        long totalSteps,
        String progressDescription
    ) {
        try {
            if (!validateInputArgs(progressName, totalSteps, progressDescription))
                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");

            return startProgressInternal(progressName, TerminalProgressMode.STEPS, totalSteps, progressDescription);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while starting terminal step progress.", e);
        }
    }

    @Override
    public boolean hasActiveProgress() {
        TerminalProgress activeProgressSnapshot = this.activeProgress;
        return activeProgressSnapshot != null && !activeProgressSnapshot.fetchState().isFinal();
    }

    @Override
    public TerminalProgressState fetchActiveState() {
        TerminalProgress activeProgressSnapshot = this.activeProgress;
        if (activeProgressSnapshot == null)
            return null;

        TerminalProgressState activeState = activeProgressSnapshot.fetchState();
        if (activeState == null || activeState.isFinal())
            return null;

        return activeState;
    }

    // TOOLS
    private static boolean containsUnsafeControlCharacters(
        String text
    ) {
        if (text == null)
            return false;

        for (int i = 0; i < text.length(); i++) {
            char currentChar = text.charAt(i);
            if (currentChar < 32 || currentChar == 127)
                return true;
        }

        return false;
    }

    private ProcessingResult<LxTerminalProgressInt> startProgressInternal(
        String progressName,
        TerminalProgressMode mode,
        long totalSteps,
        String progressDescription
    ) {
        String trimmedProgressName = progressName.trim();
        String normalizedProgressDescription = normalizeProgressDescription(progressDescription);
        LxTerminalProgressRendererInt renderer = resolveRenderer();
        TerminalProgress createdProgress = null;
        String activeProgressName = null;

        synchronized (CONTROLLER_LOCK) {
            TerminalProgress activeProgressSnapshot = this.activeProgress;

            if (activeProgressSnapshot != null && !activeProgressSnapshot.fetchState().isFinal())
                activeProgressName = activeProgressSnapshot.fetchState().getProgressName();
            else {
                this.nextProgressId++;
                createdProgress = new TerminalProgress("terminal-progress-" + this.nextProgressId, trimmedProgressName, mode, totalSteps, renderer, LINE_BUILDER, normalizedProgressDescription);
                this.activeProgress = createdProgress;
            }
        }

        if (createdProgress == null)
            return ProcessingResult.error(LogStatus.WARNING, "Cannot start terminal progress [" + trimmedProgressName + "] because terminal progress [" + activeProgressName + "] is already active.");

        createdProgress.renderInitial();

        if (normalizedProgressDescription != null)
            return ProcessingResult.success(LogStatus.INFO, "Terminal progress [" + trimmedProgressName + "] was started: " + normalizedProgressDescription + ".", createdProgress);

        return ProcessingResult.success(LogStatus.INFO, "Terminal progress [" + trimmedProgressName + "] was started.", createdProgress);
    }

    private static String normalizeProgressDescription(
        String progressDescription
    ) {
        try {
            if (progressDescription == null)
                return null;

            String trimmedProgressDescription = progressDescription.trim();
            if (trimmedProgressDescription.isEmpty())
                return null;

            return trimmedProgressDescription;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while normalizing terminal progress description.", e);
            return null;
        }
    }

    private LxTerminalProgressRendererInt resolveRenderer() {
        ProcessingResult<LxTerminalProgressRendererInt> rendererResolutionResult = null;

        try {
            rendererResolutionResult = RENDERER_RESOLVER.processing();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving terminal progress renderer.", e);
        }

        if (rendererResolutionResult != null && rendererResolutionResult.getSuccess() && rendererResolutionResult.getData() != null)
            return rendererResolutionResult.getData();

        if (rendererResolutionResult != null && rendererResolutionResult.getSuccess())
            ProcessingResult.error(LogStatus.ERROR, "The terminal progress renderer resolver returned a null renderer.");

        return new SimpleTerminalProgressRenderer(TerminalProgressLineBuilder.DEFAULT_TERMINAL_WIDTH);
    }
}
