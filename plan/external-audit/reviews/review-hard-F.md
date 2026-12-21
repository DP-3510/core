# Review — hard-F (hardening lane F, docs-only batch)

**Verdict: APPROVED** — parent-run check-docs.sh GREEN (485 files, 0 issues) and `git status docs/2.0.0/` clean (frozen tree untouched).

All three claims verified against current dev source; every cited line/behavior spot-checked:

1. `ExecutionWorkerPoolModule.java:230-238` — `// CONTRACT NOTE` above `shutdown()` (:240). Verified: class implements `WorkerPoolInt` (:39); `ExecutionManagerModule.requestGlobalShutdown` calls `workerPool.shutdown` (:677-678) then `forceFinalizeRun` over `activeRuns` (:682-685) — comment is accurate. Coexists cleanly with sibling ki-16/OOM comment blocks.
2. `docs/operations/known-issues.md:197-209` — both new bullets ("manager-owned" shutdown; "permits unenforced on cancel/shutdown path") accurate vs `runSubmittedTask` :431-456 (permitHeld=false → task.run() for exactly-once).
3. `docs/core/secrets-management.md:168-191` — `## Trust boundaries` accurate: env `parseCharArray` verbatim (`NetworkSecretsEnvLoaderModule` :48/:57, `VaultSecretsEnvLoaderModule` :35-42); Vault whole-body `ofString()` + 200-only + `/data/data` (`VaultServerAdapterModule` :85-95, `NetworkSecretsLoaderModule` :96-116); `action.execute` outside `SECRET_LOCK` on caller thread (`SecretManagerModule` :249-262/:285-310).

Style: `//` contract note instead of Javadoc — correct per dmitrij-java-style (no Javadoc allowed). Comment-only src change. Both docs keep valid `**Last verified:** ... 2026-12-16` footers.
