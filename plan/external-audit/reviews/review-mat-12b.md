# Review — mat-12b: reproducible-builds evidence (D28 scope)

Reviewer: independent subagent. Date: 2026-12-16. Branch: `dev`.
Artifact under review: `plan/external-audit/research/reproducible-builds-evidence.md` (228 lines, new).
Spec: `research/mat-12-decomposition.md` §mat-12b (:104–138); D28 in `sections/02*`; mat-10 spec `sections/04-maturity-program.md:153–170`.

## Verdict: APPROVED

## Verification performed

### 1. Pinned-version inventory — VERIFIED

Spot-checked `core/pom.xml` directly:

- Properties: `maven.compiler.release=21` (:46), `spring-boot.version=4.2.0` (:49), `jmh.version=1.37` (:59), `test.excluded.groups` (:53) — all match doc §2 table.
- `<dependencyManagement>` (:66–83): exactly two BOMs — `tools.jackson:jackson-bom:3.3.0` and `spring-boot-dependencies:${spring-boot.version}` — both literal-pinned. Matches.
- `<dependencies>` (:85–118): 5 direct deps, all BOM/literal/`${jmh.version}`-pinned. Matches "5 direct deps" claim.
- Plugins: all `<version>` elements in `<build>` are literals. Verified enforcer 3.7.0 (:132), resources 3.5.0 (:156), compiler 3.16.0 (:165), surefire 3.6.1 (:197), jar 3.5.1 (:207), jacoco 0.8.16 (:220), exec 3.8.0 (:250/:461), japicmp 0.28.0 (:271), build-helper 3.6.1 (:311), central-publishing 0.12.0 (:330), cyclonedx 2.9.3 (:343), plus profile-only source 3.4.0, javadoc 3.12.0, gpg 3.2.8, pitest 1.30.2, pitest-junit5 1.2.3, dep-check 13.0.0. No `LATEST`/`RELEASE`/ranges in artifact versions; the only `[…]` expressions are enforcer toolchain rules `[21,22)` (:142) and `[3.8,)` (:145) — exactly as the doc states.

### 2. dependency:tree snapshot — VERIFIED (reproduced)

Re-ran `mvn -o -B -ntp -f core/pom.xml dependency:tree` during this review: BUILD SUCCESS, output **identical** to the pasted §3 block (same versions, same tree shape, same `dependency:3.7.0` plugin). No `omitted for conflict` lines — single-version resolution claim holds. Timestamp in doc (2026-12-16T19:52:53+01:00) is consistent with file mtimes (bom.json 19:40, japicmp 19:41).

### 3. Artifact pointers — VERIFIED on disk

- `core/target/bom.json`: parsed — `bomFormat=CycloneDX`, `specVersion=1.6`, `metadata.timestamp=2026-12-16T18:40:55Z`, `components` length = **39** (matches "39 components" claim).
- `core/target/bom.xml` present; `core/target/japicmp/japicmp-compat-report.{diff,md,xml,html}` + `japicmp.xsd` all present.
- `.github/workflows/ci.yml`: `vulnerability-scan:` job starts at **:91**; Trivy step (`aquasecurity/trivy-action@v0.36.0`, `severity: HIGH,CRITICAL`, PR report-only `exit-code` ternary at :122) confirmed. Weekly cron `0 5 * * 1` at :11 confirmed. Doc's `:91–119` range covers the Trivy portion; the job continues to ~:155 with the NVD-gated dep-check lane — the citation is slightly narrow but not wrong (Trivy block ends ~:122).

### 4. Gap escalation honesty — VERIFIED, correctly scoped

- **G-1 dependency convergence genuinely absent**: grep of `core/pom.xml` finds no `versions-maven-plugin`, no `requireUpperBoundDeps`, no `dependencyConvergence`, no `banDuplicate*` rules; enforcer contains only Java/Maven toolchain rules. Grep of `plan/` + `docs/` confirms no convergence audit doc exists. The §3 snapshot is correctly framed as evidence, not enforcement.
- **G-2 API-compat**: `japicmp-maven-plugin` present but all five `breakBuild*` flags are `false` (:287–291) → genuinely advisory-only, never fails build. `research/compat-matrix.md` confirmed **absent** (only referenced by the spec :163 and this doc). D17 resolution as option (a) non-blocking is consistent with `known-issues-closure-assessment.md` per doc citation.
- Both gaps are recorded in doc §5 AND in `STATUS.md` dated log (:202) with the same G-1/G-2 framing and "flagged for orchestrator" language — matches decomposition acceptance branch (b): "gap recorded + escalated in STATUS.md."

### 5. D28 compliance — VERIFIED

Evidence-only step. No pom/ci.yml/src edits attributable to mat-12b (the large uncommitted diffs in `core/pom.xml`/`.github/workflows/ci.yml` predate this step — they are the mat-10/mat-10b/ki wave build+CI work; nothing in them is reproducible-builds machinery: no outputTimestamp, no new plugins). `project.build.outputTimestamp` correctly recorded as a gated follow-up, NOT implemented. No commits made.

### 6. Honest reproducibility statement — VERIFIED

§6 plainly states jars are NOT bit-reproducible (no outputTimestamp, timestamped jar entries) and does not overclaim. This matches D28's "minimal honest artifact" requirement.

## Minor nits (non-blocking, no changes required)

1. **Plugin count**: doc §2 header and STATUS entry say "15 plugins literal-pinned," but the inventory table lists 11 main-build + 6 profile-only = **17 plugin rows** (17 distinct plugins; exec-maven-plugin appears in both main and benchmarks profile). The substantive claim — every plugin literal-pinned — is fully verified; only the count is off. Cosmetic.
2. **ci.yml citation**: `:91–119` covers the vulnerability-scan job's Trivy portion; the job actually extends to ~:155 (NVD-key step + dep-check lane). Trivial imprecision.
3. Doc §7 notes "Surefire 1176/0/0 at last full run" — carried from mat-08 baseline, not re-verified here; acceptable since the step adds no code and acceptance only requires the build remain unchanged.

## Acceptance checklist (decomposition :131–138)

- [x] Evidence doc exists with dated command outputs pasted verbatim (reproduced identical).
- [x] Explicit "what reproducible means" statement (§1 + §6).
- [x] mat-10 gap resolved via branch (b): recorded + escalated in STATUS.md.
- [x] No new plugins/dependencies; build files untouched by this step.

**APPROVED.**
