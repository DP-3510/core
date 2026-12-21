# 04 — Maturity program (roadmap A: "Engineering Improvement and Quality Assurance", target 9/10)

Source: user-merged roadmap document A (2026-12-15). Phases P0–P6 with hard rules: preserve architecture, backward compat fundamental, evidence-based, no speculative changes, incremental phases with exit criteria, approval before architectural changes.

**Plan-tree convention deviation (recorded in STATUS.md):** phases P3–P6 are decomposed as EPIC-level steps (`mat-09`..`mat-12`) marked "decompose at phase gate" — detailed step decomposition happens when each phase's entry gate arrives, per the roadmap's own incremental-phase rule. Near phases P0–P2 are concretely decomposed below.

**Ordering:** all mat-*/doc-* steps run AFTER the approved fix steps (fix-01..fix-13, pub-01, ci-01) — the defect fixes are P1-correctness work that the maturity program builds on.

**Existing coverage note:** roadmap P1 (correctness) is substantially delivered by fix-01..fix-11 + the hardening backlog (sections/03). mat-03 is a residual verification sweep, not a re-do.

---

### Step mat-01 — Maturity baseline capture (P0)
- id: mat-01
- stage: expl
- title: Capture engineering baseline metrics and write the baseline record
- goal: An evidence-based baseline exists before any maturity work: test-file/test-method counts, current JaCoCo coverage numbers (artifact already uploaded by CI), build/test wall time, known-flaky test list, public-API surface size.
- depends_on: [fix-13] (baseline measured on the post-fix tree)
- touches: [plan/external-audit/research/maturity-baseline.md (new artifact)]
- inputs: [core/pom.xml jacoco config, `mvn -B -ntp -f core/pom.xml clean verify` output, `core/src/test` tree, `interfaces/`+`execution/spi/`+`core/`+`tools/`+`execution/`+`secrets/` inventory from research/concurrency-contracts-time.md claim V]
- outputs: [plan/external-audit/research/maturity-baseline.md]
- acceptance:
  - Baseline doc records: total test classes/methods (count via `find core/src/test -name '*Test.java' | wc -l` and surefire summary), JaCoCo line/branch coverage from `core/target/site/jacoco/`, clean-verify duration, list of tests flagged flaky in research (the two 2026-12-15 CI failures), public API file counts per package.
  - No production code changes.
- size: one research artifact
- backward-compat impact: none.

### Step mat-02 — Feature/component inventory (P0)
- id: mat-02
- stage: expl
- title: Build the feature inventory that anchors traceability
- goal: A durable inventory of every public contract and major module exists — the input for the feature→test and feature→doc matrices.
- depends_on: [mat-01]
- touches: [plan/external-audit/research/feature-inventory.md (new artifact)]
- inputs: [research/concurrency-contracts-time.md claim V API inventory; execution-management sections (module-orientation rename REN-*/FND-* may still be in flight — inventory must note both current and target names where the rename initiative applies)]
- outputs: [plan/external-audit/research/feature-inventory.md — table: feature/module → public type(s) → owning package → status (current / renamed-by-execution-management)]
- acceptance:
  - Every `interfaces/Lx*Int` (83 files), `execution/spi/*Int` (11), and major `*Module` class is listed with its package and a one-line responsibility.
  - Items touched by the execution-management rename (configs→modules, class renames) are cross-referenced, not duplicated — the inventory records BOTH names where a rename is planned so downstream matrices survive the rename.
- size: one research artifact
- backward-compat impact: none (planning artifact).

