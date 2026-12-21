# docs-03 independent review

- step: `docs-03` — Correct strict-main behavior/default documentation
- stage: docs
- review round: 1
- date: 2026-12-10
- reviewer: devin-reviewer (independent)

## Verdict

CHANGES REQUESTED

The step is well scoped, the fresh source inspection is substantially accurate, rows 1/2/4/5/6/7/8/10/12/13/14/15 are corrected, rows 11/17 are properly deferred, links and hygiene checks pass, docs-01/docs-02 files are preserved, and I found no commit or staging. Approval is nevertheless blocked because several touched current-behavior pages still contain exact false statements. These are narrow corrections in already touched docs, not a request to expand into docs-04/docs-05/docs-06.

## Blocking findings

1. **Row 3 is not fully corrected: the integration page still names the wrong optional Spring artifact.** `docs/1.5.0/integration/README.md:31-32` says `spring-boot-starter-web` is optional in core, but the current build declares `spring-boot-starter-webmvc` as optional at `core/pom.xml:66-68`. Because the implementer intentionally synchronized this page to the current `io.github.dp-3510:core:1.5.0-SNAPSHOT` identity at `integration/README.md:3-4` and `:21-29`, leaving the old artifact name makes the page internally false. Correct the artifact name or remove the artifact-specific claim. This does not require migration/release framing or a broader dependency sweep.
2. **The Vault fallback order still misclassifies the custom client as necessarily mTLS.** `docs/1.5.0/architecture/README.md:151-155` says Vault first tries a “custom mTLS client, when built.” The implementation tries whatever custom HTTP client is present first at `core/src/main/java/io/github/dp3510/core/loaders/remote/secrets/NetworkSecretsLoader.java:22-45`; `CustomHttpClientBuilder` installs key managers only when `mTLS_ENABLED` is true and otherwise creates a one-way TLS client (`core/src/main/java/io/github/dp3510/core/builders/clients/CustomHttpClientBuilder.java:61-78`). Thus a one-way TLS custom client is also the first Vault candidate when built. The corrected matrix in `docs/1.5.0/components/HttpClients.md:15-36` is accurate, but this remaining architecture sentence contradicts it. Use “custom TLS client”/“custom HTTP client” wording.
3. **A touched file-logging summary states the sequence index too narrowly.** `docs/1.5.0/getting-started.md:230` says graceful shutdown uses “a two-digit sequence index.” Current `FileLoggingController.formatRunIndex` zero-pads only indexes below 10 and otherwise emits the integer, so `100` is three digits (`core/src/main/java/io/github/dp3510/core/tools/debugging/FileLoggingController.java:284-290`). The more precise existing text in `docs/1.5.0/components/FileLogging.md:60-64` correctly says at least two digits, `01` through `99`, then `100`. Correct the getting-started wording accordingly. This is only removal of a false narrow claim, not the deferred docs-04 deep file-logging guide.
4. **The edited builder-controller table still contradicts itself about the environment source.** `docs/1.5.0/components/ModuleBuilderController.md:10` now correctly says the basic `...WithResult()` form uses the runtime environment, but line 15 still says `buildAdditionalConfigModulesWithResult()` is the “system-environment form.” Both methods actually delegate to `ModuleManager.getEnvironment()` (`core/src/main/java/io/github/dp3510/core/builders/ModuleBuilderController.java:35-36` and `:85-86`), which may be an injected immutable runtime environment rather than the system environment. Correct line 15 in the same narrow table already edited by this step.

## Independently verified correct behavior/default synchronization

