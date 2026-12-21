# PLAN — unified-command-surface

STATUS: COMPLETED
Created: 2026-12-12 · Updated: 2026-12-12

## 1. Goal

Unify terminal command naming ecosystem-wide: one verb vocabulary (load vs reload boundary fixed), canonical kebab-case names, consistent `-stats`/`-status`/`list-` suffix rules, typo/abbreviation cleanup — as ONE initiative spanning core, infra-plane-integration-sdk, and L2 apps.

## 2. Confirmed scope / non-goals

**In scope:** command-name strings + help text + name-embedded messages + asserting tests + current docs in: sdks/core, sdks/core-test-layer, sdks/infra-plane-integration-sdk, apps/infra-plane, apps/quant-research-engine; verify-only conformance checks for apps/market-data-collector, apps/runtime-market-data-collector, apps/feature-engine; hidden-alias backward compatibility.

**Non-goals:** historical `plan/`/`notes/` artifacts not rewritten; console-controller's own non-core command interface; binance-data-collector legacy migration (decision gate only); hyperliquid dead `AllMidsCommand`; RMDC REST endpoint renames; shared remote-config command abstraction (explicitly rejected — this is a rename, not a redesign); Terminal mechanics (`placeCommand`/`replaceCommand`/`normalizeCommandName`) unchanged.

## 3. Current-state constraints

- `Terminal.placeCommand` = putIfAbsent, `replaceCommand` = Map.replace **silent no-op on missing key** (`core/.../terminal/Terminal.java:107,115`) — hidden aliases are free; `$ help`/`$ all-stats` names are FROZEN because every layer `replaceCommand`s them.
- Help text is hand-maintained per layer (`HelpCommand`, `L1HelpCommand`, each app's `L2HelpCommand`) — every rename must update registration + help map + embedded message strings + tests atomically within a repo.
- Command names are runtime strings — no downstream compile breakage, but feature-engine `L2StartupValidator` hardcodes expected names (atomicity hazard).
- ~110 names ecosystem-wide; inventories in `research/`.

## 4. Conventions

DP-3510 style (`/home/main/.devin/rules/dmitrij-java-style.md`): kebab-case `"$ name"` literals in setters, `[ $ name]`→`[$ name]` in help maps, aliases as extra `placeCommand` lines to the same instance, no new abbreviations.

## 5. Proposed structure

No new files/modules — edits only: `CommandSetter.java`, `HelpCommand.java`, `L1CommandSetter.java`, `L1HelpCommand.java`, per-app `L2CommandSetter`/`L2HelpCommand`/validators/messages, tests, docs. Exact per-repo file lists in `sections/execution-plan.md` step `touches`.

## 6. Ecosystem integration

Layer order L0 core → L1 SDK → L2 apps; each layer's `$ help`/`$ all-stats` override must keep working — frozen names guarantee this. Apps are independent releases; app-local renames need only that repo's train. Build order for verification: core → core-test-layer/sdk → apps (`mvn install` downstream).

## 7. Data contracts

Not relevant — no data/config contract changes; command names are runtime strings only. Env vars untouched.

## 8. Deployment plan

Not relevant — no image/deploy changes. docker-images env examples contain no command names (verified).

## 9. Control and operational surface

This IS the control-surface change: canonical verb vocabulary + rename manifest in `sections/naming-spec.md` §1–§3 (single source of truth; `sections/rename-manifest.md` is a pointer). Key decisions: `load` = one-shot external ingestion, `reload` = refresh of already-mirrored state; `-stats` = config/state snapshot, `-status` = live process state; `list-<noun>` replaces `saved-*` outside group namespaces; singular `remote-config`/`remote-report` everywhere; hidden aliases for all renames except hard removals (`run-stats`, `src-stats`, `saved-cofngis`).

## 10. Step decomposition

15 steps in `sections/execution-plan.md` (schema-conformant): core impl→tests→docs; core-test-layer tests; SDK impl→docs; infra-plane impl→docs; QRE impl→docs; verify-only steps for MDC/RMDC/FE; `policy-gates` (OQ ratification); `final-verify-all`. Wave 1 fully parallel (no inter-repo deps since `$ help`/`$ all-stats` frozen); intra-repo chains via depends_on.

## 11. Verification plan

Per-repo `mvn clean verify`/`mvn test` (exact commands in execution-plan §verification, incl. QRE dev-test classpath runners); grep sweeps for stale `$ <old-name>` excluding `plan/**` and intentional alias lines; setter↔validator consistency greps; `$ help` smoke checklist; `final-verify-all` cross-repo sweep.

## 12. Publication plan

Per-repo purpose branch `impr/unified-command-surface` (or `dev` per repo convention — user decides at publication); commit split impl/tests/docs per repo; push/merge to main per repo ONLY on explicit user request, same as previous initiatives. Plan tree lives in sdks/core; work spans repos — each repo's STATUS tracked in the shared `STATUS.md` step table.

## 13. Open questions

OQ-1..OQ-6 in `sections/naming-spec.md` §6 — ratified via `policy-gates` step at execution start (or at this approval gate): bare `$ stats` alias fate, REST/command coupling policy, BDC migration, `force-catch-up` confirmation, hard-removal list, cross-repo publication shape.
