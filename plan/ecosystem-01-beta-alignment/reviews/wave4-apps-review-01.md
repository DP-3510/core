# Review — Wave 4 ext-app-* steps (round 01)

- initiative: `ecosystem-01-beta-alignment`
- steps covered: `ext-app-feature-engine`, `ext-app-market-data-collector`, `ext-app-quant-research-engine`, `ext-app-runtime-market-data-collector`, `ext-app-infra-plane`
- stage: implementation (Wave 4 external dependency modernization)
- review round: 01
- date: 2026-12-12
- verdict: **APPROVED** (all five steps)

## Evidence inspected

### Poms (all read in full)

- `apps/feature-engine-eco-impr/feature-engine/pom.xml` (worktree on `impr`)
- `apps/market-data-collector/market-data-collector/pom.xml`
- `apps/quant-research-engine/quant-research-engine/pom.xml`
- `apps/runtime-market-data-collector/runtime-market-data-collector/pom.xml`
- `apps/infra-plane/infra-plane/pom.xml`
- `sdks/core/core/pom.xml` (jackson-bom addition confirmed: `tools.jackson:jackson-bom:3.3.0` imported before `spring-boot-dependencies:${spring-boot.version}=4.2.0`, lines 52-69)

### Commands run by this reviewer (all five verifies re-run independently)

| repo | command | result |
| --- | --- | --- |
| runtime-market-data-collector | `mvn -B -ntp -f runtime-market-data-collector/pom.xml clean verify` | BUILD SUCCESS, Tests run: 50, Failures: 0, Errors: 0 |
| infra-plane | `mvn -B -ntp -f infra-plane/pom.xml clean verify` | BUILD SUCCESS, 66 sources, no tests (repo has none) |
| feature-engine (worktree) | `mvn -B -ntp -f feature-engine/pom.xml clean verify` | BUILD SUCCESS, 29 sources, no tests |
| market-data-collector | `mvn -B -ntp -f market-data-collector/pom.xml clean verify` | BUILD SUCCESS, 35 sources, no tests |
| quant-research-engine | `cd quant-research-engine && mvn -B -ntp clean verify` | BUILD SUCCESS, 330 sources, no tests |
| quant-research-engine | `RunAllDevTests` / `RunPrototypeDevTests` on `target/classes` + dep classpath | 8/8 `*_DEV_TEST_OK` + 6/6 `*_DEV_TEST_OK` confirmed |

