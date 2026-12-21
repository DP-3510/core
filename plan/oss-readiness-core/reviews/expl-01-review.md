# expl-01 independent review

- step: `expl-01` — Create environment and Vault ecosystem examples
- stage: expl
- review round: 1
- date: 2026-12-10
- reviewer: devin-reviewer (independent)

## Verdict

APPROVED

All six required artifacts exist, match the approved environment/Vault content requirements, use placeholders or safe documented defaults, and pass fresh reviewer-rerun validation. The Vault JSON matches the exact `/data/data` response shape consumed by `VaultServerAdapter`. Secret/path scans are clean, trust-all is documented as an insecure explicit opt-in fallback, and the implementation stayed inside the approved artifact/evidence domain.

The `expl-01`/`expl-02` same-worktree overlap is real and remains a blocking process issue for `expl-02`, but it does not block these `expl-01` artifacts: the target artifact evidence is separately preserved, exact file-level write domains are disjoint, and the overlap did not alter or obscure the six-artifact proof. The operational `STATUS.md` portion of the evidence is entangled and is not treated as step-specific proof by this review.

This review made no implementation artifact edit, commit, staging, push, or publication.

## Evidence inspected

### Approved requirements and repository conventions

- `plan/oss-readiness-core/PLAN.md` step `expl-01`: exact touches, outputs, and acceptance criteria.
- `plan/oss-readiness-core/sections/docs-hygiene-style.md` `## 7. EXPL stage plan for a library`: required artifact layout and per-file content.
- `plan/oss-readiness-core/sections/verification-publication-steps.md` `### 4.1 Mandatory step-evidence mechanism with incremental local commits`, especially the env-like evidence exception, and the serialized-worktree rule around lines 1179-1191.
- `plan/oss-readiness-core/STATUS.md` step rows, deviation log, verification evidence log, and prior `expl-02` verdict.
- Repository `README.md`, `STYLE_GUIDE.md`, and `core/pom.xml`; no repository `AGENTS.md` exists.

### Live artifacts inspected

- `expl/environment/basic-bootstrap.env.example` — 33 lines; Phase-1-only bootstrap, safe debugging defaults, file logging disabled.
- `expl/environment/plain-http.env.example` — 66 lines; full bootstrap, plain HTTP port `8080`, SSL/Vault disabled, default secure client enabled, custom/trust-all disabled.
- `expl/environment/file-logging.env.example` — 52 lines; neutral `./logs`, all three file-logging modes explained, exact `<run>`/date-index/platform note.
- `expl/environment/vault-mtls.env.example` — 86 lines; SSL/mTLS/Vault enabled, reserved `.invalid` host, placeholder certificate paths and Vault token, trust-all disabled.
- `expl/vault/network-secret.example.json` — exact outer `data` plus inner `data`/`metadata` KV-v2 response shape with placeholder password values.
- `expl/vault/vault-expectations.md` — optional Vault use, protocol/port/host expectations, `X-Vault-Token`, `/data/data`, client order, trust-all risk, coordinate removal, and placeholder-only rule.

### Source facts independently cross-checked

- `core/src/main/java/io/github/dp3510/core/tools/adapters/VaultServerAdapter.java:65-85` constructs `<VAULT_ADDR>/v1/<path>`, sends `X-Vault-Token`, requires HTTP 200, and reads exactly `/data/data`.
- `core/src/main/java/io/github/dp3510/core/loaders/remote/secrets/NetworkSecretsLoader.java:30-58` orders available clients custom, default, then trust-all and emits a `SECURITY` result for trust-all use; `:93-100` reads/stores exactly `KEY_STORE_PWD` and `TRUST_STORE_PWD`; `:115-124` skips when SSL/Vault is disabled and requires Vault coordinates; `:139-140` removes the Vault coordinate secrets after successful loading.
- `core/src/main/java/io/github/dp3510/core/main/CoreStarter.java:113-136` confirms early custom-client construction only when sufficient store secrets already exist, then remote loading, then final client construction.
- `core/src/main/java/io/github/dp3510/core/builders/env/configurations/VaultConfigurationsBuilder.java:25-68` confirms protocol `https`, port `8200`, `http`/`https` support, and explicit host parsing when Vault is enabled.
- `core/src/main/java/io/github/dp3510/core/builders/env/configurations/NetworkConfigurationsBuilder.java:25-99` confirms port/TLS/store/alias parsing behavior.
- `core/src/main/java/io/github/dp3510/core/builders/env/configurations/ClientsConfigurationsBuilder.java:25-82` confirms the documented client timeout/TLS/build-flag defaults.
- `core/src/main/java/io/github/dp3510/core/builders/env/configurations/FileLoggingConfigurationsBuilder.java:60-70` confirms file-logging defaults.
- `docs/1.5.0/platform-support.md:65-89` and `docs/1.5.0/arguments/file-logging/FILE_LOGGING_MODE.md:26-35` confirm the exact file-logging platform and mode statements used in the example.

