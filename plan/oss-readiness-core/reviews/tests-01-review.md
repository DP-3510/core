# tests-01 independent review

- step: `tests-01` — Add migration contract regression tests
- stage: tests
- review round: 1
- date: 2026-12-10
- reviewer: devin-reviewer (independent)

## Verdict

APPROVED

## Acceptance criteria results

| Acceptance item | Result |
| --- | --- |
| Targeted command `mvn -B -ntp -f core/pom.xml -Dtest=PublicCoordinatesTest,SslSetterBoot4ContractTest,SslSetterTest,NetworkSecretsLoaderTest,ExceptionDiagnosticsTest test` ends in `BUILD SUCCESS` | PASS — reviewer independently reran the exact command; exit 0, `Tests run: 12, Failures: 0, Errors: 0, Skipped: 0`, `BUILD SUCCESS` |
| Canonical command `mvn -B -ntp -f core/pom.xml clean verify` ends in `BUILD SUCCESS` | PASS — reviewer independently reran the exact command; exit 0, 83 production and 24 test sources compiled, `Tests run: 115, Failures: 0, Errors: 0, Skipped: 0`, `BUILD SUCCESS`, zero `[WARNING]` lines |
| Exactly two new migration-focused test classes, with no existing source modification | PASS — live/evidence source manifests prove exactly two added source files, zero removed files, and zero changed existing source hashes; tracked and cached diffs are empty |
| New tests prove the new package root | PASS — `PublicCoordinatesTest` asserts representative public types and recursively scans all compiled `.class` files under `target/classes`, requiring every class path below `io/github/dp3510/core/` and at least 83 top-level classes |
| New tests prove the Jackson 3 public API type generation | PASS — reflection assertions require `ModuleManager.getObjectMapper()` and `setObjectMapper(...)` to use exactly `tools.jackson.databind.ObjectMapper`; a Jackson 2 regression would fail compilation, method lookup, or exact type assertions |
| New tests prove the Boot 4 Tomcat factory type | PASS — the test compiles against `org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory` and asserts the public `SslSetter.customize` parameter type is exactly that Boot 4 class |
| New tests prove port/SSL/mTLS application behavior with non-secret dummy values | PASS — `SslSetterBoot4ContractTest` uses dummy store names/passwords and asserts port, SSL enabled state, key/trust store paths, types, alias, passwords, enabled protocol, `NEED` client authentication when mTLS is enabled, and no client-auth requirement when mTLS is disabled |
| Tests follow repository/test style constraints | PASS — import-section comments are present and ordered, no tabs/trailing whitespace/CRLF, no lambdas/streams/enhanced-for/`var`/`Optional`, test-class naming and Maven/JUnit usage match the repository |
| Evidence mechanism and publication boundary | PASS — evidence is complete and internally consistent; no hidden production change, commit, staging, push, branch mutation, downstream edit, or secret use was found |

## Evidence inspected

Implementer evidence under `plan/oss-readiness-core/step-evidence/tests-01/`: `README.md`, `acceptance-mapping.md`, `paths.txt`, `pre-start-verification.txt`, `before-absent-paths.txt`, `after-absent-paths.txt`, `before-manifest.txt`, `after-manifest.txt`, `source-before-manifest.txt`, `source-after-manifest.txt`, `step.diff`, `new-files.diff`, `commands.log`, `mvn-targeted-test.log`, `mvn-clean-verify.log`, `build-output-summary.md`, `static-validation.log`, `git-hygiene.log`, `git-status.txt`, `untracked-files.txt`, `untracked-classification.txt`, `evidence-consistency.txt`, `final-validation.log`, all exit markers, `redaction-notes.md`, and the path-limited before/after copies.

Implementation files inspected directly:

1. `core/src/test/java/io/github/dp3510/core/PublicCoordinatesTest.java` — representative package assertions at lines 30-37, compiled package-tree scan at lines 39-57, Jackson 3 public API assertions at lines 59-69, and Boot 4 factory assertions at lines 71-79.
2. `core/src/test/java/io/github/dp3510/core/setters/SslSetterBoot4ContractTest.java` — full SSL contract assertions at lines 28-49, mTLS-disabled contrast at lines 51-63, and dummy non-secret configuration/password setup at lines 65-89.
3. Relevant production surface: `core/src/main/java/io/github/dp3510/core/setters/SslSetter.java`, `core/src/main/java/io/github/dp3510/core/main/ModuleManager.java`, `core/src/main/java/io/github/dp3510/core/configs/NetworkConfigurations.java`, and the existing `core/src/test/java/io/github/dp3510/core/setters/SslSetterTest.java`.

## Reviewer-produced verification (independent, not reused)

