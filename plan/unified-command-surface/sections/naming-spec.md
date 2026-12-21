# naming-spec.md — Canonical command-naming specification + complete rename mapping

Initiative: `unified-command-surface`. Scope: terminal command names (`$ <kebab-name>`) across core (L0), infra-plane-integration-sdk (L1), and all L2 apps. This document is the single source of truth for the rename; implementation steps must not deviate from it without updating this file first.

Evidence base: `research/core-sdk-commands.md`, `research/apps-commands.md`, `research/rename-impact.md`.

---

## 1. Canonical verb vocabulary

Every verb below has exactly ONE meaning ecosystem-wide. Command names are verb-first kebab-case, singular nouns, `$ ` prefix at registration, `[$ name]` in help text. Group-namespaced exceptions are defined in §1.2.

### 1.1 Core verbs

| Verb | Precise semantics | When to use | Examples (canonical) |
|---|---|---|---|
| `help` | Print the accumulated help text of all layers. | Always present; each layer `replaceCommand("$ help", ...)` appends its section. | `$ help` |
| `clear` | Clear the terminal screen. | Cosmetic only. | `$ clear` |
| `start` | Set the app runtime active (begin/continue processing loop). | Core lifecycle only; scoped subsystems use group-namespaced `*-start`. | `$ start` |
| `stop` | Set the app runtime inactive (pause processing; app stays alive). | Core lifecycle only. Distinct from `terminate`. | `$ stop` |
| `interrupt` | Abort the currently executing command's processing. | Only command needing the `Terminal` dependency. | `$ interrupt` |
| `terminate` | Exit the application process. | Hard stop; distinct from `stop`. | `$ terminate` |
| `load` | One-shot ingestion: fetch external data/secrets into the service for the first time or on demand. Source is outside the service; result is stored/held by the service. | Market-data ingestion, secret loading. | `load-binance-spot-market-data`, `load-network-secrets`, `load-infrastructure-secrets` |
| `reload` | Refresh state that is ALREADY loaded/held by the service, from its authoritative source. Re-fetch of mirrored state, not new ingestion. | Remote config/report refresh, DB→RAM entity refresh. | `reload-remote-config`, `reload-remote-report`, `reload-services`, `reload-configs`, `reload-reports`, `reload-tokens`, `reload-entities` |
| `rebuild` | Reconstruct internal modules/tools/configuration objects from current settings (no external fetch). | `rebuild-config`, `rebuild-tools`. |
| `apply` | Activate staged/pending state that was previously fetched but not yet live. | `apply-remote-config` (RMDC only). |
| `flush` | Push in-memory state outward to its destination. | `flush-remote-report` (RMDC only). |
| `purge` | Evict ALL in-memory copies of a named collection/entity set. RAM-only destructive op; does not touch persistence. | infra-plane `purge-services/-configs/-reports/-tokens/-entities`. |
| `delete` | Delete persisted documents/records from the store. | `delete-parsed-features` (FE). |
| `remove` | Drop entries from a shared in-memory manager (secrets). Narrower than `purge`: targets a manager's keys, not a saved-entity collection. | `remove-secrets`. |
| `list` | Enumerate the members of a collection currently held in memory. | `list-services`, `list-configs`, `list-reports`, `list-tokens`, `list-entities` (infra-plane, renamed from `saved-*`). |
| `run` | Execute a long-running job/simulation/search to completion. | `run-*-simulation`, `run-ideal-search`, `run-optimization`, `run-validation`. NEVER used as a stats suffix (`run-stats` is banned — see §3 removals). |
| `inspect` | Show ONE entity/artifact in detail. | `inspect-simulation`, `inspect-candidate`, `inspect-position`, `inspect-workspace` (inside `workspace-` group). |
| `analyze` | Recompute/derive analysis over stored results. | `analyze-simulation`, `analyze-candidate`, `analyze-ideal-search-run`, `analyze-optimization-run`, `analyze-validation-run`. |
| `verify` | Check integrity/authenticity of stored data (audit chain, hashes). | `verify-audit-chain`, `validate-integrity`→ see note. |
| `validate` | Check correctness/completeness of data or a candidate against rules. | `validate-integrity` (MDC), `run-validation` (QRE job). Note: `validate-candidate` survives only as a hidden alias of `run-validation`. |
| `record` | Persist an operator-entered fact/outcome. | `record-validation-outcome`. |
| `compare` | Side-by-side comparison of two or more entities. | `compare-simulations`. |
| `edit` | Interactively modify a single configuration value. | `edit-env-var` (canonical; `edit-env` hidden alias). |
| `parse` | Transform already-stored raw data into derived documents (feature computation). Single usage today; reserved meaning. | `parse-binance-market-data` (FE). |
| `force` | Job modifier prefix: run a job immediately/forcibly, bypassing normal scheduling or precondition guards. Not a standalone verb — always `force-<job>`. | `force-catch-up` (RMDC). |
| `create` / `use` / `current` / `archive` / `reactivate` | Resource lifecycle verbs, used ONLY inside a bounded-context group namespace (§1.2). | `workspace-create`, `workspace-use`, `workspace-current`, `workspace-archive`, `workspace-reactivate`. |

