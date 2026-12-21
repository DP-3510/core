# Review — unified-command-surface — CRITIC / ecosystem-correctness — round 2

Lens: ECOSYSTEM CORRECTNESS (re-verification of r1 findings F1–F5 + fresh pass for
new inconsistencies introduced by the r2 revision). Reviewed:
`sections/naming-spec.md`, `sections/execution-plan.md` (r2), cross-checked against
`sections/rename-manifest.md`, `research/{apps-commands,rename-impact}.md`, and live
code in `apps/feature-engine`, `apps/quant-research-engine`,
`sdks/core/.../CommandSetter.java`. Round-1 verdicts: `critic-ecosystem-r1.md`,
`critic-completeness-r1.md`.

Verdict: **CHANGES_REQUESTED** (one remaining stale line; all r1 findings otherwise verified fixed)

## R1 finding re-verification

- **F1 (phantom file / FE↔QRE misattribution) — FIXED.**
  `naming-spec.md` §3.6 lockstep note (line ~188) now explicitly corrects the
  attribution: `RunRandomEntriesSimulationCommand.java:89,101` "lives in
  quant-research-engine … update belongs to §3.7, not here." §3.7 lockstep
  (line ~214) carries the QRE-side edit requirement. `execution-plan.md`
  `app-qre-rename` goal (lines ~258–263) names the correct QRE path
  (`apps/quant-research-engine/.../commands/processing/RunRandomEntriesSimulationCommand.java`)
  and states the plural names "become aliases." `app-fe-rename` is gone,
  replaced by verify-only `app-fe-verify` (lines ~348–371) with `touches: []`.
  `research/rename-impact.md` §2.3 (line ~50) carries an explicit CORRECTION
  note; `research/apps-commands.md` no longer contains the misattributed claim
  (claim removed entirely — grep for `RunRandom` in that file: zero hits).
  Verified against filesystem: the file exists ONLY under
  `apps/quant-research-engine/.../processing/` (`find` confirms; no hit under
  `apps/feature-engine`).

- **F2 (core counts) — FIXED and arithmetic fully reconciles.**
  §3.1 header now reads "(30 `placeCommand` calls)"; result line (line ~128)
  reads "**20 canonical names** = 17 unchanged primaries + 3 new primaries
  (`rebuild-config`, `modules-stats`, `load-network-secrets`) + **11 hidden
  aliases** + **2 removals** (`run-stats`, `src-stats`). Total registrations
  after the change: 31 `placeCommand` calls (30 − 2 + 3)." Independent recount
  of the 30-row table: 17 unchanged + 11 alias + 2 removed = 30 rows; canonical
  set = 17 + 3 = 20; registrations = 20 + 11 = 31. ✓ (17 unchanged primaries
  include `secrets-stats` and `edit-env-var`, each listed as "unchanged |
  becomes canonical" — consistent.)

- **F3 (`list-<noun>` vs group namespaces) — FIXED.** §1.3 row (line ~61) now
  reads "Canonical prefix form (verb-first) OUTSIDE group namespaces (§1.4).
  Replaces infra-plane's `saved-*` …; group-internal enumerations such as QRE's
  `workspace-list` and `simulation-positions` are exempt and unchanged." No
  longer contradicts §1.4/§3.7.

- **F4 (`force-` vocab) — FIXED.** §1.1 now has a `force` row (line ~41):
  "Job modifier prefix … `force-catch-up` (RMDC)." §3.5's "documented in vocab"
  note is now accurate.

- **F5-path (infra-plane `command/main/`) — FIXED.** `app-infra-plane-rename`
  touches now use `additional_modules/command/main/L1HelpCommand.java`
  (singular `command`, line ~221), matching the real package.

## Execution-plan re-scope verification (completeness-critic r1 items, confirmed in this file)

- `app-mdc-verify`, `app-rmdc-verify`, `app-fe-verify` are VERIFY-ONLY with
  `touches: []`, zero-diff acceptance, and explicit escalation paths (lines
  ~308–371). FE step correctly states the plural-name message fix "belongs to
  QRE (`app-qre-rename`), NOT this repo" (line ~360).
- All `depends_on` are concrete: `[]` for Wave-1 steps, explicit ids for
  tests/docs/verify steps; `final-verify-all` depends on all terminal steps
  incl. `policy-gates` (lines ~413–415). Wave structure §2.3 consistent with
  the depends_on graph.
- `core-cmd-rename-docs` acceptance now has an explicit CHANGELOG.md criterion
  (lines ~128–130): historical entries may retain old names as dated records;
  current/unreleased entry must use canonical names.
- Gating text (lines ~23–29) correctly states the manifest EXISTS
  (`rename-manifest.md` binds `naming-spec.md` §3) and approval = ratifying
  dispositions + OQ-1..OQ-6. No phantom "manifest authoring" step remains.
- `policy-gates` step records OQ-1..OQ-6 incl. the RMDC REST policy note;
  PLAN.md 14-section assembly flagged as pending orchestrator task (§2.5).
  PLAN.md is indeed still a 5-line INTAKE stub — consistent with the flag.

## New finding introduced/left by the revision

### N1 — LOW: OQ-6 still lists "feature-engine (message fix only)" — contradicts the corrected spec

- Affected: `sections/naming-spec.md` §6 OQ-6 (line ~277):
  "apps/{infra-plane, quant-research-engine, **feature-engine (message fix
  only)**, market-data-collector (none), runtime-market-data-collector (none)}."
