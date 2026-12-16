package io.github.dp3510.core.tools.debugging;

import static org.junit.jupiter.api.Assertions.*;

import io.github.dp3510.core.interfaces.logging.LxLogSinkInt;
import io.github.dp3510.core.modules.FileLoggingModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

public class TaskLogSessionControllerModuleTest {

    @TempDir
    Path tempDir;

    @Test
    public void testTwoTasksProduceTwoLogAndPerfFilePairs() throws Exception {
        TaskLogSessionControllerModule controller = startController(tempDir, true);
        Path tasksDirectory = tempDir.resolve("tasks");

        TaskLogTaskContext contextA = new TaskLogTaskContext("task-alpha", "task-alpha", "workload-1", 0, 0, null);
        TaskLogTaskContext contextB = new TaskLogTaskContext("task-beta", "task-beta", "workload-1", 0, 0, null);

        assertTrue(controller.taskStarted(contextA).getData());
        assertTrue(controller.recordTaskLog("task-alpha", LogStatus.INFO, "alpha step done.").getData());
        assertTrue(controller.recordTaskPerformance("task-alpha", "phase=load items=10 durationMs=42").getData());
        assertTrue(controller.taskFinished(contextA, TaskLogFinishStatus.COMPLETED).getData());

        assertTrue(controller.taskStarted(contextB).getData());
        assertTrue(controller.recordTaskLog("task-beta", LogStatus.WARNING, "beta warning.").getData());
        assertTrue(controller.taskFinished(contextB, TaskLogFinishStatus.FAILED).getData());

        controller.stop();

        Path alphaLog = tasksDirectory.resolve("task-alpha.log");
        Path alphaPerf = tasksDirectory.resolve("task-alpha.perf.log");
        Path betaLog = tasksDirectory.resolve("task-beta.log");
        Path betaPerf = tasksDirectory.resolve("task-beta.perf.log");

        assertTrue(Files.exists(alphaLog));
        assertTrue(Files.exists(alphaPerf));
        assertTrue(Files.exists(betaLog));
        assertFalse(Files.exists(betaPerf), "perf file stays lazy until the first perf record.");

        String alphaContent = readFile(alphaLog);
        assertTrue(alphaContent.contains("[task-run task-alpha #1 started"));
        assertTrue(alphaContent.contains("[task-run task-alpha #1 finished"));
        assertTrue(alphaContent.contains("status=COMPLETED"));
        assertTrue(alphaContent.contains("alpha step done."));
        assertTrue(alphaContent.contains("[INFO]"));

        String alphaPerfContent = readFile(alphaPerf);
        assertTrue(alphaPerfContent.contains("phase=load items=10 durationMs=42"));

        String betaContent = readFile(betaLog);
        assertTrue(betaContent.contains("[task-run task-beta #1 started"));
        assertTrue(betaContent.contains("status=FAILED"));
        assertTrue(betaContent.contains("beta warning."));
        assertTrue(betaContent.contains("[WARNING]"));
        assertFalse(betaContent.contains("alpha step done."), "task files must not leak records across slugs.");
    }

    @Test
    public void testSameSlugRunsAppendWithIncrementingSeqMarkers() throws Exception {
        TaskLogSessionControllerModule controller = startController(tempDir, true);
        Path logFile = tempDir.resolve("tasks").resolve("task-repeat.log");

        TaskLogTaskContext firstRun = new TaskLogTaskContext("task-repeat", null, "workload-1", 0, 0, null);
        TaskLogTaskContext secondRun = new TaskLogTaskContext("task-repeat", null, "workload-1", 0, 0, null);

        assertTrue(controller.taskStarted(firstRun).getData());
        assertTrue(controller.taskFinished(firstRun, TaskLogFinishStatus.COMPLETED).getData());
        assertTrue(controller.taskStarted(secondRun).getData());
        assertTrue(controller.taskFinished(secondRun, TaskLogFinishStatus.CANCELLED).getData());
        controller.stop();

        String content = readFile(logFile);
        assertTrue(content.contains("[task-run task-repeat #1 started"));
        assertTrue(content.contains("[task-run task-repeat #1 finished"));
        assertTrue(content.contains("status=COMPLETED"));
        assertTrue(content.contains("[task-run task-repeat #2 started"));
        assertTrue(content.contains("[task-run task-repeat #2 finished"));
        assertTrue(content.contains("status=CANCELLED"));
    }

    @Test
    public void testSlugIsSanitizedAndTaskIdIsUsedAsFallback() throws Exception {
        TaskLogSessionControllerModule controller = startController(tempDir, true);

        TaskLogTaskContext context = new TaskLogTaskContext("My Weird Task!!", null, "workload-1", 0, 0, null);
        assertTrue(controller.taskStarted(context).getData());
        controller.stop();

        Path logFile = tempDir.resolve("tasks").resolve("my-weird-task.log");
        assertTrue(Files.exists(logFile));

        String content = readFile(logFile);
        assertTrue(content.contains("[task-run My Weird Task!! #1 started"), "marker keeps the raw task id.");
    }

