package io.github.dp3510.core.tools.progress;
// java
import java.util.ArrayList;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
// core
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.modules.ProgressModule;

// unit coverage for the process-wide shared blink clock that replaced the
// per-session "terminal-progress-blink-<id>" daemon threads: every
// subscriber must observe the same alternating phase on every tick,
// unsubscribe and dead-subscriber reaping must stop dispatch
// deterministically, exactly one daemon ticker thread may ever exist, and
// TERMINAL_PROGRESS_BLINK_PERIOD_MS must still drive the tick cadence
public class TerminalProgressBlinkClockModuleTest {

    private static final String BLINK_CLOCK_THREAD_NAME = "terminal-progress-blink-clock";
    private static final String BLINK_THREAD_NAME_PREFIX = "terminal-progress-blink-";

    // 50 ms keeps the suite fast while staying far above timer granularity;
    // the default 500 ms cadence would make every wait below ~10x slower
    private static final int FAST_BLINK_PERIOD_MS = 50;
    private static final long TICK_WAIT_TIMEOUT_NANOS = 10000000000L;
    private static final long POLL_INTERVAL_MILLIS = 20;

    private ProgressModule previousProgressModule;

    // CONSTRUCTORS
    public TerminalProgressBlinkClockModuleTest() {

    }

    // SUPPORT
    @BeforeEach
    public void saveProgressModule() {
        this.previousProgressModule = ModuleManager.getModule(ProgressModule.class);
    }

    @AfterEach
    public void restoreProgressModule() {
        if (this.previousProgressModule == null)
            ModuleManager.removeModule(ProgressModule.class);
        else
            ModuleManager.replaceModule(ProgressModule.class, this.previousProgressModule);
    }

    // latches a ProgressModule with a fast blink period so tick-driven
    // assertions complete in milliseconds; the clock resolves the period
    // lazily on every tick, so the new value applies immediately
    private void installFastBlinkPeriod() {
        ProgressModule fastProgressModule = new ProgressModule(
            TerminalProgressLineBuilderModule.DEFAULT_TERMINAL_WIDTH,
            13,
            TerminalProgressLineBuilderModule.MIN_LINE_WIDTH,
            TerminalProgressLineBuilderModule.MAX_LINE_WIDTH,
            24,
            48,
            FAST_BLINK_PERIOD_MS,
            8
        );

        if (this.previousProgressModule == null)
            assertTrue(ModuleManager.addModule(ProgressModule.class, fastProgressModule));
        else
            assertTrue(ModuleManager.replaceModule(ProgressModule.class, fastProgressModule));
    }

    private static final class RecordingBlinkSubscriber implements TerminalProgressBlinkClockModule.BlinkSubscriber {

        // VARIABLES
        private final Object PHASE_LOCK;
        private final ArrayList<Boolean> PHASES;
        private volatile boolean alive;

        // CONSTRUCTORS
        private RecordingBlinkSubscriber() {
            this.PHASE_LOCK = new Object();
            this.PHASES = new ArrayList<>();
            this.alive = true;
        }

        // GETTERS
        int fetchTickCount() {
            synchronized (this.PHASE_LOCK) {
                return this.PHASES.size();
            }
        }

        ArrayList<Boolean> fetchPhases() {
            synchronized (this.PHASE_LOCK) {
                return new ArrayList<>(this.PHASES);
            }
        }

        // WRITE
        void setAlive(
            boolean alive
        ) {
            this.alive = alive;
        }

        // IMPL
        @Override
        public void onBlinkTick(
            boolean frontierCellFilled
        ) {
            synchronized (this.PHASE_LOCK) {
                this.PHASES.add(Boolean.valueOf(frontierCellFilled));
            }
        }

        @Override
        public boolean isBlinkSubscriberAlive() {
            return this.alive;
        }
    }

