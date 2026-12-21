# Section 02 — Content coverage plan

Scope of this section: the documentation-content work that gives **every
public API element** in `core/src/main/java` accurate, current docs — per the
binding user decisions logged in `STATUS.md`:

- **D-1 Granularity:** per-method pages. Every public method (and public
  field/constructor where declared) gets its own documented page, using the
  env-var-page fixed-skeleton precedent
  (`docs/reference/configuration/variables/<VAR>.md`: Name / Type /
  Required / Default / Purpose / Example / Used-by / Stored-in / Related +
  footer). Member tables are **not** the sole mechanism.
- **D-2 Gate scope:** **all ~368 public types** (360 top-level + 8 nested) —
  every public type AND every public method must be covered by the
  docs↔source drift gate (section 01).

Scale: ~368 public types, ~2,550–2,600 public members
(`research/api-inventory.md` §1–2). This section produces on the order of
**~2,900–3,000 new pages** (≈360 type pages + ≈2,600 member pages) plus index
wiring. That volume is intentional per D-1/D-2; tractability comes from
skeleton templates, package-area step grouping, and a trivial-member tier.

Evidence base:

- `research/api-inventory.md` — per-package census, largest surfaces
  (`ModuleManager` 97, `PerfMetricsFacade` 34, `ProcessingResult` 29,
  `ExecutionManagerModule` 26 …), contracts-vs-impl split.
- `research/docs-coverage-map.md` — ~190 uncovered types, existing
  granularity tiers, conventions, recommended structure.
