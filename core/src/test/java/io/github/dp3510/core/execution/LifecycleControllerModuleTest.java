package io.github.dp3510.core.execution;

import static org.junit.jupiter.api.Assertions.*;

import io.github.dp3510.core.execution.models.ExecutionLifecycleState;
import io.github.dp3510.core.execution.models.WorkloadStateSnapshot;
import io.github.dp3510.core.execution.spi.LifecycleListenerInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

public class LifecycleControllerModuleTest {

    // legal transition table mirrored from LifecycleControllerModule — every
    // pair is asserted: legal pairs succeed, illegal pairs fail naming from->to
    private static final Set<ExecutionLifecycleState> TERMINAL_STATES = Set.of(
        ExecutionLifecycleState.COMPLETED,
        ExecutionLifecycleState.STOPPED,
        ExecutionLifecycleState.FAILED,
        ExecutionLifecycleState.ABANDONED
    );

    private static boolean isLegalTransition(
        ExecutionLifecycleState from,
        ExecutionLifecycleState to
    ) {
        return switch (from) {
            case REGISTERED -> to == ExecutionLifecycleState.READY
                || to == ExecutionLifecycleState.FAILED
                || to == ExecutionLifecycleState.ABANDONED;
            case READY -> to == ExecutionLifecycleState.RUNNING
                || to == ExecutionLifecycleState.FAILED
                || to == ExecutionLifecycleState.ABANDONED;
            case RUNNING -> to == ExecutionLifecycleState.COMPLETED
                || to == ExecutionLifecycleState.FAILED
                || to == ExecutionLifecycleState.STOP_REQUESTED
                || to == ExecutionLifecycleState.ABANDONED;
            case STOP_REQUESTED -> to == ExecutionLifecycleState.STOPPING
                || to == ExecutionLifecycleState.FAILED
                || to == ExecutionLifecycleState.ABANDONED;
            case STOPPING -> to == ExecutionLifecycleState.STOPPED
                || to == ExecutionLifecycleState.FAILED
                || to == ExecutionLifecycleState.ABANDONED;
            case STOPPED, COMPLETED, FAILED, ABANDONED -> false;
        };
    }

    private static LifecycleControllerModule controllerInState(
        ExecutionLifecycleState targetState
    ) {
        LifecycleControllerModule controller = new LifecycleControllerModule("test-run");

        // drive the controller along a legal path to the requested state
        List<ExecutionLifecycleState> path = new ArrayList<>();
        path.add(ExecutionLifecycleState.READY);
        path.add(ExecutionLifecycleState.RUNNING);

        switch (targetState) {
            case REGISTERED -> path.clear();
            case READY -> path.subList(1, path.size()).clear();
            case COMPLETED -> path.add(ExecutionLifecycleState.COMPLETED);
            case FAILED -> path.add(ExecutionLifecycleState.FAILED);
            case STOP_REQUESTED -> path.add(ExecutionLifecycleState.STOP_REQUESTED);
            case STOPPING -> {
                path.add(ExecutionLifecycleState.STOP_REQUESTED);
                path.add(ExecutionLifecycleState.STOPPING);
            }
            case STOPPED -> {
                path.add(ExecutionLifecycleState.STOP_REQUESTED);
                path.add(ExecutionLifecycleState.STOPPING);
                path.add(ExecutionLifecycleState.STOPPED);
            }
            case ABANDONED -> {
                // direct edge from RUNNING — ABANDONED is reachable from
                // every pre-terminal state per the pinned b-04 table
                path.add(ExecutionLifecycleState.ABANDONED);
            }
            case RUNNING -> { }
        }

        for (ExecutionLifecycleState next : path) {
            ProcessingResult<ExecutionLifecycleState> result = controller.transition(next, "test");
            assertTrue(result.getSuccess(), "setup transition to " + targetState + " failed at " + next);
        }

        return controller;
    }

