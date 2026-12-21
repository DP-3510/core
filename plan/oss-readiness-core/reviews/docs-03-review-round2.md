# docs-03 independent review round 2

- step: `docs-03` — Correct strict-main behavior/default documentation
- stage: docs
- review round: 2
- date: 2026-12-10
- reviewer: devin-reviewer (independent)

## Verdict

CHANGES REQUESTED

The four explicit round-1 correction lines were implemented accurately, and the original behavior/default acceptance rows otherwise remain unchanged and valid. Approval is still blocked by two narrow issues: one remaining Vault fallback sentence still calls the custom client necessarily mTLS, and fix round 1 overwrote a hash-inventoried original evidence file even though fix rounds must not overwrite prior evidence.

## Verification of the four round-1 blocking corrections

1. **Optional Spring web artifact — fixed accurately.** `docs/1.5.0/integration/README.md:31-32` now says `spring-boot-starter-webmvc` is optional. This matches the direct optional dependency at `core/pom.xml:64-69`. A targeted scan found no remaining active `spring-boot-starter-web` artifact reference distinct from `webmvc` in public Markdown.
2. **Architecture Vault fallback wording — the reviewed line was fixed, but the same false wording remains elsewhere.** `docs/1.5.0/architecture/README.md:151-155` now correctly says “custom HTTP client, when built.” That wording matches `NetworkSecretsLoader.java:22-45`, which tries whatever object `ModuleManager.getCustomHttpClient()` returns before the default and trust-all clients. However, `docs/1.5.0/components/VaultServerAdapter.md:11` still says “custom mTLS client first”; see blocking finding 1.
3. **File-sequence width — fixed accurately.** `docs/1.5.0/getting-started.md:230` now says the sequence index has at least two digits and is zero-padded below 10. This matches `FileLoggingController.java:284-290`, where indexes below 10 are prefixed with `0` and all other indexes use the full integer string, so `100` is three digits.
4. **Runtime-environment form — fixed accurately.** `docs/1.5.0/components/ModuleBuilderController.md:10` and `:15` now both say runtime-environment form. This matches `ModuleBuilderController.java:35-36` and `:85-86`, where both no-argument result-returning forms delegate to `ModuleManager.getEnvironment()` rather than directly to the system environment.

## Blocking findings

1. **A remaining Vault fallback reference still misclassifies one-way TLS custom clients as mTLS.** `docs/1.5.0/components/VaultServerAdapter.md:11` says `NetworkSecretsLoader` tries the “custom mTLS client” first. The implementation tries the custom HTTP client first whenever it exists (`core/src/main/java/io/github/dp3510/core/loaders/remote/secrets/NetworkSecretsLoader.java:22-45`). That custom client is one-way TLS when `mTLS_ENABLED=false`: key managers are installed only inside the `mTLS_ENABLED` branch (`core/src/main/java/io/github/dp3510/core/builders/clients/CustomHttpClientBuilder.java:61-78`). This is the same false behavior statement as round-1 blocking finding 2, in a current component reference inside the docs-03 touch domain. Correct it to “custom HTTP client” or “custom TLS client”; do not expand into docs-04/docs-05/docs-06.
2. **Fix round 1 violated evidence immutability for `acceptance-matrix.md`.** The original evidence inventory `plan/oss-readiness-core/step-evidence/docs-03/evidence-files-manifest.sha256` expects `acceptance-matrix.md` SHA-256 `4ba26b76d19f31c163a145850962ddab3f119f078a22fac301a2afcaa057a434`; the live file now hashes to `779b1bf34e16f83b41ec7e32b34337ccd1b2d668bf5570bab229aa5e8e1512d3`. The fix-round snapshots prove the overwrite chain: `fix-round-1/before/.../acceptance-matrix.md` has the original hash and `fix-round-1/after/.../acceptance-matrix.md` has the new hash. The mandatory mechanism says fix rounds never overwrite prior evidence (`sections/verification-publication-steps.md:1146`), and round-1 review explicitly repeated that constraint. Restore the original acceptance-matrix byte content and keep fix-round acceptance notes in fix-round evidence/STATUS instead; capture that correction as a new immutable fix round. The rest of the original inventory had zero hash errors, missing files, or unexpected extras when fix-round-1 was treated as separate evidence.

## Regression re-check of original acceptance

