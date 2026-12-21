# Section — Docs updates (secondary pages), verification additions, and publication plan

Scope: documentation changes under `docs/1.5.0/` and `README.md` NOT owned by
`docs-progress-capture` (`sections/steps-core.md`), verification of the docker expectations docs,
and the commit/push plan for this initiative.

**Ownership boundary (critic F2/F4 resolution):** `docs-progress-capture` (steps-core) is the
SINGLE owner of `docs/1.5.0/components/TerminalProgress.md` and
`docs/1.5.0/components/FileLogging.md` — it documents the full-width line, the direct final
println + stats-only `ProcessingResult`, the `terminal-session.log` mirror semantics, and names
the two new env vars. NO step in this section touches those two files. This section owns every
OTHER doc that describes the changed behavior.

## Evidence base

- Research: `research/terminal-io-logging.md` (capture gaps and wrapper analysis).
- Core design sections: `sections/core-progress-line.md`, `sections/terminal-session-capture.md`
  (§4 env surface: `FILE_LOGGING_TERMINAL_CAPTURE` boolean default `true`,
  `FILE_LOGGING_TERMINAL_SESSION_FILE_NAME` string default `"terminal-session.log"`;
  §5 verbatim-input secrets decision; §8 security notes).
- Canonical steps: `sections/steps-core.md`.
- Docs currently describing contracts this initiative changes (all OUTSIDE the two
  steps-core-owned files):
  - `docs/1.5.0/terminal/README.md:213-215` — "only the single final colored
    `ProcessingResult` line is printed" (simple mode); progress section ~lines 203-224.
  - `docs/1.5.0/usage/terminal.md:54-58` — same final-output phrasing.
  - `docs/1.5.0/getting-started.md:82-84` — bootstrap progress "final colored
    `ProcessingResult` line in non-interactive output".
  - `docs/1.5.0/known-issues.md:74-77` — "live frames bypass file logging" and "single final
    colored `ProcessingResult` line" bullets.
  - `README.md:61` — already updated for `38.46 %` in the worktree; verify final wording.
  - `docs/1.5.0/components/LogOutput.md:30-32` — "`printCommandOutput` ... does not write the
    block to file logging". With session capture, `printCommandOutput` flows through `System.out`
    → capture wrapper → `terminal-session.log` (a file log). The claim needs precise rewording:
    it never reaches `FileLogSink`/status files, but IS mirrored to the session file when capture
    is active.
  - `docs/1.5.0/components/TerminalInputStream.md`, `docs/1.5.0/components/ConsoleController.md`,
    `docs/1.5.0/architecture/README.md` (~lines 86-90 bootstrap progress paragraph) — verify-only;
    update only if a stated behavior actually changed.
  - `docs/1.5.0/arguments/README.md` (~lines 80-90 file-logging table) + new pages under
    `docs/1.5.0/arguments/file-logging/` for the two new env vars. Existing per-var page pattern:
    see `FILE_LOGGING_MODE.md` / `FILE_LOGGING_ALL_IN_ONE_FILE_NAME.md` (front matter: name,
    type, default, semantics, example `export`, related links).
- Worktree state at planning time (2026-12-12): uncommitted changes already exist for the
  `NN.NN %` percent-format part — `TerminalProgressLineBuilder.java`, `TerminalProgress.java`,
  four test files, `README.md`, `TerminalProgress.md`, `terminal/README.md`, `usage/terminal.md`.
  Steps below VERIFY and finish wording; they do not redo finished edits.

## Docs decisions

### A. Secondary progress/final-output pages (step `docs-progress-secondary`)

Update the "final output" phrasing in `terminal/README.md`, `usage/terminal.md`,
`getting-started.md`, `known-issues.md`, and verify `README.md` so every page states:

- the progress line fills the full detected terminal width;
- the final bar is printed directly as a single line (not carried inside the
  `ProcessingResult` message — the result becomes stats-only);
