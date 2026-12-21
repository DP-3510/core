# Review — mat-09f (loopback network matrix + shutdown-under-load + soak)

**Verdict: APPROVED** (3 non-blocking nits)

Spec: research/mat-09-decomposition.md §mat-09f. Files: NetworkLoopbackFailureMatrixTest (5 tests, @Tag("integration")), ShutdownUnderLoadTest (2, @Tag("concurrency")), ExecutionEngineSoakTest (1, @Tag("slow")).

1. Real loopback PASS — real HttpServer/ServerSocket/HttpClient, no stub of the loopback path; baseline 200 byte-equal assertion prevents vacuous passes. Legs: connect-refused [connect], DNS unresolvable → documented spec deviation ([connect] via UnresolvedAddressException, guarded by assumption + flagged for backlog), hang-server [timeout] at 1500 ms, mid-body close [body-read] through real body-reader path. TLS leg deferred-with-rationale (no test keystore).
2. Shutdown-under-load PASS — drain-first ordering proven via RecordingLoadMonitor capturing activeRunsAtStop==0 at performanceMonitor.stop() (ShutdownControllerModule.java:137→:216-237); exactly-once + idempotent shutdown verified; latch-synchronized (no sleep-sync except bounded poll); hardware-safe scaling.
3. Soak PASS — bounded by iteration count (200, -Dsoak.iterations override), @Tag("slow") opt-in; all 5 invariants asserted every 25 iterations + end (activeRuns==0, listener exactly-once, series baseline D18 leak guard, thread count, store sizes).
4. Tag wiring PASS — first real @Tag usages (3 classes, 8 tests); default profile excludes slow,concurrency,integration; -Pslow-tests/-Pintegration-tests/-Pconcurrency-tests/-Pall-tests profiles override.
5. Matrix PASS — 26 citation rows; totals consistent 220/7/2 of 229.
6. No src/main changes attributable; all exercised seams predate mat-09f.
7. 1307-green claim arithmetically consistent (1315 @Test total − 8 tagged = 1307).

Nits (non-blocking): ignored awaitStragglersFinished return at :268; matrix citation formatting (missing commas); hangRelease-bounded exchange.close() in finally.

Follow-ups: EPIC gate needs `mvn clean verify` (default, done — 1307 green per implementer) AND `-Pall-tests` green with soak timing recorded.
