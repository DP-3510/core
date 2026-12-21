# Research — Docs-drift gate design for DP-3510/core

- Researcher: 7bcadaab (read-only; artifact persisted by orchestrator)
- Date: 2026-12-17

## 1. Mandate and scope

Design inputs for a docs-drift gate that keeps `docs/` in lockstep with `core/src/main/java`.

## 2. Confirmed facts

### Existing gate (`tools/docs/check-docs.sh`, 31 lines)

Four sequential stages, `set -euo pipefail`, exits non-zero on first failing stage:

1. `markdownlint-cli2` over the file list.
2. `python3 tools/docs/check-links.py` — relative links + GitHub-slug anchors.
3. `node tools/docs/check-mermaid.mjs` — mermaid fenced blocks rendered via `mmdc`/puppeteer.
4. `python3 tools/docs/check-freshness.py` — `**Last verified:** <version> — <YYYY-MM-DD>` footer as last non-empty line; warn >180d, fail >365d; guarantees-registry Status enum.

File list comes from `tools/docs/list-md-files.sh`: `git ls-files` tracked + untracked-not-ignored `*.md`, minus `orch/`. The gate already operates on *committable* files.

### Frozen-tree exclusion mechanism

- Regex `FROZEN_DIR_RE = ^docs/\d[^/]*/` in `check-freshness.py:70` — any `docs/` path whose first segment starts with a digit is frozen (covers `docs/2.0.0/` and future snapshots automatically).
- `EXEMPT_PREFIXES = ("docs/templates/",)`.
- markdownlint exclusions live in `.markdownlint-cli2.jsonc` per-area overrides.
- Convention: exemptions are enumerated in script headers and mirrored on `docs/development/maintenance.md` — "an exemption is never added silently".
- `KNOWN-VIOLATION` non-failing pattern exists twice: `PLANNED_TARGETS` (`check-links.py:39-40`) and `FOOTER_PENDING_PREFIXES` (`check-freshness.py:83-84`) — both currently empty, kept as mechanisms.

### CI wiring

`.github/workflows/ci.yml` `docs` job (lines 65-90): checkout → setup-node 22 → `npm ci --prefix tools/docs` → `bash tools/docs/check-docs.sh`. Blocking per D25. Python 3 preinstalled on `ubuntu-latest`. Java is NOT set up in the docs job.

### Doc conventions relevant to a signature gate

- `docs/api/interfaces/*.md` pages embed verbatim Java signature blocks (e.g. `modules.md:15-43` reproduces `LxModuleRegistryInt` member-for-member including `public` modifiers and section comments). An "extract signatures from ```java blocks in docs/api/**" check is directly feasible.
- `docs/DOCUMENTATION_STANDARDS.md:20-22` mandates that public-surface pages link to `api/` pages; `maintenance.md:38-40` declares doc drift a same-change defect — policy appetite is blocking, not advisory.
- Codebase scale: **367 Java files** under `core/src/main/java`; **~2274 lines matching `public .*(`**; `interfaces/` alone has ~90 `Lx*Int` files.
- Docs tree: evergreen areas `architecture/ core/ api/ guides/ operations/ testing/ reference/ development/ templates/`; `docs/core/` ~85 pages; `docs/api/` 21 pages.
- Toolchain: bash + python3 + node 22. No Java parser library present.

## 3. Options analysis

### Option A — source-parse (regex/signature extractor in Python)

Extract `public`/`protected` type + method signatures from `.java` sources via brace-aware regex (style is uniform — modifiers on signature line, `) {` on its own line — highly regular, low parse risk). Compares against a manifest or signatures embedded in docs pages.

- **Pros:** no compile step; runs in existing docs job with zero new CI deps; matches `check-freshness.py` authoring style; fast (<1s).
- **Cons:** regex parser can miss edge cases (generics across lines, annotations, nested types); needs normalization rule.

### Option B — `javap` on compiled classes

`mvn compile` then `javap -public` over `core/target/classes`.

- **Pros:** exact; handles inherited members, inner classes, generics erasure.
- **Cons:** requires Java setup + full Maven compile inside docs job; docs job intentionally has no Java; overkill for a drift lint; couples doc CI to build health.

### Option C — signature-hash / declared-signatures per doc page (RECOMMENDED, hybrid with A)

Each in-scope doc page embeds the signatures it covers inside ```java fenced blocks — already the de facto convention. A new check:

1. Extracts every `public|protected` method/field/type signature line from ```java blocks in `docs/api/**` (normalizing whitespace).
2. Extracts the same normalized signature set from `core/src/main/java`.
3. **Doc→source direction (drift):** every signature declared in docs must exist in source — catches renames/removals/signature changes. Fail on miss.
4. **Source→doc direction (coverage):** every public member of an *in-scope type set* must appear in some doc signature block. Scope via enumerated manifest file.

**Manifest recommendation:** `tools/docs/api-coverage.txt` — one fully-qualified type name per line, `#` comments, mirroring the enumerated-exemption style. Start with ~90 `Lx*Int` interfaces + `ProcessingResult`, `Parse`, `Output`, `Sensitive` (types `docs/api/` already covers). Class-level granularity keeps getter/setter noise out of scope; widening to all 367 types is a policy decision for planners.

- **Script name/location:** `tools/docs/check-api-surface.py`, added as stage 5 in `check-docs.sh` after freshness (echo header `== api surface check ==`). Pure Python, no new deps.
- **CI wiring:** zero workflow changes — rides inside existing `docs` job.
- **Failure semantics:** blocking (D25 convention). Provide `COVERAGE_PENDING_PREFIXES`-style KNOWN-VIOLATION list seeded empty.
- Normalization: docs literally copy source signatures; normalize only whitespace and trailing `{`/`;`. Keep `public` prefix required.
- Cost: pure-Python file scans; no javap, no node.

### Why not pure manifest-of-every-method

A flat `api-inventory.txt` listing all ~2000+ signatures would churn on every getter addition and duplicates what doc pages already declare. Per-page ```java blocks are the better manifest — human-reviewed, versioned with prose, already exist. Use a *type-level* manifest only to define which types require coverage.

## 4. Contradictions, risks, open questions

- **Coverage scope undefined:** all 367 types vs public-contract subset (~90 interfaces + tools)? Requiring all would force documenting getters/setters. **Open question for planners:** default to `interfaces/**` + explicitly enumerated types; expand later.
- Signature normalization edge cases: multi-line parameter lists (one-param-per-line style) — extractor must accumulate until balanced `)`. Fail loudly on unbalanced input.
- Docs embed *usage* ```java blocks too — extractor must only treat signature-shaped lines inside class/interface blocks, or restrict to blocks whose first line matches `public (class|interface|enum)`.
- `docs/2.0.0` also embeds signatures but is frozen — gate must apply the same `FROZEN_DIR_RE` exclusion.
- Two pages may legitimately declare the same signature — dedupe by signature string.
- Enum constants and `public static final` fields: recommend methods + type declarations first, fields opt-in.

## 5. Sources inspected

`tools/docs/check-docs.sh`, `tools/docs/README.md`, `tools/docs/list-md-files.sh`, `tools/docs/check-freshness.py`, `tools/docs/check-links.py`, `tools/docs/package.json`, `.github/workflows/ci.yml`, `docs/DOCUMENTATION_STANDARDS.md`, `docs/development/maintenance.md`, `docs/api/interfaces/modules.md`, `docs/` and `core/src/main/java` listings.
