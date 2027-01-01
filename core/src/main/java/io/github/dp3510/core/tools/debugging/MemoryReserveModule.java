package io.github.dp3510.core.tools.debugging;
// java
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
// mvn
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.modules.RuntimeResilienceConfigurationsModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// preallocated emergency memory reserve (lifecycle-hardening c-02,
// plan/lifecycle-hardening): guarantees headroom for the first-OOM
// reporting path. A single byte[] sized from
// RUNTIME_RESILIENCE_OOM_MEMORY_RESERVE_BYTES
// (RuntimeResilienceConfigurationsModule, parsed by
// RuntimeResilienceConfigurationsModuleBuilder with a 4 MiB default)
// is committed ONCE during core bootstrap — right after the basic
// modules are built and before file logging, additional modules,
// secret loading, HTTP clients and the perf daemons — while the heap
// is still healthy. On the first caught OutOfMemoryError,
// RuntimeDegradedModeModule.reportOutOfMemory calls
// releaseForEmergency() AFTER the degraded-state latch and BEFORE any
// reporting allocation, dropping the reference so GC can reclaim the
// bytes for the emergency report.
//
// STATIC UTILITY + REGISTRY MARKER (RuntimeDegradedModeModule
// precedent): all state is static because the release path runs inside
// the OOM catch where a registry lookup or instance fetch could itself
// fail under exhaustion — releaseForEmergency() must work with zero
// dependencies. The class is still registered once as the keyed
// additional module "memory-reserve" purely for observability
// (existAdditionalModules / res-stats); instances carry no state.
//
// ALLOCATION FAILURE IS NON-FATAL BY DESIGN: the reserve is protective,
// not functional, so a failed allocation (including OutOfMemoryError
// during the reserve allocation itself, or a size that cannot fit a
// byte[]) logs ONE ERROR line and continues WITHOUT a reserve —
// degraded-but-running beats failed bootstrap. This is the deliberate,
// documented exception to fail-fast.
//
// NO System.gc() ON RELEASE: the design relies on the JIT/GC treating
// the large unreferenced array as immediately reclaimable under
// pressure; a stop-the-world full GC is not guaranteed and can itself
// stall the emergency path. If measurement shows the freed bytes are
// not reclaimed promptly, a follow-up may add a bounded System.gc()
// behind the same var knob — deliberately NOT added now.
//
// RELOAD: NOT reloadable at runtime — the array is committed once at
// bootstrap while the heap is healthy; changing the variable requires a
// restart (explicit, documented exception to live-reload). The stats
// command prints "committed at bootstrap".
//
// RESIDENCY BOUND (§8 streaming discipline): O(reserveBytes) held for
// the process lifetime until the first OOM releases it — a single
// bounded array, never O(history) or O(window).
public final class MemoryReserveModule {

    // CONSTANTS
    // keyed additional-module registration key (observability only —
    // the release path never resolves through the registry)
    public static final String MODULE_KEY = "memory-reserve";

    // sanity-warning threshold: a reserve larger than 1/4 of max heap
    // is probably a misconfiguration — ONE WARNING at bootstrap, but
    // still allocated (operator intent may be legitimate on huge heaps;
    // warning, not cap — a hard cap would break legitimate large-heap
    // deployments). Compile-time constant per spec C-13; no extra knob.
    private static final long MAX_HEAP_FRACTION_DENOMINATOR = 4L;

    // largest byte[] the JVM can hold; larger configs cannot allocate
    private static final long MAX_BYTE_ARRAY_ELEMENTS = (long) Integer.MAX_VALUE - 8L;

    private static final long UNINITIALIZED = -1L;

    // VARIABLES — the reserve itself. AtomicReference so the release is
    // a single allocation-free getAndSet(null): exactly one caller ever
    // observes the non-null array, every later call is a no-op
    private static final AtomicReference<byte[]> RESERVE = new AtomicReference<>();

    // VARIABLES — observability counters (stats command + tests);
    // allocation-free reads on every path
    private static final AtomicLong SUCCESSFUL_RELEASES = new AtomicLong(0L);
    private static volatile long CONFIGURED_RESERVE_BYTES = UNINITIALIZED;
    private static volatile boolean RESERVE_ALLOCATION_FAILED = false;
    private static volatile boolean INITIALIZE_ATTEMPTED = false;