1. Reviewer reran the exact targeted command: exit 0; per-class results were `ExceptionDiagnosticsTest` 3/3, `SslSetterBoot4ContractTest` 2/2, `SslSetterTest` 1/1, `NetworkSecretsLoaderTest` 2/2, and `PublicCoordinatesTest` 4/4; total `Tests run: 12, Failures: 0, Errors: 0, Skipped: 0`; `BUILD SUCCESS`. The visible ERROR lines were expected test-covered `ProcessingResult` application logs from negative Vault-stub paths, not test failures.
2. Reviewer reran the exact canonical command: exit 0; `Compiling 83 source files` for production, `Compiling 24 source files` for tests, `Tests run: 115, Failures: 0, Errors: 0, Skipped: 0`, `BUILD SUCCESS`, and zero Maven `[WARNING]` lines at line start.
3. Reviewer independently compared `source-before-manifest.txt` with `source-after-manifest.txt`: 106 before entries, 108 after entries, exactly the two approved test files added, zero removals, zero changed existing hashes. The before source inventory was 83 production Java files plus 22 test Java files and `core-version.properties`; after it was 83 production plus 24 test Java files. After the reviewer Maven runs, the live `core/src` tree still matched the after manifest exactly with zero missing, zero mismatched, and zero extra files.
4. Live test-file hashes match the after-evidence copies exactly: `PublicCoordinatesTest.java` SHA-256 `2aca415a8c660172169dc0cfb375feadf0eebf6298ad773d8e06a9b11c32848b`; `SslSetterBoot4ContractTest.java` SHA-256 `c50f4c1806974664e6efc683c6ccc8babf1df51b8ff28e1190ce29c39e09965f`.
5. Reviewer reproduced `step.diff` byte-for-byte from the before/after evidence trees (SHA-256 `a20543207a00bcb00420eed3d4e741b23b13f6ac9a7e6ee5d6c6f2d18e1e4d80`) and reproduced `new-files.diff` byte-for-byte from the live added files (SHA-256 `8df064e6a70f7d4ff34842fdd53935cc8000d2b8281d0f0fa51a2e0459bfff4b`). The recursive diff surface is limited to the two added test files and the expected STATUS operational-state change.
6. Reviewer validated the evidence inventory itself: 46 listed files, 46 actual files excluding the manifest, zero missing, zero hash mismatches, zero extras. Before absence proof lists exactly the two required test paths; after absence proof is empty. No env-like evidence files exist, and no private-key/secret-marker content was found. The only password-like literals are the explicitly documented dummy values `unit-test-key-password` and `unit-test-trust-password`.
7. Reviewer inspected the compiled-class contract target after the build: `target/classes` contained 100 `.class` files, 83 top-level classes, and zero class files outside `io/github/dp3510/core/`; this makes the compiled package-tree scan non-vacuous.
8. Reviewer verified the SSL test is behavioral rather than compilation-only: it constructs the Boot 4 factory directly, invokes `new SslSetter().customize(factory)`, and reads concrete values from `factory.getSsl()`/`factory.getPort()`. The mTLS-enabled case requires exact `Ssl.ClientAuth.NEED`; the mTLS-disabled case requires `ssl.getClientAuth()` to remain null, which precisely captures the current no-client-auth-requirement behavior and would fail if `NEED` were applied unconditionally.
9. Reviewer verified current repository hygiene after both Maven runs: branch `impr`; HEAD `020f3063bf89e2ca93150a853a24c8addc109fde` (`Modernized Maven build plugins.`); zero tracked diff entries; zero cached diff entries; nonignored untracked files exactly the two approved new test files; `impr` is seven commits ahead of `origin/main` and not behind; `git diff --check` exit 0.
10. Reviewer checked for hidden publication/mutation: zero git object files and zero ref files were created after the tests-01 start timestamp, no reflog entries exist after the `impl-08` commit, `.git/packed-refs` was untouched, no `origin/impr` ref exists, and the index has zero staged entries. No commit, staging, push, tag, branch mutation, downstream modification, or secret use is attributable to this step.
11. Reviewer counted the live source/test inventory independently: 83 production Java files, 24 test Java files, and 115 `@Test` annotations, matching the canonical build count.

## Findings

No blocking findings.

## Non-blocking observations

1. `PublicCoordinatesTest.assertPublicCorePackage` uses `startsWith(CORE_PACKAGE_ROOT)` for representative classes, which is less boundary-precise than an exact-or-`root + "."` check. This is not a blocking issue because the same test class's compiled `.class` scan uses the path root `io/github/dp3510/core/` with a trailing slash and therefore strictly proves the compiled package tree.
2. The mTLS-disabled assertion intentionally checks `null` rather than `Ssl.ClientAuth.NONE`; that is the exact current `SslSetter` behavior because it leaves the client-auth property unset when mTLS is disabled. It verifies the required need-vs-no-requirement contrast without changing production behavior in a test-only step.

## Required changes

None.

## Next review pass

Not required. The step is approved as implemented. The approved publication step for this step's commit remains orchestrator-scheduled per the incremental-commit workflow.
