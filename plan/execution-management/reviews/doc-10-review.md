# DOC-10 review — round 1

- Step: DOC-10 — docs link/consistency verification (`docs/2.0.0/**` fixes only)
- Stage: docs
- Review round: 1
- Date: 2026-12-15
- Verdict: **CHANGES_REQUESTED**

## Evidence inspected (all produced independently by this reviewer)

- `git status` / `git log`: HEAD `295d4cd`, zero new commits; working tree carries the whole initiative's uncommitted work (plan/ is gitignored — STATUS edits never appear). No commits attributable to DOC-10; docs-only footprint consistent with the claim.
- `find docs/2.0.0 -name '*.md' | wc -l` → **196** (matches claim).
- Own Python link checker (`/tmp/doclinkcheck.py`, written for this review — not the implementer's script): extracted every `](target)` relative link from all 196 files, resolved file targets (dir → `README.md`), validated `#fragment` anchors against GitHub-style heading slugs.
  - Internal link targets checked: **830** (matches implementer's post-fix count).
  - Missing file/dir targets: **0** — file-link claim CONFIRMED.
  - **Bad anchors: 8** — see Blocking findings.
  - Absolute-path links: 0. Non-md targets: 53, all directory links (`usage/`, `arguments/`, …) whose `README.md` exists. Repo-root escapes: exactly 2 — `docs/2.0.0/README.md:131 → ../../RELEASING.md` and `conventions/coding-style-pointer.md:4 → ../../../STYLE_GUIDE.md`; both target files exist at repo root. No images/binary assets referenced.
- Own BFS reachability from `docs/2.0.0/README.md` over the resolved link graph: **196/196 reachable, 0 orphans** — CONFIRMED.
- Command registry: `grep -o 'placeCommand("\$ [^"]*"' core/src/main/java/io/github/dp3510/core/setters/CommandSetterModule.java` → **29 registrations** (allsec-stats, all-stats, clear, cli-stats, dbg-stats, env, env-edit, env-var, exe-stats, exe-status, gc, help, interrupt, ld-ntw-sec, log-audit, log-sessions, main-stats, mod-stats, ntw-stats, prf-stats, rb-modules, rb-tools, rm-sec, rtm-stats, sec-stats, start, stop, terminate, vlt-stats). All 29 verified present in `docs/2.0.0/terminal/README.md`. CONFIRMED.
- Env-var spot-checks (verified against builders myself, exceeding the required 2–3):
  - `EXECUTION_MODULE_FAILURE_POLICY` — `builders/env/modules/ExecutionModuleBuilder.java:100` `parseString(..., ExecutionFailurePolicy.FAIL_FAST.name())`; doc `arguments/execution/EXECUTION_MODULE_FAILURE_POLICY.md` states `FAIL_FAST` default + enum values. MATCH.
  - `HTTP_REQUESTS_TIME_OUT_MS` — `ClientsModuleBuilder.java:82` `parseLong(..., DEFAULT_REQUEST_TIMEOUT_MS)` with `:27` `= 30000`; doc `arguments/clients/HTTP_REQUESTS_TIME_OUT_MS.md` states `30000`. MATCH.
  - `FILE_LOGGING_ENABLED` — `FileLoggingModuleBuilder.java:87` `parseBoolean(..., false)`; `MAIN_MODULE_APP_NAME` — `MainModuleBuilder.java:29` `parseString(..., "not-set")`; `PERF_MAX_WORKER_THREADS` — `PerformanceTuningModuleBuilder.java:93` `parseInt(..., 0)`; `TLS_VERSION` — `NetworkModuleBuilder.java:68` `parseString(..., "TLSv1.3")`. All consistent with implementer's table.
- GitHub slug semantics verified against `github-slugger@2.0.0` source (`slug = value.toLowerCase().replace(regex,'').replace(/ /g,'-')`; regex strips em-dash U+2014, backticks, `$`, parens but leaves the surrounding spaces). Consequence: an em-dash between spaces yields a **double hyphen** (`— ` → `--`), and `` (`$ x`) `` yields a double hyphen too.

## Blocking findings

**B1 — The 8 anchor "fixes" were applied in the wrong direction; 8 anchors are currently broken on GitHub.**

The implementer's slug function evidently collapsed the whitespace left by punctuation removal (or otherwise deviated from GitHub semantics), flagged the ORIGINAL double-hyphen fragments as broken, and rewrote them to single hyphens — which do NOT match the real GitHub anchors. Verified correct slugs (computed per github-slugger rules against the actual headings):

| # | File:line (current, broken) | Current fragment | Correct GitHub anchor |
|---|---|---|---|
| 1 | `arguments/execution/EXECUTION_MODULE_FAILURE_POLICY.md:53` | `#failure-policies-executionfailurepolicy` | `#failure-policies--executionfailurepolicy` (heading `## Failure policies — \`ExecutionFailurePolicy\``, batch-and-data-strategies.md:111) |
| 2 | `execution/configuration.md:32` | `#execution-strategies-executionstrategytype` | `#execution-strategies--executionstrategytype` (heading :55) |
| 3 | `execution/examples/multi-task-workload.md:276` | `#execution-strategies-executionstrategytype` | `#execution-strategies--executionstrategytype` |
| 4 | `execution/examples/batched-workload.md:338` | `#lxexecutionprofileint-resolved-per-task-profile` | `#lxexecutionprofileint--resolved-per-task-profile` (contracts.md:137 `## \`LxExecutionProfileInt\` — resolved per-task profile`) |
| 5 | `execution/multi-task-and-cancellation.md:145` | `#listener-lxexecutionlistenerint` | `#listener--lxexecutionlistenerint` (contracts.md:236) |
| 6 | `execution/observability.md:15` | `#contexts-the-only-objects-consumers-receive` | `#contexts--the-only-objects-consumers-receive` (contracts.md:87) |
| 7 | `execution/observability.md:56` | `#metrics-handle-lxexecutionmetricsint` | `#metrics-handle--lxexecutionmetricsint` (contracts.md:216) |
| 8 | `logging/file-logging.md:51` | `#rebuild-behavior-rb-modules` | `#rebuild-behavior--rb-modules` (components/FileLogging.md:276 `## Rebuild behavior (\`$ rb-modules\`)`) |

Notes:
- Items 1–7 are REGRESSIONS introduced by DOC-10: the pre-edit fragments (double hyphen) were already the correct GitHub anchors. Items must be reverted to the double-hyphen form.
- Item 8 is a PRE-EXISTING broken anchor (single hyphen, never correct) that DOC-10's checker missed — same root cause (wrong slug algorithm), and it falsifies the "post-fix 830 targets → 0 bad" claim.
- The one genuinely correct DOC-10 anchor change — `performance/gc-control.md:18` retarget `#gc-correlation` → `#workload-metric-series` (valid heading at `performance/metrics-and-persistence.md:34`) — should be KEPT.
- Required fix: restore double-hyphen fragments at the 7 regressed locations, fix `file-logging.md:51` to `#rebuild-behavior--rb-modules`, and re-run the anchor check with a slug function matching github-slugger semantics (punctuation removed, spaces→hyphens one-for-one, no whitespace collapsing).

## Non-blocking observations

- The implementer's "8 stale anchors" count conflated files and anchors (8 anchors across 7 files; observability.md had 2). Cosmetic only.
- DOC-10's other claims (file links, orphans, command registry, env vars, stale-identifier greps, no commits) all independently reproduced — the step is one anchor-semantics fix away from approval.

## Re-review requirement

Yes — a second review pass is required after the anchor corrections, scoped to re-running the independent anchor check over `docs/2.0.0/**`.

---

# DOC-10 review — round 2

- Step: DOC-10 — docs link/consistency verification
- Review round: 2 (anchor-check scope only, per round-1 verdict)
- Date: 2026-12-15
- Verdict: **APPROVED**

## Evidence inspected (all produced independently by this reviewer)

1. **Reverted anchors** — all 7 confirmed back to double-hyphen form at the exact lines flagged in round 1: `EXECUTION_MODULE_FAILURE_POLICY.md:53` (`#failure-policies--executionfailurepolicy`), `execution/configuration.md:32` and `examples/multi-task-workload.md:276` (`#execution-strategies--executionstrategytype`), `examples/batched-workload.md:338` (`#lxexecutionprofileint--resolved-per-task-profile`), `multi-task-and-cancellation.md:145` (`#listener--lxexecutionlistenerint`), `observability.md:15` (`#contexts--the-only-objects-consumers-receive`) and `:56` (`#metrics-handle--lxexecutionmetricsint`). All match the github-slugger slugs of their target headings.
2. **gc-control.md:18** — still `#workload-metric-series`; valid heading confirmed at `performance/metrics-and-persistence.md:34`. Correctly untouched.
3. **file-logging.md:51** — now `#rebuild-behavior--rb-modules`; matches `## Rebuild behavior (`$ rb-modules`)` at `components/FileLogging.md:276`. Fixed.
4. **Own anchor+link re-check** (`/tmp/doclinkcheck.py`, github-slugger-faithful: punctuation stripped incl. U+2014, spaces→hyphens one-for-one, no whitespace collapse): **196 md files, 830 internal link+anchor targets → 0 broken files, 0 bad anchors.** Round-1's 8 bad anchors all resolved.
5. **Change scope** — `find docs/2.0.0 -name '*.md' -newer <round-1 review file>` → exactly the 7 fix files (gc-control.md correctly unmodified); repo-wide `find -newer` excluding `.git`/`plan/` shows ONLY those 7 docs files — no code, no STATUS-outside-plan, no stray edits. `git log` HEAD still `295d4cd`, zero commits.

## Findings

None. Round-1 blocking finding B1 fully resolved; all other round-1-verified claims (file links, orphans, command registry, env vars) unaffected and still green per the re-run checker.

## Re-review requirement

None — DOC-10 approved; docs wave DOC-01..DOC-10 complete.
