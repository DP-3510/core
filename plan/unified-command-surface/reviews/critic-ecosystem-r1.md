# Review — unified-command-surface — CRITIC / ecosystem-correctness — round 1

Lens: ECOSYSTEM CORRECTNESS (rename-mapping completeness/consistency vs research
inventories, verb-semantics coherence, hidden-alias and `replaceCommand` mechanics,
layer-ordering hazards, double/missed renames, singular/plural and stats/status
consistency). Reviewed: `sections/naming-spec.md`, `sections/execution-plan.md`,
`sections/rename-manifest.md`, `research/{core-sdk-commands,apps-commands,rename-impact}.md`
(PLAN.md STATUS: INTAKE; no prior reviews).

Verdict: **CHANGES_REQUESTED**

The mapping tables themselves are complete and accurate — every production setter in
the ecosystem was grep-verified and every registered name is accounted for exactly
once. However, the spec contains one factual misattribution that places a nonexistent
file/edit in the feature-engine step, two arithmetic errors in the core result line,
and one internal contradiction between the `list-` suffix rule and the group-namespace
exemption. These are correctable without redesign.

## Findings (ordered by severity)

### F1 — MEDIUM: phantom file/edit attributed to feature-engine; the plural-name messages live in quant-research-engine

- Affected: `sections/naming-spec.md` §3.6 (feature-engine lockstep note, ~line 187);
  `sections/execution-plan.md` `app-fe-rename` goal (~lines 284-287);
  root cause also in `research/apps-commands.md` §2.3 (~line 50) which attributes
  `RunRandomEntriesSimulationCommand.java:89,101` to feature-engine.
- Evidence: `RunRandomEntriesSimulationCommand.java` does NOT exist anywhere under
  `apps/feature-engine/` (verified by `find`). The file is
  `apps/quant-research-engine/quant-research-engine/src/main/java/io/github/dp3510/quant_research_engine/additional_modules/commands/processing/RunRandomEntriesSimulationCommand.java:89,101`,
  where `[$ reload-remote-configs]` / `[$ reload-remote-reports]` are the CURRENT
  registered canonical (plural) names — i.e. NOT "already stale vs its own setter"
  as §3.6 claims. In QRE the plural is the live spelling today; it becomes an alias
  only after the QRE rename. `research/rename-impact.md` §2.3 tail attributes the same
  lines to QRE correctly, so the research base is internally inconsistent.
- Additional evidence that FE needs no such edit: FE's only embedded `[$ ...]`
  references are `[$ startup-stats]`/`[$ strategies-stats]`
  (`Processing.java:94`, `ParseBinanceMarketDataCommand.java:105,216`,
  `DeleteParsedFeaturesCommand.java:85,195`) — all unchanged names.
- Required correction: delete the FE attribution from naming-spec §3.6 and from the
  `app-fe-rename` goal text; state that the plural→singular message fix belongs
  solely to `app-qre-rename` (already covered there by "command classes embedding
  names" + explicit `NextGenCommandSupport.java:388` /
  `RunRandomEntriesSimulationCommand.java:89,101` mentions). Also fix the same
  misattribution in `research/apps-commands.md` §2.3 or add a correction note, since
  naming-spec declares the research files its evidence base.

### F2 — LOW: core registration/canonical counts are wrong (mapping table itself is correct)

- Affected: `sections/naming-spec.md` §3.1 header "(28 registered names)" and result
  line "22 canonical names + 11 hidden aliases + 2 removals"; same "28 names" claim in
  `research/rename-impact.md` §2.1.
- Evidence: `core/.../setters/CommandSetter.java:24-74` contains **30** `placeCommand`
  calls (verified). Dispositions: 17 names stay canonical primaries; 11 old names
  become hidden aliases; 2 removed (`run-stats`, `src-stats`); 3 NEW canonical
  primaries are introduced (`rebuild-config`, `modules-stats`, `load-network-secrets`).
  Canonical registrations after the change = 17 + 3 = **20**, not 22; total
  registrations = 31 (30 − 2 removed + 3 new). 22+11+2 = 35 reconciles with nothing.
- Required correction: fix "28" → "30 registered names" and "22 canonical names" →
  "20 canonical names" (or restate the arithmetic explicitly). The §3.1 table rows
  (30 rows, verified 1:1 against the setter) need no change.

### F3 — LOW: §1.3 `list-<noun>` rule contradicts §1.4/§3.7 on QRE enumeration names

- Affected: `sections/naming-spec.md` §1.3 `list-<noun>` row (~line 60) vs §1.4
  (~lines 65-67) and §3.7 (~line 198).
- Evidence: §1.3 says `list-<noun>` "Replaces ... QRE's `workspace-list`/
  `simulation-positions`-style bare nouns where they are enumerations." But §1.4
  exempts group namespaces ("No QRE workspace renames"), §3.7 keeps
  `$ workspace-list` and `$ simulation-positions` unchanged, and `workspace-list` is
  itself an enumeration. A literal reading of §1.3 would rename names §3.7 freezes.
- Required correction: reword the §1.3 cell to scope the replacement to
  non-group-namespaced enumerations (e.g. "outside a group namespace; see §1.4"), or
  explicitly carve out `workspace-list`/`simulation-positions`.

### F4 — TRIVIAL: `force-` claimed "documented in vocab" but absent from §1.1

- Affected: `sections/naming-spec.md` §3.5 `force-catch-up` note (~line 170) says
  "`force-` = forced/immediate job variant; documented in vocab" — the §1.1 verb table
  has no `force` entry. Either add a `force-` job-modifier row to §1.1 or soften the
  note to "reserved prefix, see OQ-4".

