# Review — doc-06: Onboarding path + versioning discipline + env-template coverage

**Verdict: APPROVED**

Reviewer independently re-verified every claim in the implementer's report against the
repository on branch `dev`. No blocking issues found.

## 1. `docs/development/onboarding.md` — command verification

Every command cross-checked against `.github/workflows/ci.yml`, `core/pom.xml`,
`AGENTS.md`, and `CONTRIBUTING.md`:

| Doc claim | Verified against | Result |
|-----------|------------------|--------|
| `mvn -B -ntp -f core/pom.xml clean verify` = CI verify job | `ci.yml:56` identical | OK |
| `clean install` for local snapshot | `CONTRIBUTING.md:29` identical | OK |
| JDK `[21,22)`, Maven `[3.8,)` enforcer | `core/pom.xml:141-146` (`enforce-build-requirements`) | OK |
| `-Xlint:all -Werror`, JaCoCo at `core/target/site/jacoco/` | `pom.xml:168-171`, `ci.yml:58-63` | OK |
| Default excludes `slow,concurrency,integration`; four profiles re-include tiers | `pom.xml:53` (`test.excluded.groups`), profiles at `pom.xml:417-446` set exactly the documented group complements; `all-tests` empties the property | OK |
| `-Pbenchmarks` → `mvn -f core/pom.xml -Pbenchmarks verify`, six JMH classes, opt-in only | `pom.xml:454-509` binds `exec:exec@jmh-benchmarks` to `verify`; exactly 6 benchmark classes in `src/jmh/java/.../benchmarks/` | OK |
| `-Pmutation` → `verify -Pmutation`, scope `...builders.env.modules.*`, `-Dpitest.targetClasses=` widening, report-only | `pom.xml:519-568` matches verbatim | OK |
| `-Psecurity-scan` → `verify -Psecurity-scan`, `failBuildOnCVSS=7`, `NVD_API_KEY` required | `pom.xml:570-598` (`nvdApiKeyEnvironmentVariable`), `ci.yml:152` same invocation | OK |
| Docs checks: `npm ci --prefix tools/docs` + `bash tools/docs/check-docs.sh`, Node 22, blocking (D25) | `ci.yml:75-89` identical; Node `22` | OK |
| env-copy loop `for file in core-env/*.env.example; do cp "$file" "${file%.example}"; done` | identical to `expl/docker/java-21-template-expectations.md:41-44`; produces `main.env` etc. correctly | OK |
| compose loads `core-env/{main,debugging,network,clients,vault,secrets,execution,performance}.env` | `docker-compose.yml` `env_file:` lists exactly these 8 in the same order | OK |
| dev-branch rule, style-guide pointers, commit-message convention, SECURITY.md for security reports | `AGENTS.md`, `CONTRIBUTING.md:91-102` | OK |
| Links: `docs/2.0.0/getting-started.md`, `docs/reference/configuration/README.md` (111 vars — README itself states "111 variables"), `docs/core/environment-and-module-builders.md`, `RELEASING.md`, `SECURITY.md`, `STYLE_GUIDE.md`, `docs/templates/subsystem-page.md` | all exist | OK |

No copy-paste-breaking commands found.

## 2. `docs/development/versioning.md` — D24(b) codification

Correctly states: evergreen top-level tree (`architecture/core/api/guides/operations/testing/
reference/development`) vs frozen `docs/<version>/` snapshots editable only for link fixes;
copy-not-move semantics for doc-03..doc-06 with `docs/2.0.0/` never edited or deleted;
release-cut reconciliation; `Last verified` freshness convention; stale-page definition and
removal-with-link-repointing (no deprecated stubs); doc-07 ownership deferred to the maintenance
step. Fully consistent with `docs/DOCUMENTATION_STANDARDS.md` §Versioning (lines 56-68) and
`docs/MIGRATION_MAP.md` "Versioning note". Defers to those files on conflict — correct.

## 3. Env examples — independent mechanical verification

Extracted all `[A-Z_][A-Z_0-9]*` literals from
`builders/env/modules/{ExecutionModuleBuilder,PerformanceTuningModuleBuilder,PerformanceModuleBuilder}.java`:
**50 unique vars**. Extracted var names from the two new example files: **50**. Set diff:
**IDENTICAL** — zero missing, zero invented (13 `EXECUTION_MODULE_*` + 35 `PERF_*` +
2 `PERFORMANCE_MODULE_*`, matching the report's counts).

Default spot-checks against builder source:
- `EXECUTION_MODULE_MAX_CONCURRENCY` → `availableProcessors()` (`ExecutionModuleBuilder.java:100`) — example documents `<processor-count>` ✓
- `EXECUTION_MODULE_MAX_CYCLES` → `-1` (`:103`) — example says "-1 = unlimited" ✓
- `EXECUTION_MODULE_QUEUE_CAPACITY` → `1024` (`:104`), `SHUTDOWN_DRAIN_MS` → `5000` (`:105`) — placeholders only, comments accurate ✓

Referenced doc dirs `docs/2.0.0/arguments/{execution,perf-module,performance}/` all exist.

## 4. `docker-compose.yml` + `debugging.env.example`

- `docker-compose.yml` parses as valid YAML (`yaml.safe_load` OK); `env_file` gains
  `execution.env` and `performance.env` in the documented positions.
- Cross-file duplicate-key scan over all 8 `core-env/*.env.example`: **no duplicates**.
- `debugging.env.example` retains only a pointer comment ("The PERFORMANCE_MODULE_* stats-logging
  knobs live in performance.env.example") — sane, no leftover `PERFORMANCE_MODULE_*` assignments.
- No real `.env` files present in the tree.

## 5. `expl/docker/java-21-template-expectations.md`

Tree listing updated with both new files; copy-commands section explicitly notes the glob covers
them. Consistent with onboarding §5/§6.

## 6. `bash tools/docs/check-docs.sh` — executed by reviewer

Green: markdownlint **0 issues / 256 files**, internal link check OK (3 known-violations =
planned `guides/ operations/ testing/` dirs in `docs/README.md`), mermaid **20 blocks OK**.
Matches the report exactly.

## 7. `docs/README.md` + `tools/docs/check-links.py`

- `docs/README.md:25` development row populated with links to all three new pages.
- `check-links.py` `PLANNED_TARGETS` = `{docs/guides, docs/operations, docs/testing}` —
  `docs/development` correctly dropped since the dir now exists.

## Observations (non-blocking, outside doc-06 scope)

- `docs/2.0.0/` shows ~9 modified files plus new untracked files (e.g.
  `components/SecretManagerModule.md` content additions, `arguments/clients/*.md`). These are
  earlier-step (doc-03..doc-05) artifacts, not doc-06 edits — but note versioning.md's own rule
  says the frozen snapshot is edited "except link fixes"; parent may want to confirm those
  earlier diffs were sanctioned by their step reviews.
- `docs/2.0.0/integration/docker-java-21.md` confirmed untouched (not in `git status`), as claimed.
  Its frozen tree listing predates the new env files — acceptable under copy-not-move; the living
  `expl/` expectations doc carries the update.
- "Copy-paste verified" was verified by cross-check against CI/pom (per spec's "executed or
  cross-checked" allowance); the JMH/PIT/security-scan commands were not executed (would take
  tens of minutes and require `NVD_API_KEY`) — invocations match pom comments verbatim.
