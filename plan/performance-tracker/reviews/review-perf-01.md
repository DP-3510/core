# Review — perf-01

- step id: perf-01
- stage: implementation
- review round: 1
- date: 2026-12-13
- reviewer: independent review subagent

## Verdict

APPROVED

## Scope reviewed

- `core/src/main/java/io/github/dp3510/core/tools/performance/PerformanceMetrics.java`
  (new file, sole artifact of the step — `git status` shows only the new
  `tools/performance/` directory as untracked on branch `dev`; no scope creep,
  no stray edits to files owned by other steps).
- Criteria checked against `PLAN.md` step perf-01 acceptance,
  `sections/design.md` §1, and the mandated pattern source
  `main/CoreRuntimeStatus.java`.

## Evidence inspected / produced

Produced by this reviewer (fresh, not reused):

1. `mvn -B -ntp -f core/pom.xml -q -DskipTests compile` run from the repo
   root — BUILD SUCCESS (exit 0). Confirmed output class at
   `core/target/classes/io/github/dp3510/core/tools/performance/PerformanceMetrics.class`
   — package `io.github.dp3510.core.tools.performance`, class/file name match.
2. Runtime capture check: compiled and ran a small harness against
   `core/target/classes` calling `PerformanceMetrics.capture()`. Output:
   `CAPTURED_AT=2026-12-13T00:46:13.716...+01:00[Europe/Rome]`,
   `HEAP_USED=3196672 COMM=253755392 MAX=3999268864 PCT=0.0799`,
   `NONHEAP_USED=4225888 COMM=9371648`, `GC=0/0ms`,
   `THREADS=6 daemon=5 peak=6`, `UP=76 START=1797119173689
   VM=OpenJDK 64-Bit Server VM`, `SYSLOAD=4.46 PROCS=16 PCPU=0.0 SCPU=0.0`.
   Every field populated with sane live values — the "fully populated
   snapshot on a running JVM" criterion is verified, not just inferred.
3. Static style scan: no tabs, no lambdas/method-refs, no `var`, no
   `Optional`, no enhanced-for, no Javadoc, no `throws`.
4. Line-by-line read of the file against `CoreRuntimeStatus` and the
   DP-3510 style rule; cross-checked the import-header convention against
   `tools/progress/TerminalProgressLineBuilder.java` (identical
   `// java` `// mvn` `// own` section shape — `// core`/`// sdk` sections
   are not used inside core's own sources, consistent with the pattern).

## Findings by severity

Blocking findings: none.

Checklist results:

1. Acceptance — fields. All required fields present as `public final`
   UPPER_SNAKE members and populated in the private constructor:
   `HEAP_USED_BYTES`/`HEAP_COMMITTED_BYTES`/`HEAP_MAX_BYTES`/`HEAP_USED_PERCENT`,
   `NON_HEAP_USED_BYTES`/`NON_HEAP_COMMITTED_BYTES`,
   `GC_COLLECTION_COUNT`/`GC_COLLECTION_TIME_MS`,
   `THREAD_COUNT`/`DAEMON_THREAD_COUNT`/`PEAK_THREAD_COUNT`,
   `UPTIME_MS`/`START_TIME_MS`/`VM_NAME`,
   `SYSTEM_LOAD_AVERAGE`, `AVAILABLE_PROCESSORS`,
   `PROCESS_CPU_LOAD`, `SYSTEM_CPU_LOAD`, `CAPTURED_AT` (`ZonedDateTime`).
   Matches `design.md` §1 exactly.
2. Acceptance — compile. `mvn -B -ntp -f core/pom.xml -q -DskipTests compile`
   passes (reviewer-run, exit 0).
3. Guards — `HEAP_USED_PERCENT` uses `HEAP_MAX_BYTES > 0 ? ... : 0.0`,
   safe for `max <= 0` (line 55-56). `com.sun.management.OperatingSystemMXBean`
   is referenced ONLY inside an `instanceof` guard (line 97-102); negative or
   NaN CPU loads fall back to `-1.0` via `sanitizeCpuLoad` (lines 114-121).
   GC count/time guard `> 0` before summing, handling MXBean `-1` returns.
4. DP-3510 style — conformant: import header `// java` `// mvn` `// own`;
   4-space indent; parameters one-per-line with `) {` on its own line
   (`sanitizeCpuLoad`); UPPER CASE section comments in the mandated order
   (`// VARIABLES` -> `// CONSTRUCTORS` -> `// IMPL` -> `// TOOLS`; getters/
   validators correctly absent — public-final-field immutable snapshot, same
   as `CoreRuntimeStatus`); indexed `for` loop; grouped blank lines between
   related field pairs; `final class`; private constructor + static
   `capture()`.
5. Pattern fidelity — mirrors `CoreRuntimeStatus.capture()` structure
   faithfully: immutable snapshot, all fields assigned in constructor,
   `capture()` = `new PerformanceMetrics()`.

## Non-blocking observations

1. Design §1 prose says `GarbageCollectorMXBean[]`; the implementation
   iterates the `List<GarbageCollectorMXBean>` returned by
   `ManagementFactory`. Functionally identical contract; prose-level
   detail only. No change needed.
2. No `ProcessingResult`/logging inside `capture()` or the constructor.
   This mirrors the mandated pattern source `CoreRuntimeStatus`, which is
   also silent, and falls within the narrow exceptions to the
   `ProcessingResult` rule (getter-like accessor / pure snapshot
   construction). Acceptable as-is; the consuming steps (perf-03/perf-04)
   will log at their own level.
3. `SYSTEM_LOAD_AVERAGE` is passed through unsanitized (native `-1.0`
   when unavailable). `design.md` only requires the `-1.0` fallback for
   the two CPU-load fields, so this is within spec; downstream display
   code (perf-03) should treat `-1.0` as "n/a" for all three fields.

## Re-review requirement

None. Step is approved; no correction loop needed. Next action:
orchestrator may proceed to perf-02 (footer metrics layer).
