package io.github.dp3510.core.modules.perf;
// java
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// production MemoryAllocationProbeInt — wraps the HotSpot
// com.sun.management.ThreadMXBean allocation counters (Java 16+). The
// platform ThreadMXBean is resolved once; JVMs whose MXBean does not
// implement the com.sun extension report isSupported()=false and every
// fetch returns -1, which the capture layer degrades to "allocation rate
// unavailable" with a single WARNING.
public class ThreadAllocationProbeModule implements MemoryAllocationProbeInt {

    // VARIABLES
    private final com.sun.management.ThreadMXBean SUN_THREAD_MX_BEAN;

    // CONSTRUCTORS
    public ThreadAllocationProbeModule() {
        this(resolveSunThreadMXBean());
    }

    public ThreadAllocationProbeModule(
        com.sun.management.ThreadMXBean sunThreadMXBean
    ) {
        this.SUN_THREAD_MX_BEAN = sunThreadMXBean;
    }

    // GETTERS & SETTERS
    public boolean isSupported() {
        com.sun.management.ThreadMXBean sunThreadMXBean = this.SUN_THREAD_MX_BEAN;

        if (sunThreadMXBean == null)
            return false;

        try {
            return sunThreadMXBean.isThreadAllocatedMemorySupported();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while checking thread-allocated-memory support.", e);
            return false;
        }
    }

    public boolean isEnabled() {
        com.sun.management.ThreadMXBean sunThreadMXBean = this.SUN_THREAD_MX_BEAN;

        if (sunThreadMXBean == null || !isSupported())
            return false;

        try {
            return sunThreadMXBean.isThreadAllocatedMemoryEnabled();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while checking thread-allocated-memory enablement.", e);
            return false;
        }
    }

    // READ
    public long fetchAllocatedBytesTotal() {
        com.sun.management.ThreadMXBean sunThreadMXBean = this.SUN_THREAD_MX_BEAN;

        if (sunThreadMXBean == null || !isEnabled())
            return -1L;

        try {
            // sum per-thread counters: threads dying between getAllThreadIds
            // and getThreadAllocatedBytes throw IllegalArgumentException and
            // are skipped — the rate is an approximation by design (08 §1.2)
            long[] threadIds = sunThreadMXBean.getAllThreadIds();
            long totalAllocatedBytes = 0L;

            for (int i = 0; i < threadIds.length; i++) {
                try {
                    long allocatedBytes = sunThreadMXBean.getThreadAllocatedBytes(threadIds[i]);

                    if (allocatedBytes > 0L)
                        totalAllocatedBytes += allocatedBytes;
                }
                catch (IllegalArgumentException e) {
                    // thread exited between enumeration and read — skip it
                }
            }

            return totalAllocatedBytes;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while fetching total thread-allocated bytes.", e);
            return -1L;
        }
    }

    public long fetchAllocatedBytes(
        long threadId
    ) {
        com.sun.management.ThreadMXBean sunThreadMXBean = this.SUN_THREAD_MX_BEAN;

        if (sunThreadMXBean == null || !isEnabled())
            return -1L;

        try {
            return sunThreadMXBean.getThreadAllocatedBytes(threadId);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while fetching allocated bytes for thread [" + threadId + "].", e);
            return -1L;
        }
    }

    // TOOLS
    private static com.sun.management.ThreadMXBean resolveSunThreadMXBean() {
        try {
            ThreadMXBean threadMXBean = ManagementFactory.getThreadMXBean();

            if (threadMXBean instanceof com.sun.management.ThreadMXBean)
                return (com.sun.management.ThreadMXBean) threadMXBean;

            ProcessingResult.error(LogStatus.WARNING, "The platform ThreadMXBean does not implement com.sun.management.ThreadMXBean; thread allocation counters are unavailable.");
            return null;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving the thread allocation probe.", e);
            return null;
        }
    }
}
