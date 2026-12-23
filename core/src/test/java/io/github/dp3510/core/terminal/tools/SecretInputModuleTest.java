package io.github.dp3510.core.terminal.tools;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.PipedInputStream;
import java.io.PipedOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

public class SecretInputModuleTest {

    private static final int TEST_MAX_LENGTH = 64;

    private static SecretInputModule secretInput(
        byte[] inputBytes,
        ByteArrayOutputStream maskOutput
    ) {
        return new SecretInputModule(
            new ByteArrayInputStream(inputBytes),
            new PrintStream(maskOutput, true, StandardCharsets.UTF_8),
            null, // stty disabled — no console in tests
            () -> true // interactive always available
        );
    }

    private static boolean isAllZero(
        char[] chars
    ) {
        if (chars == null)
            return false;

        for (int i = 0; i < chars.length; i++) {
            if (chars[i] != '\0')
                return false;
        }

        return true;
    }

    @Test
    public void testReadSecretReturnsCharsAndMasksOutput() {
        ByteArrayOutputStream maskOutput = new ByteArrayOutputStream();
        SecretInputModule module = secretInput("s3cr3t\n".getBytes(StandardCharsets.UTF_8), maskOutput);

        char[] prompt = "Password: ".toCharArray();
        io.github.dp3510.core.tools.debugging.ProcessingResult<char[]> result =
            module.readSecret(prompt, TEST_MAX_LENGTH);

        assertTrue(result.getSuccess());
        assertArrayEquals("s3cr3t".toCharArray(), result.getData());

        String mask = maskOutput.toString(StandardCharsets.UTF_8);
        assertTrue(mask.contains("Password: "));
        // one mask glyph per entered char, then the newline — the
        // secret itself must never appear in the output
        assertTrue(mask.contains("******"));
        assertFalse(mask.contains("s3cr3t"));

        // wipe discipline: the internal accumulation buffer was zeroed
        assertEquals(TEST_MAX_LENGTH, module.fetchLastWipedBufferSizeForTest());

        // the returned array is caller-owned — wipe it (the
        // writeSecret lane does this itself)
        java.util.Arrays.fill(result.getData(), '\0');
    }

    @Test
    public void testReadSecretNullPromptReadsSilentlyMasked() {
        ByteArrayOutputStream maskOutput = new ByteArrayOutputStream();
        SecretInputModule module = secretInput("hunter2\n".getBytes(StandardCharsets.UTF_8), maskOutput);

        io.github.dp3510.core.tools.debugging.ProcessingResult<char[]> result =
            module.readSecret(null, TEST_MAX_LENGTH);

        assertTrue(result.getSuccess());
        assertArrayEquals("hunter2".toCharArray(), result.getData());
        assertEquals("*******\n", maskOutput.toString(StandardCharsets.UTF_8));
    }

    @Test
    public void testReadSecretUtf8Multibyte() {
        ByteArrayOutputStream maskOutput = new ByteArrayOutputStream();
        SecretInputModule module = secretInput("päss\n".getBytes(StandardCharsets.UTF_8), maskOutput);

        io.github.dp3510.core.tools.debugging.ProcessingResult<char[]> result =
            module.readSecret(null, TEST_MAX_LENGTH);

        assertTrue(result.getSuccess());
        assertArrayEquals("päss".toCharArray(), result.getData());
        // 4 mask glyphs — one per decoded CHAR, not per byte
        assertEquals("****\n", maskOutput.toString(StandardCharsets.UTF_8));
    }

    @Test
    public void testReadSecretBackspaceEdits() {
        ByteArrayOutputStream maskOutput = new ByteArrayOutputStream();
        // "abc" + backspace + "X" + enter
        byte[] input = "abc\bX\n".getBytes(StandardCharsets.UTF_8);
        SecretInputModule module = secretInput(input, maskOutput);

        io.github.dp3510.core.tools.debugging.ProcessingResult<char[]> result =
            module.readSecret(null, TEST_MAX_LENGTH);

        assertTrue(result.getSuccess());
        assertArrayEquals("abX".toCharArray(), result.getData());
    }

