# Review — STEP E9 (docker-images doc comments)

- Step: E9 (docs/comment update)
- Review round: 1
- Date: 2026-12-15
- Reviewer: independent reviewer subagent (did not write this code)
- Verdict: **CHANGES_REQUESTED**

## Evidence inspected

- Repository: `/home/main/Projects/Repositories/own/other/docker-images`, branch `dev`.
- `git status --short`, `git diff --name-only`, `git diff --numstat`: only
  `java-21/README.md` and `java-21/core-env/debugging.env` are modified; no
  untracked files were reported.
- Full `git diff` for both files inspected line-by-line.
- `git diff --check`: clean (no whitespace errors).
- Reviewer byte check: both files use LF only and have no trailing-whitespace
  lines.
- Repository grep for `<run>`, `current-run`, `run directory`, and
  `run-specific`: only the two intended files contain the updated wording; the
  remaining `<run>` mention is the intentional legacy-recovery note in
  `java-21/README.md:86`.
- Core implementation checked read-only in
  `/home/main/Projects/Repositories/own/sdks/core`:
  - `core/src/main/java/io/github/dp3510/core/tools/debugging/FileLoggingController.java`
    — `RUN_FOLDER_NAME="current-run"` and `LEGACY_RUN_FOLDER_NAME="<run>"`
    (lines 21–22); active run creation and collision fallback (lines 102–109,
    347–360); interrupted-run recovery recognizes both current and legacy names
    (lines 153–186); archived names are `yyyy.MM.dd-NN` normally and
    `!yyyy.MM.dd-NN` for interrupted runs (lines 265–280); graceful shutdown
    renames through `renameRunDirectoryForFinish()` (lines 390–430).
  - `core/src/test/java/io/github/dp3510/core/tools/debugging/FileLoggingIntegrationTest.java`
    — verifies `current-run`, `current-run-2`, legacy `<run>`, and `<run>-3`
    recovery/archive behavior (lines 148–250).
  - `docs/1.5.0/components/FileLogging.md` — canonical contract: graceful
    archive name is `yyyy.MM.dd-NN`; interrupted archive name is
    `!yyyy.MM.dd-NN`; folder names intentionally do **not** contain an end time
    (lines 77–113).
  - `FileLoggingController.java:118-124` and
    `TerminalSessionCaptureController.java:194` — terminal session capture
    writes `FILE_LOGGING_TERMINAL_SESSION_FILE_NAME` inside the active run
    directory.
- `java-21/core-env/debugging.env:25-27` comment wording checked against the
  terminal-capture implementation and the mirrored core example
  `docker/java-21/core-env/debugging.env.example:25-27`.

## Findings

### Blocking

1. **`java-21/README.md:84-87` still documents a stale file-logging archive
   contract.** The new text says graceful shutdown renames the folder "to a
   timestamped name" and that interrupted runs are "marked with a leading `!`
   and an `unknown` end time." The current core contract is different:
   - graceful shutdown archives to `yyyy.MM.dd-NN` (start date plus sequence
     index; no time-of-day/end-time component);
   - interrupted `current-run`/`current-run-N` and legacy `<run>`/`<run>-N`
     folders are moved on startup to `!yyyy.MM.dd-NN`;
   - the leading `!` is the abnormal marker, and no `unknown` end-time marker
     exists in the folder name or archive contract.

   The legacy `<run>` recovery note itself is substantively correct, but it is
   bundled into an inaccurate sentence. Required fix: rewrite the paragraph to
   match `docs/1.5.0/components/FileLogging.md`, for example: active folder is
   `current-run` (or `current-run-N` on collision), graceful shutdown archives
   to `yyyy.MM.dd-NN`, and interrupted current/legacy run folders are recovered
   as `!yyyy.MM.dd-NN`.

### Non-blocking observations

- `java-21/core-env/debugging.env:26` says the session file is inside the
  `` `current-run` `` directory. On collision the active directory can be
  `current-run-N`, but this shorthand matches the plan wording and the core
  example/docs; no change required for this step.
- The README's singular "the `current-run` folder" is acceptable shorthand for
  the canonical active name, though the required rewrite can optionally mention
  `current-run-N` collision folders for precision.

## Verification evidence produced by this reviewer

All evidence above was produced by the reviewer in this session: git diff/status
inspection, whitespace/encoding check, repository grep, and read-only inspection
of the core implementation/docs/tests. No build or test run was needed because
the step changes only Markdown prose and an env-file comment.

## Re-review requirement

Yes — one focused re-review of the corrected `java-21/README.md` file-logging
paragraph is sufficient. The `debugging.env` comment and scope checks already
passed.

---

## Re-review — round 2 (2026-12-15)

- Reviewer: independent reviewer subagent (did not write this code)
- Verdict: **APPROVED**

### Evidence inspected

- `git diff java-21/README.md`: only the file-logging paragraph (lines 84–88) changed; new text
  documents active folder `current-run`/`current-run-N`, graceful archive `yyyy.MM.dd-NN`,
  interrupted/legacy recovery archived as `!yyyy.MM.dd-NN` with `!` as the abnormal marker, and
  no end-time component — matching the requested fix.
- `git status --short`: still only `java-21/README.md` and `java-21/core-env/debugging.env`
  modified; no new files, nothing outside approved scope. `git diff --check` clean.
- Read-only re-check against core implementation
  `/home/main/Projects/Repositories/own/sdks/core`:
  - `FileLoggingController.java` — `RUN_FOLDER_NAME="current-run"`,
    `LEGACY_RUN_FOLDER_NAME="<run>"` (lines 21–22); unique active path `fetchUniquePath`
    (lines ~105–109); interrupted recovery `recoverInterruptedRuns`/`isActiveRunDirectoryName`
    recognizes current and legacy names (lines 153–186); `fetchUniqueArchivedPath` produces
    `!`-prefixed names for interrupted runs and plain names for graceful ones (lines ~265–280);
    `renameRunDirectoryForFinish` archives on graceful shutdown (lines ~390–430).
  - `docs/1.5.0/components/FileLogging.md:77-113` — canonical contract confirms `yyyy.MM.dd-NN`
    graceful archive, `!yyyy.MM.dd-NN` abnormal archive, `current-run-N` collision names, and
    that end time is intentionally not embedded.

### Findings

- Blocking finding from round 1 is resolved: the stale "timestamped name" / "unknown end time"
  wording is gone; the paragraph now states the actual contract.
- Non-blocking shorthand retained: "legacy `<run>` folders" omits the `<run>-N` collision variants,
  consistent with the core docs phrasing; no change required.

### Verdict basis

Paragraph matches actual `FileLoggingController` behavior and canonical docs; scope unchanged.
