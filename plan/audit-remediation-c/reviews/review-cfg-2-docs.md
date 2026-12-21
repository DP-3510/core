# Review: cfg-2 docs — security-module + progress-module documentation

- **Step:** cfg-2 (docs/+docker/+expl documentation of `security-module` and `progress-module` env knobs)
- **Stage:** docs review
- **Review round:** 1
- **Date:** 2026-12-18
- **Repo:** `/home/main/Projects/Repositories/own/sdks/core` (branch `dev`, uncommitted working tree)

## Verdict: APPROVED

All claimed documentation artifacts exist and match the code ground truth. `tools/docs/check-docs.sh` run independently by this reviewer: **OK** (markdownlint 0 issues / 542 files, internal links OK, mermaid OK, freshness OK).

## Evidence inspected (verified independently)

### 1. Per-variable pages vs builders — MATCH

Ground truth: `core/src/main/java/io/github/dp3510/core/builders/env/modules/SecurityModuleBuilder.java` and `ProgressModuleBuilder.java`.

- `docs/reference/configuration/variables/security/` — README + 2 pages (`SECURITY_TOKEN_SECRET_LENGTH_CHARS`, `SECURITY_TOKEN_ID_GENERATION_ATTEMPTS`). Defaults `32`/`16`, floors `>= 16` / `>= 1` — exact match with `SecurityModuleBuilder` (`MIN_SECRET_LENGTH_CHARS = 16`, `parseInt(..., 32)`, `parseInt(..., 16)`).
- `docs/reference/configuration/variables/progress/` — README + 8 pages, one per `TERMINAL_PROGRESS_*` var. Defaults `80/13/71/120/24/48/500/8` match `ProgressModuleBuilder.tryToBuild()` exactly. Validation notes match `validateInputArgs`: all `>= 1`, `MIN_LINE_WIDTH >= 71` (layout floor = `FIXED_COLUMNS_OVERHEAD 53` + `MIN_BAR_WIDTH 10` + `MIN_DESCRIPTION_WIDTH 8` = 71, confirmed in `TerminalProgressLineBuilderModule.java:23-25`), `MAX_LINE_WIDTH >= MIN_LINE_WIDTH`.
- Consumer/method claims in the pages verified against code: `TokenSecretModule.resolveDefaultSecretLengthChars()` (`TokenSecretModule.java:150`), `TokenManagerModule.resolveTokenIdGenerationAttempts()` (`TokenManagerModule.java:1504`), `TerminalProgressLineBuilderModule.resolve*()` (`:37-118`), `TerminalProgressModule.resolveBlinkPeriodMillis()` (`:577`), `TerminalProgressDisplayControllerModule.resolveMaxVisibleRows()` (`:367`). Fail-safe constants `DEFAULT_SECRET_LENGTH_CHARS=32`, `TOKEN_ID_GENERATION_ATTEMPTS=16`, `DEFAULT_TERMINAL_WIDTH=80`, `MIN_TERMINAL_WIDTH=13`, `MIN/MAX_LINE_WIDTH=71/120`, `PROGRESS_NAME/DESCRIPTION_MAX_LENGTH=24/48` all confirmed. Module field names (`SecurityModule.SECURITY_TOKEN_*`, `ProgressModule.TERMINAL_PROGRESS_*`) match the "Stored in" sections.

### 2. Variable counts 127→137 — MATCH

- Actual count: `find docs/reference/configuration/variables -name "*.md" ! -name README.md | wc -l` = **137**.
- Claims of 137 present at: `docs/README.md:23,37`, `docs/development/onboarding.md:97,159`, `docs/reference/configuration/README.md:10,429`, `docs/testing/guarantees-registry.md:168` (diff shows `122 → 137` vs HEAD; intermediate 127 state is internal to the working tree).
- No remaining `127` variable-count claims anywhere in `docs/`, `expl/`, `docker/` (only unrelated `:line` references).

### 3. Module lists / BASIC_MODULE_KEYS=9 — MATCH

