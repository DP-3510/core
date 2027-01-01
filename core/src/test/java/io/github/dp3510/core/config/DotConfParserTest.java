package io.github.dp3510.core.config;

import io.github.dp3510.core.tools.debugging.ProcessingResult;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

// DotConfParserTest — hermetic coverage of EVERY §2.5 grammar row
// (build-architecture-standard S2 acceptance 1): comments/blank
// lines, KEY=VALUE shape, whitespace around '=', inline comments,
// single/double quotes and their escape rules, unquoted interior
// spaces, the export prefix, KEY= empty-vs-absent, duplicate keys,
// malformed lines, BOM/CRLF and non-UTF8 rejection. Parsing is pure
// — no filesystem, no environment, no display.
class DotConfParserTest {

    private static Map<String, String> parseOk(String content) {
        ProcessingResult<Map<String, String>> result =
            DotConfParser.parse("test.conf", content.getBytes(StandardCharsets.UTF_8));

        assertNotNull(result);
        assertTrue(result.getSuccess(), result.getMessage());
        assertNotNull(result.getData());
        return result.getData();
    }

    private static void parseFails(String content) {
        ProcessingResult<Map<String, String>> result =
            DotConfParser.parse("test.conf", content.getBytes(StandardCharsets.UTF_8));

        assertNotNull(result);
        assertFalse(result.getSuccess(), "expected a parse failure for: " + content);
    }

    // ==================== structure ====================

    @Test
    void blankLinesAndCommentsAreIgnored() {
        Map<String, String> values = parseOk(
            "# leading comment\n"
                + "\n"
                + "   \n"
                + "# another comment\n"
                + "UI_LAB_THEME=paper\n"
                + "   # indented comment\n"
                + "UI_LAB_GPU_TEST=false\n");

        assertEquals(2, values.size());
        assertEquals("paper", values.get("UI_LAB_THEME"));
        assertEquals("false", values.get("UI_LAB_GPU_TEST"));
    }

    @Test
    void keyValueWithWhitespaceAroundEquals() {
        Map<String, String> values = parseOk(
            "UI_LAB_THEME = paper\n"
                + "UI_LAB_GPU_TEST\t=\tfalse\n");

        assertEquals("paper", values.get("UI_LAB_THEME"));
        assertEquals("false", values.get("UI_LAB_GPU_TEST"));
    }

    @Test
    void keyCharsetIsEnforced() {
        parseFails("1BAD=x\n");
        parseFails("BAD-KEY=x\n");
        parseFails("BAD KEY=x\n");
        parseFails("=x\n");
    }

    @Test
    void lineWithoutEqualsIsMalformed() {
        parseFails("UI_LAB_THEME\n");
        parseFails("just some text\n");
    }

    // ==================== values ====================

    @Test
    void unquotedValueKeepsInteriorSpaces() {
        Map<String, String> values = parseOk("UI_LAB_THEME=paper compact\n");
        assertEquals("paper compact", values.get("UI_LAB_THEME"));
    }

    @Test
    void unquotedInlineCommentNeedsPrecedingWhitespace() {
        Map<String, String> values = parseOk(
            "A=v # note\n"
                + "B=va#l\n"
                + "C=#starts-empty\n"
                + "D=two  spaces # tail\n");

        assertEquals("v", values.get("A"));
        assertEquals("va#l", values.get("B"));
        assertEquals("", values.get("C"));
        assertEquals("two  spaces", values.get("D"));
    }

    @Test
    void singleQuotesAreLiteral() {
        Map<String, String> values = parseOk(
            "A='a # b = c'\n"
                + "B='  padded  '\n"
                + "C='back\\slash stays'\n");

        assertEquals("a # b = c", values.get("A"));
        assertEquals("  padded  ", values.get("B"));
        // single quotes have NO escapes — a backslash is literal
        assertEquals("back\\slash stays", values.get("C"));
    }

    @Test
    void singleQuotedJunkAfterCloseIsMalformed() {
        parseFails("A='it''s'\n");
        parseFails("A='x'y\n");
    }

    @Test
    void doubleQuotesEscapeOnlyQuoteAndBackslash() {
        Map<String, String> values = parseOk(
            "A=\"say \\\"hi\\\"\"\n"
                + "B=\"back \\\\ slash\"\n"
                + "C=\"keeps \\n literal\"\n"
                + "D=\"a # b\"\n");

        assertEquals("say \"hi\"", values.get("A"));
        assertEquals("back \\ slash", values.get("B"));
        assertEquals("keeps \\n literal", values.get("C"));
        assertEquals("a # b", values.get("D"));
    }

    @Test
    void unterminatedQuotesAreMalformed() {
        parseFails("A='never closed\n");
        parseFails("A=\"never closed\n");
    }

    @Test
    void emptyValueIsPresentAndDistinctFromAbsent() {
        Map<String, String> values = parseOk(
            "EMPTY=\n"
                + "SPACED=   \n"
                + "QUOTED_EMPTY=''\n");

        assertTrue(values.containsKey("EMPTY"));
        assertEquals("", values.get("EMPTY"));
        assertEquals("", values.get("SPACED"));
        assertEquals("", values.get("QUOTED_EMPTY"));
        assertFalse(values.containsKey("ABSENT"));
    }

    @Test
    void exportPrefixIsStripped() {
        Map<String, String> values = parseOk(
            "export UI_LAB_THEME=paper\n"
                + "export   UI_LAB_GPU_TEST = true\n"
                + "exportFOO=not-stripped\n");

        assertEquals("paper", values.get("UI_LAB_THEME"));
        assertEquals("true", values.get("UI_LAB_GPU_TEST"));
        // no word boundary after "export" -> plain key
        assertEquals("not-stripped", values.get("exportFOO"));
    }

    @Test
    void duplicateKeyRejectsTheWholeFile() {
        parseFails("A=1\nA=2\n");
        // even across quoting styles
        parseFails("A=1\nA='2'\n");
    }

    // ==================== encoding ====================

    @Test
    void utf8BomIsStripped() {
        byte[] bytes = ("\uFEFFUI_LAB_THEME=paper\n").getBytes(StandardCharsets.UTF_8);
        ProcessingResult<Map<String, String>> result =
            DotConfParser.parse("bom.conf", bytes);

        assertTrue(result.getSuccess(), result.getMessage());
        assertEquals("paper", result.getData().get("UI_LAB_THEME"));
    }

    @Test
    void crlfLineEndingsAreAccepted() {
        Map<String, String> values = parseOk("UI_LAB_THEME=paper\r\nUI_LAB_GPU_TEST=false\r\n");
        assertEquals("paper", values.get("UI_LAB_THEME"));
        assertEquals("false", values.get("UI_LAB_GPU_TEST"));
    }

    @Test
    void nonUtf8BytesRejectTheFile() {
        byte[] bytes = new byte[] { 'A', '=', 'x', (byte) 0xFF, (byte) 0xFE, '\n' };
        ProcessingResult<Map<String, String>> result =
            DotConfParser.parse("bad.conf", bytes);

        assertNotNull(result);
        assertFalse(result.getSuccess());
    }

    @Test
    void valuesMayContainUtf8() {
        Map<String, String> values = parseOk("UI_LAB_THEME=caf\u00e9\n");
        assertEquals("caf\u00e9", values.get("UI_LAB_THEME"));
    }
}
