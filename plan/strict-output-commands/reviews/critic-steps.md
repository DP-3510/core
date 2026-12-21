# Critic verdict — step sizing + verification/publication realism

- Lens: STEP SIZING + VERIFICATION/PUBLICATION REALISM
- Plan reviewed: `plan/strict-output-commands/` PLAN.md + sections/ + STATUS.md, dated 2026-12-15 (STATUS IN_REVIEW)
- Verdict: **CHANGES**

## Findings (severity order)

### 1. BLOCKING — Push authorization contradiction between STATUS.md and PLAN.md

- PLAN.md:198 claims: *"User authorized push explicitly ('changes on dev, then split commit, and push, merge for now not')"*.
- STATUS.md:22 records the opposite: *"Push NOT explicitly requested → hold push, report at end"*, and STATUS.md:34 deviation repeats *"Push still withheld (not explicitly requested)"*.
- These cannot both be true. E9 (publication incl. `git push origin dev` per repo) is gated on this. The orchestrator must reconcile the record — either the user quote in PLAN.md is genuine (then STATUS.md lines 22/34 must be corrected via append-only deviation note) or push is not authorized (then E9 must be descoped to commit-only).
- Correction: append a STATUS.md deviation entry resolving the contradiction before E9 is scheduled; make PLAN.md §Publication and E9 acceptance consistent with the resolved answer.

### 2. BLOCKING — Step C3 is oversized for one fresh-context session

- PLAN.md C3 bundles: `TerminalProgressLineBuilder` rewrite, `AnsiText` helpers, caption-row removal across `TerminalProgress`, `NestedTerminalProgressSessionRenderer`, `TerminalProgressDisplayController`, `PreTerminalProgressRenderer`, `Simple`/`Interactive` renderers, plus rewrites of ~7 test classes. `sections/progress-format.md:114-145` itself decomposes this into sub-steps S1–S4 spanning 8 files and 7 test files — that is multiple sessions of work, not one.
- Correction: split C3 into at least:
  - C3a — AnsiText pad/truncate helpers + `TerminalProgressLineBuilder` rewrite (constants, fixed-9 percent, ETA field, truncation) + builder unit tests (progress-format.md S1).
  - C3b — caption removal across progress classes/renderers + collapsed-row strict line (progress-format.md S2 + nested part of S3).
  - C3c — final/emergency line grammar + remaining test updates (progress-format.md S3–S4).
  Each keeps `depends_on` chaining; C3a→C3b→C3c.

### 3. MAJOR — Step C6 is oversized/borderline; recommend split

- C6 = new package `core.tools.debugging.audit` with 6 artifacts (`LogEntry`, `LogLineParser`, `LogFileReader`, `LogAuditVisitorInt`, `LogAuditStatistics`, calculator/fold) **plus** `LogsAuditCommand` with 5 output sections (files/levels/error-intervals/timeline/top-messages tables + ASCII histogram) **plus** tests with fixture logs (commands-and-output.md:127-166).
- This is two concerns: a reusable audit engine and a command presentation layer. A fresh agent must design the visitor/accumulator contract AND the full output surface in one session.
- Correction: split into C6a (engine: LogEntry/LogLineParser/LogFileReader/LogAuditVisitorInt/LogAuditStatistics + parser/statistics unit tests) and C6b (`LogsAuditCommand` + section rendering + registration + fixture-based test). C6b depends_on C6a.

### 4. MAJOR — Step E6 (QRE ~40 renames) is borderline oversized; also hides a semantic change

- `sections/ecosystem-and-publication.md:58-97` lists ~40 QRE renames including alias removals, the `modules-stats`/`qre-modules-stats` putIfAbsent-collision fix (line 66), and "every L2HelpCommand description text and every help table row" (line 96) in a large help file.
- Mechanical, but the volume plus the collision-semantics change (registering `$ qre-mod-stats` normally where today it silently loses) plus help-text sweep exceeds a comfortable single session, and a missed rename is only caught by post-hoc grep.
- Correction: split E6 into E6a (`L2CommandSetter` registration-string renames incl. collision fix + compile) and E6b (`L2HelpCommand` rows/descriptions + post-rename grep verification). Alternatively keep one step but require an explicit per-row checklist artifact in outputs.

### 5. MAJOR — No rollback plan for poisoned SNAPSHOT installs

- All consumers pin `-SNAPSHOT` versions (verified: `apps/market-data-collector/market-data-collector/pom.xml:40-47` → `core`/`infra-plane-integration-sdk` `1.5.1-beta-01-SNAPSHOT`; same pattern in infra-plane, feature-engine, QRE, RMDC). C9 installs core SNAPSHOT before E-steps; a broken intermediate core SNAPSHOT in `~/.m2` breaks every downstream build and there is no recovery step in the plan.
- Correction: add to the verification/publication plan: before C9, snapshot the currently-installed core/SDK SNAPSHOTs (or record that reinstalling from the pre-change `dev` HEAD restores them); on consumer build failure, the rollback is `git stash`/revert in the failing repo + `mvn -B -ntp -f <repo>/<repo>/pom.xml clean install` of the last-good upstream — state this explicitly and define which step owns it (suggest a note in E9 or a "rollback" bullet in ecosystem-and-publication.md §Verification strategy).