### Step evidence inspected

- `plan/oss-readiness-core/step-evidence/expl-01/paths.txt`
- `pre-start-verification.txt`
- `before-manifest.txt`, `after-manifest.txt`, `before-absent-paths.txt`
- `after-live-artifacts.sha256`, `after-evidence-artifacts.sha256`, `env-like-artifact-metadata.txt`
- `acceptance-matrix.md`, `source-inspection.md`, `commands.log`
- `exact_content_validation.py` plus final and closeout logs
- `key_only_safety_audit.py`, `closeout_key_only_audit_with_lengths.py` plus final and closeout logs
- `safe_scan.py`, `link_check.py` plus final and closeout logs
- `evidence-redaction-and-correction-note.md`, `env-like-step-diff-scan.txt`, `env-like-evidence-copy-scan.txt`
- `scope-git-verification.txt`, `closeout-scope-git-verification.txt`, `closeout-live-artifact-hash-check.txt`, `closeout-nontarget-hash-check.txt`
- `nontarget-change-report.txt`, before/after non-target hash inventories
- `step.diff`, `step-diff-summary.txt`, `step-diff.stderr.txt`
- `evidence-files.txt`, `evidence-files-manifest.txt`, `evidence_consistency.py`, implementer-recorded `evidence-consistency.txt`

## Reviewer-produced verification

| Verification | Result |
| --- | --- |
| Rerun `python3 plan/oss-readiness-core/step-evidence/expl-01/exact_content_validation.py` | PASS — exit 0; `EXACT_FILE_SET_COUNT=6`, assignment counts `20/38/20/46`, `EXACT_FILE_SET_OK`, `ENV_ASSIGNMENT_SHAPE_OK`, `KV2_DATA_DATA_SHAPE_OK`, `VAULT_EXPECTATIONS_CONTENT_OK`, `EXACT_CONTENT_VALIDATION_OK`. |
| Rerun `key_only_safety_audit.py` | PASS — exit 0; 124/124 assignments `placeholder-or-safe-default`, one sensitive placeholder token, one deliberate secret-coordinate path, zero review-required and zero malformed rows. |
| Rerun `closeout_key_only_audit_with_lengths.py` | PASS — exit 0; same 124/124 key-only classification with value lengths only, zero review-required/malformed rows. |
| Rerun `safe_scan.py` | PASS — exit 0; zero host-path, broad-local-path, secret-shape, real-host-shape, absolute-env-path, non-placeholder-sensitive-assignment, and whitespace matches. |
| Rerun `link_check.py` | PASS — exit 0; 12/12 Markdown link targets resolved. |
| Compare fresh validator output with closeout logs | PASS — fresh output is byte-identical to `closeout-exact-content-validation.log`, `closeout-key-only-safety-audit.log`, `closeout-key-only-audit-with-lengths.log`, `closeout-safe-scan.log`, and `closeout-link-check.log`. |
| Independent exact target inventory and hash comparison | PASS — exactly six files exist under `expl/environment` and `expl/vault`; no extras. Live hashes match `after-live-artifacts.sha256`: env examples `afce97fa...`, `90d87b24...`, `bfa26546...`, `cf74666b...`; Vault JSON `0700d491...`; expectations `69d7a1bb...`. |
| Independent secret/path scan | PASS — zero `/home/`, `/srv/docker-fs`, `/Users/`, private-key-marker, Vault-token-shape, IP-address, localhost, Windows-absolute-path, absolute env-assignment path, and non-placeholder sensitive-assignment matches. |
| Independent JSON parse/shape check | PASS — top-level keys exactly `data`; outer keys exactly `data`/`metadata`; `/data/data` keys exactly `KEY_STORE_PWD`/`TRUST_STORE_PWD`; both values are non-empty placeholder strings. |
| Evidence manifest validation | PASS — 77/77 rows in `evidence-files-manifest.txt` exist with matching SHA-256; row set matches `evidence-files.txt`; no self-inventory entries. |
| Reproduce `step.diff` | PASS — `diff -ruN before after` exits 1 as expected, stderr is empty, output is byte-identical to `step.diff` SHA-256 `0301c2851a9b0fc401ccdf0d5e01774564e7e61cb9eeb2c8e86b6df462f859fb`. |
| Independent env-like evidence scan | PASS — zero env-artifact diff headers, zero raw env assignment lines in `step.diff`, zero private-key/Vault-token shapes, and zero `.env`/`.env.example` evidence-file copies. |
| Git boundary | PASS — branch `impr`; HEAD remains `9a065f10e0924ea13d75ef4ffbc3db409529f2ca` (`Synchronized open-source documentation.`); `origin/main...HEAD` is `0 11`; cached and tracked diffs are empty; `git diff --check` exits 0; `origin/impr` is absent; recent reflog shows no expl-01 commit. |
| Implementer-recorded evidence consistency | PASS as implementer evidence — `evidence-consistency.txt` ends `EVIDENCE_CONSISTENCY_OK`. A reviewer rerun after the mandatory review-start `STATUS.md` update exits 1 only because the frozen `after` STATUS copy no longer equals live STATUS; the live difference at that point was exactly the reviewer-added `reviewing` row/log entry. This is a review-time expected mismatch, not an implementation defect. |

