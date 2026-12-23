package io.github.dp3510.core.terminal.engine;
// java
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
// mvn
import io.github.dp3510.core.interfaces.commands.LxCommandControllerInt;
import io.github.dp3510.core.interfaces.commands.LxCommandInt;
import io.github.dp3510.core.interfaces.commands.LxTerminalMetaFlagInt;
import io.github.dp3510.core.interfaces.terminal.LxTerminalInt;
import io.github.dp3510.core.terminal.invocation.ChainGate;
import io.github.dp3510.core.terminal.invocation.TerminalCommandArgSpec;
import io.github.dp3510.core.terminal.invocation.TerminalCommandChain;
import io.github.dp3510.core.terminal.invocation.TerminalCommandDocs;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.terminal.invocation.TerminalCommandSegment;
import io.github.dp3510.core.terminal.invocation.TerminalMetaFlagContext;
import io.github.dp3510.core.terminal.invocation.TerminalMetaFlagOutcome;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// shared hermetic fixtures for the terminal engine test suite: fake
// LxTerminalInt/LxCommandInt registries, queue-driven approval answers,
// recording output/capture/suppression seams, a recording meta flag and
// an LxCommandControllerInt double for chain-executor tests. Everything
// is in-memory — no ModuleManager terminal/scanner state is required.
public final class EngineTestFixtures {

    // CONSTANTS
    private static final long AWAIT_POLL_MILLIS = 25;
    private static final long AWAIT_TIMEOUT_MILLIS = 10000;

    // VARIABLES
    private static final AtomicLong INVOCATION_SEQUENCE = new AtomicLong();

    // CONSTRUCTORS
    private EngineTestFixtures() {

    }

    // INVOCATION / SEGMENT / CHAIN BUILDERS
    public static String nextInvocationId() {
        return "test-invocation-" + INVOCATION_SEQUENCE.incrementAndGet();
    }

    public static TerminalCommandInvocation invocation(
        String commandName
    ) {
        return invocation(nextInvocationId(), commandName, null, false);
    }

    public static TerminalCommandInvocation invocation(
        String invocationId,
        String commandName
    ) {
        return invocation(invocationId, commandName, null, false);
    }

    public static TerminalCommandInvocation invocation(
        String invocationId,
        String commandName,
        Map<String, String> arguments,
        boolean approved
    ) {
        return new TerminalCommandInvocation(
            invocationId,
            commandName,
            arguments,
            approved,
            "$ " + commandName
        );
    }

    public static TerminalCommandArgSpec argSpec(
        String name,
        List<String> aliases,
        boolean required,
        boolean positional,
        boolean sensitive
    ) {
        return new TerminalCommandArgSpec(
            name,
            aliases,
            required,
            positional,
            sensitive,
            "Description of " + name,
            "example-" + name
        );
    }

    public static TerminalCommandDocs docs(
        String shortDescription,
        List<TerminalCommandArgSpec> args
    ) {
        return TerminalCommandDocs.of(
            "TestGroup",
            shortDescription,
            "Long description of " + shortDescription,
            args,
            null,
            null
        );
    }

    public static TerminalCommandSegment segment(
        String commandName,
        ChainGate gate
    ) {
        return new TerminalCommandSegment(invocation(commandName), gate);
    }

    public static TerminalCommandSegment segment(
        String invocationId,
        String commandName,
        ChainGate gate
    ) {
        return new TerminalCommandSegment(
            invocation(invocationId, commandName), gate);
    }

    public static TerminalCommandSegment segment(
        String invocationId,
        String commandName,
        ChainGate gate,
        Map<String, String> arguments,
        boolean approved
    ) {
        return new TerminalCommandSegment(
            invocation(invocationId, commandName, arguments, approved),
            gate
        );
    }

    public static TerminalCommandChain chain(
        TerminalCommandSegment... segments
    ) {
        return new TerminalCommandChain(Arrays.asList(segments));
    }

    public static Map<String, String> arguments(
        String... nameValuePairs
    ) {
        Map<String, String> arguments = new LinkedHashMap<>();

        for (int i = 0; i + 1 < nameValuePairs.length; i += 2)
            arguments.put(nameValuePairs[i], nameValuePairs[i + 1]);

        return arguments;
    }

    // FAKE COMMAND — configurable docs/interactive flag/result; records
    // every invocation it processes
    public static class FakeCommand implements LxCommandInt {

