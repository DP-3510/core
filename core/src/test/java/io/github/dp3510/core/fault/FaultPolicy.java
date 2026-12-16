package io.github.dp3510.core.fault;
// java
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
// mvn
// own

// mat-09a fault-injection harness — shared test-scope fault policies.
//
// Usage:
//   FaultPolicy policy = FaultPolicy.onNth(2).asRuntimeException("boom");
//   if (policy.shouldFire())
//       FaultPolicy.sneakyThrow(policy.createThrowable());
//
// shouldFire() counts every call atomically (safe under concurrent stub
// use) and applies the mode: NEVER fires zero times, ONCE fires on the
// first call only, ON_NTH(N) fires on the Nth call only, ALWAYS fires on
// every call. createThrowable() builds a fresh throwable of the
// configured kind on every fire.
//
// Throwable kinds:
//   asException(message)          -> checked java.lang.Exception
//   asRuntimeException(message)   -> java.lang.RuntimeException
//   asError(message)              -> java.lang.Error (NOT an Exception —
//                                    required for catch (Exception)-only
//                                    path probes, ki-16 theme)
//   asError(Supplier<Error>)      -> custom Error subtype (e.g.
//                                    OutOfMemoryError for mat-09e)
//   asCustom(Supplier<Throwable>) -> arbitrary throwable factory
//   withCause(cause)              -> attaches a cause to the built
//                                    Exception/RuntimeException/Error
//
// Throwing fakes (listeners, tasks, progress fakes) cannot declare
// checked exceptions, so inject faults there with asRuntimeException or
// asError, or use FaultPolicy.sneakyThrow(...) which bypasses the
// compile-time checked-exception rule deliberately — that is the point
// of a fault-injection harness.
public final class FaultPolicy {

    // ENUMS
    public enum Mode {
        NEVER,
        ONCE,
        ON_NTH,
        ALWAYS
    }

    public enum FaultKind {
        CHECKED_EXCEPTION,
        RUNTIME_EXCEPTION,
        ERROR
    }

    // VARIABLES
    private final Mode MODE;
    private final int NTH_CALL;
    private final AtomicInteger INVOCATIONS;

    private volatile FaultKind KIND;
    private volatile String MESSAGE;
    private volatile Throwable CAUSE;
    private volatile Supplier<? extends Throwable> THROWABLE_SUPPLIER;

    // CONSTRUCTORS
    private FaultPolicy(
        Mode mode,
        int nthCall
    ) {
        this.MODE = mode;
        this.NTH_CALL = nthCall;
        this.INVOCATIONS = new AtomicInteger(0);
        this.KIND = FaultKind.CHECKED_EXCEPTION;
        this.MESSAGE = "fault-policy injected fault.";
    }

    // FACTORIES
    public static FaultPolicy never(

    ) {
        return new FaultPolicy(Mode.NEVER, 0);
    }

    public static FaultPolicy once(

    ) {
        return new FaultPolicy(Mode.ONCE, 1);
    }

    public static FaultPolicy onNth(
        int nthCall
    ) {
        if (nthCall < 1)
            throw new IllegalArgumentException("nthCall must be >= 1, got [" + nthCall + "].");

        return new FaultPolicy(Mode.ON_NTH, nthCall);
    }

    public static FaultPolicy always(

    ) {
        return new FaultPolicy(Mode.ALWAYS, 0);
    }

    // CONFIGURATION — fluent, mutates and returns this; configure BEFORE
    // the policy is shared with concurrent stub callers
    public FaultPolicy asException(
        String message
    ) {
        this.KIND = FaultKind.CHECKED_EXCEPTION;
        this.MESSAGE = message;
        this.THROWABLE_SUPPLIER = null;
        return this;
    }

    public FaultPolicy asRuntimeException(
        String message
    ) {
        this.KIND = FaultKind.RUNTIME_EXCEPTION;
        this.MESSAGE = message;
        this.THROWABLE_SUPPLIER = null;
        return this;
    }

    public FaultPolicy asError(
        String message
    ) {
        this.KIND = FaultKind.ERROR;
        this.MESSAGE = message;
        this.THROWABLE_SUPPLIER = null;
        return this;
    }

    public FaultPolicy asError(
        Supplier<Error> errorSupplier
    ) {
        if (errorSupplier == null)
            throw new IllegalArgumentException("errorSupplier is null.");

        this.KIND = FaultKind.ERROR;
        this.THROWABLE_SUPPLIER = errorSupplier;
        return this;
    }

    public FaultPolicy asCustom(
        Supplier<? extends Throwable> throwableSupplier
    ) {
        if (throwableSupplier == null)
            throw new IllegalArgumentException("throwableSupplier is null.");

        this.THROWABLE_SUPPLIER = throwableSupplier;
        return this;
    }

    public FaultPolicy withCause(
        Throwable cause
    ) {
        this.CAUSE = cause;
        return this;
    }

    // STATE
    public int invocations(

    ) {
        return this.INVOCATIONS.get();
    }

    public Mode mode(

    ) {
        return this.MODE;
    }

    // FIRE DECISION — call once per stub invocation; atomic so concurrent
    // sendAsync callers each consume exactly one counted call
    public boolean shouldFire(

    ) {
        int invocation = this.INVOCATIONS.incrementAndGet();

        switch (this.MODE) {
            case NEVER:
                return false;
            case ONCE:
                return invocation == 1;
            case ON_NTH:
                return invocation == this.NTH_CALL;
            case ALWAYS:
            default:
                return true;
        }
    }

    // builds a FRESH throwable per call so repeated fires never share a
    // stack trace; honors a custom supplier when one was configured
    public Throwable createThrowable(

    ) {
        Supplier<? extends Throwable> supplier = this.THROWABLE_SUPPLIER;
        if (supplier != null)
            return supplier.get();

        String message = this.MESSAGE;
        Throwable cause = this.CAUSE;

        switch (this.KIND) {
            case RUNTIME_EXCEPTION:
                return new RuntimeException(message, cause);
            case ERROR:
                return new Error(message);
            case CHECKED_EXCEPTION:
            default:
                return new Exception(message, cause);
        }
    }

    // sneaky-throw: propagates ANY throwable (including checked
    // Exceptions) from a method that declares no throws clause — used by
    // throwing fakes to inject faults past the compiler, exactly like a
    // real defect would escape a catch (Exception)-only boundary
    @SuppressWarnings("unchecked")
    public static <T extends Throwable> void sneakyThrow(
        Throwable throwable
    ) throws T {
        throw (T) throwable;
    }
}
