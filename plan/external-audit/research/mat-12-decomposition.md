# mat-12 decomposition — P6 Maturity close-out (phase-gate plan)

Scope: `sections/04-maturity-program.md` Step mat-12 (EPIC). Goal per spec: Engineering
Guarantees Registry (guarantee → enforcing code → proving test), docs consistency pass
consuming doc-01..doc-06 outputs, reproducible-builds evidence, release-verification
delta, and the program-level exit criterion — all P0–P5 exit criteria evidenced in this
plan tree's verification log. `depends_on: [mat-10, mat-11, doc-06]` — all APPROVED
(STATUS.md rows mat-10, mat-10b, mat-11, doc-01..doc-06). Decision **D28 RESOLVED
2026-12-16**: "guarantees-registry approach" — mat-12 produces the guarantees registry +
evidence collection; release mechanics stay owned by execution-management
`sections/17-verification-publication.md` (no duplication).

This document is the fresh planning pass required by the mat-12 acceptance gate; it
decomposes the EPIC into reviewable sub-steps.

## 0. Inputs verified at gate time

- **mat-04 traceability matrix** (`research/feature-test-matrix.md`, 490 lines, 229 rows):
  living artifact, last recomputed totals `229 = 209 covered / 18 partial / 2
  deferred-none` (mat-08). This is the primary guarantee→test evidence source; the
  registry cross-references its IDs rather than re-deriving coverage.
- **Guarantee-source research** (claim-verified defect/risk audits whose fixes are now
  landed and reviewed):
  - `research/execution-notify-cancel.md` — Claims D/E: exactly-once workload
    finalization/notification (`ActiveWorkloadRun.finalized` CAS), cooperative
    cancellation, dead-interrupt escalation defect.
  - `research/concurrency-contracts-time.md` — Claims R/S/T/U/V/W: lock inventory
    (OUTPUT_LOCK, SERIES_LOCK, POLICY_LOCK, permitGate), in-flight ceiling check-then-act,
    thread lifecycle, `ProcessingResult` contract + public API surface inventory.
  - `research/registry-lifecycle-shutdown.md` — Claims O/P/Q: fixed-root guard bypass,
    static runtime model, bootstrap/shutdown lifecycle.
  - `research/memory-gc-oom.md` — Claims F–I: memory accounting, GC rate-limit TOCTOU,
    OOM handling, resource lifecycle.
  - `research/network-secrets-security.md` — Claims J–N: unbounded response buffering,
    retry taxonomy, TLS opt-in, SecretManager races, secret redaction.
- **Evidence log**: `plan/external-audit/STATUS.md` — every fix-*/ki-*/ur-*/mat-*/doc-*
  step carries an APPROVED row + dated verification entry (commands, test counts).
  This is the "verification log" the P0–P5 exit criterion references.
- **mat-10/mat-10b delivered** (STATUS.md): CycloneDX SBOM always-on
  (`cyclonedx-maven-plugin:2.9.3` `makeAggregateBom` → `target/bom.{json,xml}`, report-only);
  OWASP `dependency-check-maven:13.0.0` `check` under opt-in `security-scan` profile
  (CVSS≥7, needs `NVD_API_KEY`); Trivy `vulnerability-scan` CI job + weekly schedule
  (mat-10b). **Open question flagged for mat-12b:** mat-10's spec also listed
  "dependency convergence (Maven versions alignment)" and the D17 API-compat gate — no
  mat-10c+ rows exist in STATUS.md; mat-12b must first verify whether those landed
  elsewhere (execution-management §15 SDK-compat matrix) or are genuinely outstanding.
- **mat-11 delivered**: JMH `src/jmh/java` suite (6 classes / 12 @Benchmark), opt-in
  `benchmarks` profile, baseline numbers in `maturity-baseline.md` §10. No CI gating /
  thresholds per D26.
- **Docs state**: D24(b) top-level IA live — `docs/{architecture,core,api,guides,
  operations,testing,reference,development}/`; populated so far: `architecture/` (doc-04b),
  `core/` (doc-03a–d), `api/` (doc-03), `reference/configuration/` (doc-04a),
  `development/` (doc-06). `docs/2.0.0/` is the FROZEN snapshot — never edited.
  `docs/MIGRATION_MAP.md` + `docs/DOCUMENTATION_STANDARDS.md` + `docs/README.md` govern.
  `tools/docs/check-docs.sh` = blocking gate (markdownlint + check-links + check-mermaid).