    @Test
    public void testReadSecretCtrlCDeletesAccumulatedInput() {
        ByteArrayOutputStream maskOutput = new ByteArrayOutputStream();
        // "junk" + Ctrl-C (0x03) + "real" + enter — Ctrl-C mirrors the
        // line editor's clearLine: accumulated input is dropped
        byte[] input = new byte[] {'j', 'u', 'n', 'k', 3, 'r', 'e', 'a', 'l', '\n'};
        SecretInputModule module = secretInput(input, maskOutput);

        io.github.dp3510.core.tools.debugging.ProcessingResult<char[]> result =
            module.readSecret(null, TEST_MAX_LENGTH);

        assertTrue(result.getSuccess());
        assertArrayEquals("real".toCharArray(), result.getData());
    }

    @Test
    public void testReadSecretCarriageReturnSubmits() {
        ByteArrayOutputStream maskOutput = new ByteArrayOutputStream();
        SecretInputModule module = secretInput("s3cr3t\r\n".getBytes(StandardCharsets.UTF_8), maskOutput);

        io.github.dp3510.core.tools.debugging.ProcessingResult<char[]> result =
            module.readSecret(null, TEST_MAX_LENGTH);

        assertTrue(result.getSuccess());
        assertArrayEquals("s3cr3t".toCharArray(), result.getData());
    }

    @Test
    public void testReadSecretOverLengthRejectedAndWiped() {
        ByteArrayOutputStream maskOutput = new ByteArrayOutputStream();
        SecretInputModule module = secretInput("abcdef\n".getBytes(StandardCharsets.UTF_8), maskOutput);

        io.github.dp3510.core.tools.debugging.ProcessingResult<char[]> result =
            module.readSecret(null, 3);

        assertFalse(result.getSuccess());
        assertNull(result.getData());
        // rejected DURING accumulation — never truncated, never returned
        assertEquals(3, module.fetchLastWipedBufferSizeForTest());
    }

    @Test
    public void testReadSecretEscapeCancels() {
        ByteArrayOutputStream maskOutput = new ByteArrayOutputStream();
        SecretInputModule module = secretInput("abc\u001b[D\n".getBytes(StandardCharsets.UTF_8), maskOutput);

        io.github.dp3510.core.tools.debugging.ProcessingResult<char[]> result =
            module.readSecret(null, TEST_MAX_LENGTH);

        assertFalse(result.getSuccess());
        assertNull(result.getData());
        assertEquals(TEST_MAX_LENGTH, module.fetchLastWipedBufferSizeForTest());
    }

    @Test
    public void testReadSecretEofFails() {
        ByteArrayOutputStream maskOutput = new ByteArrayOutputStream();
        // stream closes with no newline — partial input is discarded
        SecretInputModule module = secretInput("partial".getBytes(StandardCharsets.UTF_8), maskOutput);

        io.github.dp3510.core.tools.debugging.ProcessingResult<char[]> result =
            module.readSecret(null, TEST_MAX_LENGTH);

        assertFalse(result.getSuccess());
        assertEquals(TEST_MAX_LENGTH, module.fetchLastWipedBufferSizeForTest());
    }

    @Test
    public void testReadSecretUnavailableInteractive() {
        SecretInputModule module = new SecretInputModule(
            new ByteArrayInputStream("s3cr3t\n".getBytes(StandardCharsets.UTF_8)),
            new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
            null,
            () -> false // lane reported unavailable (custom impl / test)
        );

        io.github.dp3510.core.tools.debugging.ProcessingResult<char[]> result =
            module.readSecret(null, TEST_MAX_LENGTH);

        assertFalse(result.getSuccess());
        // rejected BEFORE the accumulation buffer exists — nothing to wipe
        assertEquals(0, module.fetchLastWipedBufferSizeForTest());
    }

    @Test
    public void testReadSecretInvalidMaxLength() {
        ByteArrayOutputStream maskOutput = new ByteArrayOutputStream();
        SecretInputModule module = secretInput("s3cr3t\n".getBytes(StandardCharsets.UTF_8), maskOutput);

        io.github.dp3510.core.tools.debugging.ProcessingResult<char[]> result =
            module.readSecret(null, 0);

        assertFalse(result.getSuccess());
        assertEquals(0, module.fetchLastWipedBufferSizeForTest());
    }