- `research/drift-gate-design.md` — signature-block convention; gate extracts
  `public` signatures from fenced ```java blocks; type-level manifest
  `tools/docs/api-coverage.txt` (being re-scoped to all ~368 types by D-2).
- House docs: `docs/DOCUMENTATION_STANDARDS.md`,
  `docs/templates/subsystem-page.md`, `docs/development/maintenance.md`,
  `docs/api/README.md`, `docs/core/README.md`,
  `docs/api/interfaces/execution.md`,
  `docs/core/execution/ExecutionManagerModule.md`,
  `docs/reference/configuration/variables/execution/EXECUTION_MODULE_MAX_CONCURRENCY.md`.

## Decision 1 — Page model: type page + member pages

### Directory layout

```text
docs/reference/api/<package-path>/<Type>.md            # type page (overview + member index)
docs/reference/api/<package-path>/<Type>/<member>.md   # one page per public member
docs/reference/api/<package-path>/README.md            # per-package index (auto-shaped table)
docs/reference/api/README.md                           # tree index
```

- `<package-path>` mirrors the source package with `/` separators, e.g.
  `interfaces/execution`, `execution/models`, `modules/perf`,
  `tools/debugging`, `terminal/available_commands`.
- `<Type>` is the simple class/interface/enum name; `<member>` is a kebab-case
  slug (see Slug rules). A `Type.md` file and a `Type/` directory coexist in
  the same parent — this is deliberate: the type page is the entry point, the
  directory holds member pages.
- Rationale for `docs/reference/api/` (not `docs/api/` or `docs/core/`):
  `docs/api/` is the *narrative contract* tree (package overviews + usage
  examples, Javadoc-adjacent per D29); `docs/core/` is the *subsystem
  behavior* tree. Per-member reference pages are a third granularity tier —
  the env-var precedent lives under `docs/reference/configuration/`, so the
  member-reference tier lives under `docs/reference/api/`. Contract package
  pages in `docs/api/interfaces/*.md` remain the canonical owners of
  cross-member semantics, usage examples, and engine-integration narrative;
  they link into the member pages rather than restating them.

### Ownership rules (one canonical owner per fact)

| Fact | Canonical owner |
|------|-----------------|
| Exact public signature of a member | the member page's ```java signature block |
| Per-member semantics (purpose, params, returns, `ProcessingResult`/`LogStatus` meaning, nullability, idempotency, threading) | the member page |
| Type-level overview, role, lifecycle, invariants spanning members | the type page |
| Member inventory (name → link → one-line purpose) | the type page's member-index table |
| Package/subsystem narrative, usage examples, diagrams | existing `docs/api/**` and `docs/core/**` pages (unchanged owners; they link to type/member pages) |
| Env vars, commands-as-UX, behavior flows | unchanged — `docs/reference/configuration/`, `docs/operations/`, `docs/core/**` |

Consequences:

- Existing pages (`docs/api/interfaces/*.md`, `docs/api/components/*.md`,
  `docs/core/**`) are **not deleted**; they keep narrative ownership and gain
  links to the new reference tree. Where they currently embed signature
  blocks, those blocks stay (they feed the gate) — duplication of a
  *signature string* across an overview page and a member page is accepted
  because the checker dedupes by signature (drift-gate-design §3-C); prose is
  never duplicated.
- `docs/api/interfaces/*.md` pages additionally get a "Reference" link block
  pointing at `docs/reference/api/interfaces/<subpackage>/` so contract
  readers reach member pages.

### Member-page templates

Two skeletons, both ending with the mandatory footer. Section names adapt the
env-var skeleton; `N/A — <reason>` where a section does not apply.

**Full template** (behavioral members — anything returning
`ProcessingResult`, mutating state, carrying lifecycle/threading/ordering
semantics, or with non-trivial parameters):

```markdown
# <Type>.<methodName>

**Source:** `io.github.dp3510.core.<pkg>.<Type>` — `<Type>.java:<line>`
**Type page:** [<Type>](../<Type>.md)
**Package index:** [<subpackage>](../README.md)
**Audience:** <consumers | contributors | operators>

## Signature

```java signature
<verbatim public signature line(s), exactly as extracted by the gate —
see Gate-format note below>
```

## Purpose

<2–5 sentences, verified against source: what it does, when it runs,
caller-observable effects.>

## Parameters

| Parameter | Type | Meaning / constraints |
|-----------|------|------------------------|
| `x` | `String` | … |

## Returns

<Return type + `ProcessingResult` success payload / error `LogStatus`
semantics per DOCUMENTATION_STANDARDS.md rule 3; `void`/primitive → N/A
where meaningless but still state the contract.>

## Example

<Minimal runnable-shaped usage or `N/A — self-evident accessor`.>

## Used by

| Caller | Context |
|--------|---------|
| `<fqcn>` | <where/why invoked> |

## Related

- <type page, sibling member pages for paired operations, contract page>

---

**Last verified:** 2.0.0-beta-01-SNAPSHOT — <YYYY-MM-DD>
```

**Trivial template** (getters, setters, one-line accessors, `toString`,
trivial constructors, constant fields — members whose entire contract is
"returns/sets field X"): same header + Signature + Purpose (one line) +
Related + footer; `Parameters`/`Returns`/`Example`/`Used by` collapse to a
single `## Notes` line or are omitted per the template's `N/A` rule. Target
≤25 lines. Trivial pages still carry the signature block — same
` ```java signature ` fence as the full template — D-2 coverage is
not negotiable — but prose depth is minimal.

**Field pages:** public fields/constants get member pages too (kind noted in
the header line, e.g. `# <Type>.<FIELD>`); no Parameters/Returns sections.
**Constructors:** page slug `constructor` (or `constructor-2`, `constructor-3`…
in source declaration order when overloaded); signature block shows the
constructor declaration.

### Slug and overload rules

**Section 01 is the source of truth** for the slug algorithm (the drift gate
derives expected paths from source — any deviation = FAIL). Summary of the
binding rules:

- Slug = acronym-aware kebab-case of the member name (`runWorkload` →
  `run-workload.md`, `getEffectiveMaxConcurrency` → `get-effective-max-concurrency.md`,
  `getMemoryMXBean` → `get-memory-mx-bean.md`); `_` → `-`.
- Overloads share the base slug suffixed `-2`, `-3`… in source declaration
  order; the type-page member index disambiguates with the signature.
- Constructors: `constructor.md`, `constructor-2.md`, …
- Fields: declared name verbatim as the slug (`MAX_CONCURRENCY.md`) — the
  documented exception to kebab-case; recorded in `docs/reference/api/README.md`.
- Inner/nested types: `<Outer>-<Inner>.md` type page + `<Outer>-<Inner>/`
  member dir in the same package path (`Outer.Inner` →
  `ProcessingResult-LogStatus.md` + `ProcessingResult-LogStatus/<slug>.md`).
  `-` cannot appear in Java identifiers, so the mapping is unambiguous.

### Index wiring (how 3,000 pages stay navigable)

- **Per-package `README.md`** (`docs/reference/api/<package-path>/README.md`):
  one table — `Type | Kind | Public members | Type page` — listing every
  public type in that source package. Written/updated by the step that owns
  the package; rows are added as types are documented, never ahead of the
  pages they link to (check-links gate enforces this).
- **Type page member index:** table `Member | Kind | Signature (short) |
  Page` linking every public member page. This is the per-type catalog;
  it is generated mechanically from source during the step and verified
  member-for-member (the step's coverage checklist IS this table).
- **`docs/reference/api/README.md`:** tree of package indexes, one row per
  package with type/member counts — updated by the final integration step.
- **Existing narrative pages** (`docs/api/**`, `docs/core/**`) link to type
  pages only (never to individual member pages) — keeps link depth sane and
  preserves one-owner-per-fact.
- Footer rule applies to every page (`check-freshness.py`); the
  `**Last verified:** 2.0.0-beta-01-SNAPSHOT — <date>` line is the last
  non-empty line.

## Decision 2 — Gate scope: all ~368 types (D-2)

- `tools/docs/api-coverage.txt` (section 01) enumerates **all ~368 public
  types including nested** (census: 360 top-level + 8 nested such as
  `ProcessingResult.LogStatus`, `Output.OutputStatus`,
  `CoreBootstrapModule.Builder`). Section 01's `--list-types` output is the
  authoritative manifest.
- Every public member of every in-scope type must appear in a ```java
  signature block on its member page; every in-scope type's declaration must
  appear on its type page. Getters/setters/fields are in scope — D-2 leaves
  no trivial-member exemption.
- **Gate-format handshake — RESOLVED (both sections agree):** section 01
  defines two block kinds. Type pages carry a ` ```java signature ` block
  whose first line is the `public class|interface|enum` declaration
  (self-describing owner, legal anywhere). Member pages carry a
  ` ```java signature ` block containing **only** the member's `public`
  signature line(s) — no type declaration — legal **only** under
  `docs/reference/api/`, with the owner type resolved from the file path
  (`<Type>/<member>.md`). Member-page `## Signature` blocks therefore
  contain signature-shaped lines only (multi-line parameter lists allowed
  per the one-param-per-line style). This plan writes to that contract.
- Frozen-tree exclusion (`docs/<digit>*/`) and `docs/templates/` exemption
  are unaffected — `docs/reference/api/` is evergreen.

## Decision 3 — Step decomposition (42 steps, 8 waves)

Grouping rule: one step = one package-area cluster sized so a fresh-context
implementer produces roughly **30–90 member pages + their type/index pages**
in one session. Large surfaces are split by member count (ModuleManager,
execution runtime, debugging, perf). Steps touching disjoint
`docs/reference/api/<pkg>/` trees AND disjoint narrative pages run in the
same wave; every step also updates its package `README.md` index (inside its
own directory — no cross-step file conflicts).

Contract packages are scheduled first (highest consumer value, sources
already Javadoc-documented → fastest verification), then core/execution,
then tools/terminal/misc, then index integration.

| id | Title | Source area | Member pages ≈ | Wave |
|----|-------|-------------|----------------|------|
| content-01a | interfaces/execution contracts A (workload/task/cycle/data types) | `interfaces/execution` | ~80 | W1 |
| content-01b | interfaces/execution contracts B (manager/listener/contexts types) | `interfaces/execution` | ~80 | W1 |
| content-01c | interfaces/execution contracts C (profile/metrics/cancellation + remaining types) | `interfaces/execution` | ~80 | W1 |
| content-03 | interfaces/configuration (10 types) | `interfaces/configuration` | ~90 | W1 |
| content-04 | interfaces/lifecycle (10 types) | `interfaces/lifecycle` | ~80 | W1 |
| content-05 | interfaces/logging (10 types) | `interfaces/logging` | ~80 | W1 |
| content-06 | interfaces/security (10 types) | `interfaces/security` | ~80 | W1 |
| content-07 | interfaces/performance (9 types) | `interfaces/performance` | ~70 | W1 |
| content-08 | interfaces/registry (7 types) | `interfaces/registry` | ~60 | W1 |
| content-09 | interfaces/terminal (7 types) | `interfaces/terminal` | ~50 | W1 |
| content-10 | interfaces small packages (commands 4, environment 4, modules 4, progress 4, network 1) | `interfaces/*` | ~60 | W1 |
| content-11 | execution/spi contracts (11 types) | `execution/spi` | ~80 | W2 |
| content-12 | core package — ModuleManager part 1 (accessors/registries ~50 members) | `core` | ~50 | W2 |
| content-13 | core package — ModuleManager part 2 (mutation/module-mgmt ~47 members) + ModuleManagerModule | `core` | ~50 | W2 |
| content-14 | core package remainder (CoreVersion, bootstrap/registry progress modules, etc.) | `core` | ~40 | W2 |
| content-15 | execution runtime modules A (manager/scheduler/resolver/cancellation/worker-pool ~9 types) | `execution` | ~90 | W2 |
| content-16 | execution runtime modules B (strategies/contexts/processors/support ~9 types) | `execution` | ~90 | W2 |
| content-17 | execution runtime modules C (remaining modules/contexts ~7 types) | `execution` | ~80 | W3 |
| content-18 | execution/models part 1 (~14 types) | `execution/models` | ~80 | W3 |
| content-19 | execution/models part 2 (~14 types) | `execution/models` | ~80 | W3 |
| content-20 | modules/ config POJOs (10 types, mostly trivial accessors) | `modules` | ~80 | W3 |
| content-21 | modules/perf modules A (~9 types) | `modules/perf` | ~80 | W3 |
| content-22 | modules/perf modules B (~9 types incl. PerfMetricsFacade 34) | `modules/perf` | ~90 | W4 |
| content-23 | modules/perf/models (17 types, trivial-heavy) | `modules/perf/models` | ~100 | W4 |
| content-24 | tools root components (ProcessingResult 29, Parse 14, Output 18, Sensitive, EnvironmentModule 22) | `tools`, `tools/security` | ~90 | W4 |
| content-25 | tools/debugging part 1 (sinks/formatting ~10 types) | `tools/debugging` | ~80 | W4 |
| content-26 | tools/debugging part 2 (pipeline LogEvent/Generator/Processor/Router ~10 types) | `tools/debugging` | ~80 | W4 |
| content-27 | tools/debugging part 3 (TaskLogSession/TerminalSessionCapture/RuntimeDegradedMode/events + audit ~9 types) | `tools/debugging`, `tools/debugging/audit` | ~80 | W5 |
| content-28 | tools/progress part 1 (renderers/controllers ~8 types) | `tools/progress` | ~70 | W5 |
| content-29 | tools/progress part 2 (runners/session internals ~7 types) | `tools/progress` | ~60 | W5 |
| content-30 | tools misc (network 5, performance 3, adapters 2) | `tools/network`, `tools/performance`, `tools/adapters` | ~60 | W5 |
| content-31 | terminal modules + tools helpers (TerminalModule, CommandController, 12 helpers ~14 types) | `terminal`, `terminal/tools` | ~50 | W5 |
| content-32 | terminal available_commands — ALL 28 commands merged (was A/B split; ~60 pages, one session) | `terminal/available_commands` | ~60 | W6 |
| content-34 | security (12 types) | `security` | ~90 | W6 |
| content-35 | registry (7 types) | `registry` | ~90 | W6 |
| content-36 | builders subtree (14 types) | `builders` | ~80 | W6 |
| content-37 | misc small packages (secrets, processing, setters, loaders ~14 types) | `secrets`, `processing`, `setters`, `loaders*` | ~60 | W6 |
| content-38 | docs/reference/api index tree + per-package READMEs consolidation | all `docs/reference/api/**` | — | W7 |
| content-39 | Narrative-page link pass: add Reference links from `docs/api/interfaces/*.md`, `docs/api/components/*.md`, owning `docs/core/**` pages | `docs/api/**`, `docs/core/**` | — | W7 |
| content-40 | `docs/reference/api/README.md` + `docs/README.md` + `docs/api/README.md` count/table updates; env-var count reconciliation | top-level indexes | — | W8 |
| content-41 | Final coverage sweep: reconcile member-index tables vs source census; verify manifest ⊆ documented types | all | — | W8 |
| content-42 | Gate-proof step: `check-docs.sh` green + spot-check `check-api-surface.py` output against manifest | `tools/docs/` evidence | — | W8 |

**Total: 42 active steps** (ids `content-01a/b/c`, `content-03`…`content-32`,
`content-34`…`content-42`; `content-01`/`content-02` superseded by the 01a/b/c
split, `content-33` merged into `content-32`). Steps marked ≈member-pages are
estimates from `api-inventory.md` §2–3; the implementer recounts per package
before starting and may split a step further if a package's real member count
exceeds ~100 — record any split in `STATUS.md` as a deviation, do not
silently merge.

Note on `docs/api/components/` types (`ProcessingResult`, `Parse`, `Output`,
`Sensitive`, `EnvironmentModule`): they are inside content-24's source scope;
their existing narrative pages stay canonical for prose/examples while member
pages own signatures — no double ownership (Decision 1 table).

## Decision 4 — Terminal commands under the per-method model

The earlier "one commands-reference page" recommendation is **superseded by
D-1**: each of the 28 `available_commands` types gets a type page + member
pages (`processing()` plus any helpers) like every other type — all in
content-32 (merged single step). What remains from the old recommendation: a single
**narrative catalog** `docs/core/terminal/commands.md` (command → `$` syntax →
purpose → side effects) stays as the human-facing UX owner, with each row
linking to the command's type page; the `$`-command table in
`docs/operations/` links to it (one-owner rule). `terminal/tools/` helpers are
internal: they still get type+member pages per D-2 (coverage is not
negotiable) but their type pages use the trivial template and
`Audience: contributors`.

## Decision 5 — Models and enums under the per-method model

Superseded granularity, same conclusion at new scale: `execution/models`
(28) and `modules/perf/models` (17) are POJOs/enums — their public surface is
almost entirely trivial accessors. They get the **trivial template** almost
exclusively: content-18/19/23 produce mostly ≤25-line getter/setter pages.
Enum *constants* are not members — they are documented in the enum type
page's constant table (type-page section `## Constants`); declared public
methods on enums still get member pages. Model type pages carry the
design-relevant prose (snapshot semantics, immutability, who consumes the
type) so the trivial member pages don't have to.

## Step schema

```text
### Step content-NN — <title>
- id: content-NN
- stage: docs
- title: <title>
- goal: every public type and every public member in <source area> has a
  type page and member page(s) under docs/reference/api/<package-path>/,
  verified against source, with package README index rows
- depends_on: [dg-05]         # every content step requires the drift gate
                            # (checker + manifest + pending file + stage-5
                            # wiring) to exist; content-38..42 additionally
                            # depend on all member-page steps (01a/b/c,
                            # 03..32, 34..37)
- touches: [docs/reference/api/<package-path>/**,
           tools/docs/api-coverage-pending.txt (delete this step's
             FQN / FQN/<slug> lines on completion),
           docs/api/interfaces/<subpackage>.md (link block, interfaces steps only),
           docs/core/<area>/ (narrative link additions where owned)]
- inputs: [research/api-inventory.md, research/docs-coverage-map.md,
           research/drift-gate-design.md, docs/DOCUMENTATION_STANDARDS.md,
           docs/reference/configuration/variables/ (skeleton precedent),
           tools/docs/check-api-surface.py + api-coverage.txt +
             api-coverage-pending.txt (gate contract — section 01),
           core/src/main/java/<source package>]
- outputs: [docs/reference/api/<package-path>/<Type>.md ×N,
           docs/reference/api/<package-path>/<Type>/<member>.md ×M,
           docs/reference/api/<package-path>/README.md,
           tools/docs/api-coverage-pending.txt (this step's lines removed)]
- acceptance:
  - coverage checklist: a table in the step's review notes listing EVERY
    public type and EVERY public member of the step's source area with its
    page path — no omissions (this table is the D-2 evidence)
  - every member page has the header triple (Source / Type page / Package
    index / Audience), a ```java signature block matching source verbatim,
    the mandatory footer `**Last verified:** 2.0.0-beta-01-SNAPSHOT — <date>`
  - full-template pages document ProcessingResult payload/error LogStatus
    semantics (DOCUMENTATION_STANDARDS.md rule 3); trivial-template pages
    are ≤ ~25 lines and still carry the signature block
  - package README.md lists every type produced — for split groups the
    NON-OWNER steps instead report their rows via `STATUS.md` notes and the
    owning step (named in the index-ownership rule) writes them; no links
    to pages that do not exist yet
  - this step's `FQN/<slug>` member-pending lines are removed from
    `tools/docs/api-coverage-pending.txt` (the pending file is emitted
    member-level by `--emit-pending` — section 01 D1; no bare-FQN expansion
    step exists)
  - `python3 tools/docs/check-api-surface.py --only <package-path>` passes
    for the step's package tree
  - `bash tools/docs/check-docs.sh` exits 0
- size: one package-area cluster (~30–90 member pages)
```

**Per-step acceptance checklist (all content steps):**

1. `bash tools/docs/check-docs.sh` green.
2. Header/skeleton/footer checklist per page (full vs trivial template).
3. Signature blocks verbatim from source — the exact `public` line(s) the
   gate extracts (multi-line signatures accumulated to balanced `)`), fenced
   as ` ```java signature `.
4. Member-index table on each type page matches the source member list
   exactly (the coverage evidence).
5. No invented behavior — defaults/commands/env claims cite source.
6. Narrative pages touched only to add links — no prose moved or duplicated.
7. `check-api-surface.py --only <package-path>` green for the step's tree;
   the step's pending-file lines deleted.

## Wave analysis

| Wave | Steps | Parallel-safety rationale |
|------|-------|---------------------------|
| W1 | content-01a/b/c, content-03 … content-10 | 11 steps: interfaces/execution split THREE ways (~80 pages each — was over-ceiling at 2×120) + one step per other `interfaces/*` subpackage — disjoint `docs/reference/api/interfaces/<subpackage>/` trees; the execution trio shares `interfaces/execution/` but writes disjoint type dirs — package README + `docs/api/interfaces/execution.md` link block owned by content-01c (last). Highest-value contracts land first. |
| W2 | content-11 … content-16 | spi + `core/` + execution-runtime A/B: disjoint reference trees (`spi/`, `core/`, `execution/` runtime subdir vs `execution/models/`). content-12/13 split ModuleManager by member range — same `core/` tree, serialized via depends_on? No: they write disjoint member-page filenames under `core/ModuleManager/`; type page `ModuleManager.md` is owned by content-13 only (content-12 writes member pages + a stub index section merged by 13 — see note). |
| W3 | content-17 … content-20 | execution runtime C + execution/models A/B + modules POJOs: disjoint trees (`execution/` modules vs `execution/models/` vs `modules/`). |
| W4 | content-21 … content-24 | perf modules A/B + perf models + tools root: content-21/22 share `modules/perf/` tree but disjoint type dirs; serialized anyway (different waves not required — kept same wave only if filenames disjoint; marked depends_on content-22→21 to be safe since both may touch `modules/perf/README.md`). tools root (`tools/`, `tools/security/`) disjoint. |
| W5 | content-25 … content-31 | debugging A/B/C + progress A/B + tools misc + terminal modules/helpers: debugging parts share `tools/debugging/` tree — split by type subdirectory (`sinks/`, `pipeline/` filenames differ); package README.md owned by content-27 (last debugging step) to avoid index conflicts; progress split likewise with README owned by content-29. |
| W6 | content-32, content-34 … content-37 | terminal commands (single merged step — all 28) + security + registry + builders + misc: disjoint trees; `terminal/available_commands/README.md` owned by content-32. |
| W7 | content-38, content-39 | Index consolidation + narrative link pass: depends on ALL content steps (needs every type page to exist before package READMEs list them). |
| W8 | content-40 … content-42 | Top-level indexes, coverage sweep, gate proof: strictly sequential, depends on W7. |

**Index-ownership rule (what makes waves parallel-safe):** within a split
group, exactly one step owns the package `README.md`; earlier steps in the
group write only their type/member pages and report their rows to the owner
step via `STATUS.md` notes. Type pages for split types (ModuleManager) are
owned by the later step; earlier steps deliver member pages only. Named
owners: `tools/debugging/README.md` → content-27, `tools/progress/README.md`
→ content-29, `terminal/available_commands/README.md` → content-32,
`interfaces/execution/README.md` → content-01c, `execution/models/README.md`
→ content-19, `modules/perf/README.md` → content-22, `core/README.md` →
content-14, `execution/README.md` → content-17 (last step of each split
group).

**Shared-file audit:** the only files multiple steps could touch are
per-package `README.md` indexes (resolved by the ownership rule) and
`docs/api/interfaces/execution.md` (the content-01a/b/c trio shares it —
the link block is added ONCE by content-01c, the last execution step;
01a/01b do not touch it). Top-level `docs/**/README.md` files are touched
only by content-40–42.

## Open questions

1. ~~Gate extractor handshake~~ **RESOLVED** — section 01 implements the
   two-block-kind convention; see Decision 2.
2. ~~Nested/inner public types~~ **RESOLVED** — `Outer-Inner.md` +
   `Outer-Inner/<slug>.md`; section 01 owns the mapping.
3. **Step-size ceiling.** 42 steps assumes ≤~90 member pages/step. If review
   finds trivial pages can be batched faster, steps may merge; if verified
   content slows below ~30 pages/session, split further — either way record
   in `STATUS.md`.
4. **`docs/api/interfaces` narrative duplication.** Contract pages keep their
   embedded signature blocks AND link to member pages — accepted signature
   duplication (checker dedupes); confirm no reviewer objects to the same
   signature appearing in two trees.
5. **Auto-generated indexes.** Per-package READMEs and type-page member
   indexes are mechanical — a small generator script (`tools/docs/`) could
   produce them from source; out of scope for this initiative unless
   orchestrator approves a tools step (would also serve the drift gate).
6. **Env-var page count reconciliation** (~130 vs 122, coverage-map open
   question) still owed before content-40 writes final index counts.
7. ~~Non-`public` surface~~ **RESOLVED** — section 01 confirms `protected`/
   package-private members are out of scope; bare interface constant fields
   would be ungated (none exist today — OQ-2 there).
