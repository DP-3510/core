# docs-05 independent review

- step: `docs-05` — Sweep active coordinate/package/Spring documentation
- stage: docs
- review round: 1
- date: 2026-12-10
- reviewer: devin-reviewer (independent)

## Verdict

APPROVED

I found no blocking defect. Active Maven/Java/Spring examples use the migrated coordinates and package root, the remaining old-looking tokens are correctly confined to historical/migration warnings or preserved non-package literals, the Docker `.example` instructions match the real template/compose shape, the owned markdown scope is exact, evidence is coherent, and no commit or staging occurred. This review made no implementation edit, commit, staging, or approval on behalf of the implementer.

## Independent acceptance verification

### Coordinate/package inventory and negative-prefix scans — PASS

- I reran `static_validation.py` with exit 0 and `STATIC_VALIDATION_OK`; the final inventory rerun produced exactly 18 rows: 12 historical/migration references, five preserved `core.log` literals, and one non-package prose use, with zero `active-stale` and zero `review-required` rows.
- I independently scanned all 98 public markdown files outside `plan/`, `.git/`, and `core/target/`: zero anchored `import core.`, zero `package core`, zero `@Import(core.`, zero old Spring scan examples, zero active old known-package FQCNs, and zero XML `<groupId>DP-3510-frameworks</groupId>` examples remain.
- Exactly three `DP-3510-frameworks` strings remain: `CHANGELOG.md:69` is historical `1.4.5` compatibility content, while `README.md:84` and `docs/1.5.0/integration/README.md:62` are explicit do-not-mix migration warnings. The remaining `core.*` rows at `README.md:11`, `README.md:23`, `CHANGELOG.md:70`, and `docs/1.5.0/known-issues.md:7` are explicitly historical compatibility statements, not active guidance.
- Preserved literals were not corrupted: all five `core.log` uses remain literal filename examples, `docs/1.5.0/components/Output.md:54` is ordinary prose (`centralized in core.`), and I found zero corrupted forms such as `io.github.dp3510.core.log`, `io.github.dp3510.core.version`, or `io.github.dp3510.core-env`. Environment-variable names, `core-version.properties`, artifactId `core`, and Docker `core-env` names remain intact.
- The negative-prefix control is correct and non-vacuous: `io.github.dp3510.core.main.CoreStarter` produces zero stale matches, while `core.main.CoreStarter` still matches. Blind `\bcore\.` logic was not used.
- The evidence inventory intentionally covers the 93-file migration-inventory scope (root `README.md`, `CHANGELOG.md`, and `docs/1.5.0`). My broader scan found only one additional negative-prefix hit outside that scope, the ordinary product-prose sentence in `CONTRIBUTING.md:3`; it is not an active package reference.

### Rewritten Maven and Java examples — PASS

- Exactly three active Markdown dependency blocks use the exact sequence `<groupId>io.github.dp-3510</groupId>`, `<artifactId>core</artifactId>`, `<version>1.5.0-SNAPSHOT</version>`: `README.md:76-82`, `docs/1.5.0/getting-started.md:27-37`, and `docs/1.5.0/integration/README.md:21-29`. I found no malformed hybrid such as `io.github.dp3510` as a Maven group or `io.github.dp-3510.core` as a package.
- I extracted 27 active migrated core import rows comprising 11 unique types. Every referenced top-level type exists under `core/src/main/java/io/github/dp3510/core/`; `ProcessingResult.LogStatus` is correctly a nested type import rather than a missing top-level class.
- I compiled the full getting-started `Main` example shape with `javac --release 21 -cp core/target/classes`; exit 0.
- I compiled the documented Spring `@Import(SslSetter.class)` application shape against core classes plus Boot `4.2.0`/Spring `7.1.0` jars; exit 0 after supplying the standard `org.springframework.boot.autoconfigure.SpringBootApplication` framework import. The Markdown snippets are excerpts and exactly follow the plan's approved shape.

### Spring integration guidance — PASS

- `docs/1.5.0/README.md:66-88`, `docs/1.5.0/components/SslSetter.md:10-32`, and `docs/1.5.0/integration/README.md:36-60` all prefer compile-safe `@Import(SslSetter.class)` and use exactly `io.github.dp3510.core` in scan alternatives.
- The exact scan is correct because `SslSetter` is a public `@Configuration` in `io.github.dp3510.core.setters` (`core/src/main/java/io/github/dp3510/core/setters/SslSetter.java:1-14`), and it is the only Spring stereotype currently under the core source tree.
- The stale-scan warning is accurate: a string such as `"core"` can compile without registering the migrated class, so the customizer never applies core port/SSL settings. The integration guide correctly presents the read-only downstream `{"infra_plane", "core"}` evidence as a migration warning and states that downstream repositories are not edited.