- Rows 1/2: `README.md:173` labels the current tree `1.5.0-SNAPSHOT documentation`; `README.md:180-182` truthfully states that no separate 1.4.0 tree is present. `docs/1.4.0` is absent, and reviewer scans found zero `docs/1.4.0/README.md` references.
- Rows 4/5: `docs/1.5.0/components/README.md:11`, `components/Configurations.md:3-10`, `architecture/README.md:114-118`, and `usage/configuration.md:11` now say six configuration objects and name only `MainConfigurations.CORE_AUTO_START` plus `IS_APP_ACTIVE` as mutable volatile exceptions. This matches the six files under `core/src/main/java/io/github/dp3510/core/configs/` and `MainConfigurations.java:9-16`; the other configuration fields inspected are final.
- Row 6: `SSL_CONTEXT_NAME` is documented as default `TLS` and not required merely because SSL is enabled (`arguments/network/SSL_CONTEXT_NAME.md:15-27`). This matches `NetworkConfigurationsBuilder.java:25-27` and `:62-68`, plus custom-client use at `CustomHttpClientBuilder.java:77`.
- Row 7: both store types are documented as `PKCS12` only when SSL configuration is parsed (`KEY_STORE_TYPE.md:20-23`, `TRUST_STORE_TYPE.md:20-23`). This matches `NetworkConfigurationsBuilder.java:83-97`; disabled SSL keeps `not-set` store fields.
- Row 8: `VAULT_HOST` is documented as having no independent host default, stored as `not-set` when Vault is disabled, and required non-empty when enabled (`arguments/vault/VAULT_HOST.md:15-26`). This matches `VaultConfigurationsBuilder.java:25-27` and `:52-64` plus no-default `Parse.toString` behavior at `Parse.java:14-27`.
- Row 9 matrix: the primary matrix in `components/HttpClients.md:15-36` and summaries in `usage/configuration.md:25-53` correctly state SSL + truststore/password for one-way TLS and the additional keystore/password requirement only for mTLS. That matches `CustomHttpClientBuilder.java:35-45` and `:53-78`. The separate environment-loader/server-side caveat is also directionally correct (`NetworkSecretsEnvLoader.java:35-62`, `SslSetter.java:27-55`). Blocking finding 2 concerns only the remaining contradictory Vault fallback sentence.
- Row 10: `terminal/README.md:106-118` and `usage/terminal.md:16-21` exactly match `Terminal.java:267-280` for `$` precedence, active-command routing, `Input is empty.`, and `Input must start with [$] to invoke a terminal command.`; unknown-command wording matches `Terminal.java:126-130`.
- Row 12 boot order: the documented Phase 1/Phase 2 order in `architecture/README.md:52-79` matches current source: environment storage, debugging/file-logging/main configuration build, basic tools, file-logging controller startup, controller storage, `BASIC_STARTED`, then the conditional full phase (`CoreStarter.java:60-144`; basic builder order at `ModuleBuilderController.java:45-68`). The documented early custom-client attempt also matches `CoreStarter.java:113-128`.
- Rows 13/14: reviewer scans found zero `cd core/core`, `/srv/docker-fs`, `/srv/my-application`, `/home/`, or `/Users/` matches in public Markdown. Canonical root-relative commands appear at `getting-started.md:41-46` and `integration/README.md:15-19`; neutral `./logs` plus permission wording appears at `getting-started.md:204-216` and `components/FileLogging.md:8-24`.
- Row 15 core usage surface: `components/Output.md:45`, `terminal/README.md:201-205`, `integration/README.md:196-202`, and `arguments/main/APP_NAME.md:31-35` use neutral example names. Reviewer scans found no market-data/infra-plane/Binance references in architecture, arguments, components, terminal, usage, getting-started, integration `README.md`, or known-issues.
- Rows 11/17 deferral: `docs/1.5.0/arguments/file-logging/` is absent, no ten file-logging argument pages were created, no migration/platform/release files were created, and no deep rebuild guide was added. The still-overbroad “one file per variable” index claim is therefore known deferred row-11 debt, not a docs-03 regression.

## Assessment of the implementer's two judgment calls

1. **Limited row-3 coordinate/package synchronization in `integration/README.md` was justified.** Simply changing “1.4.5” to “1.5.0-SNAPSHOT” while retaining the old artifact and `core.*` compatibility claim would have produced false current integration instructions. The diff confines coordinate/package corrections to that integration page; there is no repository-wide docs-05 sweep. This judgment call is accepted, but it also makes blocking finding 1 in-scope: the synchronized current page cannot retain a wrong optional artifact name.
2. **Leaving market-data/Binance examples in `integration/interfaces.md`, `integration/lx-layers.md`, and `integration/modules.md` was justified within row 15.** Those references are explicitly framed as upper-layer/market-data-collector examples (`interfaces.md:3-4` and `:151-153`, `lx-layers.md:41-42`, `modules.md:29-31`) rather than core usage requirements. Row 15 permits clearly labeled ecosystem/downstream-expectation documentation. The implementer did neutralize the core behavior/usage surface, so this was not scope evasion.

