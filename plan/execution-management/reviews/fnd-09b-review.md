# Review — FND-09b (round 1)

- Step: FND-09b — tools/adapters + root-adjacent tools orientation
- Stage: implementation review, round 1
- Date: 2026-12-15
- Verdict: **APPROVED** (build re-verification deferred to wave gate — see below)

## Evidence inspected

- `plan/execution-management/sections/01-foundation-module-orientation.md` — FND-09b step block (lines 462–480), OQ-1 (lines 529–532), OQ-3 (lines 535–536).
- `plan/execution-management/sections/03-network-adapter.md` — OQ-N2 (lines 221–223), NET-01 touches/sequencing (lines 116–142, 205–214).
- `STATUS.md` FND-09b row (line 143) + implementer notes (line 227).
- New/changed files: `interfaces/LxRemoteSecretsSourceInt.java` (new), `tools/adapters/VaultServerAdapterModule.java` (git mv from `VaultServerAdapter.java` + class rename + `implements` + `@Override`), `tools/adapters/VaultServerAddapter.java` (staged `D`), `loaders/remote/secrets/NetworkSecretsLoader.java` (diff), `BackwardCompatibilityTest.java` (diff), `tools/Output.java` + `core/core/CoreVersion.java` (diff vs HEAD).
- Baseline: `git show HEAD:.../VaultServerAdapter.java` and `git show HEAD:.../VaultServerAddapter.java`; `git grep` over HEAD and worktree.
- Reviewer-run verification: `mvn -B -ntp -f core/pom.xml clean verify` → **BUILD FAILURE**, but every compile error is in files owned by other in-flight sibling steps (see Findings §4). Implementer's recorded evidence: BUILD SUCCESS, 598 tests, 0 failures (~21s) — consistent with the FND-02b reviewer's independent 598-test green run earlier today.

## Findings

### Acceptance criteria — satisfied (with one deferred verification)

1. **`mvn clean verify` green** — implementer evidence accepted; reviewer re-run currently fails ONLY on sibling-owned files (FND-04x/FND-05/FND-07 mid-flight renames: `Terminal`→`TerminalModule` incomplete, `secrets/SecretManagerModule.java` containing `public class SecretManager` — filename/class mismatch, stale `LogOutput` references). Zero compile errors reference any FND-09b file. Final green-build proof must come from the wave gate (FND-10/NET-04/REN-08 re-verify); flagged to orchestrator.
2. **Single VaultServerAdapter remains; all callers compile** — verified. Worktree greps: `VaultServerAddapter` → 0 hits in `core/src`; `VaultServerAdapter` (word-boundary, non-Module) → 0 hits. Sole production caller `NetworkSecretsLoader` repointed to `VaultServerAdapterModule` (import line 9, instantiation line 20). `BackwardCompatibilityTest` asserts `LxRemoteSecretsSourceInt.isAssignableFrom(VaultServerAdapterModule.class)` and keeps the `fetchSecrets` signature reflection.

### Deletion of `VaultServerAddapter` — justified

`git grep VaultServerAddapter HEAD -- core/src` shows references ONLY in the file itself and `BackwardCompatibilityTest` (3 assertions). Zero production callers. It was a `@Deprecated(since="1.4.5", forRemoval=true)` pass-through subclass. OQ-3 (section 01) explicitly resolves: "RESOLVED in FND-09b (consolidate, keep `VaultServerAdapter`)". Deletion is sanctioned; `BackwardCompatibilityTest` correctly dropped the subclass assertions rather than preserving a deprecated API that the plan ordered removed.

### `VaultServerAdapterModule implements LxRemoteSecretsSourceInt` — correct

- Signature parity confirmed against `git show HEAD:VaultServerAdapter.java`: `ProcessingResult<JsonNode> fetchSecrets(HttpClient, SecretManager, String fullPathKey, String tokenKey)` — identical parameter list, order, and types. `@Override` is valid (interface declares the same signature).
- Method body preserved verbatim except the sanctioned config→module repoint (`VaultConfigurations`→`VaultModule`, `ModuleManager.getVaultModule()` — verified present at ModuleManager.java:119; `getObjectMapper` :280).
- `fetchSecrets` signature change (e.g., `SecretManager`→`LxSecretStoreInt`, `HttpClient`→`LxNetworkClientInt`) correctly DEFERRED: section 03 §1.5 assigns the sender repoint to NET-01, and FND-07 owns secrets orientation. The new interface deliberately keeps the current signature to minimize churn — acceptable and explicitly flagged by the implementer.
- Class kept `public class` non-final in `tools.adapters` package — consistent with precedent (only self-registering modules needed `final` for the `-Werror` this-escape rule, per FND-02b review).

### New interface `LxRemoteSecretsSourceInt` — justified

FND-10's audit requires every public class to be a `*Module` implementing ≥1 role interface, a value type, an enum, or an annotation. `VaultServerAdapterModule` performs I/O (not a value type), so a role interface is required. Precedent exists (`LxModuleFactoryInt` added in FND-02b for the same reason). Style conforms: `public` on interface method (matches `LxModuleFactoryInt`/`LxModuleRegistryInt`), one param per line, import sections ordered. Small scope extension, flagged — acceptable.

### Scope checks — clean

- `tools/other/**` UNTOUCHED by this step: all 3 files present (`BufferedHttpResponse`, `HttpRequestSender`, `HttpResponseBodyReader`); `HttpRequestSender.java` shows only the REN configs→modules repoint (`ClientsConfigurations`→`ClientsModule`, `ModuleManager` package move) attributable to approved rename steps, not NET-01 orientation. No move, no rename — correct.
- `Output.java`/`CoreVersion` classification per OQ-1 CORRECT: `Output` remains an all-static utility (OQ-1 lists `Output` explicitly as stateless → no interface); `CoreVersion` is `final` + private ctor + static resource reader (OQ-1 lists `CoreVersion`). Worktree diffs in these files are sibling repoints (`LogOutput`→`LogOutputModule`, package move), not FND-09b changes — the step's "no code change" claim refers to its own contribution.
- `NetworkSecretsLoader` FND-09b-attributable edit is exactly 2 lines (import + instantiation); the remaining diff hunks (config→module renames) belong to REN/FND-08b-domain edits by other steps on this shared file. Loader itself correctly NOT yet oriented to `*LoaderModule` (FND-08b pending).
- No commits; HEAD unchanged at `295d4cd`. Changes are working-tree + staged git mv/D per wave convention.

### Non-blocking observations

- Section 03 OQ-N2 still reads "assign to NET-01" while section 01 OQ-3 resolved consolidation in FND-09b — planner/orchestrator should update the stale OQ-N2 text (docs hygiene, not code).
- `docs/2.0.0/components/VaultServerAdapter.md` + `expl/vault/vault-expectations.md` still reference old names — correctly deferred to DOC-*/FND-11 scope.
- `LxRemoteSecretsSourceInt` keeps concrete `SecretManager`/`HttpClient` params; retyping to `LxSecretStoreInt`/`LxNetworkClientInt` is future FND-07/NET-01 work — tracked in implementer notes.
- Build could not be independently re-verified green at review time due to concurrent sibling edits (evidence above); this is wave turbulence, not a step defect. Orchestrator should ensure a full `mvn clean verify` re-run once the FND wave settles (FND-10 audit or NET-04 gate).

## Re-review required?

No. All step-scoped acceptance criteria verified by direct inspection; the only unverifiable criterion (green build) failed exclusively on files outside this step's touches and is covered by the wave-level gate.
