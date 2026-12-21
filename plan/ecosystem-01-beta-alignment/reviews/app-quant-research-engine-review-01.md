# Review — app-quant-research-engine (round 01)

- Step: `app-quant-research-engine` (PLAN.md §10, Wave 2)
- Stage: implementation review
- Review round: 01
- Date: 2026-12-12
- Reviewer: independent reviewer subagent
- Verdict: **APPROVED**

## 1. Scope reviewed

Repo `/home/main/Projects/Repositories/own/apps/quant-research-engine`, branch `impr`, all work uncommitted. Buildable module is the nested `quant-research-engine/quant-research-engine/` (repo root has no pom). Untracked `simulation-to-validate/` is pre-existing and was ignored per assignment.

## 2. Evidence inspected (all produced by reviewer)

- `git status --porcelain`: 345 entries — 330 `RM` java renames `quant_research_engine/**` → `io/github/dp3510/quant_research_engine/**` under `src/main/java`, plus modified `quant-research-engine/pom.xml`, `AGENTS.md`, 11 `notes/**/*.md`, `presets/README.md`. Only other untracked entry: pre-existing `simulation-to-validate/`.
- `find quant-research-engine/src -name '*.java' | wc -l` → **330** (matches implementer report).
- Legacy-ref grep (excluding `target/`, `.git/`, `simulation-to-validate/`) for unprefixed `quant_research_engine` root, `import core.|market_data_sdk.|quant_sdk.|infra_plane_integration_sdk.`, `com.fasterxml.jackson.databind|node|core.type`, `DP-3510-frameworks`, `own-frameworks`, `1.2.1-SNAPSHOT` across java/xml/md/txt/sh/yml → **zero hits**.
- Package declarations: all 60 unique `package` lines are `io.github.dp3510.quant_research_engine.*`; subpackage set matches the inventory (`additional_modules.*`, `configs.remote.*`, `dev_tests{,.in_memory}` under `src/main`, `models`, `research.*`, `simulations.*` incl. legacy prototype `simulations.{models,tools,scripts,stats,configs}`, `tools.*`). No sed-mangling: no `io.github.dp3510.io.github`, no `dp3510.dp3510`, no misplaced `io.github.dp3510.simulations.*` (the legitimate `…quant_research_engine.simulations.core` subpackage is intact).
- Import audit: every `import` is `java.*`, `io.github.dp3510.*` (core / infra_plane_integration_sdk / market_data_sdk / quant_sdk / own root), or `tools.jackson.*`; no other first-party or Jackson2 imports remain.
- `quant-research-engine/pom.xml` (read in full + `git diff`): groupId `DP-3510-frameworks` → `io.github.dp-3510`; version `1.2.1-SNAPSHOT` → `1.5.1-beta-01-SNAPSHOT`; artifactId `quant-research-engine` unchanged; deps `infra-plane-integration-sdk`, `market-data-sdk`, `quant-sdk` all → `io.github.dp-3510:*:1.5.1-beta-01-SNAPSHOT`; spring-boot plugin `mainClass` → `io.github.dp3510.quant_research_engine.Main`; Boot parent kept at `3.5.11`. **Note:** the pre-change pom never had a direct `core` dependency (inventory §9.5 was stale on this point); core still arrives transitively via the SDKs — no regression introduced.
- Jackson migration spot-check: `fieldNames()` → `propertyNames().iterator()` pattern confirmed (e.g. `JsonFields.java:143,167,191,216`, `RemoteConfigurationsSetter.java:288,368`, `RemoteReportSetter.java:95,206`, `WorkspaceDocumentParser.java:132,140`, parsers); `isContainerNode()` → `isObject() || isArray()` at `RemoteConfigurationsSetter.java:391`. Zero remaining `fieldNames()`/`isContainerNode()`/`com.fasterxml` refs in `src/`.
- `Main.java`: package decl + imports updated; plain `main` → `ModuleManager.initTerminal()` → `L2AppStarter` → `terminal.start()` — unchanged behavior, no `@ComponentScan`/`@SpringBootApplication` in this app (terminal-driven, consistent with inventory).
- Docs: `AGENTS.md:14,22,25,33` dev-test commands now use `io.github.dp3510.quant_research_engine.dev_tests.*`; `notes/docs/01-getting-started.md` package/FQN/exec-class refs updated; grep for stale versions (`1.4.5|1.5.0|1.1.0|1.0-SNAPSHOT|1.2.1`) across `AGENTS.md notes presets README.md` → zero hits. All `quant_research_engine` occurrences in md/txt are under the new `io.github.dp3510.` prefix.
- Misspellings/class names preserved (e.g. `MaskedCompraisionEngine`, `Compraision`-family identifiers still present; renames keep identical basenames).
- `dev_tests` remain under `src/main/java` per AGENTS.md convention — confirmed.