- percent format `NN.NN %` (two decimals resolved from step counters);
- "live frames bypass file logging" claims are re-checked against the IMPLEMENTED capture
  behavior: live footer frames may now appear in `terminal-session.log` (sanitized); only the
  steps-core-owned pages may state the authoritative contract — these pages should defer to
  `../components/TerminalProgress.md` / `FileLogging.md` rather than re-specify.

### B. Capture-related secondary pages (step `docs-capture-secondary`)

- `docs/1.5.0/components/LogOutput.md` (~lines 30-32): rewrite the `printCommandOutput` note —
  still true that it bypasses `SINK`/`FILE_SINK` (no status-file entry), but when terminal
  session capture is active the bytes ARE mirrored into `terminal-session.log` via the
  `System.out` wrapper. Point to `FileLogging.md` for the authoritative description.
- `docs/1.5.0/components/TerminalInputStream.md`, `docs/1.5.0/components/ConsoleController.md`,
  `docs/1.5.0/architecture/README.md`: verify-only pass; edit only stale statements.

### C. Arguments contract pages for the new env vars (step `docs-arguments-env-vars`)

- NEW `docs/1.5.0/arguments/file-logging/FILE_LOGGING_TERMINAL_CAPTURE.md` — boolean, default
  `true`; when file logging is enabled, mirrors ALL console output and ALL submitted user input
  (commands, interactive answers, invalid input) into `FILE_LOGGING_TERMINAL_SESSION_FILE_NAME`
  inside the run directory; verbatim capture includes secrets typed into interactive commands —
  opt out with `false`; changing it forces the file-logging restart path via `$ rebuild-conf`.
- NEW `docs/1.5.0/arguments/file-logging/FILE_LOGGING_TERMINAL_SESSION_FILE_NAME.md` — string,
  default `terminal-session.log`; same file-name rules as
  `FILE_LOGGING_ALL_IN_ONE_FILE_NAME` (non-empty, no path separators).
- `docs/1.5.0/arguments/README.md` — add both rows to the file-logging table after
  `FILE_LOGGING_EXCEPTION_OUT_PUT` (~line 89), same `| Variable | Default | File |` format.
- Page content must match `terminal-session-capture.md` §4/§5/§8 exactly (defaults, verbatim
  secrets decision, ANSI-stripped mirror, best-effort failure policy).

### D. Docker/env docs — verify-only

- `docs/1.5.0/integration/docker-java-21.md` and `expl/docker/java-21-template-expectations.md`:
  neither enumerates env vars; expected NO edits. Step `expl-expectations-verify` confirms.

## Verification plan additions (docs/config/expl)

Exact commands (repo: `/home/main/Projects/Repositories/own/sdks/core`, Maven, Java 21):

- Code verification owned by steps-core: `cd core && mvn test`; targeted lists in
  `steps-core.md` "Verification plan (core)".
- Docs/config verification (this scope):
  - `grep -rn 'root@' docker/ docs/ expl/ README.md` → expect zero hits after the
    `infr.env.example` fix.
  - `grep -n 'FILE_LOGGING_MODE' docker/java-21/core-env/debugging.env.example` → shows
    `ALL_IN_ONE / PER_TYPE / MIXED`.
  - `grep -n 'FILE_LOGGING_TERMINAL' docker/java-21/core-env/debugging.env.example` → shows BOTH
    new vars (acceptance for `docker-env-session-vars`).
  - `grep -rn 'VAULT_TLS_VERSION' docker/ docs/ expl/` → expect zero hits after removal.
  - `grep -rn '38%' docs/ README.md` → expect zero hits (stale integer-percent examples).
  - `grep -rn 'bypass file logging\|never reaches log files\|console-only' docs/1.5.0/` → each hit
    re-validated; `LogOutput.md`/`FileLogging.md` wording must match implemented capture.
  - `grep -rn 'final colored .ProcessingResult\|ProcessingResult.*line' docs/1.5.0/terminal/README.md docs/1.5.0/usage/terminal.md docs/1.5.0/getting-started.md docs/1.5.0/known-issues.md` → confirm direct-print wording.
  - `grep -n 'FILE_LOGGING_TERMINAL' docs/1.5.0/arguments/README.md docs/1.5.0/arguments/file-logging/` → both vars listed with contract pages.
  - Manual: `git diff docker/java-21/` reviewed against
    `expl/docker/java-21-template-expectations.md` copy instructions (still valid).
