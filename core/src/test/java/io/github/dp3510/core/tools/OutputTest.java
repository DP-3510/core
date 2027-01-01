package io.github.dp3510.core.tools;
// java
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
// mvn
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
// own
import io.github.dp3510.core.TestSupport;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.modules.RuntimeResilienceConfigurationsModule;
import io.github.dp3510.core.modules.TerminalConfigurationsModule;
import io.github.dp3510.core.terminal.TerminalModule;
import io.github.dp3510.core.terminal.tools.AnsiText;
import io.github.dp3510.core.terminal.tools.ConsoleControllerModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class OutputTest {

    // s04 layer-styling tests install/remove TerminalConfigurationsModule
    // through the standard typed-module seam (LayerOutputTest precedent);
    // restore whatever was latched so later tests see the same state
    private final TerminalConfigurationsModule originalTerminalConfigurations =
        ModuleManager.getModule(TerminalConfigurationsModule.class);

    @AfterEach
    public void restoreTerminalConfigurations() {
        ModuleManager.removeModule(TerminalConfigurationsModule.class);
        if (this.originalTerminalConfigurations != null)
            ModuleManager.addModule(TerminalConfigurationsModule.class, this.originalTerminalConfigurations);
    }

    // 15-arg module fixture mirroring LayerOutputTest: only the styling
    // trio (enabled, layerStyles CSV, unclaimedStyle) varies per test
    private static TerminalConfigurationsModule stylingModule(
        boolean stylingEnabled,
        String layerStyles,
        String unclaimedStyle
    ) {
        return new TerminalConfigurationsModule(
            100, 8, 64, 100, 16, 64, 3, 300000, 64, 32,
            false, 2000,
            stylingEnabled, layerStyles, unclaimedStyle);
    }

    private static void installStylingModule(
        TerminalConfigurationsModule module
    ) {
        ModuleManager.removeModule(TerminalConfigurationsModule.class);
        ModuleManager.addModule(TerminalConfigurationsModule.class, module);
    }

    private static int countChar(
        String text,
        char target
    ) {
        int count = 0;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == target)
                count++;
        }
        return count;
    }

    private static int countEscapes(
        String text
    ) {
        int count = 0;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == 27)
                count++;
        }
        return count;
    }

    @Test
    public void testScalarAndArrayOutput() {
        assertEquals("name: core", Output.format("name", "core"));

        String expected = "numbers: [int[] size=3]\n" +
            "\t[0]: 1\n" +
            "\t[1]: 2\n" +
            "\t[2]: 3";

        assertEquals(expected, Output.format("numbers", new int[] { 1, 2, 3 }));
    }

    @Test
    public void testMapOutputPreservesOrderAndAlignsNames() {
        LinkedHashMap<String, Object> values = new LinkedHashMap<>();
        values.put("first", "one");
        values.put("second", 2);
        values.put("third", new int[] { 1, 2 });

        String expected = "values: [Map size=3]\n" +
            "\tfirst : one\n" +
            "\tsecond: 2\n" +
            "\tthird : [int[] size=2]\n" +
            "\t\t[0]: 1\n" +
            "\t\t[1]: 2";

        assertEquals(expected, Output.format("values", values));
    }

    @Test
    public void testObjectOutput() {
        ExampleObject object = new ExampleObject("hello", 42);

        String expected = "object: [ExampleObject]\n" +
            "\ttext  : hello\n" +
            "\tamount: 42";

        assertEquals(expected, Output.format("object", object));
    }

    @Test
    public void testCircularReferenceOutput() {
        ExampleNode node = new ExampleNode("root");
        node.next = node;

        String expected = "node: [ExampleNode]\n" +
            "\tname: root\n" +
            "\tnext: <circular reference [ExampleNode]>";

        assertEquals(expected, Output.format("node", node));
    }

    @Test
    public void testEscapingAndTruncationOutput() {
        assertEquals("text: line1\\nline2", Output.format("text", "line1\nline2"));
        assertEquals("text: abcd... <truncated, length=6>", Output.format("text", "abcdef", 3, 10, 4));
        assertEquals("price: 0.00000001", Output.format("price", new BigDecimal("0.00000001")));
    }

    @Test
    public void testMaxItemsOutput() {
        ArrayList<Integer> items = new ArrayList<>();
        for (int i = 1; i <= 5; i++) {
            items.add(i);
        }

        String expected = "items: [List size=5]\n" +
            "\t[0]: 1\n" +
            "\t[1]: 2\n" +
            "\t... 3 more elements";

        assertEquals(expected, Output.format("items", items, 3, 2, 500));
    }

    @Test
    public void testMaxDepthOutput() {
        LinkedHashMap<String, Object> innerValues = new LinkedHashMap<>();
        innerValues.put("inner", 1);

        LinkedHashMap<String, Object> outerValues = new LinkedHashMap<>();
        outerValues.put("outer", innerValues);

        String expected = "values: [Map size=1]\n" +
            "\touter: <max depth reached [Map]>";

        assertEquals(expected, Output.format("values", outerValues, 1, 10, 500));
    }

    @Test
    public void testSectionOutput() {
        LinkedHashMap<String, Object> firstGroup = new LinkedHashMap<>();
        firstGroup.put("one", 1);
        firstGroup.put("two", 2);

        LinkedHashMap<String, Object> groups = new LinkedHashMap<>();
        groups.put("First", firstGroup);
        groups.put("Second", "value");

        String expected = "\n=== Test section =======================================================\n\n" +
            "[First]\n" +
            "\tone: 1\n" +
            "\ttwo: 2\n" +
            "\n" +
            "Second: value\n";

        assertEquals(expected, Output.formatSection("Test section", groups));
    }

    @Test
    public void testNullAndEmptyOutput() {
        assertEquals("value: null", Output.format(null));
        assertEquals("items: [List size=0]", Output.format("items", new ArrayList<>()));
        assertEquals("\n=== Empty ==============================================================\n\n<empty>\n", Output.formatSection("Empty", new ArrayList<>()));
    }

    @Test
    public void testStrictSectionOutputUsesBlocksWithoutTypeNoise() {
        LinkedHashMap<String, Object> moduleRows = new LinkedHashMap<>();
        moduleRows.put("TERMINAL", Output.OutputStatus.ACTIVE);
        moduleRows.put("TRUST_EVERY_ONE_HTTP_CLIENT", Output.OutputStatus.FALLBACK);

        LinkedHashMap<String, Object> outputRows = new LinkedHashMap<>();
        outputRows.put("Module integration", moduleRows);

        String output = Output.formatSection("Core runtime status", outputRows);

        assertTrue(output.contains("=== Core runtime status"));
        assertTrue(output.contains("[Module integration]"));
        String[] lines = output.split("\n");
        int terminalArrowColumn = -1;
        int fallbackArrowColumn = -1;
        for (int i = 0; i < lines.length; i++) {
            if (lines[i].contains("[TERMINAL]"))
                terminalArrowColumn = lines[i].indexOf("=>");
            if (lines[i].contains("[TRUST_EVERY_ONE_HTTP_CLIENT]"))
                fallbackArrowColumn = lines[i].indexOf("=>");
        }

        assertTrue(terminalArrowColumn > 0);
        assertEquals(terminalArrowColumn, fallbackArrowColumn);
        assertFalse(output.contains("[Map size="));
    }

    @Test
    public void testHumanReadableSecretLabelsAreNotRedacted() {
        LinkedHashMap<String, Object> managementCommands = new LinkedHashMap<>();
        managementCommands.put("[$ sec-stats]", "outputs secrets status.");

        LinkedHashMap<String, Object> commandGroups = new LinkedHashMap<>();
        commandGroups.put("Modules & secrets management", managementCommands);

        String output = Output.formatSection("CORE commands", commandGroups);

        assertTrue(output.contains("[Modules & secrets management]"));
        assertTrue(output.contains("[$ sec-stats]: outputs secrets status."));
        assertFalse(output.contains("<redacted>"));
    }

    @Test
    public void testReadableSecretKeyPhrasesRemainRedacted() {
        LinkedHashMap<String, Object> values = new LinkedHashMap<>();
        values.put("access key", "super-secret");

        String output = Output.formatSection("Runtime status", values);

        assertTrue(output.contains("access key: <redacted>"));
        assertFalse(output.contains("super-secret"));
    }

    @Test
    public void testMachineReadableSecretNamesRemainRedacted() {
        LinkedHashMap<String, Object> values = new LinkedHashMap<>();
        values.put("SECRET_KEYS", "super-secret");

        String output = Output.formatSection("Runtime status", values);

        assertTrue(output.contains("SECRET_KEYS: <redacted>"));
        assertFalse(output.contains("super-secret"));
    }

    // c-08 regression fix — RUNTIME_RESILIENCE_CONSOLE_ASYNC_ENABLED
    // defaults ON, so ProcessingResult log lines reach System.out on a
    // daemon thread: a System.setOut capture window races the flush and
    // a previous test's queued lines can bleed into the next capture.
    // These two tests pin the SYNCHRONOUS console channel (the pre-c-04
    // contract) by swapping in a configurations module with the async
    // console knob off; every other knob keeps the documented default
    // (17-arg ctor, field order of RuntimeResilienceConfigurationsModule)
    private static RuntimeResilienceConfigurationsModule syncConsoleConfig() {
        return new RuntimeResilienceConfigurationsModule(
            70, 3, 30000L, 85, 4194304L, 0L,
            true, "",
            250L, 60000L,
            false, true,
            32, 1024, 8192,
            true, 1024
        );
    }

    @Test
    public void testProcessingResultDataOutput() {
        PrintStream originalOut = System.out;
        ByteArrayOutputStream outputStream = new ByteArrayOutputStream();

        RuntimeResilienceConfigurationsModule originalConfigurations =
            ModuleManager.getModule(RuntimeResilienceConfigurationsModule.class);

        try {
            ModuleManager.removeModule(RuntimeResilienceConfigurationsModule.class);
            ModuleManager.addModule(RuntimeResilienceConfigurationsModule.class, syncConsoleConfig());
            System.setOut(new PrintStream(outputStream));

            LinkedHashMap<String, Object> values = new LinkedHashMap<>();
            values.put("key", "value");

            ProcessingResult<?> result = ProcessingResult.successWithDataOutput(LogStatus.MESSAGE, "Test message.", values);
            assertFalse(result.getLog().contains("data:"));
        }
        finally {
            System.setOut(originalOut);
            ModuleManager.removeModule(RuntimeResilienceConfigurationsModule.class);
            if (originalConfigurations != null)
                ModuleManager.addModule(RuntimeResilienceConfigurationsModule.class, originalConfigurations);
        }

        String output = outputStream.toString(StandardCharsets.UTF_8);
        assertTrue(output.contains("Test message."));
        // the routed line expands tabs to 8-cell stops
        // (LogLineLayout.expandTabs) so every consumer renders the
        // same columns: "\n\t" -> newline + 8 spaces, "\n\t\t" ->
        // newline + 16 spaces
        assertTrue(output.contains("\n        data: [Map size=1]"));
        assertTrue(output.contains("\n                key: value"));
    }

    @Test
    public void testStandardProcessingResultDoesNotPrintData() {
        PrintStream originalOut = System.out;
        ByteArrayOutputStream outputStream = new ByteArrayOutputStream();

        RuntimeResilienceConfigurationsModule originalConfigurations =
            ModuleManager.getModule(RuntimeResilienceConfigurationsModule.class);

        try {
            ModuleManager.removeModule(RuntimeResilienceConfigurationsModule.class);
            ModuleManager.addModule(RuntimeResilienceConfigurationsModule.class, syncConsoleConfig());
            System.setOut(new PrintStream(outputStream));

            LinkedHashMap<String, Object> values = new LinkedHashMap<>();
            values.put("key", "value");

            ProcessingResult.success(LogStatus.MESSAGE, "Test message.", values);
        }
        finally {
            System.setOut(originalOut);
            ModuleManager.removeModule(RuntimeResilienceConfigurationsModule.class);
            if (originalConfigurations != null)
                ModuleManager.addModule(RuntimeResilienceConfigurationsModule.class, originalConfigurations);
        }

        String output = outputStream.toString(StandardCharsets.UTF_8);
        assertTrue(output.contains("Test message."));
        assertFalse(output.contains("key: value"));
    }

    @Test
    public void testFormatTableRendersIdenticalRowWidths() {
        ArrayList<String> headers = new ArrayList<>();
        headers.add("NAME");
        headers.add("VALUE");

        ArrayList<ArrayList<String>> rows = new ArrayList<>();
        ArrayList<String> shortRow = new ArrayList<>();
        shortRow.add("a");
        shortRow.add("x");
        ArrayList<String> longRow = new ArrayList<>();
        longRow.add("longer-name");
        longRow.add("why-not-a-much-longer-value");
        rows.add(shortRow);
        rows.add(longRow);

        String table = Output.formatTable("Test table", headers, rows);

        assertTrue(table.contains("=== Test table"));

        String[] lines = table.split("\n");
        int tableLineCount = 0;
        int expectedLength = -1;
        for (int i = 0; i < lines.length; i++) {
            if (!lines[i].startsWith("|"))
                continue;

            tableLineCount++;
            if (expectedLength < 0)
                expectedLength = lines[i].length();
            else
                assertEquals(expectedLength, lines[i].length());
        }

        // header + separator + 2 rows
        assertEquals(4, tableLineCount);
        assertTrue(table.contains("| NAME"));
        assertTrue(table.contains("longer-name"));
    }

    @Test
    public void testFormatTableTruncatesCellsAtMaxColumnLength() {
        ArrayList<String> headers = new ArrayList<>();
        headers.add("H");

        StringBuilder longValue = new StringBuilder();
        for (int i = 0; i < 100; i++) {
            longValue.append('x');
        }

        ArrayList<ArrayList<String>> rows = new ArrayList<>();
        ArrayList<String> row = new ArrayList<>();
        row.add(longValue.toString());
        rows.add(row);

        String table = Output.formatTable("Truncation", headers, rows);

        String expectedCell = longValue.substring(0, 59) + "~";
        assertTrue(table.contains("| " + expectedCell + " |"));
        assertFalse(table.contains(longValue.toString()));
    }

    @Test
    public void testFormatTableAnsiCellsKeepIdenticalVisibleWidths() {
        ArrayList<String> headers = new ArrayList<>();
        headers.add("PLAIN");
        headers.add("COLORED");

        ArrayList<ArrayList<String>> rows = new ArrayList<>();
        ArrayList<String> row = new ArrayList<>();
        row.add("1234567890");
        row.add(AnsiText.GREEN + "abc" + AnsiText.RESET);
        rows.add(row);

        String table = Output.formatTable("Ansi table", headers, rows);

        String[] lines = table.split("\n");
        int expectedVisibleLength = -1;
        int tableLineCount = 0;
        for (int i = 0; i < lines.length; i++) {
            if (!lines[i].startsWith("|"))
                continue;

            tableLineCount++;
            int visibleLength = AnsiText.fetchVisibleLength(lines[i]);
            if (expectedVisibleLength < 0)
                expectedVisibleLength = visibleLength;
            else
                assertEquals(expectedVisibleLength, visibleLength);
        }

        assertEquals(3, tableLineCount);
        assertTrue(table.contains(AnsiText.GREEN));
    }

    // strict-width invariant: control characters inside a cell (tabs,
    // bells, stray escapes — anything the terminal would render at a
    // width different from the measured one) are flattened to spaces so
    // no cell can shift the following columns
    @Test
    public void testFormatTableFlattensControlCharactersInCells() {
        ArrayList<String> headers = new ArrayList<>();
        headers.add("NAME");
        headers.add("VALUE");

        ArrayList<ArrayList<String>> rows = new ArrayList<>();
        ArrayList<String> plainRow = new ArrayList<>();
        plainRow.add("plain");
        plainRow.add("value");
        rows.add(plainRow);

        ArrayList<String> controlRow = new ArrayList<>();
        controlRow.add("ta\tb\u0007name");
        controlRow.add("va\tl\u0001ue");
        rows.add(controlRow);

        String table = Output.formatTable("Control chars", headers, rows);

        // no raw control character survives inside the rendered table
        for (int i = 0; i < table.length(); i++) {
            char currentChar = table.charAt(i);
            assertFalse(Character.isISOControl(currentChar) && currentChar != '\n',
                "A control character leaked into the table at index " + i + ": " + table);
        }

        // every bordered line has the identical visible width — the
        // flattened cells occupy exactly their measured columns
        String[] lines = table.split("\n");
        int expectedVisibleLength = -1;
        int tableLineCount = 0;
        for (int i = 0; i < lines.length; i++) {
            if (!lines[i].startsWith("|"))
                continue;

            tableLineCount++;
            int visibleLength = AnsiText.fetchVisibleLength(lines[i]);
            if (expectedVisibleLength < 0)
                expectedVisibleLength = visibleLength;
            else
                assertEquals(expectedVisibleLength, visibleLength);
        }

        // header + separator + 2 rows
        assertEquals(4, tableLineCount);
        assertTrue(table.contains("ta b name"));
        assertTrue(table.contains("va l ue"));
    }

    // a well-formed SGR sequence survives cell formatting (colored
    // cells keep working), while an ESC that does NOT open an SGR
    // sequence is flattened — AnsiText only treats 'm'-terminated
    // sequences as zero-width, so preserving anything else would break
    // the column math
    @Test
    public void testFormatTableKeepsSgrButFlattensStrayEscapes() {
        ArrayList<String> headers = new ArrayList<>();
        headers.add("COLORED");
        headers.add("STRAY");

        ArrayList<ArrayList<String>> rows = new ArrayList<>();
        ArrayList<String> row = new ArrayList<>();
        row.add(AnsiText.GREEN + "ok" + AnsiText.RESET);
        row.add("bad" + (char) 27 + "[2K" + "cell");
        rows.add(row);

        String table = Output.formatTable("Escapes", headers, rows);

        // the SGR color survives verbatim
        assertTrue(table.contains(AnsiText.GREEN + "ok" + AnsiText.RESET));

        // the non-SGR escape sequence lost its ESC — the literal
        // "[2K" text remains but occupies real columns
        assertFalse(table.contains("bad" + (char) 27));
        assertTrue(table.contains("bad [2Kcell"));

        String[] lines = table.split("\n");
        int expectedVisibleLength = -1;
        for (int i = 0; i < lines.length; i++) {
            if (!lines[i].startsWith("|"))
                continue;

            int visibleLength = AnsiText.fetchVisibleLength(lines[i]);
            if (expectedVisibleLength < 0)
                expectedVisibleLength = visibleLength;
            else
                assertEquals(expectedVisibleLength, visibleLength);
        }
    }

    // pen-state leak regression: a well-formed SGR sequence preserved in
    // a cell (env-var VALUES arrive as raw SGR text — gnome-terminal's
    // LESS_TERMCAP_* entries are literally ESC[1;32m) must be closed by
    // a reset INSIDE the cell, before the padding spaces and the " |"
    // separators, so the rendition cannot bleed into following rows
    @Test
    public void testFormatTableResetsAnsiStateInsideCell() {
        ArrayList<String> headers = new ArrayList<>();
        headers.add("NAME");
        headers.add("VALUE");

        ArrayList<ArrayList<String>> rows = new ArrayList<>();
        ArrayList<String> sgrRow = new ArrayList<>();
        sgrRow.add("LESS_TERMCAP_us");
        sgrRow.add("\u001B[1;32m" + "x");
        rows.add(sgrRow);

        ArrayList<String> plainRow = new ArrayList<>();
        plainRow.add("PLAIN_KEY");
        plainRow.add("plain-value");
        rows.add(plainRow);

        String table = Output.formatTable("Termcap leak", headers, rows);

        // the reset lands immediately after the cell's visible content,
        // before padRight's padding and the column separator
        assertTrue(table.contains("\u001B[1;32mx" + AnsiText.RESET),
            "SGR cell is not closed by a reset: " + table);

        String[] lines = table.split("\n");
        for (int i = 0; i < lines.length; i++) {
            if (lines[i].startsWith("|") && lines[i].contains("PLAIN_KEY")) {
                // the following plain row carries no escape bytes at
                // all — it cannot inherit the leaked pen state
                assertFalse(lines[i].contains("\u001B"),
                    "plain row inherited ANSI state: " + lines[i]);
            }
        }
    }

    // the reset is appended AFTER the column-width truncation so a
    // truncated SGR cell still closes its state
    @Test
    public void testFormatTableTruncatedAnsiCellStillResets() {
        ArrayList<String> headers = new ArrayList<>();
        headers.add("H");

        StringBuilder longColoredValue = new StringBuilder(AnsiText.GREEN);
        for (int i = 0; i < 100; i++) {
            longColoredValue.append('x');
        }

        ArrayList<ArrayList<String>> rows = new ArrayList<>();
        ArrayList<String> row = new ArrayList<>();
        row.add(longColoredValue.toString());
        rows.add(row);

        String table = Output.formatTable("Truncated ansi", headers, rows);

        // truncation marker followed by the appended reset — the cell
        // closes its green state even though it was cut at 60 columns
        assertTrue(table.contains("~" + AnsiText.RESET),
            "truncated ANSI cell lost its reset: " + table);
    }

    // cells without any escape byte keep their exact historical bytes —
    // no gratuitous reset is appended
    @Test
    public void testFormatTablePlainCellsGetNoReset() {
        ArrayList<String> headers = new ArrayList<>();
        headers.add("NAME");
        headers.add("VALUE");

        ArrayList<ArrayList<String>> rows = new ArrayList<>();
        ArrayList<String> row = new ArrayList<>();
        row.add("plain-name");
        row.add("plain-value");
        rows.add(row);

        String table = Output.formatTable("Plain table", headers, rows);

        for (int i = 0; i < table.length(); i++) {
            assertNotEquals(27, table.charAt(i),
                "a plain cell gained an escape byte at index " + i);
        }
    }

    @Test
    public void testFormatTablePrintsHeaderWhenRowsAreEmpty() {
        ArrayList<String> headers = new ArrayList<>();
        headers.add("NAME");
        headers.add("VALUE");

        String table = Output.formatTable("Empty rows", headers, new ArrayList<>());

        String[] lines = table.split("\n");
        int tableLineCount = 0;
        for (int i = 0; i < lines.length; i++) {
            if (lines[i].startsWith("|"))
                tableLineCount++;
        }

        assertEquals(2, tableLineCount);
        assertTrue(table.contains("| NAME"));
        assertTrue(table.contains("| VALUE"));
    }

    @Test
    public void testFormatTableRedactsSensitiveCells() {
        ArrayList<String> headers = new ArrayList<>();
        headers.add("KEY");
        headers.add("VALUE");

        ArrayList<ArrayList<String>> rows = new ArrayList<>();
        ArrayList<String> row = new ArrayList<>();
        row.add("API_TOKEN");
        row.add("super-secret-token-value");
        rows.add(row);

        String table = Output.formatTable("Secrets", headers, rows);

        assertTrue(table.contains("<redacted>"));
        assertFalse(table.contains("super-secret-token-value"));
    }

    @Test
    public void testFormatTableNullSafeFallbacks() {
        ArrayList<String> headers = new ArrayList<>();
        headers.add("NAME");

        ArrayList<ArrayList<String>> rows = new ArrayList<>();

        String nullHeaders = Output.formatTable("Broken", null, rows);
        assertTrue(nullHeaders.contains("=== Broken"));
        assertTrue(nullHeaders.contains("headers are null"));

        String nullRows = Output.formatTable("Header only", headers, null);
        assertTrue(nullRows.contains("| NAME"));
    }

    @Test
    public void testFormatTableNullAndEmptyCellsRenderAsSpace() {
        ArrayList<String> headers = new ArrayList<>();
        headers.add("A");
        headers.add("B");

        ArrayList<ArrayList<String>> rows = new ArrayList<>();
        ArrayList<String> row = new ArrayList<>();
        row.add(null);
        row.add("");
        rows.add(row);

        String table = Output.formatTable("Null cells", headers, rows);

        String[] lines = table.split("\n");
        int expectedLength = -1;
        for (int i = 0; i < lines.length; i++) {
            if (!lines[i].startsWith("|"))
                continue;

            if (expectedLength < 0)
                expectedLength = lines[i].length();
            else
                assertEquals(expectedLength, lines[i].length());
        }

        assertTrue(table.contains("|   |"));
    }

    @Test
    public void testFormatTableCapsRowWidthToConsoleWidth() {
        TerminalModule originalTerminal = ModuleManager.getTerminal();

        try {
            TerminalModule terminal = new TerminalModule(true);
            ConsoleControllerModule consoleController = new ConsoleControllerModule(
                new PrintStream(new ByteArrayOutputStream()),
                new PrintStream(new ByteArrayOutputStream()),
                new ByteArrayInputStream(new byte[0]));
            TestSupport.installConsoleController(terminal, consoleController);
            ModuleManager.setTerminal(terminal);

            // console probe reports 80 columns; the uncapped table
            // would exceed it and wrap mid-row in a real terminal
            ArrayList<String> headers = new ArrayList<>();
            headers.add("NAME");
            headers.add("VALUE");
            headers.add("LEN");
            headers.add("STATE");

            ArrayList<ArrayList<String>> rows = new ArrayList<>();
            ArrayList<String> row = new ArrayList<>();
            row.add("SOME_VERY_LONG_VARIABLE_NAME_THAT_WOULD_NEVER_FIT");
            row.add("a-rather-long-value-that-also-would-not-fit-neatly");
            row.add("123456789");
            row.add("system");
            rows.add(row);

            String table = Output.formatTable("Wide table", headers, rows);

            String[] lines = table.split("\n");
            int tableLineCount = 0;
            for (int i = 0; i < lines.length; i++) {
                if (!lines[i].startsWith("|"))
                    continue;

                tableLineCount++;
                assertTrue(
                    AnsiText.fetchVisibleLength(lines[i]) <= 80,
                    "table row exceeds the 80-column console cap: [" +
                        AnsiText.fetchVisibleLength(lines[i]) + "] " +
                        lines[i]);
            }

            // header + separator + 1 row all rendered strictly
            assertEquals(3, tableLineCount);
            // the over-long cells were honestly truncated, not wrapped
            assertTrue(table.contains("~"));
        }
        finally {
            ModuleManager.setTerminal(originalTerminal);
        }
    }

    @Test
    public void testNoteExternalTerminalWidthRedirectsTableCap() {
        TerminalModule originalTerminal = ModuleManager.getTerminal();

        try {
            TerminalModule terminal = new TerminalModule(true);
            ConsoleControllerModule consoleController = new ConsoleControllerModule(
                new PrintStream(new ByteArrayOutputStream()),
                new PrintStream(new ByteArrayOutputStream()),
                new ByteArrayInputStream(new byte[0]));
            TestSupport.installConsoleController(terminal, consoleController);
            ModuleManager.setTerminal(terminal);

            // stty probe latched 80; an embedded UI terminal reports
            // its own grid width and the table cap must follow it
            assertEquals(80, consoleController.fetchTerminalWidth());

            consoleController.noteExternalTerminalWidth(132);
            assertEquals(132, consoleController.fetchTerminalWidth());

            // degenerate reports are ignored honestly
            consoleController.noteExternalTerminalWidth(0);
            consoleController.noteExternalTerminalWidth(-5);
            assertEquals(132, consoleController.fetchTerminalWidth());

            ArrayList<String> headers = new ArrayList<>();
            headers.add("NAME");
            headers.add("VALUE");

            ArrayList<ArrayList<String>> rows = new ArrayList<>();
            ArrayList<String> row = new ArrayList<>();
            row.add("A_MEDIUM_LENGTH_VARIABLE_NAME");
            row.add("a-medium-length-value-that-needs-about-sixty-columns");
            rows.add(row);

            String table = Output.formatTable("Embedded width", headers, rows);

            for (String line : table.split("\n")) {
                if (line.startsWith("|"))
                    assertTrue(
                        AnsiText.fetchVisibleLength(line) <= 132,
                        "table row exceeds the reported 132-column cap: [" +
                            AnsiText.fetchVisibleLength(line) + "] " + line);
            }

            // the ~100-column row fits whole at 132 — under the stale
            // 80-column probe it would have been truncated with '~'
            assertTrue(table.contains(
                "a-medium-length-value-that-needs-about-sixty-columns"),
                "row was truncated — the external width was not applied");
        }
        finally {
            ModuleManager.setTerminal(originalTerminal);
        }
    }

    @Test
    public void testFormatTableWithoutConsoleProbeKeepsUncappedWidth() {
        TerminalModule originalTerminal = ModuleManager.getTerminal();

        try {
            // a terminal without an installed console controller —
            // the historical uncapped layout is preserved honestly
            ModuleManager.setTerminal(new TerminalModule(true));

            ArrayList<String> headers = new ArrayList<>();
            headers.add("NAME");
            headers.add("VALUE");

            ArrayList<ArrayList<String>> rows = new ArrayList<>();
            ArrayList<String> row = new ArrayList<>();
            row.add("x".repeat(60));
            row.add("y".repeat(60));
            rows.add(row);

            String table = Output.formatTable("Uncapped", headers, rows);

            String[] lines = table.split("\n");
            int expectedLength = -1;
            for (int i = 0; i < lines.length; i++) {
                if (!lines[i].startsWith("|"))
                    continue;

                int visibleLength = AnsiText.fetchVisibleLength(lines[i]);
                if (expectedLength < 0)
                    expectedLength = visibleLength;
                else
                    assertEquals(expectedLength, visibleLength);
            }

            // both cells sit at the 60-char column cap — wider than
            // any realistic console, proving no cap was applied
            assertTrue(expectedLength > 100);
        }
        finally {
            ModuleManager.setTerminal(originalTerminal);
        }
    }

    // ==================== s04 — layer-aware section/table titles ====================

    // null/blank layerId is the caller opt-out: byte-identical to the
    // pre-overload path, pinned against the SAME golden string the plain
    // signature produces
    @Test
    public void testLayerOverloadNullLayerIdIsByteIdentical() {
        LinkedHashMap<String, Object> firstGroup = new LinkedHashMap<>();
        firstGroup.put("one", 1);
        firstGroup.put("two", 2);

        LinkedHashMap<String, Object> groups = new LinkedHashMap<>();
        groups.put("First", firstGroup);
        groups.put("Second", "value");

        String expected = "\n=== Test section =======================================================\n\n" +
            "[First]\n" +
            "\tone: 1\n" +
            "\ttwo: 2\n" +
            "\n" +
            "Second: value\n";

        String plain = Output.formatSection("Test section", groups);
        assertEquals(expected, plain);
        assertEquals(plain, Output.formatSection(null, "Test section", groups));
        assertEquals(plain, Output.formatSection("   ", "Test section", groups));
        assertEquals(plain, Output.formatSection(null, "Test section", groups, 6, 100, 500));

        ArrayList<String> headers = new ArrayList<>();
        headers.add("NAME");
        headers.add("VALUE");

        ArrayList<ArrayList<String>> rows = new ArrayList<>();
        ArrayList<String> row = new ArrayList<>();
        row.add("a");
        row.add("x");
        rows.add(row);

        String plainTable = Output.formatTable("Layer table", headers, rows);
        assertEquals(plainTable, Output.formatTable(null, "Layer table", headers, rows));
        assertEquals(plainTable, Output.formatTable(" ", "Layer table", headers, rows, true));
        assertEquals(plainTable, Output.formatTable(null, "Layer table", headers, rows, true));
    }

    // a styled title must keep the SAME visible-width ruler as the plain
    // title — fetchSectionLine measures visible length, so the '=' count
    // is identical even though the styled title carries SGR bytes
    @Test
    public void testStyledSectionTitleKeepsVisibleWidthRuler() {
        installStylingModule(stylingModule(true, "mylayer=red", "gray"));

        String plainHeader = Output.formatSectionHeader(null, "Styled title");
        String styledHeader = Output.formatSectionHeader("mylayer", "Styled title");

        assertFalse(plainHeader.contains("\u001B"), "plain header gained escape bytes: " + plainHeader);
        assertTrue(styledHeader.contains(AnsiText.RED + "Styled title" + AnsiText.RESET),
            "styled title missing the layer SGR wrap: " + styledHeader);
        assertEquals(countChar(plainHeader, '='), countChar(styledHeader, '='),
            "styled title ruler width diverged from the plain ruler");

        // the full section output carries the same aligned header
        String section = Output.formatSection("mylayer", "Styled title", "value");
        assertTrue(section.startsWith(styledHeader),
            "formatSection header is not the shared decorated-title path: " + section);
        assertTrue(section.contains("value"));
    }

    // resolved-but-unconfigured buckets take the unclaimed style;
    // unconfigured non-special ids take the deterministic auto-palette —
    // both through LayerOutput.applyStyle, never raw config text
    @Test
    public void testUnclaimedAndAutoPaletteTitleStyles() {
        ModuleManager.removeModule(TerminalConfigurationsModule.class);

        // absent module -> defaults: unclaimed "gray" = [90m
        String appHeader = Output.formatSectionHeader("app", "Bucket");
        assertTrue(appHeader.contains(AnsiText.GRAY + "Bucket" + AnsiText.RESET),
            "app layer did not take the unclaimed style: " + appHeader);

        String unknownHeader = Output.formatSectionHeader("unknown", "Bucket");
        assertTrue(unknownHeader.contains(AnsiText.GRAY + "Bucket" + AnsiText.RESET),
            "unknown layer did not take the unclaimed style: " + unknownHeader);

        // auto-palette id -> deterministic style identical to LayerOutput's
        // own resolution (same id, same SGR, every call)
        String paletteId = "zeta-app";
        String expectedSgr = LayerOutput.fetchStyleSgr(paletteId);
        assertFalse(expectedSgr.isEmpty(), "auto-palette id resolved no style");
        assertEquals(expectedSgr, LayerOutput.fetchStyleSgr(paletteId));

        String paletteHeader = Output.formatSectionHeader(paletteId, "Bucket");
        assertTrue(paletteHeader.contains(expectedSgr + "Bucket" + AnsiText.RESET),
            "auto-palette title missing the resolved SGR: " + paletteHeader);
        assertEquals(paletteHeader, Output.formatSectionHeader(paletteId, "Bucket"));
    }

    // TERMINAL_OUTPUT_STYLING_ENABLED=false -> applyStyle passthrough ->
    // byte-identical plain output even with a configured layer id
    @Test
    public void testStylingDisabledRendersPlainTitles() {
        installStylingModule(stylingModule(false, "core=cyan,mylayer=red", "yellow"));

        LinkedHashMap<String, Object> groups = new LinkedHashMap<>();
        groups.put("Key", "value");

        String expected = "\n=== Disabled ===========================================================\n\n" +
            "Key: value\n";

        assertEquals(expected, Output.formatSection("Disabled", groups));
        assertEquals(expected, Output.formatSection("core", "Disabled", groups));
        assertEquals(expected, Output.formatSection("mylayer", "Disabled", groups));
        assertEquals(Output.formatSectionHeader(null, "T"),
            Output.formatSectionHeader("core", "T"));
    }

    // single-path proof: the decorated title reached through
    // formatSection/formatTable is byte-identical to a direct
    // formatSectionHeader call — there is exactly ONE header renderer
    @Test
    public void testFormatSectionHeaderIsTheSingleDecoratedTitlePath() {
        installStylingModule(stylingModule(true, "shared=green+bold", "gray"));

        String header = Output.formatSectionHeader("shared", "Shared");

        String section = Output.formatSection("shared", "Shared", "v");
        assertTrue(section.startsWith(header),
            "formatSection does not delegate to formatSectionHeader: " + section);

        ArrayList<String> headers = new ArrayList<>();
        headers.add("H");
        ArrayList<ArrayList<String>> rows = new ArrayList<>();
        ArrayList<String> row = new ArrayList<>();
        row.add("c");
        rows.add(row);

        String table = Output.formatTable("shared", "Shared", headers, rows);
        assertTrue(table.startsWith(header),
            "formatTable does not delegate to formatSectionHeader: " + table);

        // multi-code styles (color + flag) emit both SGR sequences and
        // still measure by visible width
        assertTrue(header.contains(AnsiText.GREEN + AnsiText.BOLD + "Shared" + AnsiText.RESET),
            "green+bold style did not emit both SGR codes: " + header);
        assertEquals(countChar(Output.formatSectionHeader(null, "Shared"), '='),
            countChar(header, '='));
    }

    // caller input can never break out of the style wrap: normalizeSectionName
    // escapes raw ESC BEFORE applyStyle wraps, so an injected escape lands
    // as literal "\u001b" text inside the styled title — never as bytes
    @Test
    public void testStyledTitleInjectionCannotBreakOut() {
        installStylingModule(stylingModule(true, "core=cyan", "gray"));

        String header = Output.formatSectionHeader("core", "evil\u001b[31mname");

        // exactly two ESC bytes: the cyan SGR and the closing RESET — the
        // injected ESC was flattened to literal text by escapeText
        assertEquals(2, countEscapes(header),
            "unexpected escape bytes in styled header: " + header.replace("\u001B", "<ESC>"));
        assertFalse(header.contains("\u001b[31m"),
            "injected raw SGR survived normalization: " + header);
        assertTrue(header.contains("evil\\u001b[31mname"),
            "injected ESC was not rendered as literal text: " + header);
    }

    private static class ExampleObject {

        // VARIABLES
        private final String text;
        private final int amount;

        // CONSTRUCTORS
        public ExampleObject(
            String text,
            int amount
        ) {
            this.text = text;
            this.amount = amount;
        }
    }

    private static class ExampleNode {

        // VARIABLES
        private final String name;
        private ExampleNode next;

        // CONSTRUCTORS
        public ExampleNode(
            String name
        ) {
            this.name = name;
        }
    }
}
