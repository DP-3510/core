# Review — doc-10: consumer-owned locked registry store example

- **Step:** doc-10 (docs program, external-audit)
- **Artifact:** `docs/core/module-registry/examples/custom-locked-store.md` (NEW, 127 lines)
- **Index edits:** `docs/core/module-registry.md` Notes bullet (+3 lines), `docs/core/README.md` module-registry row
- **Reviewer:** independent re-verification against `dev` source, 2026-12-16
- **Verdict:** REQUEST CHANGES (one compile-breaking import error; everything else verified accurate)

## Scope check

- `git status` on dev: only `docs/core/README.md` (M), `docs/core/module-registry.md` (M), `docs/core/module-registry/` (untracked, contains only `examples/custom-locked-store.md`), `orch/` (untracked, unrelated mailbox). **Zero** changes under `docs/2.0.0/`, `core/src/`, `pom.xml`. Confirmed.
- `docs/README.md` untouched — consistent with the claim that no examples index exists there.

## API claims vs source — all verified

| Claim in doc | Source | Result |
|---|---|---|
| 3-arg ctor `(registryId, root, initialLockState)`; null id → `"not-set"`, null state → `UNLOCKED`; 2-arg defaults UNLOCKED | `RegistryModule.java:68-89` | ✅ exact |
| `ModuleManager.getRegistryManager()` returns `LxRegistryManagerInt`, null pre-bootstrap | `ModuleManager.java:94-100` | ✅ |
| `ModuleManager.registerConsumerRegistryStore(LxRegistryInt)` void; no-op on null store / root store / absent manager; synchronized double-check on store monitor | `ModuleManager.java:111-132` | ✅ |
| `registerRegistry` returns `ProcessingResult<Boolean>`; rejects null/empty id, duplicate ids, root-flagged after `COMPLETED` (and a second root even before) | `RegistryManagerModule.java:56-78, 279-296`; `LxRegistryManagerInt.java:48` | ✅ (doc omits the pre-COMPLETED second-root rejection — incomplete, not wrong) |
| LOCKED gate: `register`/`replace`/`remove` (typed + keyed) reject `WARNING`; reads (`get`/`exists`/`require`/`getEntries`/`getEntry`) ungated | `RegistryModule.java:954, 996, 1032, 1079, 1119, 1152`; read paths 328-693 contain no `LOCK_STATE` check | ✅ |
| `requestUnlock()` no-arg: root → `WARNING` reject; non-root unprivileged, idempotent same-state success | `RegistryModule.java:167-183`, `applyLockTransition` 747-760 | ✅ |
| `requestUnlock(RegistryUnlockToken)`: non-root accepts null token, rejects foreign-bound; impl-only, not on `LxRegistryInt` | `RegistryModule.java:191-209`, `isUnlockTokenApplicable` 931-943; `LxRegistryInt.java` has only the no-arg `requestUnlock()` (line 67) | ✅ |
| `requestLock()` unprivileged + idempotent on every registry; non-root `INFO`, root `WARNING` | `RegistryModule.java:212-225`, 751 | ✅ |
| `mutateUnlocked(token, batch)` impl-only; null/empty batch → `ERROR`; atomic UNLOCK→ops→restore under one `MUTATION_LOCK` hold; all-or-nothing rollback incl. prior lock state; prior state restored on success | `RegistryModule.java:237-256`, `applyUnlockedBatch` 778-846, `rollbackMutationBatch` 852-865 | ✅ |
| Non-root `mutateUnlocked(null, batch)` accepted; foreign-bound token rejected; root requires applicable token | `RegistryModule.java:783-791` | ✅ |
| Tombstones: `remove` leaves `REMOVED` entry retaining payload for store lifetime; re-`register` replaces tombstone (moves to end) | `RegistryModule.java:1051-1068, 967-985` | ✅ |
| `RegistryMutationBatch.addTypedReplace(owner, Class, entry)` / `addKeyedRemove(key)` signatures | `RegistryMutationBatch.java:46, 76` | ✅ |
| Tokens minted only by composition root (`RegistryBootstrapModule.issueRootUnlockToken` → `RegistryManagerModule.issueUnlockToken`); `ROOT` is `final` so consumers cannot escalate | `RegistryManagerModule.java:218-232`; `core/RegistryBootstrapModule.java:144`; `RegistryModule.java:55` | ✅ |
| Sample call shapes: `register(owner, Class<T>, T)`, `register(owner, key, entry)`, `ProcessingResult.error(LogStatus, String)` 2-arg | `RegistryModule.java:282, 431`; `ProcessingResult.java:199` | ✅ |

