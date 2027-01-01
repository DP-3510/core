package io.github.dp3510.core.modules;
// java
// mvn
// own
import io.github.dp3510.core.interfaces.configuration.LxConfigurableInt;

// terminal-progress config module — process-wide presentation tuning for
// the tools/progress engine, built once at bootstrap from the
// TERMINAL_PROGRESS_* variables. Only user-facing layout/rendering knobs
// are exposed here; the derived layout internals of
// TerminalProgressLineBuilderModule (FIXED_COLUMNS_OVERHEAD,
// WRAP_SAFETY_MARGIN, PROGRESS_PERCENT_WIDTH, PROGRESS_ETA_WIDTH,
// MIN_BAR_WIDTH, MIN_DESCRIPTION_WIDTH) stay compile-time constants
// because they are layout math, not operator tuning. Every consumer
// resolves the latched module lazily at use time, so an absent module
// reproduces the previous hardcoded defaults exactly.
public class ProgressModule implements LxConfigurableInt {

    public final int TERMINAL_PROGRESS_DEFAULT_WIDTH;               // fallback terminal width when no probe is available, >= 1
    public final int TERMINAL_PROGRESS_MIN_WIDTH;                   // minimum console width for the interactive renderer, >= 1
    public final int TERMINAL_PROGRESS_MIN_LINE_WIDTH;              // smallest rendered progress line, >= layout floor
    public final int TERMINAL_PROGRESS_MAX_LINE_WIDTH;              // widest rendered progress line, >= MIN_LINE_WIDTH
    public final int TERMINAL_PROGRESS_NAME_MAX_LENGTH;             // progress name column width, >= 1
    public final int TERMINAL_PROGRESS_DESCRIPTION_MAX_LENGTH;      // progress description column cap, >= 1
    public final int TERMINAL_PROGRESS_BLINK_PERIOD_MS;             // frontier-cell blink period, >= 1
    public final int TERMINAL_PROGRESS_MAX_VISIBLE_ROWS;            // composite footer block row cap, >= 1

    public final boolean ARE_SET;

    public ProgressModule() {
        // width-budget defaults tripled (80 -> 240, 120 -> 360) per
        // plan/terminal-rework A-prog-1; var overrides still win
        this.TERMINAL_PROGRESS_DEFAULT_WIDTH = 240;
        this.TERMINAL_PROGRESS_MIN_WIDTH = 13;
        this.TERMINAL_PROGRESS_MIN_LINE_WIDTH = 71;
        this.TERMINAL_PROGRESS_MAX_LINE_WIDTH = 360;
        this.TERMINAL_PROGRESS_NAME_MAX_LENGTH = 24;
        this.TERMINAL_PROGRESS_DESCRIPTION_MAX_LENGTH = 48;
        this.TERMINAL_PROGRESS_BLINK_PERIOD_MS = 500;
        this.TERMINAL_PROGRESS_MAX_VISIBLE_ROWS = 8;

        this.ARE_SET = false;
    }

    public ProgressModule(
        int TERMINAL_PROGRESS_DEFAULT_WIDTH,
        int TERMINAL_PROGRESS_MIN_WIDTH,
        int TERMINAL_PROGRESS_MIN_LINE_WIDTH,
        int TERMINAL_PROGRESS_MAX_LINE_WIDTH,
        int TERMINAL_PROGRESS_NAME_MAX_LENGTH,
        int TERMINAL_PROGRESS_DESCRIPTION_MAX_LENGTH,
        int TERMINAL_PROGRESS_BLINK_PERIOD_MS,
        int TERMINAL_PROGRESS_MAX_VISIBLE_ROWS
    ) {
        this.TERMINAL_PROGRESS_DEFAULT_WIDTH = TERMINAL_PROGRESS_DEFAULT_WIDTH;
        this.TERMINAL_PROGRESS_MIN_WIDTH = TERMINAL_PROGRESS_MIN_WIDTH;
        this.TERMINAL_PROGRESS_MIN_LINE_WIDTH = TERMINAL_PROGRESS_MIN_LINE_WIDTH;
        this.TERMINAL_PROGRESS_MAX_LINE_WIDTH = TERMINAL_PROGRESS_MAX_LINE_WIDTH;
        this.TERMINAL_PROGRESS_NAME_MAX_LENGTH = TERMINAL_PROGRESS_NAME_MAX_LENGTH;
        this.TERMINAL_PROGRESS_DESCRIPTION_MAX_LENGTH = TERMINAL_PROGRESS_DESCRIPTION_MAX_LENGTH;
        this.TERMINAL_PROGRESS_BLINK_PERIOD_MS = TERMINAL_PROGRESS_BLINK_PERIOD_MS;
        this.TERMINAL_PROGRESS_MAX_VISIBLE_ROWS = TERMINAL_PROGRESS_MAX_VISIBLE_ROWS;

        this.ARE_SET = true;
    }
}
