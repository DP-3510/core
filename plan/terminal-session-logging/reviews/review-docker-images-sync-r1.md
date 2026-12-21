# Review — docker-images-sync (round 1)

- Step id: `docker-images-sync`
- Stage: expl
- Review round: 1
- Date: 2026-12-12
- Verdict: APPROVED

## Evidence inspected

Target: `/home/main/Projects/Repositories/own/other/docker-images`, branch `dev`,
changes left uncommitted (verified via `git status --porcelain` → only 3 modified
files, `git branch --show-current` → `dev`).

Diff inspected in full (`git diff`) plus independent grep/tail verification:

- `java-21/add-env/infr.env`: stray `root@main-HP-Notebook:/srv/docker-fs` line and
  its preceding blank line deleted; `tail -c 200 | xxd` shows file ends at
  `REMOTE_SERVICE_REPORT_NAME=report-name\n` — clean single trailing newline.
  `grep -rn 'root@' java-21/` → no hits (exit 1).
- `java-21/core-env/debugging.env`: `FILE_LOGGING_MODE=ALL_IN_ONE / PER_TYPE /
  MIXED` at line 15; 3-line comment block + `FILE_LOGGING_TERMINAL_CAPTURE=true /
  false` (line 28) and `FILE_LOGGING_TERMINAL_SESSION_FILE_NAME=terminal-session.log`
  (line 29) appended at EOF. Comment block is verbatim identical to core's
  `docker/java-21/core-env/debugging.env.example` (diffed side-by-side). Concrete
  `true / false` / `terminal-session.log` values match the file's existing
  concrete-value convention and exactly what `sections/docker-env-sync.md` §3
  prescribes for this repo (`<boolean>`/`<...>` placeholders are only for core's
  `.example` template). `terminal-session.log` matches the builder default
  confirmed in `file-logging-config-surface` review.
- `java-21/core-env/vault.env`: dead `#VAULT_TLS_VERSION=TLSv1.3` line removed;
  `grep -rn 'VAULT_TLS_VERSION' java-21/` → no hits (exit 1).
- `java-21/docker-compose.yml`: untouched — absent from `git status --porcelain`;
  enabled `/srv/docker-fs/conts/shared-data/configs/shared.env` mount at line 19
  left as operator config per §5 open-question recommendation.
- No other files modified; no scope creep.

Contract: `sections/docker-env-sync.md` decisions 1–4 for docker-images repo +
`docs-and-publication.md` step `docker-images-sync` acceptance. All acceptance
criteria satisfied.

## Findings

Blocking: none.

Non-blocking observations:

- The step decomposition marks `docker-images-sync` outputs as "on a branch per
  user decision" and the repo is a separate publication gate. Changes are
  correctly left uncommitted on `dev` in the worktree; the branch/commit
  decision remains an orchestrator/user gate, not a review defect.
- `FILE_LOGGING_MODE=ALL_IN_ONE / PER_TYPE / MIXED` remains an option-set listing
  rather than a single picked value, matching both the repo's existing convention
  (`FILE_LOGGING_ENABLED=false / true`) and the plan's explicit instruction.

## Further review

No further review pass required.
