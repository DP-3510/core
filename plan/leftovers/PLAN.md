# leftovers (core)

- created: 2026-12-13
- STATUS: APPROVED (user: proceed on remaining audit leftovers)

## Steps

- lo-01: null-guard unguarded module derefs in MainStatusCommand,
  DebuggingStatusCommand, AllSecretsStatusCommand, RemoveSecretsCommand —
  emit MISSING row / graceful error like Network/Vault/Clients commands.
- lo-02: verify HttpRequestSender timeout — check trySend applies
  HTTP_REQUESTS_TIME_OUT_MS; if missing, add request timeout.

## Publication
dev → push → merge main → push; version unchanged.

## Publication
- DONE: command guards + tests on dev, main at 84c84c8. HttpRequestSender
  timeout verified already applied (no change). 406 tests green.
