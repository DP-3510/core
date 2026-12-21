# PLAN CRITIC 3 — mandate coverage + gate soundness — docs-full-coverage

**Verdict: GAPS-FOUND** — architecture approved; residual mandate gaps +
two concrete extractor-soundness risks to patch into dg-01 before impl.

## Gate catches (verified)

New method w/o page → FAIL · new type → FAIL always · signature change →
FAIL (drift always enforced) · deleted method → FAIL twice (orphan page +
drift) · stage-5 wiring fits check-docs.sh pattern · `java signature`
marker collision-free (424 existing `java` fences unaffected) · canon
handles real signatures (multi-line params, generics, `public default`,
throws, field initializers with parens).

## Mandate gaps

- **G-1** Behavioral-semantics drift ungated (signature-only canon). Only
  net = freshness footer age, resettable without re-verification. → state
  human-verified residual explicitly; optional footer-vs-source-mtime
  heuristic.
- **G-2** Field initializer values ungated (canon truncates at `=`).
  `ExecutionDefaults.DEFAULT_MAX_PARALLEL_SUBTASKS`-style default drift
  invisible. → include initializer in field canon.
- **G-3** Enum constants ungated by design; new constant passes CI.
  → extract enum constants, require presence in type page.
- **G-4** `protected`/package-private silently skipped — silent failure
  mode. → FAIL-tripwire on `protected` in manifest types.
- **G-5** Package-private-but-exported types (TokenModule.TokenStateSource,
  ModuleManagerModule.HttpClientModules, WorkerPermit) ungated —
  record decision in standards.
- **G-6** Index/member-table completeness human-only — record.
- **G-7** Rollout hole: bare-FQN pending type's new members ungated until
  dg-07 — note in maintenance.md.
- **G-8** No mechanism ties prose re-verification to changed source file —
  maintenance.md policy line: commits touching `core/src/**` must
  re-verify corresponding `docs/reference/api/**` pages.

## Extractor risks (must patch dg-01)

- **R-1 (highest probability defect):** `public` members inside NON-PUBLIC
  nested types and anonymous classes (~49 nested non-public types exist —
  RegistryManagerModule.DeferredResult, SecurityContractView 10 @Overrides,
  TokenManagerModule:806 anon class). Naive brace-scan attributes them to
  the manifest type → phantom pages/FAILs. Spec MUST require depth-1-only
  member collection + non-public nested/anonymous exclusion + self-test.
- **R-2:** type-decl canon assumes single-line decl; wrapped `implements`
  would break — note in self-test (none exist today).

## Verified

8-nested-type census independently confirmed; `Outer-Inner` unambiguous;
manifest hygiene direction correct; no sealed/permits; package-info clean.
