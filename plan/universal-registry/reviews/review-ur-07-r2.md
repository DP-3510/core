# Review ur-07 r2 — SecretManagerModule result-honoring fix cycle

- step: ur-07 (fix cycle for r1 finding F1)
- reviewer: independent (r2 verification)
- branch: dev (all initiative work is uncommitted in the working tree)
- verdict: **APPROVED**

## Scope

Re-verified `core/src/main/java/io/github/dp3510/core/secrets/SecretManagerModule.java` (full file), `core/src/main/java/io/github/dp3510/core/terminal/TerminalModule.java` (diff context), `core/src/main/java/io/github/dp3510/core/registry/RegistryModule.java` (keyed op semantics: `applyKeyedReplace`/`applyKeyedRemove` LOCK gate, tombstone retention, `KEYED_INDEX` removal on tombstone), `ProcessingResult` factory signatures, and `SecretManagerModuleTest` (12 tests). Re-ran the targeted suite.

## 1. Every mutation path honors the store result — PASS

All four mutation paths (`put`, `remove`, `clear`, `useAndClear`) now capture the `ProcessingResult<Boolean>` of the store op and gate every `Arrays.fill` on `getSuccess()`:

- **put** (`:87-98`): `storeResult` captured inside `SECRET_LOCK`; `replacedSecret` zeroed only when `storeResult.getSuccess()`; failure returns `ProcessingResult.error(storeResult.getLogStatus(), ...)` — the store's WARNING (LOCKED) or ERROR status propagates honestly. The displaced array can never be zeroed while still ACTIVE because zeroing happens only after the atomic swap succeeded, and the fetch+replace pair stays inside the one monitor.
- **remove** (`:173-186`): array fetched inside `SECRET_LOCK`; `removeResult` captured; zero only on success; rejection propagates `removeResult.getLogStatus()`. Absent key (`secret == null`) skips the store call and reports success — identical to the old CHM silent-absent semantics, and correct under LOCKED too (nothing to remove).
- **clear** (`:214-230`): per-key zero only on successful `remove()`; rejections set `removalRejected` and are reported once as a single ERROR after the sweep. See §3.
- **useAndClear** (`:283-310`): copy made and stored array zeroed only inside the `removeResult.getSuccess()` branch; on rejection the action is NOT executed, an ERROR is logged, and the still-ACTIVE array is untouched. See §2.

