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
            "  [0]: 1\n" +
            "  [1]: 2\n" +
            "  [2]: 3";

        assertEquals(expected, Output.format("numbers", new int[] { 1, 2, 3 }));
    }

    @Test
    public void testMapOutputPreservesOrderAndAlignsNames() {
        LinkedHashMap<String, Object> values = new LinkedHashMap<>();
        values.put("first", "one");
        values.put("second", 2);
        values.put("third", new int[] { 1, 2 });

        String expected = "values: [Map size=3]\n" +
            "  first : one\n" +
            "  second: 2\n" +
            "  third : [int[] size=2]\n" +
            "    [0]: 1\n" +
            "    [1]: 2";

        assertEquals(expected, Output.format("values", values));
    }

    @Test
    public void testObjectOutput() {
        ExampleObject object = new ExampleObject("hello", 42);

        String expected = "object: [ExampleObject]\n" +
            "  text  : hello\n" +
            "  amount: 42";

        assertEquals(expected, Output.format("object", object));
    }

    @Test
    public void testCircularReferenceOutput() {
        ExampleNode node = new ExampleNode("root");
        node.next = node;

        String expected = "node: [ExampleNode]\n" +
            "  name: root\n" +
            "  next: <circular reference [ExampleNode]>";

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
            "  [0]: 1\n" +
            "  [1]: 2\n" +
            "  ... 3 more elements";

        assertEquals(expected, Output.format("items", items, 3, 2, 500));
    }

    @Test
    public void testMaxDepthOutput() {
        LinkedHashMap<String, Object> innerValues = new LinkedHashMap<>();
        innerValues.put("inner", 1);

        LinkedHashMap<String, Object> outerValues = new LinkedHashMap<>();
        outerValues.put("outer", innerValues);

        String expected = "values: [Map size=1]\n" +
            "  outer: <max depth reached [Map]>";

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

        String expected = "\n=== Test section ===\n\n" +
            "First : [Map size=2]\n" +
            "  one: 1\n" +
            "  two: 2\n" +
            "\n" +
            "Second: value\n";

        assertEquals(expected, Output.formatSection("Test section", groups));
    }

    @Test
    public void testNullAndEmptyOutput() {
        assertEquals("value: null", Output.format(null));
        assertEquals("items: [List size=0]", Output.format("items", new ArrayList<>()));
        assertEquals("\n=== Empty ===\n\n<empty>\n", Output.formatSection("Empty", new ArrayList<>()));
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
        assertTrue(output.contains("\n\t  key: value"));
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