## Findings

### F1 — WRONG IMPORT (compile-breaking) — `custom-locked-store.md:31`

```java
import io.github.dp3510.core.tools.debugging.LogStatus;
```

`LogStatus` is a **nested enum** `ProcessingResult.LogStatus`
(`tools/debugging/ProcessingResult.java:61`); there is no top-level
`io.github.dp3510.core.tools.debugging.LogStatus` class. This import cannot
resolve. Every sibling doc uses the nested form — e.g.
`docs/core/execution/examples/minimal-workload.md:22`,
`docs/2.0.0/getting-started.md:195`,
`docs/core/output-and-progress-conventions.md:38` all import
`io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus`.

Fix: change line 31 to
`import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;`
(one-line change; `ProcessingResult` is already imported on line 32, so an
alternative is dropping the `LogStatus` import and qualifying usages, but the
nested-import form matches house convention).

### F2 — nit: unused import — `custom-locked-store.md:27`

`import io.github.dp3510.core.interfaces.registry.LxRegistryInt;` is never
referenced in either snippet (the page deliberately keeps the concrete
`RegistryModule` reference — which the prose at lines 50-52 explains well).
Harmless, but it is dead weight in a "worked example"; either drop it or use
`LxRegistryInt` somewhere (e.g. show the interface-typed read path).

### F3 — nit: second snippet lacks the `RegistryMutationBatch` import context

The atomic-batch snippet (lines 92-98) uses `RegistryMutationBatch` (package
`io.github.dp3510.core.registry`) with no import shown. As a fragment this is
acceptable, but since the page's first block is a full import list, a reader
copy-pasting both blocks into one file will hit a missing import. Suggest
either adding `import io.github.dp3510.core.registry.RegistryMutationBatch;`
to the first block or a one-line comment. Non-blocking.

## Format / links / footer

- Page structure (intro → scenario → create/register → protection cycle →
  atomic batch → behavior notes → footer) mirrors sibling example pages
  (`docs/core/execution/examples/*.md`); new `examples/` subdir under
  `module-registry/` is a reasonable parallel to `execution/examples/`.
- Links verified: `../../module-registry.md` and `../../universal-registry.md`
  from `docs/core/module-registry/examples/` resolve to
  `docs/core/module-registry.md` / `docs/core/universal-registry.md`;
  `#behavior-notes` anchor exists (`universal-registry.md:97`); index links in
  `module-registry.md:219` and `README.md:24` resolve (confirmed by the link
  checker below).
- Footer `**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16` matches
  sibling format exactly.
- English/grammar clean; house `ProcessingResult` error-handling convention
  demonstrated correctly in samples.

## check-docs

Ran `bash tools/docs/check-docs.sh` independently on dev:

```
== markdownlint (486 files) ==  Summary: 0 issues in 0 files
== internal link check ==      check-links: OK (486 files scanned, 0 known violation(s) excluded)
== mermaid syntax check ==     check-mermaid: OK (20 block(s) in 486 files)
== freshness check ==          check-freshness: OK (263 files scanned, 209 exemptions, 0 known violation(s), 0 warning(s))
docs checks: OK
```

Green, matches the STATUS.md claim (486 files).

## Recommendation

Fix F1 (one-line import correction) — it is the only defect that makes the
sample non-compilable as printed. F2/F3 optional. After the import fix this is
an APPROVE; all substantive API claims were verified line-by-line against
current `dev` source and are accurate.