    // CONSTRUCTORS — public only so the observability marker instance
    // can be registered as the keyed additional module; instances are
    // stateless, all behavior lives in the statics above
    public MemoryReserveModule(

    ) {
    }

    // INITIALIZE — called ONCE from CoreStarterModule right after the
    // basic modules are built. Idempotent: a repeated bootstrap in the
    // same JVM keeps the already-committed reserve (or the already-
    // recorded failure) — the reserve is a bootstrap-time commitment,
    // never re-negotiated at runtime. Never throws and never fails the
    // bootstrap: every failure path degrades to "no reserve".
    public static synchronized ProcessingResult<Boolean> initialize() {
        try {
            if (INITIALIZE_ATTEMPTED)
                return ProcessingResult.successWithoutOutput(
                    LogStatus.INFO,
                    "The emergency memory reserve was already initialized at bootstrap; the committed reserve is unchanged (restart required to reconfigure).",
                    true
                );

            INITIALIZE_ATTEMPTED = true;

            RuntimeResilienceConfigurationsModule configurations = ModuleManager.getRuntimeResilienceConfigurations();
            long configuredBytes = configurations == null ? 0L : configurations.RUNTIME_RESILIENCE_OOM_MEMORY_RESERVE_BYTES;

            // defensive clamp — the var builder already validates >= 0;
            // a foreign configurations module could still carry a
            // negative, which is treated as disabled rather than fatal
            if (configuredBytes < 0L)
                configuredBytes = 0L;

            CONFIGURED_RESERVE_BYTES = configuredBytes;

            // register the observability marker up-front so res-stats
            // reflects "initialize ran" even when the reserve is
            // disabled or the allocation failed; a registration failure
            // is logged but never fatal — the statics carry the reserve
            registerMarkerModule();

            if (configuredBytes == 0L) {
                ProcessingResult.success(
                    LogStatus.INFO,
                    "The emergency memory reserve is disabled [RUNTIME_RESILIENCE_OOM_MEMORY_RESERVE_BYTES=0]."
                );

                return ProcessingResult.successWithoutOutput(
                    LogStatus.INFO,
                    "The emergency memory reserve initialization completed; the reserve is disabled.",
                    true
                );
            }

            if (configuredBytes > MAX_BYTE_ARRAY_ELEMENTS) {
                RESERVE_ALLOCATION_FAILED = true;

                ProcessingResult.error(
                    LogStatus.ERROR,
                    "The emergency memory reserve of [" + configuredBytes + "] bytes cannot be allocated: the size exceeds the maximum byte array capacity. The runtime continues WITHOUT a reserve (degraded-but-running)."
                );

                return ProcessingResult.successWithoutOutput(
                    LogStatus.WARNING,
                    "The emergency memory reserve initialization completed without a reserve because the configured size cannot fit a byte array.",
                    true
                );
            }

            // C-13 sanity warning: a large-but-allocatable misconfig
            // would permanently burn heap — warn once, still allocate
            long maxHeapBytes = Runtime.getRuntime().maxMemory();
            if (configuredBytes > maxHeapBytes / MAX_HEAP_FRACTION_DENOMINATOR) {
                ProcessingResult.success(
                    LogStatus.WARNING,
                    "The emergency memory reserve of [" + configuredBytes + "] bytes consumes more than 25% of the max heap [" + maxHeapBytes + "] — likely misconfiguration. The reserve was still committed; verify RUNTIME_RESILIENCE_OOM_MEMORY_RESERVE_BYTES."
                );
            }

            try {
                RESERVE.set(new byte[(int) configuredBytes]);
            }
            catch (OutOfMemoryError allocationFailure) {
                // deliberate, documented exception to fail-fast: the
                // reserve is protective, not functional — continue
                // WITHOUT it rather than failing the bootstrap
                RESERVE_ALLOCATION_FAILED = true;

                ProcessingResult.error(
                    LogStatus.ERROR,
                    "The emergency memory reserve of [" + configuredBytes + "] bytes could not be allocated during bootstrap; the runtime continues WITHOUT a reserve (degraded-but-running).",
                    allocationFailure
                );

                return ProcessingResult.successWithoutOutput(
                    LogStatus.WARNING,
                    "The emergency memory reserve initialization completed without a reserve because the allocation failed.",
                    true
                );
            }

            ProcessingResult.success(
                LogStatus.INFO,
                "The emergency memory reserve of [" + configuredBytes + "] bytes was committed at bootstrap; it is released on the first caught OutOfMemoryError before the emergency report runs."
            );

            return ProcessingResult.successWithoutOutput(
                LogStatus.INFO,
                "The emergency memory reserve initialization completed.",
                true
            );
        }
        catch (Throwable t) {
            // never fail bootstrap over the protective reserve
            ProcessingResult.error(
                LogStatus.EXCEPTION,
                "Exception while initializing the emergency memory reserve; the runtime continues WITHOUT a reserve (degraded-but-running).",
                t
            );

            return ProcessingResult.successWithoutOutput(
                LogStatus.WARNING,
                "The emergency memory reserve initialization completed without a reserve because of an internal failure.",
                true
            );
        }
    }

