# Review — ur-16 r2 (break inventory fix-cycle verification)

**Verdict: APPROVED**

Scope: `plan/universal-registry/research/break-inventory.md` (§B–§E re-read in
full), `CHANGELOG.md` `[2.0.0-beta-01]` diff region, `STATUS.md` ur-16 row +
fix-cycle log entry, and spot-checks against `reviews/review-ur-07.md`,
`review-ur-05.md`, `review-ur-06.md`, `review-ur-08a.md`,
`core/.../tools/debugging/LogEvent.java`, `ProcessingResult.java`.

## r1 findings — disposition

### F1 (missing divergences) — RESOLVED

- **B8** (break-inventory.md:117): "~30 extra INFO lines during terminal
  construction/startup (one per registered command)" — matches
  review-ur-07.md:41 verbatim in substance ("one `register()` result per
  `placeCommand`, on top of the existing 'was placed' line"). Correctly
  classified as consumer-observable log-volume change, same class as B5.
- **B6 amendment** (:115): now states duplicate registration emits TWO lines
  (store WARNING + module ERROR vs one CHM line) and folds in the ur-05 O6
  exists/register-race WARNING — matches review-ur-08a.md:137-139 (O1) and
  review-ur-05.md:48 (O6) exactly.
- **B9** (:118): `exists()`→`replace()` upsert resurrection — accurately
  restates review-ur-05.md:43 (O1): universal `replace` is upsert, CHM
  `replace` returned false on absent, narrow concurrent remove+replace
  window, facade pre-check preserves update-only contract single-threaded.
  Migration note correctly scopes observability to concurrent interleavings.

### F2 (ur-06 hardening notes) — RESOLVED

§D (:160-169) now carries both items, faithful to review-ur-06.md:46-47:
- O1: keyed-only 2-arg `storeFixedRootModule` accepts the three PAIRED
  fixed-root keys; keyed-only write can diverge from typed pair; 3-arg
  pair-validating overload does not cover this path.
- O2: typed `addModule(Class,T)` lacks a fixed-root-type guard; protection
  relies on composition-root paths.
Both correctly labeled pre-existing and recorded per reviewer request.

### F3 (docs/2.0.0 frozen-snapshot) — RESOLVED

§E (:179-186) records an explicit orchestrator ruling: docs/2.0.0 edits
ACCEPTED de-facto until doc-06 migration, with the same precedent cited in
r1 (ur-03, ki-09, ki-14; no top-level copies yet). The fix-12 citation is
re-framed as the behavior-note practice rather than the superseded freeze
rule — a fair reading of the r1 concern.

### F4 (useAndClear action-skip + CHANGELOG) — RESOLVED

- B4 (:113) now states explicitly: rejected `useAndClear` "skips the action
  entirely (all-or-nothing: no copy, no zero, no action execution; the
  secret stays stored and active)". Matches the ur-07-r2 fix-cycle
  description in STATUS.md:45.
- CHANGELOG gained the LOCKED-store bullet (:222-228) covering
  put/remove/clear honest failure, ACTIVE-not-zeroed semantics, AND the
  useAndClear action skip — accurate vs B4.

### F5 (LogEvent status derivation) — RESOLVED

§C (:138-144) records the check as a verified NON-divergence. Spot-checked:
`LogEvent.java:110` derives `logStatus == null → Boolean.TRUE.equals(success)
? INFO : ERROR`; `ProcessingResult.java:116` derives `success ? INFO : ERROR`
on a primitive boolean. The inventory honestly notes the only delta
(nullable `Boolean` success → ERROR) and correctly argues it is unreachable
because events are built from `ProcessingResult` whose `success` is
primitive. Accurate; closes the review-ur-10 watch item.

## CHANGELOG accuracy

The two new `### Changed` bullets (:217-221 registry-store log volume covering
B8 + B6; :222-228 LOCKED-store honest-failure incl. action skip) are accurate
descriptions of the documented behavior. ur-16-attributable Changed bullets
now total 7 (ProcessingResult rewire :194, getRegistryStore :202, empty-key
:207, fixed-root pair validation :210, registry-op event :214, log volume
:217, LOCKED honest failure :222) — the STATUS.md correction from "4" to 7
is consistent with the actual diff (r1's "5" count plus the 2 new bullets).

## New-error scan

- §B table renumbering/labels consistent; §F now says "B1–B9" (:198) matching
  the extended table; §A/B/C/D/E cross-references intact.
- No production code touched (doc-only as claimed).
- STATUS.md ur-16 row (:24) and fix-cycle log (:59) accurately summarize the
  applied fixes.

## Minor observations (non-blocking)

- §E lists only ur-16's own 4 docs files; the fifth docs/2.0.0 edit
  (module-orientation.md) was ur-03's and is correctly out of scope for this
  inventory's own-edit list — r1's "5 files" count referred to the ur-16
  *diff* vs HEAD which includes the ur-03 ride-along; not an inventory error.
- B8's "~30" figure is inherited from the ur-07 review's own estimate; the
  inventory appropriately hedges with "~".

No blocking findings. The r1 CHANGES-NEEDED items are all discharged
accurately; no new inaccuracies introduced.