- **exec-mgmt §17** (`plan/execution-management/sections/17-verification-publication.md`,
  APPROVED-EXECUTING): owns verification commands (G-compile/G-test/G-verify/G-install/
  G-release-shape/G-docs/G-sdk-verify), per-step gates, and the publication plan
  (version-named branches `2.0.0-beta-01`, ordered commit split, release-shape dry run
  `mvn -Prelease -Dgpg.skip=true`). mat-12 references it; it produces only the delta.
- **doc-07 is PENDING and depends_on mat-12** — it later integrates the guarantees
  registry into the maintenance/staleness process. Keep the registry page's
  `Last verified` footer + standards-compliant so doc-07 can consume it mechanically.

## 1. Sub-steps

Five sub-steps, ids `mat-12a`..`mat-12e`. All are docs/research/process work —
**zero production-code changes planned**; no pom/build changes unless a gap is found
(any build change is a separately reviewed commit per mat-12 acceptance).

### Wave A — parallel-safe (disjoint file sets)

#### mat-12a — Guarantees registry: research draft + published page
- goal: produce the Engineering Guarantees Registry in two artifacts:
  1. `plan/external-audit/research/guarantees-registry.md` — the working draft with
     full evidence pointers (claim IDs, file:line anchors, STATUS.md step ids).
  2. Published evergreen page — recommended `docs/testing/guarantees-registry.md`
     (new `testing/` area per D24 IA: "how core is tested" — the registry is exactly
     that) OR `docs/reference/guarantees-registry.md` if the implementer judges
     reference/ the better fit; either way indexed from `docs/README.md` and carrying
     the standard `Last verified` footer + link back to the research draft for
     audit-depth evidence. Page content = guarantee table (see §2 outline), condensed.
- touches: `plan/external-audit/research/guarantees-registry.md` (new),
  `docs/testing/` or `docs/reference/` (new page), `docs/README.md` (one index row).
- inputs: `research/feature-test-matrix.md`, the five claim-research files listed in §0,
  `STATUS.md` evidence rows, `docs/DOCUMENTATION_STANDARDS.md`, `docs/templates/`.
- acceptance:
  - Every registry entry has the three required links: guarantee statement →
    enforcing code (class/file, verified against current `dev` source — not copied
    from stale research) → proving test class(es) that exist and pass.
  - Guarantee set covers at minimum: exactly-once notifications/finalization,
    admission ceiling enforcement, cooperative cancellation semantics, fixed-root /
    registry-store integrity, shutdown/lifecycle ordering, bounded memory/GC behavior
    incl. OOM degraded mode, network failure classification + retry bounds,
    secret redaction/handling, progress-bar nesting contract, `ProcessingResult`
    contract, config/env validation, public-API backward compatibility.
  - Entries whose only evidence is a `partial` matrix row are marked `partial` in the
    registry — honest status, never upgraded silently.
  - `bash tools/docs/check-docs.sh` green; links resolve (no planned-target violations).
- size: M (large table authoring, but mechanical assembly from verified sources).
- deps: none within mat-12 (all inputs APPROVED).
- backward-compat impact: none (docs only).

