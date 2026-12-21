# Review — fix-04 r2 (re-review after CHANGES_REQUESTED)

- Step: fix-04
- Stage: implementation
- Review round: r2
- Date: 2026-12-15
- Verdict: **APPROVED**

## Evidence inspected

- Diff: `git diff -- core/src/main/java/io/github/dp3510/core/secrets/SecretManagerModule.java` (uncommitted, on `dev`)
- `core/src/main/java/io/github/dp3510/core/secrets/SecretManagerModule.java` (full file, 213 lines)
- `plan/external-audit/reviews/review-fix-04.md` (r1 verdict and blocking finding F1)
- `plan/external-audit/STATUS.md` fix-04 row and deviation log
- Command run by reviewer: `mvn -B -ntp -f core/pom.xml test -Dtest=SecretManagerModuleTest` → **Tests run: 9, Failures: 0, Errors: 0, BUILD SUCCESS** (self-produced evidence)

## F1 resolution verification

r1 finding F1: `ProcessingResult` constructed inside `synchronized (this.SECRETS)` in `get()` (`SecretManagerModule.java:87` pre-fix), violating the global convention "no `ProcessingResult` construction inside any lock/monitor (T-0002)".

Post-fix `get()` (:77-100) now:

- declares `char[] secretCopy = null;` (:86)
- inside `synchronized (this.SECRETS)` (:87-91): only `SECRETS.get(key)` + `Arrays.copyOf` — pure array work, no logging, no `ProcessingResult`
- after release: `if (secretCopy == null) return ProcessingResult.error(LogStatus.WARNING, ...)` (:93-94) and `return ProcessingResult.success(...)` (:96) — both constructed outside the monitor

This is exactly the deferred-result pattern r1 required (compute outcome inside lock, construct result after release; `GcControllerModule.java:228-235` precedent). A code comment at :83-85 documents the discipline. **F1 resolved.**

## Full synchronized-block audit (T-0002 sweep)

Every `synchronized (this.SECRETS)` block in the file re-inspected for `ProcessingResult` construction (direct or via called helper) inside the monitor:

| Block | Lines | Inside-lock content | ProcessingResult inside? |
|---|---|---|---|
| `put` | 43-47 | CHM `put` + `Arrays.fill(replacedSecret)` | No |
| `get` | 87-91 | `SECRETS.get` + `copyOf` | No (fixed) |
| `remove` | 113-117 | `SECRETS.remove` + `fill` | No |
| `clear` | 140-146 | keySet iterate + `remove` + `fill` | No |
| `use` | 163-169 | `SECRETS.get` + `copyOf` | No |
| `useAndClear` | 193-200 | `remove` + `copyOf` + `fill` | No |

`exist` (:64) and `keySet` (:129) remain lock-free and touch only keys — correct, unchanged. No other synchronized blocks exist in the file. **No remaining T-0002 violations.**

## Regression check against r1 acceptance criteria

- put() zeroes replaced array inside lock — intact (:44-46).
- Fetch+copy serialized against mutators — intact in `get`/`use`/`useAndClear`; all mutators (`put`/`remove`/`clear`) hold the same monitor.
- User `SecretAction` outside the lock — intact: `action.execute(secretCopy)` at :172 and :203, after the synchronized blocks close; `finally` zeroing at :175 and :205-206.
- `useAndClear` zeroes removed stored array inside lock (:199) before releasing — intact.
- Public contract unchanged — same signatures, same return values, same not-found WARNING semantics; `get` now copies once and returns that copy (previously copied inside the return expression — equivalent observable behavior).
- Style — parameter-per-line signatures, `ProcessingResult` returns, catch→`ProcessingResult.error(EXCEPTION, ..., e)`, 4-space/LF; new comments are sentence-case English ending with periods.

No other files were touched by this fix cycle beyond the previously approved fix-04 diff (`git status` shows the same unrelated working-tree modifications from other in-flight steps; `SecretManagerModule.java` and `SecretManagerModuleTest.java` carry the fix-04 changes).

## Findings

None blocking. r1 non-blocking observations N1–N3 remain as recorded (cosmetic import ordering in test file; bounded stress-test worst-case join time; `clear()` iteration under full serialization — all previously judged non-blocking, unchanged).

## Re-review requirement

None — step is APPROVED.
