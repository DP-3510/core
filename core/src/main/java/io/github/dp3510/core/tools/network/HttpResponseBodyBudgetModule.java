package io.github.dp3510.core.tools.network;
// java
import java.util.concurrent.atomic.AtomicLong;
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// shared aggregate in-flight response-body byte budget (ur-15 / DEV-003):
// every HttpResponseBodyReaderModule reserves bytes chunk-by-chunk before
// buffering them and releases the reservation when the read ends, so the sum
// of concurrently buffered bodies never exceeds the configured aggregate
// ceiling even though each response stays under its own per-response cap
public class HttpResponseBodyBudgetModule {

    private static final HttpResponseBodyBudgetModule INSTANCE = new HttpResponseBodyBudgetModule();

    // VARIABLES
    private final AtomicLong inFlightBytes;

    // CONSTRUCTORS
    private HttpResponseBodyBudgetModule(

    ) {
        this.inFlightBytes = new AtomicLong(0);
    }

    // GETTERS
    public static HttpResponseBodyBudgetModule getInstance() { return INSTANCE; }
    public long getInFlightBytes() { return this.inFlightBytes.get(); }

    // ACQUIRE
    // all-or-nothing reservation checked against the caller-supplied ceiling;
    // the subtraction form keeps the compare overflow-safe for ceilings near
    // Long.MAX_VALUE. Rejection is quiet (WARNING status, no emission): the
    // sender surfaces one consolidated WARNING through the attempt result
    public ProcessingResult<Boolean> tryAcquire(
        long bytes,
        long maxInFlightBytes
    ) {
        try {
            if (bytes <= 0)
                return ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "Cannot reserve response-body bytes because variable [bytes] is less than or equal to zero.", Boolean.FALSE);
            if (maxInFlightBytes <= 0)
                return ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "Cannot reserve response-body bytes because variable [maxInFlightBytes] is less than or equal to zero.", Boolean.FALSE);

            while (true) {
                long currentBytes = this.inFlightBytes.get();
                if (bytes > maxInFlightBytes - currentBytes)
                    return ProcessingResult.errorWithoutOutput(LogStatus.WARNING,
                    "The aggregate in-flight response-body budget of [" + maxInFlightBytes + "] bytes is exhausted; [" + currentBytes + "] bytes are already reserved and [" + bytes + "] more were requested.", Boolean.FALSE);

                if (this.inFlightBytes.compareAndSet(currentBytes, currentBytes + bytes))
                    return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Reserved [" + bytes + "] bytes of the aggregate in-flight response-body budget; [" + this.inFlightBytes.get() + "] bytes are now reserved.", Boolean.TRUE);
            }
        }
        catch (RuntimeException e) {
            return ProcessingResult.errorWithoutOutput(LogStatus.EXCEPTION, "Exception while reserving aggregate in-flight response-body bytes.", e);
        }
    }

    // RELEASE
    // releases exactly the bytes one reader acquired; the floor at zero keeps
    // the counter sane if a caller ever releases more than it reserved
    public ProcessingResult<Boolean> release(
        long bytes
    ) {
        try {
            if (bytes <= 0)
                return ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "Cannot release response-body bytes because variable [bytes] is less than or equal to zero.", Boolean.FALSE);

            long updatedBytes = this.inFlightBytes.addAndGet(-bytes);
            if (updatedBytes < 0)
                this.inFlightBytes.set(0);

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Released [" + bytes + "] bytes of the aggregate in-flight response-body budget; [" + Math.max(0, updatedBytes) + "] bytes are still reserved.", Boolean.TRUE);
        }
        catch (RuntimeException e) {
            return ProcessingResult.errorWithoutOutput(LogStatus.EXCEPTION, "Exception while releasing aggregate in-flight response-body bytes.", e);
        }
    }

    // TESTS
    public void resetForTests() {
        this.inFlightBytes.set(0);
    }
}
