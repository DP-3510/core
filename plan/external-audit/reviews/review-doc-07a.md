# Review — doc-07a: maintenance process page + CONTRIBUTING pointer

**Verdict: CHANGES-NEEDED** (two small factual fixes inside `docs/development/maintenance.md`; everything else verified clean)

Reviewer: independent subagent review, 2026-12-16, repo `DP-3510/core` @ `dev` (all doc-07 work uncommitted on dev, per program convention).

## What was verified

### 1. `docs/development/maintenance.md` (167 lines, 8 sections) vs reality

**Accurate:**

- **Scope section** correctly limits maintenance to the evergreen top-level `docs/` tree and exempts frozen `docs/<version>/` snapshots — matches `tools/docs/check-freshness.py` (`FROZEN_DIR_RE = ^docs/\d[^/]*/`) and `docs/development/versioning.md`.
- **Freshness-marker semantics** (`Last verified` = claims re-verified against source, update only on re-verification, drift = defect, no deprecated stubs) match `docs/DOCUMENTATION_STANDARDS.md` §footer (lines 32–38) verbatim in substance.
- **Staleness thresholds** warn>180d / fail>365d, evergreen-only, frozen-exempt — exact match to `check-freshness.py` (`WARN_DAYS = 180`, `FAIL_DAYS = 365`) and the decomposition's suggested defaults (doc-07-decomposition.md §3.2, §6.2).
- **Blocking gate section**: `check-docs.sh` does run as the `docs` job in `.github/workflows/ci.yml` (job `docs`, `run: bash tools/docs/check-docs.sh`, "Blocking per decision D25"). The 4-stage enumeration is **accurate, not an overclaim** — `tools/docs/check-freshness.py` exists in the working tree and is wired as stage 4; the page correctly attributes it to "the doc-07b sub-step of this same process" rather than claiming doc-07a built it. Stage order (markdownlint → links → mermaid → freshness) matches the script.
- **Guarantees-registry integration**: Status enum `covered` / `partial` / `documented-limitation` matches `REGISTRY_STATUSES` in check-freshness.py and the legend table in `docs/testing/guarantees-registry.md` (lines 25–29). "`partial` never silently upgraded" mirrors the registry's own legend wording. "`plan/` never linked from `docs/`" is consistent with the uncommitted-on-dev convention.
- **Quarterly checklist** covers all five items from decomposition §3.1 outline item 5 (gate, stale sweep, registry review, IA drift, audit note output).
- **Annotation conventions** section correctly records the true-while-uncommitted rule and defers removal to the publication sweep.
- All 8 outline sections from doc-07-decomposition.md §3.1 are present; no contradiction with `versioning.md` (its stale-page rule at line 50 is operationalized, not contradicted) and none with `AGENTS.md` (page asserts maintainer review for doc PRs — consistent with the dev-first/public-repo rules; it does not discuss branch mechanics, so no conflict).

**Inaccurate / incomplete (required fixes):**

1. **Footer date is in the future.** Line 167: `**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-17`. Today is 2026-12-16; every sibling page uses 2026-12-16. The page's own freshness lint emits `WARN docs/development/maintenance.md:167: footer date [2026-12-17] is in the future`. Self-inflicted warning on a page that defines the freshness regime — fix the date to 2026-12-16.

2. **Exemption list is misstated and not mirrored.** Lines 47–51 say frozen trees "are also exempt from footer enforcement **where they predate the footer convention**" and that "the lint's exact exemption list … must stay mirrored on this page". Reality in `check-freshness.py`: `is_exempt()` exempts `docs/<digit>…` frozen trees from **all** freshness rules unconditionally (footer presence AND staleness — the docstring states this explicitly), and additionally exempts `docs/templates/` (`EXEMPT_PREFIXES`). The page (a) adds a conditional ("where they predate") the code does not have, and (b) never mentions the `docs/templates/` exemption, so the page's own mirroring claim is currently false. Per decomposition §3.2, exemptions must be enumerated in the script header **and** the maintenance page. Fix: state that frozen `docs/<version>/` trees are exempt from all freshness rules (footer + staleness), and enumerate `docs/templates/` as the second exemption.

### 2. `CONTRIBUTING.md` edit

- Adds one bullet under contributor requirements: keep `bash tools/docs/check-docs.sh` green + follow `docs/development/maintenance.md`. Accurate description of the gate (names all four checks correctly: "markdownlint, internal-link and Mermaid checks, and the freshness lint"). Link `docs/development/maintenance.md` resolves — verified via `check-links.py` (OK, 0 unresolved for the touched files).

### 3. Index edits

- `docs/development/README.md`: new table row for `maintenance.md` with an accurate one-line description. Correct.
- `docs/README.md`: development-row status updated to include `+ [maintenance.md](development/maintenance.md) (doc-06/doc-07a)` — minimal, correct. (Pre-existing line 63 "stale pages are listed in the maintenance process owned by doc-07" is program jargon in a published page and could now link `development/maintenance.md`, but it predates this sub-step — observation only, not a blocker.)

### 4. `check-docs.sh` run

```
== markdownlint (286 files) ==
Summary: 3 issues in 1 file
docs/core/terminal/README.md:75/87/106 error MD036/no-emphasis-as-heading
```

**Suite is currently RED — but not on doc-07a's files.** The failure is `docs/core/terminal/README.md` (MD036 ×3), an in-flight sibling artifact outside doc-07a's declared touches (`maintenance.md`, two READMEs, `CONTRIBUTING.md`). Per review instructions this is noted, not held against doc-07a. File count is now 286 (implementer reported 259) — the tree has grown since their run; their green claim was plausibly true at authoring time.

Targeted re-run on doc-07a's files:
- `check-links.py` on the 4 touched files: **OK** (2 pre-existing known-violations in docs/README.md for planned `guides/`/`operations/` dirs, excluded by design).
- `check-freshness.py` on the touched files: **OK with 1 warning** — the future-date footer noted above.
- `maintenance.md` itself is markdownlint-clean (not among the 3 MD036 errors).

### 5. Workflow contradictions

None found. The page's claims about CI gating, review path, and frozen-tree rules are consistent with `ci.yml`, `AGENTS.md`, and `versioning.md`.

## Required changes (both confined to `docs/development/maintenance.md`)

1. Line 167: change footer date `2026-12-17` → `2026-12-16` (or the actual verification date).
2. Lines 47–51: correct the exemption description — frozen `docs/<version>/` trees are exempt from **all** freshness rules unconditionally; add `docs/templates/` to the enumerated exemptions so the page mirrors `check-freshness.py` as it claims.

## Notes for the parent agent

- `docs/core/terminal/README.md` MD036 failures belong to whichever doc-08 sub-step owns `docs/core/terminal/` — flag to the orchestrator; the blocking suite cannot go green until that lands.
- doc-07b (`check-freshness.py`) appears functionally complete in the working tree (rules, exemptions, registry enum all implemented per spec); this review verified the page against the *actual* script, which is the right call since both are uncommitted.