    @Test
    public void testSevereLevelRecordFlushesPendingLinesImmediately() throws Exception {
        TaskLogSessionControllerModule controller = startController(tempDir, true);
        Path logFile = tempDir.resolve("tasks").resolve("task-flush.log");

        TaskLogTaskContext context = new TaskLogTaskContext("task-flush", "task-flush", "workload-1", 0, 0, null);
        controller.taskStarted(context);
        controller.recordTaskLog("task-flush", LogStatus.INFO, "buffered info line.");
        controller.recordTaskLog("task-flush", LogStatus.INFO, "second buffered line.");

        String bufferedContent = readFile(logFile);
        assertFalse(bufferedContent.contains("second buffered line."), "lines below the flush threshold stay buffered.");

        controller.recordTaskLog("task-flush", LogStatus.ERROR, "severe error line.");

        String flushedContent = readFile(logFile);
        assertTrue(flushedContent.contains("buffered info line."));
        assertTrue(flushedContent.contains("second buffered line."));
        assertTrue(flushedContent.contains("severe error line."));
        assertTrue(flushedContent.contains("[ERROR]"));

        controller.stop();
    }

    @Test
    public void testStopMarksUnfinishedRunsAsAbandoned() throws Exception {
        TaskLogSessionControllerModule controller = startController(tempDir, true);
        Path logFile = tempDir.resolve("tasks").resolve("task-open.log");

        TaskLogTaskContext context = new TaskLogTaskContext("task-open", "task-open", "workload-1", 0, 0, null);
        assertTrue(controller.taskStarted(context).getData());
        assertTrue(controller.recordTaskLog("task-open", "mid-run record.").getData());

        assertTrue(controller.stop().getData());

        String content = readFile(logFile);
        assertTrue(content.contains("[task-run task-open #1 started"));
        assertTrue(content.contains("abandoned"));
        assertTrue(content.contains("status=UNFINISHED"));
        assertTrue(content.contains("mid-run record."));
        assertFalse(controller.isActive());
    }

    @Test
    public void testTaskClosedFlushesAndMarksOpenRun() throws Exception {
        TaskLogSessionControllerModule controller = startController(tempDir, true);
        Path logFile = tempDir.resolve("tasks").resolve("task-early.log");

        TaskLogTaskContext context = new TaskLogTaskContext("task-early", "task-early", "workload-1", 0, 0, null);
        controller.taskStarted(context);
        controller.recordTaskLog("task-early", "early record.");

        assertTrue(controller.taskClosed("task-early").getData());

        String content = readFile(logFile);
        assertTrue(content.contains("early record."));
        assertTrue(content.contains("abandoned"));
        assertTrue(content.contains("status=UNFINISHED"));

        controller.stop();
    }

    @Test
    public void testDisabledConfigMakesEveryCallInertAndCreatesNoFiles() throws Exception {
        TaskLogSessionControllerModule controller = startController(tempDir, false);
        Path tasksDirectory = tempDir.resolve("tasks");

        assertFalse(controller.start(tasksDirectory).getData());
        assertFalse(controller.isActive());

        TaskLogTaskContext context = new TaskLogTaskContext("task-off", "task-off", "workload-1", 0, 0, null);
        assertFalse(controller.taskStarted(context).getData());
        assertFalse(controller.recordTaskLog("task-off", "hidden record.").getData());
        assertFalse(controller.recordTaskPerformance("task-off", "hidden perf.").getData());
        assertFalse(controller.taskFinished(context, TaskLogFinishStatus.COMPLETED).getData());
        assertFalse(controller.taskClosed("task-off").getData());
        assertFalse(controller.stop().getData());

        assertFalse(Files.exists(tasksDirectory), "disabled task logging must not create the tasks directory.");
    }

    @Test
    public void testNotStartedControllerIsInert() throws Exception {
        TaskLogSessionControllerModule controller = new TaskLogSessionControllerModule();
        controller.setModule(fetchFileLoggingModule(true));

        TaskLogTaskContext context = new TaskLogTaskContext("task-idle", "task-idle", "workload-1", 0, 0, null);
        assertFalse(controller.taskStarted(context).getData());
        assertFalse(controller.recordTaskLog("task-idle", "hidden record.").getData());
        assertFalse(controller.taskFinished(context, TaskLogFinishStatus.COMPLETED).getData());

        assertFalse(Files.exists(tempDir.resolve("tasks").resolve("task-idle.log")));
    }

