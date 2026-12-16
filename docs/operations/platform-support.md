# Platform support — `2.0.0-beta-01-SNAPSHOT`

Core is a Java 21 library for JVM applications. It is not a standalone application server and it does
not provide a separately verified operating-system distribution. This page describes what is verified,
what is merely possible, and what is not claimed for the current development artifact.

## Verification matrix

| Platform | Current status | Notes |
| --- | --- | --- |
| Linux, `ubuntu-latest`, Temurin Java 21 | Verified in repository CI | The CI workflow compiles and tests the library on Ubuntu with Java 21. |
| macOS and other Unix-like systems | Unverified; not claimed as supported | They may provide compatible `sh`/`stty`/`/dev/tty` facilities, but this repository does not CI-verify them. |
| Windows | Not claimed for platform-sensitive features | Basic library use may work when the enhanced terminal is not started, but Windows is not CI-verified and enhanced terminal raw mode is not supported by the current implementation. |
| Linux container | Same constraints as the host/runtime environment | Docker does not remove TTY, shell, filename, or filesystem requirements. |

“Verified” here means the repository's current automated build/test evidence. It is not a claim that
every Linux distribution, terminal emulator, shell, filesystem, container runtime, or security policy
was tested.

## Java and dependency platform

- Core classes are compiled for Java 21.
- The Maven build enforcer currently requires Java `[21,22)` and Maven `[3.8,)` when building core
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

Terminal progress rendering follows the same environment split: the interactive footer renderer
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

- the base directory holds one app-session directory per run, named `<app-slug>-<yyyy.MM.dd-HHmmss>`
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

The `docker/java-21` compose template contains `tty: true` and `stdin_open: true`. Those settings are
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

Core has a minimal, honest OOM cut — detection, one bounded emergency report, and
observability shed — not a full degraded mode:

- the first caught `OutOfMemoryError` flips `ModuleManager.isOutOfMemoryDetected()`; the flag
  is exposed on the runtime-status surface (`$ rtm-stats` /
  `CoreRuntimeStatus.OUT_OF_MEMORY_DETECTED`);
- `RuntimeDegradedModeModule.reportOutOfMemory` emits exactly one quiet `EXCEPTION`
  `ProcessingResult` carrying the stack trace; every later OOM returns a preallocated fallback
  result, and a secondary failure inside the report itself falls back to a constant
  `System.err` line — reporting can never allocate unboundedly or die silently;
- `catch (OutOfMemoryError)` is wired ahead of the existing `catch (Throwable)`/`catch
  (Exception)` sites on the execution hot paths (worker-pool body, task-run support,
  processor adapter dispatch, terminal command loop, `$ gc`) so counters, permits and
  exactly-once terminal claims still release through the existing `finally` discipline;
- once degraded, shed guards skip non-essential allocations: the
  `ExecutionTaskLogSupport.emit*` observability bridge, every `PerfMetricsFacade.record*`
  method, and progress-session creation return early on a single volatile read — no logging,
  no allocation. Cleanup-oriented facade methods (`requestCleanup`, `sweepTempResources`)
  deliberately keep working.

Core cannot guarantee survival under true heap exhaustion: the emergency report path is
bounded but not allocation-free, engine work continues after an OOM, and there is no memory
reserve or admission freeze (that program is deferred). Operators who prefer fail-fast
semantics should run the JVM with `-XX:+ExitOnOutOfMemoryError`; for post-mortem analysis
add `-XX:+HeapDumpOnOutOfMemoryError` (optionally `-XX:HeapDumpPath=<path>`).

## No parity claim

This initiative does not add Windows or macOS CI and does not redesign filenames, raw-mode terminal
handling, path separators, permissions, signal behavior, or filesystem semantics. Do not infer
feature parity from the fact that core is a JVM library. Future platform support must be verified and
documented separately.
**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
