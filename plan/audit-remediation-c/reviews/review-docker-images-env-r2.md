# Review: docker-images env preset sync — round 2 (uncommitted changes on `dev`)

- Step: env-var preset sync for `java-21/core-env/` in `own/other/docker-images`
- Review round: 2 — Date: 2026-12-18 (session date)
- Verdict: **APPROVED**
- Prior verdict: `reviews/review-docker-images-env.md` (round 1, CHANGES_REQUESTED —
  1 blocking comment fix + 2 non-blocking nits).

## Evidence inspected

- `git status` / `git diff` in
  `/home/main/Projects/Repositories/own/other/docker-images` (branch `dev`,
  6 modified files + 1 untracked `root-protection.env`; identical change set to
  round 1).
- `git diff --check` → clean, exit 0, no whitespace errors (reviewer-run).
- `java-21/core-env/clients.env` current file content (lines 1–43), especially
  the retry comment block (lines 24–29) and `CUSTOM_HTTP_CLIENT_TLS_VERSION`
  line (line 2).
- Ground truth (read-only): `core/src/main/java/io/github/dp3510/core/tools/network/NetworkRequestSenderModule.java`
  — `maxAttempts = 5` field default at line 105; `sleepBeforeRetry` at
  lines 916–943; `maxAttempts` usage/constructor-only wiring at lines 145–168.
  Cross-reference: `core/docs/core/network-request-sender.md` line 94 documents
  `maxAttempts` default `5`, "constructor only".

## Round-1 findings — resolution check

1. **Blocking: factually wrong retry comment — RESOLVED.**
   The comment block now reads (clients.env:24–29):

   > "The attempt budget is fixed at 5 tries and is not env-configurable —
   > retries cannot be disabled. The *_MS vars only shape the sleep between
   > attempts (0 retries immediately), and RETRYABLE_FAILURE_STAGES is a
   > comma-separated allowlist of stage tags (...) — empty keeps every stage
   > retryable."

   Verified against source:
   - `maxAttempts` is a constructor argument with field default `5`
     (NetworkRequestSenderModule.java:105,145–168); no env builder parses an
     attempt-budget var — docs confirm "constructor-only" (network-request-sender.md:94,
     network/README.md:80). So "fixed at 5 tries and is not env-configurable" is
     accurate for env-driven deployments.
   - "retries cannot be disabled" — `maxAttempts <= 1` short-circuits retry at
     line 383, and the only way to reduce attempts is the constructor arg, not
     env; no env var disables retries. Accurate.
   - "0 retries immediately" — `sleepBeforeRetry` (lines 916–943) computes
     `sleepMs`, adds jitter, and only calls `Thread.sleep` when `sleepMs > 0`
     (line 934), then still returns true for another attempt. Accurate.
   - Stage-tag list unchanged from round 1; round 1 already verified all 10
     tags match `NetworkRequestStage` exactly.
2. **Nit: trailing space on `CUSTOM_HTTP_CLIENT_TLS_VERSION=TLSv1.3 ` — RESOLVED.**
   Line 2 now reads `CUSTOM_HTTP_CLIENT_TLS_VERSION=TLSv1.3` with no trailing
   whitespace; `git diff --check` clean.
3. **Nit: `HTTP_REQUESTS_RETRYABLE_FAILURE_STAGES=` lacked ` / x` placeholder — RESOLVED.**
   Line 34 now reads `HTTP_REQUESTS_RETRYABLE_FAILURE_STAGES= / x`, consistent
   with file convention while preserving empty-as-default semantics.

## Findings

- Blocking: none.
- Non-blocking observations: none new. All round-1 "verified correct" items
  (clients.env var coverage/defaults, debugging.env +5, execution.env +3,
  root-protection.env, performance.env byte-suffix note, README/CHANGELOG
  docs, docker-compose env_file wiring) remain unchanged in this diff and were
  verified in round 1.

## Re-review

Not required — all round-1 findings resolved; step APPROVED.
