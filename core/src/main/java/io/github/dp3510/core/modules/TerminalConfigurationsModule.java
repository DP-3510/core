package io.github.dp3510.core.modules;
// java
// mvn
// own
import io.github.dp3510.core.interfaces.configuration.LxConfigurableInt;

// terminal configuration module — process-wide tuning for the terminal
// line editor and the command-line engine, built once at bootstrap from
// the TERMINAL_* env vars (plan/terminal-rework §5, step config-01).
// Only operator-facing knobs are exposed here; every consumer resolves
// the latched module lazily at use time with absent-module defaults, so
// a missing module reproduces the hardcoded defaults exactly. Existing
// TERMINAL_PROGRESS_* knobs stay in ProgressModule — this module owns
// the 12 NEW terminal knobs only (4 editor + 6 engine + 2 width-watch).
// NOTE (release-2.0.0 knob formalization): TERMINAL_MAX_CONCURRENT_COMMANDS
// is parsed here for bootstrap config parity, but the live consumer —
// terminal/engine/TerminalConcurrencyGateModule — still resolves the env
// var directly on every acquire so an env-edit runtime reload takes
// effect without a rebuild; both paths share the same env name, default
// (32) and >= 1 validation, so the printed effective value is identical.
public class TerminalConfigurationsModule implements LxConfigurableInt {

    public final int TERMINAL_HISTORY_MAX_SIZE;                  // line-editor HISTORY cap, >= 1
    public final int TERMINAL_COMPLETION_MAX_ROWS;               // completion candidate rows, >= 1
    public final int TERMINAL_COMPLETION_MAX_CANDIDATES;         // completion provider bound, >= 1
    public final int TERMINAL_ESCAPE_SEQUENCE_TIMEOUT_MS;        // escape-read grace period, >= 1
    public final int TERMINAL_MAX_CHAIN_SEGMENTS;                // chain executor segment cap, >= 1
    public final int TERMINAL_MAX_SEGMENT_TOKENS;                // parser token cap per segment, >= 1
    public final int TERMINAL_APPROVAL_MAX_ATTEMPTS;             // approval answer attempts, >= 1
    public final int TERMINAL_CHAIN_SEGMENT_TIMEOUT_MS;          // per-segment completion timeout, >= 1
    public final int TERMINAL_COMMAND_TRACKER_MAX_ENTRIES;       // bounded invocationId dispatch map, >= 1
    public final int TERMINAL_MAX_CONCURRENT_COMMANDS;           // process-wide terminal thread permit cap (chain + command threads), >= 1
    public final boolean TERMINAL_WIDTH_WATCH_ENABLED;           // opt-in terminal-width watcher daemon, default off
    public final int TERMINAL_WIDTH_WATCH_POLL_INTERVAL_MS;      // watcher probe cadence (ms), >= 100

    public final boolean ARE_SET;

    public TerminalConfigurationsModule() {
        this.TERMINAL_HISTORY_MAX_SIZE = 100;
        this.TERMINAL_COMPLETION_MAX_ROWS = 8;
        this.TERMINAL_COMPLETION_MAX_CANDIDATES = 64;
        this.TERMINAL_ESCAPE_SEQUENCE_TIMEOUT_MS = 100;
        this.TERMINAL_MAX_CHAIN_SEGMENTS = 16;
        this.TERMINAL_MAX_SEGMENT_TOKENS = 64;
        this.TERMINAL_APPROVAL_MAX_ATTEMPTS = 3;
        this.TERMINAL_CHAIN_SEGMENT_TIMEOUT_MS = 300000;
        this.TERMINAL_COMMAND_TRACKER_MAX_ENTRIES = 64;
        this.TERMINAL_MAX_CONCURRENT_COMMANDS = 32;
        this.TERMINAL_WIDTH_WATCH_ENABLED = false;
        this.TERMINAL_WIDTH_WATCH_POLL_INTERVAL_MS = 2000;

        this.ARE_SET = false;
    }

    // BC: the pre-knob signature delegates with the default cap so every
    // existing caller keeps compiling unchanged
    public TerminalConfigurationsModule(
        int TERMINAL_HISTORY_MAX_SIZE,
        int TERMINAL_COMPLETION_MAX_ROWS,
        int TERMINAL_COMPLETION_MAX_CANDIDATES,
        int TERMINAL_ESCAPE_SEQUENCE_TIMEOUT_MS,
        int TERMINAL_MAX_CHAIN_SEGMENTS,
        int TERMINAL_MAX_SEGMENT_TOKENS,
        int TERMINAL_APPROVAL_MAX_ATTEMPTS,
        int TERMINAL_CHAIN_SEGMENT_TIMEOUT_MS,
        int TERMINAL_COMMAND_TRACKER_MAX_ENTRIES
    ) {
        this(
            TERMINAL_HISTORY_MAX_SIZE,
            TERMINAL_COMPLETION_MAX_ROWS,
            TERMINAL_COMPLETION_MAX_CANDIDATES,
            TERMINAL_ESCAPE_SEQUENCE_TIMEOUT_MS,
            TERMINAL_MAX_CHAIN_SEGMENTS,
            TERMINAL_MAX_SEGMENT_TOKENS,
            TERMINAL_APPROVAL_MAX_ATTEMPTS,
            TERMINAL_CHAIN_SEGMENT_TIMEOUT_MS,
            TERMINAL_COMMAND_TRACKER_MAX_ENTRIES,
            32
        );
    }

