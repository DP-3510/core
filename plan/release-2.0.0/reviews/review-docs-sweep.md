# Review — docs sweep (release-2.0.0 hardening wave)

- **Step:** docs sweep — per-variable pages, known-issues hardening section, migration §6/§7, configuration/group READMEs, module-registry/secrets-management/ModuleManager notes (uncommitted `docs/**` changes, both evergreen and `docs/2.0.0` trees).
- **Stage:** review round 2 — 2026-12-22
- **Verdict: APPROVED**

## Round-1 recap

Round 1 (`CHANGES_REQUESTED`) found the docs still described
`EXECUTION_MODULE_BATCH_*` as live-resolved non-`ExecutionModule` knobs and
`TERMINAL_MAX_CONCURRENT_COMMANDS` as "not a module field", contradicting the
knob-formalization step that made both build-time module fields.

## Evidence inspected (round 2 — independently re-verified by reviewer)

- **B1 fix verified.** Per-var pages
  `docs/reference/configuration/variables/execution/EXECUTION_MODULE_BATCH_{QUEUE_CAPACITY,OFFER_TIMEOUT_MS}.md`
  now state: "**is** an `ExecutionModule` field … parsed once at module build …
  latched on the module POJO … `$ env-edit` takes effect only after `$ rb-modules`"
  and "`createBatchDistributor()` resolves the latched module per run through
  `ModuleManager.getExecutionModule()` … never a live env read"; "Stored in"
  sections name the `ExecutionModule` fields; Used-by tables cite
  `ExecutionModuleBuilder.build()` and drop the deleted
  `resolveBatch*` methods. Group READMEs (`variables/execution/README.md:40`,
  `arguments/execution/README.md:40`), master indexes (`variables/README.md:308`,
  `arguments/README.md:308`, `configuration/README.md:266`), `migration.md:313-317`
  (both trees), and `known-issues.md` (both trees) all carry the corrected
  "build-time module fields" wording. A repo-wide grep for the old phrasing
  ("not … ExecutionModule field", "live-resolved" batch section, "never fail the
  module build", "resolved live per run") returns zero stale hits.
- **B2 fix verified.** `TERMINAL_MAX_CONCURRENT_COMMANDS.md` (both trees) now
  documents "the **tenth `TerminalConfigurationsModule` knob**" with the gate's
  live per-dispatch env read stated precisely as a consumer-side nuance
  (same env name/default/`>=1`; invalid value degrades to 32 with WARNING on the
  live path only; module build rejects it). `variables/README.md:405` and
  `arguments/README.md:405` say "the ten `TerminalConfigurationsModule` values —
  including `TERMINAL_MAX_CONCURRENT_COMMANDS` — are parsed all-or-nothing".
  `terminal/README.md` (both trees), `known-issues.md` ×2, `migration.md:333`
  ("10 vars", knob listed inside the module set) and `:376`/`$ term-stats` row
  ("the 10 `TerminalConfigurationsModule` knobs") all consistent.
  `configuration/README.md:10` exception list correctly dropped the BATCH pair
  (now "three exceptions": FAILSAFE_MODE, NEVER_TERMINATE_MODE,
  TERMINAL_MAX_CONCURRENT_COMMANDS live-read).
- **Count claims verified against code:**
  - "18 `EXECUTION_MODULE_*` vars parsed / 17 `public final` fields" —
    `ExecutionModuleBuilder` parses 18 names (incl. `IS_CUSTOM`, a builder gate
    not a field); `ExecutionModule.java` has exactly 17 env-backed fields +
    internal `ARE_SET`. Correct.
  - "fourteen configuration objects" — `modules/` top level has exactly 14
    `.java` files (perf/ is a separate subpackage). Correct.
  - "thirteen `*_IS_CUSTOM` flags" — grep of all builders yields exactly 13
    distinct `*_IS_CUSTOM` env names including `MODULE_BUILDING_IS_CUSTOM`.
    Correct.
  - 165 variable pages — `find … -name '*.md' ! -name README.md | wc -l` = 165.
    Correct.
  - `environment-and-module-builders.md:197` "18 `EXECUTION_MODULE_*` vars"
    matches; `ModuleBuilderControllerModule.md` "ten `TERMINAL_*` knobs" matches.
- **Docs gate:** `bash tools/docs/check-docs.sh` run by reviewer →
  **docs checks: OK** (641 files; markdownlint 0 issues; links/mermaid/freshness
  OK; SKIP lines remain the pre-existing stale index entries for renamed-away
  env pages — not introduced by this step).
- Round-1 verified-clean items (all numeric bounds, stats-command
  registrations, env-rename table, secret-store-key divergence,
  MODULE_BUILDING_IS_CUSTOM page, collision contract, footers, frozen-tree
  convention) re-spot-checked and unchanged.

## Findings

None blocking. No new discrepancies found.

## Non-blocking observations

- `docs/2.0.0` mirrors omit `Last verified` footers — consistent with the
  frozen-tree convention observed in round 1; unchanged.
- The `docs/2.0.0/arguments` mirror of the terminal knob page retains a slightly
  different sentence ordering but identical semantics — fine.

## Disposition

Both round-1 blockers resolved with accurate, code-verified wording in both
doc trees. **APPROVED** — no further review pass required for this step.