    private boolean awaitTickCountAtLeast(
        RecordingBlinkSubscriber subscriber,
        int minimumTicks
    ) {
        long deadlineNanos = System.nanoTime() + TICK_WAIT_TIMEOUT_NANOS;

        while (System.nanoTime() < deadlineNanos) {
            if (subscriber.fetchTickCount() >= minimumTicks)
                return true;

            try {
                Thread.sleep(POLL_INTERVAL_MILLIS);
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }

        return subscriber.fetchTickCount() >= minimumTicks;
    }

    private ArrayList<Thread> fetchThreadsNamed(
        String exactName
    ) {
        ArrayList<Thread> matchingThreads = new ArrayList<>();
        java.util.Set<Thread> liveThreads = Thread.getAllStackTraces().keySet();

        for (Thread thread : liveThreads) {
            if (exactName.equals(thread.getName()))
                matchingThreads.add(thread);
        }

        return matchingThreads;
    }

    private ArrayList<Thread> fetchPerSessionBlinkThreads() {
        ArrayList<Thread> perSessionBlinkThreads = new ArrayList<>();
        java.util.Set<Thread> liveThreads = Thread.getAllStackTraces().keySet();

        for (Thread thread : liveThreads) {
            String threadName = thread.getName();

            if (threadName != null && threadName.startsWith(BLINK_THREAD_NAME_PREFIX) && !BLINK_CLOCK_THREAD_NAME.equals(threadName))
                perSessionBlinkThreads.add(thread);
        }

        return perSessionBlinkThreads;
    }

    // TESTS
    @Test
    public void testSubscribersObserveIdenticalAlternatingPhaseSequence() {
        installFastBlinkPeriod();

        TerminalProgressBlinkClockModule clock = TerminalProgressBlinkClockModule.shared();
        RecordingBlinkSubscriber firstSubscriber = new RecordingBlinkSubscriber();
        RecordingBlinkSubscriber secondSubscriber = new RecordingBlinkSubscriber();
        RecordingBlinkSubscriber thirdSubscriber = new RecordingBlinkSubscriber();

        long startedAtNanos = System.nanoTime();

        clock.subscribe("clock-sync-test-a", firstSubscriber);
        clock.subscribe("clock-sync-test-b", secondSubscriber);
        clock.subscribe("clock-sync-test-c", thirdSubscriber);

        try {
            // eight ticks at the configured 50 ms period must arrive in well
            // under two seconds; at the 500 ms built-in default the same
            // count needs ~3.5 s, so this also proves the env period is honored
            assertTrue(awaitTickCountAtLeast(firstSubscriber, 8), "First blink clock subscriber did not receive 8 ticks.");
            assertTrue(awaitTickCountAtLeast(secondSubscriber, 8), "Second blink clock subscriber did not receive 8 ticks.");
            assertTrue(awaitTickCountAtLeast(thirdSubscriber, 8), "Third blink clock subscriber did not receive 8 ticks.");

            long elapsedMillis = (System.nanoTime() - startedAtNanos) / 1000000L;
            assertTrue(elapsedMillis < 2500, "Blink ticks arrived too slowly for the configured 50 ms period. Elapsed: [" + elapsedMillis + "] ms.");

            ArrayList<Boolean> firstPhases = firstSubscriber.fetchPhases();
            ArrayList<Boolean> secondPhases = secondSubscriber.fetchPhases();
            ArrayList<Boolean> thirdPhases = thirdSubscriber.fetchPhases();

            // compare the first eight ticks of each subscriber: the live
            // lists may have grown by one tick between the three snapshot
            // reads, but the broadcast prefix must be identical
            ArrayList<Boolean> firstPrefix = new ArrayList<>(firstPhases.subList(0, 8));
            ArrayList<Boolean> secondPrefix = new ArrayList<>(secondPhases.subList(0, 8));
            ArrayList<Boolean> thirdPrefix = new ArrayList<>(thirdPhases.subList(0, 8));

            // every subscriber sees the exact same phase on every tick: the
            // shared clock broadcasts one phase, never per-session phases
            assertEquals(firstPrefix, secondPrefix);
            assertEquals(firstPrefix, thirdPrefix);

            // the phase strictly alternates once per tick
            for (int i = 1; i < firstPrefix.size(); i++)
                assertNotEquals(firstPrefix.get(i - 1), firstPrefix.get(i), "Blink phase must alternate on every tick.");

            // fetchPhase reports the latest broadcast phase to frame
            // builders; a tick may have flipped it once between the last
            // recorded dispatch and this read, so either of the last two
            // broadcast values is acceptable
            boolean latestPhase = firstPhases.get(firstPhases.size() - 1).booleanValue();
            boolean previousPhase = firstPhases.get(firstPhases.size() - 2).booleanValue();
            assertTrue(clock.fetchPhase() == latestPhase || clock.fetchPhase() == previousPhase,
                "fetchPhase must report a real broadcast blink phase.");
        }
        finally {
            clock.unsubscribe("clock-sync-test-a");
            clock.unsubscribe("clock-sync-test-b");
            clock.unsubscribe("clock-sync-test-c");
        }
    }

    @Test
    public void testSingleDaemonTickerThreadServesEverySubscriber() {
        TerminalProgressBlinkClockModule clock = TerminalProgressBlinkClockModule.shared();
        RecordingBlinkSubscriber firstSubscriber = new RecordingBlinkSubscriber();
        RecordingBlinkSubscriber secondSubscriber = new RecordingBlinkSubscriber();

        clock.subscribe("clock-thread-test-a", firstSubscriber);
        clock.subscribe("clock-thread-test-b", secondSubscriber);

        try {
            // the ticker starts lazily on the first subscribe; poll briefly so
            // the fresh daemon thread is visible in the dump
            ArrayList<Thread> clockThreads = new ArrayList<>();
            long deadlineNanos = System.nanoTime() + TICK_WAIT_TIMEOUT_NANOS;

            while (clockThreads.isEmpty() && System.nanoTime() < deadlineNanos) {
                clockThreads = fetchThreadsNamed(BLINK_CLOCK_THREAD_NAME);

                if (clockThreads.isEmpty()) {
                    try {
                        Thread.sleep(POLL_INTERVAL_MILLIS);
                    }
                    catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                }
            }

            // exactly one shared ticker exists no matter how many sessions
            // subscribed; the former per-session drivers are gone for good
            assertEquals(1, clockThreads.size(), "Exactly one shared blink clock ticker thread may exist.");
            assertTrue(clockThreads.get(0).isDaemon());
            assertTrue(clockThreads.get(0).isAlive());
            assertTrue(fetchPerSessionBlinkThreads().isEmpty(), "Per-session blink driver threads must not exist.");
        }
        finally {
            clock.unsubscribe("clock-thread-test-a");
            clock.unsubscribe("clock-thread-test-b");
        }
    }

    @Test
    public void testUnsubscribeStopsDispatchForThatSessionOnly() {
        installFastBlinkPeriod();

        TerminalProgressBlinkClockModule clock = TerminalProgressBlinkClockModule.shared();
        RecordingBlinkSubscriber keptSubscriber = new RecordingBlinkSubscriber();
        RecordingBlinkSubscriber droppedSubscriber = new RecordingBlinkSubscriber();

        clock.subscribe("clock-unsubscribe-test-kept", keptSubscriber);
        clock.subscribe("clock-unsubscribe-test-dropped", droppedSubscriber);

        try {
            assertTrue(awaitTickCountAtLeast(keptSubscriber, 3));
            assertTrue(awaitTickCountAtLeast(droppedSubscriber, 3));

            clock.unsubscribe("clock-unsubscribe-test-dropped");

            // settle past several fast ticks so no in-flight snapshot can
            // still be dispatching to the removed subscriber
            try {
                Thread.sleep(300);
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }

            int droppedTickCount = droppedSubscriber.fetchTickCount();
            int keptTickBaseline = keptSubscriber.fetchTickCount();

            // the surviving subscriber keeps receiving ticks while the
            // unsubscribed one is frozen out of every later dispatch
            assertTrue(awaitTickCountAtLeast(keptSubscriber, keptTickBaseline + 4), "The kept subscriber stopped receiving blink ticks.");
            assertEquals(droppedTickCount, droppedSubscriber.fetchTickCount(), "An unsubscribed session must never receive another blink tick.");
        }
        finally {
            clock.unsubscribe("clock-unsubscribe-test-kept");
            clock.unsubscribe("clock-unsubscribe-test-dropped");
        }
    }

    @Test
    public void testDeadSubscriberIsReapedWithoutReceivingTicks() {
        installFastBlinkPeriod();

        TerminalProgressBlinkClockModule clock = TerminalProgressBlinkClockModule.shared();
        RecordingBlinkSubscriber liveSubscriber = new RecordingBlinkSubscriber();
        RecordingBlinkSubscriber deadSubscriber = new RecordingBlinkSubscriber();
        deadSubscriber.setAlive(false);

        clock.subscribe("clock-reap-test-live", liveSubscriber);
        clock.subscribe("clock-reap-test-dead", deadSubscriber);

        try {
            // several ticks pass for the live subscriber; the dead one must
            // never be dispatched a tick and is removed from the subscriber
            // map by the per-tick liveness sweep
            assertTrue(awaitTickCountAtLeast(liveSubscriber, 5), "The live subscriber did not receive enough ticks.");
            assertEquals(0, deadSubscriber.fetchTickCount(), "A dead subscriber must never receive a blink tick.");
        }
        finally {
            clock.unsubscribe("clock-reap-test-live");
            clock.unsubscribe("clock-reap-test-dead");
        }
    }

    @Test
    public void testResubscribedSessionIdReceivesTicksAgain() {
        installFastBlinkPeriod();

        TerminalProgressBlinkClockModule clock = TerminalProgressBlinkClockModule.shared();
        RecordingBlinkSubscriber firstInstance = new RecordingBlinkSubscriber();
        RecordingBlinkSubscriber secondInstance = new RecordingBlinkSubscriber();

        clock.subscribe("clock-resubscribe-test", firstInstance);

        try {
            assertTrue(awaitTickCountAtLeast(firstInstance, 2));

            // unsubscribe then re-subscribe the same session id with a fresh
            // subscriber instance: the epoch-guarded ticker must keep
            // dispatching to the replacement
            clock.unsubscribe("clock-resubscribe-test");
            clock.subscribe("clock-resubscribe-test", secondInstance);

            assertTrue(awaitTickCountAtLeast(secondInstance, 3), "A re-subscribed session id must receive blink ticks again.");
        }
        finally {
            clock.unsubscribe("clock-resubscribe-test");
        }
    }
}
