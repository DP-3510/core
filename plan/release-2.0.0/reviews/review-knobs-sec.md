# Review — KNOB-FORMALIZATION + SEC-RESIDUALS + CONCAT-LOWS (r1)

- Step: release-2.0.0 knob formalization (ExecutionModule BATCH_* knobs,
  TerminalConfigurationsModule 10th knob) + SEC residual comments +
  concat LOWs (dead-catch justification, initTerminal monitor refactor)
- Stage: implementation review, round 1
- Date: 2026-12-22
- Verdict: **APPROVED**

## Evidence inspected

Read in full:

- `core/src/main/java/io/github/dp3510/core/modules/ExecutionModule.java`
- `core/src/main/java/io/github/dp3510/core/builders/env/modules/ExecutionModuleBuilder.java`
- `core/src/main/java/io/github/dp3510/core/execution/BatchDistributionStrategyModule.java`
- `core/src/main/java/io/github/dp3510/core/modules/TerminalConfigurationsModule.java`
- `core/src/main/java/io/github/dp3510/core/builders/env/modules/TerminalConfigurationsModuleBuilder.java`
- `core/src/main/java/io/github/dp3510/core/core/ModuleManager.java` (getExecutionModule :380,
  initTerminal :1141-1171)
- `core/src/main/java/io/github/dp3510/core/execution/ExecutionWorkerPoolModule.java`
  (resolveExecutionModule :628-646, dead-catch :438-448)
- `core/src/main/java/io/github/dp3510/core/terminal/engine/TerminalConcurrencyGateModule.java`
- `core/src/main/java/io/github/dp3510/core/terminal/TerminalCommandControllerModule.java` (:77-84)
- `core/src/main/java/io/github/dp3510/core/terminal/available_commands/status/TerminalStatsCommand.java` (:72-109)
- `core/src/main/java/io/github/dp3510/core/setters/SslSetterModule.java`
- `core/src/main/java/io/github/dp3510/core/loaders/remote/secrets/NetworkSecretsLoaderModule.java`
- `core/src/main/java/io/github/dp3510/core/tools/Output.java` (isSensitiveName :495-560)
- `core/src/main/java/io/github/dp3510/core/secrets/SecretManagerModule.java` (use() wipe :260-289)
- `core/src/main/java/io/github/dp3510/core/modules/ClientsModule.java` (trust-every-one default false :102)
- `git diff` of ModuleManager.java, BatchDistributionStrategyModule.java,
  ExecutionWorkerPoolModule.java, TerminalConfigurations*.java
- Test files: ExecutionModuleTest, ExecutionModuleBuilderTest,
  TerminalConfigurationsModuleBuilderTest, TerminalConfigurationsReloadTest,
  BatchDistributionStrategyModuleTest

Commands run (reviewer-produced evidence):

- `mvn -q test -Dtest='ExecutionModuleTest,ExecutionModuleBuilderTest,TerminalConfigurationsModuleBuilderTest,TerminalConfigurationsReloadTest,BatchDistributionStrategyModuleTest,ModuleManagerTest'`
  in `core/` — exit 0. Surefire reports (this run, 23:41):
  ExecutionModuleTest 8/0, ExecutionModuleBuilderTest 16/0,
  TerminalConfigurationsModuleBuilderTest 9/0,
  TerminalConfigurationsReloadTest 7/0,
  BatchDistributionStrategyModuleTest 3/0 — all green, 0 failures/errors.
  Note: no class literally named `ModuleManagerTest` exists; the
  ModuleManager*Test classes present (ModuleManagerModuleTest 15,
  ModuleManagerSecurityTest 8, ModuleManagerRuntimeTest 16) also report
  0 failures in this run's reports.
- Grep sweep of all `target/surefire-reports/*.txt`: no Failures/Errors > 0.
- Lambda check on touched test files: only `->` occurrences are inside
  comments; production diff uses anonymous inner classes per DP-3510 style.

## Findings

### Blocking

None.

### Verification against acceptance criteria

1. **Knob formalization — PASS.** Both fields are `public final` on
   ExecutionModule (:34-35), parsed once in ExecutionModuleBuilder
   (:142-143) via `environment.parseInt/parseLong`, included in the
   all-or-nothing `getSuccess()` chain (:161-162), capacity validated
   `>= 1` (:89-92). `BATCH_OFFER_TIMEOUT_MS` intentionally accepts any
   long (`<= 0` = block-until-space) — documented in builder comment
   (:139-141), module javadoc (:30-35) and distributor contract; this is
   the declared semantic, not a missing validation. Absent-module
   defaults (1024 / 30000) match the no-arg ctor exactly. All four
   pre-existing ctor signatures preserved and delegate with the same
   defaults (:86-101, :120-137, :158-177) — BC intact; fullest 18-arg
   ctor appends the two params last.

