package io.github.dp3510.core.terminal.tools;
// java
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
// core
// sdk
// own

public class AnsiTextTest {

    @Test
    public void testFetchVisibleLengthIgnoresEscapeSequences() {
        String coloredText = "[" + AnsiText.GREEN + "###" + AnsiText.RESET + "..] 38 %";

        assertEquals("[###..] 38 %".length(), AnsiText.fetchVisibleLength(coloredText));
    }

    @Test
    public void testFetchVisibleLengthIgnoresMultiCodeSequences() {
        String text = "a\u001B[38;5;208mb\u001B[0mc";

        assertEquals(3, AnsiText.fetchVisibleLength(text));
    }

    @Test
    public void testFetchVisibleLengthTreatsUnterminatedSequenceAsInvisible() {
        assertEquals(2, AnsiText.fetchVisibleLength("ab\u001B[31"));
    }

    @Test
    public void testPadRightPadsByVisibleLength() {
        String coloredText = AnsiText.GREEN + "###" + AnsiText.RESET;

        assertEquals(coloredText + "  ", AnsiText.padRight(coloredText, 5));
    }

    @Test
    public void testPadRightLeavesTooLongTextUnchanged() {
        String text = "abcdef";

        assertEquals(text, AnsiText.padRight(text, 3));
    }

    @Test
    public void testRepeatCharsRepeatsExactCount() {
        assertEquals("###", AnsiText.repeatChars('#', 3));
    }

    @Test
    public void testPadLeftPadsByVisibleLength() {
        String coloredText = AnsiText.GREEN + "###" + AnsiText.RESET;

        assertEquals("  " + coloredText, AnsiText.padLeft(coloredText, 5));
    }

    @Test
    public void testPadLeftLeavesTooLongTextUnchanged() {
        String text = "abcdef";

        assertEquals(text, AnsiText.padLeft(text, 3));
    }

    @Test
    public void testTruncateKeepsVisiblePrefixAndMarker() {
        assertEquals("abc~", AnsiText.truncate("abcdef", 4, '~'));
    }

    @Test
    public void testTruncateReturnsShortTextUnchanged() {
        assertEquals("abc", AnsiText.truncate("abc", 4, '~'));
        assertEquals("abc", AnsiText.truncate("abc", 3, '~'));
    }

    @Test
    public void testTruncatePreservesAnsiSequences() {
        String coloredText = AnsiText.GREEN + "abcdef" + AnsiText.RESET;
        String truncated = AnsiText.truncate(coloredText, 4, '~');

        assertEquals(4, AnsiText.fetchVisibleLength(truncated));
        assertTrue(truncated.contains(AnsiText.GREEN));
        assertTrue(truncated.endsWith(AnsiText.RESET));
        assertTrue(truncated.contains("abc~"));
    }

    @Test
    public void testTruncateEdgeLengths() {
        assertEquals("", AnsiText.truncate("abcdef", 0, '~'));
        assertEquals("", AnsiText.truncate("abcdef", -1, '~'));
        assertEquals("~", AnsiText.truncate("abcdef", 1, '~'));
    }

    @Test
    public void testRepeatCharsReturnsEmptyForNonPositiveCount() {
        assertEquals("", AnsiText.repeatChars('#', 0));
        assertEquals("", AnsiText.repeatChars('#', -2));
    }

    @Test
    public void testHuePaletteConstantsEmitExpectedSequences() {
        // style-grammar color whitelist (default has no code by design)
        assertEquals("\u001B[30m", AnsiText.BLACK);
        assertEquals("\u001B[31m", AnsiText.RED);
        assertEquals("\u001B[32m", AnsiText.GREEN);
        assertEquals("\u001B[33m", AnsiText.YELLOW);
        assertEquals("\u001B[34m", AnsiText.BLUE);
        assertEquals("\u001B[35m", AnsiText.MAGENTA);
        assertEquals("\u001B[36m", AnsiText.CYAN);
        assertEquals("\u001B[37m", AnsiText.WHITE);
        assertEquals("\u001B[90m", AnsiText.GRAY);
    }

    @Test
    public void testAttributePaletteConstantsEmitExpectedSequences() {
        // style-grammar flag whitelist
        assertEquals("\u001B[1m", AnsiText.BOLD);
        assertEquals("\u001B[2m", AnsiText.DIM);
        assertEquals("\u001B[3m", AnsiText.ITALIC);
        assertEquals("\u001B[4m", AnsiText.UNDERLINE);
    }

    @Test
    public void testStatusCompositeConstantsEmitExpectedSequences() {
        // verbatim sequences formerly inlined in the LogStatus color blocks
        assertEquals("\u001B[38;5;208m", AnsiText.ORANGE);
        assertEquals("\u001B[1;31m", AnsiText.BOLD_RED);
        assertEquals("\u001B[1;36m", AnsiText.BOLD_CYAN);
    }

    @Test
    public void testPaletteConstantsAreZeroWidthForPaddingMath() {
        String styled = AnsiText.BOLD + AnsiText.CYAN + "ab" + AnsiText.RESET;

        assertEquals(2, AnsiText.fetchVisibleLength(styled));
        assertEquals(styled + "  ", AnsiText.padRight(styled, 4));
    }
}