### 1.2 `load` vs `reload` — decision

**Decision: keep BOTH verbs with disjoint meanings (do not collapse to one).**

- `load` = fetch data that originates OUTSIDE the service and is consumed/stored by it (ingestion). The service does not already hold this state in refreshed form.
- `reload` = re-fetch state the service ALREADY mirrors from an authoritative source (remote config/report held in RAM, saved entities held in RAM from DB).

Justification: collapsing to one verb loses real information — `load-binance-*-market-data` ingests historical klines (bulk, one-shot), while `reload-remote-config` refreshes a live mirror. Operators distinguish "fetch new data" from "refresh what I have". The current ecosystem already splits this way (`load-*` for data/secrets ingestion, `reload-*` for config/report/entity refresh); the only violator is legacy BDC's `load-remote-config`, which is a `reload` semantically and is corrected by the BDC migration decision (§6, OQ-3), not by this task.

Boundary rule: if the target state is continuously mirrored and re-fetchable → `reload`. If it is bulk ingestion of external data → `load`.

### 1.3 Suffix rules — decision

| Suffix/pattern | Meaning | Rule |
|---|---|---|
| `-stats` | Snapshot/dump of configuration or held state (static at print time). | REQUIRED for all config/state snapshot commands. Covers what the service currently holds. |
| `-status` | LIVE operational state of a running process/subsystem (is it running, phase, progress). | RESERVED for live process state only. A command that prints loaded configuration must use `-stats`, never `-status`. This formalizes RMDC's existing `runtime-status`/`collection-status` vs `remote-config-stats` split and fixes BDC's `remote-config-status`/`all-status` legacy usage. |
| `list-<noun>` | Enumeration of a collection held in memory. | Canonical prefix form (verb-first) OUTSIDE group namespaces (§1.4). Replaces infra-plane's `saved-*` noun-adjective form; group-internal enumerations such as QRE's `workspace-list` and `simulation-positions` are exempt and unchanged. |
| `<group>-<artifact>` | Derived artifact/report of a bounded context (charts, reports, positions, actions). | Allowed noun-first ONLY inside an established group namespace (`simulation-`, `workspace-`, `collection-`, `runtime-`). See §1.4. |

### 1.4 Group-namespacing rule

Bounded contexts may use `<group>-<verb-or-artifact>` where the group prefix carries the resource: `workspace-*` (QRE), `collection-*` and `runtime-*` (RMDC). Inside a group, commands may be noun-first (`simulation-report`, `simulation-positions`) because the group prefix already namespaces them; they do NOT need to satisfy the global verb-first rule. Outside a group namespace, verb-first is mandatory.

Consequence: `workspace-list` and `workspace-inspect` are LEGAL as-is (group-internal), but `workspace-list` remains canonical because within `workspace-` the second segment is already the verb slot. No QRE workspace renames.

---

## 2. Suffix-rule applications to legacy/odd names