    @Test
    public void testStartWithUncreatableTasksDirectoryReportsErrorWarning() throws Exception {
        TaskLogSessionControllerModule controller = new TaskLogSessionControllerModule();
        controller.setModule(fetchFileLoggingModule(true));

        // a regular file where the tasks directory should be makes
        // Files.createDirectories fail inside start(); the start did NOT
        // happen, so the result is a refused operation: error(WARNING)
        // with a false payload (D16 convention)
        Path blocker = tempDir.resolve("tasks-blocker");
        Files.write(blocker, "not a directory".getBytes(StandardCharsets.UTF_8));

        ProcessingResult<Boolean> startResult = controller.start(blocker);

        assertFalse(startResult.getSuccess());
        assertFalse(startResult.getData());
        assertEquals(LogStatus.WARNING, startResult.getLogStatus());
        assertFalse(controller.isActive());
        assertFalse(controller.taskStarted(new TaskLogTaskContext("task-fail", "task-fail", "workload-1", 0, 0, null)).getData());
    }

    @Test
    public void testTaskApiIsReentrantSafeThroughTheLogSink() throws Exception {
        // T-0002 rule: no ProcessingResult may be constructed while
        // TASK_LOG_LOCK is held. the re-entrant sink fires inside
        // LogOutputModule's OUTPUT_LOCK while a result is being emitted and
        // calls straight back into the task-log API, which needs
        // TASK_LOG_LOCK; a producer thread concurrently holds TASK_LOG_LOCK —
        // a result constructed under the lock would close an ABBA cycle
        TaskLogSessionControllerModule controller = startController(tempDir, true);

        final AtomicBoolean sinkFired = new AtomicBoolean(false);
        final TaskLogSessionControllerModule sinkTarget = controller;
        LxLogSinkInt reentrantSink = new LxLogSinkInt() {
            @Override
            public void print(
                String output,
                boolean errorStream
            ) {
                // LogOutputModule routes console output through this 2-arg
                // overload while holding OUTPUT_LOCK
                if (!sinkTarget.isActive())
                    return;
                if (!sinkFired.compareAndSet(false, true))
                    return;

                TaskLogTaskContext context = new TaskLogTaskContext("task-reentrant", "task-reentrant", "workload-1", 0, 0, null);
                sinkTarget.taskStarted(context);
                sinkTarget.recordTaskLog("task-reentrant", LogStatus.INFO, "record written from inside the sink.");
                sinkTarget.recordTaskPerformance("task-reentrant", "phase=probe items=1");
                sinkTarget.taskFinished(context, TaskLogFinishStatus.COMPLETED);
            }

            @Override
            public void print(
                String output,
                boolean errorStream,
                LogStatus logStatus
            ) {
            }
        };

        LogOutputModule.getInstance().setSink(reentrantSink);
        try {
            final AtomicBoolean producerRunning = new AtomicBoolean(true);
            Thread producerThread = new Thread(new Runnable() {
                @Override
                public void run() {
                    int iteration = 0;
                    while (producerRunning.get()) {
                        ProcessingResult.success(LogStatus.MESSAGE, "reentrancy probe [" + iteration + "].");
                        TaskLogTaskContext context = new TaskLogTaskContext("task-producer", "task-producer", "workload-1", 0, 0, null);
                        controller.taskStarted(context);
                        controller.recordTaskLog("task-producer", LogStatus.INFO, "producer record [" + iteration + "].");
                        controller.taskFinished(context, TaskLogFinishStatus.COMPLETED);
                        iteration++;
                    }
                }
            });
            producerThread.setDaemon(true);
            producerThread.start();

            Thread.sleep(300);
            producerRunning.set(false);
            producerThread.join(15000);

            assertFalse(producerThread.isAlive(), "Task log API deadlocked against a re-entrant log sink.");
            assertTrue(sinkFired.get(), "the re-entrant sink was never invoked.");
        }
        finally {
            LogOutputModule.getInstance().resetSink();
            controller.stop();
        }

        String content = readFile(tempDir.resolve("tasks").resolve("task-reentrant.log"));
        assertTrue(content.contains("[task-run task-reentrant #1 started"));
        assertTrue(content.contains("record written from inside the sink."));
        assertTrue(content.contains("status=COMPLETED"));

        String perfContent = readFile(tempDir.resolve("tasks").resolve("task-reentrant.perf.log"));
        assertTrue(perfContent.contains("phase=probe items=1"));
    }

    private TaskLogSessionControllerModule startController(
        Path baseDirectory,
        boolean taskLogsEnabled
    ) {
        TaskLogSessionControllerModule controller = new TaskLogSessionControllerModule();
        controller.setModule(fetchFileLoggingModule(taskLogsEnabled));

        Path tasksDirectory = baseDirectory.resolve("tasks");
        if (taskLogsEnabled)
            assertTrue(controller.start(tasksDirectory).getData());

        return controller;
    }

    private FileLoggingModule fetchFileLoggingModule(
        boolean taskLogsEnabled
    ) {
        return new FileLoggingModule(
            true,
            tempDir.toString(),
            FileLoggingModule.MODE_ALL_IN_ONE,
            "core.log",
            true,
            true,
            true,
            true,
            true,
            true,
            false,
            "terminal-session.log",
            "tasks",
            taskLogsEnabled
        );
    }

    private String readFile(
        Path file
    ) throws Exception {
        return new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
    }
}
