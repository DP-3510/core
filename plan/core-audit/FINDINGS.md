# FINDINGS — core audit consolidation (2026-12-22)

Four-lens audit of `core/src/main` (401 main files, 251 test files):
known-issues/docs truth, security, concurrency/correctness, API/downstream.
Per-lens detail: `reviews/audit-*.md`. Totals: **0 CRITICAL, 10 HIGH,
19 MEDIUM, 20 LOW** (+ verified-accurate INFO notes).

Goal context: L0 must be closed and prod-ready for a first stable
(non-SNAPSHOT) release ahead of ~18 downstream repos.

---

## RELEASE BLOCKERS — fix before tagging stable

### B1. Silent secret persistence in terminal session capture (SEC-A1/A2/A3)
- `TerminalModule.java:754-760` — `\`-continuation fragments captured raw.
- `TerminalModule.java:774-776` — interactive `command-answer` lines captured raw.
- `TerminalModule.java:798,819` — INVALID-kind lines (parse failure / unknown
  command) captured **unmasked** — the masked path only runs for resolved
  commands. `$ env-edit DB_PASSWORD s3cr3t` + typo → secret on disk.
- Fix: scrub/mask every capture kind (SecretScrubber at minimum for
  invalid/continuation/answer lines). Small, contained — TerminalModule only.

### B2. Unbounded resident state — §8 violations on fixed-root singletons
- `TerminalProgressDisplayControllerModule.java:46` — `FINALIZED_SESSION_IDS`
  HashSet grows O(all progress sessions ever); per-item bars = slow heap leak.
- `BatchDistributionStrategyModule.java:184` — unbounded
  `LinkedBlockingQueue` in WorkloadBatchDistributor; fast producer → O(dataset).
- `ExecutionMetricSeries.java:20-22` — per-scope metric-name maps unbounded.
- `RegistryModule.java:1662-1679,1797-1809` — REMOVED tombstones never evicted,
  retain payloads.
- `ExecutionCancellationToken.java:59,193-203` — checkpoint hooks append-only.
- `LogOutputModule.java:28` — STREAM_FAILURE_QUEUE unbounded CLQ.
- Fix: bound each (cap/evict/overflow bucket) — mostly mechanical, each needs
  a declared policy + test.

### B3. Lock-discipline violations — consumer code inside core monitors
- `TerminalProgressDisplayControllerModule` — consumer renderer callbacks +
  ProcessingResult logging inside `DISPLAY_LOCK` (:131-137,168,236,275,281,
  382-415). A blocking renderer stalls all progress rendering.
- `TerminalCommandControllerModule.java:312-313` — `setScanner`/`clear()`
  inside `COMMAND_LOCK` (registry mutation + event emission under monitor).
- `CommandInputStreamModule.java:130-139` — ProcessingResult (log I/O) inside
  `INPUT_LOCK`.
- `AsyncFileLogSinkModule.java:92` + `LogOutputModule.java:264,280-284` —
  blocking `queue.put` under global `OUTPUT_LOCK`; stalled disk freezes ALL
  console output and every lock-holding producer.
- Fix: snapshot-and-invoke-outside-lock pattern (blink clock already does it).

### B4. japicmp is advisory-only and self-referential — no BC protection
- `pom.xml:325-330` all `breakBuild*` flags false; `japicmp-baseline.sh:31`
  baseline = `HEAD~1`; `:38-50` failure fallback copies CURRENT jar → empty
  diff; CI never sets `JAPICMP_BASELINE_REQUIRED`.
- Fix for release: pin baseline to last release tag (or 1.5.x for the 2.0.0
  line), `JAPICMP_BASELINE_REQUIRED=1` in CI, flip
  `breakBuildOnBinaryIncompatibleModifications` — at minimum document that
  the first stable tag becomes the baseline.

### B5. `FILE_LOGGING_BASE_DIRECTORY="not-set"` creates `not-set/` in CWD
- `FileLoggingModuleBuilder.java:122` + `FileLoggingControllerModule.java:112`.
- Fix: fail fast with clear error when enabled but unset. Trivial.

### B6. Env-knob §7 gaps — invisible/unreloadable config
- `MAIN_MODULE_NEVER_TERMINATE_MODE` read ad-hoc (CoreStarterModule:161,
  ShutdownControllerModule:204,272) — never in any stats output.
- `CORE_DEFAULT_PRESET_FALLBACK` raw parse outside config module
  (ModuleBuilderControllerModule:433).
- Missing stats sections: ProgressModule (8 knobs), SecurityModule,
  RootProtectionModule, FileLoggingModule (18 knobs);
  `TerminalStatsCommand` not wired into `all-stats`.
- Reload asymmetry: `env-edit`→`rb-modules` rebuilds produce new objects while
  holders keep stale refs; `rb-tools` covers only tools+HTTP clients.
- Fix: route stray knobs through config modules; add the 4 missing stats
  commands + wire terminal-stats into all-stats; document reload semantics.

---

## SHOULD FIX — strong recommendation before stable

### S1. Consumer-thread creation unbounded on terminal path (conc-M5)
Every `execute()`/`startCommand` spawns a thread; only the interactive slot is
 gated. Add a concurrency cap knob or route through worker pool.

### S2. Docs truth fixes (known-issues lens H1, M1-M3 + lows)
- known-issues.md:357-364 — non-idempotent retry claim is wrong (default OFF);
  document `HTTP_REQUESTS_RETRY_NON_IDEMPOTENT_METHODS`.
- "no @Deprecated members" false — `getExecutionWorkerPool()` exists;
  consider removing or hardening it (also API-L2).
- Java range `[21,)` vs docs `[21,22)`; jackson-bom 3.3.1 vs 3.3.0;
  `--change-args` inert bullet describes wrong surface; degraded chain-exec
  silent-skip undocumented; `$`-prefix bypasses interactive guard undocumented.

### S3. Vault/String secret residuals (SEC-A4/A5) — document or reduce
Framework-forced String copies (HttpResponse body, Ssl ctor) — at minimum
acknowledge in code comments like VaultServerAdapterModule already does.

### S4. `LxCommandInt.fetchInteractiveInput()` default-true trap (API-M5)
Every downstream command that forgets the override can occupy the single
interactive slot. Consider default-false for 2.0.0 (BC break — user decision)
or loud warning on override absence.

### S5. Unprefixed env-var namespace collisions (API-L4)
`SSL_ENABLED`, `VAULT_PORT`, `TLS_VERSION` etc. can be silently set by consumer
environments. Document reserved names; renaming is BC-break — decision needed.

### S6. ModuleManager consumer-surface sharp edges (API-H2/L1)
Raw-Object `getAdditionalModules` cast trap; one-way latches not resettable in
prod; `ProcessingResult` used for side-effect logging. Document the safe
patterns (`requireAdditionalModule`) in migration/consumer docs.

---

## ACCEPT / DEFER — document, don't block release

- SEC-A6 trust-everyone Vault TLS fallback (double opt-in, logged) — document.
- SEC-B1 sensitive-name heuristic limits — document; consumers must name
  secret env vars with keywords.
- Concurrency L1-L9 minor races/bounds — schedule post-release hardening.
- jcstress gaps (9 areas: terminal engine, progress, metrics, file sink) —
  add incrementally; not release-blocking but should be on the roadmap.
- API-M4 Jackson 3 (`tools.jackson`) + Spring Boot 4 hard requirements —
  publish a consumer-compat note; unavoidable, document loudly.
- API-L3 no released baseline tag — resolved BY this release (tag = baseline).
- Unbounded `pendingContinuationLine`, `SHARED_STATES`, dead catch — trivial,
  batch into a cleanup commit if convenient.

---

## Recommended fix wave (if user approves full pre-release pass)

Wave 1 (blockers, ~6 steps): B1 capture masking → B5 not-set guard →
B2 bounded registries (5 sites) → B3 lock discipline (4 sites) →
B4 japicmp/release baseline → B6 env-knob/stats gaps.
Wave 2 (should-fix): S1 thread cap, S2 docs corrections, S3 comments,
S4/S5/S6 decisions needed from user (BC implications).
Wave 3: gates (mvn verify + concurrency profile + check-docs) → version bump
to stable → tag → push (explicit request required).