## 3. Commands run by reviewer

- `cd quant-research-engine && mvn -B -ntp clean verify` → **BUILD SUCCESS**, 330 source files compiled, no tests (repo has no `src/test`; expected), jar `quant-research-engine-1.5.1-beta-01-SNAPSHOT.jar` built + repackaged.
- `mvn -q dependency:build-classpath -Dmdep.outputFile=/tmp/qre-cp.txt` then `java -cp "target/classes:$(cat /tmp/qre-cp.txt)" io.github.dp3510.quant_research_engine.dev_tests.RunAllDevTests` → **8/8 `*_DEV_TEST_OK`** (NEXT_GEN_FOUNDATION/ENGINE/ENGINE_ORCHESTRATION/STRATEGY/PERSISTENCE/WORKSPACE/RESEARCH/VALIDATION). Independently reproduced implementer's claim.
- Same classpath, `RunPrototypeDevTests` → **6/6 `*_DEV_TEST_OK`** (SIMULATION_COSTS/LONG_TP_SL/ORDER_LIFECYCLE/RANDOM_ENTRIES/REVERSAL_MIRROR/REVERSED_PAIR).
- `git diff --check` → clean (exit 0); `git diff --cached --check` → clean.
- `unzip -l` on built jar → all own classes under `io/github/dp3510/quant_research_engine` (418 entries); no legacy-package classes.
- `mvn dependency:tree -Dincludes=jackson` → `tools.jackson.core:jackson-databind:3.1.8` → `jackson-core:3.1.8`; `com.fasterxml.jackson.core:jackson-annotations:2.21`.

## 4. jackson-annotations:2.21 assessment

- `jackson-databind:3.1.8`'s pom declares `com.fasterxml.jackson.core:jackson-annotations` with version `${jackson.version.annotations}` resolved from its parent — Jackson 3 keeps annotations on the 2.x artifact/versioning line. Boot `3.5.11` parent manages annotations at `2.19.4`, which predates `JsonSerializeAs` used by Jackson 3 databind code paths; implementer's reported `NoClassDefFoundError` is plausible and the explicit `2.21` pin matches the databind 3.1.x pairing. Dev tests exercise the databind parsers heavily and all pass, so the pin is verified working, not just asserted.
- Consistent: both jackson artifacts are pinned explicitly (databind `3.1.8`, annotations `2.21`), same pattern accepted in `sdk-quant` review for databind. Boot 3.5.11 parent still manages a conflicting older annotations version, but the explicit dep wins dependency mediation — confirmed resolved to 2.21 in the tree. Wave 4 (`ext-app-quant-research-engine`) owns the Boot 4/Jackson 3 BOM modernization and can revisit.

## 5. Findings

Blocking: none.

Non-blocking observations:

1. Worktree state is mixed staged/unstaged (`RM` = staged rename + unstaged content edits on the same files). Harmless now; `eco-publish` must ensure `git add -A`-equivalent staging before committing so renames+edits land together.
2. `jackson-annotations:2.21` is a hardcoded patch pin alongside hardcoded `jackson-databind:3.1.8`; acceptable for this wave, revisit under Wave 4 external-deps step.
3. Inventory §9.5 listed a direct `core` pom dep that did not exist in the actual pom — implementer correctly did not invent one; core remains transitive. No action needed.
4. Boot parent remains `3.5.11` while core/SDKs are Boot 4.2.0-era — same accepted deferral as other Wave 2 app steps; unified in Wave 4.

## 6. Re-review requirement

None — approved as-is.