| Old name | Repo | Canonical | Rule applied |
|---|---|---|---|
| `saved-services`, `saved-configs`, `saved-reports`, `saved-tokens`, `saved-entities` | infra-plane | `list-services`, `list-configs`, `list-reports`, `list-tokens`, `list-entities` | `list-` prefix replaces `saved-` adjective form; these are enumerations, not stats (they list members, not dump config). |
| `saved-cofngis` | infra-plane | REMOVED, no alias | Typo alias; never propagated into canonical spec. See §4. |
| `remote-config-status`, `all-status` | binance-data-collector | `remote-config-stats`, `all-stats` (target names for the legacy migration — see OQ-3) | `-status` misused for a config snapshot; `-stats` is correct. |
| `add-modules-stats` | core | `modules-stats` | `add-` reads as a verb ("add modules"); the command only lists keys. `modules-stats` matches `<noun>-stats`. |
| `src-stats` | core | REMOVED, no alias | `src` is a misleading abbreviation of "secrets" (reads as "source"); `secrets-stats` already exists. |
| `all-secrets-stats` | core | hidden alias of `secrets-stats` | `all-` prefix redundant; secrets are already the full set. |
| `run-stats` | core | REMOVED, no alias | `run-` is a reserved job verb; `run-stats` falsely implies executing a stats job. It aliases `runtime-stats`; users typing it get confusing semantics. |
| `stats` (bare) | core | retained as hidden alias of `main-stats` | Bare `stats` is ambiguous ecosystem-wide, but it is already registered and harmless as a hidden alias. See OQ-1. |
| `qre-modules-stats` | QRE | `modules-stats` | App-name prefix breaks uniformity; no other app prefixes stats with its name, and the terminal is already app-scoped. `modules-stats` cannot collide today (only QRE registers it). |
| `remote-config(s)-stats`, `remote-report(s)-stats`, `reload-remote-config(s)`, `reload-remote-reports` | QRE (plural) vs MDC/FE/RMDC (singular) | SINGULAR everywhere: `remote-config-stats`, `remote-report-stats`, `reload-remote-config`, `reload-remote-report` | Majority is singular (3 of 4 active apps + BDC legacy intent). See §3. |

---

## 3. Complete rename mapping

Convention: **Canonical** = name shown in help and used in all new references. **Hidden alias** = extra `placeCommand` to the same instance, NOT shown in help, kept for muscle memory/compat. **Removed** = registration deleted, no alias. Every old name is accounted for below.

### 3.1 core — `core/core/.../setters/CommandSetter.java` (30 `placeCommand` calls)

| Old name | New canonical | Disposition | Notes |
|---|---|---|---|
| `$ help` | `$ help` | unchanged | |
| `$ clear` | `$ clear` | unchanged | |
| `$ start` | `$ start` | unchanged | |
| `$ stop` | `$ stop` | unchanged | |
| `$ interrupt` | `$ interrupt` | unchanged | preserves `InterruptCommand(terminal)` wiring |
| `$ terminate` | `$ terminate` | unchanged | |
| `$ all-stats` | `$ all-stats` | unchanged | L1 `replaceCommand` target — name must not change |
| `$ main-stats` | `$ main-stats` | unchanged | canonical for main configurations |
| `$ stats` | — | hidden alias of `main-stats` | see OQ-1 |
| `$ runtime-stats` | `$ runtime-stats` | unchanged | canonical; collides semantically with RMDC `$ runtime-status` — resolved by suffix rule (`-stats`=snapshot, `-status`=live) |
| `$ run-stats` | — | REMOVED | violates `run-` verb semantics |
| `$ debugging-stats` | `$ debugging-stats` | unchanged | |
| `$ dbg-stats` | — | hidden alias | abbreviation alias, dropped from help |
| `$ network-stats` | `$ network-stats` | unchanged | |
| `$ ntw-stats` | — | hidden alias | |
| `$ vault-stats` | `$ vault-stats` | unchanged | |
| `$ vlt-stats` | — | hidden alias | |
| `$ clients-stats` | `$ clients-stats` | unchanged | |
| `$ clnts-stats` | — | hidden alias | |
| `$ clnt-stats` | — | hidden alias | singular abbreviation kept hidden; no new abbreviations allowed |
| `$ all-secrets-stats` | `$ secrets-stats` | old name → hidden alias | canonical is `secrets-stats` |
| `$ secrets-stats` | `$ secrets-stats` | unchanged | becomes canonical |
| `$ src-stats` | — | REMOVED | misleading abbreviation |
| `$ edit-env` | `$ edit-env-var` | old name → hidden alias | canonical is the precise `edit-env-var` |
| `$ edit-env-var` | `$ edit-env-var` | unchanged | becomes canonical |
| `$ rebuild-tools` | `$ rebuild-tools` | unchanged | |
| `$ rebuild-conf` | `$ rebuild-config` | old name → hidden alias | `conf` abbreviation inconsistent with `remote-config`/`edit-env-var` full words |
| `$ add-modules-stats` | `$ modules-stats` | old name → hidden alias | `add-` misreads as verb |
| `$ load-ntw-secrets` | `$ load-network-secrets` | old name → hidden alias | `ntw` abbreviation expanded |
| `$ remove-secrets` | `$ remove-secrets` | unchanged | `remove` = drop entries from SecretManager |

