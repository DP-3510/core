# Review — STEP C4 (Environment override-key tracking)

- Step: C4 — `Environment.isOverridden` / `fetchOverriddenKeys`
- Stage: implement → review round 1
- Date: 2026-12-15
- Verdict: **APPROVED**

## Evidence inspected

- `git diff` of `core/src/main/java/io/github/dp3510/core/tools/Environment.java`,
  `core/src/test/java/io/github/dp3510/core/tools/EnvironmentTest.java`,
  `core/src/test/java/io/github/dp3510/core/RuntimeEnvironmentTest.java`.
- Full read of `Environment.java` (185 lines) and `ModuleManager.java`
  (Environment section lines 41–93, static init line 31).
- `CoreBootstrap.java` (Builder.property → `environment.with(...)`,
  Builder.environment accepts whole Environment).
- `CoreStarter.java` lines 56–71 (`setEnvironment` replaces whole module).
- Spec: `sections/commands-and-output.md` "$ env" (lines ~92–102).
- Command run by reviewer (own evidence):
  `mvn -B -ntp -f core/pom.xml test -Dtest='EnvironmentTest,RuntimeEnvironmentTest'`
  → BUILD SUCCESS, Tests run: 14, Failures: 0, Errors: 0
  (EnvironmentTest 11 incl. 7 new override tests; RuntimeEnvironmentTest 3).

## Verification against acceptance criteria

1. **Overridden-set semantics** — correct:
   - `system()` / `of()` / public `Environment(Map)` → empty set
     (`Collections.emptySet()` when null/empty, line 32–35).
   - `with(k,v)` copies set + adds `k` (lines 148–149); `key == null` early-returns
     `this` (line 139–140) so null key is never marked — matches test.
   - `with(k,null)` removes the value but still marks `k` overridden
     (documented decision; test `testWithNullValueStillMarksOverride` asserts
     `isOverridden("REMOVED_KEY") == true` with value removed).
   - `withAll` unions `overrides.keySet()` (lines 163–164); null/empty overrides
     returns `this` unchanged.
   - Immutability: field stored as `Collections.unmodifiableSet(new HashSet<>(…))`;
     `fetchOverriddenKeys()` returns a fresh unmodifiable copy — test asserts
     `UnsupportedOperationException` on mutation and that mutating a copied set
     does not affect the Environment.
   - Minor asymmetry (non-blocking): `with(k,null)` removes the key while
     `withAll` `putAll` keeps a `key→null` entry; pre-existing `withAll` merge
     semantics, unchanged by this step, and spec only required preserving them.

2. **No signature breakage / propagation** — correct:
   - Public API unchanged: `Environment(Map)`, `system()`, `of()`, `with`,
     `withAll`, `asMap` all retain signatures; only additions (`isOverridden`,
     `fetchOverriddenKeys`) and one private constructor overload.
   - `ModuleManager.setEnvironmentVariable` → `environment.with(...)` (line 85)
     so terminal `$ edit-env-var` edits mark overrides.
   - `CoreBootstrap.Builder.property` → `with(...)` marks overrides;
     `Builder.environment`/`ModuleManager.setEnvironment`/`CoreStarter` replace
     the whole Environment, so override sets travel inside the object — no
     separate state to lose.
   - `ModuleManager` static init uses `Environment.system()` → empty overrides,
     correct baseline for `STATE = system`.
   - `asMap()` remains unmodifiable and does not expose overriddenKeys; no
     rebuild-from-map path can lose the set.

3. **Style conformance** — conforms: `// java`/`// mvn`/`// own` import
   sections, one-param-per-line signatures, `if` without braces for single
   statements, null-guard style matching existing code, no streams/lambdas in
   production code, tests use JUnit 5 + static asserts consistent with the
   existing `EnvironmentTest`.

4. **Tests** — 14/14 green, run independently by reviewer. New tests cover:
   system/of empty, with marks only own keys, withAll union + overwrite,
   immutable returned set, null key not marked, null value still marked,
   and end-to-end `ModuleManager.setEnvironmentVariable` → `isOverridden`.

## Findings

None blocking.

## Non-blocking observations

- `withAll` does not skip null-valued entries the way `with` treats null as
  removal; inherited pre-existing behavior, not a regression.
- `isOverridden(null)` returns `false` by explicit guard — consistent with
  `get`/`isSet` null handling.
- Full `mvn clean verify` remains blocked by concurrent C3 progress-line work
  (unrelated failures); env tests + compilation are green — judged per
  assignment scope.

## Re-review required?

No. Step C4 is approved; downstream `$ env`/`$ env-var` steps (C5) can rely on
`isOverridden`/`fetchOverriddenKeys` as specified.