#### mat-12b — Reproducible-builds evidence (D28 scope)
- goal: produce the minimal honest reproducible-builds artifact. Per D28 this is
  evidence collection, not new build machinery. Concretely:
  1. **Verify + record what already exists**: all dependency/plugin versions pinned in
     `core/pom.xml` (no version ranges — confirm by inspection); CycloneDX SBOM
     (`target/bom.{json,xml}`), dep-check profile, Trivy CI lane (mat-10/mat-10b).
  2. **Close the mat-10 gap check**: determine whether "dependency convergence
     (Maven versions alignment)" and the D17 API-compat baseline were delivered by any
     step. If NOT delivered, do NOT silently absorb them — record the gap in the
     evidence doc and flag to the orchestrator (they may need their own sub-steps or
     an explicit deferral decision; mat-12b's acceptance does not require them).
  3. Write `plan/external-audit/research/reproducible-builds-evidence.md`:
     pinned-version inventory (deps + plugins), SBOM/scan artifact pointers, a
     dependency-convergence snapshot (`mvn -f core/pom.xml dependency:tree` summary or
     `versions:display-dependency-updates` output captured once, dated), and an honest
     reproducibility statement — Maven jars are NOT bit-reproducible by default
     (embedded timestamps); document this rather than claiming byte-identical builds,
     and note `project.build.outputTimestamp` as a possible future hardening
     (build change → separate gated decision, NOT done here).
  4. Optionally a short `docs/development/` paragraph or section pointing contributors
     to the pinned-build + SBOM workflow — only if it fits naturally; the research
     doc alone satisfies the spec's "evidence" wording.
- touches: `plan/external-audit/research/reproducible-builds-evidence.md` (new),
  possibly `docs/development/` (small edit), `core/pom.xml` ONLY IF a missing pin is
  found (separately reviewed).
- inputs: `core/pom.xml`, `maturity-baseline.md` §9–10, STATUS.md mat-10/mat-10b rows,
  `docs/development/onboarding.md`, `docs/development/versioning.md`.
- acceptance:
  - Evidence doc exists with dated command outputs pasted (not paraphrased).
  - Explicit statement of what "reproducible" means here: pinned inputs + converged
    dependency tree + SBOM provenance + documented non-bit-reproducibility caveat.
  - mat-10 dependency-convergence/API-compat gap resolved one of two ways:
    (a) evidence found → cited; or (b) gap recorded + escalated in STATUS.md.
  - No new plugins/dependencies added; `mvn -B -ntp -f core/pom.xml clean verify`
    still green (unchanged).
- size: S–M.
- deps: none within mat-12.
- backward-compat impact: none (evidence/docs; pom untouched unless a pin gap found —
  then build-only, gated).

### Wave B — after Wave A lands (shared `docs/` index + STATUS edits)

#### mat-12c — Docs consistency pass (consumes doc-01..doc-06)
- goal: sweep the post-migration docs tree for consistency against the CURRENT source
  tree (post-UR rename wave, post-ki-*/mat-* fixes). Not a rewrite — a verification +
  fix pass:
  1. Run `bash tools/docs/check-docs.sh` (markdownlint + check-links + check-mermaid)
     and fix any real violations.
  2. Spot-verify factual claims on the highest-traffic pages (`docs/README.md` reading
     order, `docs/development/onboarding.md` commands, `docs/core/module-registry.md`,
     `docs/architecture/README.md`) against source — commands, module names, env vars,
     package paths. The UR universal-registry rename is the highest drift risk.
  3. Cross-check `docs/MIGRATION_MAP.md` status column vs actual populated dirs; flag
     (don't fix) any map entries still pending that belong to doc-07 scope.
  4. Consistency between `docs/development/versioning.md` (doc-06) and the actual
     release mechanics in exec-mgmt §17 — reference, fix only contradictions.
  5. Produce `plan/external-audit/research/docs-consistency-report.md`: pages checked,
     fixes applied, residual issues deferred to doc-07.
- touches: `docs/**` (fixes only), `docs/README.md`, `docs/MIGRATION_MAP.md` (status
  notes only), `plan/external-audit/research/docs-consistency-report.md` (new),
  `STATUS.md`.
- inputs: doc-01 `docs-inventory.md`, doc-02 IA artifacts (`docs/README.md`,
  `DOCUMENTATION_STANDARDS.md`, `MIGRATION_MAP.md`), doc-03..06 outputs per STATUS.md.
- acceptance:
  - `check-docs.sh` green end-to-end.
  - Every factual fix cites the source file:line that proves the correction.
  - No edits to `docs/2.0.0/` (frozen snapshot).
  - Report lists checked pages + deferred items explicitly.
- size: M.
- deps: mat-12a (both may touch `docs/README.md`; serializing avoids index conflicts).
  Can overlap mat-12b's optional docs/development edit — assign that edit to 12c if
  both want the same file (orchestrator call at dispatch).
- backward-compat impact: none.

#### mat-12d — Release-verification delta + P0–P5 exit-criteria evidence audit
- goal: two deliverables in one close-out step:
  1. **Release-verification delta** (D28 scope — reference, don't duplicate): a short
     section/page (recommend `plan/external-audit/research/release-verification-delta.md`
     or a section appended to the guarantees research draft) that maps the §17 gate
     table (G-compile … G-release-shape, G-sdk-verify) onto THIS release
     (`2.0.0-beta-01`): which gates already ran during this initiative's verification
     evidence log, which remain for the publication step, and the exact §17 commands
     to run at release time. No re-specification of §17 mechanics.
  2. **P0–P5 exit-criteria evidence matrix**: walk roadmap phases P0–P5
     (`sections/04-maturity-program.md` mat-01..mat-11 goals + acceptance) and bind
     each exit criterion to its STATUS.md evidence row (step id, review file, test
     counts, artifact paths). Output the matrix inside
     `plan/external-audit/research/mat-12-exit-evidence.md` (or appended to the
     guarantees draft). Criteria with thin/missing evidence are listed as GAPs —
     the step reports honestly; it does not fabricate evidence.
- touches: `plan/external-audit/research/mat-12-exit-evidence.md` (new, or one
  combined `mat-12-closeout.md`), possibly a `docs/` pointer page, `STATUS.md`.
- inputs: `sections/04-maturity-program.md` (all step specs), `STATUS.md` full table +
  dated log, `plan/execution-management/sections/17-verification-publication.md`,
  `research/maturity-baseline.md`, review files under `plan/external-audit/reviews/`.
- acceptance:
  - Every P0–P5 phase has an explicit exit-criterion → evidence binding or a named GAP.
  - Release delta cites §17 section/line anchors; contains zero duplicated mechanics.
  - The program-level exit criterion ("all P0–P5 exit criteria evidenced in this plan
    tree's verification log") is either satisfied-with-citations or the residual GAPs
    are enumerated for the orchestrator/user — this is a reporting step, not a fix step.
- size: M.
- deps: mat-12a, mat-12b, mat-12c (consumes their outputs; also naturally last).
- backward-compat impact: none.

#### mat-12e — STATUS.md close-out + doc-07 handoff note
- goal: final bookkeeping — STATUS.md rows for mat-12a..d with evidence pointers;
  a handoff note recording that the guarantees-registry page location/format is ready
  for doc-07 consumption (which depends_on mat-12); update PLAN.md wave table if the
  orchestrator tracks sub-steps there.
- touches: `plan/external-audit/STATUS.md`, `plan/external-audit/PLAN.md` (wave notes).
- inputs: completed 12a–d outputs.
- acceptance: all mat-12 sub-steps APPROVED-or-pending per review; doc-07 unblocked.
- size: XS.
- deps: mat-12a..d.
- backward-compat impact: none.

## 2. Guarantees-registry content outline (for mat-12a)

Recommended structure: one table per domain; columns `Guarantee | Enforcing code |
Proving test(s) | Evidence (step/review) | Status`. Guarantee candidates assembled
from the claim research + matrix (verify each against current source):

| Domain | Guarantees (draft list — implementer verifies + extends) |
|---|---|
| Execution engine | Exactly-once workload finalization & listener notification (`ActiveWorkloadRun.finalized` CAS); CAS run admission; in-flight workload ceiling; cooperative cancellation (`ExecutionCancellationToken`, force-finalize paths, dead-interrupt fix); failure policies (FAIL_FAST / CONTINUE_INDEPENDENT / RETRY_ONCE); per-run aggregation correctness |
| Concurrency & state | ModuleManager fixed-root store integrity (guard bypass fix, ur-* steps); registry bootstrap window open/close; lock discipline (OUTPUT_LOCK/SERIES_LOCK/POLICY_LOCK/permitGate — short critical sections, no lock-held blocking I/O beyond documented OUTPUT_LOCK design); volatile/atomic shared-state conventions; CopyOnWriteArrayList listener safety |
| Lifecycle & shutdown | Once-only shutdown ordering; bootstrap failure → FAILED state; `ModuleManager.resetForTests()` test isolation; IS_APP_ACTIVE propagation |
| Memory & GC | Bounded metric-series registry (`closeScope` remove); memory accounting correctness; GC rate-limit TOCTOU fix; OOM degraded mode — exactly-one bounded report, shed guards (ki-10/ki-16) |
| Network & secrets | Response-body budget cap (unbounded-buffering fix); `classifyFailure` taxonomy + retry bounds; TLS opt-in guard (no insecure default); SecretManager race fixes; secret redaction consistency |
| Logging & progress | Per-task `tasks/` log layout; nested progress-bar session attach (innermost live session); log-tree correctness under task runs |
| API & config | `ProcessingResult` success/error contract (never-throw convention); env-var parse validation — 9/9 builders negative-tested; public-API backward compatibility (`BackwardCompatibilityTest`, D17 baseline when it lands); `Lx*Int` contract catalog (78 interfaces, matrix §1) |
| Build & release | CycloneDX SBOM provenance; dep-check CVSS≥7 gate; Trivy HIGH/CRITICAL lane; JMH benchmark suite presence; PIT mutation opt-in; test-tier profile isolation (slow/concurrency/integration excluded by default) |

Each row's "Proving test(s)" must name real test classes from
`core/src/test/java` (or `src/jmh`/`src/test` fixtures) — cross-checked against
`feature-test-matrix.md` IDs where applicable.

## 3. "Reproducible builds evidence" — concrete meaning (mat-12b decision)

Minimal honest artifact = **evidence document, not new machinery**:

- Pinned inputs: every dependency + plugin version literal in `core/pom.xml`
  (verify no ranges/SNAPSHOT externals).
- Converged dependency tree: one dated `dependency:tree`/`versions` capture showing
  single-version resolution (or documenting intentional multi-version with reason).
- Provenance artifacts: `target/bom.{json,xml}` (CycloneDX, always-on), dep-check +
  Trivy scan results (already wired by mat-10/mat-10b).
- Honest caveat: Maven jar bytes are not reproducible across environments by default
  (timestamps); state this explicitly. `project.build.outputTimestamp` is the standard
  fix but is a build change → record as optional follow-up decision, do not implement.
- Do NOT add `versions-maven-plugin` enforcement, `maven-enforcer` requireUpperBoundDeps,
  or bit-reproducibility goals in this step — those are build-behavior changes needing
  their own gate. If the orchestrator wants them, they are mat-12b-followup sub-steps.

## 4. Release-verification checklist scope (mat-12d — delta only)

Per D28, exec-mgmt §17 owns release mechanics. mat-12d produces ONLY:

- A mapping table: §17 gate (G-compile/G-test/G-verify/G-install/G-release-shape/
  G-docs/G-sdk-verify) → status in this initiative's evidence log → remaining action
  at publication time → §17 anchor.
- Confirmation that §17's branch/commit/publication plan (§4) still matches reality
  (branch `2.0.0-beta-01` cut from `dev` HEAD — re-resolve HEAD at execution per §17).
- The P0–P5 exit-criteria evidence matrix (the actual mat-12 exit criterion).

Explicitly OUT of scope (owned elsewhere): commit splitting, branch creation, tag/release
cut, GPG signing, Maven Central publish, SDK-repo publication steps.

## 5. Execution order & parallel-safe pairs

```
Wave A (parallel):  mat-12a ──────────┐
                     mat-12b ──────────┤  (disjoint files; both may want
                                       │   docs/development/ — orchestrator
                                       │   assigns that edit to one)
Wave B (serialized): mat-12c (after a; shares docs/README.md + STATUS.md)
                     mat-12d (after a+b+c; consumes all outputs)
                     mat-12e (after d; bookkeeping)
```

- mat-12a ∥ mat-12b: safe — different deliverables; only collision risk is an optional
  `docs/development/` paragraph in 12b vs 12c's sweep → rule: 12b's docs edit, if any,
  lands in Wave A and 12c treats it as input.
- mat-12c after 12a: both index into `docs/README.md`; serial avoids merge conflicts.
- mat-12d strictly last substantive step; mat-12e is trivial bookkeeping.
- doc-07 (PENDING, depends_on mat-12) becomes unblocked once 12a's published page +
  12e's STATUS rows land.