- docker-images repo (if approved): same greps under
  `/home/main/Projects/Repositories/own/other/docker-images/java-21/`.

## Publication plan (core repo, branch `dev`)

Core version stays UNCHANGED (no `pom.xml`/`MainConfigurations.CORE_VERSION` bump — non-goal).
House rule: split commits by concern; progress-line and session-capture are independent features
with disjoint files (critic F5) — they get SEPARATE implementation commits.

Ordered commit split on `dev` (earlier commits provide what later ones describe/test/document):

1. **impl-progress** — `progress-full-width-line` (TerminalProgressLineBuilder,
   TerminalFooterLineValidator, TerminalProgress).
2. **impl-capture-config** — `file-logging-config-surface` +
   `terminal-session-capture-controller` (config fields/builder + new capture controller class).
3. **impl-capture-wiring** — `file-logging-lifecycle-wiring` + `terminal-io-capture-hooks`
   (FileLoggingController wiring + ConsoleController/footer/Terminal hooks).
4. **tests-progress** — `tests-progress-line`.
5. **tests-capture** — `tests-session-capture`.
6. **docs-progress** — `docs-progress-capture` (steps-core: TerminalProgress.md +
   FileLogging.md) + `docs-progress-secondary` (this section).
7. **docs-capture** — `docs-capture-secondary` + `docs-arguments-env-vars` (this section).
8. **docker-config** — `docker-env-template-sync` + `docker-env-session-vars`
   (`docker/java-21/**` only). Last: lowest-risk mechanical change; also the only commit that
   must wait for `file-logging-config-surface` semantics to be final (env names/defaults).

Notes:
- Commits 2-3 could merge into one capture commit if review prefers; the split above mirrors the
  natural "new module, then wiring" boundary.
- `tests-session-capture` also updates `FileLoggingIntegrationTest.java` call sites broken by the
  constructor change in commit 2 (critic F3) — test compile is only exercised from commit 4/5
  onward; acceptable since commits land together on `dev` before push, but do NOT push between
  commits 2 and 5.
- Push point: `git push origin dev` only after ALL commits pass review. Merge to `main` ONLY on
  explicit user request.

**docker-images repo**: separate repository — publication is an explicit USER-DECISION GATE
(open question), not a step dependency. If approved, `docker-images-sync` gets its own
branch/commit on that repo; never bundled into the core push.

## Step decomposition (this scope only)

All `depends_on` ids are real step ids from `sections/steps-core.md` / this section / the
`docker-env-sync` steps below. Touches are disjoint from `docs-progress-capture`
(`TerminalProgress.md`, `FileLogging.md`) by construction.

### Step docs-progress-secondary — Align secondary progress docs with new output contract
- id: docs-progress-secondary
- stage: docs
- title: Update terminal/README, usage/terminal, getting-started, known-issues, README for full-width line + direct final bar
- goal: Every non-steps-core doc describes the full-width progress line, `NN.NN %` format, and the directly printed single-line final bar; stale "final colored ProcessingResult line" phrasing removed.
- depends_on: [progress-full-width-line, terminal-io-capture-hooks]
- touches: [docs/1.5.0/terminal/README.md, docs/1.5.0/usage/terminal.md, docs/1.5.0/getting-started.md, docs/1.5.0/known-issues.md, README.md]
- inputs: [sections/docs-and-publication.md, sections/core-progress-line.md, sections/terminal-session-capture.md, worktree docs diff]
- outputs: [edited files listed in touches]
- acceptance:
  - `grep -rn '38%' docs/ README.md` returns no hits.
  - No remaining claim that the final bar is embedded in / printed as a `ProcessingResult` message in the touched files.
  - "bypass file logging" statements defer to FileLogging.md/TerminalProgress.md for the authoritative capture contract.