    @Test
    public void testReadSecretEmptyInputReturnsEmptyArray() {
        ByteArrayOutputStream maskOutput = new ByteArrayOutputStream();
        SecretInputModule module = secretInput("\n".getBytes(StandardCharsets.UTF_8), maskOutput);

        io.github.dp3510.core.tools.debugging.ProcessingResult<char[]> result =
            module.readSecret(null, TEST_MAX_LENGTH);

        assertTrue(result.getSuccess());
        assertNotNull(result.getData());
        assertEquals(0, result.getData().length);
        assertTrue(isAllZero(result.getData()));
    }

    @Test
    public void testGetSecretInputIdAndAvailability() {
        ByteArrayOutputStream maskOutput = new ByteArrayOutputStream();
        SecretInputModule module = secretInput("x\n".getBytes(StandardCharsets.UTF_8), maskOutput);

        assertEquals("secret-input", module.getSecretInputId());
        assertTrue(module.isInteractiveSecretInputAvailable());
    }

    // =====================================================================
    // PIPED / NON-TTY LANE (secret-zero s2): the masked char[] lane
    // engages on ANY input stream — a ByteArrayInputStream feed IS the
    // piped-input case (no TTY, no console). These tests prove the byte
    // loop collects the answer as char[] with every buffer wiped; no
    // String is ever materialized for the secret on this path.
    // =====================================================================

    @Test
    public void testReadSecretNullAvailabilityProbeDefaultsToLaneReady() {
        // the null-probe fallback now reports lane READINESS, not TTY
        // presence: a non-TTY stream is a valid masked-lane source
        ByteArrayOutputStream maskOutput = new ByteArrayOutputStream();
        SecretInputModule module = new SecretInputModule(
            new ByteArrayInputStream("piped\n".getBytes(StandardCharsets.UTF_8)),
            new PrintStream(maskOutput, true, StandardCharsets.UTF_8),
            null, // stty disabled
            null  // default probe — must report ready without a TTY
        );

        assertTrue(module.isInteractiveSecretInputAvailable());

        io.github.dp3510.core.tools.debugging.ProcessingResult<char[]> result =
            module.readSecret(null, TEST_MAX_LENGTH);

        assertTrue(result.getSuccess());
        assertArrayEquals("piped".toCharArray(), result.getData());
        assertEquals(TEST_MAX_LENGTH, module.fetchLastWipedBufferSizeForTest());
    }

    @Test
    public void testReadSecretPipedCrLfSubmitDoesNotLeakLineFeed() {
        // piped "\r\n" line endings: the paired '\n' belongs to the
        // submit, never to the next secret — proven by a second read
        ByteArrayOutputStream maskOutput = new ByteArrayOutputStream();
        SecretInputModule module = secretInput(
            "first\r\nsecond\n".getBytes(StandardCharsets.UTF_8), maskOutput);

        io.github.dp3510.core.tools.debugging.ProcessingResult<char[]> first =
            module.readSecret(null, TEST_MAX_LENGTH);
        io.github.dp3510.core.tools.debugging.ProcessingResult<char[]> second =
            module.readSecret(null, TEST_MAX_LENGTH);

        assertTrue(first.getSuccess());
        assertTrue(second.getSuccess());
        assertArrayEquals("first".toCharArray(), first.getData());
        assertArrayEquals("second".toCharArray(), second.getData());
        assertEquals(TEST_MAX_LENGTH, module.fetchLastWipedBufferSizeForTest());
    }

    @Test
    public void testReadSecretPipedUtf8Multibyte() {
        // non-ASCII secret on a piped feed: incremental UTF-8 decode
        // into the char[] buffer — still no String materialization
        ByteArrayOutputStream maskOutput = new ByteArrayOutputStream();
        SecretInputModule module = secretInput(
            "pässwörd\n".getBytes(StandardCharsets.UTF_8), maskOutput);

        io.github.dp3510.core.tools.debugging.ProcessingResult<char[]> result =
            module.readSecret(null, TEST_MAX_LENGTH);

        assertTrue(result.getSuccess());
        assertArrayEquals("pässwörd".toCharArray(), result.getData());
        // one mask glyph per decoded CHAR — the secret never echoes
        assertFalse(maskOutput.toString(StandardCharsets.UTF_8)
            .contains("pässwörd"));
        assertEquals(TEST_MAX_LENGTH, module.fetchLastWipedBufferSizeForTest());
    }