- Rows 1/2 remain correct: `README.md:173-182` labels current docs `1.5.0-SNAPSHOT documentation` and truthfully states that no separate 1.4.0 tree exists. Scans found zero `docs/1.4.0/README.md` references.
- Row 3 remains correct inside the intentionally synchronized integration page: current coordinate/package/version are consistent at `docs/1.5.0/integration/README.md:3-4`, `:21-29`, and `:36-57`; no old `DP-3510-frameworks` or `import core.` example remains there.
- Rows 4/5 remain correct: six configuration objects and the exact mutable volatile exceptions are documented in `components/README.md:11`, `components/Configurations.md:3-19`, `usage/configuration.md:9-11`, and `architecture/README.md:114-118`; the six source classes exist and `MainConfigurations.java:9-16` matches.
- Rows 6/7/8 remain correct against `NetworkConfigurationsBuilder.java:25-27`, `:62-68`, and `:83-97`, `VaultConfigurationsBuilder.java:25-27` and `:52-64`, `Environment.java:49-60`, and no-default `Parse.java:14-27` plus default-overload `Parse.java:151-155`.
- Row 9's primary matrix and examples remain correct in `components/HttpClients.md:15-36`, `usage/configuration.md:25-53`, `integration/README.md:137-178`, and `arguments/clients/BUILD_CUSTOM_HTTP_CLIENT.md:15-33`; the separate environment-loader/server-side caveat remains directionally correct. Blocking finding 1 is limited to the remaining Vault fallback sentence.
- Row 10 remains correct: `terminal/README.md:106-118` and `usage/terminal.md:16-21` match `Terminal.java:267-280` and `:126-130` exactly for `$` precedence, active-command routing, empty input, non-command input, and unknown-command wording.
- Rows 11/17 remain correctly deferred: `docs/1.5.0/arguments/file-logging/` is absent; no migration/platform/release files or deep docs-04 guide were created.
- Row 12 remains correct: documented Phase 1/Phase 2 ordering matches `CoreStarter.java:60-144` and `ModuleBuilderController.java:45-68`, including file-logging startup before `BASIC_STARTED` and the conditional early custom-client attempt at `CoreStarter.java:113-128`.
- Rows 13/14 remain correct: canonical root-relative Maven commands are present, neutral `./logs` examples and permission wording are present, and scans found zero `cd core/core`, `/srv/docker-fs`, `/srv/my-application`, `/home/`, or `/Users/` matches in safe public Markdown. A supplementary Markdown/YAML/XML/text scan over `README.md`, `docs`, `docker`, and `.github` also found zero occurrences of those host-private paths.
- Row 15 remains correct within the approved scope: scans found zero market-data/infra-plane/Binance references in architecture, arguments, components, terminal, usage, getting-started, integration `README.md`, or known-issues. Remaining references are confined to the clearly labeled integration ecosystem examples in `interfaces.md`, `lx-layers.md`, and `modules.md`.

## Links, scans, evidence consistency, and git hygiene

- Reviewer link validation over the same 21 changed Markdown files checked 89 relative targets and found 0 missing. Direct whitespace inspection found zero tabs, trailing whitespace, CR bytes, or missing final newlines; `git diff --check` exited 0. The original `static-validation.py` rerun exited 0 with `STATIC_VALIDATION_OK`.
- docs-01/docs-02 preservation was independently byte-compared for `CONTRIBUTING.md`, `STYLE_GUIDE.md`, `SECURITY.md`, `CODE_OF_CONDUCT.md`, `LICENSE`, `NOTICE`, both issue forms, issue config, PR template, CI, and Dependabot: all matched their approved after-evidence.
- Fix-round-1 before/after manifests both validate with exit 0. The four corrected public after snapshots byte-match the current live files. Regenerating `diff -ruN before after` inside `fix-round-1/` byte-matches `fix-round-1-recursive.patch` exactly: SHA-256 `e6c600b5ec2ede5e55df188e298d338291a6b2a3ab5183193d0c6529b5ede6b4`; the patch contains exactly four public-documentation file diffs plus the two operational file diffs. Its 26-entry evidence inventory has zero hash errors, missing files, or unexpected extras.
- Original docs-03 before/after manifests still validate (82 before entries, 83 after entries), and the original after copies for the four corrected public files byte-match the fix-round-1 before copies. The original `step.diff` remains SHA-256 `10e19c2c44b7f5e5a7c4cc12868bf18a01d6bf82298bd8b3396dea694e72fb39`, 729 lines, 36,002 bytes. These positive results do not remove blocking finding 2 because the original top-level evidence inventory now has exactly one live hash mismatch: overwritten `acceptance-matrix.md`.
- No Java source, test source, POM/build input, Docker input, or env-like file has status output. Full Maven verification was not rerun because this re-review concerns docs-only deltas and no build input changed.
- Git boundary at review time: branch `impr`, HEAD remains `c582cb1ffcea7b93abc83d92195cf5f7668a33a5`, `origin/main...HEAD` remains `0 8`, cached diff is empty, no `origin/impr` ref exists, reflog shows no post-`tests-01` commit/branch mutation, and zero object-store files are newer than the docs-03 work window. No commit, staging, push, or implementer self-approval was performed by this reviewer.

## Required changes

1. Correct `docs/1.5.0/components/VaultServerAdapter.md:11` to say custom HTTP client or custom TLS client, not custom mTLS client.
2. Restore the original byte content of `plan/oss-readiness-core/step-evidence/docs-03/acceptance-matrix.md`; keep fix-round acceptance reporting under the relevant immutable fix-round evidence and STATUS rather than overwriting the original inventoried evidence file.
3. Capture those corrections as a new immutable fix round with conforming recursive before/after evidence. Do not overwrite fix-round-1 evidence, do not create docs-04 file-logging argument pages, do not perform the docs-05 package sweep or docs-06 framing, and do not commit or stage anything.

## Next review pass

Required. The step remains implemented but not approved until the two narrow corrections above are made and independently re-reviewed.
