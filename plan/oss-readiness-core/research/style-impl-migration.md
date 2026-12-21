# Research — `// WRITE` to `// IMPL` migration scope

- initiative: `oss-readiness-core`
- research date: 2026-12-09
- target repository: `/home/main/Projects/Repositories/own/sdks/core`

## 1. Mandate and scope

The mandate was to scope the user-approved style correction replacing inappropriate section-comment usage of `// WRITE` with `// IMPL`, including:

1. Exact usage of `// WRITE`, `//WRITE`, and nearby section-header conventions in:
   - `/home/main/Projects/Repositories/own/sdks/core`
   - `/home/main/Projects/Repositories/own/sdks/infra-plane-integration-sdk`
   - `/home/main/Projects/Repositories/own/apps/infra-plane`
2. A semantic assessment of whether existing `// WRITE` sections are CRUD/write sections or general implementation sections.
3. Exact persistent-guidance text in:
   - `/home/main/.codex/skills/dp3510-java-style/SKILL.md`
   - `/home/main/.devin/rules/dmitrij-java-style.md`
4. The treatment and drift risk of generated plugin-cache copies.
5. A migration strategy for core first and downstream repositories later.

No files were written or edited by the researcher. Plugin-cache copies, secrets, foreign mailboxes, controller-side state, and paths outside the authorized roots were not inspected.

Initiative constraints confirmed from the plan:

- The three repositories are sequential initiatives; core is first, while `infra-plane-integration-sdk` and `infra-plane` are read-only evidence sources for this initiative.
- Generated plugin-cache copies are intentionally not edited.
- Direct production-code modification of the two downstream repositories is an explicit non-goal of the core initiative.
- The only user-approved style-guide write exception outside the target repository is the canonical skill file and active Devin rule file.

## 2. Confirmed facts

### 2.1 Search method and totals

The inventory used these distinctions:

- Exact section-comment lines: `^\s*//\s*WRITE\s*$`
- No-space variant: `//WRITE\b`
- Any exact uppercase word collision: `\bWRITE\b`
- Existing replacement usage: `//\s*IMPL\b`

Counts are for production Java sources unless explicitly stated otherwise.

| repository | exact `// WRITE` section comments | files containing them | no-space `//WRITE` | production `// IMPL` |
| --- | ---: | ---: | ---: | ---: |
| core | 4 | 3 | 0 | 0 |
| infra-plane-integration-sdk | 5 | 1 | 0 | 0 |
| infra-plane | 25 | 21 | 0 | 0 |
| **total** | **34** | **25** | **0** | **0** |

Additional collision facts:

- In infra-plane, exact uppercase `WRITE` appears 39 times: 25 section comments, 13 `Permissions_Model.WRITE` permission checks, and the enum constant declaration itself at `infra-plane/src/main/java/infra_plane/models/service/Permissions_Model.java:7-10`.
- In infra-plane-integration-sdk, all 5 exact uppercase `WRITE` occurrences are section comments in `EndPointConfigurations.java`.

### 2.2 Core exact inventory

Paths below are relative to `/home/main/Projects/Repositories/own/sdks/core`.

| evidence | following methods | semantic assessment |
| --- | --- | --- |
| `core/src/main/java/core/tools/Output.java:69` | `print(...)` and `printSection(...)` at `Output.java:70-98` | Output-writing/printing methods; non-CRUD. |
| `core/src/main/java/core/terminal/tools/ConsoleController.java:126` | `writeChunk(...)` and `writeRawString(...)` at `ConsoleController.java:127-162` | Literal console/stream writing; non-CRUD. |
| `core/src/main/java/core/terminal/tools/ConsoleController.java:260` | inner `ConsoleOutputStream.write(...)` overrides at `ConsoleController.java:261-275` | Literal `OutputStream.write` implementations; non-CRUD. |
| `core/src/main/java/core/terminal/tools/CommandInputStream.java:122` | `writeLine(...)` at `CommandInputStream.java:123-146` | Writes/queues bytes into an input-stream buffer; non-CRUD. |

Representative evidence:

- `Output.java:69-81` places `print(...)` under `// WRITE`; the method sends formatted output through `LogOutput.printCommandOutput(...)` at `Output.java:81`.
- `ConsoleController.java:126-143` places `writeChunk(...)` under `// WRITE`; it calls `targetStream.write(...)` at `ConsoleController.java:142`.
- `ConsoleController.java:260-275` places the overridden `write(...)` methods of `ConsoleOutputStream` under `// WRITE`.
- `CommandInputStream.java:122-137` places `writeLine(...)` under `// WRITE`; it appends encoded input to `PENDING_LINES` at `CommandInputStream.java:137`.

Core does not use `// WRITE` as a CRUD section. Every current core occurrence is write-like I/O or output behavior, but none is CRUD persistence.

### 2.3 infra-plane-integration-sdk exact inventory

Paths below are relative to `/home/main/Projects/Repositories/own/sdks/infra-plane-integration-sdk`.

All 5 occurrences are in one file:

- `infra-plane-integration-sdk/src/main/java/infra_plane_integration_sdk/configs/EndPointConfigurations.java:15`
- `infra-plane-integration-sdk/src/main/java/infra_plane_integration_sdk/configs/EndPointConfigurations.java:30`
- `infra-plane-integration-sdk/src/main/java/infra_plane_integration_sdk/configs/EndPointConfigurations.java:44`
- `infra-plane-integration-sdk/src/main/java/infra_plane_integration_sdk/configs/EndPointConfigurations.java:58`
- `infra-plane-integration-sdk/src/main/java/infra_plane_integration_sdk/configs/EndPointConfigurations.java:76`

Representative evidence:

```java
                // READ
    public static final String SERVICES_EXIST_BY_ID_END_POINT = "/exist-by-id";
    public static final String SERVICES_FETCH_BY_ID_END_POINT = "/fetch-by-id";
    public static final String SERVICES_FETCH_ALL_END_POINT = "/fetch-all";
                // WRITE
    public static final String SERVICES_PLACE_END_POINT = "/place";
    public static final String SERVICES_REPLACE_BY_ID_END_POINT = "/replace-by-id";
                // DELETE
```

These are CRUD endpoint grouping labels. They are not implementation sections and not even method sections; they classify write endpoint constants such as `/place` and `/replace-by-id`.

### 2.4 infra-plane exact inventory

Paths below are relative to `/home/main/Projects/Repositories/own/apps/infra-plane`.

Endpoint constants — 5 occurrences in `infra-plane/src/main/java/infra_plane/additional_modules/configs/EndPointConfigurations.java:18`, `:33`, `:47`, `:61`, and `:79`. These group `/place` and `/replace...` endpoint constants between read/get constants and delete constants.

Controllers — 5 occurrences:

- `infra-plane/src/main/java/infra_plane/controllers/Configs_Controller.java:52`
- `infra-plane/src/main/java/infra_plane/controllers/ServiceReports_Controller.java:60`
- `infra-plane/src/main/java/infra_plane/controllers/Services_Controller.java:52`
- `infra-plane/src/main/java/infra_plane/controllers/Tokens_Controller.java:59`
- `infra-plane/src/main/java/infra_plane/controllers/Universal_Controller.java:86`

Services — 5 occurrences:

- `infra-plane/src/main/java/infra_plane/services/Configs_Service.java:81`
- `infra-plane/src/main/java/infra_plane/services/ServiceReports_Service.java:85`
- `infra-plane/src/main/java/infra_plane/services/Services_Service.java:79`
- `infra-plane/src/main/java/infra_plane/services/Tokens_Service.java:79`
- `infra-plane/src/main/java/infra_plane/services/Universal_Service.java:117`

Repository interfaces — 5 occurrences:

- `infra-plane/src/main/java/infra_plane/repositories/interfaces/Configs_RepositoryInt.java:15`
- `infra-plane/src/main/java/infra_plane/repositories/interfaces/ServiceReports_RepositoryInt.java:15`
- `infra-plane/src/main/java/infra_plane/repositories/interfaces/Services_RepositoryInt.java:15`
- `infra-plane/src/main/java/infra_plane/repositories/interfaces/Tokens_RepositoryInt.java:15`
- `infra-plane/src/main/java/infra_plane/repositories/interfaces/Universal_RepositoryInt.java:19`