### Mixed-artifact warning — PASS

`README.md:84-89` and `docs/1.5.0/integration/README.md:62-67` accurately warn that old `DP-3510-frameworks:core` and new `io.github.dp-3510:core` artifacts can coexist because both coordinates and binary package names differ. Since `ModuleManager` state is static process-wide state (`core/src/main/java/io/github/dp3510/core/main/ModuleManager.java:21-24` and following), separate copies can split modules, environment, secrets, terminal ownership, and lifecycle state. The warning is neither overstated nor docs-06 overreach; it is required migration-sweep safety guidance.

### Docker `.example` instructions — PASS

- `docs/1.5.0/integration/docker-java-21.md:30-48` gives exact copy commands for `.env.example`, both `add-env` templates, and all six `core-env/*.env.example` templates. I independently expanded the shell loop without reading env contents: every target is the corresponding real `core-env/*.env` filename.
- `docker/java-21/docker-compose.yml:12-21` references exactly those operator-created core-env files and the optional add-env files. No real runtime `.env`/`*.env` file exists under `docker/java-21`, and `.gitignore:32-34` ignores real `.env`/`*.env` files while leaving `.example` templates trackable.
- The guide correctly warns that real operator files and secrets must never be committed. Safe scans found zero `/home/`, `/srv/docker-fs`, or `/Users/` matches in safe public file types.

### Links, scope, preservation, and docs-06 boundary — PASS

- Reviewer-rerun evidence link checker: exit 0, 92 files, 182 relative targets, zero failures. My broader independent check over all 98 public markdown files found 185/185 relative targets resolving and zero absolute or `file:` links.
- Read-only comparison against the pre-step public inventory reproduced 216/216 paths, zero additions, zero removals, exactly the same 35 changed markdown files, and zero unexpected/build/source/CI/Docker/env-like changes. All 35 files are inside the approved docs-05 touch domain.
- Because the comparison starts from the approved pre-step working tree, prior docs-01/docs-02/docs-03/docs-04 work outside necessary overlap is byte-preserved. `docs/1.5.0/migration.md`, `docs/1.5.0/platform-support.md`, and `RELEASING.md` remain absent; no migration-guide, platform-guide, release-runbook, or other docs-06 framing was added.

### Evidence and git hygiene — PASS

- `before-manifest.sha256` and `after-manifest.sha256` each validate 41/41 files; the evidence hash manifest validates 136/136 entries. Before this review's required `STATUS.md` update, all 41 after copies hash-matched live files; afterward 40/41 still match and the sole expected difference is the review-updated `STATUS.md`. The live public tree hash-matches `after-public-tree.sha256` with zero missing/extra/mismatched files.
- I regenerated the labeled diffs read-only from the before/after copies: the result is byte-identical to `step.diff`, SHA-256 `daf6e50dcf0932e6b464ab33fc3667c7fb0514a62ea28cad58106954738cfc63`, 791 lines across exactly 35 markdown files. The only additional before/after copy difference is the expected operational `STATUS.md` update, intentionally outside `step.diff`.
- Branch is still `impr`; HEAD remains `c582cb1ffcea7b93abc83d92195cf5f7668a33a5` (`Added migration contract tests.`), `origin/main...HEAD` remains `0 8`, no `origin/impr` ref exists, the cached diff is empty, and `git diff --check` exits 0. The newest reflog entry is still the tests-01 commit; no docs-05 commit or staging exists. Both authorized downstream repositories remain unmodified.

## Non-blocking observations

1. The inventory is correct for the current tree, but it is not a perfect reusable future scanner: `static_validation.py` exempts every `core.*` token at its first gate, and `scan_inventory.py` treats any old coordinate in `CHANGELOG.md` as historical by file location. I manually inspected every current `core.*` and `DP-3510-frameworks` row; all are genuinely historical or warning context, so these are latent maintenance caveats rather than false negatives in this result.
2. The Spring snippets omit the standard `SpringBootApplication` import while showing the migration-relevant imports. That matches the approved plan example and normal excerpt style; my compile probe confirms the shape once that standard framework import is present.
3. The Docker copy commands are exact first-setup `cp` commands but are not no-clobber commands. They are safe for the documented create-then-edit flow and do not expose secrets; operators simply should not rerun them blindly after editing real env files.

## Required changes

None.

## Next review pass

Not required. The step is approved as implemented.
