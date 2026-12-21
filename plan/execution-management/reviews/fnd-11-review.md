# FND-11 review — expl/consumer-maven migration

- Step: FND-11 (implementation), review round 1, 2026-12-15
- Verdict: **APPROVED**

## Evidence inspected

- `git status` / `git diff -- expl/` — no commits by this step (HEAD unchanged at `295d4cd`); expl changes limited to `expl/**` files listed below plus STATUS.md. Worktree-wide modifications belong to sibling in-flight steps (PERF-08/NMT-02 turbulence noted, consistent with implementer report).
- `expl/consumer-maven/pom.xml:27` — core dep `1.5.1-beta-01-SNAPSHOT` → `2.0.0-beta-01-SNAPSHOT`. Correct coordinate (`io.github.dp-3510:core`), matches installed `~/.m2/repository/io/github/dp-3510/core/2.0.0-beta-01-SNAPSHOT/core-2.0.0-beta-01-SNAPSHOT.jar` (installed 2026-12-15 20:26).
- `Main.java`, `CoreBootstrapConsumerTest.java` — `core.main.CoreBootstrap` → `core.core.CoreBootstrapModule`; `tools.Environment` → `tools.EnvironmentModule`. Verified against source: `CoreBootstrapModule.builder()` exists (CoreBootstrapModule.java:23), `Builder.environment(LxEnvironmentInt)` (:64), `EnvironmentModule implements LxEnvironmentInt` (EnvironmentModule.java:13) with `static of(Map)` (:43).
- `TerminalProgressExample.java` — `LxTerminalProgressInt`/`LxTerminalProgressTaskInt` (deleted in FND-05) → `LxProgressSessionInt`/`LxProgressTaskInt`; `main.ModuleManager` → `core.ModuleManager`; `TerminalProgressRunner` → `TerminalProgressRunnerModule`; `TerminalProgressState` kept concrete (OQ-1 value-type precedent — consistent with FND-02b/FND-05 precedent). Verified: `LxProgressSessionInt.advanceStep()` returns `ProcessingResult<TerminalProgressState>` (:18); `LxProgressTaskInt.processing(LxProgressSessionInt)` matches anonymous impl; `TerminalProgressRunnerModule(LxProgressControllerInt)` ctor (:17) matches `ModuleManager.getTerminalProgressController()` return type (:460); `initTerminalProgressController()` exists (:473).
- `expl/downstream/spring-import.example.java` — `@Import(SslSetterModule.class)`; verified `SslSetterModule` is `@Configuration` (SslSetterModule.java:13) so the import is compile-safe.
- `expl/environment/*.env.example` — env-var prefixes swept to `MAIN_MODULE_*`/`DEBUGGING_MODULE_*`; every renamed var cross-checked against `builders/env/modules/*Builder.java` (`MAIN_MODULE_CORE_AUTO_START`, `MAIN_MODULE_APP_NAME`, `MAIN_MODULE_IS_APP_ACTIVE`, `MAIN_MODULE_APP_PORT`, `DEBUGGING_MODULE_*` all parse real vars). Unchanged vars (`SSL_ENABLED`, `mTLS_ENABLED`, `TLS_VERSION`, `VAULT_*`, `NTW_VAULT_*`, `FILE_LOGGING_*`, `*_HTTP_CLIENT_*`) still match builders.
- Post-sweep grep over `expl/**` (excluding `target/` build output): zero hits for `core.main.`, bare `tools.Environment`, `LxTerminalProgress*`, `TerminalProgressRunner` un-suffixed, `CoreBootstrap` un-suffixed, `1.5.1`, `docs/1.5.0`, `Configurations`. Only residue: consumer test's own class name `CoreBootstrapConsumerTest` (correct — it is the test class name, not an API ref) and one prose `SslSetter` mention (see observations).
- Independent verification run: `mvn -B -ntp -f expl/consumer-maven/pom.xml clean verify` → **BUILD SUCCESS, Tests run: 1, Failures: 0** (~2.4s) — consumer compiles and tests green against the installed 2.0.0-beta-01-SNAPSHOT binary, proving binary consumption.
- Core regression (953 tests in /tmp isolation) — implementer evidence reused; in-repo re-run was unsafe due to concurrent sibling `clean`/compile turbulence (PERF-08 review in flight). Acceptable per step instructions.

## Acceptance criteria

- `install -DskipTests` + consumer `clean verify` green — VERIFIED (install evidence in ~/.m2 timestamp; consumer verify reproduced by reviewer).
- Example uses new `core.core` packages + `XModule` names + role interfaces — VERIFIED.
- Scope `touches: expl/consumer-maven/**` — implementer extended to `expl/**` doc/env residue; see observations.

## Findings

None blocking.

## Non-blocking observations

1. **Scope extension beyond `touches`**: step spec lists `touches: [expl/consumer-maven/**]`; implementer also edited `expl/README.md`, `expl/downstream/{integration-expectations.md,maven-dependency.example.xml,spring-import.example.java}`, `expl/environment/*.env.example`, `expl/docker/java-21-template-expectations.md`, `expl/vault/vault-expectations.md`. Justified: these are consumer-facing expl artifacts carrying the same stale 1.5.1 coordinates, deleted class names, and pre-rename env-var prefixes — leaving them would ship broken examples. All edits are name-only/mechanical and verified correct against current source. Recorded as an accepted deviation; no rework needed.
2. `expl/environment/plain-http.env.example:35` comment still says "through SslSetter" (bean prose). `SslSetterModule` is the class; the comment refers to the SSL bean behavior. Cosmetic only — optional `SslSetterModule` wording.
3. Implementer notes claim `expl/downstream/maven-dependency.example.xml` "already carried 2.0.0-beta-01-SNAPSHOT (prior step)" — inaccurate: the git diff shows this step changed it 1.5.1→2.0.0. Outcome correct; notes detail wrong. No action.
4. `expl/consumer-maven/target/` build output present in worktree but git-ignored (not in `git status`); no action.

## Recommendation

Step complete — FND-11 was the last foundation step; unblocks SDK-side migration work per plan ordering. No further review pass required.
