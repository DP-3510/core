# Review — fix-04 (SecretManager rotation and clear/copy race fixes)

- Step: fix-04
- Stage: implementation
- Review round: r1
- Date: 2026-12-15
- Verdict: **CHANGES_REQUESTED**

## Evidence inspected

- Diff: `git diff -- core/src/main/java/io/github/dp3510/core/secrets/ core/src/test/java/io/github/dp3510/core/secrets/` (uncommitted, on `dev`)
- `core/src/main/java/io/github/dp3510/core/secrets/SecretManagerModule.java` (full file, 209 lines)
- `core/src/test/java/io/github/dp3510/core/secrets/SecretManagerModuleTest.java` (full diff)
- `plan/external-audit/sections/01-defect-fixes.md` (fix-04 schema + global conventions, line 9)
- `plan/external-audit/research/network-secrets-security.md` claim M (:103-135)
- `plan/external-audit/PLAN.md:60` (T-0002 lock discipline restated)
- `plan/external-audit/research/concurrency-contracts-time.md:41` (precedent: identical pattern classified CONFIRMED DEFECT)
- Command run by reviewer: `mvn -B -ntp -f core/pom.xml test -Dtest=SecretManagerModuleTest` → **Tests run: 9, Failures: 0, Errors: 0, BUILD SUCCESS** (self-produced evidence)

## Acceptance-criteria verification

1. **put() zeroes replaced array inside lock** — PASS. `SecretManagerModule.java:43-47`: `SECRETS.put` return captured as `replacedSecret`, `Arrays.fill(replacedSecret, '\0')` inside `synchronized (this.SECRETS)`.
2. **Fetch+copy serialized against remove/clear** — PASS. `get` :84-90, `use` :159-165, `useAndClear` :189-196 all do `SECRETS.get`/`remove` + `Arrays.copyOf` inside the same monitor; `remove` :109-113, `clear` :136-142, `put` :43-47 are the only mutators and all hold it. `exist` (:64) and `keySet()` (:125) touch keys only, never array contents — correctly left lock-free. No path can zero a stored array mid-copy.
3. **User `SecretAction` outside the lock** — PASS. `use` executes `action.execute(secretCopy)` at :168 after the synchronized block closes at :165; `useAndClear` at :199 after :196. No monitor held across user callbacks; callback reentrancy into the manager is safe.
4. **Copies zeroed in finally** — PASS. `use` :170-172, `useAndClear` :201-203; `useAndClear` also zeroes the removed stored array inside the lock (:195) before releasing. `get()` copy lifecycle unchanged (caller's duty — documented contract).
5. **Public contract unchanged** — PASS. All `LxSecretStoreInt` signatures identical; same return values (`get` not-found → WARNING error, `use`/`useAndClear` silent on null/missing); `char[]` semantics preserved.
6. **Tests** — PASS. `testPutZeroesReplacedSecret` is the deterministic primary assertion via `getDeclaredField("SECRETS")` reflection probe (same style as fix-02). `testConcurrentRemoveDuringGetNeverReturnsPartiallyClearedCopy` is bounded stress: 4 threads × 2000 iterations, `join(60000)` + `isAlive` assertion prevents hangs, every successful `get` copy asserted char-equal to the secret and wiped after inspection.
7. **DP-3510 style** — PASS with one exception (finding F1). Parameter-per-line signatures, `ProcessingResult` returns, catch→`ProcessingResult.error(EXCEPTION, ..., e)`, no signatures/lambdas in tests (anonymous classes), 4-space/LF.
8. **Targeted test run** — PASS (9/0/0, see evidence).

## Findings (ordered by severity)

### F1 — BLOCKING: `ProcessingResult` constructed inside the lock (T-0002 violation)

`core/src/main/java/io/github/dp3510/core/secrets/SecretManagerModule.java:87`:

```java
synchronized (this.SECRETS) {
    char[] secret = this.SECRETS.get(key);
    if (secret == null)
        return ProcessingResult.error(LogStatus.WARNING, "Secret [" + key + "] is not stored.");
    ...
}
```

`ProcessingResult` construction emits the log (acquires `OUTPUT_LOCK`), so this holds the `SECRETS` monitor across a logging call — exactly the lock-ordering hazard the plan's global conventions forbid: *"no `ProcessingResult` construction inside any lock/monitor (T-0002)"* (`sections/01-defect-fixes.md:9`, restated `PLAN.md:60`). The plan itself scheduled fix-08 solely to repair this identical pattern at `TerminalCommandControllerModule.java:99-101`, which research classified "CONFIRMED DEFECT (style-rule violation)" (`research/concurrency-contracts-time.md:41`). The violation is new: pre-change this return was outside any lock. Required change: compute the outcome inside the lock and construct the `ProcessingResult` after release — e.g., fetch+copy inside `synchronized`, then `if (secretCopy == null) return ProcessingResult.error(...)` outside, mirroring the deferred-result pattern documented at `GcControllerModule.java:228-235`.

Note: `use`/`useAndClear`/`put`/`remove`/`clear` correctly construct no `ProcessingResult` inside their synchronized blocks — `get` is the only offender.

## Non-blocking observations

- N1: Test file import ordering — new `java.*` imports were appended after the `io.github.*` import without the `// java` / `// own` section comments; the file never had section headers and tests are permitted normal JUnit idioms, so this is cosmetic only.
- N2: Stress test worst-case bounded wait is `threadCount × join(60000)` ≈ 240 s if a thread truly hung; acceptable for a regression guard since post-fix it completes in <1 s, and the `isAlive` assert converts a hang into a failure rather than a suite timeout.
- N3: `clear()` iterates `SECRETS.keySet()` inside the monitor; safe because every mutator holds the same monitor (CHM weakly-consistent iterator is moot under full serialization). No change needed.

## Re-review requirement

Yes — one review pass after F1 is corrected. The fix is localized to `get()`'s not-found return; re-run `mvn -B -ntp -f core/pom.xml test -Dtest=SecretManagerModuleTest` to confirm.
