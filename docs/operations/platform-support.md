# Platform support — `2.0.x` published line and `2.1.x` development line

Core is a Java 27 library for JVM applications. It is not a standalone application server and it does
not provide a separately verified operating-system distribution. This page describes what is verified,
what is merely possible, and what is not claimed for the current development artifact.

## Verification matrix

| Platform | Current status | Notes |
| --- | --- | --- |
| Linux, `ubuntu-latest`, Temurin Java 27 | Verified in repository CI | The CI workflow compiles and tests the library on Ubuntu with Java 27. |
| macOS and other Unix-like systems | Unverified; not claimed as supported | They may provide compatible `sh`/`stty`/`/dev/tty` facilities, but this repository does not CI-verify them. |
| Windows | Not claimed for platform-sensitive features | Basic library use may work when the enhanced terminal is not started, but Windows is not CI-verified and enhanced terminal raw mode is not supported by the current implementation. |
| Linux container | Same constraints as the host/runtime variables | Docker does not remove TTY, shell, filename, or filesystem requirements. |

“Verified” here means the repository's current automated build/test evidence. It is not a claim that
every Linux distribution, terminal emulator, shell, filesystem, container runtime, or security policy
was tested.

## Java and dependency platform

- Core classes are compiled for Java 27 (class-file version 71).
- The Maven build enforcer currently requires Java `[27,)` and Maven `[3.8,)` when building core
  itself.
- The library can be used without Spring Boot. Spring Boot integration is optional and limited to
  consumers that align with the documented Boot generation.
- No Java module-system `module-info.java` is provided. The JAR contains an automatic module name,
  but core is documented and tested primarily as a classpath library.

## Interactive terminal behavior

The enhanced terminal implementation is Unix-specific in the current source:

1. `ConsoleControllerModule` checks whether `System.console()` is attached.
2. Raw-mode operations are executed through a Unix shell command shaped as
   `sh -c "stty ... < /dev/tty"`.
3. The implementation saves the current `stty` mode, disables canonical input and echo, reads the
   terminal width through `stty size`, and restores the saved mode or `stty sane` during cleanup.

This design assumes a Unix-style shell, `stty`, and `/dev/tty`. It is not a Windows raw-mode
implementation.

### Simple-mode fallback

Terminal startup does not fail merely because enhanced console setup is unavailable. If no
interactive console is attached or raw-mode setup fails, `TerminalModule.start()` continues with plain
`System.in`/standard input handling instead of installing the console stream controller.

Simple mode is a degraded interaction mode:

- input uses normal cooked/console behavior rather than core-controlled raw mode;
- output is not erased/redrawn around the line being typed;
- concurrent application output can visually interleave with the prompt and input;
- protected line editing and output isolation are not claimed.

macOS and other Unix-like systems may implement the same `sh`/`stty`/`/dev/tty` mechanism, but this
repository does not verify them. Treat them as unverified rather than supported platforms.

Terminal progress rendering follows the same variables split: the interactive footer renderer
requires the installed enhanced console, the pre-terminal renderer produces best-effort transient
frames only when a real console is attached, and simple/non-TTY output emits only the final progress
`ProcessingResult` line. See [components/TerminalProgress.md](../core/terminal/TerminalProgress.md).

### Windows terminal caveat

Basic library use may work on Windows when the application does not start the interactive terminal.
The enhanced terminal is not supported on Windows by the current implementation because it directly
uses `sh`, `stty`, and `/dev/tty`. No Windows terminal parity claim is made.

## File-logging filenames and filesystem behavior

File logging is optional and disabled by default. The exact current run-folder behavior is part of
the platform contract because it uses literal filenames rather than platform-neutral placeholders:

- the base directory holds one app-session directory per run, named `<app-slug>-<yyyy.MM.dd>-<runIndex>`
  (the slug derives from `MAIN_MODULE_APP_NAME`, falling back to `app`);
- inside each app-session directory the active date-session is literally named `current-run`; if
  `current-run` already exists as a file or directory, the implementation probes `current-run-2`,
  `current-run-3`, and so on in order until a complete candidate path does not exist;
- during graceful shutdown the active directory is renamed to `yyyy.MM.dd-NN`, using the run start
  date and a sequence index allocated among the date-session siblings of its app-session directory;
- interrupted runs recovered on the next startup are renamed to `!yyyy.MM.dd-NN`; legacy `<run>`
  and `<run>-N` directories left by versions before the rename are recognized under the same rule
  and migrated to the `!` archive format;
- the index has at least two digits: `01` through `09` are zero-padded, while `10`, `99`, `100`, and
  later values use their plain wider decimal representation;
- normal and abnormal archive names share one date/index sequence;
- a run crossing midnight is archived under its start date;
- the supported output modes are `ALL_IN_ONE`, `PER_TYPE`, and `MIXED`.

The detailed behavior, rebuild semantics, and recovery constraints are documented in
[core/logging/FileLogging.md](../core/logging/FileLogging.md). This platform page intentionally does not
claim parity beyond those exact semantics.

