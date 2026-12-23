package io.github.dp3510.core.terminal;
// java
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Scanner;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.commands.LxCommandInt;
import io.github.dp3510.core.modules.RuntimeResilienceConfigurationsModule;
import io.github.dp3510.core.modules.TerminalConfigurationsModule;
import io.github.dp3510.core.terminal.engine.EngineTestFixtures;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// hermetic coverage of TerminalCommandControllerModule under the
// command-contract §1.7 / engine §6 contract: startCommand takes the
// immutable TerminalCommandInvocation and classifies interactivity via
// LxCommandInt.fetchInteractiveInput() (the deleted marker interfaces
// are gone); the single interactive slot rejects a second interactive
// dispatch; awaitCommandCompletion joins bounded tracked ids with the
// pinned retention lifecycle (await-after-completion, cap-evict,
// "programmatic"/untracked ids never block); fetchSegmentOutcome is
// consume-once; interrupt routes thread interruption + the unconditional
// hook; command outcomes are stored BEFORE the thread dies
// (store-then-signal).
public class TerminalCommandControllerModuleTest {

    private static final long WAIT_MILLIS = 5000;

    private TerminalConfigurationsModule previousConfigurationsModule;
    private Scanner previousScanner;

    // CONSTRUCTORS
    public TerminalCommandControllerModuleTest() {

    }

    // SUPPORT
    @BeforeEach
    public void saveModuleState() {
        this.previousConfigurationsModule =
            ModuleManager.getModule(TerminalConfigurationsModule.class);
        this.previousScanner = ModuleManager.getScanner();
    }

    @AfterEach
    public void restoreModuleState() {
        if (this.previousConfigurationsModule == null)
            ModuleManager.removeModule(TerminalConfigurationsModule.class);
        else
            ModuleManager.replaceModule(
                TerminalConfigurationsModule.class,
                this.previousConfigurationsModule);

        ModuleManager.setScanner(this.previousScanner != null
            ? this.previousScanner
            : new Scanner(System.in));
    }

    private static TerminalCommandInvocation invocation(
        String invocationId,
        String commandName
    ) {
        return EngineTestFixtures.invocation(invocationId, commandName);
    }

    private static EngineTestFixtures.FakeCommand nonInteractive() {
        return new EngineTestFixtures.FakeCommand().withInteractive(false);
    }

    private static void awaitCompleted(
        TerminalCommandControllerModule controller,
        TerminalCommandInvocation invocation
    ) {
        assertTrue(controller.awaitCommandCompletion(invocation, WAIT_MILLIS),
            "awaitCommandCompletion timed out for [" + invocation.fetchInvocationId() + "]");
    }

    // TESTS — dispatch validation + interactive classification
    @Test
    public void testStartCommandRejectsNullInvocationAndCommand() {
        TerminalCommandControllerModule controller =
            new TerminalCommandControllerModule(true);

        assertFalse(controller.startCommand(null, nonInteractive()).getSuccess());
        assertFalse(controller.startCommand(
            invocation("id-null-cmd", "ghost"), null).getSuccess());
    }

