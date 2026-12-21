# Review: cfg-2 docker-images — java-21/core-env env sync round 2

- Step: docker-images env presets (security.env, progress.env, compose/README/CHANGELOG) — review round 2 (focused)
- Stage: REVIEW
- Date: 2026 (session date)
- Repo under review: `/home/main/Projects/Repositories/own/other/docker-images`, branch `dev`, uncommitted changes.
- Verdict: **APPROVED**

## Evidence inspected (produced by this reviewer)

1. `git status --short` / `git diff` in the docker-images repo — confirmed the round-2 delta:
   - NEW `java-21/core-env/security.env`, `java-21/core-env/progress.env`, `java-21/core-env/root-protection.env`.
   - `java-21/docker-compose.yml` `env_file` list gained `security.env`, `progress.env`, `root-protection.env` (all three present, correct order before vault/secrets).
   - `java-21/README.md` file tree and preset bullet list updated for all three new env files.
   - `CHANGELOG.md` "Added" entries describe security/progress/root-protection presets accurately; the "Changed"-section env-sync bullet lists the clients/debugging/execution additions.
2. Read-only verification against core builders:
   - `core/.../builders/env/modules/SecurityModuleBuilder.java` — parses `SECURITY_TOKEN_SECRET_LENGTH_CHARS` (default 32, floor `MIN_SECRET_LENGTH_CHARS=16`) and `SECURITY_TOKEN_ID_GENERATION_ATTEMPTS` (default 16, floor 1).
   - `core/.../builders/env/modules/ProgressModuleBuilder.java` — parses all 8 `TERMINAL_PROGRESS_*` vars with defaults 80/13/71/120/24/48/500/8; `MIN_LINE_WIDTH` floor is `MIN_LINE_LAYOUT_FLOOR`.
   - `core/.../tools/progress/TerminalProgressLineBuilderModule.java:23-25` — `FIXED_COLUMNS_OVERHEAD=53`, `MIN_BAR_WIDTH=10`, `MIN_DESCRIPTION_WIDTH=8` → floor = 71, matching the `progress.env` comment.
   - `core/.../builders/env/modules/RootProtectionModuleBuilder.java` — `ROOT_PROTECTION_MODE` (STRICT_PROTECTION/DYNAMIC_ACCESS, default STRICT_PROTECTION) and `ROOT_PROTECTION_MAX_ACTIVE_TOKENS` (default 8, floor 1); matches `root-protection.env`.
3. `git diff --check` — clean (no whitespace errors).
4. `docker compose config` — cannot fully validate because env values contain intentional `x` placeholders (`invalid containerPort: 5000x`) and `${...}` vars are unset; this is pre-existing template behavior, not introduced by this diff. All referenced `env_file` paths exist on disk except the absolute host path `/srv/docker-fs/.../shared.env`, which is a deployment-host artifact, not a repo file.

## Point-by-point verification

1. **security.env** — `SECURITY_TOKEN_SECRET_LENGTH_CHARS=32` and `SECURITY_TOKEN_ID_GENERATION_ATTEMPTS=16`: names, defaults, and constraint comments (floor 16 chars; attempts floor 1) all match `SecurityModuleBuilder` exactly. PASS.
2. **progress.env** — all 8 `TERMINAL_PROGRESS_*` vars present with defaults 80/13/71/120/24/48/500/8 exactly matching `ProgressModuleBuilder.parseInt` calls; comment about `MIN_LINE_WIDTH >= 71` is accurate (53+10+8). PASS.
3. **docker-compose.yml / README.md / CHANGELOG.md** — compose `env_file` includes all three new files; README tree and bullet descriptions are accurate; CHANGELOG entries match the actual env content. PASS.
4. **`git diff --check`** — clean. `docker compose config` sanity limited by intentional placeholders (see above). PASS with note.
5. **Anything missed** — spot-checked `root-protection.env` against `RootProtectionModuleBuilder`: names, enum values, defaults (STRICT_PROTECTION, 8) and floor (1) all correct. No missed vars in the three new files relative to their builders.

## Findings

- Blocking: none.
- Non-blocking observations:
  - `docker compose config` fails on placeholder values (`5000x`) — pre-existing template design, not a defect of this change.
  - `env_file` references `/srv/docker-fs/conts/shared-data/configs/shared.env` (absolute host path) which does not exist on the review machine — deployment-host concern, pre-existing, out of scope.
  - Prior-round env sync edits (clients/debugging/execution/performance) were already APPROVED in `review-docker-images-env-r2.md`; this round's delta does not regress them.

## Recommendation

Accept the step. No further review pass required for this round's delta; changes remain UNCOMMITTED on `dev` pending the initiative's publication decision.