        // VARIABLES
        private TerminalCommandDocs docs;
        private boolean interactive;
        private ProcessingResult<Boolean> result;
        private boolean throwInProcessing;
        private final List<TerminalCommandInvocation> INVOCATIONS =
            Collections.synchronizedList(new ArrayList<>());
        private int interruptCalls;

        // CONSTRUCTORS
        public FakeCommand() {
            this(null);
        }

        public FakeCommand(
            TerminalCommandDocs docs
        ) {
            this.docs = docs;
            this.interactive = false;
            this.result = ProcessingResult.success(
                LogStatus.INFO, "Fake command completed.", true);
            this.throwInProcessing = false;
        }

        // FLUENT CONFIG
        public FakeCommand withDocs(
            TerminalCommandDocs docs
        ) {
            this.docs = docs;
            return this;
        }

        public FakeCommand withInteractive(
            boolean interactive
        ) {
            this.interactive = interactive;
            return this;
        }

        public FakeCommand withResult(
            ProcessingResult<Boolean> result
        ) {
            this.result = result;
            return this;
        }

        public FakeCommand withThrowInProcessing(
            boolean throwInProcessing
        ) {
            this.throwInProcessing = throwInProcessing;
            return this;
        }

        // GETTERS
        public List<TerminalCommandInvocation> fetchInvocations() {
            synchronized (this.INVOCATIONS) {
                return new ArrayList<>(this.INVOCATIONS);
            }
        }

        public int fetchInterruptCalls() {
            return this.interruptCalls;
        }

        // LxCommandInt
        @Override
        public ProcessingResult<Boolean> processing(
            TerminalCommandInvocation invocation
        ) {
            this.INVOCATIONS.add(invocation);

            if (this.throwInProcessing)
                throw new IllegalStateException("Injected fake command failure.");

            return this.result;
        }

        @Override
        public boolean fetchInteractiveInput() {
            return this.interactive;
        }

        @Override
        public TerminalCommandDocs fetchCommandDocs() {
            return this.docs;
        }

        @Override
        public ProcessingResult<Boolean> interrupt() {
            this.interruptCalls++;
            return ProcessingResult.success(
                LogStatus.INFO, "Fake command interrupt handled.", true);
        }
    }

    // FAKE TERMINAL — in-memory command + meta-flag registry
    public static class FakeTerminal implements LxTerminalInt {

        // VARIABLES
        private final Map<String, LxCommandInt> COMMANDS =
            new LinkedHashMap<>();
        private List<LxTerminalMetaFlagInt> metaFlags =
            new ArrayList<>();
        private boolean failMetaFlagsFetch;

        // FLUENT CONFIG
        public FakeTerminal command(
            String name,
            LxCommandInt command
        ) {
            this.COMMANDS.put(name, command);
            return this;
        }

        public FakeTerminal metaFlags(
            List<LxTerminalMetaFlagInt> metaFlags
        ) {
            this.metaFlags = metaFlags != null
                ? new ArrayList<>(metaFlags)
                : new ArrayList<>();
            return this;
        }

        public FakeTerminal failMetaFlagsFetch(
            boolean fail
        ) {
            this.failMetaFlagsFetch = fail;
            return this;
        }

        // LxTerminalInt
        @Override
        public LxCommandInt fetchCommand(
            String commandName
        ) {
            return this.COMMANDS.get(commandName);
        }

        @Override
        public List<String> fetchCommandNames() {
            List<String> names = new ArrayList<>(this.COMMANDS.keySet());
            Collections.sort(names);
            return Collections.unmodifiableList(names);
        }

        @Override
        public ProcessingResult<Boolean> placeCommand(
            String commandName,
            LxCommandInt implementation
        ) {
            this.COMMANDS.put(commandName, implementation);
            return ProcessingResult.success(
                LogStatus.MESSAGE, "Placed fake command.", true);
        }

        @Override
        public ProcessingResult<Boolean> replaceCommand(
            String commandName,
            LxCommandInt implementation
        ) {
            this.COMMANDS.put(commandName, implementation);
            return ProcessingResult.success(
                LogStatus.MESSAGE, "Replaced fake command.", true);
        }

        @Override
        public ProcessingResult<Boolean> removeCommand(
            String commandName
        ) {
            this.COMMANDS.remove(commandName);
            return ProcessingResult.success(
                LogStatus.MESSAGE, "Removed fake command.", true);
        }

