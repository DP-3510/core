# Section 14 — `$` command-naming convention table (core repo doc)

Scope owner: planner for observability/logging sections (10–14). Delivers confirmed requirement
18: "add a command-naming convention TABLE inside the core repo documenting `$` command naming
rules." This planner owns the CONVENTION + TABLE FORMAT + names of NEW commands introduced by
this initiative (`$ log-sessions`, `$ log-audit` semantics, future execution/perf command names
as proposals). The configs→modules RENAME of existing commands is owned by the rename planner
(sections 01–03); this section defines the RULES that rename must follow and reserves table rows.

## 1. Sources of naming rules (evidence)

- `unified-command-surface` initiative (research/prior-initiatives.md §"unified-command-surface"):
  canonical vocabulary — `-stats` = config/state snapshot, `-status` = live process state,
  `load` vs `reload` boundary, `list-<noun>` outside group namespaces, `force-` as
  job-modifier prefix; hidden aliases for renames; hard removals (`run-stats`, `src-stats`,
  `saved-cofngis`).
- `strict-output-commands` (same source + `setters/CommandSetter.java` ground truth): SHORT
  names won — 3–4-letter module prefixes (`rtm/dbg/ntw/vlt/cli/sec/allsec/prf/mod`), terse
  action names (`rb-config`, `rb-tools`, `ld-ntw-sec`, `rm-sec`, `env`, `env-var`, `env-edit`,
  `gc`, `log-audit`), zero hidden aliases after rename, kebab-case, lowercase.
- Current registrations (`setters/CommandSetter.java:23-77`) are the ground-truth inventory:
  main `help/clear/gc/start/stop/interrupt/terminate`; status
  `all-stats/main-stats/rtm-stats/dbg-stats/ntw-stats/vlt-stats/cli-stats/sec-stats/allsec-stats/prf-stats/mod-stats/log-audit`;
  config/secrets `env/env-var/env-edit/rb-tools/rb-config/ld-ntw-sec/rm-sec`.
- Terminal mechanics: names normalized lowercase (`terminal/Terminal.java:335-346`);
  `placeCommand` = putIfAbsent, `replaceCommand` overwrites, `removeCommand` deletes;
  status commands are `LxNonInteractiveCommandInt` on dedicated threads; interactive commands
  own the scanner (`ModuleManager.getScanner()`).
- Post-rename world (module-orientation mandate): `setters/`→ likely `modules/`-side wiring,
  `LxCommandInt` redesigned — names/rules below are naming-convention level and survive the
  rename; exact class/package names are open questions (OQ-14.4).

## 2. The naming RULES (what the table documents)

R1. **Format**: `$ <kebab-case>`, lowercase ASCII, digits allowed, `-` separators only. No
    spaces beyond the `$ ` prefix, no underscores, no camelCase, no abbreviations without a
    documented prefix table.
R2. **Verb-noun / noun-verb families**: commands are `<scope>-<action>` or `<action>` for
    global scope. Scope prefixes are the SHORT module codes (below), never full words when a
    code exists.
R3. **Suffix vocabulary** (unified-command-surface, still canonical):
    - `-stats` → configuration/state SNAPSHOT (point-in-time table; non-interactive).
    - `-status` → LIVE process state (reserved; currently unused in core — kept for consumers).
    - `list-<noun>` / `<noun>-list`? → RULE: listing commands use `list-<noun>` ONLY outside
      group namespaces; inside a module family the bare noun or `<scope>-<noun>` form wins
      (e.g. `$ env` already lists env vars — do not create `$ list-env`).
    - `load` = initial load; `reload`/`rb-*` = rebuild/refresh boundary preserved.
    - `force-` = job-modifier prefix for forced/destructive variants.
R4. **Module scope codes** (short prefixes, strict-output-commands winners):
    `rtm` runtime · `dbg` debugging · `ntw` network · `vlt` vault · `cli` clients ·
    `sec`/`allsec` secrets · `prf` performance · `mod` modules · `env` environment ·
    `log` logs/audit · `exe` execution (NEW, this initiative) · `perf`→`prf` already taken.
    New modules MUST register their code here BEFORE shipping commands.
R5. **Global commands** (no scope): lifecycle `start/stop/interrupt/terminate/clear/help/gc` —
    single verbs, no prefix. New global commands must justify why they are not module-scoped.