- Evidence: §3.6 (same file, line ~188) now states FE needs **no message
  edits** — "all point at unchanged names … no message edits needed in this
  repo." `execution-plan.md` §2.4 (lines ~503–505) lists feature-engine among
  "Verify-only repos get NO branch/commits." The "(message fix only)" phrase is
  a leftover from the pre-correction phantom-file attribution: there is no FE
  message fix anywhere in the plan anymore.
- Consequence: OQ-6 is ratified verbatim at the approval gate (`policy-gates`).
  As written it implies FE will produce a publication commit for a nonexistent
  edit — the exact confusion F1 was meant to eliminate, surviving in the one
  document the user signs off on.
- Required correction: update OQ-6's repo list to match §2.4 — real-change
  repos are `apps/{infra-plane, quant-research-engine}` only (plus the three
  sdks); drop "feature-engine (message fix only)" or mark all three verify-only
  apps "(none — verify-only, no commits)" for symmetry with the other two.

## Fresh sanity pass — other checks performed

- **Spot-check 1:** QRE alias claim verified — `L2CommandSetter.java:98-100`:
  `placeCommand("$ simulation-positions", new SimulationPositionsCommand())`
  and `placeCommand("$ inspect-positions", new SimulationPositionsCommand())`
  share one instance; §3.7's "`$ inspect-positions` stays hidden alias of
  `simulation-positions`" is literally correct (same instance, not just same
  class). 40 `placeCommand` lines confirmed.
- **Spot-check 2:** §3.1 recount (above) — 30 rows / 20 canonical / 11 aliases /
  2 removals / 31 post-change registrations all reconcile.
- **Spot-check 3:** `app-fe-verify` goal says "10 registered names" — enumerated
  list has exactly 10 (parse, delete, 3 stats, 4 remote-config/report, help). ✓
- `STATUS.md` still contains the stale sentence "execution-plan structure —
  left for the execution-plan owner / next revision" even though this r2 pass
  did apply those fixes; cosmetic only, orchestrator may refresh at next
  STATUS update. Not a plan defect.
- No other new inconsistencies found: §1.1 `force` row, §1.3 scoping, §3.6/§3.7
  lockstep notes, §4 alias policy, §5 out-of-scope, and §2.4 publication split
  are mutually consistent with the verify-only re-scoping.

## Open questions / unverified assumptions

- I did not re-run builds (read-only critique); build commands were verified in
  r1 against READMEs/AGENTS.md and are unchanged in r2.
- `research/apps-commands.md` fix was by deletion of the claim rather than an
  annotated correction (rename-impact.md got the explicit CORRECTION note).
  Acceptable — the file no longer asserts anything false — but a one-line note
  would keep the evidence trail symmetric. Optional, not required.

## Round recommendation

Single-line correction to OQ-6 (§6, line ~277). After that, a focused re-check
of that line suffices — no full re-review needed; the mapping tables and step
structure are verified sound.