Representative evidence:

```java
    // READ
    public ProcessingResult<Boolean> checkExistanceById(String id);
    public ProcessingResult<Service_Model> fetchById(String id);
    public ProcessingResult<List<Service_Model>> fetchAll();
    // WRITE
    public ProcessingResult<String> place(Service_Model service);
    public ProcessingResult<String> replaceById(Service_Model service);
    // DELETE
    public ProcessingResult<String> removeById(String id);
```

Repository implementations — 5 occurrences:

- `infra-plane/src/main/java/infra_plane/repositories/implementations/Configs_RepositoryImpl.java:108`
- `infra-plane/src/main/java/infra_plane/repositories/implementations/ServiceReports_RepositoryImpl.java:113`
- `infra-plane/src/main/java/infra_plane/repositories/implementations/Services_RepositoryImpl.java:240`
- `infra-plane/src/main/java/infra_plane/repositories/implementations/Tokens_RepositoryImpl.java:144`
- `infra-plane/src/main/java/infra_plane/repositories/implementations/Universal_RepositoryImpl.java:161`

### 2.5 Nearby section-header conventions

Counts below use exact line-only uppercase section comments in production Java sources.

| repository/source scope | `READ` | `GET` | `WRITE` | `DELETE` | `OTHER` | `TOOLS` | `VARIABLES` | `CONSTRUCTORS` | `GETTERS` / `GETTERS & SETTERS` | `VALIDATORS` |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| core `core/src/main/java` | 2 | 0 | 4 | 0 | 9 | 8 | 12 | 12 | 6 | 3 |
| SDK `infra-plane-integration-sdk/src/main/java` | 3 | 2 | 5 | 5 | 0 | 0 | 0 | 0 | 0 | 0 |
| infra-plane `infra-plane/src/main/java` | 22 | 4 | 25 | 25 | 14 | 0 | 23 | 20 | 0 | 0 |

Important patterns:

1. infra-plane has a strong CRUD triad pattern: `// READ`/`// GET`, then `// WRITE`, then `// DELETE` across endpoint constants, controllers, services, repository interfaces, and repository implementations.
2. infra-plane mixes `// READ` and `// GET`.
3. infra-plane models commonly use field-specific sections instead of `// GETTERS & SETTERS`.
4. Core uses `// READ` for stream read operations.
5. Core has no `// DELETE` section comments even though deletion-like operations exist.

### 2.6 Semantic assessment

Confirmed semantic facts:

1. There is no evidence in the three authorized repositories that `// WRITE` is used as a general implementation section.
2. All 30 downstream occurrences in `infra-plane-integration-sdk` and `infra-plane` are true write/CRUD groupings:
   - endpoint constants for `/place` and `/replace...`;
   - POST/PUT controller handlers;
   - service methods guarded by `Permissions_Model.WRITE`;
   - repository `place`/`replace` declarations and implementations.
3. All 4 core occurrences are literal write-like I/O or output sections, but not CRUD persistence sections.
4. Some write-like operations are already outside `// WRITE` sections.

User clarification on 2026-12-09: `// WRITE` has sense only for CRUD operations. Therefore true CRUD write sections must remain `// WRITE`; non-CRUD implementation/operational sections are the migration candidates for `// IMPL`.

### 2.7 Persistent guidance files

Both approved persistent guidance files contain exactly one `WRITE` reference, in the same formatting rule sentence. Neither file contains `IMPL`.

Canonical style skill evidence, `/home/main/.codex/skills/dp3510-java-style/SKILL.md:42`:

```text
- UPPER CASE section comments inside classes. Class member hierarchy is fixed: `// VARIABLES` -> `// CONSTRUCTORS` -> `// GETTERS & SETTERS` -> `// VALIDATORS` -> the rest of the functions (`// READ`, `// WRITE`, `// DELETE`, `// OTHER`, `// TOOLS`). Validator functions must be placed immediately after getters/setters and before all other functions. Short lower-case step comments inside methods (`// data load`, `// data parse into models`).
```

Active Devin rule evidence, `/home/main/.devin/rules/dmitrij-java-style.md:42` contains the same sentence.

The rule does not define whether `// WRITE` means CRUD writes, output writes, or general implementation. That missing definition is the root ambiguity.