R6. **Audit/inspection family**: `log-sessions` (list) + `log-audit` (audit) — `log-` scope,
    noun-first for listing (`<scope>-<noun>`), verb-last for actions (`<scope>-<verb>`).
    Generalizes: listing = `<scope>-<plural-noun>`; action = `<scope>-<verb>`.
R7. **Hidden aliases**: allowed ONLY during a rename transition window (strict-output used
    them, then removed them — "zero aliases" end state). New commands ship WITHOUT aliases;
    renames may carry a hidden alias for one release then remove it.
R8. **Interactive vs non-interactive**: picker/selection commands implement the interactive
    command contract (scanner); pure snapshot/table commands are non-interactive. Naming does
    not encode this — behavior does — but docs must state it per command.
R9. **Removal**: renamed/removed commands are deleted outright (no deprecation shims in
    command names — confirmed "no backward compatibility").
R10. **New-command checklist** (for EXE-*/PERF-* planners): pick scope code → noun/verb per
    R6 → kebab-case → register in the layer `CommandSetter` → add row to THIS table's doc +
    `$ help` text → no alias unless transition.

## 3. Proposed NEW command names (this initiative)

| Command | Class (current-name basis) | Type | Purpose | Status |
|---|---|---|---|---|
| `$ log-sessions` | `LogSessionsCommand` (new) | non-interactive | List auditable root log-session dirs (Section 12) | PROPOSED — owned here |
| `$ log-audit` | `LogsAuditCommand` (reworked, interactive) | interactive | Pick + audit one session (Section 12) | EXISTING name kept, behavior split |
| `$ exe-stats` | `ExecutionStatsCommand` (EXE-18) | non-interactive | Execution registry/workload snapshot | PROPOSAL for EXE planner — follows `-stats` rule |
| `$ exe-status` | (EXE-18) | non-interactive | Live execution state (active workloads/tasks/cancellations) | PROPOSAL — `-status` = live rule |
| `$ exe-list`? | — | — | NOT proposed: prefer `$ exe` bare-noun list per R6 (`$ env` precedent) or fold into `exe-stats` | rejected |
| `$ prf-stats` | `PerfStatsCommand` | non-interactive | perf-module config/state snapshot | EXISTING — perf-module adds fields, name stays |
| `$ perf-policy`? | PERF-* | — | candidate for perf policy inspection/reload | OPEN — PERF planner proposes, must follow R3/R10 |

## 4. The TABLE doc — location, format, content

**Location (canonical, critic round 1)**: `docs/<version>/conventions/command-naming.md` (new
page; `<version>` = `2.0.0` per confirmed version bump — docs tree renamed `docs/1.5.0` →
`docs/2.0.0` by the docs owner). **NMT-01 is the SINGLE OWNER of this file's content** — no
other step writes it. Cross-link from `docs/<version>/README.md` (or the `conventions/` index)
and `components/CommandSetter.md` (pointer section only).

**Format** (machine-grep-friendly, strict-table aligned):

```markdown
# Command naming conventions
## Rules            — R1..R10 above, verbatim
## Scope codes      — table: CODE | MODULE | EXAMPLE COMMANDS
## Command registry — THE TABLE:
| Command      | Scope | Kind (stats/status/list/action/lifecycle) | Interactive | Class | Description |
|-------------- |-------|------------------------------------------|-------------|-------|-------------|
| $ help        | global| action                                   | no          | HelpCommand | … |
| …             | …     | …                                        | …           | …     | …           |
## Rename log    — old name → new name → step id (filled by rename planner)
## Reserved      — codes/names claimed but not yet implemented
```

**Content requirements**:
- EVERY currently registered command gets a row (inventory from `CommandSetter` — 25
  registrations today; post-rename planner updates names/classes).
- Rows for this initiative's new commands (`log-sessions`, reworked `log-audit`, EXE/PERF
  proposals marked PROPOSED until implemented).
- "Rename log" section is where the configs→modules rename records `rb-config → rb-mod`-style
  mappings (rename planner fills; this doc defines the columns).
- "Reserved" section prevents code collisions (`exe`, `perf` policy names).

## 5. Steps

