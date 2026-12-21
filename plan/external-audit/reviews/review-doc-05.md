# Review — doc-05: feature→doc traceability + BLOCKING doc CI (D25-b)

- Reviewer: independent review subagent
- Date: 2026-12-16 (tree state: `dev`, working tree incl. uncommitted doc-05 output)
- Verdict: **APPROVED**

## Scope verified

- `plan/external-audit/research/feature-doc-matrix.md` (66 rows)
- `tools/docs/` — `check-docs.sh`, `list-md-files.sh`, `check-links.py`, `check-mermaid.mjs`, `package.json`, `package-lock.json`, `puppeteer-config.json`, `README.md`
- `.markdownlint-cli2.jsonc` (repo root, self-contained)
- `.github/workflows/ci.yml` (`docs` job), `.gitignore` (`node_modules/`)
- `docs/core/README.md` plan/ link fix; `docs/README.md` known-violation contract

## Findings

1. **[verified] check-links.py is rigorous.** Handles inline + image + reference-style + shortcut reference links; strips fenced code blocks (``` / ~~~), inline code spans, and multi-line HTML comments before scanning; resolves relative, repo-root-absolute (`/…`), directory, extension-less (`.md`/`index.md`/`README.md` — GitHub rendering rules), and fragment anchors via GitHub slug algorithm incl. duplicate-heading `-N` suffixes and setext headings. I ran negative tests myself: a temp file with `[bad](nonexistent-dir/page.md)`, `[badanchor](docs/README.md#no-such-heading)`, and an invalid ```mermaid block produced `check-links: 2 broken` (exit 1) and `check-mermaid: 1 invalid` (exit 1) with correct `file:line`. Temp file removed after test.

2. **[verified] The 6 known-violations are legitimate, not masking.** `PLANNED_TARGETS` is an exact-match set of 5 repo-relative dirs (`docs/{architecture,guides,operations,testing,development}`); the 6 reported occurrences = the 5 table links in `docs/README.md` + the `development/` reading-order link (line 50). `docs/README.md:33-40` carries an HTML comment documenting the doc-02 contract ("do not 'fix' them by removing the links"), and the checker can only excuse paths resolving to exactly those dirs — it cannot mask arbitrary broken links. `docs/{core,api,reference}` already exist and resolve normally.

3. **[verified] list-md-files.sh scoping is correct.** `git ls-files '*.md'` + `git ls-files --others --exclude-standard '*.md'` = tracked + untracked-not-ignored; `--exclude-standard` covers `plan/`, `target/`, and the newly-ignored `node_modules/`; `grep -v '^orch/'` removes the local mailbox. Produced 248 files in my run.

4. **[verified] .markdownlint-cli2.jsonc is self-contained and overrides genuinely engage.** `find` confirms it is the only `.markdownlint*` config in the repo. I probed with a temp file violating MD012/MD022: inside `docs/2.0.0/` → 0 issues (frozen-tree override applied); at repo root → 3 issues (base rules apply). The `docs/2.0.0/**` exemption is scoped to that subtree only; `http-clients.md` and `templates/` overrides are single-area. Globally relaxed rules (MD013/014/024-siblings/033-limited/038/041/060) are each justified in comments against the existing corpus.

5. **[verified] Suite is green on the current tree.** `bash tools/docs/check-docs.sh` → markdownlint 0 issues / 248 files, links OK (6 known violations excluded), mermaid OK (1 block — the `docs/templates/` placeholder, consistent with doc-04b deferral), exit 0.

6. **[verified] ci.yml `docs` job blocks.** Additive job on the same triggers as `verify` (push + PR to `main`/`dev` + dispatch): checkout → `setup-node@v4` node 22 → `npm ci --prefix tools/docs` → `bash tools/docs/check-docs.sh` under `set -euo pipefail`. Any stage failure fails the job and the workflow. `npm ci` uses `package-lock.json` (lockfileVersion 3, integrity hashes on all 286 resolved entries). `mvn clean verify` untouched.

7. **[verified] Supply chain.** Exact pins (`markdownlint-cli2@0.24.2`, `@mermaid-js/mermaid-cli@12.2.0` — no ranges). npm registry publish times: 0.24.2 = 2026-11-20, 12.2.0 = 2026-11-02 — both well over 7 days old relative to the 2026-12-16 audit date.

8. **[verified] Matrix arithmetic and honesty.** Row count checks out: 11 interface groups + 1 SPI + 11 KEY + 19 module groups + 3 builder + 3 command + 2 model + 16 cross-cutting = 66. Status split 54/8/4 matches table contents. The 4 `gap` rows are exactly the deferred/out-of-scope items: doc-03d dep-graphs, doc-04b mermaid suite, `testing/` area, doc-06 `development/` onboarding. I spot-checked ~60 cited doc paths (all `docs/api/**`, `docs/core/**`, `docs/reference/configuration/README.md`, ~40 `docs/2.0.0/**` pages incl. `arguments/` groups, `components/`, `execution/`, `performance/`, `logging/audit.md`) — every one exists.

9. **[verified] plan/ link fix.** `docs/core/README.md:12` now uses inline code for `plan/external-audit/research/docs-inventory.md` (explicitly annotated "a local planning artifact not shipped with the repo"). Repo-wide grep confirms zero remaining markdown *links* into gitignored `plan/` — only prose/inline-code mentions in `docs/README.md` and `docs/core/README.md`. `.gitignore` gained `node_modules/` (`plan/` was already ignored).

## Non-blocking observations (no changes required)

- **O1 (low):** `INLINE_LINK_RE` cannot match angle-bracket destinations containing spaces (`[x](<my file.md>)`) — `[^)\s>]+` stops at the space, so such a link would be silently skipped rather than flagged. Verified no such links exist in the tracked corpus today (only hits are inside `node_modules/`, which is excluded). Acceptable; worth a one-line note if doc authors ever use spaced filenames.
- **O2 (low):** MD060 (`table-column-style`) is disabled globally, not per-area — justified by ~1300 established tables, but it also exempts *new* tables written after the gate. The config comment flags this for revisit; fine to leave to doc-07's maintenance process.
- **O3 (info):** "Required job"/blocking per D25 depends on GitHub branch-protection required-status-checks, which lives outside the repo and cannot be verified here — same caveat applies to the existing `verify` job. Maintainer should confirm "Documentation checks" is marked required on `main`/`dev` protection rules.
- **O4 (info):** `npm ci` pulls puppeteer + Chrome for mermaid-cli — heavier CI install (~minutes, ~hundreds of MB) but pinned and working; `puppeteer-config.json` supplies `--no-sandbox`/`--disable-dev-shm-usage` for CI. Acceptable cost for a blocking doc gate.
- **O5 (info):** `check-mermaid.mjs:65` `if (!MMDC)` is unreachable (`find` always falls back to `"mmdc"`), and with zero mermaid blocks a missing `mmdc` would pass silently — harmless today (markdownlint fails first if `node_modules` is absent; spawnSync ENOENT would fail closed if blocks existed).
- **O6 (info):** STATUS/agent-report wording "6 known-violations" = 6 link occurrences across 5 unique planned dirs (`development/` is linked twice in `docs/README.md`). Accurate, just noting the distinction.

## Commands run by reviewer

- `bash tools/docs/check-docs.sh` → exit 0 (248 files, 0 lint issues, links OK, 1 mermaid block OK)
- Negative test: temp md with broken link + bad anchor + invalid mermaid → both checkers exit 1 with correct diagnostics (file removed after)
- markdownlint override probe: temp file in `docs/2.0.0/` vs repo root → override confirmed effective
- `npm view` publish-time lookups for both pinned packages
- Path-existence spot-check of ~60 matrix-cited doc pages; row-count audit of the matrix
- `git status`/`git diff` review of `.github/workflows/ci.yml`, `.gitignore`, `docs/core/README.md`
