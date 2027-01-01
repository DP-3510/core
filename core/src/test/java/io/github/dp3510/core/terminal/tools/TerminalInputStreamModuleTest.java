package io.github.dp3510.core.terminal.tools;
// java
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PipedInputStream;
import java.io.PipedOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.terminal.LxTerminalCompletionProviderInt;
import io.github.dp3510.core.modules.TerminalConfigurationsModule;
import io.github.dp3510.core.terminal.invocation.TerminalCompletionCandidate;
import io.github.dp3510.core.terminal.invocation.TerminalCompletionContext;
import io.github.dp3510.core.terminal.invocation.TerminalCompletionResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

public class TerminalInputStreamModuleTest {

    private TerminalConfigurationsModule previousConfigurationsModule;

    @BeforeEach
    public void saveConfigurationsModule() {
        this.previousConfigurationsModule =
            ModuleManager.getModule(TerminalConfigurationsModule.class);
    }

    @AfterEach
    public void restoreConfigurationsModule() {
        if (this.previousConfigurationsModule == null)
            ModuleManager.removeModule(TerminalConfigurationsModule.class);
        else
            ModuleManager.replaceModule(
                TerminalConfigurationsModule.class,
                this.previousConfigurationsModule);
    }

    @AfterEach
    public void releaseLeakedFooterLease() {
        // the footer lease is static, so every test must leave it free for the next one
        ConsoleControllerModule cleanupController = new ConsoleControllerModule(
            new PrintStream(new ByteArrayOutputStream()),
            new PrintStream(new ByteArrayOutputStream()),
            new ByteArrayInputStream(new byte[0]),
            80
        );

        // a legacy unscoped commit releases a leaked unscoped lease
        cleanupController.commitFooterLine(new TerminalFooterLine("cleanup", "cleanup", 7, 80));
    }

    // SUPPORT
    private TerminalFooterLine buildFooterLine(
        String text
    ) {
        return new TerminalFooterLine(text, text, text.length(), 80);
    }

    private TerminalFooterBlock buildFooterBlock(
        int rowCount
    ) {
        List<TerminalFooterLine> lines = new ArrayList<>();

        for (int i = 0; i < rowCount; i++)
            lines.add(buildFooterLine("progress-row-" + (i + 1)));

        return new TerminalFooterBlock(lines);
    }