        @Override
        public ProcessingResult<Boolean> invokeCommand(
            TerminalCommandInvocation invocation
        ) {
            return ProcessingResult.error(LogStatus.ERROR,
                "FakeTerminal.invokeCommand is not supported in tests.");
        }

        @Override
        public ProcessingResult<Boolean> placeMetaFlag(
            LxTerminalMetaFlagInt metaFlag
        ) {
            this.metaFlags.add(metaFlag);
            return ProcessingResult.success(
                LogStatus.MESSAGE, "Placed fake meta flag.", true);
        }

        @Override
        public List<LxTerminalMetaFlagInt> fetchMetaFlags() {
            if (this.failMetaFlagsFetch)
                throw new IllegalStateException("Injected meta flag fetch failure.");

            return Collections.unmodifiableList(this.metaFlags);
        }

        @Override
        public ProcessingResult<Boolean> interruptActiveCommand() {
            return ProcessingResult.success(
                LogStatus.MESSAGE, "No active command.", true);
        }

        @Override
        public boolean hasActiveInputCommand() {
            return false;
        }

        @Override
        public boolean fetchTerminalEnabled() {
            return true;
        }
    }

    // QUEUE ANSWER INPUT — approval answers supplied in order; null when
    // the queue drains (closed input → fail-safe decline)
    public static class QueueAnswerInput
        implements TerminalApprovalControllerModule.ApprovalAnswerInputInt {

        // VARIABLES
        private final Queue<String> ANSWERS = new ConcurrentLinkedQueue<>();
        private final List<Boolean> approvalActiveDuringFetch =
            Collections.synchronizedList(new ArrayList<>());
        private volatile TerminalApprovalControllerModule owner;

        // FLUENT CONFIG
        public QueueAnswerInput owner(
            TerminalApprovalControllerModule owner
        ) {
            this.owner = owner;
            return this;
        }

        public QueueAnswerInput answers(
            String... answers
        ) {
            if (answers != null)
                this.ANSWERS.addAll(Arrays.asList(answers));
            return this;
        }

        // GETTERS
        public int fetchRemainingAnswers() {
            return this.ANSWERS.size();
        }

        public List<Boolean> fetchApprovalActiveDuringFetch() {
            synchronized (this.approvalActiveDuringFetch) {
                return new ArrayList<>(this.approvalActiveDuringFetch);
            }
        }

        // IMPL
        @Override
        public String fetchNextAnswerLine() {
            this.approvalActiveDuringFetch.add(
                this.owner != null && this.owner.isApprovalActive());
            return this.ANSWERS.poll();
        }
    }

    // RECORDING OUTPUT SEAM
    public static class RecordingLineOutput
        implements TerminalMetaFlagContext.LineOutputInt {

        // VARIABLES
        private final List<String> LINES =
            Collections.synchronizedList(new ArrayList<>());

        @Override
        public void writeLine(
            String line
        ) {
            this.LINES.add(line);
        }

        public List<String> fetchLines() {
            synchronized (this.LINES) {
                return new ArrayList<>(this.LINES);
            }
        }

        public String fetchText() {
            StringBuilder text = new StringBuilder();
            for (String line : fetchLines()) {
                if (text.length() > 0)
                    text.append('\n');
                text.append(line);
            }
            return text.toString();
        }
    }

    // RECORDING CAPTURE SEAM — every masked approval-answer line
    public static class RecordingCapture
        implements TerminalApprovalControllerModule.ApprovalAnswerCaptureInt {

        // VARIABLES
        private final List<String> LINES =
            Collections.synchronizedList(new ArrayList<>());

        @Override
        public void captureApprovalAnswer(
            String maskedAnswerLine
        ) {
            this.LINES.add(maskedAnswerLine);
        }

        public List<String> fetchLines() {
            synchronized (this.LINES) {
                return new ArrayList<>(this.LINES);
            }
        }

        public String fetchText() {
            StringBuilder text = new StringBuilder();
            for (String line : fetchLines()) {
                if (text.length() > 0)
                    text.append('\n');
                text.append(line);
            }
            return text.toString();
        }
    }