    @Test
    public void testNonInteractiveCommandsRunConcurrently() throws Exception {
        TerminalCommandControllerModule controller =
            new TerminalCommandControllerModule(true);

        final CountDownLatch firstStarted = new CountDownLatch(1);
        final CountDownLatch releaseFirst = new CountDownLatch(1);
        final CountDownLatch secondFinished = new CountDownLatch(1);

        // both commands are non-interactive (fetchInteractiveInput=false)
        // — neither occupies the single interactive slot, so the second
        // dispatch is accepted while the first is still blocked
        LxCommandInt blocking = new EngineTestFixtures.FakeCommand() {
            @Override
            public boolean fetchInteractiveInput() {
                return false;
            }

            @Override
            public ProcessingResult<Boolean> processing(
                TerminalCommandInvocation invocation
            ) {
                firstStarted.countDown();
                try {
                    releaseFirst.await(WAIT_MILLIS, TimeUnit.MILLISECONDS);
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return ProcessingResult.success(
                    LogStatus.INFO, "first done.", true);
            }
        };

        LxCommandInt quick = new EngineTestFixtures.FakeCommand() {
            @Override
            public boolean fetchInteractiveInput() {
                return false;
            }

            @Override
            public ProcessingResult<Boolean> processing(
                TerminalCommandInvocation invocation
            ) {
                secondFinished.countDown();
                return ProcessingResult.success(
                    LogStatus.INFO, "second done.", true);
            }
        };

        TerminalCommandInvocation first = invocation("id-first", "first");
        TerminalCommandInvocation second = invocation("id-second", "second");

        assertTrue(controller.startCommand(first, blocking).getSuccess());
        assertTrue(firstStarted.await(WAIT_MILLIS, TimeUnit.MILLISECONDS));

        // the interactive slot is free AND non-interactive dispatch is
        // not slot-gated anyway — accepted while first still runs
        assertTrue(controller.startCommand(second, quick).getSuccess());
        assertTrue(secondFinished.await(WAIT_MILLIS, TimeUnit.MILLISECONDS));

        releaseFirst.countDown();
        awaitCompleted(controller, first);
        awaitCompleted(controller, second);
    }

    @Test
    public void testInteractiveSlotRejectsSecondInteractiveCommand() throws Exception {
        TerminalCommandControllerModule controller =
            new TerminalCommandControllerModule(true);

        final CountDownLatch interactiveStarted = new CountDownLatch(1);
        final CountDownLatch releaseInteractive = new CountDownLatch(1);

        LxCommandInt interactiveCommand = new EngineTestFixtures.FakeCommand() {
            @Override
            public boolean fetchInteractiveInput() {
                return true;
            }

            @Override
            public ProcessingResult<Boolean> processing(
                TerminalCommandInvocation invocation
            ) {
                interactiveStarted.countDown();
                try {
                    releaseInteractive.await(WAIT_MILLIS, TimeUnit.MILLISECONDS);
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return ProcessingResult.success(
                    LogStatus.INFO, "interactive done.", true);
            }
        };

        assertTrue(controller.startCommand(
            invocation("id-interactive", "interactive"),
            interactiveCommand).getSuccess());
        assertTrue(interactiveStarted.await(WAIT_MILLIS, TimeUnit.MILLISECONDS));
        assertTrue(controller.hasActiveInputCommand());
        assertEquals("interactive", controller.fetchActiveInputCommandName());

        // a second INTERACTIVE command is rejected while the slot is held
        ProcessingResult<Boolean> rejected = controller.startCommand(
            invocation("id-second-interactive", "second-interactive"),
            new EngineTestFixtures.FakeCommand().withInteractive(true));
        assertFalse(rejected.getSuccess());

        // a NON-interactive command still dispatches concurrently
        assertTrue(controller.startCommand(
            invocation("id-parallel", "parallel"),
            nonInteractive()).getSuccess());

        releaseInteractive.countDown();
        awaitCompleted(controller, invocation("id-interactive", "interactive"));
        assertFalse(controller.hasActiveInputCommand());
    }

    @Test
    public void testThrowingInteractiveClassificationDegradesToInteractive() throws Exception {
        TerminalCommandControllerModule controller =
            new TerminalCommandControllerModule(true);

        final CountDownLatch started = new CountDownLatch(1);
        final CountDownLatch release = new CountDownLatch(1);

        LxCommandInt misbehaving = new EngineTestFixtures.FakeCommand() {
            @Override
            public boolean fetchInteractiveInput() {
                throw new IllegalStateException("injected classification failure");
            }

            @Override
            public ProcessingResult<Boolean> processing(
                TerminalCommandInvocation invocation
            ) {
                started.countDown();
                try {
                    release.await(WAIT_MILLIS, TimeUnit.MILLISECONDS);
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return ProcessingResult.success(
                    LogStatus.INFO, "done.", true);
            }
        };

        TerminalCommandInvocation first = invocation("id-mis1", "misbehaving");
        assertTrue(controller.startCommand(first, misbehaving).getSuccess());
        assertTrue(started.await(WAIT_MILLIS, TimeUnit.MILLISECONDS));
        // conservative routing: occupies the interactive slot
        assertTrue(controller.hasActiveInputCommand());

        assertFalse(controller.startCommand(
            invocation("id-mis2", "second"),
            new EngineTestFixtures.FakeCommand().withInteractive(true))
            .getSuccess());

        release.countDown();
        awaitCompleted(controller, first);
    }

    // TESTS — interactive input routing
    @Test
    public void testInteractiveCommandReadsWriteCommandInputLines() throws Exception {
        TerminalCommandControllerModule controller =
            new TerminalCommandControllerModule(true);

        final CountDownLatch reading = new CountDownLatch(1);
        final AtomicReference<String> received = new AtomicReference<>();

        LxCommandInt reader = new EngineTestFixtures.FakeCommand() {
            @Override
            public boolean fetchInteractiveInput() {
                return true;
            }

            @Override
            public ProcessingResult<Boolean> processing(
                TerminalCommandInvocation invocation
            ) {
                try {
                    reading.countDown();
                    // the controller installed a fresh Scanner over
                    // fetchCommandInputStream() at dispatch
                    received.set(ModuleManager.getScanner().nextLine());
                }
                catch (Exception e) {
                    return ProcessingResult.error(LogStatus.EXCEPTION,
                        "reader failed.", e);
                }
                return ProcessingResult.success(
                    LogStatus.INFO, "read done.", true);
            }
        };

        TerminalCommandInvocation invocation = invocation("id-reader", "reader");
        assertTrue(controller.startCommand(invocation, reader).getSuccess());
        assertTrue(reading.await(WAIT_MILLIS, TimeUnit.MILLISECONDS));

        assertTrue(controller.writeCommandInput("payload-line").getSuccess());
        awaitCompleted(controller, invocation);

        assertEquals("payload-line", received.get());
    }

    @Test
    public void testWriteCommandInputValidation() {
        TerminalCommandControllerModule controller =
            new TerminalCommandControllerModule(true);

        assertFalse(controller.writeCommandInput(null).getSuccess());
        // no active interactive command → warning error
        assertFalse(controller.writeCommandInput("orphan").getSuccess());
    }

    // TESTS — completion tracking lifecycle (contract §1.7)
    @Test
    public void testAwaitJoinsDispatchAndRetainsUntilConsumed() {
        TerminalCommandControllerModule controller =
            new TerminalCommandControllerModule(true);

        EngineTestFixtures.FakeCommand command = nonInteractive();
        TerminalCommandInvocation invocation = invocation("id-tracked", "tracked");

        assertTrue(controller.startCommand(invocation, command).getSuccess());
        awaitCompleted(controller, invocation);

        // the command actually ran and received THE invocation snapshot
        assertEquals(1, command.fetchInvocations().size());
        assertSame(invocation, command.fetchInvocations().get(0));

        // await-after-completion: the consumed id reports completed
        assertTrue(controller.awaitCommandCompletion(invocation, 0));

        // the truthful outcome is retained until consumed — store-
        // then-signal ordering means a successful await ALWAYS sees it
        ProcessingResult<Boolean> outcome =
            controller.fetchSegmentOutcome(invocation);
        assertNotNull(outcome);
        assertTrue(outcome.getSuccess());
        assertEquals(Boolean.TRUE, outcome.getData());

        // consume-once: the second fetch legitimately returns null
        assertNull(controller.fetchSegmentOutcome(invocation));
    }

    @Test
    public void testAwaitTimeoutReturnsFalseThenLaterAwaitSucceeds() throws Exception {
        TerminalCommandControllerModule controller =
            new TerminalCommandControllerModule(true);

        final CountDownLatch started = new CountDownLatch(1);
        final CountDownLatch finish = new CountDownLatch(1);

        LxCommandInt slow = new EngineTestFixtures.FakeCommand() {
            @Override
            public boolean fetchInteractiveInput() {
                return false;
            }

            @Override
            public ProcessingResult<Boolean> processing(
                TerminalCommandInvocation invocation
            ) {
                started.countDown();
                try {
                    finish.await(WAIT_MILLIS, TimeUnit.MILLISECONDS);
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return ProcessingResult.success(
                    LogStatus.INFO, "slow done.", true);
            }
        };

        TerminalCommandInvocation invocation = invocation("id-slow", "slow");
        assertTrue(controller.startCommand(invocation, slow).getSuccess());
        assertTrue(started.await(WAIT_MILLIS, TimeUnit.MILLISECONDS));

        // still running → timeout maps to false; the retained entry is
        // NOT lost (completion never loses a racing awaiter)
        assertFalse(controller.awaitCommandCompletion(invocation, 50));

        finish.countDown();
        awaitCompleted(controller, invocation);
    }

    @Test
    public void testProgrammaticAndUntrackedIdsNeverBlock() {
        TerminalCommandControllerModule controller =
            new TerminalCommandControllerModule(true);

        EngineTestFixtures.FakeCommand command = nonInteractive();

        // EMPTY carries the "programmatic" id — exempt from tracking
        assertTrue(controller.startCommand(
            TerminalCommandInvocation.EMPTY, command).getSuccess());
        assertFalse(controller.awaitCommandCompletion(
            TerminalCommandInvocation.EMPTY, WAIT_MILLIS));
        assertNull(controller.fetchSegmentOutcome(TerminalCommandInvocation.EMPTY));

        // empty-string id is likewise untracked
        TerminalCommandInvocation emptyId = invocation("", "ghost");
        assertFalse(controller.awaitCommandCompletion(emptyId, WAIT_MILLIS));

        // a well-formed but never-dispatched id reports false fast
        assertFalse(controller.awaitCommandCompletion(
            invocation("id-never-dispatched", "ghost"), WAIT_MILLIS));

        // null invocation → false, never an exception
        assertFalse(controller.awaitCommandCompletion(null, WAIT_MILLIS));
        assertNull(controller.fetchSegmentOutcome(null));
    }

    @Test
    public void testSelfAwaitReportsFalse() {
        // a command awaiting its OWN invocation can never complete —
        // the controller fails fast instead of deadlocking
        TerminalCommandControllerModule[] holder =
            new TerminalCommandControllerModule[1];
        holder[0] = new TerminalCommandControllerModule(true);

        final AtomicReference<Boolean> selfAwaitResult = new AtomicReference<>();
        final CountDownLatch done = new CountDownLatch(1);

        TerminalCommandInvocation invocation = invocation("id-self", "self");
        LxCommandInt selfAwaiting = new EngineTestFixtures.FakeCommand() {
            @Override
            public boolean fetchInteractiveInput() {
                return false;
            }

            @Override
            public ProcessingResult<Boolean> processing(
                TerminalCommandInvocation commandInvocation
            ) {
                selfAwaitResult.set(holder[0].awaitCommandCompletion(
                    commandInvocation, 100));
                done.countDown();
                return ProcessingResult.success(
                    LogStatus.INFO, "self-await done.", true);
            }
        };

        assertTrue(holder[0].startCommand(invocation, selfAwaiting).getSuccess());
        try {
            assertTrue(done.await(WAIT_MILLIS, TimeUnit.MILLISECONDS));
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            fail("self-awaiting command did not finish");
        }

        assertEquals(Boolean.FALSE, selfAwaitResult.get());
    }

    // TESTS — outcome recording branches
    @Test
    public void testNullProcessingResultBecomesErrorOutcome() {
        TerminalCommandControllerModule controller =
            new TerminalCommandControllerModule(true);

        LxCommandInt nullResult = new EngineTestFixtures.FakeCommand() {
            @Override
            public boolean fetchInteractiveInput() {
                return false;
            }

            @Override
            public ProcessingResult<Boolean> processing(
                TerminalCommandInvocation invocation
            ) {
                return null;
            }
        };

        TerminalCommandInvocation invocation = invocation("id-null-result", "null-result");
        assertTrue(controller.startCommand(invocation, nullResult).getSuccess());
        awaitCompleted(controller, invocation);

        ProcessingResult<Boolean> outcome =
            controller.fetchSegmentOutcome(invocation);
        assertNotNull(outcome);
        assertFalse(outcome.getSuccess());
    }

    @Test
    public void testThrowableInProcessingBecomesErrorOutcomeAndThreadSurvives() {
        TerminalCommandControllerModule controller =
            new TerminalCommandControllerModule(true);

        LxCommandInt throwing = new EngineTestFixtures.FakeCommand() {
            @Override
            public boolean fetchInteractiveInput() {
                return false;
            }

            @Override
            public ProcessingResult<Boolean> processing(
                TerminalCommandInvocation invocation
            ) {
                throw new IllegalStateException("injected processing failure");
            }
        };

        TerminalCommandInvocation first = invocation("id-throws", "throws");
        assertTrue(controller.startCommand(first, throwing).getSuccess());
        awaitCompleted(controller, first);

        ProcessingResult<Boolean> outcome =
            controller.fetchSegmentOutcome(first);
        assertNotNull(outcome);
        assertFalse(outcome.getSuccess());

        // the controller survives: a subsequent dispatch still works
        EngineTestFixtures.FakeCommand next = nonInteractive();
        TerminalCommandInvocation second = invocation("id-next", "next");
        assertTrue(controller.startCommand(second, next).getSuccess());
        awaitCompleted(controller, second);
        assertEquals(1, next.fetchInvocations().size());
    }

    @Test
    public void testErrorInProcessingIsCaughtNotUncaught() throws Exception {
        TerminalCommandControllerModule controller =
            new TerminalCommandControllerModule(true);

        Thread.UncaughtExceptionHandler previousHandler =
            Thread.getDefaultUncaughtExceptionHandler();
        final AtomicReference<Throwable> uncaught = new AtomicReference<>();
        Thread.setDefaultUncaughtExceptionHandler(
            new Thread.UncaughtExceptionHandler() {
                @Override
                public void uncaughtException(
                    Thread thread,
                    Throwable throwable
                ) {
                    if (thread.getName().startsWith("terminal-command-"))
                        uncaught.compareAndSet(null, throwable);
                }
            });

        try {
            LxCommandInt errorThrowing = new EngineTestFixtures.FakeCommand() {
                @Override
                public boolean fetchInteractiveInput() {
                    return false;
                }

                @Override
                public ProcessingResult<Boolean> processing(
                    TerminalCommandInvocation invocation
                ) {
                    throw new InjectedCommandError("injected error");
                }
            };

            TerminalCommandInvocation invocation = invocation("id-error", "error");
            assertTrue(controller.startCommand(invocation, errorThrowing).getSuccess());
            awaitCompleted(controller, invocation);

            // the Error was caught inside executeCommand → error outcome,
            // never reached the thread's uncaught handler
            assertNull(uncaught.get());
            ProcessingResult<Boolean> outcome =
                controller.fetchSegmentOutcome(invocation);
            assertNotNull(outcome);
            assertFalse(outcome.getSuccess());
        }
        finally {
            Thread.setDefaultUncaughtExceptionHandler(previousHandler);
        }
    }

    // TESTS — tracker cap (TERMINAL_COMMAND_TRACKER_MAX_ENTRIES)
    @Test
    public void testTrackerCapEvictsOldestOutcome() {
        TerminalConfigurationsModule configurations =
            new TerminalConfigurationsModule(
                100, 8, 64, 100, 16, 64, 3, 300000, 2);

        if (this.previousConfigurationsModule == null)
            assertTrue(ModuleManager.addModule(
                TerminalConfigurationsModule.class, configurations));
        else
            assertTrue(ModuleManager.replaceModule(
                TerminalConfigurationsModule.class, configurations));

        TerminalCommandControllerModule controller =
            new TerminalCommandControllerModule(true);

        // sequential dispatch+await: each outcome is stored before the
        // next dispatch, so eviction order is deterministic
        List<String> ids = Arrays.asList("id-cap-1", "id-cap-2", "id-cap-3");
        for (String id : ids) {
            TerminalCommandInvocation invocation = invocation(id, "cap-" + id);
            assertTrue(controller.startCommand(invocation, nonInteractive())
                .getSuccess());
            awaitCompleted(controller, invocation);
        }

        // cap=2 → the oldest retained outcome was evicted; a
        // cap-evicted id legitimately reports null (FAILURE for &&)
        assertNull(controller.fetchSegmentOutcome(invocation("id-cap-1", "x")));
        assertNotNull(controller.fetchSegmentOutcome(invocation("id-cap-2", "x")));
        assertNotNull(controller.fetchSegmentOutcome(invocation("id-cap-3", "x")));
    }

    // TESTS — interrupt
    @Test
    public void testInterruptWithoutActiveCommandFails() {
        TerminalCommandControllerModule controller =
            new TerminalCommandControllerModule(true);

        assertFalse(controller.interruptActiveCommand().getSuccess());
    }

    @Test
    public void testInterruptActiveCommandInterruptsThreadAndRunsHook() throws Exception {
        TerminalCommandControllerModule controller =
            new TerminalCommandControllerModule(true);

        final CountDownLatch started = new CountDownLatch(1);
        final CountDownLatch threadInterrupted = new CountDownLatch(1);

        EngineTestFixtures.FakeCommand interruptible =
            new EngineTestFixtures.FakeCommand() {
            @Override
            public boolean fetchInteractiveInput() {
                return true;
            }

            @Override
            public ProcessingResult<Boolean> processing(
                TerminalCommandInvocation invocation
            ) {
                started.countDown();
                try {
                    Thread.sleep(WAIT_MILLIS);
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    threadInterrupted.countDown();
                }
                return ProcessingResult.success(
                    LogStatus.WARNING, "interrupted.", false);
            }
        };

        TerminalCommandInvocation invocation = invocation("id-interrupt", "interrupt");
        assertTrue(controller.startCommand(invocation, interruptible).getSuccess());
        assertTrue(started.await(WAIT_MILLIS, TimeUnit.MILLISECONDS));

        assertTrue(controller.interruptActiveCommand().getSuccess());
        assertTrue(threadInterrupted.await(WAIT_MILLIS, TimeUnit.MILLISECONDS));
        assertTrue(controller.waitForActiveCommand(WAIT_MILLIS));

        // the unconditional interrupt() hook ran on the command
        assertEquals(1, interruptible.fetchInterruptCalls());

        // the interrupted dispatch still recorded an outcome — the
        // command reported data=false (the truthful && gate signal)
        ProcessingResult<Boolean> outcome =
            controller.fetchSegmentOutcome(invocation);
        assertNotNull(outcome);
        assertEquals(Boolean.FALSE, outcome.getData());
    }

    @Test
    public void testFailedInterruptHookStillReportsRequestIssued() throws Exception {
        TerminalCommandControllerModule controller =
            new TerminalCommandControllerModule(true);

        final CountDownLatch started = new CountDownLatch(1);
        final CountDownLatch release = new CountDownLatch(1);

        EngineTestFixtures.FakeCommand hookFailing =
            new EngineTestFixtures.FakeCommand() {
            @Override
            public boolean fetchInteractiveInput() {
                return true;
            }

            @Override
            public ProcessingResult<Boolean> processing(
                TerminalCommandInvocation invocation
            ) {
                started.countDown();
                try {
                    release.await(WAIT_MILLIS, TimeUnit.MILLISECONDS);
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return ProcessingResult.success(
                    LogStatus.INFO, "done.", true);
            }

            @Override
            public ProcessingResult<Boolean> interrupt() {
                return ProcessingResult.error(LogStatus.ERROR,
                    "hook cleanup failed.");
            }
        };

        TerminalCommandInvocation invocation = invocation("id-hookfail", "hookfail");
        assertTrue(controller.startCommand(invocation, hookFailing).getSuccess());
        assertTrue(started.await(WAIT_MILLIS, TimeUnit.MILLISECONDS));

        // hook failure is REPORTED (error result) — the thread
        // interruption itself was still requested
        assertFalse(controller.interruptActiveCommand().getSuccess());

        release.countDown();
        assertTrue(controller.waitForActiveCommand(WAIT_MILLIS));
    }

    // TESTS — misc contract edges
    @Test
    public void testWaitForActiveCommandWithoutActiveReturnsTrue() {
        TerminalCommandControllerModule controller =
            new TerminalCommandControllerModule(true);

        assertTrue(controller.waitForActiveCommand(0));
        assertFalse(controller.hasActiveInputCommand());
        assertNull(controller.fetchActiveInputCommandName());
    }

    @Test
    public void testFetchCommandInputStreamIsStableAcrossCalls() {
        TerminalCommandControllerModule controller =
            new TerminalCommandControllerModule(true);

        assertSame(controller.fetchCommandInputStream(),
            controller.fetchCommandInputStream());
    }

    // TESTS — c-05 secret input lane
    @Test
    public void testSecretInputExpectedLifecycleAndSecretDelivery() throws Exception {
        TerminalCommandControllerModule controller =
            new TerminalCommandControllerModule(true);

        final CountDownLatch flagSet = new CountDownLatch(1);
        final AtomicReference<String> received = new AtomicReference<>();
        final AtomicBoolean secretExpected = new AtomicBoolean(false);

        LxCommandInt secretReader = new EngineTestFixtures.FakeCommand() {
            @Override
            public boolean fetchInteractiveInput() {
                return true;
            }

            @Override
            public boolean fetchSecretInputExpected() {
                return secretExpected.get();
            }

            @Override
            public void consumeSecretInputExpected() {
                secretExpected.set(false);
            }

            @Override
            public ProcessingResult<Boolean> processing(
                TerminalCommandInvocation invocation
            ) {
                try {
                    secretExpected.set(true);
                    flagSet.countDown();
                    // the controller installed a fresh Scanner over
                    // fetchCommandInputStream() at dispatch — the
                    // secret lane delivers through the same byte stream
                    received.set(ModuleManager.getScanner().nextLine());
                }
                catch (Exception e) {
                    return ProcessingResult.error(LogStatus.EXCEPTION,
                        "secret reader failed.", e);
                }
                return ProcessingResult.success(
                    LogStatus.INFO, "secret read done.", true);
            }
        };

        TerminalCommandInvocation invocation =
            invocation("id-secret-reader", "secret-reader");
        assertTrue(controller.startCommand(invocation, secretReader).getSuccess());
        assertTrue(flagSet.await(WAIT_MILLIS, TimeUnit.MILLISECONDS));

        // the pending-secret marker is visible to the terminal loop
        assertTrue(controller.isSecretInputExpected());

        char[] secret = "s3cr3t-value".toCharArray();
        assertTrue(controller.writeSecretCommandInput(secret).getSuccess());

        // CONSUME-AND-DESTROY: the caller's char[] is all-zero after the
        // call returns — REQUIRED assertion of the ownership contract
        for (char c : secret)
            assertEquals('\0', c);

        // a successful delivery consumed the marker exactly once —
        // the operator's NEXT line is ordinary input again
        assertFalse(controller.isSecretInputExpected());
        assertFalse(secretReader.fetchSecretInputExpected());

        awaitCompleted(controller, invocation);
        assertEquals("s3cr3t-value", received.get());
    }

    @Test
    public void testSecretInputExpectedFalseWithoutActiveCommand() {
        TerminalCommandControllerModule controller =
            new TerminalCommandControllerModule(true);

        assertFalse(controller.isSecretInputExpected());
    }

    @Test
    public void testSecretInputExpectedFalseForNonSecretCommand() throws Exception {
        TerminalCommandControllerModule controller =
            new TerminalCommandControllerModule(true);

        EngineTestFixtures.FakeCommand command =
            new EngineTestFixtures.FakeCommand().withInteractive(true);
        TerminalCommandInvocation invocation =
            invocation("id-plain-interactive", "plain-interactive");
        assertTrue(controller.startCommand(invocation, command).getSuccess());

        // give the dispatch a moment to install the interactive slot —
        // either way the default fetchSecretInputExpected() is false
        long deadline = System.currentTimeMillis() + WAIT_MILLIS;
        while (!controller.hasActiveInputCommand()
            && System.currentTimeMillis() < deadline)
            Thread.sleep(20);

        assertFalse(controller.isSecretInputExpected());
        assertTrue(controller.waitForActiveCommand(WAIT_MILLIS));
    }

    @Test
    public void testWriteSecretCommandInputValidation() {
        TerminalCommandControllerModule controller =
            new TerminalCommandControllerModule(true);

        // null input is rejected before any queue work
        assertFalse(controller.writeSecretCommandInput(null).getSuccess());
        // no active interactive command → warning error
        char[] orphan = "s3cr3t".toCharArray();
        assertFalse(controller.writeSecretCommandInput(orphan).getSuccess());
        for (char c : orphan)
            assertEquals('\0', c);
    }

    @Test
    public void testRejectedSecretWriteKeepsPendingMarker() throws Exception {
        TerminalCommandControllerModule controller =
            new TerminalCommandControllerModule(true);

        final CountDownLatch flagSet = new CountDownLatch(1);
        final AtomicBoolean secretExpected = new AtomicBoolean(false);

        LxCommandInt blockedSecretReader = new EngineTestFixtures.FakeCommand() {
            @Override
            public boolean fetchInteractiveInput() {
                return true;
            }

            @Override
            public boolean fetchSecretInputExpected() {
                return secretExpected.get();
            }

            @Override
            public void consumeSecretInputExpected() {
                secretExpected.set(false);
            }

            @Override
            public ProcessingResult<Boolean> processing(
                TerminalCommandInvocation invocation
            ) {
                try {
                    secretExpected.set(true);
                    flagSet.countDown();
                    // blocks until the input stream closes (EOF) — the
                    // rejection-under-test must not deliver anything
                    ModuleManager.getScanner().nextLine();
                }
                catch (Exception e) {
                    return ProcessingResult.error(LogStatus.EXCEPTION,
                        "blocked secret reader ended.", e);
                }
                return ProcessingResult.success(
                    LogStatus.INFO, "blocked secret reader finished.", true);
            }
        };

        TerminalCommandInvocation invocation =
            invocation("id-blocked-secret", "blocked-secret");
        assertTrue(controller.startCommand(
            invocation, blockedSecretReader).getSuccess());
        assertTrue(flagSet.await(WAIT_MILLIS, TimeUnit.MILLISECONDS));
        assertTrue(controller.isSecretInputExpected());

        // shrink the live-resolved secret max length so an over-length
        // answer is rejected deterministically BEFORE any queue work —
        // no lifecycle/global-state manipulation needed
        RuntimeResilienceConfigurationsModule previousResilience =
            ModuleManager.getModule(RuntimeResilienceConfigurationsModule.class);
        RuntimeResilienceConfigurationsModule smallSecretConfig =
            new RuntimeResilienceConfigurationsModule(
                50, 4, 1000L, 80, 4096L, 250L, true, "", 5000L, 60000L,
                true, 8);
        if (!ModuleManager.replaceModule(
                RuntimeResilienceConfigurationsModule.class, smallSecretConfig))
            ModuleManager.addModule(
                RuntimeResilienceConfigurationsModule.class, smallSecretConfig);

        try {
            char[] rejected = "s3cr3t-over-length".toCharArray();
            assertFalse(controller.writeSecretCommandInput(rejected).getSuccess());
            for (char c : rejected)
                assertEquals('\0', c);

            // a REJECTED write must NOT consume the pending-secret
            // marker — the operator's retry is still secret-routed
            assertTrue(blockedSecretReader.fetchSecretInputExpected());
        }
        finally {
            if (previousResilience == null)
                ModuleManager.removeModule(
                    RuntimeResilienceConfigurationsModule.class);
            else
                ModuleManager.replaceModule(
                    RuntimeResilienceConfigurationsModule.class,
                    previousResilience);
        }

        // release the blocked reader (EOF) so the dispatch completes
        controller.fetchCommandInputStream().close();
        assertTrue(controller.awaitCommandCompletion(invocation, WAIT_MILLIS));
    }

    // TOOLS
    private static class InjectedCommandError extends Error {

        private static final long serialVersionUID = 1L;

        InjectedCommandError(
            String message
        ) {
            super(message);
        }
    }
}
