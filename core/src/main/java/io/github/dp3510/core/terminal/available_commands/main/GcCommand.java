package io.github.dp3510.core.terminal.available_commands.main;
// java
import java.util.LinkedHashMap;
import java.util.Locale;
// mvn
// own
import io.github.dp3510.core.interfaces.commands.LxNonInteractiveCommandInt;
import io.github.dp3510.core.tools.Output;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.tools.debugging.RuntimeDegradedModeModule;
import io.github.dp3510.core.tools.performance.PerformanceMetrics;

public class GcCommand implements LxNonInteractiveCommandInt {

    // VARIABLES
    private static final long GC_SETTLE_DELAY_MS = 75L;

    @Override
    public void processing() {
        try {
            // metrics capture before the collection
            PerformanceMetrics metricsBefore = PerformanceMetrics.capture();

            System.gc();
            settleGarbageCollection();

            PerformanceMetrics metricsAfter = PerformanceMetrics.capture();
            long freedHeapBytes = metricsBefore.HEAP_USED_BYTES - metricsAfter.HEAP_USED_BYTES;
            String freedHeapText = formatSignedBytesText(freedHeapBytes);

            LinkedHashMap<String, Object> heapRows = new LinkedHashMap<>();
            heapRows.put("HEAP_USED_BEFORE", formatBytesText(metricsBefore.HEAP_USED_BYTES));
            heapRows.put("HEAP_USED_AFTER", formatBytesText(metricsAfter.HEAP_USED_BYTES));
            heapRows.put("HEAP_USED_PERCENT", metricsAfter.HEAP_USED_PERCENT);
            heapRows.put("HEAP_FREED", freedHeapText);

            LinkedHashMap<String, Object> garbageCollectionRows = new LinkedHashMap<>();
            garbageCollectionRows.put("GC_COLLECTION_COUNT", metricsAfter.GC_COLLECTION_COUNT);
            garbageCollectionRows.put("GC_COLLECTION_TIME_MS", metricsAfter.GC_COLLECTION_TIME_MS);

            LinkedHashMap<String, Object> outputRows = new LinkedHashMap<>();
            outputRows.put("Heap", heapRows);
            outputRows.put("Garbage collection", garbageCollectionRows);

            Output.printSection("Garbage collection", outputRows);
            ProcessingResult.success(LogStatus.MESSAGE, "Garbage collection invoked, freed heap [" + freedHeapText + "].", freedHeapBytes);
        }
        catch (OutOfMemoryError oom) {
            RuntimeDegradedModeModule.reportOutOfMemory("processing [GcCommand]", oom);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing [GcCommand].", e);
        }
    }

    // TOOLS
    private void settleGarbageCollection() {
        try {
            Thread.sleep(GC_SETTLE_DELAY_MS);
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while waiting for the garbage collection to settle.", e);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while waiting for the garbage collection to settle.", e);
        }
    }

    private String formatBytesText(
        long bytes
    ) {
        if (bytes < 0)
            return "n/a";

        if (bytes >= 1073741824L)
            return String.format(Locale.ROOT, "%.1fG", bytes / 1073741824.0);

        if (bytes >= 1048576L)
            return bytes / 1048576L + "M";

        if (bytes >= 1024L)
            return bytes / 1024L + "K";

        return bytes + "B";
    }

    private String formatSignedBytesText(
        long bytes
    ) {
        if (bytes < 0)
            return "-" + formatBytesText(-bytes);

        return formatBytesText(bytes);
    }
}