    // RECORDING SUPPRESSION SEAM — history suppression toggles
    public static class RecordingSuppression
        implements TerminalApprovalControllerModule.HistorySuppressionInt {

        // VARIABLES
        private final List<Boolean> EVENTS =
            Collections.synchronizedList(new ArrayList<>());
        private volatile boolean suppressed;

        @Override
        public void setHistorySuppressed(
            boolean suppressed
        ) {
            this.suppressed = suppressed;
            this.EVENTS.add(Boolean.valueOf(suppressed));
        }

        public boolean isSuppressed() {
            return this.suppressed;
        }

        public List<Boolean> fetchEvents() {
            synchronized (this.EVENTS) {
                return new ArrayList<>(this.EVENTS);
            }
        }
    }

    // RECORDING META FLAG — configurable tokens/tail consumption and a
    // queue of outcomes; records every apply call for assertions
    public static class RecordingMetaFlag implements LxTerminalMetaFlagInt {

        // VARIABLES
        private final List<String> TOKENS;
        private final boolean TAKES_ARGUMENTS;
        private final Queue<TerminalMetaFlagOutcome> OUTCOMES =
            new ConcurrentLinkedQueue<>();
        private final List<TerminalCommandInvocation> SEEN_INVOCATIONS =
            Collections.synchronizedList(new ArrayList<>());
        private final List<List<String>> SEEN_ARGUMENTS =
            Collections.synchronizedList(new ArrayList<>());
        private volatile boolean throwOnApply;
        private volatile boolean returnNullResult;
        private volatile boolean returnNullData;

        // CONSTRUCTORS
        public RecordingMetaFlag(
            String token
        ) {
            this(Collections.singletonList(token), false);
        }

        public RecordingMetaFlag(
            String token,
            boolean takesArguments
        ) {
            this(Collections.singletonList(token), takesArguments);
        }

        public RecordingMetaFlag(
            List<String> tokens,
            boolean takesArguments
        ) {
            this.TOKENS = tokens != null
                ? new ArrayList<>(tokens)
                : new ArrayList<>();
            this.TAKES_ARGUMENTS = takesArguments;
        }

        // FLUENT CONFIG
        public RecordingMetaFlag outcome(
            TerminalMetaFlagOutcome outcome
        ) {
            this.OUTCOMES.add(outcome);
            return this;
        }

        public RecordingMetaFlag throwOnApply(
            boolean throwOnApply
        ) {
            this.throwOnApply = throwOnApply;
            return this;
        }

        public RecordingMetaFlag returnNullResult(
            boolean returnNullResult
        ) {
            this.returnNullResult = returnNullResult;
            return this;
        }

        public RecordingMetaFlag returnNullData(
            boolean returnNullData
        ) {
            this.returnNullData = returnNullData;
            return this;
        }

        // GETTERS
        public List<TerminalCommandInvocation> fetchSeenInvocations() {
            synchronized (this.SEEN_INVOCATIONS) {
                return new ArrayList<>(this.SEEN_INVOCATIONS);
            }
        }

        public List<List<String>> fetchSeenArguments() {
            synchronized (this.SEEN_ARGUMENTS) {
                return new ArrayList<>(this.SEEN_ARGUMENTS);
            }
        }

        // LxTerminalMetaFlagInt
        @Override
        public List<String> fetchMetaFlagTokens() {
            return Collections.unmodifiableList(this.TOKENS);
        }

        @Override
        public String fetchMetaFlagSyntax() {
            return this.TOKENS.isEmpty() ? "<none>" : this.TOKENS.get(0);
        }

        @Override
        public String fetchMetaFlagDescription() {
            return "Recording test meta flag.";
        }

        @Override
        public boolean fetchMetaFlagTakesArguments() {
            return this.TAKES_ARGUMENTS;
        }

        @Override
        public ProcessingResult<TerminalMetaFlagOutcome> apply(
            TerminalCommandInvocation invocation,
            List<String> flagArguments,
            TerminalMetaFlagContext context
        ) {
            this.SEEN_INVOCATIONS.add(invocation);
            this.SEEN_ARGUMENTS.add(flagArguments != null
                ? new ArrayList<>(flagArguments)
                : new ArrayList<>());

            if (this.throwOnApply)
                throw new IllegalStateException("Injected meta flag failure.");

            if (this.returnNullResult)
                return null;

            if (this.returnNullData)
                return ProcessingResult.success(
                    LogStatus.MESSAGE, "Null-data flag result.");

            TerminalMetaFlagOutcome outcome = this.OUTCOMES.poll();

            return ProcessingResult.success(LogStatus.MESSAGE,
                "Recording meta flag applied.",
                outcome != null
                    ? outcome
                    : TerminalMetaFlagOutcome.continueOutcome(null));
        }
    }