The two approved guidance files are not identical outside line 42. The future edit should be narrow and should not overwrite one file wholesale with the other.

### 2.8 Plugin-cache treatment and drift risk

The initiative plan explicitly says generated plugin-cache copies are intentionally not edited. Risk assessment:

- If a plugin-cache copy contains the old guidance, it will continue to instruct agents to use the old convention even after the canonical skill and active Devin rule are corrected.
- The exact operational impact depends on cache refresh mechanics, which were not inspected.
- The safe mitigation is outside this initiative's write scope: the user or tooling owner should refresh/re-upload/clear the plugin cache after the two approved guidance files are updated. Until then, implementation prompts should explicitly state the approved semantics.

## 3. Implementation implications for planners

### 3.1 Recommended interpretation

The evidence and user clarification support a selective, semantics-preserving interpretation:

1. Use `// IMPL` for general implementation or operational sections.
2. Keep `// WRITE` where it deliberately labels true write operations in a CRUD-style read/write/delete structure.
3. Treat core's four existing `// WRITE` headings as the only in-scope migration candidates for this core initiative because they are non-CRUD operational implementations.
4. Treat downstream `// WRITE` headings as true CRUD sections and keep them.

A possible planner-controlled guidance wording is:

```text
- UPPER CASE section comments inside classes. Class member hierarchy is fixed: `// VARIABLES` -> `// CONSTRUCTORS` -> `// GETTERS & SETTERS` -> `// VALIDATORS` -> the rest of the functions (`// READ`, `// IMPL`, `// DELETE`, `// OTHER`, `// TOOLS`). Use `// IMPL` for general implementation sections; use `// WRITE` only when a section genuinely groups CRUD write operations in a read/write/delete structure. Validator functions must be placed immediately after getters/setters and before all other functions. Short lower-case step comments inside methods (`// data load`, `// data parse into models`).
```

### 3.2 Recommended migration order

1. **Update persistent guidance first.** Otherwise implementers will still be instructed to use `// WRITE` broadly.
2. **Edit only the target line in the two approved guidance files.** Do not synchronize unrelated differences between the canonical skill and active Devin rule.
3. **Migrate core production comments.** Replace exactly these four comment lines with `// IMPL`, preserving indentation:
   - `core/src/main/java/core/tools/Output.java:69`
   - `core/src/main/java/core/terminal/tools/ConsoleController.java:126`
   - `core/src/main/java/core/terminal/tools/ConsoleController.java:260`
   - `core/src/main/java/core/terminal/tools/CommandInputStream.java:122`
4. **Do not edit downstream production code in this initiative.** Re-audit in the later SDK and infra-plane initiatives because counts may drift.
5. **Never perform a raw global replacement of the word `WRITE`.** infra-plane has `Permissions_Model.WRITE` permission checks plus the enum constant; those are semantic API values and must remain unchanged.
6. **Do not rewrite initiative prose or historical documentation.** `PLAN.md` and `STATUS.md` references to `// WRITE` describe the migration itself.
7. **Do not broaden the migration into section restructuring.** Do not move write-like methods currently under `// OTHER` or `// ANY DATA`, do not add missing section headers, and do not normalize `// GET` versus `// READ` unless the approved plan explicitly expands scope.
8. **Preserve indentation exactly.**

### 3.3 Verification implications

Core's documented verification command is `cd core` then `mvn clean verify`: `/home/main/Projects/Repositories/own/sdks/core/README.md:57-65` and `/home/main/Projects/Repositories/own/sdks/core/CONTRIBUTING.md:8-16`.

Recommended verification after the core migration:

1. Confirm expected exact-comment counts with the line-only pattern `^\s*//\s*WRITE\s*$`.
2. Confirm the four expected `// IMPL` comments exist in core.
3. Confirm no `Permissions_Model.WRITE` occurrence was altered in downstream research inputs; downstream files should be untouched in this initiative.
4. Run `mvn clean verify` in `/home/main/Projects/Repositories/own/sdks/core/core` even though the intended production change is comment-only.
5. Run `git diff --check` before publication, as documented in `CONTRIBUTING.md`.

## 4. Contradictions, risks, and open questions

### Contradictions

1. Initial broad replacement wording versus observed semantics. The user clarification resolves this: `WRITE` is only for CRUD operations.
2. `// IMPL` versus interfaces/constants. Wholesale migration would be misleading, so it is rejected.
3. Fixed taxonomy versus actual taxonomy. Repositories also use `// GET`, domain-specific sections, field-specific sections, and sometimes no fixed hierarchy sections at all.
4. Guidance-file drift. The canonical skill and active Devin rule are identical at the target line but differ in unrelated sections.

### Risks

1. Semantic readability loss if true CRUD `// WRITE` labels are replaced.
2. Agent drift from plugin cache until the cache is refreshed.
3. Overly broad rewrites can damage the permission enum API or rewrite historical/prose references.
4. Scope creep if the migration expands into general section taxonomy cleanup.
5. Core ambiguity is resolved by user clarification: core's four non-CRUD uses are migration candidates even though they are literally write-like I/O.

### Open questions

1. Who refreshes or regenerates the plugin cache after the canonical skill and active Devin rule are updated, and when?
2. Should future style guidance mention literal I/O write sections explicitly, or are all non-CRUD implementation sections simply `// IMPL`?

## 5. Sources inspected

### Pipeline and initiative files

- `/home/main/.config/devin/skills/task-to-impl/roles/researcher.md`
- `/home/main/Projects/Repositories/own/sdks/core/plan/oss-readiness-core/PLAN.md`
- `/home/main/Projects/Repositories/own/sdks/core/plan/oss-readiness-core/STATUS.md`
- `/home/main/Projects/Repositories/own/sdks/core/plan/README.md`
- `/home/main/Projects/Repositories/own/sdks/core/plan/2026-12-08-file-logging-post-usage-corrections.md`

### core repository

- `README.md`
- `CONTRIBUTING.md`
- `core/pom.xml`
- `core/src/main/java/core/tools/Output.java`
- `core/src/main/java/core/terminal/Terminal.java`
- `core/src/main/java/core/terminal/tools/ConsoleController.java`
- `core/src/main/java/core/terminal/tools/CommandInputStream.java`
- `core/src/main/java/core/terminal/tools/TerminalInputStream.java`
- Repository-wide grep scans for exact `WRITE` section comments, no-space variants, `IMPL`, and uppercase section-header patterns.

### infra-plane-integration-sdk repository

- `README.md`
- `CONTRIBUTING.md`
- `infra-plane-integration-sdk/pom.xml`
- `infra-plane-integration-sdk/src/main/java/infra_plane_integration_sdk/configs/EndPointConfigurations.java`
- `infra-plane-integration-sdk/src/main/java/infra_plane_integration_sdk/tools/infra_plane/main/InfraPlaneAdapter.java`
- Repository-wide grep scans for exact `WRITE` section comments, no-space variants, `IMPL`, and uppercase section-header patterns.

### infra-plane repository

- `README.md`
- `infra-plane/pom.xml`
- `infra-plane/src/main/java/infra_plane/additional_modules/configs/EndPointConfigurations.java`
- `infra-plane/src/main/java/infra_plane/models/service/Permissions_Model.java`
- `infra-plane/src/main/java/infra_plane/models/service/Service_Model.java`
- Controller, service, repository-interface, and repository-implementation evidence listed above.
- Repository-wide grep scans for exact `WRITE` section comments, no-space variants, `IMPL`, permission enum collisions, and uppercase section-header patterns.

### Persistent guidance

- `/home/main/.codex/skills/dp3510-java-style/SKILL.md`
- `/home/main/.devin/rules/dmitrij-java-style.md`

### Intentionally not inspected

- Plugin-cache copies.
- Secrets, `.env` files, private keys, tokens, foreign mailboxes, controller-side state, or paths outside the authorized roots.