- size: one docs concern (progress output wording) across 5 files

### Step docs-capture-secondary — Fix LogOutput.md and verify capture-adjacent component docs
- id: docs-capture-secondary
- stage: docs
- title: Reword printCommandOutput note; verify TerminalInputStream/ConsoleController/architecture docs
- goal: `LogOutput.md` accurately describes that command output bypasses status file sinks but is mirrored to the session file when capture is active; adjacent component docs verified.
- depends_on: [terminal-io-capture-hooks]
- touches: [docs/1.5.0/components/LogOutput.md, docs/1.5.0/components/TerminalInputStream.md, docs/1.5.0/components/ConsoleController.md, docs/1.5.0/architecture/README.md]
- inputs: [sections/docs-and-publication.md, sections/terminal-session-capture.md §2, §6, §8]
- outputs: [edited LogOutput.md; verification note for the other three]
- acceptance:
  - `LogOutput.md` no longer claims command output "never reaches log files" unconditionally; it distinguishes FileLogSink status files from the session mirror and links to FileLogging.md.
  - Other three files re-read; edits only where a stated behavior changed.
- size: one doc page edit + one verification pass

### Step docs-arguments-env-vars — Add contract pages for FILE_LOGGING_TERMINAL_*
- id: docs-arguments-env-vars
- stage: docs
- title: Document FILE_LOGGING_TERMINAL_CAPTURE and FILE_LOGGING_TERMINAL_SESSION_FILE_NAME in arguments index
- goal: Two new per-var contract pages plus `arguments/README.md` table rows, matching implemented defaults and semantics.
- depends_on: [file-logging-config-surface]
- touches: [docs/1.5.0/arguments/file-logging/FILE_LOGGING_TERMINAL_CAPTURE.md (new), docs/1.5.0/arguments/file-logging/FILE_LOGGING_TERMINAL_SESSION_FILE_NAME.md (new), docs/1.5.0/arguments/README.md]
- inputs: [sections/docs-and-publication.md, sections/terminal-session-capture.md §4, §5, §8]
- outputs: [2 new pages, updated index table]
- acceptance:
  - Both pages exist, follow the existing file-logging page format, and state defaults `true` / `terminal-session.log`.
  - Verbatim-secrets warning and opt-out documented; `$ rebuild-conf` restart behavior noted.
  - `grep -n 'FILE_LOGGING_TERMINAL' docs/1.5.0/arguments/README.md` shows both rows.
- size: two new contract pages + index rows

### Step docker-env-template-sync — Fix core docker/java-21 cosmetic drift
- id: docker-env-template-sync
- stage: expl
- title: Remove stray line, enumerate FILE_LOGGING_MODE, drop dead VAULT_TLS_VERSION in core template
- goal: Core `docker/java-21` env examples contain no leaked lines, enumerate valid `FILE_LOGGING_MODE` values, and no dead `VAULT_TLS_VERSION`.
- depends_on: []
- touches: [docker/java-21/add-env/infr.env.example, docker/java-21/core-env/debugging.env.example, docker/java-21/core-env/vault.env.example]
- inputs: [sections/docker-env-sync.md, research/docker-template-drift.md]
- outputs: [3 edited .example files — NOTE: `debugging.env.example` is ALSO touched by `docker-env-session-vars`; steps are sequential via depends_on, not parallel]
- acceptance:
  - `grep -rn 'root@' docker/` → no hits.
  - `grep -n 'FILE_LOGGING_MODE' docker/java-21/core-env/debugging.env.example` shows `ALL_IN_ONE / PER_TYPE / MIXED`.
  - `grep -rn 'VAULT_TLS_VERSION' docker/` → no hits.
  - `git diff docker/java-21/docker-compose.yml` is empty (unchanged).