    @Test
    public void testReadSecretSttyFailureDegradesToWarningAndStillReads() {
        // on non-TTY input stty fails (no /dev/tty): the read proceeds
        // through the EXISTING warning path — piped stdin has no tty
        // echo anyway, and the secret is still collected as char[]
        ByteArrayOutputStream maskOutput = new ByteArrayOutputStream();
        SecretInputModule module = new SecretInputModule(
            new ByteArrayInputStream("piped-secret\n".getBytes(StandardCharsets.UTF_8)),
            new PrintStream(maskOutput, true, StandardCharsets.UTF_8),
            new FailingSttyExecutor(), // stty unavailable — WARNING path
            () -> true
        );

        io.github.dp3510.core.tools.debugging.ProcessingResult<char[]> result =
            module.readSecret(null, TEST_MAX_LENGTH);

        assertTrue(result.getSuccess());
        assertArrayEquals("piped-secret".toCharArray(), result.getData());
        assertEquals(TEST_MAX_LENGTH, module.fetchLastWipedBufferSizeForTest());
        assertFalse(maskOutput.toString(StandardCharsets.UTF_8)
            .contains("piped-secret"));
    }

    // stty double whose every invocation fails — simulates the
    // non-TTY/piped case where no controlling terminal exists
    private static class FailingSttyExecutor extends SttyCommandExecutorModule {
        @Override
        public io.github.dp3510.core.tools.debugging.ProcessingResult<String> processing(
            String arguments
        ) {
            return io.github.dp3510.core.tools.debugging.ProcessingResult.error(
                io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus.ERROR,
                "stty is unavailable (test double).");
        }
    }

    @Test
    public void testReadSecretLoneCarriageReturnSubmitsAndSkipsPairedLineFeed() throws Exception {
        // a '\r' with NO further byte available submits immediately and
        // arms skipNextLineFeed — a '\n' arriving before the NEXT
        // secret belongs to the pair and must be skipped, not submit an
        // empty answer. Piped streams give the needed control: the
        // second write happens only after the first read returned
        PipedInputStream pipedInput = new PipedInputStream();
        PipedOutputStream pipedOutput = new PipedOutputStream(pipedInput);
        ByteArrayOutputStream maskOutput = new ByteArrayOutputStream();
        SecretInputModule module = new SecretInputModule(
            pipedInput,
            new PrintStream(maskOutput, true, StandardCharsets.UTF_8),
            null, // stty disabled — no console in tests
            () -> true
        );

        try {
            pipedOutput.write("abc\r".getBytes(StandardCharsets.UTF_8));
            pipedOutput.flush();

            io.github.dp3510.core.tools.debugging.ProcessingResult<char[]> first =
                module.readSecret(null, TEST_MAX_LENGTH);

            assertTrue(first.getSuccess(), first.getMessage());
            assertArrayEquals("abc".toCharArray(), first.getData());
            assertEquals(TEST_MAX_LENGTH, module.fetchLastWipedBufferSizeForTest());

            // the paired '\n' plus the real second answer
            pipedOutput.write("\nrest\n".getBytes(StandardCharsets.UTF_8));
            pipedOutput.flush();

            io.github.dp3510.core.tools.debugging.ProcessingResult<char[]> second =
                module.readSecret(null, TEST_MAX_LENGTH);

            assertTrue(second.getSuccess(), second.getMessage());
            // without skipNextLineFeed the leading '\n' would submit an
            // EMPTY answer here — "rest" proves the pair was consumed
            assertArrayEquals("rest".toCharArray(), second.getData());
        }
        finally {
            pipedOutput.close();
            pipedInput.close();
        }
    }

    @Test
    public void testTwoSequentialReads() {
        ByteArrayOutputStream maskOutput = new ByteArrayOutputStream();
        // two secrets submitted back-to-back
        SecretInputModule module = secretInput(
            "first\nsecond\n".getBytes(StandardCharsets.UTF_8), maskOutput);

        io.github.dp3510.core.tools.debugging.ProcessingResult<char[]> first =
            module.readSecret(null, TEST_MAX_LENGTH);
        io.github.dp3510.core.tools.debugging.ProcessingResult<char[]> second =
            module.readSecret(null, TEST_MAX_LENGTH);

        assertTrue(first.getSuccess());
        assertTrue(second.getSuccess());
        assertArrayEquals("first".toCharArray(), first.getData());
        assertArrayEquals("second".toCharArray(), second.getData());

        assertEquals(TEST_MAX_LENGTH, module.fetchLastWipedBufferSizeForTest());
    }
}