### Step mat-03 — Correctness residual sweep (P1 verification)
- id: mat-03
- stage: tests
- title: Verify P1 correctness exit criteria against the post-fix tree
- goal: Prove the correctness phase exit criteria: all confirmed defects fixed with regression tests, and every Priority-A backlog item (sections/03) is either resolved, explicitly deferred with rationale, or converted to a decision.
- depends_on: [fix-01, fix-02, fix-03, fix-04, fix-05, fix-06, fix-07, fix-08, fix-09, fix-10, fix-11, ci-01]
- touches: [core/src/test/java/** (only if a residual gap is found), plan/external-audit/research/p1-exit-review.md]
- inputs: [sections/01-defect-fixes.md, sections/03-hardening-backlog.md Priority A items B-OUTCOME-RACE..B-TASKFAILED-WRITE, research/*]
- outputs: [p1-exit-review.md verdict per backlog item: FIXED-BY / DEFERRED(reason) / DECISION(id)]
- acceptance:
  - Each Priority-A backlog item has an explicit verdict; any unfixed correctness defect found becomes a new step (escalate to orchestrator, do not silently expand).
  - `mvn -B -ntp -f core/pom.xml clean verify` green on dev.
- size: one review pass + small test additions if gaps found
- backward-compat impact: none expected; any code change discovered is escalated first.

### Step mat-04 — Feature→test traceability matrix (P2)
- id: mat-04
- stage: docs
- title: Produce the feature→test traceability matrix
- goal: Every inventoried feature (mat-02) maps to the test class(es) covering it; gaps are listed explicitly.
- depends_on: [mat-02, mat-03]
- touches: [plan/external-audit/research/feature-test-matrix.md (new artifact); optionally docs/testing/ page later via doc-* program]
- inputs: [mat-02 inventory, core/src/test tree]
- outputs: [feature-test-matrix.md — feature → test classes → coverage status (covered/partial/none)]
- acceptance:
  - 100% of inventoried public contracts appear in the matrix; uncovered features are listed as a gap backlog (they feed mat-08, not silent debt).
  - Matrix is a living artifact — format must be cheap to update (table, not prose).
- size: one research artifact
- backward-compat impact: none.

### Step mat-05 — Coverage metrics & report (P2)
- id: mat-05
- stage: implementation
- title: Wire JaCoCo coverage summary into the build and record the baseline
- goal: `mvn verify` emits a machine-readable coverage summary (JaCoCo CSV/XML already produced; add a summary report or document extraction) and the baseline coverage numbers are recorded against mat-01.
- depends_on: [mat-01, mat-04]
- touches: [core/pom.xml (jacoco report config only — additive), plan/external-audit/research/maturity-baseline.md]
- inputs: [core/pom.xml:147-169 surefire/jacoco/enforcer config, .github/workflows/ci.yml jacoco upload step]
- outputs: [pom.xml coverage-report addition (if any), updated maturity-baseline.md]
- acceptance:
  - `mvn -B -ntp -f core/pom.xml clean verify` still green; `core/target/site/jacoco/` contains the report (already does) plus any added summary.
  - NO coverage threshold enforcement in this step — thresholds are decision D21.
  - Backward-compat impact: **none** — build config additive only; pom change is internal (public repo consumers don't consume the pom's test config).
- size: one pom concern
- backward-compat impact: none (build-internal).

### Step mat-06 — Maven test profiles (P2) — GATED on D21
- id: mat-06
- stage: implementation
- title: Add opt-in Maven test profiles for slow/concurrency/integration tiers
- goal: Expensive test classes (concurrency stress, soak-lite, integration) can be excluded from the default `verify` run and executed on demand via profiles, keeping CI fast while preserving coverage access.
- depends_on: [mat-04, mat-05, user decision D21 in sections/02-decision-points.md] (mat-05 serialized first — both steps edit core/pom.xml; deterministic ordering per plan-format same-domain rule)
- touches: [core/pom.xml (profiles + surefire groups/excludes), docs or plan note on profile usage]
- inputs: [core/pom.xml surefire config, mat-04 matrix (which tests are slow)]
- outputs: [pom.xml profiles, usage note]
- acceptance:
  - Default `mvn -B -ntp -f core/pom.xml clean verify` runs the same test set as today (CI unchanged unless D21 also approves CI matrix — separate sub-decision).
  - `mvn -f core/pom.xml verify -P<profile>` runs the tiered tests; documented invocation in the step notes/docs.
  - Backward-compat impact: **build-internal**; consumers running `mvn test`/`verify` on the published pom see identical default behavior.
- size: one pom concern
- backward-compat impact: none for library consumers (build config only).

### Step mat-07 — Concurrency/state-machine/lifecycle test expansion (P2)
- id: mat-07
- stage: tests
- title: Close the highest-value coverage gaps from the traceability matrix
- goal: New deterministic tests for the areas the audit flagged thin: concurrent workload admission (post-fix-01 invariants), worker-pool shutdown mid-execution, exactly-once under concurrent failure, lifecycle state-machine illegal-transition table, registry concurrent access, repeated shutdown.
- depends_on: [mat-04, fix-01, fix-02, fix-03, fix-04, fix-06, fix-10, fix-11]
- touches: [core/src/test/java/io/github/dp3510/core/{execution,lifecycle,core,secrets,modules/perf}/**]
- inputs: [mat-04 gap list, sections/03 backlog B-TEST-GAPS, existing test patterns: ExecutionWorkerPoolAndSchedulerTest, LifecycleControllerModuleTest, ModuleManagerRuntimeTest]
- outputs: [new/extended test classes per gap]
- acceptance:
  - Each gap item from mat-04's "none/partial" list for concurrency/lifecycle/config/negative categories gets a test or an explicit deferred verdict.
  - Tests are deterministic (CountDownLatch/Atomic* orchestration per existing style) — no sleeps-as-synchronization, no flaky timing assumptions; bounded stress loops labeled as such.
  - JCStress/property-based adoption is OUT of scope here — gated on D22.
  - `mvn -B -ntp -f core/pom.xml test -Dtest=<new tests>` + full `clean verify` green.
- size: one test wave across engine/lifecycle/registry domains
- backward-compat impact: none (tests only).

### Step mat-08 — Negative/config coverage sweep (P2)
- id: mat-08
- stage: tests
- title: Negative-path and config-validation coverage pass
- goal: Validators (`validateInputArgs` pattern), env-config builders (`builders/env/*` `Parse.toX` + `getSuccess()` checks), and error branches have representative tests; coverage of `ProcessingResult.error` paths is measured against mat-04.
- depends_on: [mat-04, mat-07]
- touches: [core/src/test/java/io/github/dp3510/core/{builders,modules,setters,tools}/**]
- inputs: [mat-04 matrix negative-coverage column, builders/env/* sources]
- outputs: [new/extended tests]
- acceptance:
  - Every `builders/env/*Builder` has at least one test covering a parse-failure path (invalid/missing env → null/error result) — verified by inventory count vs test count.
  - `mvn -B -ntp -f core/pom.xml clean verify` green.
  - Mutation testing is OUT of scope — gated on D23 (optional per roadmap).
- size: one test wave
- backward-compat impact: none.

### Step mat-09 — P3 Reliability program — EPIC (decompose at phase gate)
- id: mat-09
- stage: implementation
- title: EPIC — fault injection, memory pressure, network failure, shutdown, soak testing
- goal: Roadmap P3 exit criteria: fault-injection harness (kill/throw at module boundaries), memory-pressure tests, network-failure matrix (connect/timeout/TLS/DNS — complements network adapter work in execution-management section 03), shutdown-under-load tests, and a bounded soak test.
- depends_on: [mat-07, mat-08, fix-10]
- touches: [core/src/test/java/** (new fault-injection support), possibly core/src/main/java/** (only test seams — no behavior change without escalation)]
- inputs: [sections/03 backlog (B-OOM-DEGRADED decision D4 may bound what's testable), research/memory-gc-oom.md OOM inventory, execution-management network-adapter error taxonomy]
- outputs: [decomposed sub-steps at phase gate; test infrastructure + first reliability tests]
- acceptance:
  - Phase gate produces detailed sub-steps (fresh planning pass) before implementation — this epic is a placeholder, not a commitment to specific tests.
  - Any production-code seam needed for fault injection is additive and reviewed separately.
- size: EPIC — decompose at phase gate
- backward-compat impact: none expected (test-side); production seams, if any, are additive and separately reviewed.

### Step mat-10 — P4 Compatibility & security program — EPIC (decompose at phase gate)
- id: mat-10
- stage: implementation
- title: EPIC — API-compat gate, SDK compat matrix, dependency convergence, vuln scanning, SBOM
- goal: Roadmap P4 exit criteria. Sub-items and their gates:
  - japicmp/revapi API-compat gate → decision **D17** (already open; baseline beta-to-beta per CHANGELOG no-1.5.x-compat).
  - SDK compat matrix → **overlaps execution-management section 15 (SDK-01.., infra-plane-integration-sdk mirror)** — mat-10 references it, does not duplicate.
  - Dependency convergence (Maven versions alignment) → small audit step at gate.
  - Vulnerability scanning + SBOM → decision **D27** (tooling choice: OWASP dep-check vs Grype vs GitHub-native; SBOM format CycloneDX/SPDX).
- depends_on: [mat-09, user decisions D17, D27]
- touches: [.github/workflows/ci.yml or core/pom.xml (plugin additions — build changes, each gated), plan/external-audit/research/compat-matrix.md]
- inputs: [research/concurrency-contracts-time.md claim V API surface inventory, CHANGELOG.md:8-11, execution-management/sections/15-sdk-integration.md]
- outputs: [API-compat baseline report, vuln scan/SBOM artifacts, compat matrix doc]
- acceptance:
  - Phase gate decomposes into concrete steps; each build/plugin addition is an individual reviewed commit.
  - API-compat gate starts non-blocking (per D17 recommendation) and only becomes required after a baseline is established.
- size: EPIC — decompose at phase gate
- backward-compat impact: build/CI-only changes; the compat gate itself protects backward compat.

### Step mat-11 — P5 Performance program — EPIC (decompose at phase gate)
- id: mat-11
- stage: implementation
- title: EPIC — JMH baselines, allocation/contention profiling, regression thresholds
- goal: Roadmap P5 exit criteria: JMH micro-benchmarks for hot paths (checkpoint(), permit acquisition, progress render, log print), allocation profiling (JFR/async-profiler where feasible), contention profiling on locks identified in research (OUTPUT_LOCK, SERIES_LOCK, POLICY_LOCK, permitGate), and regression thresholds wired into CI or documented manual gates.
- depends_on: [mat-09, user decision D26 (JMH dependency + threshold policy)]
- touches: [new jmh sourceSet or separate module (decision at gate), core/pom.xml, .github/workflows/ci.yml (only if thresholds gate CI)]
- inputs: [research/concurrency-contracts-time.md lock inventory, research/memory-gc-oom.md hot paths, execution-management perf-module (sections 07–09) — coordinate: perf-module owns runtime perf config; JMH owns measurement]
- outputs: [JMH benchmark suite, baseline numbers, profiling reports, threshold config]
- acceptance:
  - Phase gate decomposes; JMH dependency addition is gated on D26 (new dependency in a public repo's build = user decision).
  - Benchmarks target the specific hot paths named above — no speculative benchmarking.
- size: EPIC — decompose at phase gate
- backward-compat impact: none for consumers (test/build scope only); JMH dependency is build-scoped.

### Step mat-12 — P6 Maturity program — EPIC (decompose at phase gate)
- id: mat-12
- stage: docs
- title: EPIC — Engineering Guarantees Registry, docs consistency, reproducible builds, release verification
- goal: Roadmap P6 exit criteria:
  - Engineering Guarantees Registry: a doc mapping each guarantee (exactly-once notifications, ceiling enforcement, fixed-root integrity, cancellation semantics, etc.) to the test(s) proving it — largely assembled from mat-04 matrix + fix-* regression tests.
  - Docs consistency pass → **overlaps doc-* program and fix-12**; mat-12 consumes doc-01..doc-06 outputs (doc-07 cannot exist before mat-12 — it later integrates the guarantees registry, so the edge is doc-07 → mat-12 only).
  - Reproducible builds (locked versions/dependency convergence evidence) → overlaps mat-10 dependency convergence.
  - Release verification → **overlaps execution-management section 17 (verification-publication)** — reference, do not duplicate.
- depends_on: [mat-10, mat-11, doc-06]
- touches: [docs/2.0.0/ or docs/<new-hierarchy>/ (per doc-02 IA decision), plan/external-audit/research/guarantees-registry.md]
- inputs: [mat-04 matrix, sections/01-03, execution-management/sections/17-verification-publication.md]
- outputs: [guarantees registry doc, reproducible-build evidence, release checklist]
- acceptance:
  - Phase gate decomposes; every registry entry links a guarantee → enforcing code → proving test.
  - Exit criterion for the whole maturity program: all P0–P5 exit criteria evidenced in this plan tree's verification log.
- size: EPIC — decompose at phase gate
- backward-compat impact: none (docs/process).
