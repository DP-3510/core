# 01 — Architecture plan & step decomposition (universal-registry)

Decomposes the "Core 2.0 — Universal Registry Architecture, Logging
Interception & Runtime Protection" spec (PLAN.md) into implementer-sized
steps. Stage-1 evidence: `research/stage1-inventory.md`,
`research/dev-defects-verification.md`.

**Spec-stage mapping (PART XIV's 10 stages → waves/steps here):**

| Spec stage | Covered by |
|---|---|
| 1. Inventory/audit | DONE (this planning pass; stage1-inventory.md) — feeds everything |
| 2. Registry API + contracts | ur-01, ur-02 |
| 3. Registry core + Registry of Registries | ur-02, ur-03 |
| 4. Bootstrap-phase definition (§16) | ur-03 |
| 5. Root Registry Protection (LOCK/UNLOCK, atomic, WARNING-only) | ur-04, ur-06 |
| 6. Concurrency model (§20) | ur-09 (+ ur-18 tests) |
| 7. Logging interception (gen/intercept/process/route) | ur-10, ur-11, ur-12 |
| 8. Registry-op logging classes (Part IX) | ur-13 |
| 9. Core self-migration onto universal registry (§11) | ur-05, ur-07, ur-08 |
| 10. Defects DEV-001..004 + testing + docs | ur-14, ur-15, ur-16, ur-17, ur-19, ur-20 |

**Global invariants (apply to EVERY step):**

- WARNING-via-ProcessingResult: every root-registry mutation rejection/transition
  MUST emit `ProcessingResult.error(LogStatus.WARNING, ...)` (or the documented
  equivalent) which is gated by `DebuggingModule.WARNING_OUT_PUT`
  (ProcessingResult.java:240-251). No `System.out`/`System.err` for registry
  events. Direct sink writes are FORBIDDEN on these paths.
- Registry migration is mandatory (spec §11): Core's own registries run ON the
  universal system — no parallel registry left standing after ur-08.
- DP-3510 style: `ProcessingResult<T>` everywhere, plain `new`, no DI, `Int`
  interface suffix, kebab-case module keys, UPPER_SNAKE section comments,
  try/catch→`ProcessingResult.error(LogStatus.EXCEPTION,...)`.
- Branch/workflow: all work on `dev` (public repo rule); no commits to `main`.
- In-flight ki-* files (`ClientsModule`, `NetworkRequestSenderModule`,
  `ModuleManager(Module)`, `ExecutionManagerModule`, `TaskRun*`,
  `ShutdownControllerModule`, secrets loaders) are being changed by the
  parallel external-audit initiative — steps touching them MUST sequence after
  that wave lands or re-verify the diff before editing (noted per-step).

**Wave structure:**

- **Wave A — contracts & core (ur-01→ur-04):** sequential chain; everything
  else depends on the registry existing.
- **Wave B — self-migration (ur-05→ur-08):** sequential (same files);
  ur-07/ur-08 may partially parallel ur-09/ur-10 only where `touches` are
  disjoint — default is sequential to keep review load sane.
- **Wave C — logging interception (ur-10→ur-13):** ur-10 can start once ur-02
  lands (logging SPI doesn't need root protection); ur-11→ur-13 sequential.
- **Wave D — defects/policy/tests/docs (ur-14→ur-20):** ur-14/ur-15/ur-16 are
  independent of each other (different files) but ur-15 waits on the ki-*
  wave; ur-17 needs ur-13; ur-18 needs ur-04+ur-05; ur-19 needs ur-17;
  ur-20 is the terminal gate. (ur-16 was gated on DEV-004 — RESOLVED
  2026-12-16: no backward compatibility required; breaking allowed with
  CHANGELOG + migration notes.)

---

### Step ur-01 — Universal registry contracts (interfaces)

- id: ur-01
- stage: architecture
- title: Define the universal registry API surface (`LxRegistryInt` family)
- goal: Publish the general contracts the spec demands — a registry contract
  (typed+keyed entries, metadata, state), a registry-manager contract
  (registry-of-registries), and a lock-state contract — as `Int`-suffixed
  interfaces under `interfaces/` (exact subpackage decided here, e.g.
  `interfaces/registry/`), plus module-key/state enums. No implementation.
- depends_on: []
- touches: [core/src/main/java/io/github/dp3510/core/interfaces/** (new files only), plan/universal-registry/sections/01-architecture-plan.md (record chosen names)]
- inputs: [research/stage1-inventory.md §1, spec Parts III–V API requirements, dp3510-java-style naming rules]
- outputs: [new `Lx*Int` interfaces + enums; recorded API decision in this file]
- acceptance:
  - Contracts cover: register/get/replace/remove/require by type AND by key;
    entry metadata (id, owner, registered-at, state); per-registry LOCK/UNLOCK
    state query + transition request; registry enumeration for the
    registry-of-registries; bootstrap-phase marker hook (§16).
  - Every mutating method returns `ProcessingResult<...>` per style; no
    implementation classes in this step.
  - Names follow `Int` suffix + kebab/UPPER_SNAKE conventions; DECISION: record
    whether contracts live in `interfaces/registry/` or extend
    `interfaces/modules/` — pick one, justify in one line (D-UR-5).
- size: one interface family (~4-6 files)
- backward-compat impact: additive-only is preferred but NOT required —
  DEV-004 RESOLVED 2026-12-16: breaking changes allowed for Core 2.0; any
  break still needs CHANGELOG + migration note (ur-16/ur-20).

### Step ur-02 — Registry core implementation

- id: ur-02
- stage: architecture
- title: Implement universal registry + Registry Manager + Registry of Registries
- goal: Concrete `*Module` implementations of ur-01 contracts: a per-registry
  store (typed+keyed entries with metadata), a Registry Manager holding the
  registry-of-registries, and the root registry self-registration — all
  `ProcessingResult`-discipline, CHM-backed, with per-registry lock state.
- depends_on: [ur-01]
- touches: [core/src/main/java/io/github/dp3510/core/** (new registry package, e.g. `registry/`), core/src/test/java/** (new tests)]
- inputs: [ur-01 contracts, stage1-inventory §1.2 (ModuleManagerModule as reference impl), §3 concurrency table]
- outputs: [registry impl modules + unit tests: CRUD, require-type-check, lock/unlock transitions, registry enumeration]
- acceptance:
  - `mvn -B -ntp -f core/pom.xml test` green incl. new tests.
  - Lock/unlock transitions are atomic per registry (single monitor or CHM +
    state atomic — implementer picks, reviewer verifies against §3 gap notes).
  - Every rejected mutation logs via `ProcessingResult.error` with the
    correct LogStatus; WARNING paths respect `WARNING_OUT_PUT` gating
    (verified by a test toggling `DebuggingModule.WARNING_OUT_PUT`).
- size: one package, ~3-5 classes + tests
- backward-compat impact: none (new code, not yet wired).

### Step ur-03 — Bootstrap-phase definition (§16) + integration point

- id: ur-03
- stage: architecture
- title: Define and enforce the bootstrap phase
- goal: Formalize spec §16: an explicit bootstrap window during which root
  registries accept writes; on bootstrap completion the phase closes and the
  root registry transitions toward LOCKED. Wire the phase boundary into the
  real startup sequence (`CoreStarterModule`/`CoreStarter` processing order).
- depends_on: [ur-02]
- touches: [core/src/main/java/io/github/dp3510/core/core/CoreStarterModule.java, core/src/main/java/io/github/dp3510/core/registry/** (or chosen package), core/src/test/java/**]
- inputs: [ur-02 impl, CoreStarterModule current bootstrap order (read first — in-flight ki changes may touch it), spec §16]
- outputs: [bootstrap-phase state on the registry manager; `completeBootstrap()`-style transition invoked at the correct point in starter processing; tests proving post-bootstrap mutation policy hooks fire]
- acceptance:
  - Bootstrap state is observable (query API) and transitions exactly once;
    double-completion is rejected with WARNING via ProcessingResult.
  - The bootstrap boundary is placed AFTER all seedDefaults/fixed-root stores
    and BEFORE user/upper-layer module registration completes — verified by a
    test asserting phase value at each startup milestone.
  - No behavior change for consumers until ur-04 locks the root.
- size: one focused change + tests
- backward-compat impact: none observable yet (phase is internal until ur-04).

### Step ur-04 — Root Registry Protection (LOCK/UNLOCK + atomic transitions)

- id: ur-04
- stage: architecture
- title: Root Registry Protection — LOCKED default, atomic transitions, WARNING-only events
- goal: After bootstrap the root registry is LOCKED by default; mutations
  require explicit UNLOCK→mutate→LOCK transitions that are atomic; every
  rejected or transitioned root op emits WARNING-class events ONLY through
  ProcessingResult (WARNING_OUT_PUT-gated). Per-registry LOCK/UNLOCK for
  non-root registries per spec Parts III–V.
- depends_on: [ur-03]
- touches: [registry impl package, core/src/test/java/**]
- inputs: [ur-03 bootstrap boundary, spec Parts III–V + WARNING-integration requirements, stage1-inventory §2.1 (WARNING_OUT_PUT path)]
- outputs: [lock-state machine on registries; atomic transition API; WARNING event emission on every root-modification attempt; tests: locked-rejection, unlock-mutate-relock atomicity under threads]
- acceptance:
  - Attempted mutation on LOCKED root returns error + emits exactly one
    WARNING ProcessingResult (test asserts via LogStatus/suppression flags).
  - Transition UNLOCK→write→LOCK is atomic — no interleaving observer can see
    a half-transition (concurrency test, feeds mat-07-style evidence).
  - UNLOCK itself is a privileged/bootstrap-scoped operation — document who may
    call it; test proves non-privileged path rejected.
- size: one security boundary + tests
- backward-compat impact: none until wired (ur-05); DECISION: whether
  UNLOCK requires a token/guard object — record choice here.
- **DECISION (ur-04, implemented):** UNLOCK privilege = capability token.
  `RegistryUnlockToken` (impl package `core.registry`, package-private
  constructor) is minted only by `RegistryManagerModule.issueUnlockToken`
  — deliberately absent from `LxRegistryManagerInt` — and reaches the
  composition root via `RegistryBootstrapModule.issueRootUnlockToken`.
  Root `requestUnlock()`/`mutateUnlocked` require a token bound to the
  registry id; non-root registries keep the unprivileged contract
  transition (their locks are consumer-owned coordination, not the D-UR-2
  boundary). Atomicity = `RegistryMutationBatch` + `mutateUnlocked`:
  UNLOCK->ops->restore under one MUTATION_LOCK hold, all-or-nothing via
  snapshots; manager root-unregister TOCTOU closed by `lockIfUnlocked()`.
  Root lock/unlock transitions and root batch mutations report
  LogStatus.WARNING (security events) instead of INFO.
  Enforcement caveat (review-ur-04 F3): D-UR-2 is "explicit UNLOCK +
  WARNING audit", NOT prevention — token minting is capability-by-
  obscurity consistent with the `storeFixedRootModule` trust precedent;
  any in-process caller holding the concrete classes can mint and consume
  a token, and the WARNING events are the only audit trail. ur-09's
  concurrency-model document must carry this caveat.

### Step ur-05 — Migrate ModuleManagerModule onto the universal registry (§11)

- id: ur-05
- stage: migration
- title: ModuleManagerModule/BuilderRegistry/ModuleFactoryRegistry run ON the universal system
- goal: The existing module registry becomes a universal-registry instance
  (or thin adapter over one): TYPED_MODULES/ADDITIONAL_MODULES semantics,
  fixed-root keys, seedDefaults, requireModule type-checks — all preserved —
  but storage/locking/metadata delegated to ur-02 machinery. `ModuleManager`
  facade signatures unchanged.
- depends_on: [ur-04]
- touches: [core/ModuleManagerModule.java, core/BuilderRegistry.java, core/ModuleFactoryRegistry.java, core/ModuleManager.java, interfaces/modules/LxModuleRegistryInt.java (only if contract must extend — prefer NOT), core/src/test/java/**]
- inputs: [ur-02/ur-04 impl, stage1-inventory §1.1-1.4, existing ModuleManagerModuleTest/ModuleManagerRuntimeTest]
- outputs: [migrated registry internals; all existing registry tests green unchanged or minimally adapted]
- acceptance:
  - `mvn -B -ntp -f core/pom.xml test` green; ModuleManagerRuntimeTest,
    ModuleManagerModuleTest, CoreStarterSeededModulesTest (in-flight) pass.
  - Every former fixed-root store path now records entry metadata + emits
    registry-op log events through the ur-13 channel IF landed, else plain
    ProcessingResult (sequence note: ur-13 may land after — keep emission
    behind the logging SPI so order doesn't matter).
  - `resetForTests()` (in-flight) still works post-migration.
- size: one migration of 3-4 files — largest single step; if review finds it
  too big, split keyed-vs-typed migration into ur-05a/05b (escalate).
- backward-compat impact: internal only IF public signatures preserved —
  DEV-004 RESOLVED (breaks allowed, documented); flag any
  `LxModuleRegistryInt` signature change for the ur-16 break inventory.

### Step ur-06 — DEV-002 closure: fixed-root pair table + atomic dual-entry store

- id: ur-06
- stage: defects
- title: Fixed-root type↔key correspondence + atomic typed+keyed write
- goal: Replace the two independent membership checks with a declared
  fixed-root PAIR table (type ↔ key ↔ bootstrap owner); `storeFixedRootModule`
  validates the pair AND writes both entries atomically (single lock or
  combined entry — implementer's choice recorded in code comment).
- depends_on: [ur-05]
- touches: [core/ModuleManagerModule.java, core/ModuleManager.java (call sites only if signatures change), core/src/test/java/**]
- inputs: [research/dev-defects-verification.md DEV-002, ur-05 migrated store]
- outputs: [pair table; correspondence validation; atomic store; regression tests: mismatched pair rejected, null rejected, concurrent store→read sees both-or-neither]
- acceptance:
  - `storeFixedRootModule(TerminalModule.class, NETWORK_REQUEST_SENDER_KEY, m)`
    rejected with WARNING (new test).
  - All four legitimate pairs still store successfully (existing call sites
    unmodified).
  - Atomicity test: N threads store+read fixed roots; no observer sees typed
    entry without keyed entry.
- size: small, one file + tests
- backward-compat impact: tightening validation only — previously-accepted
  INVALID pairs now rejected (behavior change, desirable); DECISION: none
  beyond ur-16 policy.

### Step ur-07 — Migrate secondary registries: terminal commands + secrets store

- id: ur-07
- stage: migration
- title: Terminal command registry and SecretManagerModule onto universal registry
- goal: `TerminalModule.COMMAND_PER_CLASS_MAP` command registrations and
  `SecretManagerModule.SECRETS` become universal-registry-backed stores (own
  sub-registries with their own lock domains), keeping public APIs
  (`placeCommand`/`replaceCommand`, `LxSecretStoreInt`) identical.
- depends_on: [ur-05]
- touches: [terminal/TerminalModule.java, secrets/SecretManagerModule.java, core/src/test/java/**]
- inputs: [ur-05 registry API, stage1-inventory §1.5, §1.8]
- outputs: [migrated stores; tests for command place/replace and secret
  put/get/remove/zeroing discipline still green]
- acceptance:
  - Secret array copy/zero-on-replace discipline preserved (existing tests +
    a concurrency test under parallel put/remove).
  - Terminal place/replace semantics + `$ help` override path unchanged.
  - Each migrated store is registered in the registry-of-registries with
    correct owner/metadata.
- size: two stores, one step — split into ur-07a/07b if review prefers.
- backward-compat impact: none if APIs preserved.
- NOTE: TerminalModule/SecretManagerModule are NOT in the ki-* in-flight set
  — safe to schedule early in Wave B.

### Step ur-08 — Migrate execution + perf registries onto universal registry

- id: ur-08
- stage: migration
- title: Execution bookkeeping and perf-metric series registries onto universal registry
- goal: `ExecutionSchedulerModule` bookkeeping maps, `ExecutionManagerModule`
  workload/run registries, `ExecutionWorkerPoolModule.ownerTokens`,
  `PerfMetricsRegistryModule.SERIES`, `ExecutionMetricsRegistryModule.
  seriesByScope`, progress-session registry (TerminalProgressControllerModule.
  SESSIONS) evaluated for universal-registry adoption — migrate what is a
  true named registry; document (in code + plan) what stays a concurrency
  structure (CHM+locks are correct for hot paths and are NOT registries in the
  spec's sense).
- depends_on: [ur-05, ur-07]
- touches: [execution/ExecutionSchedulerModule.java, execution/ExecutionManagerModule.java, execution/ExecutionWorkerPoolModule.java, modules/perf/PerfMetricsRegistryModule.java, execution/ExecutionMetricsRegistryModule.java, tools/progress/TerminalProgressControllerModule.java, core/src/test/java/**]
- inputs: [ur-05 API, stage1-inventory §1.6-1.9, spec §11 registry inventory requirement]
- outputs: [migrated stores where applicable + a written disposition table in
  this file or research/: every inventory §1 mechanism → MIGRATED / ADAPTED /
  NOT-A-REGISTRY(reason)]
- acceptance:
  - Disposition table covers 100% of stage1-inventory §1 entries.
  - All execution/perf/progress tests green (`mvn test`); no hot-path
    regression — SERIES_LOCK/HISTORY_LOCK/CONTROLLER_LOCK discipline preserved
    or formally replaced (document which).
  - **SEQUENCING HAZARD:** ExecutionManagerModule + ExecutionWorkerPoolModule
    carry in-flight ki-* changes — this step MUST run after that wave merges
    to dev, or rebase onto it; do not edit stale copies.
- size: the largest migration step — explicitly allowed to split per-store
  (ur-08a scheduler+manager, ur-08b worker-pool+metrics, ur-08c progress
  sessions) at implementation planning if review objects.
- backward-compat impact: internal; SPIs unchanged.

### Step ur-09 — Concurrency model documentation (§20)

- id: ur-09
- stage: architecture
- title: Per-level concurrency model — documented and pinned
- goal: Produce the spec §20 deliverable: a documented concurrency contract
  per level (registry mgmt / module registry / invocation / lifecycle /
  logging / execution) stating locks, happens-before edges, and forbidden
  patterns — as a durable doc artifact plus a short pointer in code where a
  lock discipline already exists as comments (LogOutputModule:15-23,
  ExecutionWorkerPoolModule:326, PerfMetricsRegistryModule:59).
- depends_on: [ur-04, ur-05] (documents the FINAL model, not the interim one)
- touches: [plan/universal-registry/research/concurrency-model.md (new), docs/ hand-off note for doc-* program, optionally comment-only edits in touched lock sites]
- inputs: [stage1-inventory §3 table, ur-02..ur-08 final lock choices, ur-04 D-UR-2 enforcement caveat (capability-by-obscurity + WARNING audit — not prevention; see ur-04 DECISION record)]
- outputs: [concurrency-model.md — per-level: lock objects, ordering rules,
  atomicity guarantees, known non-atomic edges (e.g. pre-ur-06 fixed-root
  dual-put if any remain), test pointers]
- acceptance:
  - Every §3 inventory row has a documented verdict: KEEP / REPLACE / NEW.
  - Lock-ordering rules written explicitly (OUTPUT_LOCK vs caller locks;
    ModuleManager monitor vs registry locks — deadlock analysis).
  - Feeds ur-18 test plan and doc-* program (reference, don't duplicate
    doc-03's page — this artifact is the source they consume).
- size: one research/doc artifact
- backward-compat impact: none.

### Step ur-10 — Logging event model + interception SPI

- id: ur-10
- stage: logging
- title: Log event contracts — generation / interception / processing / routing separation
- goal: Define the spec Part VII–VIII model as contracts: a structured log
  event type (status, message, timestamp, caller context, payload refs —
  richer than today's flattened string), an interception contract, a
  processing contract, and a routing contract; plus the channel inventory
  doc (stage1-inventory §2 becomes the canonical channel catalog).
- depends_on: [ur-02] (routing table may live in a registry — needs ur-02 API;
  does NOT need ur-04..ur-08)
- touches: [core/src/main/java/io/github/dp3510/core/interfaces/logging/** (new Int files), core/src/main/java/io/github/dp3510/core/tools/debugging/** (new event model files), plan/universal-registry/research/log-channel-inventory.md (canonicalized from stage1-inventory §2)]
- inputs: [stage1-inventory §2, spec Parts VII–X, LxLogSinkInt/LxLoggerInt current shapes]
- outputs: [new `Lx*Int` contracts + `LogEvent`-style model class(es);
  channel inventory artifact]
- acceptance:
  - Contracts separate the four concerns (generate/intercept/process/route)
    into distinct interfaces — no single god-interface.
  - Event model carries LogStatus + success + timestamp + message + optional
    data/stackTrace refs WITHOUT formatting (formatting moves to routing).
  - Channel inventory lists every §2 channel with interception verdict:
    INTERCEPTABLE-NOW / NEEDS-UR-11 / STREAM-LEVEL-ONLY / FORBIDDEN.
- size: one contract family + one doc
- backward-compat impact: additive interfaces only — breaks permitted per
  resolved DEV-004; record any in ur-16 break inventory.
- **DECISION (ur-10, implemented):** contracts live in the existing
  `interfaces/logging/` subpackage (D-UR-5 precedent — logging contracts
  already reside there; no new subpackage needed). Event model = concrete
  generic `LogEvent<T>` in `tools/debugging/` (mirrors `audit/LogEntry`
  precedent — immutable, unformatted, payload refs). Four stage contracts:
  `LxLogEventGeneratorInt` (generation), `LxLogInterceptorInt`
  (interception — error result drops the event), `LxLogProcessorInt`
  (processing — policy/gating, error result suppresses), `LxLogRouterInt`
  (routing — owns formatting + `routeKey`→`LxLogSinkInt` bindings; table
  MAY be registry-backed per depends_on note). Channel catalog:
  `research/log-channel-inventory.md`.

### Step ur-11 — Rewire LogOutputModule through the interception pipeline

- id: ur-11
- stage: logging
- title: ProcessingResult emission routed through interception → processing → routing
- goal: `ProcessingResult.printOutput` feeds a `LogEvent` into the pipeline
  instead of calling `LogOutputModule.print` with a pre-flattened string;
  sinks become routers; ALL existing guarantees preserved: OUTPUT_LOCK
  serialization, per-status console/file gating (WARNING_OUT_PUT etc.),
  stream-failure reporter bypass, dataOutput formatting, quiet fabrics.
- depends_on: [ur-10, ur-05] (sink/router registrations likely live in the
  migrated registry — sequence after ur-05 to avoid double migration)
- touches: [tools/debugging/ProcessingResult.java, tools/debugging/LogOutputModule.java, tools/debugging/ConsoleLogSinkModule.java, tools/debugging/FileLogSinkModule.java, tools/debugging/FileLoggingControllerModule.java, core/src/test/java/**]
- inputs: [ur-10 contracts, stage1-inventory §2.1-2.3, LogOutputModule lock-order comment :15-23]
- outputs: [pipeline-wired emission; existing logging tests green; new tests:
  event reaches router with metadata intact, WARNING gating still honored,
  file-sink failure still bypasses via reporter thread]
- acceptance:
  - Byte-identical console/file output for a representative log corpus
    (golden-output test or diff harness — implementer picks cheapest).
  - `printStreamFailure` path still bypasses ProcessingResult (deadlock rule
    preserved — test or code-review checklist item).
  - `successWithoutOutput`/`errorWithoutOutput` still emit nothing.
- size: one pipeline rewire across ~5 files — split sink-vs-router if needed.
- backward-compat impact: internal; `LxLoggerInt`/`LxLogSinkInt` signature
  changes permitted per resolved DEV-004 — record in ur-16 break inventory.

### Step ur-12 — Direct System.out/err channel disposition

- id: ur-12
- stage: logging
- title: Classify and migrate the 41 direct System.* sites
- goal: Apply the ur-10 channel inventory verdicts: interactive prompts and
  ANSI progress output stay stream-level (documented); any site that is
  actually a log event migrates to ProcessingResult/LogOutputModule; the
  capture-wrapper contract (TerminalSessionCaptureControllerModule) documented
  as the stream-level interception mechanism.
- depends_on: [ur-11]
- touches: [the 13 files from stage1-inventory §2.4 table — mostly terminal/available_commands + tools/progress + tools/debugging; core/src/test/java/**]
- inputs: [stage1-inventory §2.4 table, ur-10 channel inventory]
- outputs: [migrated call sites OR a written STREAM-LEVEL-ONLY justification
  per remaining site; updated channel inventory with final dispositions]
- acceptance:
  - Every one of the 41 sites has a recorded disposition (MIGRATED /
    STREAM-LEVEL-ONLY(reason) / SINK-INTERNAL) in the inventory artifact.
  - No new direct System.* usage introduced; `mvn test` green.
- size: mechanical sweep, ~13 files — one pass.
- backward-compat impact: none (output text unchanged where kept).

### Step ur-13 — Registry-operation logging classes (Part IX)

- id: ur-13
- stage: logging
- title: Structured registry-operation log events
- goal: Every registry mutation (register/replace/remove/lock/unlock/root
  transition/denied-mutation) emits a structured registry-op event through the
  ur-11 pipeline — dedicated event class/formatter per spec Part IX so
  operators can audit registry changes distinctly from routine INFO noise.
- depends_on: [ur-11, ur-05] (events emitted from migrated registry paths)
- touches: [registry impl package, tools/debugging/** (event/formatter if needed), core/src/test/java/**]
- inputs: [ur-10 event model, ur-05/ur-04 mutation paths, spec Part IX event classes]
- outputs: [registry-op event type(s) + emission on every mutation path;
  tests asserting event content per operation class]
- acceptance:
  - 100% of registry mutation entry points emit exactly one event (test
    enumerates the API surface).
  - Denied mutations on LOCKED registries emit WARNING-status events gated by
    WARNING_OUT_PUT — verified by toggle test.
  - Events carry registry id + entry key/type + operation + outcome.
- size: one event family + emission wiring
- backward-compat impact: additive log volume on registry ops only (rare
  paths) — note in CHANGELOG at publication.

### Step ur-14 — DEV-001 regression evidence

- id: ur-14
- stage: defects
- title: Pin DEV-001 partial-submission behavior with regression tests
- goal: Dev-defects verdict is ALREADY-FIXED (research/dev-defects-verification.md);
  this step adds the missing explicit regression coverage so the behavior
  cannot silently regress — partial dispatch → WARNING + listener aggregation;
  zero dispatch → failAllTaskRuns; per-slot dispatch rejection → terminal
  FAILED notification exactly once.
- depends_on: [] (tests only; independent of registry work — may run parallel
  to Wave A/B; NOTE in-flight ki-02 D1/D2 changes TaskRun/ExecutionManager —
  sequence after that wave or rebase)
- touches: [core/src/test/java/io/github/dp3510/core/execution/** (new test class(es))]
- inputs: [dev-defects-verification.md DEV-001, ExecutionManagerModule:458-468, TaskRunExecutionSupport, mat-04 gap list if available]
- outputs: [regression tests for the three DEV-001 paths; verdict recorded]
- acceptance:
  - Tests fail if: schedule-failure with partial dispatch stops aggregating,
    or a rejected submit loses its terminal notification.
  - Deterministic (no sleeps where avoidable — use latches/awaitTermination
    patterns already in ExecutionEngineIntegrationTest).
- size: one test class
- backward-compat impact: none.
- OVERLAP NOTE: extends mat-07's concurrency-test scope — reference mat-04
  matrix row for execution dispatch; do not duplicate mat-07's own new tests.

### Step ur-15 — DEV-003 aggregate HTTP response-body budget

- id: ur-15
- stage: defects
- title: Global in-flight response-body byte budget
- goal: Add an aggregate cap across ALL concurrent `HttpResponseBodyReaderModule`
  instances: a shared byte reservation (AtomicLong acquire/release around the
  read loop) with a configurable ceiling — per-response cap stays as the
  per-request bound; the aggregate budget bounds total buffered memory.
- depends_on: [ur-08 OR external-audit ki-* wave landing — file-overlap gate]
- touches: [tools/network/HttpResponseBodyReaderModule.java, tools/network/NetworkRequestSenderModule.java, modules/ClientsModule.java, builders/clients/** or builders/env/** (config knob), core/src/test/java/**]
- inputs: [dev-defects-verification.md DEV-003, ClientsModule HTTP_RESPONSE_MAX_BODY_BYTES pattern :13,:31]
- outputs: [aggregate budget mechanism + `HTTP_RESPONSE_AGGREGATE_MAX_BODY_BYTES`-style knob with safe default; tests: N concurrent readers exceeding aggregate → later ones rejected/deferred with WARNING via ProcessingResult]
- acceptance:
  - Sum of concurrently buffered bodies never exceeds the aggregate ceiling
    (concurrency test with latch-synchronized readers).
  - Rejection path logs WARNING via ProcessingResult (WARNING_OUT_PUT-gated),
    returns clean error — no exception escape, stream still closed.
  - Default preserves current behavior ceiling-wise (document chosen default).
- size: one mechanism + config knob + tests
- backward-compat impact: new optional config field (default = unlimited or
  generous bound — DECISION D-UR-4 still open; document chosen default).
- HAZARD: ClientsModule/NetworkRequestSenderModule/CustomHttpClientBuilder/
  ClientsModuleBuilder are ALL in-flight-modified — do not start until ki-*
  lands on dev.

### Step ur-16 — DEV-004 backward-compatibility policy (RESOLVED — implement the decision)

- id: ur-16
- stage: policy
- title: Adopt the resolved no-BC policy + break/migration inventory
- goal: DEV-004 RESOLVED 2026-12-16 (STATUS.md evidence log): NO backward
  compatibility required for Core 2.0 — breaking changes allowed, still
  documented in CHANGELOG + migration notes. This step implements the policy:
  record it durably, keep the in-flight japicmp baseline as DIFF-TRACKING
  (report-only, not a merge gate), and produce the break/migration inventory
  covering the universal-registry surface itself (renamed/moved/removed
  types, signature changes vs 2.0.0-beta-01).
- depends_on: [ur-13] (inventory needs the final surface; independent of
  ur-14/ur-15)
- touches: [CHANGELOG.md, core/japicmp-baseline.sh + core/pom.xml japicmp config (report-only profile), plan/universal-registry/research/break-inventory.md, docs hand-off for migration notes]
- inputs: [dev-defects-verification.md DEV-004 (resolved), STATUS.md evidence log, in-flight core/japicmp-baseline.sh, commit 384e1b9 break precedent]
- outputs: [policy recorded in PLAN.md/STATUS.md; japicmp report-only wiring;
  break-inventory.md listing every universal-registry-era API break with its
  CHANGELOG/migration-note text]
- acceptance:
  - Policy text committed; every ur-* step's backward-compat field re-checked
    against it (breaks allowed → fields become "document the break" obligations).
  - japicmp produces a report (not a gate) — `mvn -f core/pom.xml verify`
    stays green regardless of API diff.
  - break-inventory.md covers 100% of new/changed public types in
    interfaces/** touched by ur-01..ur-13.
- size: small
- backward-compat impact: defines it — breaks permitted per user decision.

### Step ur-17 — Function inventory + test-evidence extension (Part XI)

- id: ur-17
- stage: verification
- title: Extend mat-02/mat-04 coverage to the universal-registry surface
- goal: The spec's function-inventory + comprehensive-test-evidence demand is
  ALREADY owned by external-audit mat-02 (inventory), mat-04 (traceability),
  mat-05 (coverage), mat-07/08/09 (test programs) — this step EXTENDS those
  artifacts with the new ur-* surface rather than duplicating them: new
  registry/logging contracts get inventory rows, traceability rows, and
  coverage measurement.
- depends_on: [ur-13, mat-02, mat-04] (mat-* are external-audit steps —
  coordinate ordering; if mat-02 hasn't run, this step produces the ur-*
  inventory delta that mat-02 later merges — record which mode applies)
- touches: [plan/external-audit/research/feature-inventory.md + feature-test-matrix.md (additive rows — COORDINATE with external-audit owner), plan/universal-registry/research/ur-test-evidence.md]
- inputs: [ur-01..ur-13 delivered surface, mat-02/mat-04 formats]
- outputs: [ur-test-evidence.md: new public contracts → owning tests →
  coverage status; delta rows ready for mat-* merge]
- acceptance:
  - 100% of new `Lx*Int` contracts and registry public methods appear with
    test-class mappings.
  - Uncovered items listed as explicit gaps (feed back as new steps, not
    silent debt).
- size: one research artifact + matrix delta
- backward-compat impact: none.
- DECISION RECORDED: function-inventory requirement EXTENDS mat-02/mat-04 —
  does not replace them (single inventory of record stays in external-audit).

### Step ur-18 — Concurrency test wave for registry + logging

- id: ur-18
- stage: verification
- title: Deterministic concurrency tests: lock/unlock, root transitions, log pipeline
- goal: Test evidence for the new concurrency surfaces — parallel
  register/remove on unlocked registries, LOCKED-mutation rejection under
  threads, UNLOCK→mutate→LOCK atomicity (no torn observation), sink/router
  swap during active logging, registry-op event exactly-once under parallel
  mutations.
- depends_on: [ur-04, ur-05, ur-11, ur-13]
- touches: [core/src/test/java/** (new test classes)]
- inputs: [ur-09 concurrency-model.md (lock inventory to test), mat-07 patterns (ExecutionWorkerPoolAndSchedulerTest, ModuleManagerRuntimeTest)]
- outputs: [concurrency test classes; results recorded in ur-test-evidence]
- acceptance:
  - Each documented lock/atomicity guarantee in concurrency-model.md has ≥1
    test or an explicit N/A verdict.
  - Tests deterministic — bounded latches/timeouts, no flaky sleeps
    (follow existing test patterns).
  - Feeds mat-07 gap list rather than duplicating it — reference, don't
    re-cover mat-07's assigned items.
- size: 1-3 test classes
- backward-compat impact: none.

### Step ur-19 — Documentation + Mermaid (Part XIII)

- id: ur-19
- stage: docs
- title: Universal-registry architecture docs + diagrams
- goal: Spec Part XIII deliverables scoped to THIS initiative's surface:
  architecture overview, registry lifecycle/state diagrams, logging pipeline
  diagram, concurrency-model summary — Mermaid + prose, handed to the doc-*
  program's IA/template (doc-02) rather than inventing a parallel docs tree.
- depends_on: [ur-17, doc-02 (IA/template — external-audit; if not landed,
  produce content in plan/universal-registry/docs-draft/ for later merge)]
- touches: [docs/** (only after doc-02 IA lands — otherwise plan/universal-registry/docs-draft/), plan/universal-registry/research/diagrams.md]
- inputs: [ur-09 concurrency-model.md, stage1-inventory, ur-test-evidence.md, doc-* program outputs]
- outputs: [mermaid diagrams + doc drafts for: universal registry architecture,
  registry state machine (UNLOCKED/LOCKED/bootstrap), logging interception
  pipeline, module migration map]
- acceptance:
  - Every diagram verified against implemented code (file:line anchors in the
    draft).
  - No duplication of doc-03's per-subsystem pages — this step supplies the
    universal-registry SUBSYSTEM content; placement follows doc-02 IA.
- size: one docs step
- backward-compat impact: none.

### Step ur-20 — Acceptance sweep + publication prep (Part XV)

- id: ur-20
- stage: verification
- title: Spec Part XV acceptance criteria verification + release notes
- goal: Final gate: verify every Part XV acceptance criterion has evidence;
  full `mvn -B -ntp -f core/pom.xml clean verify` green on dev; CHANGELOG +
  docs pointers updated; publication plan (dev → CI green → main per repo
  rule) recorded — actual push/merge ONLY on explicit user request.
- depends_on: [ur-14, ur-15, ur-16, ur-17, ur-18, ur-19, ur-08]
- touches: [CHANGELOG.md, docs/2.0.0/ (behavior-change notes per fix-12 convention), plan/universal-registry/STATUS.md, core/src/test/java/** (only if sweep finds gaps — escalate first)]
- inputs: [all ur-* outputs, spec Part XV criteria, PLAN.md overlap map]
- outputs: [acceptance-evidence.md mapping each Part XV criterion → proof;
  changelog entries; publication checklist]
- acceptance:
  - Every Part XV criterion has a linked artifact/test/doc — none "claimed"
    without evidence.
  - `clean verify` green; japicmp report (ur-16) generated, not gating.
  - All DECISION NEEDED items resolved or explicitly deferred-with-rationale.
- size: one verification pass
- backward-compat impact: publication itself deferred to explicit user request
  (pipeline Close stage / pub-* convention).

---

## DECISION NEEDED (consolidated)

| # | Decision | Blocking step | Recommendation |
|---|---|---|---|
| D-UR-1 | ~~DEV-004 compat policy~~ **RESOLVED 2026-12-16**: no BC required; breaks allowed + CHANGELOG/migration notes (implemented by ur-16) | ur-16 | decided by user |
| D-UR-2 | UNLOCK privilege model for root registry | ur-04 design detail | **RESOLVED 2026-12-16 (user)**: bootstrap unlocks availability; protection has NO exceptions — every root modification requires explicit UNLOCK first |
| D-UR-3 | ur-08 split | ur-08 planning | **RESOLVED 2026-12-16 (user)**: SPLIT approved — decompose ur-08 into per-store steps (ur-08a/b/c…) following planner recommendation |
| D-UR-4 | Aggregate HTTP budget default | ur-15 | **RESOLVED 2026-12-16 (user)**: default 1 GiB aggregate, MUST be configurable via env |
| D-UR-5 | contracts package location | ur-01 | **RESOLVED 2026-12-16 (user)**: "go ahead" — new `interfaces/registry/` subpackage per planner recommendation |

## Open questions / assumptions

- Spec full text was summarized in PLAN.md; exact Part-numbered requirements
  (esp. Part IX event class list, Part XV criterion wording) should be
  re-verified against the source doc at ur-10/ur-13/ur-20 implementation time —
  step acceptance criteria are written to the summary's fidelity.
- mat-02/mat-04/doc-02 are external-audit steps possibly not yet executed;
  ur-17/ur-19 define a fallback mode (produce initiative-local artifacts for
  later merge) so they are not hard-blocked.
- In-flight ki-* wave MUST land before ur-08/ur-15 touch
  ExecutionManagerModule/ClientsModule/NetworkRequestSenderModule — tracked
  as a sequencing hazard, not a code dependency.
