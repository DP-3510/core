package io.github.dp3510.core.tools;
// java
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
// mvn
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class OutputTest {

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
        managementCommands.put("[$ secrets-stats]", "outputs secrets status.");

        LinkedHashMap<String, Object> commandGroups = new LinkedHashMap<>();
        commandGroups.put("Configurations & secrets management", managementCommands);

        String output = Output.formatSection("CORE commands", commandGroups);

        assertTrue(output.contains("[Configurations & secrets management]"));
        assertTrue(output.contains("[$ secrets-stats]: outputs secrets status."));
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

    @Test
    public void testProcessingResultDataOutput() {
        PrintStream originalOut = System.out;
        ByteArrayOutputStream outputStream = new ByteArrayOutputStream();

        try {
            System.setOut(new PrintStream(outputStream));

            LinkedHashMap<String, Object> values = new LinkedHashMap<>();
            values.put("key", "value");

            ProcessingResult<?> result = ProcessingResult.successWithDataOutput(LogStatus.MESSAGE, "Test message.", values);
            assertFalse(result.getLog().contains("data:"));
        }
        finally {
            System.setOut(originalOut);
        }

        String output = outputStream.toString(StandardCharsets.UTF_8);
        assertTrue(output.contains("Test message."));
        assertTrue(output.contains("\n\tdata: [Map size=1]"));
        assertTrue(output.contains("\n\t\tkey: value"));
    }

    @Test
    public void testStandardProcessingResultDoesNotPrintData() {
        PrintStream originalOut = System.out;
        ByteArrayOutputStream outputStream = new ByteArrayOutputStream();

        try {
            System.setOut(new PrintStream(outputStream));

            LinkedHashMap<String, Object> values = new LinkedHashMap<>();
            values.put("key", "value");

            ProcessingResult.success(LogStatus.MESSAGE, "Test message.", values);
        }
        finally {
            System.setOut(originalOut);
        }

        String output = outputStream.toString(StandardCharsets.UTF_8);
        assertTrue(output.contains("Test message."));
        assertFalse(output.contains("key: value"));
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
