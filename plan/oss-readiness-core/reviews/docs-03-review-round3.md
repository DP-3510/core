# docs-03 independent review round 3

- step: `docs-03` — Correct strict-main behavior/default documentation
- stage: docs
- review round: 3
- date: 2026-12-10
- reviewer: devin-reviewer (independent)

## Verdict

APPROVED

Both round-2 blocking items are fixed exactly, the restored original evidence inventory validates completely, and I found no regression in the docs-03 behavior/default acceptance rows, link/scan hygiene, docs-01/docs-02 preservation, evidence consistency, or git boundary. No implementation edit, commit, staging, push, or self-approval was performed by this reviewer.

## Round-2 blocking-fix verification

| Round-2 blocker | Result |
| --- | --- |
| Vault fallback wording misclassified the first custom client as necessarily mTLS | PASS — `docs/1.5.0/components/VaultServerAdapter.md:11-14` now says `NetworkSecretsLoader` tries “any built custom HTTP client first,” then the default secure client, with trust-all only as the final explicit fallback. This matches `core/src/main/java/io/github/dp3510/core/loaders/remote/secrets/NetworkSecretsLoader.java:22-45`, which inserts whatever `ModuleManager.getCustomHttpClient()` returns before the other clients. It also matches `core/src/main/java/io/github/dp3510/core/builders/clients/CustomHttpClientBuilder.java:61-78`, where key managers are installed only inside the `mTLS_ENABLED` branch. A fresh scan of `README.md` and `docs/1.5.0` found zero `custom mTLS client` / `tries the custom mTLS client` remnants. |
| Original `acceptance-matrix.md` evidence had been overwritten | PASS — live `plan/oss-readiness-core/step-evidence/docs-03/acceptance-matrix.md` is byte-identical to the fix-round-1 before snapshot and has exactly the required SHA-256 `4ba26b76d19f31c163a145850962ddab3f119f078a22fac301a2afcaa057a434` (45 lines, 8,126 bytes). The overwritten fix-round-1 note is no longer present in that original evidence file. |
| Original evidence inventory must validate | PASS — `sha256sum --check evidence-files-manifest.sha256` in the original docs-03 evidence directory validated 200/200 entries with zero failures and zero missing files. Comparing the original tree while excluding the separate fix-round directories shows exactly one expected inventory omission: the self-referential `evidence-files-manifest.sha256` itself; there are no other extras or missing entries. |

## Fix-round-2 evidence consistency

- `fix-round-2/fix-round-2-recursive.patch` contains exactly the two expected file diffs: the one-line `VaultServerAdapter.md` correction and restoration of the original acceptance matrix by removing the improperly appended fix-round-1 note. Regenerating `diff -ruN before after` inside `fix-round-2/` byte-matches the stored patch exactly: SHA-256 `e1023386c81818937f1744fefc3699b80ef101346b8361323ff3c36c7babbdbe`, 32 lines, 3,565 bytes.
- `fix-round-2/after/docs/1.5.0/components/VaultServerAdapter.md` byte-matches the live file at SHA-256 `d042b82ecffa82620076663246b4354cc4151df719ca32f7e5cc54afe974dfba`; `fix-round-2/after/.../acceptance-matrix.md` byte-matches the live restored matrix at the required original hash.
- The evidence chain is coherent: original after copies for the four round-1 public files byte-match fix-round-1 before copies; fix-round-1 after copies for those files byte-match the current live files; the overwritten fix-round-1 after matrix byte-matches the fix-round-2 before matrix; and the fix-round-1 before matrix byte-matches the restored live matrix.
- Fresh manifest validation passed with zero bad lines: original before 82/82, original after 83/83, original inventory 200/200, fix-round-1 before 6/6, fix-round-1 after 6/6, fix-round-1 inventory 26/26, fix-round-2 before 2/2, fix-round-2 after 2/2, and fix-round-2 inventory 17/17.

## Regression re-check of behavior/default acceptance rows

