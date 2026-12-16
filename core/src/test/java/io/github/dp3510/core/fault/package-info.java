// mat-09a fault-injection test harness (tests-only, no production code).
//
// Packages:
//   io.github.dp3510.core.fault            — FaultPolicy (never/once/
//       nth/always + Exception/Error/
//       RuntimeException factories) and ModuleFaultSupport (ModuleManager
//       install/restore helpers for the fakes).
//   io.github.dp3510.core.fault.http       — scripted HttpClient stubs
//       (ScriptedHttpClient outcome queue, HangingHttpClient with
//       release(), ResettingHttpClient connection-reset leg) plus the
//       shared StubHttpResponse / FailingInputStream / StalledInputStream
//       / EndlessBodyInputStream helpers extracted from the network
//       test files.
//   io.github.dp3510.core.fault.modules    — throwing/recording fakes for
//       the role interfaces used at module boundaries:
//       LxNetworkClientInt (FakeNetworkClient), LxProgressControllerInt/
//       LxProgressSessionInt (RecordingProgressController/Session),
//       LxMemoryManagementInt (FakeMemoryManagement),
//       LxExecutionListenerInt (FakeExecutionListener),
//       LxAppActivityListenerInt (FakeAppActivityListener), and the
//       LxTaskInt task fakes LatchTask/ThrowingTask.
//
// Usage rules:
//   - Install fakes via ModuleFaultSupport (typed storeModule for plain
//     role interfaces, fixed-root setters for LxNetworkClientInt and
//     LxProgressControllerInt); ALWAYS pair with the captured restore in
//     @AfterEach or call ModuleFaultSupport.resetModuleManager().
//   - Drive per-call faults with FaultPolicy: shouldFire() counts
//     atomically, createThrowable() builds a fresh throwable per fire.
//     asError(...) produces a real java.lang.Error — required to probe
//     catch (Exception)-only paths (ki-16 theme).
//   - Throwing fakes propagate via FaultPolicy.sneakyThrow, so checked
//     Exception kinds work even where the interface declares no throws.
//   - Determinism: fakes record calls and park on latches; never use
//     sleeps as synchronization. Harness classes carry no @Tag — they
//     are not tests.
package io.github.dp3510.core.fault;