    public TerminalConfigurationsModule(
        int TERMINAL_HISTORY_MAX_SIZE,
        int TERMINAL_COMPLETION_MAX_ROWS,
        int TERMINAL_COMPLETION_MAX_CANDIDATES,
        int TERMINAL_ESCAPE_SEQUENCE_TIMEOUT_MS,
        int TERMINAL_MAX_CHAIN_SEGMENTS,
        int TERMINAL_MAX_SEGMENT_TOKENS,
        int TERMINAL_APPROVAL_MAX_ATTEMPTS,
        int TERMINAL_CHAIN_SEGMENT_TIMEOUT_MS,
        int TERMINAL_COMMAND_TRACKER_MAX_ENTRIES,
        int TERMINAL_MAX_CONCURRENT_COMMANDS
    ) {
        this(
            TERMINAL_HISTORY_MAX_SIZE,
            TERMINAL_COMPLETION_MAX_ROWS,
            TERMINAL_COMPLETION_MAX_CANDIDATES,
            TERMINAL_ESCAPE_SEQUENCE_TIMEOUT_MS,
            TERMINAL_MAX_CHAIN_SEGMENTS,
            TERMINAL_MAX_SEGMENT_TOKENS,
            TERMINAL_APPROVAL_MAX_ATTEMPTS,
            TERMINAL_CHAIN_SEGMENT_TIMEOUT_MS,
            TERMINAL_COMMAND_TRACKER_MAX_ENTRIES,
            TERMINAL_MAX_CONCURRENT_COMMANDS,
            false,
            2000
        );
    }

    // BC: the pre-watcher 10-knob signature delegates with the watcher
    // defaults (disabled, 2000 ms) so every existing caller keeps
    // compiling unchanged
    public TerminalConfigurationsModule(
        int TERMINAL_HISTORY_MAX_SIZE,
        int TERMINAL_COMPLETION_MAX_ROWS,
        int TERMINAL_COMPLETION_MAX_CANDIDATES,
        int TERMINAL_ESCAPE_SEQUENCE_TIMEOUT_MS,
        int TERMINAL_MAX_CHAIN_SEGMENTS,
        int TERMINAL_MAX_SEGMENT_TOKENS,
        int TERMINAL_APPROVAL_MAX_ATTEMPTS,
        int TERMINAL_CHAIN_SEGMENT_TIMEOUT_MS,
        int TERMINAL_COMMAND_TRACKER_MAX_ENTRIES,
        int TERMINAL_MAX_CONCURRENT_COMMANDS,
        boolean TERMINAL_WIDTH_WATCH_ENABLED,
        int TERMINAL_WIDTH_WATCH_POLL_INTERVAL_MS
    ) {
        this.TERMINAL_HISTORY_MAX_SIZE = TERMINAL_HISTORY_MAX_SIZE;
        this.TERMINAL_COMPLETION_MAX_ROWS = TERMINAL_COMPLETION_MAX_ROWS;
        this.TERMINAL_COMPLETION_MAX_CANDIDATES = TERMINAL_COMPLETION_MAX_CANDIDATES;
        this.TERMINAL_ESCAPE_SEQUENCE_TIMEOUT_MS = TERMINAL_ESCAPE_SEQUENCE_TIMEOUT_MS;
        this.TERMINAL_MAX_CHAIN_SEGMENTS = TERMINAL_MAX_CHAIN_SEGMENTS;
        this.TERMINAL_MAX_SEGMENT_TOKENS = TERMINAL_MAX_SEGMENT_TOKENS;
        this.TERMINAL_APPROVAL_MAX_ATTEMPTS = TERMINAL_APPROVAL_MAX_ATTEMPTS;
        this.TERMINAL_CHAIN_SEGMENT_TIMEOUT_MS = TERMINAL_CHAIN_SEGMENT_TIMEOUT_MS;
        this.TERMINAL_COMMAND_TRACKER_MAX_ENTRIES = TERMINAL_COMMAND_TRACKER_MAX_ENTRIES;
        this.TERMINAL_MAX_CONCURRENT_COMMANDS = TERMINAL_MAX_CONCURRENT_COMMANDS;
        this.TERMINAL_WIDTH_WATCH_ENABLED = TERMINAL_WIDTH_WATCH_ENABLED;
        this.TERMINAL_WIDTH_WATCH_POLL_INTERVAL_MS = TERMINAL_WIDTH_WATCH_POLL_INTERVAL_MS;

        this.ARE_SET = true;
    }
}
