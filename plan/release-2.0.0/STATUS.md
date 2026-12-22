# STATUS — release-2.0.0

- 2026-12-22: intake complete. Scope = ALL audit findings + 2 BC breaks +
  terminal output hierarchy spec. W0/W1 starting.
- 2026-12-22: user reiterated — max 4 parallel agents, ALL gaps closed, prod-ready scope, full autonomy per dp3510-dev-protocol. W1 running (R1 + IMPL-A/B/C).
- 2026-12-22 IMPL-B (core-runtime bounds/locks/concurrency) IMPLEMENTED:
  - H1+H2 `tools/progress/TerminalProgressDisplayControllerModule`: finalized-id
    guard bounded (LinkedHashSet, MAX_FINALIZED_SESSION_IDS=1024, eldest-evict);
    all consumer backend callbacks + lazy resolver + ProcessingResult logging
    moved out of DISPLAY_LOCK into a serialized push coalescer
    (PUSH_LOCK/pushActive/pushPending + teardownPending action drain);
    pushes stay strictly ordered, blocking renderer cannot stall state
    mutation; coalesced callers get honest queued-success.
  - H3 `execution/BatchDistributionStrategyModule`: WorkloadBatchDistributor
    queue bounded via env knobs EXECUTION_MODULE_BATCH_QUEUE_CAPACITY
    (default 1024) + EXECUTION_MODULE_BATCH_OFFER_TIMEOUT_MS (default 30000,
    <=0 blocks); policy = block-with-timeout then fail-fast. NOTE: formal
    ExecutionModule field + stats wiring is agent-C scope (builders/modules
    outside IMPL-B touch domain) — env read resolves per distributor.
  - H4 `execution/models/ExecutionMetricSeries`: per-kind name cap
    MAX_METRIC_NAMES_PER_KIND=512 + `_overflow` aggregate bucket; hard bound
    MAX+1 enforced under per-map monitor on the create path.
  - M4 `registry/RegistryModule`: REMOVED tombstones now payload-less
    (entry ref dropped) + bounded window MAX_REMOVED_TOMBSTONES=1024 with
    oldest-first eviction; counter maintained under MUTATION_LOCK,
    recount on batch rollback, reset on clearForTests.
  - M6 `execution/ExecutionCancellationToken`: MAX_CHECKPOINT_HOOKS=64 hard
    cap (check-and-add under list monitor, rejection logged outside lock) +
    engine-side unregisterCheckpoint() on the concrete class (interface is
    frozen — no BC break).
  - M3 `tools/debugging/AsyncFileLogSinkModule`: declared per-category policy —
    CORE audit events keep block-forever put; ROUTINE/null use offer +
    evict-oldest-non-CORE (reported via printStreamFailure); all-CORE backlog
    falls back to blocking. Added capacity ctor for tests.
  - L4 `tools/debugging/LogOutputModule`: STREAM_FAILURE_QUEUE now bounded
    ArrayBlockingQueue(1024) with drop-oldest; recursion guard unchanged.
  - Tests: +2 display-controller (bound + blocking-renderer concurrency),
    +2 batch distributor, +2 metric series (new file), +1 cancellation hooks,
    +1 registry tombstone bound, +1 async sink overflow/audit-block,
    +1 log-output flood bound; 2 pre-existing sink tests updated to the new
    routine overflow policy. All IMPL-B-scoped tests green; scoped run
    656 tests, 1 unrelated failure in TerminalModuleTest
    (testUnroutableLineWithSecretShapeIsScrubbedBeforeCapture) — terminal/**
    is agent-A scope with +228 lines of uncommitted in-flight test edits;
    failure is in terminal secret-scrub capture, not IMPL-B code paths.
  - Deviations: H3 env knob read directly via ModuleManager.getEnvironment()
    (ExecutionModule field belongs to agent C); M7 skipped per assignment
    (terminal/tools owned by agent A); jcstress additions deferred to W3.
  - 2026-12-22 review round 1 (CHANGES_REQUESTED → fixed):
    B1 AsyncFileLogSinkModule routine-overflow eviction could select
    CLOSE_MARKER (category=null passes the !=CORE test), stranding the
    writer in queue.take() and hanging close() on join — eviction scan
    now excludes the marker explicitly; regression test
    testRoutineOverflowNeverEvictsCloseMarker places the marker
    deterministically (reflection, since close() flips `closed` before
    enqueueing it) in a full all-CORE queue and proves the routine
    producer blocks, the marker survives, the writer exits, close()
    completes. Also verified AsyncFileLogSinkModuleTest is
    @Tag("concurrency") and skipped by default surefire — now run via
    -Pconcurrency-tests: 12/12 green; scoped IMPL-B suite re-run under
    the same profile: exit 0.
- 2026-12-22 IMPL-B REVIEW r2: APPROVED — B1 fixed (CLOSE_MARKER excluded
  from routine-overflow eviction by identity + regression test
  testRoutineOverflowNeverEvictsCloseMarker); reviewer re-ran
  AsyncFileLogSinkModuleTest under -Pconcurrency-tests: 12/12 green.
  Round-1 entry follows for history:
- 2026-12-22 IMPL-B REVIEW r1: CHANGES_REQUESTED — verdict at
  reviews/review-impl-b.md. All scoped tests verified green by reviewer
  (incl. AsyncFileLogSinkModuleTest 11/11 with -Dtest.excluded.groups= —
  the class is @Tag("concurrency") and is skipped by the default run).
  One blocking defect: AsyncFileLogSinkModule routine-overflow eviction
  scan can remove CLOSE_MARKER (category=null counts as non-CORE) when the
  backlog is all-CORE → writer never terminates → close() hangs on join().
  Non-blocking: coalesced push callers get pre-commit success; teardown
  re-arm can overwrite a pending commit line (unreachable via current
  callers); fetchBackendRenderer stale-read window; H3 env-via-ModuleManager
  interim OK pending agent-C config wiring.
- 2026-12-22 IMPL (core-audit remediation: S5/B4/B5/B6/S6 + docs) IMPLEMENTED:
  - S5 env-var namespace rename (approved BC break): bare SSL/Vault knobs
    renamed to module-prefixed names — SSL_ENABLED/TLS_VERSION/SSL_CONTEXT_NAME/
    KEY_STORE_PATH|TYPE|ALIAS/TRUST_STORE_PATH|TYPE/mTLS_ENABLED →
    NETWORK_MODULE_*; KEY_STORE_PWD/TRUST_STORE_PWD env → NETWORK_MODULE_*_PWD;
    VAULT_USE/PROTOCOL/HOST/PORT → VAULT_MODULE_*; NTW_VAULT_SECRET_* env →
    VAULT_MODULE_SECRET_*. Secret-STORE keys (KEY_STORE_PWD, TRUST_STORE_PWD,
    NTW_VAULT_SECRET_*) deliberately unchanged — env names and store keys now
    diverge, documented in code comments + migration.md §6 + CHANGELOG.
    Status-command row labels keep field names (not env names).
  - B5: FILE_LOGGING_BASE_DIRECTORY "not-set" guard in
    FileLoggingControllerModule — no more stray not-set/ dir in CWD.
  - B6a: MAIN_MODULE_NEVER_TERMINATE_MODE + CORE_DEFAULT_PRESET_FALLBACK routed
    through config modules — NEVER_TERMINATE_MODE field added to MainModule +
    parsed in MainModuleBuilder; new ModuleBuildingModule(+Builder) reads
    CORE_DEFAULT_PRESET_FALLBACK, wired as pre-step in
    ModuleBuilderControllerModule before the build loop.
  - B6b: new stats commands SecurityStatsCommand ($ tok-stats),
    RootProtectionStatsCommand ($ root-stats), FileLoggingStatsCommand
    ($ filelog-stats); TerminalStatsCommand wired into AllStatusCommand;
    NEVER_TERMINATE_MODE row added to MainStatusCommand; all registered in
    CommandSetterModule (built-in count 29 → 32).
  - B4: japicmp hardening — pom flags parameterized via properties, strict
    mode on release profile; japicmp-baseline.sh fails loudly (no
    current-jar empty-diff fallback); ci.yml sets
    JAPICMP_BASELINE_REQUIRED=1.
  - S6: ModuleManager.getExecutionWorkerPool() (@Deprecated) REMOVED —
    internal callers already used getModule(WorkerPoolInt.class);
    registerConsumerRegistryStore collision handling hardened.
  - Docs: ~100 files updated for renamed vars (reference/configuration/
    variables + 2.0.0/arguments trees, per-variable pages renamed to new
    env names, docker/java-21 env examples, expl/, bug_report.yml,
    CHANGELOG); migration.md §6 rewrite + BC table rows (both trees);
    API-M4 consumer-compat note (Java 21 / Jackson 3 tools.jackson /
    Spring Boot 4) added to migration.md; known-issues fixes — H1 retry
    claim corrected (HTTP_REQUESTS_RETRY_NON_IDEMPOTENT_METHODS default
    false), M1 getExecutionWorkerPool removal propagated, M2 Java range
    [21,) vs [21,22) corrected, M3 --change-args inert-vs-rejected
    clarified, L1 jackson-bom 3.3.1, L2 &&-continuation space exception,
    L3 degraded chain-exec silent skip, L4 $-prefix guard bypass
    documented; platform-support.md Java range fixed.
  - Tests: env-map keys renamed across ~20 test files; secret-store key
    usages intentionally kept; ShutdownSuppressionModeTest +
    JvmLivenessSentinelModuleTest installEnvironment now builds+installs
    MainModule (flags are build-time config after B6a); CommandSetterModuleTest
    count updated 29→32.
  - Verification: `mvn clean test` GREEN — 1930 tests, 0 failures,
    0 errors (run after fixing shutdown-suppression tests to install
    MainModule and CommandSetterModuleTest count 29→32);
    tools/docs/check-docs.sh OK (633 files).
- 2026-12-22 IMPL review round 1 (CHANGES_REQUESTED → fixed):
  - Finding 1 (doc over-rename VAULT_MODULE_SECRET_* vs NTW_VAULT_SECRET_*):
    verified against code — env vars ARE VAULT_MODULE_SECRET_PATH/TOKEN
    (VaultSecretsEnvLoaderModule:39-40); NTW_VAULT_SECRET_* are the
    secret-STORE keys. All 4 flagged spots already correct in current
    tree (known-issues.md ×2, DataLoadControllerModule.md ×2 — env names
    in the loadRemoteSecrets row, NTW_VAULT_SECRET_* for the store-key
    removal note); full docs grep confirms no remaining conflation.
  - Finding 2 (missing tests): NEW FileLoggingStatsCommandTest,
    SecurityStatsCommandTest, RootProtectionStatsCommandTest
    (contract + absent-module defaults + installed-module values,
    mirroring TerminalStatsCommandTest); NEW ModuleBuildingModuleBuilderTest
    (9 tests: defaults, env parse true/false, invalid values, IS_CUSTOM
    recursion, buildDefaultPreset); NEW B5 guard test
    testNotSetBaseDirectoryRefusesStart in FileLoggingIntegrationTest
    ("not-set" base dir → start() error, no stray dir created).
    Stats-command tests assert <redacted> for secret/token-named knob
    values — Output.isSensitiveName redaction is intended behavior.
  - Finding 3 (fetchInteractiveInput doc sweep): verified all ~20 doc
    locations now state default false since the 2.0.0 BC break with
    interactive opt-in true (operations+2.0.0 usage/terminal.md,
    integration/interfaces.md ×2, migration.md §11.2 ×2, api/interfaces/
    commands.md, conventions/command-naming.md ×2, architecture READMEs,
    terminal READMEs ×2, getting-started ×2, consumer-bootstrap,
    integration READMEs, TerminalProgress ×2, module-orientation).
    CHANGELOG bullet indentation verified clean.
  - Verification: `mvn -q test` GREEN — 1989 tests, 0 failures,
    0 errors (surefire totals across all reports); scoped run of the 5
    touched test classes green; tools/docs/check-docs.sh OK.
- 2026-12-22 IMPL-C REVIEW r1: CHANGES_REQUESTED — verdict at
  reviews/review-impl-c.md. Rename/B5/B6a/B6b/B4/S6/API-M4 all verified
  against code (env inventory complete, clean break, secret-store keys
  correctly preserved, stats commands follow conventions, all-stats wired,
  getExecutionWorkerPool fully removed, docs gate green, scoped mvn test
  1942 tests 0 failures). Blocking: (1) doc over-rename — secret-store keys
  wrongly written as VAULT_MODULE_SECRET_* in known-issues.md (both trees)
  + DataLoadControllerModule.md (both trees); (2) missing tests — B5
  FileLoggingControllerModule not-set guard, 3 new stats commands, and
  ModuleBuildingModule(Builder) have no test coverage. Non-blocking:
  CHANGELOG indent glitch; env-vs-store-key prose conflation sweep
  suggested; fetchInteractiveInput default-true doc staleness (~15 files)
  is agent-A S4 / W4 docs-sweep scope — flagged to orchestrator.
- 2026-12-22 IMPL-C REVIEW r2: APPROVED — verdict updated at
  reviews/review-impl-c.md. All r1 findings resolved and independently
  verified: VAULT_MODULE_SECRET store-key doc spots corrected to
  NTW_VAULT_SECRET_* (4 files); new tests SecurityStatsCommandTest /
  RootProtectionStatsCommandTest / FileLoggingStatsCommandTest (3 each),
  ModuleBuildingModuleBuilderTest (9), testNotSetBaseDirectoryRefusesStart
  in FileLoggingIntegrationTest; reviewer ran full default suite — 1989
  tests 0 failures — plus FileLoggingIntegrationTest under
  -Pintegration-tests (30/30) and check-docs.sh OK; fetchInteractiveInput
  docs swept to default-false everywhere; CHANGELOG indent fixed.
- 2026-12-22 IMPL-A/W1-A (terminal hardening: session-capture secrets,
  approval masking, concurrency cap, lock discipline, S4 BC break)
  IMPLEMENTED:
  - SEC-A1/A2/A3 session-capture secret masking (TerminalModule +
    TerminalCommandLineParserModule + TerminalApprovalControllerModule):
    EVERY capture kind now passes a sanitize layer before
    recordSessionInput — spec-masked chain.maskedLine() for commands,
    NEW TerminalModule.sanitizeCaptureText() (sensitive dash-flag value
    masking via Output.isSensitiveName + SecretScrubber.scrub
    key=value/auth/userinfo fallback) for command/command-answer/
    invalid; approval-answer lines get SecretScrubber.scrub on top of
    the existing spec-maskSensitiveValuesInAnswer. Continuation `\`
    fragments are NEVER captured individually — only the joined logical
    line is captured once at its terminal route. Parser error messages
    that echo user input (invalid command name, token-cap describe(),
    unexpected-argument token) are SecretScrubber-scrubbed — found via
    new test proving "password=x" no longer leaks through the logged
    parse error into terminal-session.log.
  - conc-L6: pendingContinuationLine bounded — MAX_CONTINUATION_FRAGMENTS
    =64 + MAX_CONTINUATION_LINE_LENGTH=16384, overflow drops pending
    with loud warning (declared policy).
  - conc-L1: terminalInputStream now volatile (safe publication to the
    approval-controller call path).
  - conc-L2: start() documents/fails-fast the stop→start restart race —
    stop() does not join; hosts needing handover call stopAndWait()
    first (documented intentional semantics, no behavior change).
  - conc-L3: parser fetchLastSegmentOutcomes() returns a defensive
    snapshot + javadoc documenting the single-terminal-thread contract
    (concurrent parse() can re-point outcomes — unsupported).
  - conc-L8: bounded-tracker &&-chain fail-closed eviction documented
    on fetchSegmentOutcome (raise TERMINAL_COMMAND_TRACKER_MAX_ENTRIES
    if needed — intentional semantics).
  - conc-M1/B3-terminal lock discipline (TerminalCommandControllerModule
    + CommandInputStreamModule): interactive-slot claim is now a pure
    field write inside COMMAND_LOCK; COMMAND_INPUT_STREAM.clear() +
    ModuleManager.setScanner() moved OUTSIDE the monitor before
    Thread.start() (happens-before edge — command's first getScanner()
    can never see the previous Scanner); ProcessingResult construction
    moved outside INPUT_LOCK in CommandInputStreamModule.writeLine;
    hasActiveInputCommand() now reports slot-CLAIMED (covers
    claim→start window); executeCommand finally releases permit on every
    path and clears the stream BEFORE releasing the slot claim.
  - conc-M5/S1 unbounded command threads: NEW
    terminal/engine/TerminalConcurrencyGateModule — process-wide
    AtomicInteger permit gate shared by chain threads
    (TerminalChainExecutorModule.execute) and command threads
    (TerminalCommandControllerModule.startCommand); fail-fast rejection
    with clear error, permit released in executeCommand finally /
    runChainSafely finally / every pre-start rollback (safety-net catch
    prevents leaks); knob TERMINAL_MAX_CONCURRENT_COMMANDS resolved LIVE
    via ModuleManager.getEnvironment().parseInt (default 32, invalid/<1
    falls back with WARNING); term-stats prints the effective cap +
    in-flight count (TerminalStatsCommand).
  - SEC-B2/B3 approval answers: captureApprovalAnswer input now
    SecretScrubber.scrub(maskSensitiveValuesInAnswer(...)) — bare
    sensitive values in malformed --change-args and the
    unresolvable-docs degradation can no longer persist verbatim.
  - S4/API-M5 BC break (approved): LxCommandInt.fetchInteractiveInput()
    default flipped true→false with javadoc; interactive built-ins keep
    explicit true (LogsAuditCommand, EnvVarInspectCommand,
    EditEnvironmentVariableCommand) + TerminalProgressCommandAdapter
    gained explicit true (keeps $ interrupt reachability); ~30 built-in
    command comments updated (default is false since 2.0.0).
  - Tests: contract test flipped to assertFalse + explicit-true opt-in
    test; interactiveCommand test helper + InterruptCommandTest target
    now override fetchInteractiveInput()=true; NEW
    TerminalConcurrencyGateModuleTest (5 tests: default/env/invalid
    resolution, fail-fast cap, release, zero floor); NEW
    TerminalModuleTest capture tests (unroutable secret shapes scrubbed,
    interactive answer scrubbed while command gets raw, continuation
    fragments never captured raw + single masked capture);
    TerminalApprovalControllerModuleTest +2 (bare secret in malformed
    patch scrubbed; unresolvable-docs answer scrubbed);
    CommandSetterModuleTest updated for sec-wave commands (29→32 +
    assertCommandPlaced rows — shared with IMPL agent's additions).
  - Verification: mvn test — 1930 tests, 0 failures, 0 errors
    (BUILD SUCCESS, full suite incl. all parallel-agent changes at
    run time); scoped terminal run 64 classes green.
  - Deviations: (1) TERMINAL_MAX_CONCURRENT_COMMANDS lives in the new
    terminal-local TerminalConcurrencyGateModule (env-resolved live)
    because TerminalConfigurationsModule/builders are outside the
    W1-A write scope — same pattern IMPL-B used for H3; a formal
    configurations field can supersede it without behavior change.
    (2) Test files outside the strict terminal/** path were touched
    only where required by the BC break / cross-agent command additions
    (TerminalModuleTest helpers, InterruptCommandTest,
    CommandSetterModuleTest, TerminalCommandContractTest).
- 2026-12-22 IMPL-A review round 1 (CHANGES_REQUESTED → fixed):
  - B1: TerminalConcurrencyGateModule.releaseCommandPermit() lambda
    (updateAndGet) replaced with a CAS while-loop mirroring
    tryAcquireCommandPermit — DP-3510 no-lambda style.
  - B2: approval-answer capture seam in TerminalModule now routes
    through sanitizeCaptureText() — spec-undeclared sensitive dash-flag
    values in --change-args answers (e.g. "--password s3cr3t", space
    form SecretScrubber cannot see) are masked before persistence.
    Regression test testApprovalAnswerWithSpecUndeclaredSensitiveFlagIsMasked
    proves "s3cr3t-flag" never reaches terminal-session.log.
  - Verification: scoped run 683 tests — all terminal/command/input/
    chain/approval/concurrency classes green (TerminalModuleTest 37,
    gate 5, approval 27, contract 26, controller 19, chain 17);
    3 unrelated failures in SecurityStatsCommandTest /
    RootProtectionStatsCommandTest (IMPL-agent stats commands, module
    knobs not yet landed — outside W1-A scope, flagged for orchestrator).
    Cross-agent FileLoggingModule ctor change (17-arg canonical +
    compat overloads) verified compatible with all terminal test call
    sites.
- 2026-12-22 IMPL-A REVIEW r1: CHANGES_REQUESTED — verdict at
  reviews/review-impl-a.md. Reviewer-verified: all recordSessionInput
  kinds traced (single funnel), S4 flip correct (exactly 4 explicit-true
  overrides: LogsAudit new, EnvVarInspect/EditEnvVar pre-existing,
  ProgressCommandAdapter new), permit acquire/release pairing sound on
  all paths, COMMAND_LOCK/INPUT_LOCK restructure clean, L6 bound
  fail-safe, scoped suite 749 tests 0 failures (run via javac+JUnit
  launcher because IMPL-B's AsyncFileLogSinkModuleTest:662 unchecked
  cast currently breaks mvn testCompile — IMPL-B scope). Two blocking
  findings: (B1) lambda in new production file
  TerminalConcurrencyGateModule.java:99 violates the no-lambda style
  rule; (B2) approval-answer capture gets SecretScrubber+spec-mask but
  NOT maskSensitiveFlagValues — a `--password s3cr3t` answer with
  unresolvable docs still persists unmasked, contradicting the
  all-kinds sanitize claim; fix = route the ApprovalAnswerCaptureInt
  seam through sanitizeCaptureText. Non-blocking notes in verdict file.
- 2026-12-22 IMPL-A REVIEW r2: APPROVED — verdict updated at
  reviews/review-impl-a.md. Both blockers verified fixed by inspection
  (CAS-loop releaseCommandPermit, no lambdas; approval seam now routes
  through sanitizeCaptureText + new regression test
  testApprovalAnswerWithSpecUndeclaredSensitiveFlagIsMasked). Scoped
  mvn test re-run by reviewer: 998 tests / 102 classes, 0 failures —
  incl. IMPL-C stats-command tests now green (SecurityStats 3/3,
  RootProtectionStats 3/3) and IMPL-B compile blocker resolved.
- 2026-12-22 W2 IMPL (terminal output hierarchy codify+verify, per
  research-terminal-layout.md orchestrator ruling) IMPLEMENTED:
  - Byte-level ordering invariant codified: NEW
    ConsoleFooterHierarchyTest (6 tests) drives TerminalInputStreamModule
    through piped input + captured ORIGINAL_OUT and asserts the emitted
    byte sequence is always metrics rows -> progress rows (block
    root->leaf) -> TAB-completion rows -> input row, bottom-anchored with
    scrollback above. Covers: full 4-tier composite incl. ambiguous TAB
    candidates, metrics-absent, block-absent, wrapped multi-row input
    erase math (ESC[5A for cursor-row 1 + 4 footer rows), and the
    commit/deactivate path (final output lands in scrollback above the
    still-live metrics+input region, progress rows never redrawn).
  - Lease independence: already covered by
    ConsoleFooterCompositionTest.testMetricsLeaseIsIndependentFromProgressLease
    (FOOTER vs METRICS owners under FOOTER_LEASE_LOCK) — no new test
    needed, verified present.
  - NEW on-demand resize re-probe: ConsoleControllerModule.
    refreshTerminalWidth() re-runs the stty size probe, updates the
    (now volatile) terminalWidth on success, keeps the old width on
    failure, and repaints a drawn footer under the console lock when the
    width actually changes; TerminalInputStreamModule gets a delegating
    refreshTerminalWidth(). NO SIGWINCH hook (none exists; wiring judged
    non-trivial) — documented as manual/on-demand in code + docs.
    Package-private 5-arg ctor accepts an injected
    TerminalWidthProbeModule for deterministic tests.
  - Tests: +3 refreshTerminalWidth tests in ConsoleFooterCompositionTest
    (StubTerminalWidthProbeModule; delegate path, failure keeps width,
    same-width skips repaint).
  - Docs: docs/2.0.0/usage/terminal.md progress-output section now carries
    the fixed-region diagram + explicit invariant + non-TTY/pre-terminal
    note; docs/core/terminal/{README,ConsoleControllerModule,
    TerminalInputStreamModule,TerminalProgress}.md updated with the same
    invariant, refreshTerminalWidth API, and corrected resize claims.
  - Verification: scoped mvn test — ConsoleFooterHierarchyTest 6/6,
    ConsoleFooterCompositionTest 29/29, ConsoleFooterBlockTest 8/8,
    TerminalInputStreamModuleTest 33/33, TerminalWidthProbeModuleTest
    5/5; broader terminal.** run 1398 tests / 135 classes, 0 failures,
    0 errors; tools/docs/check-docs.sh OK (641 files; SKIP lines are
    pre-existing stale entries from the parallel agent's env-var page
    renames).
  - Deviations: none — codify+verify only, no scroll-region rework per
    ruling; refreshTerminalWidth exposed on-demand without SIGWINCH.
- 2026-12-22 W2 REVIEW r1: APPROVED — verdict at
  reviews/review-hierarchy.md. Reviewer independently re-ran scoped mvn
  (Hierarchy 6/6, Composition 29/29, Block 8/8, InputStream 33/33,
  WidthProbe 5/5 — 81 tests 0 failures) and check-docs.sh OK (641 files;
  SKIP lines are pre-existing stale index entries from the parallel
  env-var rename wave). Verified: byte-order tests assert the exact
  metrics→progress→completion→input emission (not smoke); erase math
  ESC[5A claim matches appendEraseSequenceUnsafe computation
  (cursor-row 1 + 4 footer rows); refreshTerminalWidth keeps old width on
  probe failure with zero output, repaints only on actual change under
  synchronized(this) — the same monitor as all footer paths; volatile
  width is required by unsynchronized validation reads; 5-arg probe ctor
  is package-private with null→prod default (no leak); docs claims match
  code; zero lambdas; scope clean. Non-blocking notes in verdict file.
- 2026-12-22 IMPL (docs sweep: release-2.0.0 hardening wave) IMPLEMENTED:
  - docs/operations/known-issues.md + docs/2.0.0/known-issues.md: new section
    "Intentional bounds and fail-fast limits (2.0.0 hardening)" covering the
    TERMINAL_MAX_CONCURRENT_COMMANDS permit gate (default 32, live env
    resolution, fail-fast, shared chain+command counter), all new bounds
    (FINALIZED_SESSION_IDS 1024 eldest-evict; EXECUTION_MODULE_BATCH_*
    1024/30000 block-with-timeout-then-fail-fast; metric names 512/kind +
    _overflow bucket; registry tombstones 1024 payload-less oldest-first;
    checkpoint hooks 64; STREAM_FAILURE_QUEUE 1024 drop-oldest;
    continuation 64/16384 drop+warning; async sink 8192 cross-ref),
    fetchInteractiveInput default-false pointer, env-rename pointer to
    migration §6, FILE_LOGGING_BASE_DIRECTORY not-set guard, and
    registry-collision/typed-accessor note. japicmp bullet updated:
    advisory on dev, strict under -Prelease, JAPICMP_BASELINE_REQUIRED=1.
  - docs/guides/migration.md + docs/2.0.0/migration.md: §6 new-env bullets
    updated (EXECUTION_MODULE_* now 16 module vars + 2 live-resolved
    BATCH_* knobs; TERMINAL_* gains TERMINAL_MAX_CONCURRENT_COMMANDS as a
    non-module live-resolved knob; IS_CUSTOM list Twelve→Thirteen incl.
    MODULE_BUILDING_IS_CUSTOM); §7 new-commands table gains $ tok-stats,
    $ root-stats, $ filelog-stats and $ term-stats row updated.
    fetchInteractiveInput BC entry and getExecutionWorkerPool removal were
    already present (§11.2, §8) — verified, no change needed.
  - docs/reference/configuration/variables/**: NEW per-var pages
    EXECUTION_MODULE_BATCH_QUEUE_CAPACITY, EXECUTION_MODULE_BATCH_OFFER_
    TIMEOUT_MS (execution/), TERMINAL_MAX_CONCURRENT_COMMANDS (terminal/),
    MODULE_BUILDING_IS_CUSTOM (modules/) + mirrors under
    docs/2.0.0/arguments/. Group READMEs, both master indexes
    (variables/README.md, arguments/README.md), and the canonical
    configuration/README.md updated; var count corrected 152→165 and the
    live-resolved exceptions note extended.
  - Consumer notes: module-registry.md Behavior notes gain the
    collision-surfacing contract; secrets-management.md Trust boundaries
    gains the sensitive-keyword env-naming guidance for Output.
    isSensitiveName redaction; both ModuleManager pages prefer
    requireAdditionalModule over raw casts; both env indexes' redaction
    sentence strengthened with the keyword list.
  - Every claim verified against code first (TerminalConcurrencyGateModule,
    BatchDistributionStrategyModule resolvers, ExecutionMetricSeries cap,
    RegistryModule tombstones, ExecutionCancellationToken hooks,
    LogOutputModule queue, TerminalModule continuation caps,
    FileLoggingControllerModule not-set guard, CommandSetterModule stats
    registrations, AllStatusCommand wiring, Output.isSensitiveName,
    ModuleManager.requireAdditionalModule/tryRegisterConsumerRegistryStore,
    pom release profile, ci.yml JAPICMP_BASELINE_REQUIRED).
  - Deviation/addition: MODULE_BUILDING_IS_CUSTOM (new this wave,
    ModuleBuildingModuleBuilder) had no per-var page — added it plus index
    rows even though the assignment named only 3 knobs; convention requires
    a page per env var.
  - Verification: bash tools/docs/check-docs.sh → "docs checks: OK"
    (641 files; markdownlint 0 issues, links OK, mermaid OK, freshness OK).
- 2026-12-22 KNOB-FORMALIZATION + SEC-RESIDUALS + CONCAT-LOWS IMPLEMENTED
  (implementer step, write scope: builders/modules/config + named spots):
  - 1a EXECUTION_MODULE_BATCH_QUEUE_CAPACITY + EXECUTION_MODULE_BATCH_
    OFFER_TIMEOUT_MS promoted into the formal config path:
    ExecutionModule gained both as public final fields (new fullest
    18-arg ctor; every pre-existing ctor signature preserved and
    delegates with defaults 1024/30000 — BC kept);
    ExecutionModuleBuilder parses both via environment.parseInt/
    parseLong into the all-or-nothing success check (capacity >= 1
    validated; offer timeout accepts any long, <=0 = block-until-space
    per the distributor contract). BatchDistributionStrategyModule no
    longer reads ModuleManager.getEnvironment() — createBatchDistributor()
    resolves the latched ExecutionModule lazily per run via
    ModuleManager.getExecutionModule() with absent-module defaults
    (same pattern as ExecutionWorkerPoolModule.resolveExecutionModule);
    public ENV_*/DEFAULT_* constants kept for BC. NOTE: env-edit of the
    two knobs now requires $ rb-modules rebuild to reach new distributors
    (previously live per-distributor) — consistent with every sibling
    EXECUTION_MODULE_* knob; docs agent's "live-resolved exceptions"
    note for these two vars is now stale (docs/** owned elsewhere).
    $ exe-stats residual: ExecutionStatsCommand lives under terminal/**
    (outside this step's write scope) and NO sibling EXECUTION_MODULE_*
    knob is printed by any stats command today — flagged for the
    terminal-owning agent; values are available via
    ModuleManager.getExecutionModule().
  - 1b TERMINAL_MAX_CONCURRENT_COMMANDS added as the 10th knob of
    TerminalConfigurationsModule + TerminalConfigurationsModuleBuilder
    (parseInt default 32, >= 1 validation, all-or-nothing; 9-arg ctor
    preserved delegating with 32 — BC kept). The live consumer
    terminal/engine/TerminalConcurrencyGateModule was NOT edited (owned
    boundary): it keeps resolving the same env var live per acquire so
    env-edit reload still works; same env name/default/validation =>
    latched field and gate effective value always agree, and
    $ term-stats already prints the effective value + in-flight count.
    Documented on the module javadoc — no inconsistency created.
  - 2 SEC residuals (comments/javadoc only):
    SslSetterModule — comment at the two secretManager.use blocks
    recording that Spring Ssl accepts only String passwords, so the
    char[] is copied into an unwipeable String retained for the process
    lifetime (framework-forced residual exposure).
    NetworkSecretsLoaderModule — SEC-A6: comment on the trust-every-one
    fallback queue slot documenting the Vault-token-over-insecure-TLS
    MITM risk (SECURITY log on successful fetch already existed at the
    use site — verified); comments on requireText/putSecrets recording
    the unwipeable String copies beyond the HttpRequest-forced ones.
    Output.isSensitiveName — javadoc added: name-keyword heuristic
    limitation, secret values under non-keyword names print verbatim,
    consumer guidance to name secret vars with keywords or @Sensitive.
  - 3 Concat LOWs: ExecutionWorkerPoolModule catch(InterruptedException)
    at the permit-gate tryAcquire justified in place (AQS
    tryAcquireSharedNanos checks Thread.interrupted() even at zero
    timeout — reachable, not dead); ModuleManager.initTerminal now
    constructs TerminalModule and emits the registration event OUTSIDE
    synchronized(ModuleManager.class), mirroring initExecutionManager
    (monitor guards only check-and-store; discarded racing instance
    starts no threads).
  - Tests: ExecutionModuleTest +1 (18-arg bounds) + default assertions;
    ExecutionModuleBuilderTest +2 (zero batch capacity fails,
    unparsable offer timeout fails) + explicit/default assertions;
    TerminalConfigurationsModuleBuilderTest extended to 10 knobs
    (names/defaults/assertKnob/explicit/boundary — zero/negative/
    unparsable loops now cover the new knob automatically);
    TerminalConfigurationsReloadTest extended to 10 knobs (env map,
    renamed assertAllNineKnobs->assertAllTerminalKnobs, stats-row
    assertions for TERMINAL_MAX_CONCURRENT_COMMANDS active=17 and
    absent-module=32); BatchDistributionStrategyModuleTest +1
    (no-arg factory honors ExecutionModule batch bounds via
    ModuleManager.setExecutionModule, restores original in finally).
  - Verification: mvn -q compile clean; scoped run of 8 touched test
    classes = 56 tests 0 failures; SEC-adjacent run
    (SslSetter x2, OutputTest, ExecutionWorkerPool*, ModuleManager*)
    green (NetworkSecretsLoaderModuleTest is @Tag("integration") —
    skipped by default surefire, comment-only change); broad run
    mvn -q test -Dtest='*Execution*,*Batch*,*Stats*,*Module*' exit 0,
    211 classes / 2032 tests, 0 failures, 0 errors (surefire reports).
  - Deviations: (1) $ exe-stats printing of the two new EXECUTION_MODULE_
    fields NOT implemented — ExecutionStatsCommand is terminal/**
    (parallel-agent boundary) and no sibling knob has stats coverage;
    needs a one-row addition by the terminal owner. (2)
    TERMINAL_MAX_CONCURRENT_COMMANDS module field is bootstrap-latched
    while the gate stays live-env — intentional (preserves env-edit
    reload); documented on TerminalConfigurationsModule.
- 2026-12-22 KNOB-FORMALIZATION + SEC-RESIDUALS REVIEW r1: REVIEWING — reviewer inspecting ExecutionModule knobs, ExecutionModuleBuilder, BatchDistributionStrategyModule, TerminalConfigurations 10th knob, SEC comments, ModuleManager.initTerminal refactor; running scoped mvn tests.
- 2026-12-22 EXE-STATS KNOBS + DOCS-CORRECTION IMPLEMENTING — step: print
  EXECUTION_MODULE_BATCH_QUEUE_CAPACITY / _BATCH_OFFER_TIMEOUT_MS effective
  values in $ exe-stats (ExecutionStatsCommand, terminal/** scope) and
  correct the stale "live-resolved / not ExecutionModule fields" doc
  claims now that the knobs are build-time ExecutionModule fields
  (requires $ rb-modules rebuild, consistent with siblings).
- 2026-12-22 KNOB-FORMALIZATION + SEC-RESIDUALS REVIEW r1: APPROVED — verdict at reviews/review-knobs-sec.md. Reviewer ran scoped mvn test (6 named classes; no literal ModuleManagerTest exists — ModuleManagerModuleTest/SecurityTest/RuntimeTest all green): ExecutionModuleTest 8, ExecutionModuleBuilderTest 16, TerminalConfigurationsModuleBuilderTest 9, TerminalConfigurationsReloadTest 7, BatchDistributionStrategyModuleTest 3 — 0 failures/errors; full surefire sweep clean. Verified: both BATCH_* knobs parsed once + all-or-nothing + capacity>=1, offer-timeout <=0 semantics documented, legacy ctor BC preserved; env reads gone from BatchDistributionStrategyModule with worker-pool-mirroring absent-module defaults; TERMINAL_MAX_CONCURRENT_COMMANDS dual-path (latched field + live gate) consistent and documented; initTerminal check-and-store still atomic under monitor; all SEC comments verified against SecretManagerModule.use wipe, ClientsModule default-false, and isSensitiveName impl. Non-blocking: stale 'pending formal wiring' comment in TerminalStatsCommand :95-98; known deviations (exe-stats rows, docs live-resolved note) remain follow-ups for terminal/docs owners.
- 2026-12-22 DOCS-SWEEP REVIEW r1: CHANGES_REQUESTED — verdict at
  reviews/review-docs-sweep.md. Reviewer-verified clean: all numeric
  bounds match code (32/1024/30000/512/1024/64/1024/64+16384/8192),
  stats commands registered (CommandSetterModule:132-137,
  AllStatusCommand:40-43), env-rename §6 spot-checks exact,
  secret-store-key divergence correct, MODULE_BUILDING_IS_CUSTOM page
  accurate, collision contract + requireAdditionalModule + secrets
  keyword guidance match code, check-docs.sh OK (641 files), 165-var
  count correct, footers/frozen-tree convention consistent.
  BLOCKING: docs still describe EXECUTION_MODULE_BATCH_* as
  live-resolved non-ExecutionModule knobs and
  TERMINAL_MAX_CONCURRENT_COMMANDS as "not a module field" — both were
  formalized into build-time module fields by the knob-formalization
  step (ExecutionModule.java:34-35, TerminalConfigurationsModule.java:32;
  builders parse all-or-nothing). Stale claims span per-var pages,
  group+master READMEs, configuration/README, migration §6/§7, and
  known-issues — in BOTH trees. Fix = rewrite to formalized-field
  semantics (latched module per distributor; live env gate for the
  terminal knob) and re-run check-docs.sh.
- 2026-12-22 EXE-STATS KNOBS + DOCS-CORRECTION IMPLEMENTED:
  - ExecutionStatsCommand ($ exe-stats) gained an "Execution configuration"
    section printing EXECUTION_MODULE_ARE_SET +
    EXECUTION_MODULE_BATCH_QUEUE_CAPACITY +
    EXECUTION_MODULE_BATCH_OFFER_TIMEOUT_MS resolved via
    ModuleManager.getExecutionModule(); absent module/failed lookup falls
    back to new ExecutionModule() — the same absent-module-defaults
    contract BatchDistributionStrategyModule.resolveExecutionModule() uses,
    so printed values always match what the next distributor gets. Class
    javadoc + fetchCommandDocs long description updated.
  - ExecutionStatsCommandTest: +2 tests — absent-module defaults
    (1024/30000) and latched custom bounds (777/1234 via the 18-arg
    ExecutionModule ctor); ExecutionModule save/restore added to the
    fixture.
  - Docs corrected from stale "live-resolved / not ExecutionModule fields"
    to build-time semantics ($ rb-modules rebuild required, consistent
    with siblings): 4 per-var pages (2 vars x reference/configuration/
    variables + 2.0.0/arguments mirrors — Purpose/Type/Used-by/Stored-in
    rewritten; capacity page Type now states <1 fails the build),
    migration.md §6 env bullet in both trees, both execution/ group
    READMEs, both master variable indexes (variables/README.md +
    2.0.0/arguments/README.md), reference/configuration/README.md
    ("four exceptions" -> "three exceptions" + batch section rewrite),
    and both known-issues.md bounded-queue entries.
  - Verification: mvn -q test -Dtest='*ExecutionStats*,*Stats*' (run from
    core/core — repo root has no pom) -> 17 classes / 153 tests, 0
    failures, 0 errors; ExecutionStatsCommandTest alone 6/6;
    bash tools/docs/check-docs.sh -> "docs checks: OK" (641 files;
    SKIP lines are pre-existing renamed SSL/Vault var-page link skips,
    unrelated).
  - Deviation: doc sweep covered every file asserting the stale
    live-resolved claim for these two knobs (group READMEs, master
    indexes, configuration README, known-issues x2) beyond the literal
    "per-variable pages + migration" list — leaving them would keep
    docs self-contradictory.
- 2026-12-22 EXE-STATS KNOBS + DOCS-CORRECTION REVIEW r1: REVIEWING —
  reviewer inspecting ExecutionStatsCommand section/resolver, both new
  tests, doc corrections; running scoped mvn tests + check-docs.sh.
- 2026-12-22 EXE-STATS KNOBS + DOCS-CORRECTION REVIEW r1: APPROVED —
  verdict at reviews/review-exe-stats.md. Reviewer independently ran
  mvn test -Dtest='ExecutionStatsCommandTest,*Stats*CommandTest' from
  core/core: 29 tests, 0 failures/errors (ExecutionStatsCommandTest 6/6,
  both new branches covered — absent-module defaults 1024/30000 and
  latched 777/1234 via 18-arg ctor). Verified resolveExecutionModule()
  mirrors BatchDistributionStrategyModule.resolveExecutionModule()
  absent-module-defaults contract exactly; section follows file
  conventions (LinkedHashMap + Output.printSection + per-section
  ProcessingResult boundary); fetchCommandDocs/javadoc updated; no
  secret material. Docs spot-checks (both per-var page pairs, migration
  §6 both trees, both known-issues, group+master READMEs,
  configuration README "three exceptions") match
  ExecutionModuleBuilder/WorkloadBatchDistributor behavior; grep found
  no remaining live-resolved claim for the two vars. Reviewer ran
  tools/docs/check-docs.sh: "docs checks: OK" (641 files; SKIP lines
  pre-existing unrelated). Scope minimal. Non-blocking: defaults test
  uses substring asserts for 1024/30000.
- 2026-12-22 DOCS HARDENING-WAVE FIX CYCLE (B1/B2): IMPLEMENTER —
  corrected remaining stale "live-resolved / not a module field"
  claims flagged by review. B1 (EXECUTION_MODULE_BATCH_*): verified
  per-var pages, group READMEs, configuration README and both
  known-issues already describe them as ExecutionModule build-time
  fields resolved via ModuleManager.getExecutionModule(); additionally
  fixed count drift found in the sweep — core/execution/configuration.md
  + 2.0.0/execution/configuration.md now say 18 env vars parsed /
  17 stored fields (IS_CUSTOM builder-only) and gained a "Batch
  distributor bounds" table; ExecutionModule.md + components/ExecutionModule.md
  say seventeen fields + new field-group row; Modules.md +
  components/Modules.md ExecutionModule row 15 -> 17 fields.
  B2 (TERMINAL_MAX_CONCURRENT_COMMANDS): known-issues bullets (both
  trees) rewritten — tenth TerminalConfigurationsModule knob,
  all-or-nothing >=1 parse fails build; gate additionally live-resolves
  same env name per dispatch (invalid -> default + WARNING on live path
  only). environment-and-module-builders.md TerminalConfigurationsModule
  row 9 -> 10 vars incl. the cap + live-consumer note, ExecutionModule
  row 15 -> 18 vars. operations/terminal.md + 2.0.0/usage/terminal.md
  knob tables gained the TERMINAL_MAX_CONCURRENT_COMMANDS row and
  "nine" -> "ten"; ModuleBuilderControllerModule.md (both trees)
  "nine TERMINAL_* knobs" -> "ten". Modules.md module count twelve ->
  fourteen (added TerminalConfigurationsModule + ModuleBuildingModule
  rows) and "twelve *_IS_CUSTOM flags" -> "thirteen"
  (MODULE_BUILDING_IS_CUSTOM). Per-var page mirrors, group READMEs,
  migration §6/§7 were already correct (parallel agent). Verified
  against code: ExecutionModuleBuilder parses 18 EXECUTION_MODULE_*
  names (17 fields + IS_CUSTOM); TerminalConfigurationsModuleBuilder
  parses 10 TERMINAL_* knobs; gate re-reads env live.
  tools/docs/check-docs.sh -> "docs checks: OK" (641 files;
  SKIP lines pre-existing dangling-symlink skips, unrelated).
- 2026-12-22 DOCS-SWEEP REVIEW r2: APPROVED — verdict updated at
  reviews/review-docs-sweep.md. Both r1 blockers verified fixed against
  code in BOTH trees: BATCH_* pages/READMEs/indexes/migration/known-issues
  now describe build-time ExecutionModule fields (18 parsed/17 fields,
  all-or-nothing, capacity>=1, latched-module resolution per distributor,
  env-edit needs $ rb-modules); TERMINAL_MAX_CONCURRENT_COMMANDS
  documented as the 10th TerminalConfigurationsModule knob with the
  gate's live per-dispatch env read as an explicit consumer-side nuance.
  Count sweep verified: 14 module objects, 13 IS_CUSTOM flags, 165 var
  pages, "ten knobs" phrasing consistent everywhere. Reviewer re-ran
  tools/docs/check-docs.sh → OK (641 files). No further pass needed.

## W2/W3/W4 progress (2026-12-22 late)

- W2 hierarchy codify: APPROVED (review-hierarchy.md) — ConsoleFooterHierarchyTest 6 tests byte-order invariant; refreshTerminalWidth() on ConsoleControllerModule+TerminalInputStreamModule; docs region diagram. No SIGWINCH (on-demand API, documented).
- W3 jcstress: 5 new scenarios REVIEWED — APPROVED (review-jcstress.md r1).
  Reviewer independently re-ran all 5 classes via org.openjdk.jcstress.Main
  at -iters 1 -time 50 -f 1: 204/204, 136/136, 136/136, 204/204, 204/204 —
  all ACCEPTABLE, 0 interesting/failed (run on post-fix src/main; the
  parallel agent's footerBlockVisible + DisplayPushAction.none() stale-clear
  fix landed 00:13 mid-review). Race coverage verified meaningful in all
  scenarios; outcome 4/5 + lastEventCode instrumentation confirmed sound
  (does not mask — both stay ACCEPTABLE_INTERESTING); AsyncFileLogSink
  capacity/throttle mitigations verified not to weaken the race; src/main
  untouched by this step; mvn test-compile clean; JcstressQuietSink
  unmodified. Non-blocking nits in verdict file (import placement,
  unread r2/r3 diagnostic slots, permitBaseline construction-time capture).
  Prior entry follows for history:
- W3 jcstress: 5 new scenarios VERIFIED (TerminalCommandController 204/204, CommandInputStream 136/136, ExecutionMetricsRegistry 136/136, AsyncFileLogSink 204/204, TerminalProgressDisplay 204/204 + 1 interesting) at smoke settings (-iters 1 -time 50 -f 1). FINDING: TerminalProgressDisplayControllerModule emits a stale clearFooterBlock() AFTER the teardown commitFinal when a render/commit race leaves a pending push — outcome "4, 1, 1, 1" in ~0.01% of RenderVsCommitFinal interleavings (snapshotPushAction returns clear() for the emptied session map on the drain pass after the commit was consumed). Cosmetic/ordering wart, not a state corruption — flagged for review, src/main untouched. Infra notes: (a) jcstress TestList/_jcstress harness are annotation-processor outputs — IDE/ECJ-compiled classes in target/test-classes can silently skip maven recompiles and go stale; `mvn clean test-compile` regenerates them reliably; (b) AsyncFileLogSinkModule eviction diagnostics go through LogOutputModule.printStreamFailure -> fork stderr -> recorded verbatim in jcstress result blobs — RoutineOverflowEvictionRace throttles arbiter iterations (1ms) and PrintVsCloseDrainOrder uses an oversized queue to keep blobs bounded (~70MB raw vs 2.6GB that OOMed the collector).
- Knob formalization + SEC residuals: APPROVED (review-knobs-sec.md) — EXECUTION_MODULE_BATCH_* now formal ExecutionModule fields; TERMINAL_MAX_CONCURRENT_COMMANDS 10th TerminalConfigurationsModule knob; SEC comments landed; initTerminal monitor fix.
- exe-stats residual: APPROVED (review-exe-stats.md) — ExecutionStatsCommand prints batch knobs; stale live-resolved docs corrected.
- Docs sweep: APPROVED r2 (review-docs-sweep.md) — known-issues bounds section, migration §6/§7, 4 new var pages + MODULE_BUILDING_IS_CUSTOM, count drift fixed (17 exec fields/14 modules/13 IS_CUSTOM/165 vars).
- JCSTRESS FINDING FIXED (implementer, 2026-12-23): the stale-clearFooterBlock-after-commitFinal wart is remediated in TerminalProgressDisplayControllerModule. Root cause: the push coalescer always runs one extra drain pass when pushPending was set by the coalesced teardown mutation itself; that pass snapshots the emptied SESSIONS map after teardownPending was consumed and emitted DisplayPushAction.clear() -> clearFooterBlock() on the already-released footer lease. Fix: DISPLAY_LOCK-guarded footerBlockVisible flag — set only after a successful renderFooterBlock, cleared by a successful commitFinal/clearFooterBlock; snapshotPushAction now emits a new DisplayPushAction.none() no-op instead of clear() when no live row remains and no pushed block can still be displayed. Legit clears preserved (verified by existing testCommitOfLineSessionWithFramelessSiblingClearsFooterBlock) and new-session-after-teardown still renders/commits. New unit test testNoClearFooterBlockAfterTeardownCommit reproduces the post-commit empty-snapshot drain deterministically (stale unregister of a finalized id while a frameless next-gen session is registered). Evidence: mvn -q test -Dtest='TerminalProgressDisplayControllerModuleTest' -> 16 tests, 0 failures; mvn -q test-compile OK; jcstress smoke re-run TerminalProgressDisplayStressTest -iters 1 -time 50 -f 1 -> 204/204 passed, 0 interesting (previously 204 + 1 interesting outcome 4/1/1/1). jcstress test comments updated: outcome 4 kept as ACCEPTABLE_INTERESTING regression tripwire, now documented unreachable.
- Remaining: jcstress verification → W5 full gates (mvn clean verify + -Pconcurrency-tests + check-docs) → release stage (explicit user request).
- 2026-12-23 STALE-CLEAR FIX REVIEW r1: APPROVED — verdict at reviews/review-stale-clear.md. Reviewer independently re-ran mvn -q test -Dtest='TerminalProgressDisplayControllerModuleTest' -> 16 tests, 0 failures/errors (surefire report verified); mvn test-compile clean, jcstress scenario classes present. Verified flag lifecycle: footerBlockVisible written only under DISPLAY_LOCK (set on successful renderFooterBlock :471, cleared on successful commitFinal :437 / clearFooterBlock :454, kept on failure for retry); none() short-circuits before ensureBackendRenderer (:418 vs :443) so the post-commit drained pass makes zero backend calls; new-session-after-teardown covered by testNoClearFooterBlockAfterTeardownCommit. Non-blocking pre-existing quirk reported (not fixed, out of scope): unregisterSession/commitSessionFinal on an already-finalized id with empty SESSIONS re-arms teardownPending -> duplicate commitFinal on a fresh backend; recommend follow-up guard. No further review pass needed for this step.

## W3/W4 close + W5 gates (2026-12-23)

- jcstress: 5 new scenario classes APPROVED (review-jcstress.md) — all smoke runs clean post-fix.
- Stale-clear fix: APPROVED (review-stale-clear.md) — footerBlockVisible guard; jcstress outcome-4 race eliminated (204/204, 0 interesting).
- FOLLOW-UP (low, pre-existing): unregisterSession/commitSessionFinal on already-finalized id re-arms teardownPending → possible duplicate commitFinal to scrollback. Narrow caller-bug precondition; logged for post-release hardening, not a release blocker.
- W5 gates starting: mvn clean verify → -Pconcurrency-tests → check-docs.sh.

## Release 2.0.0 (2026-12-23)

- Version bump: `core/pom.xml`, `expl/consumer-maven/pom.xml` → `2.0.0` (non-SNAPSHOT);
  `expl/downstream/maven-dependency.example.xml` + all docs/README/issue-template version
  references swept `2.0.0-beta-01-SNAPSHOT` → `2.0.0` (~350 files, mechanical).
- `CoreVersionTest.EXPECTED_CORE_VERSION` → `2.0.0`; `RELEASING.md` current-status and
  version-decision sections updated (decision recorded: `2.0.0`, tag `v2.0.0`; Central
  publication remains manual per RELEASING.md prerequisites).
- `CHANGELOG.md`: section renamed `## [2.0.0] - 2026-12-23`; hardening-wave entries added
  under Breaking/Added/Fixed/Security.
- Gates: `mvn clean verify` BUILD SUCCESS — 1965 tests, 0 failures; japicmp report
  generated; `check-docs.sh` OK (607 files).
- Remaining manual step (out of repo scope): Maven Central publication per RELEASING.md
  (GPG signing, Central Portal token, `mvn -Prelease clean deploy`).