| Inventory rows | Result |
| --- | --- |
| 1/2 — broken 1.4.0 link and wrong current-docs label | PASS — `README.md:173` labels the tree `1.5.0-SNAPSHOT documentation`; `README.md:180-182` truthfully states that no separate 1.4.0 tree is present. `docs/1.4.0` is absent, and fresh safe-file scans found zero `docs/1.4.0/README.md` references. |
| 3 — integration page version/identity consistency | PASS — `docs/1.5.0/integration/README.md:3-4`, `:21-29`, and `:36-57` consistently use `1.5.0-SNAPSHOT`, `io.github.dp-3510:core`, and `io.github.dp3510.core`; the page has zero `1.4.5`, old-group, or old-import examples. `:31-32` correctly names optional `spring-boot-starter-webmvc`, matching `core/pom.xml:64-69`. The coordinate/package correction remains confined to this row-required page. |
| 4/5 — six configurations and exact mutability wording | PASS — `components/README.md:11`, `components/Configurations.md:3-19`, `usage/configuration.md:9-21`, and `architecture/README.md:112-118` say six configuration objects and name only `MainConfigurations.CORE_AUTO_START` plus `MainConfigurations.IS_APP_ACTIVE` as mutable volatile exceptions. The source directory contains exactly six `*Configurations.java` classes, and `MainConfigurations.java:9-16` matches; a fresh volatile scan found only those two fields. |
| 6/7/8 — SSL context, store-type, and Vault-host defaults | PASS — `arguments/network/SSL_CONTEXT_NAME.md:15-27` documents default `TLS`; `KEY_STORE_TYPE.md:20-23` and `TRUST_STORE_TYPE.md:20-23` document `PKCS12` when SSL configuration is parsed; `arguments/vault/VAULT_HOST.md:15-26` documents no independent host default, `not-set` when disabled, and explicit non-empty host required when enabled. These match `NetworkConfigurationsBuilder.java:25-27`, `:62-68`, and `:83-97`, `VaultConfigurationsBuilder.java:25-27` and `:52-64`, and no-default/default `Parse` behavior. |
| 9 — custom HTTP client one-way TLS versus mTLS matrix | PASS — `components/HttpClients.md:15-36`, `usage/configuration.md:25-53`, `integration/README.md:137-178`, and `arguments/clients/BUILD_CUSTOM_HTTP_CLIENT.md:15-33` correctly require SSL plus truststore material for every custom client and keystore material only for mTLS. This matches `CustomHttpClientBuilder.java:35-45` and `:53-78`; the separate environment-secret/server-side two-store caveat is consistent with `NetworkSecretsEnvLoader.java:35-62` and `SslSetter.java:27-55`. |
| 10 — exact terminal messages and `$` routing | PASS — `terminal/README.md:106-118` and `usage/terminal.md:14-22` exactly match `Terminal.java:267-280` for `$` precedence, active-command routing, `Input is empty.`, and `Input must start with [$] to invoke a terminal command.`; unknown-command wording matches `Terminal.java:126-130`. The stale combined unknown-input sentence scan count is zero. |
| 11/17 — file-logging argument pages and deep rebuild guide | PASS as deferred — `docs/1.5.0/arguments/file-logging/` remains absent, no ten file-logging argument pages were created, and no docs-04 deep rebuild guide was added. Existing small file-logging corrections remain narrow; detailed semantics remain docs-04 debt. |
| 12 — file-logging boot order | PASS — `architecture/README.md:50-79`, `components/ModuleBuilderController.md:6-19`, and `components/CoreStarter.md:39-49` match `CoreStarter.java:60-144` and `ModuleBuilderController.java:45-68`: environment storage, debugging/file-logging/main configuration build, basic tools, file-logging controller startup, controller storage, `BASIC_STARTED`, then conditional Phase 2 including the early custom-client attempt before remote Vault loading. |
| 13/14 — canonical build instructions and neutral paths | PASS — `getting-started.md:39-46` and `integration/README.md:15-19` use root-relative `mvn -B -ntp -f core/pom.xml clean install`; fresh scans of 94 public Markdown/YAML/XML/text files found zero `cd core/core`. `getting-started.md:204-230` and `components/FileLogging.md:8-24` use neutral `./logs` with permission wording; scans found zero `/srv/docker-fs`, `/srv/my-application`, `/home/`, or `/Users/` matches. |
| 15 — neutral core usage examples | PASS — core behavior/usage scans over architecture, arguments, components, terminal, usage, getting-started, integration `README.md`, and known-issues found zero market-data/infra-plane/Binance references. Remaining references are confined to explicitly labeled ecosystem examples in `integration/interfaces.md`, `integration/lx-layers.md`, and `integration/modules.md`, which row 15 permits. |
| 16 — broad pre-migration framing | PASS as deferred — no migration/release/platform framing files were created; broad coordinate/package/reframing work remains reserved for docs-05/docs-06 as previously accepted. |

