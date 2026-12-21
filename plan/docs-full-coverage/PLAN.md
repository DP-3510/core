# PLAN — docs-full-coverage

- slug: `docs-full-coverage`
- created: 2026-12-17
- last-updated: 2026-12-17
- STATUS: APPROVED (user gate 2026-12-17; critic loop 3/3 discharged — see reviews/)

## 1. Goal

Every public element of the core API — all ~368 public types (360 top-level + 8 nested) and every public member (~2,600 methods/fields/constructors) — gets accurate, behavior-level markdown documentation under `docs/reference/api/`, AND a mechanical drift gate that fails `check-docs.sh` whenever source and docs diverge. User mandate: "each function, everything must be clear, always, and when we rework something, all must be present to the latest detail and updated in case of code update."

## 2. Scope

In scope:
- New `tools/docs/check-api-surface.py` — bidirectional signature checker (doc→source drift always; source→doc coverage gated by pending file).
- `tools/docs/api-coverage.txt` manifest (all public types) + `api-coverage-pending.txt` rollout-debt file.
- `docs/reference/api/<package-path>/` tree: one type page + one member page per public member, two templates (full / trivial ≤25 lines).
- `check-docs.sh` stage-5 wiring, standards/maintenance convention updates.
- Index integration (`docs/reference/api/README.md`, per-package READMEs, top-level index counts).

Non-goals:
- No Javadoc (house rule — docs live in markdown only).
- `docs/2.0.0/**` frozen tree untouched; `docs/templates/` exempt.
- No production-code changes — docs + docs-tooling only.
- `protected`/package-private members out of scope (none exist today).
- Enum constants get type-page `## Constants` tables, not member pages.

## 3. Current-state constraints

From `research/`:
- **api-inventory.md**: 360 public types, ~2,550–2,600 public members, 104 contract types; skew — interfaces/execution-spi carry signature blocks already, terminal/core/perf/models are bare.
- **docs-coverage-map.md**: ~190 types have no dedicated doc page (perf ~34, execution/models ~25, tools/debugging ~20, tools/progress ~15, terminal commands 28, builders 16, security 12); ~130 env-var pages establish the per-page skeleton precedent.
- **drift-gate-design.md**: docs already embed verbatim signature blocks — a source-parse + doc-parse bidirectional check needs zero CI workflow changes (rides existing `docs` job).
- House conventions: `**Last verified:**` footers enforced by `check-freshness.py`; signature info-string ` ```java signature ` is the new marker; `ProcessingResult` semantics must be described per member.

## 4. Conventions

DP-3510 docs style (see prior plans + `tools/docs/`): markdown only, no Javadoc; every page ends with `**Last verified:** 2.0.0-beta-01-SNAPSHOT — <YYYY-MM-DD>`; English sentence-case prose; signature blocks verbatim from source (4-space, one-param-per-line). Work on `dev`; never commit/push without explicit user request. Public Apache-2.0 repo.

## 5. Proposed structure

Two planner sections (authoritative detail lives there):
- `sections/01-drift-gate.md` — checker design: manifest+pending files, two block kinds (type-declaration vs member-signature), canon semantics, slug derivation (acronym-aware kebab, `-2/-3` overload ordinals, `constructor[-N]`, verbatim field names, `Outer-Inner` nested paths), rollout mechanics (pending=all → dormant coverage → per-step line deletion → dg-07 closer).
- `sections/02-content-coverage.md` — content plan: `docs/reference/api/` layout, full + trivial member-page templates, index wiring, 42-step/8-wave decomposition.

Key binding decisions (user, 2026-12-17): **D-1** per-method pages for every public member; **D-2** gate covers all ~368 types.

## 6. Step decomposition

50 steps total (8 gate + 42 active content). Live state in `STATUS.md`.

**Section 01 — drift gate (dg-01, dg-01b, dg-02…dg-07):**
- dg-01 checker engine v2 (+`--self-test` harness, `--list-types`, `--emit-pending`, `--only <pkg>`) []
- dg-01b self-test fixture suite (~250–300 lines; engine must not split) [dg-01]
- dg-02 manifest + pending files — pending emitted at MEMBER granularity (`FQN/<slug>` ×~2,600; bare FQN only for memberless types) [dg-01]
- dg-03 fence migration `docs/api/**` → ` ```java signature ` markers [dg-01]
- dg-04 drift reconciliation of existing signature corpus [dg-01, dg-03]
- dg-05 `check-docs.sh` stage 5 + README + ci.yml comment [dg-02, dg-04] — gate green with pending=all
- dg-06 standards/maintenance convention docs [dg-01]
- dg-07 post-rollout closer: pending-empty proof [dg-05, content-42]

**Section 02 — content coverage (42 active steps, 8 waves):**
- W1 content-01a/b/c + content-03…10: `interfaces/*` contracts (~810 members; execution split 3 ways after critic-2 sizing fix)
- W2 content-11…16: execution/spi + `core/` (ModuleManager split 12/13) + execution runtime A/B
- W3 content-17…20: execution runtime C + execution/models A/B + modules POJOs
- W4 content-21…24: modules/perf A/B + perf models + tools root components
- W5 content-25…31: tools/debugging A/B/C + tools/progress A/B + tools misc + terminal modules/helpers
- W6 content-32(merged commands),34…37: terminal commands (all 28, merged) + security + registry + builders + misc
- W7 content-38…39: index consolidation + narrative link pass (depends on ALL member-page steps)
- W8 content-40…42: top-level indexes + coverage sweep + gate proof (sequential)

Retired ids: `content-01`/`content-02` → `content-01a/b/c`; `content-33` → merged into `content-32`.

Rollout invariant: `check-docs.sh` is green at every commit boundary — pending file carries residual debt visibly until each content step deletes its member-slug lines; drift checking live from dg-05, coverage enforcement activates per-member as content lands.

## 7. Verification plan

- `bash tools/docs/check-docs.sh` — must stay green at every step boundary (stage 5 included after dg-05).
- `python3 tools/docs/check-api-surface.py --self-test` — embedded fixtures prove checker semantics before manifest lands (dg-01b owns the full suite).
- Per content step: `--only <package-path>` local verification + member-index table reconciled member-for-member against source census.
- dg-07: pending file empty + negative proof (inject drift → FAIL).
- No Maven test runs required (no code changes); docs gate is the verification surface.
- **Accepted residual (human-verified, not gated):** behavioral prose semantics (`Purpose`/`Returns`/`Used by`/`Example`) — the gate enforces signatures, page existence, enum constants, and field initializers only. maintenance.md (dg-06) codifies the re-verify-on-source-change policy.

## 8. Risks / open questions

- **Scale:** ~3,000 pages, 50 steps — largest docs initiative to date; per-step session sizing (~30–90 member pages) may need deviation-logged splits/merges.
- **dg-01 size:** engine ~600 lines + fixtures ~300 → split into dg-01/dg-01b (critic-2); engine must not split.
- **Pending-file merge contention** — mitigated by member-level emission (disjoint deletion sets); per-package pending files remain the fallback (section 01 OQ-5).
- **Implicit-public blind spot** — gate sees declared `public` only; convention requires `public`-declared members (dg-06).
- **Env-var count reconciliation** (~130 vs 122) owed before content-40.
- **Index-generator script** possible force multiplier — deferred unless orchestrator approves a tools step.
- Signature duplication between `docs/api/` narrative blocks and `docs/reference/api/` member pages — accepted, checker dedupes.
