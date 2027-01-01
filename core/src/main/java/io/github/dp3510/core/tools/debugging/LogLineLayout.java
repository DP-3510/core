package io.github.dp3510.core.tools.debugging;
// own
import io.github.dp3510.core.terminal.tools.AnsiText;

// LogLineLayout — the ONE fixed-column header layout every console
// log line emitter shares: LogEventRouterModule.formatEvent (the
// routed console/file line), ProcessingResult.logBuilder (the
// getLog() view of the same line) and
// TaskLogSessionControllerModule.buildLogLine (the task-log file
// line). ui-sdk's UiTerminalBootstrapSpool mirrors the same
// columns minus ANSI for the pre-tap scrollback.
//
// WHY SPACES, NOT '\t' — the retired format separated the
// "[date] [time]" field, the colored status prefix and the message
// with literal tab characters. A real terminal expands them to
// 8-cell stops, but every NON-emulator consumer renders the same
// bytes differently: the UI terminal's text painter measures a tab
// glyph at ~zero advance, so scrollback/spool/file views collapsed
// the columns the console showed aligned (the reported top-vs-
// bottom parity defect). Explicit space padding to fixed columns
// is byte-identical in EVERY renderer — emulator, text painter,
// file sink, capture — because there is no longer a control
// character whose meaning depends on the consumer.
//
// COLUMN CHOICE — the constants reproduce the columns the tab
// stops produced: "[yyyy-MM-dd] [HH:mm:ss.SSS]" is 27 visible
// chars so the first tab landed on column 32, and the 11-char
// visible status prefix then landed the message on column 48.
// Padding is computed on VISIBLE width (AnsiText.fetchVisibleLength
// treats the SGR escapes as zero-width), so the ANSI-colored prefix
// never shifts the columns.
final class LogLineLayout {

    // VARIABLES — fixed column positions (0-based cell columns)
    static final int DATE_TIME_FIELD_COLUMNS = 32;
    static final int MESSAGE_COLUMN = 48;

    // CONSTRUCTORS
    private LogLineLayout(

    ) {

    }

    // TOOLS — "[date] [time]" padded to DATE_TIME_FIELD_COLUMNS,
    // then the (possibly ANSI-colored) status prefix padded so the
    // message starts at MESSAGE_COLUMN; the caller appends the
    // message verbatim. Visible-width padding only — never tabs
    static String header(
        String date,
        String time,
        String coloredPrefix
    ) {
        StringBuilder builder = new StringBuilder();
        builder.append('[').append(date).append("] [").append(time).append(']');
        padVisibleTo(builder, DATE_TIME_FIELD_COLUMNS);
        builder.append(coloredPrefix);
        padVisibleTo(builder, MESSAGE_COLUMN);
        return builder.toString();
    }

    // EXPAND TABS — the data block and free-form messages can still
    // carry '\t' (Output.format indents with them). A terminal expands
    // a tab to the next 8-cell stop while the scrollback's text
    // painter measures it ~zero-width — the SAME divergence the
    // header padding fixed. Rewriting every tab to the spaces an
    // emulator would have produced keeps the rendered columns
    // byte-identical in EVERY consumer (emulator, text painter,
    // file sink, capture) because no control character survives.
    // ANSI escapes are copied verbatim and count zero width;
    // '\n'/'\r' reset the column like a real terminal
    static String expandTabs(
        String text
    ) {
        StringBuilder builder = new StringBuilder(text.length());
        int column = 0;
        boolean insideAnsiSequence = false;

        for (int i = 0; i < text.length(); i++) {
            char currentChar = text.charAt(i);

            if (insideAnsiSequence) {
                builder.append(currentChar);
                // CSI final byte (0x40-0x7E) ends the sequence —
                // broader than AnsiText's 'm'-only rule so a stray
                // non-SGR escape cannot swallow the rest of the line
                if (currentChar >= 0x40 && currentChar <= 0x7E)
                    insideAnsiSequence = false;

                continue;
            }

            if (currentChar == 27) {
                insideAnsiSequence = true;
                builder.append(currentChar);
                continue;
            }

            if (currentChar == '\t') {
                int spaces = 8 - (column % 8);

                for (int s = 0; s < spaces; s++)
                    builder.append(' ');

                column += spaces;
                continue;
            }

            builder.append(currentChar);

            if (currentChar == '\n' || currentChar == '\r')
                column = 0;
            else
                column++;
        }

        return builder.toString();
    }

    // caller holds a StringBuilder whose content may carry ANSI —
    // pads with spaces until the VISIBLE width reaches the column
    private static void padVisibleTo(
        StringBuilder builder,
        int column
    ) {
        int visibleLength = AnsiText.fetchVisibleLength(builder.toString());

        while (visibleLength < column) {
            builder.append(' ');
            visibleLength++;
        }
    }
}