### Step NMT-01 — Command-naming convention doc with registry table
- id: NMT-01
- stage: docs
- title: Create `docs/<version>/conventions/command-naming.md` with rules + full command table
- goal: The convention table exists in-repo, documents R1–R10, lists all current commands, and reserves new-audit/execution names. SINGLE OWNER of this file's content.
- depends_on: [REN-04, AUD-01, AUD-02]  (REN-04 lands final post-rename command names; AUD-01/02 define the new `$ log-sessions`/`$ log-audit` surface being documented; docs skeleton via transitive DOC-01/REN-07)
- touches: `docs/<version>/conventions/command-naming.md` (new, sole owner), `docs/<version>/README.md` or `conventions/` index (link only), `docs/<version>/components/CommandSetter.md` (pointer section only)
- inputs: Section 14 §1–§4; `setters/CommandSetter.java` inventory; unified-command-surface + strict-output-commands research notes
- outputs: convention doc + registry table incl. PROPOSED rows for `log-sessions`/`log-audit`/`exe-*`/`perf-*`
- acceptance:
  - Doc contains R1–R10 verbatim, scope-code table, and a registry row for every command currently placed by `CommandSetter` (count must match `placeCommand`/`replaceCommand` call sites)
  - New-command checklist (R10) is actionable by a fresh agent without reading this plan
  - Links from terminal README + CommandSetter.md resolve
- size: one docs concern

### Step NMT-02 — Align Section-12 command registrations with the table
- id: NMT-02
- stage: implementation
- title: Ensure `$ log-sessions`/`$ log-audit` registrations and `$ help` text match the naming doc
- goal: AUD-02 registrations verified against NMT-01 rules; help text updated; table rows flipped PROPOSED→ACTIVE.
- depends_on: [AUD-02, NMT-01, EXE-18]  (EXE-18 registers the new execution stats/status commands — their rows must exist before statuses flip to ACTIVE)
- touches: `setters/CommandSetter.java` (only if AUD-02 deviated), `terminal/available_commands/main/HelpCommand.java` or layer help (add `$ log-sessions` entry), `docs/<version>/conventions/command-naming.md` (status column updates only — content ownership stays with NMT-01)
- inputs: Sections 12, 14; AUD-02 output
- outputs: consistent registrations + help + doc statuses
- acceptance: `$ help` lists `$ log-sessions`; naming-doc registry statuses match `CommandSetter` ground truth; `mvn -B -ntp -f core/pom.xml clean verify` green
- size: trivial

## 6. Coordination notes

- **Rename planner (sections 01–03)**: consumes R1–R10 + scope codes for ALL renames (commands,
  env vars, classes, dirs). The "Rename log" table section is THEIR deliverable INTO this doc —
  agree ownership: this planner owns the doc skeleton/rules; rename planner appends rename rows.
- **EXE planner (sections 04–06 + EXE-18 command-registration step)**: `exe-` scope code is
  RESERVED here; EXE-18 owns registering the concrete execution stats/status commands — their
  table rows flip PROPOSED→ACTIVE via NMT-02.
- **PERF planner (sections 07–09)**: `prf-` exists; new perf commands must reuse it (e.g.
  `prf-policy`), never invent `perf-`.
- **SDK repo**: SDK/L1/L2 layers register their own commands via layer `LxCommandSetter`s —
  the same rules apply; SDK-side table rows are out of this doc's scope (core doc only) but the
  RULES are written to be layer-agnostic.

## 7. Open questions

- OQ-14.1 — `-status` suffix currently unused in core; reserved by unified-command-surface for
  live-state commands. Keep reserved (chosen) vs repurpose? Keep — consumers may rely on it.
- OQ-14.2 — `list-<noun>` vs `<scope>-<plural>`: current core has NO `list-*` commands (`$ env`
  lists implicitly). Rule R3/R6 chosen: inside a scope use `<scope>-<noun>` (`log-sessions`,
  `env`); `list-` only for future GLOBAL multi-domain listers. Confirm.
- OQ-14.3 — RESOLVED by critic round 1: canonical location is `docs/<version>/conventions/command-naming.md`,
  single owner NMT-01 (not `terminal/`).
- OQ-14.4 — Post-rename paths (`docs/2.0.0/`, `modules/`-side setter class names) assumed per
  confirmed decisions; implementer maps to final names at build time.
- OQ-14.5 — Version in docs path: `docs/2.0.0/` assumed (version bump confirmed); if docs-owner
  picks a different version dir, all `docs/<version>/` references in sections 10–14 shift
  together — single find/replace at implementation.
