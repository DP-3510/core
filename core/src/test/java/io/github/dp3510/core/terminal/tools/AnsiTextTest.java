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
    public void testRepeatCharsReturnsEmptyForNonPositiveCount() {
        assertEquals("", AnsiText.repeatChars('#', 0));
        assertEquals("", AnsiText.repeatChars('#', -2));
    }
}