    // RELEASE — called by RuntimeDegradedModeModule.reportOutOfMemory on
    // the first-detection path (after the degraded-state latch, before
    // any reporting allocation) and by the bootstrap rollback
    // compensation. Idempotent and allocation-free by contract: a single
    // volatile-free AtomicReference getAndSet(null) plus a counter
    // increment — NO ProcessingResult, no string building, no logging,
    // no registry lookup — so it is safe inside the OOM catch where
    // allocation may still fail (T-0002). The "release" is just
    // dropping the reference; GC reclaims the bytes under pressure.
    public static void releaseForEmergency() {
        byte[] held = RESERVE.getAndSet(null);

        if (held != null)
            SUCCESSFUL_RELEASES.incrementAndGet();
    }

    // TELEMETRY — allocation-free reads for the stats command and tests
    public static long getReserveBytes() {
        byte[] reserve = RESERVE.get();
        return reserve == null ? 0L : reserve.length;
    }

    public static boolean isReserveHeld() {
        return RESERVE.get() != null;
    }

    public static boolean isReserveReleased() {
        return SUCCESSFUL_RELEASES.get() > 0L;
    }

    // the configured size resolved at initialize() time; -1 while
    // initialize() has not run yet (UNINITIALIZED sentinel)
    public static long getConfiguredReserveBytes() {
        return CONFIGURED_RESERVE_BYTES;
    }

    public static boolean isReserveAllocationFailed() {
        return RESERVE_ALLOCATION_FAILED;
    }

    // TEST SEAMS — test-scoped only, not production API. The preallocated
    // array seam lets tests exercise the release path without allocating
    // the configured size; resetForTests clears every static so tests do
    // not fight committed-reserve state across classes
    public static void installReserveForTests(
        byte[] reserve
    ) {
        RESERVE.set(reserve);
    }

    static long fetchSuccessfulReleaseCount() {
        return SUCCESSFUL_RELEASES.get();
    }

    // identity probe for the idempotent-initialize test — exposes the
    // live array reference so assertSame can prove a repeated bootstrap
    // did NOT reallocate; test-scoped only
    static byte[] reserveArrayForTests() {
        return RESERVE.get();
    }

    public static synchronized void resetForTests() {
        RESERVE.set(null);
        SUCCESSFUL_RELEASES.set(0L);
        CONFIGURED_RESERVE_BYTES = UNINITIALIZED;
        RESERVE_ALLOCATION_FAILED = false;
        INITIALIZE_ATTEMPTED = false;

        try {
            ModuleManager.removeAdditionalModule(MODULE_KEY);
        }
        catch (Throwable _) {
        }
    }

    // INTERNAL — keyed additional-module registration for observability
    // only; the release path never resolves through the registry, so a
    // registration failure (locked registry, exhausted heap) is logged
    // and ignored
    private static void registerMarkerModule() {
        try {
            if (ModuleManager.existAdditionalModules(MODULE_KEY))
                return;

            ModuleManager.addAdditionalModule(MODULE_KEY, new MemoryReserveModule());
        }
        catch (Throwable t) {
            ProcessingResult.error(
                LogStatus.WARNING,
                "The memory reserve observability module could not be registered under [" + MODULE_KEY + "]; the reserve itself is unaffected.",
                t
            );
        }
    }
}