### 6. MINOR — Unchanged SNAPSHOT dependencies of FE/QRE/RMDC not accounted for

- feature-engine also depends on `market-data-sdk` and `custom-strategy-parser-01-sdk` `1.5.1-beta-01-SNAPSHOT` (`feature-engine/feature-engine/pom.xml:56-63`); QRE on `market-data-sdk` + `quant-sdk` SNAPSHOTs (`quant-research-engine/pom.xml:52-59`); RMDC on `market-data-sdk`. These repos are unchanged, but their SNAPSHOTs must already exist in the local repo or E4/E5/E6 builds fail for reasons unrelated to this initiative.
- Correction: add one line to the build-order note: "unchanged SNAPSHOT deps (market-data-sdk, quant-sdk, custom-strategy-parser-01-sdk) must be installed already; if missing, `mvn -B -ntp -f <sdk>/<sdk>/pom.xml clean install` them first (no code changes)."

### 7. MINOR — binance-data-collector pins a different core line; dirty tree present

- `apps/binance-data-collector/binance-data-collector/pom.xml:35-36` depends on `core:1.0-SNAPSHOT` (not `1.5.1-beta-01-SNAPSHOT`) under Spring Boot 3.5.11 — it will NOT pick up the new core SNAPSHOT, so renames are genuinely string-only (plan's hedge is correct) but a `clean verify` may fail if `core:1.0-SNAPSHOT` is absent locally.
- Additionally `git status` shows binance-data-collector already has uncommitted user changes (`pom.xml`, `ProcessingController.java`) and QRE has a dirty tree (AGENTS.md, configs, plan files). Plan's "git status first; commit only touched files" covers this, but E7's acceptance should define the fallback: if the legacy build cannot run, acceptance = registration-string diff inspection + grep, not a red build.
- Correction: make E7 acceptance explicit about the non-blocking-build fallback and warn the implementer not to touch/commit the dirty `pom.xml`.

### 8. MINOR — Verification commands: correct, but `install` vs `verify` distinction should be exact

- `mvn -B -ntp -f core/pom.xml clean verify` is verified correct: it is literally the CI command (`sdks/core/.github/workflows/ci.yml`, "Build and test" step) and surefire 3.6.1 runs under `verify` (no failsafe, no skipTests — `core/core/pom.xml:147-153`). `verify` does NOT install to `~/.m2`; downstream steps need `clean install`. C9 says "verify + install SNAPSHOT" but no exact command is given.
- Correction: state exact commands once in ecosystem-and-publication.md: `mvn -B -ntp -f core/core/pom.xml clean install` (from repo root) for upstream propagation, and note the pom path pattern is uniformly `<repo>/<repo>/pom.xml` — the "VERIFY per repo" hedge (line 172) can be resolved now: all 8 repos confirmed single-module at `<repo>/<repo>/pom.xml`.

## What checks out (justification for the non-blocking parts)

- Dependency order core → SDK → infra-plane → L2 apps is correct and actually conservative: infra-plane depends only on `core` SNAPSHOT (no SDK dep — `infra-plane/infra-plane/pom.xml:41`), while MDC/FE/QRE/RMDC depend on both core and SDK, so E1 must precede them. binance-data-collector last is right (different core line).
- Steps C1, C2, C4, C5, C7, C8, C9, E1–E5, E7–E9 are each one concern/module boundary and implementable in one session. C5 (3 env commands + shared inspector) is the largest acceptable bundle since the commands share one renderer.
- Commit split (8 core commits by concern, 1–2 per consumer, 1 docker-images) is sane; interleaving E9 pushes per-repo after verify is reasonable.
- Dirty-tree safety is addressed ("git status first; commit only touched files"), though see finding 7 for the two repos currently dirty.
- Dev-branch assumption verified: all 8 repos are currently on `dev`; CI triggers only on `main`, so dev pushes won't run CI — local `clean verify` is the only gate, which the plan correctly relies on.

## Open questions / unverified assumptions

- The "523 tests baseline" (PLAN.md:92, ecosystem section:205) was not re-counted; treat as approximate.
- Whether `Terminal`/command classes expose an arg channel for `$ env-var` is left as an implementation decision inside the spec (commands-and-output.md:104-109) — acceptable since the fallback (interactive prompt) is already specified.
- Whether a `dev` branch exists on the remote for every repo (plan handles "create from latest main only if dev missing") — not verified against remotes.

## Required before approval

Resolve finding 1 (push authorization), split C3 (finding 2), and preferably split C6/E6 (findings 3–4) or record explicit sizing justification. Findings 5–8 are corrections to add, not redesigns.
