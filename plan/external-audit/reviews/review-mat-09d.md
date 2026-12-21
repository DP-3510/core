# Review — mat-09d (module-boundary kill/throw fault-injection tests)

**Verdict: APPROVED**

Reviewer: independent subagent review, 2026-12-16/17. Scope: 7 new test files / 22 `@Test`, tests-only claim, spec `plan/external-audit/research/mat-09-decomposition.md` §mat-09d.

## 1. Files reviewed (all NEW, untracked, under `core/src/test/`)

| File | @Test | Legs vs spec |
|---|---|---|
| `execution/ExecutionListenerFaultInjectionTest.java` | 5 | spec leg 1 (listener faults) |
| `execution/ExecutionManagerFaultInjectionTest.java` | 4 | spec legs 2+4 (progress controller, dispatch seam) |
| `execution/ExecutionWorkerPoolErrorPathTest.java` | 3 | spec leg 4 (permit gate, task Error, worker body) |
| `lifecycle/ShutdownRegistryMutationCharacterizationTest.java` | 2 | spec leg 3 (registry mutation during shutdown) |
| `tools/network/NetworkBodyReaderErrorPathTest.java` | 2 | spec leg 4 (body-reader boundary) |
| `tools/adapters/VaultServerAdapterErrorPathTest.java` | 3 | spec leg 4 (secrets-fetch boundary) |
| `core/CoreStarterBootstrapErrorTest.java` | 3 | spec leg 5 (bootstrap fault — spec allowed "add only if distinct boundary uncovered"; the Error-escape-at-`processing()` boundary is distinct from mat-07's late-bootstrap-failure result legs) |

Total 22 — matches claim.

## 2. Source-claim verification — all confirmed against `src/main`

- **Per-listener catch is Exception-only**: `TaskRunExecutionSupport.notifyTaskRunFinished` inner catch `catch (Exception e)` (line 368) and outer catch `catch (Exception)` (373); `fireWorkloadFinished` per-listener `catch (Exception)` (463) + outer `catch (Exception)` (468). An `Error` therefore aborts the listener loop mid-fan-out — sibling starvation characterization is **correct**, not overstated. Worker survival confirmed: `runTaskRunAndNotify` catches `Throwable` (86) and `completeTaskRunSlot` catches `Throwable` (113); the finished-notification CAS (`tryClaimFinishedNotification`, line 395) is claimed **before** the listener loop, so starvation is permanent for that event — exactly what the tests pin.
- **Manager-side notify-Error escape**: `ExecutionManagerModule.notifyWorkloadFinishedListeners` per-listener + outer catches are `catch (Exception)` (1341, 1346); `discardUnadmittedRun`'s unwind catch is `catch (Exception)` (1233) while the finalized CAS is claimed earlier (1180) — the reflective test's `InvocationTargetException`/`Error` propagation and second-call `Boolean.FALSE` are faithful to source.
- **Progress best-effort vs Error escape**: `startWorkloadProgress`/`startTaskProgress` catch `catch (Exception)` → `null` session (1479, 1512); `runWorkload` outer catch is `catch (Throwable)` (548) → `rollbackEscapedRun`. Progress Error fires at line 392, **before** `escapedRun` is assigned (477) and before `attachRegisteredListeners` (491) — so "no result leak, zero listener notifications, manager survives" assertions are exactly right.
- **Dispatch-Error rollback**: `scheduleWorkload` Error → `catch (Throwable)` → `rollbackEscapedRun` → run is in `activeRuns` (put at 512, before schedule at 531) → `forceFinalizeRun` → exactly one FAILED `onWorkloadFinished` via the shared CAS (1067), `activeRuns.remove` + `inFlightRuns.decrementAndGet` (1073-1074). Assertions match.
- **Permit-gate Error**: `resolveLiveCeiling()` is called **inside** `synchronized (this.permitGate)` (353-354) and deliberately has no catch (comment 476-479); `acquirePermitUnits` outer catch is `catch (Exception)` (406) → Error escapes the monitor to `runSubmittedTask`'s inner `catch (Throwable)` (440) → task runs permit-free. Distinct from ki-16's acquirePermit-override and mat-09e's OOM variant — claim accurate. Installing the faulting `LxPerformanceConstraintsInt` **post-ctor** is required and correctly done (ctor resolves boot ceiling once via `resolvePoolCeiling`, which itself catches only `Exception` — an early-installed Error fake would have been swallowed to ceiling=1, a different leg).
- **Network legs**: `HttpResponseBodyReaderModule.run()` catches `IOException`/`RuntimeException` only (105-112); `finally` closes the stream (113-117) and `exception` stays null — direct-leg assertions correct. Through `trySend`: daemon `http-body-reader-thread` dies silently on the Error; join loop sees `!isAlive` → `classifyFailure(BODY_READ, null, ...)` → null-throwable leg; `tryToBufferStreamBody` wraps it as `"The response body stream could not be read; " + msg` (858) — both asserted substrings verified in source.
- **Vault legs**: `fetchSecrets` wraps body in `catch (Exception)` (95); sender's send-window catch is `catch (RuntimeException)` (410) — a synchronous `Error` from `sendAsync` escapes both layers. RuntimeException control → `ProcessingResult.error(SECURITY, "The request to Vault could not be sent.")` (84) — matches.
- **Bootstrap legs**: `CoreStarterModule.processing` outer catch is `catch (Exception)` (282) with the `FAILED` lifecycle write inside it (283) — an `Error` escapes `processingWithResult()` with no result and no FAILED write; progress session never completed. `MAIN_MODULE_APP_NAME` is read by `MainModuleBuilder` (BASIC_MODULE_KEYS, line 55/330); `TLS_VERSION` by `NetworkModuleBuilder` (ADDITIONAL_MODULE_KEYS, line 63/335) — the two chosen fault keys genuinely sit at the claimed depths. All intermediate catches are `catch (Exception)` — verified in `ModuleBuilderControllerModule` (103, 123, 318, 365).
- **Shutdown legs**: `drainExecutionWorkloads` fetches `ModuleManager.getModule(LxExecutionManagerInt.class)` once (218) before `requestGlobalShutdown` (228) — fetch-once semantics confirmed; `shutdown()` returns the stored `SHUTDOWN_RESULT` instance verbatim (81-82), so `assertSame` is correct; latch rendezvous (`enteredLatch`/`releaseLatch`) is deterministic, no sleeps-as-sync.

## 3. Harness/seam usage — correct

`FaultPolicy.once().asError(...)` / `.asException(...)`, `FaultPolicy.sneakyThrow`, `ModuleFaultSupport.capture*/install*/restore*` (typed + fixed-root progress controller), `RecordingProgressController.forceResult/setThrowable`, `FakeExecutionListener` per-callback policies, `ScriptedHttpClient.alwaysThrowing/responding`, `StubHttpResponse` — all used per their documented contracts; capture/restore hygiene in `@BeforeEach`/`@AfterEach` plus `ModuleManager.resetForTests()` and pool `shutdown(1000)` cleanup. Waits are `CountDownLatch.await` or bounded `Thread.sleep(5)` poll loops with deadlines — spec-compliant, no sleeps-as-sync. No `@Tag` — all tests <1 s, consistent with the mat-06 rule.

## 4. src/main untouched

All 7 files are new test sources; the assertions required no production changes (the characterization tests pin *existing* catch-`Exception`-only behavior). The working tree's `src/main` modifications belong to other EPIC sub-steps, not mat-09d. Sibling mat-09e's one-line `import io.github.dp3510.core.execution.spi.CycleControllerInt;` in `ExecutionManagerFaultInjectionTest.java:18` is present, used at line 222, no duplicate — verified benign (it was a hard compile error without it).

## 5. Matrix citation-appends — accurate

`feature-test-matrix.md` (gitignored plan tree): 10 rows citation-appended — IFC-EXE-12, IFC-NET-01, IFC-PRG-01, MOD-CORE-03, MOD-EXE-01, MOD-EXE-03, MOD-LFC-01, MOD-TOOL-02, MOD-NET-01, MOD-NET-02 — every row already `covered`; totals unchanged at 229 = 220/7/2 (line ~463). Verified each new class name appears in the claimed rows.

## 6. Spot-run — green

```
mvn -B -ntp -f core/pom.xml test -Dtest='ExecutionListenerFaultInjectionTest,VaultServerAdapterErrorPathTest,CoreStarterBootstrapErrorTest'
→ Tests run: 11, Failures: 0, Errors: 0 — BUILD SUCCESS
mvn -B -ntp -f core/pom.xml test -Dtest='ExecutionManagerFaultInjectionTest,ExecutionWorkerPoolErrorPathTest,ShutdownRegistryMutationCharacterizationTest,NetworkBodyReaderErrorPathTest'
→ Tests run: 11, Failures: 0, Errors: 0 — BUILD SUCCESS
```
All 22 mat-09d tests pass in isolation on the current tree. (mat-09e's STATUS noted transient full-suite redness from concurrent `mvn clean` wiping `target/` mid-run — resolved; not attributable to these files.)

## 7. Vault `assertNotWiped` finding — correctly characterized, one nuance for the backlog

Verified against `VaultServerAdapterModule.fetchSecrets` (lines 55-63, 98-103): locals `secretPath`/`secretToken` are declared null and assigned **only after both** `secretManager.get()` calls return; the `finally` runs on the Error path but sees nulls → the already-fetched path `char[]` is never `Arrays.fill`-wiped. The test's `assertNotWiped` (`array[0]=='s'`) is non-vacuous — a real wipe would zero it.

**Nuance (not a defect of the test):** the gap is **not Error-specific**. *Any* throwable escaping between the two `get()` calls — including a `RuntimeException` that `catch (Exception)` at line 95 *does* catch and convert to a result — leaves `secretPath` null and the secret unwiped. The characterization pins the Error leg accurately and does not claim Error-only scope, but the hardening-backlog item should be written as "locals assigned too late; wipe missed for any throwable between the gets," and a future Exception-leg test would strengthen it. Recommend the orchestrator carry this wording into the B-* backlog entry.

## Minor notes (non-blocking)

- `ExecutionWorkerPoolErrorPathTest.awaitCounter` (lines 246-258) is defined but never used — dead private helper, harmless.
- `ExecutionListenerFaultInjectionTest` uses an anonymous `Executable` + fully-qualified names in places (style deviation from the file's own helper pattern) — cosmetic only.
- Full `mvn clean verify` / `-Pall-tests` EPIC gate remains pending per mat-09 EPIC exit criteria (mat-09e/f outstanding) — outside this sub-step's scope.