    @Test
    public void testHappyPathTransitionsAndListenerNotifications() {
        LifecycleControllerModule controller = new LifecycleControllerModule("run-1");
        List<String> notifications = new ArrayList<>();

        ProcessingResult<String> subscribeResult = controller.subscribe(
            (previousState, newState, reason) -> notifications.add(previousState + "->" + newState + ":" + reason)
        );
        assertTrue(subscribeResult.getSuccess());

        assertEquals(ExecutionLifecycleState.REGISTERED, controller.getState());
        assertFalse(controller.isTerminal());

        assertTrue(controller.transition(ExecutionLifecycleState.READY, "validated").getSuccess());
        assertTrue(controller.transition(ExecutionLifecycleState.RUNNING, "started").getSuccess());
        assertTrue(controller.transition(ExecutionLifecycleState.STOP_REQUESTED, "cancel").getSuccess());
        assertTrue(controller.transition(ExecutionLifecycleState.STOPPING, "draining").getSuccess());
        assertTrue(controller.transition(ExecutionLifecycleState.STOPPED, "drained").getSuccess());

        assertEquals(ExecutionLifecycleState.STOPPED, controller.getState());
        assertTrue(controller.isTerminal());
        assertTrue(controller.getFinishedAtNanos() > 0);
        assertEquals("drained", controller.getStateReason());

        assertEquals(List.of(
            "REGISTERED->READY:validated",
            "READY->RUNNING:started",
            "RUNNING->STOP_REQUESTED:cancel",
            "STOP_REQUESTED->STOPPING:draining",
            "STOPPING->STOPPED:drained"
        ), notifications);
    }

    @Test
    public void testEveryTransitionPairIsEnforced() {
        for (ExecutionLifecycleState from : ExecutionLifecycleState.values()) {
            for (ExecutionLifecycleState to : ExecutionLifecycleState.values()) {
                if (to == from)
                    continue;

                // each probe needs a fresh controller in `from`
                LifecycleControllerModule probe = controllerInState(from);
                ProcessingResult<ExecutionLifecycleState> result = probe.transition(to, "probe");

                if (isLegalTransition(from, to)) {
                    assertTrue(result.getSuccess(), from + " -> " + to + " must be legal");
                    assertEquals(to, result.getData());
                    assertEquals(to, probe.getState());
                }
                else {
                    assertFalse(result.getSuccess(), from + " -> " + to + " must be illegal");
                    assertTrue(result.getMessage().contains("[" + from + "] -> [" + to + "]"),
                        "error must name from->to, got: " + result.getMessage());
                    assertEquals(from, probe.getState(), "illegal transition must not mutate state");
                }
            }
        }
    }

    @Test
    public void testTerminalStatesRejectAllTransitions() {
        for (ExecutionLifecycleState terminal : TERMINAL_STATES) {
            LifecycleControllerModule controller = controllerInState(terminal);

            for (ExecutionLifecycleState to : ExecutionLifecycleState.values()) {
                ProcessingResult<ExecutionLifecycleState> result = controller.transition(to, "probe");
                assertFalse(result.getSuccess(), terminal + " -> " + to + " must be rejected");
                assertEquals(terminal, controller.getState());
            }
        }
    }

    @Test
    public void testNullTargetStateIsRejected() {
        LifecycleControllerModule controller = new LifecycleControllerModule("run-null");
        ProcessingResult<ExecutionLifecycleState> result = controller.transition(null, "x");
        assertFalse(result.getSuccess());
        assertEquals(ExecutionLifecycleState.REGISTERED, controller.getState());
    }