- size: three one-line edits in one template directory

### Step docker-env-session-vars — Add FILE_LOGGING_TERMINAL_* to core env example
- id: docker-env-session-vars
- stage: expl
- title: Publish the two new session-capture env vars in docker/java-21 debugging.env.example
- goal: `docker/java-21/core-env/debugging.env.example` documents `FILE_LOGGING_TERMINAL_CAPTURE` and `FILE_LOGGING_TERMINAL_SESSION_FILE_NAME` with placeholder values and an explanatory comment.
- depends_on: [file-logging-config-surface, docker-env-template-sync]
- touches: [docker/java-21/core-env/debugging.env.example]
- inputs: [sections/docker-env-sync.md, sections/terminal-session-capture.md §4]
- outputs: [edited debugging.env.example]
- acceptance:
  - `grep -n 'FILE_LOGGING_TERMINAL' docker/java-21/core-env/debugging.env.example` shows both vars.
  - Comment states capture mirrors console output + submitted input and defaults to enabled.
- size: one appended block in one file

### Step docker-images-sync — Mirror fixes in docker-images repo (BLOCKED on user decision)
- id: docker-images-sync
- stage: expl
- title: Apply approved cosmetic + new-var fixes to docker-images java-21 presets
- goal: Same stray-line removal, `MIXED` enumeration, dead `VAULT_TLS_VERSION` removal, and the two `FILE_LOGGING_TERMINAL_*` vars in `/home/main/Projects/Repositories/own/other/docker-images/java-21/`; leave `docker-compose.yml:19` untouched.
- depends_on: [file-logging-config-surface, docker-env-session-vars]
- touches: [other/docker-images/java-21/add-env/infr.env, other/docker-images/java-21/core-env/debugging.env, other/docker-images/java-21/core-env/vault.env]
- inputs: [sections/docker-env-sync.md]
- outputs: [3 edited files in docker-images repo, on a branch per user decision]
- acceptance:
  - `grep -rn 'root@' java-21/` → no hits; `FILE_LOGGING_MODE` line includes `MIXED`; no `VAULT_TLS_VERSION`; both `FILE_LOGGING_TERMINAL_*` vars present.
  - `git diff java-21/docker-compose.yml` empty.
- size: small edits in a separate repo. STATE: BLOCKED — requires explicit user approval to touch
  the docker-images repo and a branch/commit decision; NOT a `depends_on` placeholder.

### Step expl-expectations-verify — Verify expl/docker expectations docs stay accurate
- id: expl-expectations-verify
- stage: expl
- title: Verify docker template expectations docs
- goal: Confirm `expl/docker/java-21-template-expectations.md` and `docs/1.5.0/integration/docker-java-21.md` need no edits after env-example changes.
- depends_on: [docker-env-session-vars]
- touches: [expl/docker/java-21-template-expectations.md, docs/1.5.0/integration/docker-java-21.md]
- inputs: [sections/docker-env-sync.md]
- outputs: [verification note in STATUS.md; edits only if a claim is found stale]
- acceptance:
  - Both files re-read; every statement still true (copy commands, file layout, compose references).
- size: one verification pass

## Open questions (carried to approval gate)

1. docker-images repo: approve edits + which branch/commit? (PLAN.md open question; step
   `docker-images-sync` is BLOCKED on this.)
2. `VAULT_TLS_VERSION`: confirm removal vs. annotate-as-reserved in both repos.
3. docker-images `docker-compose.yml:19` hardcoded `/srv/docker-fs` shared.env mount: confirm
   intentional operator config (recommended: leave).
4. Session-capture secrets handling: implementation captures verbatim (per
   `terminal-session-capture.md` §5); docs step `docs-arguments-env-vars` documents it — user
   may still veto at the approval gate.