## Links, scans, and document hygiene

- Reviewer link validation over the 22 currently changed Markdown files checked 89 relative Markdown targets and found zero missing targets. `VaultServerAdapter.md` adds no new link target, so the count remains 89.
- The original `static-validation.py` rerun exited 0 with `STATIC_VALIDATION_OK` and `STATIC_VALIDATION_CHANGED_MARKDOWN_FILES=22`.
- Direct whitespace inspection of the 22 changed Markdown files found zero tabs, trailing whitespace, CR bytes, or missing final newlines. `git diff --check -- README.md docs/1.5.0` and full `git diff --check` both exited 0.
- Fresh stale-state scans found zero occurrences of the old terminal sentence, old `SSL_CONTEXT_NAME=not-set` table row, old `JKS` table rows, old `VAULT_HOST=localhost` table row, or distinct non-`webmvc` `spring-boot-starter-web` artifact reference.
- Added secret-key lines were inspected: they are key names or ellipsis placeholders; no unsafe non-placeholder secret assignment was found.

## docs-01/docs-02 preservation

PASS — twelve live/evidence pairs byte-match exactly: docs-01 `CONTRIBUTING.md` and `STYLE_GUIDE.md`, plus docs-02 `SECURITY.md`, `CODE_OF_CONDUCT.md`, `LICENSE`, `NOTICE`, both issue forms, issue config, PR template, CI workflow, and Dependabot configuration. The independent comparison produced `DOCS01_DOCS02_PUBLIC_FILES_PRESERVED_OK` with zero mismatches.

## Git and build-input boundary

- Branch remains `impr`; HEAD remains `c582cb1ffcea7b93abc83d92195cf5f7668a33a5` (`Added migration contract tests.`); `origin/main...HEAD` remains `0 8`; cached diff contains zero files; no `origin/impr` ref exists.
- HEAD/branch reflogs show no post-`tests-01` commit or branch mutation. Zero object-store files are newer than the documented docs-03 work-window probe.
- `core/src`, `core/pom.xml`, `docker`, and env-template paths have zero status lines. The modified `.github/workflows/ci.yml` is the already approved and byte-preserved docs-02 file, not a hidden docs-03 build-input change.
- No Maven rerun was needed for this docs-only re-review: docs-03 and both fix rounds changed no Java source, test source, POM/build input, Docker input, CI file, or env-like file.

## Findings

No blocking findings.

## Non-blocking observations

1. Broad pre-migration package/coordinate and `1.4.5` compatibility statements remain outside the corrected integration page, especially in root/README/getting-started/architecture package framing. They are explicitly reserved for docs-05/docs-06 and are not a docs-03 regression.
2. `docs/1.5.0/arguments/README.md:3-4` still claims every variable has its own file although the ten file-logging variables remain table-only. That is the known deferred row-11 docs-04 debt, not a new inconsistency introduced by these fixes.

## Required changes

None.

## Next review pass

Not required. The step is approved as implemented.