Note: the AGENTS.md-documented class names are under the new package root — correct invocation is `io.github.dp3510.quant_research_engine.dev_tests.RunAllDevTests` (the old unprefixed `quant_research_engine.dev_tests.*` names in the review brief are stale; implementer's claim verified with corrected FQNs).

### Other checks performed

- `grep -rn 'com\.fasterxml' --include='*.java'` across all five repos (excluding `target/`, `.git`): **zero hits** in every repo.
- `git diff --check` clean in all five repos; `git diff --cached --check` clean except pre-existing trailing-whitespace lines in `runtime-market-data-collector/plan/audit-and-completion/**` (historical staged docs, already recorded in `app-runtime-market-data-collector` review 01 — not Wave 4 content).
- All five repos on branch `impr`, changes uncommitted.
- `mvn dependency:tree` spot checks: mdc resolves `com.fasterxml.jackson.core:jackson-annotations:2.23` transitively via `tools.jackson.core:jackson-databind:3.3.0` (resolves the Wave-2-flagged `JsonSerializeAs` risk); qre resolves the same 2.23.
- `~/.m2` inspection: `spring-boot-starter-web:4.2.0`, `spring-boot-starter-webmvc:4.2.0`, `spring-boot-starter-data-mongodb:4.2.0`, `spring-boot-starter-mongodb:4.2.0`, `com.squareup.okhttp3:okhttp-jvm:{5.5.0,5.5.1}` all present.
- Web check: `com.squareup.okhttp3:okhttp-jvm:5.5.1` is the current latest GA (published 2026-10-23); Maven Central lists only `okhttp-jvm`/`okhttp-android` variants for OkHttp 5 KMP — the artifact rename is legitimate and required for Maven builds.
- Jackson 3 pom inspection (`jackson-databind-3.3.0.pom`): annotations intentionally remain at the Jackson 2.x groupId — "Annotations remain at Jackson 2.x group id".

## Per-repo findings

### ext-app-feature-engine — APPROVED

- Boot parent `spring-boot-starter-parent:4.2.0`; `jackson-bom:3.3.0` import present; internal deps all `io.github.dp-3510:*:1.5.1-beta-01-SNAPSHOT` (infra SDK, market-data-sdk, silver-bullet, custom-strategy-parser-01-sdk); explicit `tools.jackson.core:jackson-databind` now BOM-managed (version pin removed); no `com.fasterxml` deps or imports; no milestone versions; verify re-run green.

### ext-app-market-data-collector — APPROVED

- Same shape: Boot 4.2.0 parent, jackson-bom 3.3.0, core+infra SDK at `1.5.1-beta-01-SNAPSHOT`, jackson-databind unversioned, `spring-boot-starter-web`, no com.fasterxml anywhere. The Wave-2 non-blocking flag (jackson-annotations 2.19.4 lacking `JsonSerializeAs` under Boot 3.5.11) is resolved: jackson-bom 3.3.0 now manages annotations to 2.23. Verify re-run green.

### ext-app-quant-research-engine — APPROVED

- Boot 4.2.0 parent, jackson-bom 3.3.0, three internal deps at train version, `mainClass` still `io.github.dp3510.quant_research_engine.Main`. `com.fasterxml.jackson.core:jackson-annotations` (unversioned) remains as a direct dep — verified legitimate/required: Jackson 3 `jackson-databind` depends on `com.fasterxml.jackson.core:jackson-annotations` (annotations stay at the 2.x groupId by Jackson project design); it is also pulled transitively anyway, so the explicit declaration is redundant but harmless and BOM-managed. Zero `com.fasterxml` imports in sources. Dev tests independently re-confirmed 8/8 + 6/6.

### ext-app-runtime-market-data-collector — APPROVED

- No parent; `spring-boot-dependencies:${spring-boot.version}=4.2.0` BOM import with `tools.jackson:jackson-bom:3.3.0` correctly declared BEFORE it (first-declared wins — Jackson unified to 3.3.0 while Boot manages the rest). okhttp `4.12.0` → `com.squareup.okhttp3:okhttp-jvm:5.5.1` via `${okhttp.version}`: correct KMP artifact for Maven/JVM, latest GA, `okhttp3.*` API unchanged — sole usage `tools/adapters/BinanceWebSocketClient.java` compiles and all 50 tests pass. `junit-jupiter` test dep unversioned → Boot-managed 6.1.3 (latest GA per research). Plugins at latest GA (enforcer 3.7.0, resources 3.5.0, compiler 3.16.0, surefire 3.6.1). Verify re-run green, 50/50 tests.

### ext-app-infra-plane — APPROVED

- Boot 4.2.0 parent, jackson-bom 3.3.0, core dep at train version, jackson-databind + `spring-boot-starter-web` + `spring-boot-starter-data-mongodb`. Zero `com.fasterxml` in pom and sources (implementer claim confirmed). Source imports are Boot-4 clean (`org.springframework.boot.autoconfigure.SpringBootApplication`, `org.springframework.web.bind.annotation.*`, `javax.net.ssl` is JDK). The folded/superseded `plan/core-alignment` Boot4/Jackson3 work is consistent with this outcome. Verify re-run green (66 sources compiled, repackage OK).

## Non-blocking observations

1. **Deprecated starter alias names (all 5 repos).** `spring-boot-starter-web` is used everywhere; at Boot 4.2.0 it is still published but its own POM description says "deprecated in favor of spring-boot-starter-webmvc". Core uses the canonical `spring-boot-starter-webmvc`. Functionally identical (the alias pulls the same `spring-boot-webmvc`/`spring-boot-starter-jackson`/`spring-boot-starter-tomcat` deps) and all builds are green — recommend renaming to `-webmvc` (and infra-plane's `spring-boot-starter-data-mongodb` → `spring-boot-starter-mongodb`, which is the Boot 4 canonical name the alias delegates to) as a Wave 5 `eco-verify` cleanup or small follow-up, not a blocker.
2. **qre redundant `jackson-annotations` declaration.** Unnecessary (transitive via jackson-databind) but legitimate and BOM-managed; harmless.
3. **runtime-mdc has no `<parent>`** — intentional design (BOM-import style matching core); verified correct ordering and `${spring-boot.version}` propagation to the boot plugin.
4. Pre-existing staged-whitespace findings in `runtime-market-data-collector/plan/audit-and-completion/**` remain as recorded in the Wave 2 review; untouched by Wave 4.

## Majors / pre-releases reported

- Spring Boot `3.5.x → 4.2.0` (major) — approved at plan gate.
- Jackson 2 → Jackson 3 (`tools.jackson`, unified `jackson-bom:3.3.0`) — approved.
- OkHttp `4.12.0 → okhttp-jvm 5.5.1` (major + KMP artifact rename) — reported; latest GA.
- JUnit → 6.1.3 Boot-managed (latest GA; `6.2.0-M1` milestone correctly not used).
- No milestone/RC versions anywhere in the touched poms.

## Conclusion

All acceptance criteria met: Boot 4.2.0 everywhere, Jackson unified to 3.3.0 via correctly ordered `jackson-bom` imports (all 5 app poms + core), internal coords intact on `1.5.1-beta-01-SNAPSHOT`, no `com.fasterxml` usage remains, all verifies independently re-run green (including runtime-mdc's 50 tests and qre's 14 dev tests), `git diff --check` clean. **APPROVED — no further review pass required.**