- `ModuleBuilderControllerModule.java:55-65`: `BASIC_MODULE_KEYS = List.of(...)` contains exactly 9 keys including `security-module` and `progress-module`; entries registered at `:353-354`.
- Updated lists verified: `docs/core/module-registry.md:106` (9 basic keys), `docs/core/module-dependency-graphs.md:58` ("basic modules x9" naming all nine), `docs/architecture/README.md:139` and `docs/2.0.0/architecture/README.md:86` (all nine `*Module` classes), `docs/core/environment-and-module-builders.md:114,169-170`, `docs/core/modules/Modules.md:24-25`, `docs/core/modules/README.md`, `docs/2.0.0/README.md:116`, `docs/2.0.0/usage/configuration.md:11` ("twelve configuration objects" incl. root-protection/security/progress — matches 12 classes in `modules/`).

### 4. Env examples / docker / expl — MATCH

- `docker/java-21/core-env/security.env.example` and `progress.env.example` exist (untracked new files) with all 10 var names; placeholder style matches existing `*.env.example` convention; header comments state correct defaults and the `>= 71` / `MAX >= MIN` constraints.
- `docker/java-21/docker-compose.yml:22-23` loads both `./core-env/security.env` and `./core-env/progress.env`.
- `expl/docker/java-21-template-expectations.md` tree now lists `progress.env.example`, `root-protection.env.example`, `security.env.example`; copy instructions use the `core-env/*.env.example` glob.
- `expl/environment/basic-bootstrap.env.example` sets `SECURITY_TOKEN_SECRET_LENGTH_CHARS=32` / `SECURITY_TOKEN_ID_GENERATION_ATTEMPTS=16` (correct defaults); `expl/environment/file-logging.env.example` sets all 8 `TERMINAL_PROGRESS_*` vars to the correct defaults (`80/13/71/120/24/48/500/8`).
- Integration doc trees updated in both `docs/2.0.0/integration/docker-java-21.md:21-32` and `docs/guides/integration/docker-java-21.md:22-32` (all 11 `core-env/*.env.example` entries incl. the two new ones).

### 5. docs/2.0.0/arguments pages — MATCH

- `docs/2.0.0/arguments/security/` (README + 2 pages) and `docs/2.0.0/arguments/progress/` (README + 8 pages) exist.
- Content diff vs evergreen `docs/reference/configuration/variables/` counterparts: identical except the evergreen-only `**Last verified:**` footer — which is correct convention (0 of the 137 existing `docs/2.0.0/arguments/` pages carry that footer; all evergreen pages do).
- `docs/2.0.0/arguments/README.md:289-324` indexes both new sections with correct defaults and validation gates.

### 6. check-docs.sh — PASS (run by reviewer)

`bash tools/docs/check-docs.sh` → `docs checks: OK` (markdownlint 542 files 0 issues; check-links OK; check-mermaid OK 22 blocks; check-freshness OK).

## Findings

None blocking.

## Non-blocking observations

1. `docs/testing/guarantees-registry.md:119` still says "all **9** `builders/env/*ModuleBuilder` classes" — there are now **12** `*ModuleBuilder` classes under `core/src/main/java/io/github/dp3510/core/builders/env/modules/` (the two new ones plus pre-existing Vault/Network/Clients/RootProtection). The line was already stale before this change (10 builders then); the "9" now coincidentally equals `BASIC_MODULE_KEYS` size but cites the wrong scope. Pre-existing inaccuracy, not introduced by this diff — worth a follow-up wording fix (e.g. "all 12" or "the nine basic-module builders").
2. Working tree contains additional uncommitted changes beyond this step's stated scope (execution `PERMIT_WAIT_*`/`CANCELLATION_ABANDON_TIMEOUT_MS` vars, `DEBUGGING_MODULE_CORE_EVENT_OUT_PUT`, `FILE_LOGGING_*` additions, `root-protection.env.example`). Docs for those appear consistently updated (e.g. `docs/2.0.0/execution/configuration.md`, guarantees-registry root-protection row), and the 137 count correctly absorbs them — noted only so the orchestrator confirms they belong to sibling steps of the same initiative.

## Re-review required?

No. The single non-blocking observation does not affect this step's acceptance criteria.