`SECRET_LOCK` still wraps every fetch-or-mutate sequence (`put :88`, `get :140`, `remove :174`, `clear :215`, `use :249`, `useAndClear :285`). Lock ordering is consistently `SECRET_LOCK -> MUTATION_LOCK` (store ops acquire the store's own monitor internally); no path acquires them in reverse, so no deadlock cycle. T-0002 holds: the module constructs no `ProcessingResult` inside `SECRET_LOCK` — results are captured inside and built after release (`get` explicitly comments this at `:136-138`).

No missed 4th mutation path: `exist`/`get`/`keySet`/`use` are read/copy paths that never mutate the store; `use` already zeroes only its private copy in `finally`.

**put("", secret)** is rejected up front (`:66-69`) with an honest ERROR — the deliberate documented divergence from CHM (empty key is unrepresentable in the keyed store). Correct call.

## 2. useAndClear all-or-nothing — PASS (defensible)

On rejected removal the action is skipped and the secret remains stored and retrievable. This is the honest choice: executing the action would hand the caller a secret it believes was cleared, and the stored array would remain live anyway — strictly worse than reporting failure. Old semantics are preserved in every reachable state: CHM `remove` could not fail, so "action always runs when the secret exists" held only because failure was impossible; the skip path is reachable solely through LOCKED, which is already a violated consumer-owned-store convention. Grep confirms **no production caller of `useAndClear` exists in this repo** (interface docs + `LxRemoteSecretsSourceInt` javadoc only; `SslSetterModule` uses `use`, which is unchanged). Downstream callers that do use it get a logged ERROR and an intact secret — recoverable, never a silent wrong state.

## 3. clear() partial-failure semantics — PASS

Per-key zero happens only after that key's `remove()` succeeds; rejected keys keep their ACTIVE arrays. The sweep cannot interleave with other module mutations (all under `SECRET_LOCK`), so the only divergence source is out-of-contract direct store access via `getRegistryStore()` — already documented as dangerous-use. The single post-sweep ERROR (`:229-230`) honestly reports "not fully cleared"; the store additionally logs its own per-key WARNING/ERROR rejection, so no failure is silent and there is no misleading double-report of the same event (store result + module summary are distinct layers, matching house style). Mixed end-state (some keys removed+zeroed, rejected keys intact) is exactly what the logs describe. `clear()` is `void` per the interface, so log-only reporting is contract-bound.

## 4. New tests are non-vacuous — PASS

- `testLockedStorePutKeepsActiveSecretAndFails` (`:113-136`): on r1 code `put` discarded the store result, zeroed `replacedSecret`, and returned success — both `assertFalse(putResult.getSuccess())` and the per-char `"secret"` assertions would fail. Also covers the absent-key put under LOCKED (`:134-135`).
- `testLockedStoreRemoveUseAndClearKeepActiveSecret` (`:139-172`): on r1 code `remove` zeroed the ACTIVE array and `useAndClear` zeroed it and ran the action — `assertFalse(actionExecuted[0])`, the char assertions, and `exist("key")` all fail on r1. Also exercises `clear()` under LOCKED (`:168-171`).
- `testEmptyKeyIsRejected` (`:175-185`): on r1 code `put("", ...)` reached `replace`, which rejected the empty key, the result was discarded, and success was reported — `assertFalse` fails. Non-vacuous.

`requestLock()` on the NON-ROOT consumer store is confirmed unprivileged (`RegistryModule.requestLock()` has no privilege gate; only `requestUnlock` variants take a token). `resetForTests` in sibling suites keeps each test's manager fresh, so the LOCKED state cannot leak between tests.

## 5. Test run — PASS

`mvn -B -ntp -f core/pom.xml test -Dtest='SecretManagerModuleTest,TerminalModuleTest,RegistryBootstrapModuleTest,RegistryModuleTest,RegistryManagerModuleTest,RegistryProtectionTest,ModuleManagerModuleTest,ModuleManagerRuntimeTest'` → **84 tests, 0 failures, 0 errors** (SecretManagerModuleTest now 12, up from 9). Matches the fix-cycle claim exactly.

## 6. New issues introduced by the fix — none blocking

- **TerminalModule unchanged on the F1 axis** — `placeCommand`/`replaceCommand`/`removeCommand` still discard store `ProcessingResult`s and report unconditional success. This is acceptable per r1's own scoping ("mirror only if trivial… commands carry no secret material; lower stakes"): the exists-guards preserve absent-noop and winner-keeps semantics, a LOCKED store degrades to success-without-effect with the store's own WARNING logged — same accepted-deviation class as ur-05 O6. Info-level note, not a change request.
- **Double-logging**: a rejected `put`/`remove` produces the store's own rejection log plus the module's propagated-status message — two distinct layers, consistent with the every-`ProcessingResult`-logs convention. Not a defect.
- **Status propagation**: `ProcessingResult.error(storeResult.getLogStatus(), ...)` correctly carries WARNING (LOCKED) rather than forcing ERROR — honest severity.
- **N1 (carried from r1, info)**: two live `SecretManagerModule`/`TerminalModule` instances share the fixed store id; only the first registers with the manager. Unchanged, observability-only.
- `getRegistryStore()` dangerous-use contract comments are present on both modules (`SecretManagerModule.java:41-49`, `TerminalModule.java:84-91`) — r1 requirement 2 satisfied.

## Conclusion

F1 is fully resolved: no path can zero a still-ACTIVE or still-stored `char[]`, every rejection propagates honestly, `SECRET_LOCK` coverage and T-0002 are intact, the empty-key divergence is deliberate and documented, `clear()`/`useAndClear` failure semantics are defensible, and the three new tests genuinely pin the r1 hole. **APPROVED.**