Result: **20 canonical names** = 17 unchanged primaries + 3 new primaries (`rebuild-config`, `modules-stats`, `load-network-secrets`) + **11 hidden aliases** (`stats`, `dbg-stats`, `ntw-stats`, `vlt-stats`, `clnts-stats`, `clnt-stats`, `all-secrets-stats`, `edit-env`, `rebuild-conf`, `add-modules-stats`, `load-ntw-secrets`) + **2 removals** (`run-stats`, `src-stats`). Total registrations after the change: 31 `placeCommand` calls (30 − 2 removed + 3 new primaries; each new primary's old spelling becomes one of the 11 aliases).

Lockstep updates in core: `HelpCommand.java` help map (canonical only), `EditEnvironmentVariableCommand.java:102` embedded `"Use [$ rebuild-conf]"` → `rebuild-config`, core tests (`TerminalTest.java:44-50,151`, `OutputTest.java:164,172` `[$ secrets-stats]` expectation stays valid), docs `docs/1.5.0/**`, `CHANGELOG.md`/`README.md`.

### 3.2 infra-plane-integration-sdk (L1) — `setters/L1CommandSetter.java`

| Old name | New canonical | Disposition | Notes |
|---|---|---|---|
| `$ help` (replace) | `$ help` | unchanged | appends SDK section |
| `$ all-stats` (replace) | `$ all-stats` | unchanged | `L1AllCommandStatus` composes by class — safe |
| `$ infrastructure-stats` | `$ infrastructure-stats` | unchanged | canonical |
| `$ infr-stats` | — | hidden alias | abbreviation dropped from help |
| `$ load-infr-secrets` | `$ load-infrastructure-secrets` | old name → hidden alias | `infr` abbreviation expanded |

### 3.3 infra-plane (L1 service app) — `setters/L1CommandSetter.java`

| Old name | New canonical | Disposition | Notes |
|---|---|---|---|
| `$ help` (replace) | `$ help` | unchanged | |
| `$ saved-services` | `$ list-services` | old name → hidden alias | `list-` enumeration prefix |
| `$ saved-configs` | `$ list-configs` | old name → hidden alias | |
| `$ saved-cofngis` | — | REMOVED | typo alias — hard removal, no alias (see §4) |
| `$ saved-reports` | `$ list-reports` | old name → hidden alias | |
| `$ saved-tokens` | `$ list-tokens` | old name → hidden alias | |
| `$ saved-entities` | `$ list-entities` | old name → hidden alias | |
| `$ reload-services` … `$ reload-entities` (5) | unchanged | unchanged | DB→RAM refresh = `reload` semantics ✓ |
| `$ purge-services` … `$ purge-entities` (5) | unchanged | unchanged | RAM eviction = `purge` semantics ✓ |

### 3.4 market-data-collector (L2) — already canonical

| Name | Disposition |
|---|---|
| `$ load-binance-spot-market-data`, `$ load-binance-usdm-market-data`, `$ load-binance-coinm-market-data` | unchanged (`load` = ingestion ✓) |
| `$ validate-integrity` | unchanged |
| `$ reload-remote-config`, `$ remote-config-stats`, `$ reload-remote-report`, `$ remote-report-stats` | unchanged (singular canonical ✓) |
| `$ help` (replace) | unchanged |

### 3.5 runtime-market-data-collector (L2)

| Name | Disposition | Notes |
|---|---|---|
| `$ runtime-start`, `$ runtime-stop`, `$ runtime-status` | unchanged | group-namespaced live state; `-status` correct per §1.3 |
| `$ collection-start`, `$ collection-stop`, `$ collection-status` | unchanged | same |
| `$ force-catch-up` | unchanged | `force-` = forced/immediate job variant; documented in vocab, no rename (see OQ-4) |
| `$ reload-remote-config`, `$ remote-config-stats`, `$ apply-remote-config` | unchanged | singular canonical ✓ |
| `$ reload-remote-report`, `$ remote-report-stats`, `$ flush-remote-report` | unchanged | |
| `$ help` (replace) | unchanged | |

**REST coupling flag:** `InfrastructureController.java:43-99` mirrors these names as HTTP endpoints (`POST .../reload-remote-config`, `GET .../remote-config-stats`, etc.). Since no terminal names change in RMDC, no endpoint rename is forced by this task. See OQ-2 for the general policy.

### 3.6 feature-engine (L2)

| Name | Disposition | Notes |
|---|---|---|
| `$ parse-binance-market-data` | unchanged | `parse` = transform stored raw data → derived docs (§1.1) |
| `$ delete-parsed-features` | unchanged | `delete` = persisted docs ✓ |
| `$ strategies-stats`, `$ startup-stats`, `$ parallelism-stats` | unchanged | |
| `$ reload-remote-config`, `$ remote-config-stats`, `$ reload-remote-report`, `$ remote-report-stats` | unchanged | singular canonical ✓ |
| `$ help` (replace) | unchanged | |

Lockstep: `L2StartupValidator.java:41-48` expected-name set unchanged (no renames), `L2CommandSetter.java` triplicated name lists stay consistent, `L2HelpCommand` unchanged. FE's embedded `[$ ...]` message references (`Processing.java:94`, `ParseBinanceMarketDataCommand.java:105,216`, `DeleteParsedFeaturesCommand.java:85,195`) all point at unchanged names (`startup-stats`, `strategies-stats`) — **no message edits needed in this repo**. (Correction: `RunRandomEntriesSimulationCommand.java:89,101` embedding `[$ reload-remote-configs]`/`[$ reload-remote-reports]` lives in quant-research-engine, where the plural names are CURRENT canonical — its update belongs to §3.7, not here.)

### 3.7 quant-research-engine (L2) — plural→singular + modules-stats

| Old name | New canonical | Disposition | Notes |
|---|---|---|---|
| `$ reload-remote-configs` | `$ reload-remote-config` | old name → hidden alias | singular canonical |
| `$ remote-configs-stats` | `$ remote-config-stats` | old name → hidden alias | |
| `$ reload-remote-reports` | `$ reload-remote-report` | old name → hidden alias | |
| `$ remote-reports-stats` | `$ remote-report-stats` | old name → hidden alias | |
| `$ qre-modules-stats` | `$ modules-stats` | old name → hidden alias | drop app prefix |
| `$ workspace-create`, `-use`, `-current`, `-list`, `-inspect`, `-archive`, `-reactivate` | unchanged | unchanged | group-namespaced (§1.4) |
| `$ run-random-entries-simulation`, `$ run-random-simulation`, `$ run-mirror-simulation`, `$ run-candidate-simulation` | unchanged | unchanged | `run-` job verb ✓ |
| `$ run-ideal-search` | unchanged | canonical | |
| `$ research-candidates` | — | hidden alias of `run-ideal-search` | already an alias; remove from help |
| `$ run-optimization` | unchanged | | |
| `$ run-validation` | unchanged | canonical | |
| `$ validate-candidate` | — | hidden alias of `run-validation` | already an alias; remove from help |
| `$ record-validation-outcome` | unchanged | | |
| `$ inspect-simulation`, `$ inspect-candidate`, `$ inspect-position`, `$ inspect-positions`(alias) | unchanged | `$ inspect-positions` stays hidden alias of `simulation-positions` | `inspect-` = show one entity ✓ |
| `$ analyze-simulation`, `$ analyze-candidate`, `$ analyze-ideal-search-run`, `$ analyze-optimization-run`, `$ analyze-validation-run` | unchanged | | `analyze-` ✓ |
| `$ simulation-report`, `$ simulation-balance-chart`, `$ simulation-drawdown-chart`, `$ simulation-results-chart`, `$ simulation-positions`, `$ simulation-actions` | unchanged | | group-namespaced artifacts (§1.4) |
| `$ compare-simulations` | unchanged | | |
| `$ verify-audit-chain` | unchanged | | `verify-` = integrity ✓ |
| `$ help` (replace) | unchanged | | |

Lockstep: `L2HelpCommand.java` (39 name literals — show canonical only), `L2CommandSetter.java` (40 literals incl. aliases), `NextGenCommandSupport.java:388`, `RunRandomEntriesSimulationCommand.java:89,101` (embeds `[$ reload-remote-configs]`/`[$ reload-remote-reports]` — canonical plural TODAY in QRE, becomes stale once this rename lands; update to singular in the same commit), and any other command-class messages referencing plural names, `notes/docs/05-usage/01-commands.md`, `notes/next-gen-qre/**` operational docs, `presets/README.md`, tests.

### 3.8 binance-data-collector (legacy pre-`$` API) — NO code change this task

Current registrations (`AdditionalCommands_Setter.java:13-17`, no `$` prefix, old `Command_Int`/`Terminal` static API):

| Old name | Canonical target (for the future migration, OQ-3) |
|---|---|
| `help` (replace) | `$ help` |
| `all-status` (replace) | `$ all-stats` |
| `load-remote-config` | `$ reload-remote-config` (`load`→`reload`: it refreshes mirrored config) |
| `remote-config-status` | `$ remote-config-stats` (`-status`→`-stats`: it dumps config, not live state) |

Decision: BDC stays on its legacy core version; this initiative does NOT migrate it (that is a core-version migration task, not a rename). Its names are already nonconforming and are recorded here as the canonical targets. See OQ-3.

### 3.9 console-controller — OUT OF SCOPE

Own `com.example.commands.Command` interface (`getCommand()/execute()`), Spring `ProjectConfig.getCommands()` registration, commands `help`/`start`/`exit`. Not wired to core `Terminal`; the unified vocabulary does not apply. No changes.

### 3.10 Other apps

| Repo | Status |
|---|---|
| hyperliquid-order-execution | `AllMidsCommand` is dead code (never registered, old `core.*` layout). No command surface to rename; flag for separate cleanup, not this task. |
| network-controller, order-execution-clients-messenger-tlg, runtime-decision-engine, runtime-exchanges-order-messenger, runtime-feature-engine | Plan-only repos (no `src/main/java`). Their `plan/*/sections/` docs prescribe future commands (e.g. `network-controller/.../02-control-and-operational-surface.md:100`). Action: when those initiatives execute, names MUST conform to §1; a one-line conformance note is added to this spec's consumers, not a rewrite of their plan docs now. |
| apps/orch | Orchestrator state repo; no terminal commands. |

---

## 4. Alias / deprecation policy

1. **Mechanism:** hidden alias = one extra `placeCommand("$ old-name", sameInstanceOrNewInstance)` in the SAME setter, after the canonical registration. `putIfAbsent` semantics mean order matters only if two setters claim the same name — never happens here. Zero `Terminal` changes required (confirmed by research §2.1).
2. **Help text shows canonical names only.** Every layer's `*HelpCommand` `LinkedHashMap` lists canonical `[$ name]` keys; hidden aliases are never rendered. This is free because help is hand-maintained per layer.
3. **Hidden alias vs hard removal decision rule:**
   - KEEP hidden alias: every renamed canonical name (users/scripts may type old names; cost is one line).
   - KEEP existing abbreviation aliases hidden (`dbg-stats`, `ntw-stats`, `vlt-stats`, `clnts-stats`, `clnt-stats`, `infr-stats`, `stats`): already registered, zero cost, muscle memory.
   - HARD REMOVE (no alias): names that are actively misleading or broken — `run-stats` (violates `run-` verb), `src-stats` (misleading "src"), `saved-cofngis` (typo). Keeping a typo or a verb-violating name as an alias would legitimize it.
   - QRE's documented aliases (`research-candidates`, `validate-candidate`, `inspect-positions`) stay functional but move from "documented in help" to "hidden alias" — canonical `run-ideal-search`, `run-validation`, `simulation-positions` appear in help.
4. **No deprecation warnings** are emitted (Terminal has no warning channel; adding one is out of scope). Deprecation = absence from help.
5. **`replaceCommand` footgun:** any core rename of `$ help`/`$ all-stats` would silently break every layer's override (`Map.replace` no-ops on missing key). This spec renames NEITHER — `$ help` and `$ all-stats` are explicitly frozen. All other renames are `placeCommand`-registered names and safe.

---

## 5. Out-of-scope list (explicit)

- **Historical `plan/` and dated `notes/` docs are NOT rewritten.** `plan/**` artifacts are dated records (research §2.3 counts ~300 `$ cmd` occurrences in QRE/FE plan docs alone). Only CURRENT operational docs (`notes/docs/05-usage/**`, `notes/next-gen-qre/04-delivery/10-operational-instructions.md`, `presets/README.md`, `docs/1.5.0/**`, READMEs) are updated.
- **console-controller's own command interface** — not core `Terminal`, unaffected.
- **BDC legacy migration** — BDC stays on old core API; canonical target names recorded in §3.8 only. Migration is a separate task (OQ-3).
- **RMDC REST endpoint naming** — endpoints mirror command names (`InfrastructureController`). No RMDC terminal names change in this task, so no endpoint rename is forced. Whether endpoints should be renamed in lockstep with FUTURE command renames is an open policy question (OQ-2), not decided here.
- **Shared remote-config/report command abstraction in the SDK** — RECOMMENDED AGAINST for this task. Today each app re-implements `RemoteConfigurationsSetter`/`RemoteReportSetter` + commands; extracting a shared L2/SDK module is new design work, not a rename. This initiative is a rename only. Revisit as a separate initiative if desired.
- **hyperliquid `AllMidsCommand`** dead-code registration — separate cleanup.
- **feature-engine setter triplication** (names in 3 places) and promotion of its validation/rollback pattern — noted as tech debt, not part of rename (though the rename MUST update all three lists atomically).
- **Terminal mechanics** — no changes to `Terminal`, `placeCommand`, normalization, or help generation.

---

## 6. Open questions for user

- **OQ-1 — bare `$ stats` alias:** keep as hidden alias of `main-stats` (recommended, zero cost) or hard-remove for cleanliness? Spec currently keeps it hidden.
- **OQ-2 — REST/command name coupling (RMDC):** should HTTP endpoint paths be required to mirror terminal command names ecosystem-wide (rename endpoints when commands rename), or is divergence acceptable? Affects future renames; RMDC needs no endpoint change now.
- **OQ-3 — BDC legacy migration:** confirm BDC is excluded from this task (recommended — it requires a core-version migration first) and that §3.8 target names are accepted as the migration spec.
- **OQ-4 — `force-catch-up`:** keep as-is with `force-` documented as a job-modifier prefix (recommended), or rename to `run-force-catch-up`/`catch-up`? Spec keeps it.
- **OQ-5 — `run-stats`/`src-stats`/`saved-cofngis` hard removal:** confirm no alias is wanted for these three (recommended — they are misleading/typo names).
- **OQ-6 — cross-repo publication:** renames span sdks/core, sdks/infra-plane-integration-sdk, sdks/core-test-layer (tests), and apps/{infra-plane, quant-research-engine} (rename work), apps/{feature-engine, market-data-collector, runtime-market-data-collector} (verify-only, no commits expected). Per-repo commits to purpose branches need approval at publication stage; hidden aliases mean repos can ship independently without coordination windows.

---

## 7. Rename blast-radius checklist (for step planning)

Every rename must update, per repo: (a) setter `placeCommand`/`replaceCommand` lines, (b) that layer's `*HelpCommand` map (canonical only), (c) startup validators / guard lists duplicating names (FE `L2StartupValidator`, FE `L2CommandSetter` triplicated lists), (d) name strings embedded in command-class log/error messages, (e) tests asserting names (`core-test-layer/Command_SetterTest.java:38-67`, `L1CommandSetterTest`, core `TerminalTest`, FE `TerminalRuntimeTest`/`L2StartupValidatorTest`, QRE tests), (f) current docs (`docs/1.5.0/**`, `notes/docs/**`, `notes/next-gen-qre/**`, `presets/README.md`). Historical `plan/` docs excluded per §5.