## Acceptance mapping

| Acceptance criterion | Result |
| --- | --- |
| Exact six outputs exist | PASS — reviewer inventory found exactly `basic-bootstrap.env.example`, `plain-http.env.example`, `file-logging.env.example`, `vault-mtls.env.example`, `network-secret.example.json`, and `vault-expectations.md`; no extra files or nested files exist in the two target directories. |
| Every value is a placeholder or safe documented default | PASS — manual artifact inspection plus independent key-only audits: 124/124 env assignments are placeholder-or-safe; Vault JSON password values are explicit placeholders; metadata date/version are harmless example values. |
| `network-secret.example.json` matches `/data/data` KV-v2 shape | PASS — byte-exact approved shape and independent parse check; source inspection confirms `VaultServerAdapter` reads `.at("/data/data")`. |
| Safe scans show no `/home/`, `/srv/docker-fs`, or `/Users/` path | PASS — both implementer scanner rerun and reviewer-independent scan found zero matches. |
| Trust-all fallback is insecure and opt-in only | PASS — `vault-expectations.md` states this explicitly, explains hostname-verification/certificate risk and production prohibition; both env examples keep `BUILD_TRUST_EVERY_ONE_HTTP_CLIENT=false` and include opt-in warnings. |
| No real host, token, password, private key, or local path appears | PASS — only reserved `vault.example.invalid`, `REPLACE_ME` placeholders, non-secret example names, relative `./logs`, and angle-bracket certificate-path placeholders appear; scans found no real-host/secret/local-path shapes. |
| Step stayed within `expl/environment`, `expl/vault`, and local step evidence | PASS for implementation artifacts — tracked/cached diffs are empty, `expl/README.md` is absent, the only target untracked files are the exact six artifacts, and protected source/POM/docs/docker surfaces have no tracked changes. `STATUS.md` was maintained as required operational evidence. |

## Evidence-boundary and env-like evidence assessment

The env-like evidence handling is consistent with the plan's strict exception. No `.env` or `*.env.example` content copies remain in `before/` or `after/`, and `step.diff` contains no environment-artifact diff headers or raw environment assignment lines. Evidence instead consists of exact path inventories, byte/hash metadata, key-only classifications, value lengths, redaction notes, validator output that does not print values, and reviewer inspection of the final live files. The exact-content validator necessarily contains plan-specified expected placeholder literals in its validation code, but it does not copy operator env files or print env values; this does not violate the protective purpose of the exception.

The overlap facts are also explicit. `before-preexisting-nontarget-expl.sha256` and `after-preexisting-nontarget-expl.sha256` prove that two expl-02-owned files changed during the expl-01 window; `nontarget-change-report.txt` classifies them as outside expl-01 writes without asserting causation. `step.diff` contains 26 `expl-02` mentions in the operational STATUS narrative, so that STATUS delta is not a clean serialized step delta. However, the actual diff headers are limited to the two ordinary public Vault artifacts and STATUS; there are no non-target artifact diffs and no env-like diffs. The exact six target paths were absent before the step, their hashes are stable from the initial after-record through this review, and the target write set is disjoint from the expl-02 files. On that evidence, the overlap did not contaminate the artifact-specific proof and does not trigger rejection of these correct expl-01 outputs under the review assignment's special boundary instruction.

## Findings

No blocking findings.

## Non-blocking observations

1. The same-worktree overlap and the resulting STATUS entanglement are real process deviations already blocking `expl-02`. They are not hidden here; they simply do not invalidate the independently preserved expl-01 artifact evidence.
2. `commands.log` is closeout-oriented and does not reconstruct the original artifact-write operations as richly as the expl-02 command log does. This is a residual evidence-quality limitation, but the absent-before/present-after path evidence, immutable hashes, exact validators, disjoint write domains, and live artifact inspection are sufficient for this step's acceptance.
3. `live-after-comparison.txt` and `after-evidence-artifacts.sha256` are preserved initial implementation records. They are not current evidence-tree state after the deliberate removal of redundant env-like evidence copies; `evidence-redaction-and-correction-note.md` accurately labels that limitation.

## Next review pass

No further review pass is required for `expl-01` as implemented. A focused re-review would be needed only if the orchestrator/user orders overlap remediation that changes any of the six artifacts or their evidence, or if a future correction invalidates the hashes verified here.