The `current-run` name contains only portable characters, so it carries no platform-specific
filename restrictions — the earlier `<run>` spelling relied on angle brackets that are reserved in
ordinary Windows filenames, and the rename removed that caveat. Windows support remains governed by
the general unverified-platform caveat described above, not by the run-folder name.

Path permissions also matter on every platform: the process user must be able to create, write,
rename, and scan entries below `FILE_LOGGING_BASE_DIRECTORY`. Container volume ownership can affect
that behavior independently of the host operating system.

## Docker and TTY expectations

The `docker/java-27` compose template contains `tty: true` and `stdin_open: true`. Those settings are
intentional: they allow an attached Linux container session to provide the interactive input/TTY shape
needed by core's enhanced terminal path. They do not make the terminal available in every deployment
mode.

Operational consequences:

- `docker run -it` or an equivalent attached TTY session is the relevant shape for interactive
  terminal use;
- detached containers normally have no interactive TTY, so terminal startup falls back to simple or
  no-terminal behavior depending on how the consuming application uses input;
- container usage does not change the Unix-specific `sh`/`stty`/`/dev/tty` implementation;
- the compose template is for a consuming application JAR, not for core as a standalone server image.

## Out-of-memory behavior

Core has a bounded degraded mode — detection, one bounded emergency report,
observability shed, a memory-pressure state model, an emergency memory
reserve, and admission control — but it still cannot guarantee survival under
true heap exhaustion:

- the first caught `OutOfMemoryError` drives `LxDegradedModeInt`
  (`RuntimeDegradedModeControllerModule`) to `RuntimeDegradedState.EMERGENCY`;
  `ModuleManager.isOutOfMemoryDetected()` is now derived as `state != NORMAL`,
  so PRESSURE sheds identically to EMERGENCY, and the flag is exposed on the
  runtime-status surface (`$ rtm-stats` / `CoreRuntimeStatus.OUT_OF_MEMORY_DETECTED`);
- the degraded model is `NORMAL → PRESSURE → EMERGENCY` with epoch-guarded
  graded recovery: a bounded heap-probe daemon is the sole automatic PRESSURE
  producer (`RUNTIME_RESILIENCE_PRESSURE_HEAP_PERCENT`, default 85% used),
  `RuntimeDegradedModeModule.reportOutOfMemory` emits exactly one quiet
  `EXCEPTION` `ProcessingResult` carrying the stack trace per EMERGENCY entry,
  every later OOM returns a preallocated fallback result, and a secondary
  failure inside the report itself falls back to a constant `System.err` line —
  reporting can never allocate unboundedly or die silently. Downward
  transitions require `RUNTIME_RESILIENCE_RECOVERY_PROBE_COUNT` (default 3)
  consecutive qualifying samples below
  `RUNTIME_RESILIENCE_RECOVERY_HEAP_THRESHOLD_PERCENT` (default 70%) and are
  refused while the lifecycle is shutting down — degraded state never clears
  automatically during shutdown;
- `MemoryReserveModule` commits a preallocated emergency reserve
  (`RUNTIME_RESILIENCE_OOM_MEMORY_RESERVE_BYTES`, default 4 MiB, `0` disables)
  once at bootstrap and releases it exactly once on the first OOM, on
  bootstrap rollback, and on controller teardown — NOT reloadable, restart
  required;
- `DefaultAdmissionPolicyModule` (`LxAdmissionPolicyInt`) rejects or
  bounded-defers new workloads, terminal commands, and input lines under
  PRESSURE/EMERGENCY and once the lifecycle stops accepting work, while the
  control-plane allowlist (`gc`, `*-stats`, shutdown/help) stays reachable —
  see [core/execution/admission-control.md](../core/execution/admission-control.md);
- `catch (OutOfMemoryError)` is wired ahead of the existing `catch (Throwable)`/`catch
  (Exception)` sites on the execution hot paths (worker-pool body, task-run support,
  processor adapter dispatch, terminal command loop, `$ gc`) so counters, permits and
  exactly-once terminal claims still release through the existing `finally` discipline;
- once degraded, shed guards skip non-essential allocations: the
  `ExecutionTaskLogSupport.emit*` observability bridge, every `PerfMetricsFacade.record*`
  method, and progress-session creation return early on a single volatile read — no logging,
  no allocation. Cleanup-oriented facade methods (`requestCleanup`, `sweepTempResources`)
  deliberately keep working.

The emergency report path is bounded but not allocation-free, engine work
continues after an OOM, and under true heap exhaustion even the bounded
report path can still fail. Operators who prefer fail-fast
semantics should run the JVM with `-XX:+ExitOnOutOfMemoryError`; for post-mortem analysis
add `-XX:+HeapDumpOnOutOfMemoryError` (optionally `-XX:HeapDumpPath=<path>`).
`$ res-stats` prints the live degraded state, every effective
`RUNTIME_RESILIENCE_*` knob, the reserve held/released state, and the
admission/log-saturation counters.

## No parity claim

This initiative does not add Windows or macOS CI and does not redesign filenames, raw-mode terminal
handling, path separators, permissions, signal behavior, or filesystem semantics. Do not infer
feature parity from the fact that core is a JVM library. Future platform support must be verified and
documented separately.
**Last verified:** 2.1.0-SNAPSHOT — 2027-01-01
