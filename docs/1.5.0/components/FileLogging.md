# File logging

Since 1.5.0 core can persist `ProcessingResult` output to run-specific log files. File logging is
disabled by default and requires an explicit base directory when enabled.

## Configuration

```bash
FILE_LOGGING_ENABLED=true
FILE_LOGGING_BASE_DIRECTORY=/srv/docker-fs/conts/nets/infra-net-01/infra-plane/logs
FILE_LOGGING_MODE=ALL_IN_ONE
FILE_LOGGING_ALL_IN_ONE_FILE_NAME=core.log

FILE_LOGGING_INFO_OUT_PUT=false
FILE_LOGGING_MESSAGE_OUT_PUT=true
FILE_LOGGING_SECURITY_OUT_PUT=true
FILE_LOGGING_WARNING_OUT_PUT=true
FILE_LOGGING_ERROR_OUT_PUT=true
FILE_LOGGING_EXCEPTION_OUT_PUT=true
```

`FILE_LOGGING_MODE` supports:

- `ALL_IN_ONE` — every enabled status is written to `FILE_LOGGING_ALL_IN_ONE_FILE_NAME`;
- `PER_TYPE` — every enabled status is written to a separate lowercase file such as `message.log`,
  `warning.log`, `error.log`, or `exception.log`.

The file-output toggles are independent from the console `INFO_OUT_PUT`-style toggles. For example,
`INFO` can be written to a file even when it is muted in the console.

## Run-folder lifecycle

When file logging starts, core creates a folder below the configured base directory:

```text
running-2026.12.08-10:00:00
```

During graceful shutdown the folder is renamed to:

```text
2026.12.08-10:00:00-2026.12.08-10:56:00
```

If the process crashes or is killed before the rename, the `running-` prefix remains. On the next
startup, before creating the new run folder, core renames every interrupted run folder to:

```text
!2026.12.08-10:00:00-unknown
```

The leading `!` marks the run as abnormal. The end time is intentionally `unknown`; core does not
guess it from file content or file-modification time.

If two folder names collide, core appends `-2`, `-3`, and so on. A base directory must belong to one
application instance; otherwise one instance can interpret another instance's active `running-`
folder as an interrupted run.

## Output behavior

- Files are created lazily when the first enabled entry of the corresponding type is written.
- Writers flush after every entry so crash investigation keeps as much evidence as possible.
- Console color control sequences are removed from file entries.
- File output uses the same synchronized `LogOutput` boundary as console output, so entries are not
  interleaved inside one write operation.
- `FileLogSink` never reports its own write failures through `ProcessingResult`; that would recurse
  back into logging. It reports the first failure directly to standard error instead.
- `$ rebuild-conf` applies output-toggle changes in the active sink without changing the run folder.
  Lifecycle changes such as enabling/disabling file logging or changing its base directory restart
  file logging; unchanged rebuilds keep the current run folder.

File logging starts after its configuration has been built. A small number of very early bootstrap
messages required to discover that configuration can therefore appear only in the console.

## Module structure

- `FileLoggingConfigurations` — immutable configuration state and safe defaults;
- `FileLoggingConfigurationsBuilder` — environment parsing and validation;
- `FileLoggingController` — run-folder creation, recovery, shutdown rename, and lifecycle;
- `FileLogSink` — status filtering, lazy writers, all-in-one/per-type file selection;
- `ConsoleLogSink` — existing console output as an explicit sink module;
- `LogOutput` — synchronized fan-out boundary.