## Links, evidence consistency, and git hygiene

- Reviewer independently checked all 89 relative Markdown link targets in the 21 touched files: zero missing targets. Direct whitespace inspection found zero tabs, trailing whitespace, CR bytes, or missing final newlines in those files; `git diff --check` exits 0.
- Evidence validation: all 82 before-manifest entries and all 83 after-manifest entries exist and hash-match. All 82 before docs/root files byte-match immutable `HEAD`; all 83 after files byte-match the pre-review live files. The evidence hash inventory has 200 entries excluding only the self-referential inventory manifest, with zero missing/extra/mismatched files.
- The stored `step.diff` byte-matches the current `git diff --binary -- README.md docs/1.5.0` output exactly: SHA-256 `10e19c2c44b7f5e5a7c4cc12868bf18a01d6bf82298bd8b3396dea694e72fb39`, 729 lines, 36,002 bytes.
- docs-01/docs-02 preservation was independently hash-checked against their approved after-evidence: `CONTRIBUTING.md`, `STYLE_GUIDE.md`, `SECURITY.md`, `CODE_OF_CONDUCT.md`, both issue forms, issue config, PR template, CI, Dependabot, `LICENSE`, and `NOTICE` all byte-match.
- Git boundary at review time: branch `impr`, HEAD remains `c582cb1ffcea7b93abc83d92195cf5f7668a33a5`, `origin/main...HEAD` remains `0 8`, cached diff is empty, no `origin/impr` ref exists, reflog has no post-`tests-01` commit/branch mutation, zero object-store files are newer than the documented docs-03 start, and source/POM/Docker status is empty. The implementer left the row `not-reviewed`; there was no implementer self-approval.
- No Maven rerun was needed for this docs-only step: no Java source, test source, POM/build input, Docker input, CI file, or env-like file was edited by docs-03.

## Non-blocking observations

1. `step.diff` is a live public-path `git diff --binary -- README.md docs/1.5.0`, not the recursive before/after no-index diff described by the mandatory step-evidence mechanism. The before tree also lacks a `root/STATUS.md` counterpart because the pre-step STATUS was stored as top-level `before-STATUS.md`. The deviation is transparent in `commands.log`, and the complete before/after copies plus manifests made independent verification possible, so I do not treat it as a blocking evidence failure here. Any fix round must preserve the original evidence immutably and should capture conforming recursive before/after evidence for its own changes.
2. Some broad pre-migration coordinate/package statements remain outside the corrected integration page, especially in `getting-started.md`, `docs/1.5.0/README.md`, and architecture/component package labels. They are not counted as docs-03 failures because docs-05/docs-06 explicitly own that sweep/framing; they must not be forgotten later.
3. `architecture/README.md:65` still uses the broad shorthand “Missing variables use safe defaults.” Nearby corrected pages correctly qualify feature-specific required values, so this is not a blocking row failure, but docs-04/docs-06 should avoid reading it as universal for enabled features.

## Required changes

1. Correct the stale optional Spring artifact name or remove that artifact-specific claim in `docs/1.5.0/integration/README.md:31-32`.
2. Correct the Vault fallback phrase in `docs/1.5.0/architecture/README.md:151-155` so it covers both one-way TLS and mTLS custom clients.
3. Correct the sequence-index wording in `docs/1.5.0/getting-started.md:230` to the exact at-least-two-digit behavior.
4. Correct `docs/1.5.0/components/ModuleBuilderController.md:15` to say runtime environment rather than system environment.
5. Capture any correction as an immutable fix round with fresh evidence and independent re-review. Do not overwrite the existing evidence, do not create docs-04 file-logging argument pages, do not perform the docs-05 package sweep or docs-06 framing, and do not commit or stage anything.

## Next review pass

Required. The step remains implemented but not approved until the four narrow documentation corrections are made and independently re-reviewed.