    // RECORDING COMMAND CONTROLLER — LxCommandControllerInt double for
    // chain-executor tests: records dispatches keyed by invocationId,
    // simulates hangs/rejections/synchronized awaits and serves seeded
    // outcomes through the ChainSegmentOutcomeInt sub-interface
    public static class RecordingCommandController
        implements LxCommandControllerInt {

        // VARIABLES
        private final List<String> DISPATCHED_INVOCATION_IDS =
            Collections.synchronizedList(new ArrayList<>());
        private final List<String> DISPATCHED_COMMAND_NAMES =
            Collections.synchronizedList(new ArrayList<>());
        private final List<TerminalCommandInvocation> DISPATCHED_INVOCATIONS =
            Collections.synchronizedList(new ArrayList<>());
        private final List<String> AWAITED_INVOCATION_IDS =
            Collections.synchronizedList(new ArrayList<>());
        private final List<Long> AWAIT_TIMEOUTS =
            Collections.synchronizedList(new ArrayList<>());
        private final Set<String> HANGING_IDS = new HashSet<>();
        private final Set<String> REJECTING_IDS = new HashSet<>();
        private final Set<String> SYNC_IDS = new HashSet<>();
        private final AtomicInteger ACTIVE_SYNCS = new AtomicInteger();
        private final AtomicInteger MAX_SYNCS = new AtomicInteger();
        private CountDownLatch syncLatch;

        // FLUENT CONFIG
        public RecordingCommandController hanging(
            String invocationId
        ) {
            this.HANGING_IDS.add(invocationId);
            return this;
        }

        public RecordingCommandController rejecting(
            String invocationId
        ) {
            this.REJECTING_IDS.add(invocationId);
            return this;
        }

        // arms a barrier await: every awaitCommandCompletion on a sync id
        // counts down the shared latch and blocks until ALL parties
        // arrived — proves two chains really run concurrently
        public RecordingCommandController syncAwaits(
            int parties
        ) {
            this.syncLatch = new CountDownLatch(parties);
            return this;
        }

        public RecordingCommandController syncId(
            String invocationId
        ) {
            this.SYNC_IDS.add(invocationId);
            return this;
        }

        // GETTERS
        public List<String> fetchDispatchedInvocationIds() {
            synchronized (this.DISPATCHED_INVOCATION_IDS) {
                return new ArrayList<>(this.DISPATCHED_INVOCATION_IDS);
            }
        }

        public List<String> fetchDispatchedCommandNames() {
            synchronized (this.DISPATCHED_COMMAND_NAMES) {
                return new ArrayList<>(this.DISPATCHED_COMMAND_NAMES);
            }
        }

        public List<String> fetchAwaitedInvocationIds() {
            synchronized (this.AWAITED_INVOCATION_IDS) {
                return new ArrayList<>(this.AWAITED_INVOCATION_IDS);
            }
        }

        public List<TerminalCommandInvocation> fetchDispatchedInvocations() {
            synchronized (this.DISPATCHED_INVOCATIONS) {
                return new ArrayList<>(this.DISPATCHED_INVOCATIONS);
            }
        }

        public List<Long> fetchAwaitTimeouts() {
            synchronized (this.AWAIT_TIMEOUTS) {
                return new ArrayList<>(this.AWAIT_TIMEOUTS);
            }
        }

        // high-water mark of concurrently-blocked sync awaits — proves
        // two chains really overlap inside awaitCommandCompletion
        public int fetchMaxConcurrentSyncAwaits() {
            return this.MAX_SYNCS.get();
        }

        public boolean awaitDispatchedCount(
            int expected,
            long timeoutMillis
        ) {
            long deadline = System.currentTimeMillis() + timeoutMillis;

            while (System.currentTimeMillis() < deadline) {
                synchronized (this.DISPATCHED_INVOCATION_IDS) {
                    if (this.DISPATCHED_INVOCATION_IDS.size() >= expected)
                        return true;
                }

                try {
                    Thread.sleep(AWAIT_POLL_MILLIS);
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return false;
                }
            }

            return false;
        }

        // LxCommandControllerInt
        @Override
        public InputStream fetchCommandInputStream() {
            return new ByteArrayInputStream(new byte[0]);
        }

        @Override
        public ProcessingResult<Boolean> startCommand(
            TerminalCommandInvocation invocation,
            LxCommandInt command
        ) {
            if (invocation == null || command == null)
                return ProcessingResult.error(LogStatus.ERROR,
                    "Fake controller rejects null dispatch.");

            String invocationId = invocation.fetchInvocationId();

            synchronized (this.DISPATCHED_INVOCATION_IDS) {
                this.DISPATCHED_INVOCATION_IDS.add(invocationId);
                this.DISPATCHED_COMMAND_NAMES.add(
                    invocation.fetchCommandName());
                this.DISPATCHED_INVOCATIONS.add(invocation);
            }

            if (this.REJECTING_IDS.contains(invocationId))
                return ProcessingResult.error(LogStatus.ERROR,
                    "Fake controller rejected dispatch [" + invocationId + "].");

            return ProcessingResult.success(LogStatus.INFO,
                "Fake dispatch started.", true);
        }

        @Override
        public boolean awaitCommandCompletion(
            TerminalCommandInvocation invocation,
            long timeoutMs
        ) {
            if (invocation == null)
                return false;

            String invocationId = invocation.fetchInvocationId();
            this.AWAITED_INVOCATION_IDS.add(invocationId);
            this.AWAIT_TIMEOUTS.add(Long.valueOf(timeoutMs));

            if (this.HANGING_IDS.contains(invocationId)) {
                try {
                    Thread.sleep(Math.min(Math.max(timeoutMs, 1), 200));
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return false;
            }

            if (this.syncLatch != null && this.SYNC_IDS.contains(invocationId)) {
                this.syncLatch.countDown();

                int active = this.ACTIVE_SYNCS.incrementAndGet();
                int observed;
                do {
                    observed = this.MAX_SYNCS.get();
                }
                while (active > observed
                    && !this.MAX_SYNCS.compareAndSet(observed, active));

                try {
                    this.syncLatch.await(AWAIT_TIMEOUT_MILLIS,
                        TimeUnit.MILLISECONDS);
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                finally {
                    this.ACTIVE_SYNCS.decrementAndGet();
                }
            }

            return true;
        }

        @Override
        public ProcessingResult<Boolean> interruptActiveCommand() {
            return ProcessingResult.success(
                LogStatus.MESSAGE, "No active command.", true);
        }

        @Override
        public ProcessingResult<Boolean> writeCommandInput(
            String input
        ) {
            return ProcessingResult.success(
                LogStatus.INFO, "Fake input written.", true);
        }

        @Override
        public boolean hasActiveInputCommand() {
            return false;
        }

        @Override
        public String fetchActiveInputCommandName() {
            return null;
        }

        @Override
        public boolean waitForActiveCommand(
            long timeoutMs
        ) {
            return true;
        }
    }

    // OUTCOME-AWARE CONTROLLER — additionally implements the executor's
    // ChainSegmentOutcomeInt seam with a seeded consume-once outcome map
    public static class OutcomeAwareCommandController
        extends RecordingCommandController
        implements TerminalChainExecutorModule.ChainSegmentOutcomeInt {

        // VARIABLES
        private final Map<String, ProcessingResult<Boolean>> OUTCOMES =
            new HashMap<>();
        private volatile CountDownLatch outcomeLatch;

        // FLUENT CONFIG
        public OutcomeAwareCommandController outcome(
            String invocationId,
            ProcessingResult<Boolean> outcome
        ) {
            this.OUTCOMES.put(invocationId, outcome);
            return this;
        }

        // arms a latch counted down on EVERY fetchSegmentOutcome call —
        // reaching zero proves the chain thread consumed the final
        // awaited segment's outcome (all dispatches already recorded)
        public OutcomeAwareCommandController expectOutcomes(
            int count
        ) {
            this.outcomeLatch = new CountDownLatch(count);
            return this;
        }

        public boolean awaitOutcomes(
            long timeoutMillis
        ) {
            CountDownLatch latch = this.outcomeLatch;
            if (latch == null)
                return true;

            try {
                return latch.await(timeoutMillis, TimeUnit.MILLISECONDS);
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }

        // ChainSegmentOutcomeInt
        @Override
        public ProcessingResult<Boolean> fetchSegmentOutcome(
            TerminalCommandInvocation invocation
        ) {
            CountDownLatch latch = this.outcomeLatch;
            if (latch != null)
                latch.countDown();

            if (invocation == null)
                return null;

            synchronized (this.OUTCOMES) {
                return this.OUTCOMES.remove(invocation.fetchInvocationId());
            }
        }
    }
}
