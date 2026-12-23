package io.github.dp3510.core.builders.env.modules;
// java
import java.util.Map;
// mvn
// own
import io.github.dp3510.core.interfaces.environment.LxEnvironmentInt;
import io.github.dp3510.core.interfaces.modules.LxBuildableInt;
import io.github.dp3510.core.modules.ProgressModule;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.tools.EnvironmentModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.tools.progress.TerminalProgressLineBuilderModule;

public class ProgressModuleBuilder implements LxBuildableInt<ProgressModule> {

    // VARIABLES
    // the smallest legal progress line must still fit the fixed columns
    // plus the minimum bar and description cells, otherwise the line
    // layout degenerates into negative bar width
    private static final int MIN_LINE_LAYOUT_FLOOR =
        TerminalProgressLineBuilderModule.FIXED_COLUMNS_OVERHEAD +
        TerminalProgressLineBuilderModule.MIN_BAR_WIDTH +
        TerminalProgressLineBuilderModule.MIN_DESCRIPTION_WIDTH;

    private final LxEnvironmentInt environment;

    // CONSTRUCTORS
    public ProgressModuleBuilder() {
        this.environment = ModuleManager.getEnvironment();
    }

    public ProgressModuleBuilder(
        LxEnvironmentInt environment
    ) {
        this.environment = environment == null ? ModuleManager.getEnvironment() : environment;
    }

    // VALIDATORS
    private boolean validateInputArgs(
        int defaultWidth,
        int minWidth,
        int minLineWidth,
        int maxLineWidth,
        int nameMaxLength,
        int descriptionMaxLength,
        int blinkPeriodMillis,
        int maxVisibleRows
    ) {
        if (defaultWidth < 1) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [TERMINAL_PROGRESS_DEFAULT_WIDTH] must be greater than or equal to [1].");
            return false;
        }

        if (minWidth < 1) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [TERMINAL_PROGRESS_MIN_WIDTH] must be greater than or equal to [1].");
            return false;
        }

        if (minLineWidth < MIN_LINE_LAYOUT_FLOOR) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [TERMINAL_PROGRESS_MIN_LINE_WIDTH] must be greater than or equal to [" + MIN_LINE_LAYOUT_FLOOR + "].");
            return false;
        }

        if (maxLineWidth < minLineWidth) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [TERMINAL_PROGRESS_MAX_LINE_WIDTH] must be greater than or equal to [TERMINAL_PROGRESS_MIN_LINE_WIDTH].");
            return false;
        }

        if (nameMaxLength < 1) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [TERMINAL_PROGRESS_NAME_MAX_LENGTH] must be greater than or equal to [1].");
            return false;
        }

        if (descriptionMaxLength < 1) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [TERMINAL_PROGRESS_DESCRIPTION_MAX_LENGTH] must be greater than or equal to [1].");
            return false;
        }

        if (blinkPeriodMillis < 1) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [TERMINAL_PROGRESS_BLINK_PERIOD_MS] must be greater than or equal to [1].");
            return false;
        }

        if (maxVisibleRows < 1) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [TERMINAL_PROGRESS_MAX_VISIBLE_ROWS] must be greater than or equal to [1].");
            return false;
        }

        return true;
    }

    // IMPL
    private ProgressModule tryToBuild() {
        ProcessingResult<Boolean> isCustomResult = environment.parseBoolean("TERMINAL_PROGRESS_IS_CUSTOM", true);

        if (!isCustomResult.getSuccess())
            return null;

        if (!isCustomResult.getData())
            return new ProgressModuleBuilder(EnvironmentModule.of(Map.of())).tryToBuild();

        // parse defaults match the tripled width budget (240/360) in
        // TerminalProgressLineBuilderModule + ProgressModule
        ProcessingResult<Integer> defaultWidthResult = environment.parseInt("TERMINAL_PROGRESS_DEFAULT_WIDTH", 240);
        ProcessingResult<Integer> minWidthResult = environment.parseInt("TERMINAL_PROGRESS_MIN_WIDTH", 13);
        ProcessingResult<Integer> minLineWidthResult = environment.parseInt("TERMINAL_PROGRESS_MIN_LINE_WIDTH", 71);
        ProcessingResult<Integer> maxLineWidthResult = environment.parseInt("TERMINAL_PROGRESS_MAX_LINE_WIDTH", 360);
        ProcessingResult<Integer> nameMaxLengthResult = environment.parseInt("TERMINAL_PROGRESS_NAME_MAX_LENGTH", 24);
        ProcessingResult<Integer> descriptionMaxLengthResult = environment.parseInt("TERMINAL_PROGRESS_DESCRIPTION_MAX_LENGTH", 48);
        ProcessingResult<Integer> blinkPeriodMillisResult = environment.parseInt("TERMINAL_PROGRESS_BLINK_PERIOD_MS", 500);
        ProcessingResult<Integer> maxVisibleRowsResult = environment.parseInt("TERMINAL_PROGRESS_MAX_VISIBLE_ROWS", 8);

        if (!defaultWidthResult.getSuccess() ||
            !minWidthResult.getSuccess() ||
            !minLineWidthResult.getSuccess() ||
            !maxLineWidthResult.getSuccess() ||
            !nameMaxLengthResult.getSuccess() ||
            !descriptionMaxLengthResult.getSuccess() ||
            !blinkPeriodMillisResult.getSuccess() ||
            !maxVisibleRowsResult.getSuccess()
        )
            return null;

        if (!validateInputArgs(
            defaultWidthResult.getData(),
            minWidthResult.getData(),
            minLineWidthResult.getData(),
            maxLineWidthResult.getData(),
            nameMaxLengthResult.getData(),
            descriptionMaxLengthResult.getData(),
            blinkPeriodMillisResult.getData(),
            maxVisibleRowsResult.getData()
        ))
            return null;

        return new ProgressModule(
            defaultWidthResult.getData(),
            minWidthResult.getData(),
            minLineWidthResult.getData(),
            maxLineWidthResult.getData(),
            nameMaxLengthResult.getData(),
            descriptionMaxLengthResult.getData(),
            blinkPeriodMillisResult.getData(),
            maxVisibleRowsResult.getData()
        );
    }

    @Override
    public ProcessingResult<ProgressModule> build() {
        try {
            ProgressModule PROGRESS_MODULE = tryToBuild();
            if (PROGRESS_MODULE == null)
                return ProcessingResult.error(LogStatus.ERROR, "Failed to build the progress module.");

            return ProcessingResult.success(LogStatus.INFO, "The progress module was built successfully.", PROGRESS_MODULE);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building the progress module.", e);
        }
    }

    @Override
    public ProcessingResult<ProgressModule> buildDefaultPreset() {
        try {
            return new ProgressModuleBuilder(EnvironmentModule.of(Map.of())).build();
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building the default preset for the progress module.", e);
        }
    }
}
