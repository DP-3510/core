# STATUS — docs-full-coverage

- Initiative: `docs-full-coverage`
- Title: Full API/behavior documentation coverage — every public function documented and kept in lockstep with code
- State: **PAUSED** (user decision 2026-12-17 — "no time for documenting something that might be changed or is still on active dev stage"; per-method docs = permanent update tax on ~3,000 pages)
- Work type: `impr` (docs infrastructure + content)
- Purpose branch: `dev`
- Target repository: `/home/main/Projects/Repositories/own/sdks/core` (read+write for docs; code read-only reference)
- Authorized read-only research roots: target repo only
- Mailbox: `orch/` present; no OPEN tasks relevant
- Last updated: 2026-12-17

## Scope decision (intake)

User requirement (2026-12-17): "must be all described — each function, everything must be clear, always, and when we rework something, all must be present to the latest detail and updated in case of code update."

Interpretation:
- EVERY public API element (types, methods, contracts) gets accurate documentation — not just subsystem overviews.
- Docs must be kept current automatically-ish: a drift-detection mechanism is REQUIRED (coverage gate comparing documented surface vs actual public API).
- House rule applies: no Javadoc — documentation lives in `docs/` markdown, enforced by `tools/docs/check-docs.sh`.

## Step table

50 steps — full detail in `sections/01-drift-gate.md` + `sections/02-content-coverage.md`; PLAN.md §6 has the index. Content ids: `content-01a/b/c` (execution trio), `content-03`…`content-32`, `content-34`…`content-42` (`content-01/02` superseded, `content-33` merged into 32).

| Step | Scope | Deps | Wave | State |
|---|---|---|---|---|
| dg-01 | check-api-surface.py engine + CLI + self-test harness | — | gate-W1 | implementing |
| dg-01b | --self-test fixture suite (~300 lines) | dg-01 | gate-W2 | planned |
| dg-02 | api-coverage.txt + member-level api-coverage-pending.txt | dg-01 | gate-W2 | planned |
| dg-03 | ` ```java signature ` fence migration docs/api/** | dg-01 | gate-W2 | planned |
| dg-04 | drift reconciliation of existing signature corpus | dg-01, dg-03 | gate-W3 | planned |
| dg-05 | check-docs.sh stage 5 + README + ci.yml comment | dg-02, dg-04 | gate-W4 | planned |
| dg-06 | standards/maintenance convention docs | dg-01 | gate-W2 | planned |
| dg-07 | post-rollout closer: pending-empty proof | dg-05, content-42 | gate-W5 | planned |
| content-01a/b/c + 03…10 | interfaces/* contracts (11 steps, ~810 members) | dg-05 | W1 | planned |
| content-11…16 | execution/spi + core/ + execution runtime A/B | dg-05 | W2 | planned |
| content-17…20 | execution runtime C + execution/models A/B + modules POJOs | dg-05 | W3 | planned |
| content-21…24 | modules/perf A/B + perf models + tools root | dg-05 | W4 | planned |
| content-25…31 | tools/debugging A/B/C + progress A/B + tools misc + terminal modules | dg-05 | W5 | planned |
| content-32, 34…37 | terminal commands (merged) + security + registry + builders + misc | dg-05 | W6 | planned |
| content-38…39 | index consolidation + narrative link pass | all member steps | W7 | planned |
| content-40…42 | top-level indexes + coverage sweep + gate proof | content-38,39 | W8 | planned |

## Research (complete 2026-12-17)

- research/api-inventory.md — 360 public types, ~2600 members, 104 contract types, per-package census, Javadoc skew (interfaces done, terminal/core bare)
- research/docs-coverage-map.md — ~190 uncovered types mapped by package; conventions; granularity precedents
- research/drift-gate-design.md — recommended check-api-surface.py bidirectional signature gate + api-coverage.txt manifest

## User decisions (2026-12-17, planning gate pre-input)

- **D-1 Granularity:** per-method pages — every public method gets its own documented entry (env-var-page skeleton precedent), NOT just member tables.
- **D-2 Gate scope:** ALL 360 public types — the drift gate requires doc coverage for the entire public surface, including modules, models, commands, builders.

## Pause record (2026-12-17)

- User rescoped: full per-method coverage rejected due to maintenance burden during active development.
- dg-01 engine drafted but NOT landed: `drafts/check-api-surface.py` (~1500 lines, 15/15 self-test, 368-type census verified). Review verdict was CHANGES_REQUESTED (2 majors: implicit-public interface methods like `EmergencyReporterInt.report`, nested-type member over-attribution in doc blocks) — unresolved, frozen as draft.
- Nothing committed; `tools/docs/` untouched; `check-docs.sh` has no stage 5.
- Resume conditions: API stabilizes (post-2.0?), or user picks a lighter tier (contracts-only / type-level / coverage-gaps — options were presented).

## Deviation log

- 2026-12-17 dg-01: spec assumed zero `protected` members; census found 8 real ones in `AbstractDataStrategyModule`. ADJUDICATED: protected members are first-class documented members (kind=protected), not a tripwire — spec updated in sections/01.

- 2026-12-17 intake: scoped as docs-coverage initiative. Open design questions for planning: method-level vs type-level granularity, per-package reference layout, drift-gate mechanism (source-parse vs javap vs signature-hash), frozen docs/2.0.0 exclusion, scale (~360 public types).

## Verification evidence log

(populated during execution)

## Publication record

(not started — purpose branch `dev`)