2. **BatchDistributionStrategyModule — PASS.** No `getEnvironment()`
   import or call remains; `createBatchDistributor()` resolves the
   latched module via `ModuleManager.getExecutionModule()` with
   absent-module/exception fallback to `new ExecutionModule()`
   (:338-351) — same shape as `ExecutionWorkerPoolModule
   .resolveExecutionModule` (:628-646), which additionally honors an
   explicit ctor arg (not applicable here). Overflow policy
   block-with-timeout → fail-fast intact (:258-267); `Math.max(1,
   queueCapacity)` defends the queue bound (:231). Public
   `ENV_*`/`DEFAULT_*` constants retained for BC (:51-54).

3. **TerminalConfigurations 10th knob — PASS.** Field + no-arg default
   32 + 9-arg delegating ctor (:53-76, BC) + 10-arg ctor; builder parses
   with default 32, `>= 1` validation (:87-90), all-or-nothing (:121).
   `$ term-stats` prints the EFFECTIVE live value plus in-flight count
   (TerminalStatsCommand :99-102). The deliberate dual-path (module field
   bootstrap-latched; `TerminalConcurrencyGateModule` still live-resolves
   the same env name/default/rule) is documented on the module javadoc
   (:15-20), the builder (:107-109), the gate (:20-29) and the stats
   command (:95-98) — internally consistent, no hidden divergence.

4. **ModuleManager.initTerminal refactor — PASS.** Construction
   (`new TerminalModule(daemonThread)`) and `emitModuleEvent` now run
   outside `synchronized(ModuleManager.class)`; the monitor guards only
   the null-check + `storeFixedRootModule` pair (:1162-1167), identical
   discipline to `initExecutionManager` (:1106-1114). The early
   unsynchronized `getModule != null` return (:1148) is a benign
   fast-path — the in-monitor recheck is authoritative. A racing loser
   discards an instance whose ctor starts no threads (verified:
   TerminalModule ctor is field assignment only per the comment and
   prior review context). Event now emits after registration rather than
   before it inside the monitor — strictly better ordering, no consumer
   depends on the old order (event is advisory).

5. **SEC comments — PASS, accurate.**
   - SslSetterModule (:39-45): verified `SecretManagerModule.use()`
     copies to `secretCopy` and `Arrays.fill(secretCopy,'\0')` in
     `finally` (:270-284) — the "char[] wiped after use() returns" claim
     is true, and Spring `Ssl` indeed exposes only `String` password
     setters, so the unwipeable-`String` residual is framework-forced.
     Not overstated ("accepted residual exposure; do not fix").
   - NetworkSecretsLoaderModule SEC-A6 (:62-71): trust-every-one client
     is opt-in (`TRUST_EVERY_ONE_HTTP_CLIENT_FALLBACK_ENABLED` default
     `false`, ClientsModule :102) and a `LogStatus.SECURITY` line is
     emitted on every successful fetch through it (:82-83) — comment
     matches code. String-copy residual comments (:126-131, :150-153)
     are accurate (`JsonNode.asString()`/`String` locals are
     non-wipeable; only the `char[]` from `toCharArray()` is).
   - `Output.isSensitiveName` javadoc (:499-514): correctly states the
     name-keyword heuristic, the `count` exemption, no value-based
     detection, and consumer guidance — matches implementation (:515-560).

6. **Style — PASS.** UPPER_SNAKE fields/locals per convention,
   `ProcessingResult` discipline everywhere, zero lambdas in new code
   (anonymous `Runnable`/`SecretAction` retained), exceptions converted
   at boundaries.

7. **Scope — PASS.** Diff hunks in the listed files match the implementer
   report exactly. The wider dirty tree belongs to parallel pipeline
   steps (other agents' files), not this step.

## Non-blocking observations

- `TerminalStatsCommand` :95-98 comment still says the gate is
  "pending formal TerminalConfigurationsModule wiring" — now slightly
  stale: the formal field HAS landed; what remains pending is only the
  gate consuming the latched module instead of live env (intentional).
  Cosmetic; a one-line touch-up by whoever next owns that file.
- KNOWN DEVIATIONS confirmed and accepted as scoped:
  (a) `$ exe-stats` does not print the two new ExecutionModule fields —
      `ExecutionStatsCommand` is terminal/**, outside this step's write
      scope; needs a follow-up row addition. Values are reachable via
      `ModuleManager.getExecutionModule()`.
  (b) `BATCH_*` knobs are now build-time resolved, not live — the docs
      "live-resolved exceptions" note for these two vars is stale and
      must be corrected by the docs owner (STATUS.md already flags it).
- `createBatchDistributor(int,long)` package-private overload is a
  reasonable test/embedded seam; returns `null` on internal exception,
  matching the pre-existing public method's contract.

## Re-review required?

No. Verdict stands unless the docs/stats follow-ups are folded back into
this step's scope by the orchestrator.