    private boolean awaitOutput(
        ByteArrayOutputStream capturedBytes,
        String expectedContent,
        long timeoutMillis
    ) {
        long deadline = System.currentTimeMillis() + timeoutMillis;

        while (System.currentTimeMillis() < deadline) {
            synchronized (capturedBytes) {
                if (new String(capturedBytes.toByteArray(), StandardCharsets.UTF_8).contains(expectedContent))
                    return true;
            }

            try {
                Thread.sleep(10);
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }

        return false;
    }

    // TESTS
    @Test
    public void testFooterBlockRejectsInvalidLineLists() {
        TerminalFooterBlock nullBlock = new TerminalFooterBlock(null);
        assertTrue(nullBlock.getLines().isEmpty());
        assertEquals(0, nullBlock.getVisibleWidth());

        TerminalFooterBlock emptyBlock = new TerminalFooterBlock(new ArrayList<>());
        assertTrue(emptyBlock.getLines().isEmpty());

        List<TerminalFooterLine> linesWithNull = new ArrayList<>();
        linesWithNull.add(buildFooterLine("row"));
        linesWithNull.add(null);

        TerminalFooterBlock nullElementBlock = new TerminalFooterBlock(linesWithNull);
        assertTrue(nullElementBlock.getLines().isEmpty());
    }

    @Test
    public void testFooterBlockExposesOrderedUnmodifiableLinesAndMaxWidth() {
        TerminalFooterBlock footerBlock = buildFooterBlock(3);

        assertEquals(3, footerBlock.getLines().size());
        assertEquals("progress-row-1", footerBlock.getLines().get(0).getColoredText());
        assertEquals("progress-row-3", footerBlock.getLines().get(2).getColoredText());
        assertEquals(80, footerBlock.getVisibleWidth());

        assertThrows(UnsupportedOperationException.class, new Executable() {
            @Override
            public void execute() {
                footerBlock.getLines().add(buildFooterLine("extra"));
            }
        });
    }

    @Test
    public void testFooterBlockDrawsRowsRootToLeafAndEraseCountsAllRows() {
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();
        PrintStream originalOut = new PrintStream(outputCapture);

        ConsoleControllerModule consoleController = new ConsoleControllerModule(originalOut, new PrintStream(new ByteArrayOutputStream()), new ByteArrayInputStream(new byte[0]), 80);

        TerminalInputStreamModule terminalInputStream = consoleController.fetchTerminalInputStream();
        terminalInputStream.setFooterBlock(buildFooterBlock(3));

        terminalInputStream.repaintFooterUnderLock();

        String output = new String(outputCapture.toByteArray(), StandardCharsets.UTF_8);
        assertEquals("progress-row-1\nprogress-row-2\nprogress-row-3", output);
        assertTrue(terminalInputStream.fetchFooterBlockDrawn());

        outputCapture.reset();
        terminalInputStream.eraseFooter();

        // the cursor rests on the last of three progress rows, so the erase
        // moves two rows up and clears downward
        String eraseOutput = new String(outputCapture.toByteArray(), StandardCharsets.UTF_8);
        assertEquals("\r" + "\u001B[" + "2A" + "\u001B[" + "J", eraseOutput);
        assertFalse(terminalInputStream.fetchFooterBlockDrawn());
    }

    @Test
    public void testSingleRowBlockKeepsSingleLineEraseGeometry() {
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();
        PrintStream originalOut = new PrintStream(outputCapture);

        ConsoleControllerModule consoleController = new ConsoleControllerModule(originalOut, new PrintStream(new ByteArrayOutputStream()), new ByteArrayInputStream(new byte[0]), 80);

        TerminalInputStreamModule terminalInputStream = consoleController.fetchTerminalInputStream();
        terminalInputStream.setFooterBlock(buildFooterBlock(1));

        terminalInputStream.repaintFooterUnderLock();

        String output = new String(outputCapture.toByteArray(), StandardCharsets.UTF_8);
        assertEquals("progress-row-1", output);

        outputCapture.reset();
        terminalInputStream.eraseFooter();

        // one progress row: the cursor already rests on it, no row-up move
        String eraseOutput = new String(outputCapture.toByteArray(), StandardCharsets.UTF_8);
        assertEquals("\r" + "\u001B[" + "J", eraseOutput);
    }

    @Test
    public void testNullBlockFallsBackToSingleConsoleFooterLine() {
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();
        PrintStream originalOut = new PrintStream(outputCapture);

        ConsoleControllerModule consoleController = new ConsoleControllerModule(originalOut, new PrintStream(new ByteArrayOutputStream()), new ByteArrayInputStream(new byte[0]), 80);

        TerminalFooterLine footerLine = buildFooterLine("single-progress-row");
        consoleController.renderFooterLine(footerLine);

        TerminalInputStreamModule terminalInputStream = consoleController.fetchTerminalInputStream();
        outputCapture.reset();

        terminalInputStream.repaintFooterUnderLock();

        String output = new String(outputCapture.toByteArray(), StandardCharsets.UTF_8);
        assertTrue(output.endsWith("single-progress-row"));
        assertFalse(output.contains("\n"));
    }

    @Test
    public void testInputSubmissionEraseMovesUpAcrossAllProgressRows() throws Exception {
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();
        PrintStream originalOut = new PrintStream(outputCapture, true, "UTF-8");

        PipedInputStream pipedInput = new PipedInputStream();
        PipedOutputStream pipedOutput = new PipedOutputStream(pipedInput);

        ConsoleControllerModule consoleController = new ConsoleControllerModule(originalOut, new PrintStream(new ByteArrayOutputStream()), pipedInput, 80);

        TerminalInputStreamModule terminalInputStream = consoleController.fetchTerminalInputStream();
        terminalInputStream.setFooterBlock(buildFooterBlock(3));

        Thread readerThread = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    terminalInputStream.read();
                }
                catch (Exception e) {

                }
            }
        });

        readerThread.start();

        // the composite frame draws three progress rows above the input row
        assertTrue(awaitOutput(outputCapture, "progress-row-3\n> ", 2000));

        pipedOutput.write("\n".getBytes(StandardCharsets.UTF_8));
        pipedOutput.flush();

        assertTrue(awaitOutput(outputCapture, "> \n", 2000));
        readerThread.join(2000);

        String output;
        synchronized (outputCapture) {
            output = new String(outputCapture.toByteArray(), StandardCharsets.UTF_8);
        }

        // the input row sits below three progress rows, so the erase moves
        // three rows up from the cursor before clearing downward
        assertTrue(output.contains("\r" + "\u001B[" + "3A" + "\u001B[" + "J"));

        pipedOutput.close();
        pipedInput.close();
    }

    // SUPPORT — editor feature harnesses (test-02, line-editor.md §2.2-2.7)

    // chunked-delivery editor harness: a real ConsoleControllerModule +
    // TerminalInputStreamModule reading from a PipedInputStream whose
    // bytes arrive in whatever chunks the test writes; a collector thread
    // drains pendingLine bytes into submittedLines (one entry per
    // submitted LOGICAL line, '\n'-terminated)
    private class EditorHarness {

        private final ByteArrayOutputStream outputCapture;
        private final PipedInputStream pipedInput;
        private final PipedOutputStream pipedOutput;
        private final TerminalInputStreamModule inputStream;
        private final List<String> submittedLines;
        private final Thread collectorThread;

        EditorHarness() throws IOException {
            this.outputCapture = new ByteArrayOutputStream();
            this.pipedInput = new PipedInputStream();
            this.pipedOutput = new PipedOutputStream(this.pipedInput);

            ConsoleControllerModule consoleController = new ConsoleControllerModule(
                new PrintStream(this.outputCapture, true, "UTF-8"),
                new PrintStream(new ByteArrayOutputStream()),
                this.pipedInput,
                80);

            this.inputStream = consoleController.fetchTerminalInputStream();
            this.submittedLines = Collections.synchronizedList(new ArrayList<String>());

            this.collectorThread = new Thread(new Runnable() {
                @Override
                public void run() {
                    collectSubmittedLines();
                }
            });
            this.collectorThread.setDaemon(true);
            this.collectorThread.start();
        }

        private void collectSubmittedLines() {
            ByteArrayOutputStream lineBytes = new ByteArrayOutputStream();

            try {
                while (true) {
                    int inputByte = inputStream.read();

                    if (inputByte == -1)
                        break;

                    if (inputByte == '\n') {
                        synchronized (submittedLines) {
                            submittedLines.add(new String(
                                lineBytes.toByteArray(), StandardCharsets.UTF_8));
                        }
                        lineBytes.reset();
                    }
                    else
                        lineBytes.write(inputByte);
                }
            }
            catch (Exception e) {

            }
        }

        TerminalInputStreamModule fetchInputStream() {
            return this.inputStream;
        }

        void type(
            String text
        ) throws IOException {
            this.pipedOutput.write(text.getBytes(StandardCharsets.UTF_8));
            this.pipedOutput.flush();
        }

        void typeBytes(
            int... bytes
        ) throws IOException {
            byte[] rawBytes = new byte[bytes.length];

            for (int i = 0; i < bytes.length; i++)
                rawBytes[i] = (byte) bytes[i];

            this.pipedOutput.write(rawBytes);
            this.pipedOutput.flush();
        }

        void awaitPrompt() {
            assertTrue(awaitOutput(this.outputCapture, "> ", 3000),
                "Terminal prompt was not drawn.");
        }

        boolean awaitOutputContains(
            String expectedContent,
            long timeoutMillis
        ) {
            return awaitOutput(this.outputCapture, expectedContent, timeoutMillis);
        }

        boolean awaitOutputSuffix(
            String expectedSuffix,
            long timeoutMillis
        ) {
            // qualified: the harness method shadows the outer 3-arg
            // overload of the same name
            return TerminalInputStreamModuleTest.this.awaitOutputSuffix(
                this.outputCapture, expectedSuffix, timeoutMillis);
        }

        boolean awaitOutputCount(
            String needle,
            int minCount,
            long timeoutMillis
        ) {
            return TerminalInputStreamModuleTest.this.awaitOutputCount(
                this.outputCapture, needle, minCount, timeoutMillis);
        }

        boolean awaitSubmittedCount(
            int expectedCount,
            long timeoutMillis
        ) {
            long deadline = System.currentTimeMillis() + timeoutMillis;

            while (System.currentTimeMillis() < deadline) {
                synchronized (this.submittedLines) {
                    if (this.submittedLines.size() >= expectedCount)
                        return true;
                }

                try {
                    Thread.sleep(10);
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return false;
                }
            }

            return false;
        }

        List<String> fetchSubmittedLines() {
            synchronized (this.submittedLines) {
                return new ArrayList<>(this.submittedLines);
            }
        }

        String fetchOutput() {
            synchronized (this.outputCapture) {
                return new String(this.outputCapture.toByteArray(), StandardCharsets.UTF_8);
            }
        }

        void resetOutput() {
            synchronized (this.outputCapture) {
                this.outputCapture.reset();
            }
        }

        void pauseMillis(
            long millis
        ) {
            try {
                Thread.sleep(millis);
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }

        void close() {
            this.inputStream.close();

            try {
                this.collectorThread.join(3000);
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }

            try {
                this.pipedOutput.close();
            }
            catch (IOException e) {

            }

            try {
                this.pipedInput.close();
            }
            catch (IOException e) {

            }
        }
    }

    // queue-backed completion provider stub: returns the configured
    // result for every query and records the linePrefix it was asked
    // about; optionally throws to exercise the editor's failure path
    private static class StubCompletionProvider
        implements LxTerminalCompletionProviderInt {

        private TerminalCompletionResult result;
        private boolean throwOnFetch;
        private final List<String> seenLinePrefixes;

        StubCompletionProvider() {
            this.result = TerminalCompletionResult.none();
            this.throwOnFetch = false;
            this.seenLinePrefixes = Collections.synchronizedList(new ArrayList<String>());
        }

        void setResult(
            TerminalCompletionResult result
        ) {
            this.result = result;
        }

        void setThrowOnFetch(
            boolean throwOnFetch
        ) {
            this.throwOnFetch = throwOnFetch;
        }

        List<String> fetchSeenLinePrefixes() {
            synchronized (this.seenLinePrefixes) {
                return new ArrayList<>(this.seenLinePrefixes);
            }
        }

        @Override
        public ProcessingResult<TerminalCompletionResult> fetchCandidates(
            String linePrefix,
            int cursorOffset
        ) {
            synchronized (this.seenLinePrefixes) {
                this.seenLinePrefixes.add(linePrefix);
            }

            if (this.throwOnFetch)
                throw new IllegalStateException("Injected provider failure.");

            return ProcessingResult.success(this.result);
        }
    }

    private static TerminalCompletionResult completionResult(
        TerminalCompletionCandidate... candidates
    ) {
        return TerminalCompletionResult.of(
            TerminalCompletionContext.COMMAND_NAME,
            Arrays.asList(candidates));
    }

    private boolean awaitOutputSuffix(
        ByteArrayOutputStream capturedBytes,
        String expectedSuffix,
        long timeoutMillis
    ) {
        long deadline = System.currentTimeMillis() + timeoutMillis;

        while (System.currentTimeMillis() < deadline) {
            synchronized (capturedBytes) {
                String output = new String(capturedBytes.toByteArray(), StandardCharsets.UTF_8);
                if (output.endsWith(expectedSuffix))
                    return true;
            }

            try {
                Thread.sleep(10);
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }

        return false;
    }

    private boolean awaitOutputCount(
        ByteArrayOutputStream capturedBytes,
        String needle,
        int minCount,
        long timeoutMillis
    ) {
        long deadline = System.currentTimeMillis() + timeoutMillis;

        while (System.currentTimeMillis() < deadline) {
            synchronized (capturedBytes) {
                String output = new String(capturedBytes.toByteArray(), StandardCharsets.UTF_8);
                if (countOccurrences(output, needle) >= minCount)
                    return true;
            }

            try {
                Thread.sleep(10);
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }

        return false;
    }

    private static int countOccurrences(
        String haystack,
        String needle
    ) {
        int count = 0;
        int index = 0;

        while (index <= haystack.length() - needle.length()) {
            int found = haystack.indexOf(needle, index);
            if (found < 0)
                break;

            count++;
            index = found + needle.length();
        }

        return count;
    }

    private void installTerminalConfigurations(
        int historyMaxSize,
        int completionMaxRows
    ) {
        TerminalConfigurationsModule configurations = new TerminalConfigurationsModule(
            historyMaxSize, completionMaxRows, 64, 100,
            16, 64, 3, 300000, 64);

        if (this.previousConfigurationsModule == null)
            assertTrue(ModuleManager.addModule(
                TerminalConfigurationsModule.class, configurations));
        else
            assertTrue(ModuleManager.replaceModule(
                TerminalConfigurationsModule.class, configurations));
    }

    private void uninstallTerminalConfigurations() {
        ModuleManager.removeModule(TerminalConfigurationsModule.class);
    }

    // TESTS — TAB completion (line-editor.md §2.2-2.3)

    @Test
    public void testTabWithoutProviderIsNoOp() throws Exception {
        EditorHarness harness = new EditorHarness();

        try {
            harness.awaitPrompt();
            harness.type("x");
            harness.typeBytes(9);
            harness.type("y\n");

            assertTrue(harness.awaitSubmittedCount(1, 3000));
            assertEquals("xy", harness.fetchSubmittedLines().get(0));
        }
        finally {
            harness.close();
        }
    }

    @Test
    public void testInjectKeyBytesBehavesAsGenuineTyping() throws Exception {
        // the raw-key lane (UI terminal keystrokes) appends to the
        // SAME inner ring stdin bytes feed: the editor must process
        // injected bytes as typing — the '> ' prompt redraw, BUFFER
        // editing and the submitted line are identical to piped input
        EditorHarness harness = new EditorHarness();

        try {
            harness.awaitPrompt();

            byte[] typed = "gate-echo".getBytes(StandardCharsets.UTF_8);
            ProcessingResult<Boolean> injected = harness.fetchInputStream()
                .injectKeyBytes(typed, 0, typed.length);
            assertNotNull(injected);
            assertTrue(injected.getSuccess(),
                () -> "key-byte injection must succeed: "
                    + (injected.getMessage() != null ? injected.getMessage() : ""));

            // ENTER as the terminal byte 0x0D — the editor's own
            // submit path, never a bypass
            byte[] enter = { 0x0D };
            ProcessingResult<Boolean> enterInjected =
                harness.fetchInputStream().injectKeyBytes(enter, 0, 1);
            assertNotNull(enterInjected);
            assertTrue(enterInjected.getSuccess());

            assertTrue(harness.awaitSubmittedCount(1, 3000));
            assertEquals("gate-echo", harness.fetchSubmittedLines().get(0));
            assertTrue(harness.awaitOutputContains("> gate-echo", 3000),
                "the editor must echo the injected line at the prompt");

            // validation parity with injectInputBytes — a null payload
            // is an honest error, never a throw
            ProcessingResult<Boolean> rejected =
                harness.fetchInputStream().injectKeyBytes(null, 0, 0);
            assertNotNull(rejected);
            assertFalse(rejected.getSuccess());
        }
        finally {
            harness.close();
        }
    }

    @Test
    public void testTabCompletionCommonPrefixAmbiguousExactFlow() throws Exception {
        EditorHarness harness = new EditorHarness();
        StubCompletionProvider provider = new StubCompletionProvider();

        provider.setResult(completionResult(
            TerminalCompletionCandidate.of("help", "Shows help", true),
            TerminalCompletionCandidate.of("hello", "Says hello", true)));
        harness.fetchInputStream().setCompletionProvider(provider);

        try {
            harness.awaitPrompt();
            harness.type("he");

            // first TAB: longest common prefix "hel" replaces the token
            harness.typeBytes(9);
            assertTrue(harness.awaitOutputSuffix("> hel", 3000));

            // second TAB: no extension possible -> ambiguous rows render
            // directly above the input row, in candidate order
            harness.typeBytes(9);
            assertTrue(harness.awaitOutputContains("Shows help", 3000));
            assertTrue(harness.awaitOutputContains("Says hello", 3000));

            String output = harness.fetchOutput();
            int helpRow = output.indexOf("Shows help");
            int helloRow = output.indexOf("Says hello");
            int inputRow = output.lastIndexOf("> hel");
            assertTrue(helpRow >= 0 && helloRow > helpRow && inputRow > helloRow,
                "Candidate rows must render above the input row in order.");

            // a repeated TAB on an unchanged buffer re-renders the list
            harness.typeBytes(9);
            assertTrue(harness.awaitOutputCount("Says hello", 2, 3000));

            // ANY buffer mutation clears the visible list: typing 'l'
            // repaints without candidate rows and the erase sequence
            // still counts the two drawn completion rows
            harness.resetOutput();
            harness.type("l");
            assertTrue(harness.awaitOutputSuffix("> hell", 3000));

            String mutationOutput = harness.fetchOutput();
            assertFalse(mutationOutput.contains("Shows help"));
            assertFalse(mutationOutput.contains("Says hello"));
            assertTrue(mutationOutput.contains("\u001B[2A"),
                "Erase must move up across the two drawn completion rows.");

            // TAB now refilters to the single "hello" candidate and
            // extends the token; a further TAB hits the exact-single
            // case and appends the declared trailing space
            harness.typeBytes(9);
            assertTrue(harness.awaitOutputSuffix("> hello", 3000));

            harness.typeBytes(9);
            assertTrue(harness.awaitOutputSuffix("> hello ", 3000));

            harness.type("\n");
            assertTrue(harness.awaitSubmittedCount(1, 3000));
            assertEquals("hello ", harness.fetchSubmittedLines().get(0));

            // the provider saw the evolving line prefixes
            List<String> seenPrefixes = provider.fetchSeenLinePrefixes();
            assertTrue(seenPrefixes.contains("he"));
            assertTrue(seenPrefixes.contains("hel"));
            assertTrue(seenPrefixes.contains("hell"));
            assertTrue(seenPrefixes.contains("hello"));
        }
        finally {
            harness.close();
        }
    }

    @Test
    public void testTabCompletionExactSingleWithoutAppendSpace() throws Exception {
        EditorHarness harness = new EditorHarness();
        StubCompletionProvider provider = new StubCompletionProvider();

        provider.setResult(completionResult(
            TerminalCompletionCandidate.of("--dry-run")));
        harness.fetchInputStream().setCompletionProvider(provider);

        try {
            harness.awaitPrompt();
            harness.type("--dry");

            // common-prefix extension to the full flag
            harness.typeBytes(9);
            assertTrue(harness.awaitOutputSuffix("> --dry-run", 3000));

            // exact single candidate with appendSpace=false inserts
            // nothing further — the submitted line has no trailing space
            harness.typeBytes(9);
            harness.type("\n");

            assertTrue(harness.awaitSubmittedCount(1, 3000));
            assertEquals("--dry-run", harness.fetchSubmittedLines().get(0));
        }
        finally {
            harness.close();
        }
    }

    @Test
    public void testTabCompletionCandidateRowsClearOnEmptyResult() throws Exception {
        EditorHarness harness = new EditorHarness();
        StubCompletionProvider provider = new StubCompletionProvider();

        provider.setResult(completionResult(
            TerminalCompletionCandidate.of("alpha"),
            TerminalCompletionCandidate.of("beta")));
        harness.fetchInputStream().setCompletionProvider(provider);

        try {
            harness.awaitPrompt();
            harness.typeBytes(9);

            // empty token + no common prefix -> ambiguous list
            assertTrue(harness.awaitOutputContains("alpha", 3000));
            assertTrue(harness.awaitOutputContains("beta", 3000));

            // an empty candidate set clears the already-visible list —
            // stale candidates are worse than none (line-editor.md §2.2)
            provider.setResult(TerminalCompletionResult.none());
            harness.resetOutput();
            harness.typeBytes(9);

            assertTrue(harness.awaitOutputSuffix("> ", 3000));
            String output = harness.fetchOutput();
            assertFalse(output.contains("alpha"));
            assertFalse(output.contains("beta"));
        }
        finally {
            harness.close();
        }
    }

    @Test
    public void testTabCompletionThrowingProviderIsIgnored() throws Exception {
        EditorHarness harness = new EditorHarness();
        StubCompletionProvider provider = new StubCompletionProvider();

        provider.setThrowOnFetch(true);
        harness.fetchInputStream().setCompletionProvider(provider);

        try {
            harness.awaitPrompt();
            harness.type("a");
            harness.typeBytes(9);
            harness.type("b\n");

            assertTrue(harness.awaitSubmittedCount(1, 3000));
            assertEquals("ab", harness.fetchSubmittedLines().get(0));
        }
        finally {
            harness.close();
        }
    }

    @Test
    public void testTabCompletionRowsComposeWithProgressBlock() throws Exception {
        EditorHarness harness = new EditorHarness();
        StubCompletionProvider provider = new StubCompletionProvider();

        provider.setResult(completionResult(
            TerminalCompletionCandidate.of("alpha"),
            TerminalCompletionCandidate.of("beta")));
        harness.fetchInputStream().setCompletionProvider(provider);
        harness.fetchInputStream().setFooterBlock(buildFooterBlock(2));

        try {
            harness.awaitPrompt();
            harness.typeBytes(9);

            // ordering invariant: metrics -> progress -> completion ->
            // input, all inside ONE erase/redraw batch
            assertTrue(harness.awaitOutputContains(
                "progress-row-2\nalpha\nbeta\n> ", 3000));

            // submitting erases across progress(2) + completion(2)
            // footer rows plus the input row geometry
            harness.type("\n");
            assertTrue(harness.awaitOutputContains("\u001B[4A", 3000));
            assertTrue(harness.awaitSubmittedCount(1, 3000));
        }
        finally {
            harness.close();
        }
    }

    @Test
    public void testTabCompletionMaxRowsDefaultCapAndOverflowRow() throws Exception {
        EditorHarness harness = new EditorHarness();
        StubCompletionProvider provider = new StubCompletionProvider();

        // absent-module default TERMINAL_COMPLETION_MAX_ROWS = 8
        uninstallTerminalConfigurations();

        List<TerminalCompletionCandidate> candidates = new ArrayList<>();
        for (int i = 1; i <= 12; i++)
            candidates.add(TerminalCompletionCandidate.of(
                String.format("cand-%02d", i)));

        provider.setResult(TerminalCompletionResult.of(
            TerminalCompletionContext.COMMAND_NAME, candidates));
        harness.fetchInputStream().setCompletionProvider(provider);

        try {
            harness.awaitPrompt();
            harness.type("c");

            // first TAB extends to the common prefix "cand-"
            harness.typeBytes(9);
            assertTrue(harness.awaitOutputSuffix("> cand-", 3000));

            harness.resetOutput();
            harness.typeBytes(9);

            // 12 candidates capped at 8 rows + a "… +4 more" overflow row
            assertTrue(harness.awaitOutputContains("cand-08", 3000));
            assertTrue(harness.awaitOutputContains("… +4 more", 3000));

            String output = harness.fetchOutput();
            assertFalse(output.contains("cand-09"));
            assertFalse(output.contains("cand-12"));
        }
        finally {
            harness.close();
        }
    }

    @Test
    public void testTabCompletionMaxRowsHonorsConfiguredCap() throws Exception {
        EditorHarness harness = new EditorHarness();
        StubCompletionProvider provider = new StubCompletionProvider();

        installTerminalConfigurations(100, 3);

        List<TerminalCompletionCandidate> candidates = new ArrayList<>();
        for (int i = 1; i <= 12; i++)
            candidates.add(TerminalCompletionCandidate.of(
                String.format("cand-%02d", i)));

        provider.setResult(TerminalCompletionResult.of(
            TerminalCompletionContext.COMMAND_NAME, candidates));
        harness.fetchInputStream().setCompletionProvider(provider);

        try {
            harness.awaitPrompt();
            harness.type("c");
            harness.typeBytes(9);
            assertTrue(harness.awaitOutputSuffix("> cand-", 3000));

            harness.resetOutput();
            harness.typeBytes(9);

            // configured cap 3 -> 3 rows + "… +9 more"
            assertTrue(harness.awaitOutputContains("cand-03", 3000));
            assertTrue(harness.awaitOutputContains("… +9 more", 3000));

            String output = harness.fetchOutput();
            assertFalse(output.contains("cand-04"));
        }
        finally {
            harness.close();
        }
    }

    // TESTS — `\` continuation (line-editor.md §2.4)

    @Test
    public void testContinuationDefersSubmitAndSubmitsLogicalLine() throws Exception {
        EditorHarness harness = new EditorHarness();

        try {
            harness.awaitPrompt();
            harness.type("foo\\");
            harness.type("\n");

            // the fragment (including the backslash) is echoed for
            // scrollback but NOTHING is submitted yet
            assertTrue(harness.awaitOutputContains("> foo\\\n", 3000));
            harness.pauseMillis(250);
            assertTrue(harness.fetchSubmittedLines().isEmpty());

            harness.type("bar");
            harness.type("\n");

            // the Scanner seam sees ONE logical line: "foobar"
            assertTrue(harness.awaitSubmittedCount(1, 3000));
            assertEquals("foobar", harness.fetchSubmittedLines().get(0));

            // the final fragment echoes under the continuation prompt
            assertTrue(harness.awaitOutputContains("> bar\n", 3000));
        }
        finally {
            harness.close();
        }
    }

    @Test
    public void testContinuationPreservesSpaceBeforeBackslash() throws Exception {
        EditorHarness harness = new EditorHarness();

        try {
            harness.awaitPrompt();
            harness.type("a \\");
            harness.type("\n");
            harness.type("b\n");

            // `a \` + `b` -> `a b` (bash-faithful: only the backslash is deleted)
            assertTrue(harness.awaitSubmittedCount(1, 3000));
            assertEquals("a b", harness.fetchSubmittedLines().get(0));
        }
        finally {
            harness.close();
        }
    }

    @Test
    public void testContinuationAndOperatorGetsSpacePad() throws Exception {
        EditorHarness harness = new EditorHarness();

        try {
            harness.awaitPrompt();
            harness.type("cmd1 &&\\");
            harness.type("\n");
            harness.type("cmd2\n");

            // `cmd1 &&\` + `cmd2` -> `cmd1 && cmd2`: the && space-pad
            // ruling keeps the chain grammar whitespace-separated
            assertTrue(harness.awaitSubmittedCount(1, 3000));
            assertEquals("cmd1 && cmd2", harness.fetchSubmittedLines().get(0));
        }
        finally {
            harness.close();
        }
    }

    @Test
    public void testContinuationNonOperatorTrailingTokenIsNotPadded() throws Exception {
        EditorHarness harness = new EditorHarness();

        try {
            harness.awaitPrompt();
            harness.type("x&&\\");
            harness.type("\n");
            harness.type("y\n");

            // the pad applies ONLY to a bare trailing && / &&* token —
            // `x&&` stays glued: `x&&y`
            assertTrue(harness.awaitSubmittedCount(1, 3000));
            assertEquals("x&&y", harness.fetchSubmittedLines().get(0));
        }
        finally {
            harness.close();
        }
    }

    @Test
    public void testLiteralBackslashVariantsSubmitLiterally() throws Exception {
        EditorHarness harness = new EditorHarness();

        try {
            harness.awaitPrompt();

            // trailing whitespace after `\` makes it a literal, not a
            // continuation trigger
            harness.type("x\\ ");
            harness.type("\n");

            // a mid-line backslash is an ordinary character
            harness.type("a\\b");
            harness.type("\n");

            assertTrue(harness.awaitSubmittedCount(2, 3000));
            List<String> lines = harness.fetchSubmittedLines();
            assertEquals("x\\ ", lines.get(0));
            assertEquals("a\\b", lines.get(1));
        }
        finally {
            harness.close();
        }
    }

    @Test
    public void testContinuationHistoryStoresLogicalLineOnce() throws Exception {
        EditorHarness harness = new EditorHarness();

        try {
            harness.awaitPrompt();
            harness.type("first\n");

            // two-fragment continuation submits ONE logical line "pq"
            harness.type("p\\");
            harness.type("\n");
            harness.type("q\n");

            assertTrue(harness.awaitSubmittedCount(2, 3000));
            List<String> lines = harness.fetchSubmittedLines();
            assertEquals("first", lines.get(0));
            assertEquals("pq", lines.get(1));

            // recalling once yields the logical line (fragments were
            // never separate history entries); resubmitting it is a
            // consecutive duplicate and is suppressed
            harness.type("\u001B[A");
            harness.type("\n");
            assertTrue(harness.awaitSubmittedCount(3, 3000));
            assertEquals("pq", harness.fetchSubmittedLines().get(2));

            // two recalls reach "first" — proof the suppressed resubmit
            // did not grow history (otherwise both recalls give "pq")
            harness.type("\u001B[A\u001B[A");
            harness.type("\n");
            assertTrue(harness.awaitSubmittedCount(4, 3000));
            assertEquals("first", harness.fetchSubmittedLines().get(3));
        }
        finally {
            harness.close();
        }
    }

    // TESTS — history rework (line-editor.md §2.5)

    @Test
    public void testHistoryStoresAllLineKindsAsTyped() throws Exception {
        EditorHarness harness = new EditorHarness();

        try {
            harness.awaitPrompt();
            harness.type("gc\n$ gc\nvar-get FOO && var\n");
            assertTrue(harness.awaitSubmittedCount(3, 3000));

            // bare, $-prefixed and chained lines are all stored AS TYPED;
            // walking to the oldest entry recalls "gc" first
            harness.type("\u001B[A\u001B[A\u001B[A\n");
            assertTrue(harness.awaitSubmittedCount(4, 3000));
            assertEquals("gc", harness.fetchSubmittedLines().get(3));

            // next oldest reachable is "$ gc" — the $ sigil is stored
            harness.type("\u001B[A\u001B[A\u001B[A\n");
            assertTrue(harness.awaitSubmittedCount(5, 3000));
            assertEquals("$ gc", harness.fetchSubmittedLines().get(4));

            // and the chained line is stored as ONE entry
            harness.type("\u001B[A\u001B[A\u001B[A\n");
            assertTrue(harness.awaitSubmittedCount(6, 3000));
            assertEquals("var-get FOO && var", harness.fetchSubmittedLines().get(5));
        }
        finally {
            harness.close();
        }
    }

    @Test
    public void testHistoryConsecutiveDuplicatesSuppressedUnderCap() throws Exception {
        EditorHarness harness = new EditorHarness();

        // cap 3 makes the dedup observable: without dedup the fourth
        // "three" would evict "one" and recalls would end at "two"
        installTerminalConfigurations(3, 8);

        try {
            harness.awaitPrompt();
            harness.type("one\ntwo\nthree\nthree\n");
            assertTrue(harness.awaitSubmittedCount(4, 3000));

            // history is [one, two, three]; three recalls land on "one"
            harness.type("\u001B[A\u001B[A\u001B[A\n");
            assertTrue(harness.awaitSubmittedCount(5, 3000));
            assertEquals("one", harness.fetchSubmittedLines().get(4));
        }
        finally {
            harness.close();
        }
    }

    @Test
    public void testHistoryNonConsecutiveDuplicatesAreStored() throws Exception {
        EditorHarness harness = new EditorHarness();

        try {
            harness.awaitPrompt();
            harness.type("apple\nbanana\napple\n");
            assertTrue(harness.awaitSubmittedCount(3, 3000));

            // all three entries exist — three recalls land on the
            // OLDEST "apple" (a wrong non-consecutive dedup would clamp
            // at "banana" instead)
            harness.type("\u001B[A\u001B[A\u001B[A\n");
            assertTrue(harness.awaitSubmittedCount(4, 3000));
            assertEquals("apple", harness.fetchSubmittedLines().get(3));
        }
        finally {
            harness.close();
        }
    }

    @Test
    public void testHistoryVarCapEvictsOldestEntries() throws Exception {
        EditorHarness harness = new EditorHarness();

        installTerminalConfigurations(2, 8);

        try {
            harness.awaitPrompt();
            harness.type("one\ntwo\nthree\n");
            assertTrue(harness.awaitSubmittedCount(3, 3000));

            // cap 2 keeps [two, three]; recalls clamp at "two" — "one"
            // is unreachable (without eviction the oldest recall is
            // "one")
            harness.type("\u001B[A\u001B[A\u001B[A\n");
            assertTrue(harness.awaitSubmittedCount(4, 3000));
            assertEquals("two", harness.fetchSubmittedLines().get(3));
        }
        finally {
            harness.close();
        }
    }

    @Test
    public void testHistoryAbsentModuleDefaultsTo100Entries() throws Exception {
        EditorHarness harness = new EditorHarness();

        uninstallTerminalConfigurations();

        try {
            harness.awaitPrompt();

            StringBuilder batch = new StringBuilder();
            for (int i = 1; i <= 105; i++)
                batch.append(String.format("l%03d\n", i));

            harness.type(batch.toString());
            assertTrue(harness.awaitSubmittedCount(105, 20000));

            // with the default cap of 100 the oldest reachable entry is
            // "l006"; 105 recalls clamp there — "l001" was evicted
            StringBuilder recalls = new StringBuilder();
            for (int i = 0; i < 105; i++)
                recalls.append("\u001B[A");

            harness.type(recalls.toString());
            harness.type("\n");

            assertTrue(harness.awaitSubmittedCount(106, 20000));
            assertEquals("l006", harness.fetchSubmittedLines().get(105));
        }
        finally {
            harness.close();
        }
    }

    @Test
    public void testHistoryInteractiveSupplierSuppression() throws Exception {
        EditorHarness harness = new EditorHarness();
        final AtomicBoolean interactiveActive = new AtomicBoolean(false);

        harness.fetchInputStream().setInteractiveInputActiveSupplier(
            new java.util.function.BooleanSupplier() {
                @Override
                public boolean getAsBoolean() {
                    return interactiveActive.get();
                }
            });

        try {
            harness.awaitPrompt();
            harness.type("before\n");
            assertTrue(harness.awaitSubmittedCount(1, 3000));

            // a line submitted while an interactive command holds the
            // input slot is a command ANSWER, not a command — it must
            // never enter history even though it IS submitted. Each
            // flag flip is gated on the previous submit completing so
            // the supplier state is deterministic.
            interactiveActive.set(true);
            harness.type("s3cr3t\n");
            assertTrue(harness.awaitSubmittedCount(2, 3000));
            interactiveActive.set(false);
            harness.type("after\n");
            assertTrue(harness.awaitSubmittedCount(3, 3000));
            List<String> lines = harness.fetchSubmittedLines();
            assertEquals("before", lines.get(0));
            assertEquals("s3cr3t", lines.get(1));
            assertEquals("after", lines.get(2));

            // history is [before, after]: two recalls land on "before"
            harness.type("\u001B[A\u001B[A\n");
            assertTrue(harness.awaitSubmittedCount(4, 3000));
            assertEquals("before", harness.fetchSubmittedLines().get(3));
        }
        finally {
            harness.close();
        }
    }

    @Test
    public void testHistoryThrowingSupplierFailsSuppress() throws Exception {
        EditorHarness harness = new EditorHarness();

        try {
            harness.awaitPrompt();
            harness.type("keep\n");
            assertTrue(harness.awaitSubmittedCount(1, 3000));

            // a throwing supplier fails SUPPRESS — interactive answers
            // can carry secrets, so unverifiable state never stores
            harness.fetchInputStream().setInteractiveInputActiveSupplier(
                new java.util.function.BooleanSupplier() {
                    @Override
                    public boolean getAsBoolean() {
                        throw new IllegalStateException("Injected supplier failure.");
                    }
                });

            harness.type("hidden\n");
            assertTrue(harness.awaitSubmittedCount(2, 3000));

            // history is still [keep]: the recall lands on "keep"
            harness.type("\u001B[A\n");
            assertTrue(harness.awaitSubmittedCount(3, 3000));
            assertEquals("keep", harness.fetchSubmittedLines().get(2));
        }
        finally {
            harness.close();
        }
    }

    @Test
    public void testHistoryApprovalFlagSuppression() throws Exception {
        EditorHarness harness = new EditorHarness();

        try {
            harness.awaitPrompt();
            harness.type("keep\n");
            assertTrue(harness.awaitSubmittedCount(1, 3000));

            // approval-prompt answers (y/n/--change-args …) are
            // suppressed via the flag for the prompt's duration
            harness.fetchInputStream().setHistorySuppressed(true);
            harness.type("y\n");
            assertTrue(harness.awaitSubmittedCount(2, 3000));
            harness.fetchInputStream().setHistorySuppressed(false);

            harness.type("cmd\n");
            assertTrue(harness.awaitSubmittedCount(3, 3000));

            // history is [keep, cmd]: two recalls land on "keep"
            harness.type("\u001B[A\u001B[A\n");
            assertTrue(harness.awaitSubmittedCount(4, 3000));
            assertEquals("keep", harness.fetchSubmittedLines().get(3));
        }
        finally {
            harness.close();
        }
    }

    // TESTS — escape-sequence robustness (line-editor.md §2.7)

    @Test
    public void testSplitEscapeSequenceAcrossChunkedDelivery() throws Exception {
        EditorHarness harness = new EditorHarness();

        try {
            harness.awaitPrompt();
            harness.type("oldcmd\n");
            assertTrue(harness.awaitSubmittedCount(1, 3000));

            // ESC [ A delivered in three separate pump chunks still
            // parses as arrow-up (bounded-wait mitigation, §2.7)
            harness.resetOutput();
            harness.typeBytes(27);
            harness.pauseMillis(40);
            harness.typeBytes('[');
            harness.pauseMillis(40);
            harness.typeBytes('A');

            assertTrue(harness.awaitOutputSuffix("> oldcmd", 3000));

            harness.type("\n");
            assertTrue(harness.awaitSubmittedCount(2, 3000));
            assertEquals("oldcmd", harness.fetchSubmittedLines().get(1));
        }
        finally {
            harness.close();
        }
    }

    @Test
    public void testLoneEscapePushesBackFollowingByte() throws Exception {
        EditorHarness harness = new EditorHarness();

        try {
            harness.awaitPrompt();

            // ESC followed by a non-'[' byte inside the grace window:
            // the byte is pushed back and processed as a normal key —
            // no literal escape garbage reaches the buffer
            harness.typeBytes(27);
            harness.pauseMillis(30);
            harness.type("x\n");

            assertTrue(harness.awaitSubmittedCount(1, 3000));
            assertEquals("x", harness.fetchSubmittedLines().get(0));
        }
        finally {
            harness.close();
        }
    }

    @Test
    public void testLoneEscapeTimesOutWithoutHanging() throws Exception {
        EditorHarness harness = new EditorHarness();

        try {
            harness.awaitPrompt();

            // a true lone ESC waits out the bounded grace
            // (TERMINAL_ESCAPE_SEQUENCE_TIMEOUT_MS, default 100 ms)
            // then degrades to the documented no-op — the editor keeps
            // reading normally afterwards
            harness.typeBytes(27);
            harness.pauseMillis(300);
            harness.type("y\n");

            assertTrue(harness.awaitSubmittedCount(1, 5000));
            assertEquals("y", harness.fetchSubmittedLines().get(0));
        }
        finally {
            harness.close();
        }
    }

    @Test
    public void testIncompleteEscapeSequenceDegradesToNoOp() throws Exception {
        EditorHarness harness = new EditorHarness();

        try {
            harness.awaitPrompt();

            // ESC [ then silence past the grace window: the partial
            // sequence is dropped and the next real key still works
            harness.typeBytes(27, '[');
            harness.pauseMillis(300);
            harness.type("z\n");

            assertTrue(harness.awaitSubmittedCount(1, 5000));
            assertEquals("z", harness.fetchSubmittedLines().get(0));
        }
        finally {
            harness.close();
        }
    }

    // TESTS — modified-arrow CSI sequences (known-issues ws-a): the
    // xterm "ESC[1;<mod><final>" parameterized form must parse as a
    // distinct editor action instead of degrading to the escape
    // timeout or leaking tail bytes into the buffer

    @Test
    public void testModifiedArrowLeftMovesCursorWordWise() throws Exception {
        EditorHarness harness = new EditorHarness();

        try {
            harness.awaitPrompt();
            harness.type("one two three");

            // ESC[1;5D = Ctrl+Left: word-wise backward — cursor lands on
            // the start of "three"; inserting 'X' proves the position
            // and that NO sequence tail byte reached the buffer
            harness.typeBytes(27, '[', '1', ';', '5', 'D');
            harness.type("X\n");

            assertTrue(harness.awaitSubmittedCount(1, 3000));
            assertEquals("one two Xthree", harness.fetchSubmittedLines().get(0));
        }
        finally {
            harness.close();
        }
    }

    @Test
    public void testModifiedArrowRightMovesCursorWordWise() throws Exception {
        EditorHarness harness = new EditorHarness();

        try {
            harness.awaitPrompt();
            harness.type("ab cd");

            // Home then ESC[1;2C = Shift+Right: word-wise forward lands
            // on the start of "cd"
            harness.typeBytes(27, '[', 'H');
            harness.typeBytes(27, '[', '1', ';', '2', 'C');
            harness.type("X\n");

            assertTrue(harness.awaitSubmittedCount(1, 3000));
            assertEquals("ab Xcd", harness.fetchSubmittedLines().get(0));
        }
        finally {
            harness.close();
        }
    }

    @Test
    public void testModifiedArrowUpJumpsToOldestHistoryEntry() throws Exception {
        EditorHarness harness = new EditorHarness();

        try {
            harness.awaitPrompt();
            harness.type("first\n");
            harness.type("second\n");
            assertTrue(harness.awaitSubmittedCount(2, 3000));

            // ESC[1;2A = Shift+Up: straight to the OLDEST entry — one
            // recall would land on "second", the modified form must
            // land on "first"
            harness.typeBytes(27, '[', '1', ';', '2', 'A');
            harness.type("\n");

            assertTrue(harness.awaitSubmittedCount(3, 3000));
            assertEquals("first", harness.fetchSubmittedLines().get(2));
        }
        finally {
            harness.close();
        }
    }

    @Test
    public void testModifiedArrowDownExitsHistoryAndNeverWipesFreshLine() throws Exception {
        EditorHarness harness = new EditorHarness();

        try {
            harness.awaitPrompt();
            harness.type("cmd1\n");
            harness.type("cmd2\n");
            assertTrue(harness.awaitSubmittedCount(2, 3000));

            // browse back to the oldest entry, then ESC[1;2B = Shift+Down
            // exits history browsing to the cleared current line
            harness.typeBytes(27, '[', 'A');
            harness.typeBytes(27, '[', 'A');
            harness.typeBytes(27, '[', '1', ';', '2', 'B');
            harness.type("x\n");

            assertTrue(harness.awaitSubmittedCount(3, 3000));
            assertEquals("x", harness.fetchSubmittedLines().get(2));

            // a modified Down on a FRESH line (not browsing history) must
            // be a no-op — it must NOT wipe the typed buffer
            harness.type("keep");
            harness.typeBytes(27, '[', '1', ';', '2', 'B');
            harness.type("!\n");

            assertTrue(harness.awaitSubmittedCount(4, 3000));
            assertEquals("keep!", harness.fetchSubmittedLines().get(3));
        }
        finally {
            harness.close();
        }
    }

    @Test
    public void testModifiedDeleteErasesWordForward() throws Exception {
        EditorHarness harness = new EditorHarness();

        try {
            harness.awaitPrompt();
            harness.type("foo bar");

            // Home then ESC[3;5~ = Ctrl+Delete: word-wise forward erase
            // removes "foo " leaving "bar"
            harness.typeBytes(27, '[', 'H');
            harness.typeBytes(27, '[', '3', ';', '5', '~');
            harness.type("\n");

            assertTrue(harness.awaitSubmittedCount(1, 3000));
            assertEquals("bar", harness.fetchSubmittedLines().get(0));
        }
        finally {
            harness.close();
        }
    }

    @Test
    public void testUnmodifiedTildeFormsStillDispatch() throws Exception {
        EditorHarness harness = new EditorHarness();

        try {
            harness.awaitPrompt();
            harness.type("abc");

            // Home then ESC[3~ = plain Delete removes 'a'
            harness.typeBytes(27, '[', 'H');
            harness.typeBytes(27, '[', '3', '~');
            harness.type("\n");

            assertTrue(harness.awaitSubmittedCount(1, 3000));
            assertEquals("bc", harness.fetchSubmittedLines().get(0));
        }
        finally {
            harness.close();
        }
    }

    @Test
    public void testParameterizedSequenceTailNeverReachesBuffer() throws Exception {
        EditorHarness harness = new EditorHarness();

        try {
            harness.awaitPrompt();

            // an unknown parameterized sequence (bracketed-paste marker
            // ESC[200~) plus a modified arrow must be consumed whole —
            // no parameter byte may surface as a literal character
            harness.typeBytes(27, '[', '2', '0', '0', '~');
            harness.typeBytes(27, '[', '1', ';', '9', 'D');
            harness.type("q\n");

            assertTrue(harness.awaitSubmittedCount(1, 3000));
            assertEquals("q", harness.fetchSubmittedLines().get(0));
        }
        finally {
            harness.close();
        }
    }

    @Test
    public void testUtf8MultibyteSplitAcrossChunkedDelivery() throws Exception {
        EditorHarness harness = new EditorHarness();

        try {
            harness.awaitPrompt();

            // '€' = E2 82 AC delivered one byte per chunk; the first
            // non-continuation byte ('\n') is pushed back and submits
            harness.typeBytes(0xE2);
            harness.pauseMillis(40);
            harness.typeBytes(0x82);
            harness.pauseMillis(40);
            harness.typeBytes(0xAC, '\n');

            assertTrue(harness.awaitSubmittedCount(1, 5000));
            assertEquals("\u20AC", harness.fetchSubmittedLines().get(0));
        }
        finally {
            harness.close();
        }
    }

    // TESTS — secret-zero s3 late-flag routing (pushed volatile snapshot)

    @Test
    public void testSecretSnapshotSubmitMaskEchoesDeliversUtf8BytesAndSetsMarker() throws Exception {
        EditorHarness harness = new EditorHarness();
        TerminalInputStreamModule inputStream = harness.fetchInputStream();

        try {
            harness.awaitPrompt();
            inputStream.setSecretInputExpectedSnapshot(true);
            harness.type("s3cr3t-välue");
            assertTrue(harness.awaitOutputSuffix("> s3cr3t-välue", 3000));

            // isolate the SUBMIT echo: the live keystroke echo above is
            // the accepted input-buffer residual; the submitted-line
            // echo must be mask glyphs only
            harness.resetOutput();
            harness.type("\n");

            assertTrue(harness.awaitSubmittedCount(1, 3000));
            // UTF-8 round-trip through the char[]→byte[] pendingLine
            // path proves non-ASCII secrets survive the no-String lane
            assertEquals("s3cr3t-välue", harness.fetchSubmittedLines().get(0));

            // the submit echo is prompt + one '*' per logical char
            // (12 chars) — the secret content never reaches scrollback
            assertTrue(harness.awaitOutputContains("************", 3000));
            String submitEcho = harness.fetchOutput();
            assertFalse(submitEcho.contains("s3cr3t"), submitEcho);
            assertFalse(submitEcho.contains("välue"), submitEcho);

            // consume-once marker: true once for THIS line, then false
            assertTrue(inputStream.consumeLastLineSecretMarker());
            assertFalse(inputStream.consumeLastLineSecretMarker());
        }
        finally {
            harness.close();
        }
    }

    @Test
    public void testSecretSnapshotLineIsNeverStoredInHistory() throws Exception {
        EditorHarness harness = new EditorHarness();
        TerminalInputStreamModule inputStream = harness.fetchInputStream();

        try {
            harness.awaitPrompt();
            inputStream.setSecretInputExpectedSnapshot(true);
            harness.type("topsecret\n");
            assertTrue(harness.awaitSubmittedCount(1, 3000));

            // drop the snapshot (the publisher would republish false
            // once the flag clears) so the next line commits normally
            inputStream.setSecretInputExpectedSnapshot(false);
            harness.type("visible-cmd\n");
            assertTrue(harness.awaitSubmittedCount(2, 3000));

            // history must contain ONLY "visible-cmd": two Up recalls
            // clamp on it — if the secret had been stored, two recalls
            // would land on "topsecret" and resubmit it instead
            harness.type("\u001B[A\u001B[A\n");
            assertTrue(harness.awaitSubmittedCount(3, 3000));
            assertEquals("visible-cmd", harness.fetchSubmittedLines().get(2));
        }
        finally {
            harness.close();
        }
    }

    @Test
    public void testSecretSnapshotDollarPrefixedLinesAreNotDiverted() throws Exception {
        EditorHarness harness = new EditorHarness();
        TerminalInputStreamModule inputStream = harness.fetchInputStream();

        try {
            harness.awaitPrompt();
            inputStream.setSecretInputExpectedSnapshot(true);

            // '$' escape hatch FIRST — trim-parity (chars <= U+0020
            // skipped): '$'-first-char AND whitespace-then-'$' both
            // commit through the normal branch, marker stays false
            harness.type("$ help\n");
            assertTrue(harness.awaitSubmittedCount(1, 3000));
            assertEquals("$ help", harness.fetchSubmittedLines().get(0));
            assertFalse(inputStream.consumeLastLineSecretMarker());

            harness.type("   $ interrupt\n");
            assertTrue(harness.awaitSubmittedCount(2, 3000));
            assertEquals("   $ interrupt", harness.fetchSubmittedLines().get(1));
            assertFalse(inputStream.consumeLastLineSecretMarker());
        }
        finally {
            harness.close();
        }
    }

    @Test
    public void testSecretSnapshotLeadingWhitespaceLineIsStillDiverted() throws Exception {
        EditorHarness harness = new EditorHarness();
        TerminalInputStreamModule inputStream = harness.fetchInputStream();

        try {
            harness.awaitPrompt();
            inputStream.setSecretInputExpectedSnapshot(true);

            // trim-parity cuts BOTH ways: leading spaces do NOT trigger
            // the '$' escape (first non-space char isn't '$'), so the
            // line diverts like any other secret answer
            harness.type("   hidden\n");
            assertTrue(harness.awaitSubmittedCount(1, 3000));
            assertEquals("   hidden", harness.fetchSubmittedLines().get(0));
            assertTrue(inputStream.consumeLastLineSecretMarker());
            assertFalse(inputStream.consumeLastLineSecretMarker());
        }
        finally {
            harness.close();
        }
    }

    @Test
    public void testSecretSnapshotFalseLeavesSubmitPathUnchanged() throws Exception {
        EditorHarness harness = new EditorHarness();
        TerminalInputStreamModule inputStream = harness.fetchInputStream();

        try {
            harness.awaitPrompt();
            // default snapshot is false — the normal branch is
            // byte-identical: verbatim echo, history stored, marker false
            harness.type("plain-cmd\n");
            assertTrue(harness.awaitSubmittedCount(1, 3000));
            assertEquals("plain-cmd", harness.fetchSubmittedLines().get(0));
            assertFalse(inputStream.consumeLastLineSecretMarker());
            assertTrue(harness.awaitOutputContains("plain-cmd", 3000));

            // the line IS in history — recalling it resubmits it
            harness.type("\u001B[A\n");
            assertTrue(harness.awaitSubmittedCount(2, 3000));
            assertEquals("plain-cmd", harness.fetchSubmittedLines().get(1));
        }
        finally {
            harness.close();
        }
    }

    @Test
    public void testSecretSnapshotContinuationFragmentsMaskEchoedAndOperatorPadSkipped() throws Exception {
        EditorHarness harness = new EditorHarness();
        TerminalInputStreamModule inputStream = harness.fetchInputStream();

        try {
            harness.awaitPrompt();
            inputStream.setSecretInputExpectedSnapshot(true);

            // fragment ends in &&\ — on the secret path the &&-pad MUST
            // be skipped or it would corrupt the value; the fragment
            // echo is mask glyphs (the live BUFFER redraw is the
            // accepted input-buffer residual)
            harness.type("s3&&\\");
            assertTrue(harness.awaitOutputSuffix("> s3&&\\", 3000));
            harness.resetOutput();
            harness.type("\n");

            // fragment commit echo: prompt + 5 mask glyphs (the span
            // includes the trailing backslash)
            assertTrue(harness.awaitOutputContains("*****", 3000));
            harness.pauseMillis(200);

            harness.type("cr3t");
            assertTrue(harness.awaitOutputSuffix("> s3&&cr3t", 3000));

            // isolate the final submit echo: BUFFER is cleared before
            // the redraw, so the post-submit output holds ONLY the
            // mask-glyph fragment echo and footer geometry
            harness.resetOutput();
            harness.type("\n");

            assertTrue(harness.awaitSubmittedCount(1, 3000));
            // logical line joined WITHOUT the && space-pad: "s3&&cr3t"
            assertEquals("s3&&cr3t", harness.fetchSubmittedLines().get(0));

            String submitEcho = harness.fetchOutput();
            assertTrue(submitEcho.contains("****"), submitEcho);
            assertFalse(submitEcho.contains("cr3t"), submitEcho);
            assertFalse(submitEcho.contains("s3&&"), submitEcho);

            assertTrue(inputStream.consumeLastLineSecretMarker());
            assertFalse(inputStream.consumeLastLineSecretMarker());
        }
        finally {
            harness.close();
        }
    }

    @Test
    public void testSecretMarkerIsSetPerSubmitAndConsumedOnce() throws Exception {
        EditorHarness harness = new EditorHarness();
        TerminalInputStreamModule inputStream = harness.fetchInputStream();

        try {
            harness.awaitPrompt();
            inputStream.setSecretInputExpectedSnapshot(true);

            // every diverted submit sets the marker; every consume
            // returns it exactly once — no staleness across lines
            harness.type("first-secret\n");
            assertTrue(harness.awaitSubmittedCount(1, 3000));
            assertTrue(inputStream.consumeLastLineSecretMarker());
            assertFalse(inputStream.consumeLastLineSecretMarker());

            harness.type("second-secret\n");
            assertTrue(harness.awaitSubmittedCount(2, 3000));
            assertTrue(inputStream.consumeLastLineSecretMarker());
            assertFalse(inputStream.consumeLastLineSecretMarker());
        }
        finally {
            harness.close();
        }
    }
}