### F5 — TRIVIAL: path imprecision in execution-plan touches

- Affected: `sections/execution-plan.md` `app-infra-plane-rename` touches
  `infra-plane/.../commands/main/L1HelpCommand.java`; actual package is
  `additional_modules/command/main/` (singular `command`, verified at
  `apps/infra-plane/infra-plane/src/main/java/io/github/dp3510/infra_plane/additional_modules/command/main/L1HelpCommand.java`).
  The `...` wildcard makes this recoverable; fix for precision.

## Verified-as-correct (justification evidence)

- **Coverage is complete.** Ecosystem grep for `placeCommand|replaceCommand` across
  `apps/`, `sdks/`, `other/` (excluding plan/target) returns exactly the setters the
  spec inventories: core `CommandSetter`, SDK `L1CommandSetter`, infra-plane
  `L1CommandSetter`, MDC/RMDC/FE/QRE `L2CommandSetter`s, BDC legacy
  `AdditionalCommands_Setter` (verified: `help`/`all-status` replaces +
  `load-remote-config`/`remote-config-status` places, no `$` prefix — §3.8 accurate).
  console-controller (own `com.example.commands.Command`), hyperliquid dead
  `AllMidsCommand`, plan-only repos, and orch are correctly dispositioned in §3.9-3.10.
- **No double renames, no missed names.** Each old name appears once in §3; new
  canonical spellings (`modules-stats`, `rebuild-config`, `load-network-secrets`,
  `list-services|configs|reports|tokens|entities`) collide with no existing
  registration in their repos (all setters grep-verified).
- **Hidden-alias mechanics correctly described.** `Terminal.placeCommand` =
  `ConcurrentHashMap.putIfAbsent` (`Terminal.java:107`); `replaceCommand` =
  `Map.replace` which silently no-ops on a missing key (`Terminal.java:115`). Spec §4
  states both correctly, freezes `$ help`/`$ all-stats` (the only `replaceCommand`
  targets outside BDC — verified every layer), and risk R1/R2 capture the hazards.
- **Layer ordering handled.** infra-plane registers at L1 after the SDK
  (`L1CommandSetter.java:26-48` verified: `replaceCommand("$ help")` + 16 places incl.
  typo alias `saved-cofngis` at :32, which §3.3 removes per OQ-5); SDK replaces
  `$ help`/`$ all-stats` (`L1CommandSetter.java:44,48` verified); all L2 apps replace
  only `$ help`. The same-train release rule for a hypothetical `$ help`/`$ all-stats`
  rename is correct and the spec correctly declines to rename them.
- **Verb semantics coherent.** `load` (external ingestion) vs `reload` (re-fetch of
  mirrored state) boundary rule is explicit (§1.2) and matches observed usage;
  `purge`/`delete`/`remove` distinctions are bounded; `-stats` vs `-status` rule is
  formalized and consistently applied (RMDC `runtime-status`/`collection-status`
  correctly kept as live state; BDC `remote-config-status`/`all-status` correctly
  flagged as mis-suffixed config snapshots). Residual softness: `verify` vs `validate`
  overlap on "integrity" (`verify-audit-chain` vs `validate-integrity`) — defensible
  (authenticity vs correctness) and no rename hinges on it; noted, not blocking.
- **Singular/plural decision consistent.** Singular chosen; QRE plural→singular with
  hidden aliases (§3.7 verified against setter lines 61-64 and help lines 72-75);
  MDC/FE/RMDC already singular and unchanged; BDC recorded as future-migration target
  only (§3.8 verified against `AdditionalCommands_Setter.java:13-17`).
- **FE atomicity hazard real and covered.** `L2StartupValidator.java:41-48`
  `REQUIRED_COMMANDS` hardcodes 8 names (verified); spec correctly demands
  setter+validator+tests in one commit (risk R3). Note the validator array omits
  `parallelism-stats`, `delete-parsed-features`, `remote-config`... actually it lists
  8 of the 10 FE names — consistent with research's "expected-command set of 8".
- **QRE alias handling verified.** `research-candidates`/`validate-candidate`/
  `inspect-positions` are real alias registrations (setter :84,:87,:99) currently
  documented in help (`L2HelpCommand.java:46,49,61`); spec moves them to hidden —
  consistent with §4 policy.
- **Spot-checks passed:** core setter 30 names ↔ §3.1 30 rows; infra-plane 16 places +
  help ↔ §3.3; SDK 4 places + 2 replaces ↔ §3.2; MDC 9 ↔ §3.4; RMDC 13 ↔ §3.5
  (incl. `force-catch-up`, `apply-`/`flush-`); QRE 40 literals ↔ §3.7;
  `EditEnvironmentVariableCommand.java:102` `[$ rebuild-conf]` embedded ref verified;
  `InfrastructureController.java:43-99` REST mirror verified (OQ-2/R4 accurate).

## Open questions / unverified assumptions

- Whether `sdks/core/expl/` docs need updating: they reference only `$ interrupt`
  (unchanged) — no gap, but `expl/` is absent from the docs-step touches list;
  harmless since no renamed names appear there (verified by grep).
- `docs/1.5.0` and per-app docs were not exhaustively re-grepped line-by-line; the
  plan's per-repo docs steps + grep acceptance sweeps cover this mechanically.
- Deprecated `Command_Setter` (core) is an empty subclass with zero registrations
  (verified) — correctly ignored, though a one-line note in §3.1 would preempt
  questions.

## Round recommendation

Planner revision required for F1-F3 (F4-F5 trivial, fold into same pass). After
revision, a focused re-check of the corrected §3.6/§3.1/§1.3 text suffices — no full
re-review needed unless the mapping tables themselves change.