    @Test
    public void testConcurrentTransitionsHaveExactlyOneWinner() throws Exception {
        for (int round = 0; round < 50; round++) {
            LifecycleControllerModule controller = new LifecycleControllerModule("run-race");
            controller.transition(ExecutionLifecycleState.READY, "r");
            controller.transition(ExecutionLifecycleState.RUNNING, "r");

            int threadCount = 8;
            ExecutorService executor = Executors.newFixedThreadPool(threadCount);
            CountDownLatch ready = new CountDownLatch(threadCount);
            CountDownLatch start = new CountDownLatch(1);
            ConcurrentLinkedQueue<ProcessingResult<ExecutionLifecycleState>> results = new ConcurrentLinkedQueue<>();
            // only sink targets (no outgoing transitions) keep the
            // exactly-one-winner assertion timing-proof: STOP_REQUESTED
            // legitimately allows a follow-on FAILED, which would make a
            // second success valid on slower schedulers
            ExecutionLifecycleState[] targets = {
                ExecutionLifecycleState.COMPLETED,
                ExecutionLifecycleState.FAILED
            };

            for (int i = 0; i < threadCount; i++) {
                ExecutionLifecycleState target = targets[i % targets.length];
                executor.submit(() -> {
                    ready.countDown();
                    try {
                        start.await();
                    }
                    catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        return;
                    }
                    results.add(controller.transition(target, "race"));
                });
            }

            assertTrue(ready.await(10, TimeUnit.SECONDS));
            start.countDown();
            executor.shutdown();
            assertTrue(executor.awaitTermination(10, TimeUnit.SECONDS));

            long successes = results.stream().filter(r -> r.getSuccess()).count();
            assertEquals(1, successes, "exactly one concurrent transition must win, round " + round);

            ExecutionLifecycleState finalState = controller.getState();
            assertTrue(TERMINAL_STATES.contains(finalState) || finalState == ExecutionLifecycleState.STOP_REQUESTED);
            for (ProcessingResult<ExecutionLifecycleState> result : results) {
                if (result.getSuccess())
                    assertEquals(finalState, result.getData());
            }
        }
    }

    @Test
    public void testThrowingListenerDoesNotBreakTransition() {
        LifecycleControllerModule controller = new LifecycleControllerModule("run-listener");
        controller.subscribe((previousState, newState, reason) -> {
            throw new RuntimeException("listener boom");
        });

        ProcessingResult<ExecutionLifecycleState> result = controller.transition(ExecutionLifecycleState.READY, "x");
        assertTrue(result.getSuccess());
        assertEquals(ExecutionLifecycleState.READY, controller.getState());
    }

    @Test
    public void testSubscribeUnsubscribeAndSnapshot() {
        LifecycleControllerModule controller = new LifecycleControllerModule("run-snap");
        LifecycleListenerInt listener = (previousState, newState, reason) -> { };

        ProcessingResult<String> subscribeResult = controller.subscribe(listener);
        assertTrue(subscribeResult.getSuccess());
        String subscriptionId = subscribeResult.getData();
        assertNotNull(subscriptionId);

        assertFalse(controller.subscribe(null).getSuccess());
        assertFalse(controller.unsubscribe(null).getSuccess());
        assertFalse(controller.unsubscribe("non-existent").getSuccess());

        controller.transition(ExecutionLifecycleState.READY, "snap");
        controller.transition(ExecutionLifecycleState.RUNNING, "snap");
        controller.transition(ExecutionLifecycleState.FAILED, "boom");

        ProcessingResult<WorkloadStateSnapshot> snapshotResult = controller.fetchSnapshot();
        assertTrue(snapshotResult.getSuccess());
        WorkloadStateSnapshot snapshot = snapshotResult.getData();
        assertEquals("run-snap", snapshot.getRunId());
        assertEquals(ExecutionLifecycleState.FAILED, snapshot.getState());
        assertEquals("boom", snapshot.getReason());
        assertTrue(snapshot.isTerminal());
        assertTrue(snapshot.getFinishedAtNanos() > 0);
        assertTrue(snapshot.getStateChangedAtNanos() >= snapshot.getCreatedAtNanos());

        assertTrue(controller.unsubscribe(subscriptionId).getSuccess());
        assertFalse(controller.unsubscribe(subscriptionId).getSuccess());
    }

    @Test
    public void testListenerObservesCommittedState() {
        // listeners are notified after the check-and-set commits — inside the
        // callback getState() must already return the new state
        LifecycleControllerModule controller = new LifecycleControllerModule("run-observe");
        List<ExecutionLifecycleState> observedStates = new ArrayList<>();

        controller.subscribe((previousState, newState, reason) -> observedStates.add(controller.getState()));

        controller.transition(ExecutionLifecycleState.READY, "r");
        controller.transition(ExecutionLifecycleState.RUNNING, "r");

        assertEquals(List.of(ExecutionLifecycleState.READY, ExecutionLifecycleState.RUNNING), observedStates);
    }
}
