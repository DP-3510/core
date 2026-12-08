# File logging

Since 1.5.0, core can persist `ProcessingResult` output to run-specific log files. File logging is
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

- `ALL_IN_ONE` — entries with enabled statuses and entries without a status are written to
  `FILE_LOGGING_ALL_IN_ONE_FILE_NAME`;
- `PER_TYPE` — entries with enabled statuses are written to separate lowercase files such as
  `message.log`, `warning.log`, `error.log`, or `exception.log`; entries without a status are written
  only to `FILE_LOGGING_ALL_IN_ONE_FILE_NAME`;
- `MIXED` — entries with enabled statuses are written both to their per-type files and to
  `FILE_LOGGING_ALL_IN_ONE_FILE_NAME`; entries without a status are written only to
  `FILE_LOGGING_ALL_IN_ONE_FILE_NAME`.

The file-output toggles are independent from the console `INFO_OUT_PUT`-style toggles. For example,
`INFO` can be written to a file even when it is muted in the console.

## Run-folder lifecycle

When file logging starts, core creates a folder below the configured base directory:

```text
<run>
```

The angle brackets are part of the folder name. Quote or escape them in shell commands, for example:

```bash
cd '<run>'
```

During graceful shutdown the folder is renamed to the run start date plus a sequence index:

```text
2026.12.08-01
```

The date format is `yyyy.MM.dd`; hours, minutes, seconds, and the shutdown end time are intentionally
not embedded in folder names. The sequence index has at least two digits (`01`, `02`, ..., `99`,
then `100`) and is allocated separately for each date. Normal and abnormal runs of the same date share
one sequence, so core never allocates `2026.12.08-01` when `!2026.12.08-01` already exists, or vice
versa. A run that crosses midnight is archived under its start date.

If the process crashes or is killed before the rename, a `<run>` folder or one of its numbered
collision variants remains. On the next startup, before creating the new run folder, core renames
every interrupted run folder to the same date/index format with a leading `!`:

```text
!2026.12.08-02
```

The leading `!` marks the run as abnormal. Its date is derived from the folder creation time. If the
creation time is unavailable, core falls back to the folder's last-modified time and then to the
current date. Core does not parse file content for this date, and folder names no longer contain an end time.

If the active folder name collides, core uses `<run>-2`, `<run>-3`, and so on. A base directory must
belong to one application instance; otherwise one instance can interpret another instance's active
`<run>` folder as an interrupted run.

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
- When another configuration module fails during `$ rebuild-conf`, a successfully rebuilt file-logging
  configuration is still applied to the active sink. This keeps the emission gate and the sink gate
  consistent while the rebuild failure itself is still reported as failed.

File logging starts after its configuration has been built. A small number of very early bootstrap
messages required to discover that configuration can therefore appear only in the console.

## Module structure

- `FileLoggingConfigurations` — immutable configuration state and safe defaults;
- `FileLoggingConfigurationsBuilder` — environment parsing and validation;
- `FileLoggingController` — run-folder creation, recovery, shutdown rename, and lifecycle;
- `FileLogSink` — status filtering, lazy writers, all-in-one/per-type/mixed file selection;
- `ConsoleLogSink` — existing console output as an explicit sink module;
- `LogOutput` — synchronized fan-out boundary.
