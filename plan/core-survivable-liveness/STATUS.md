# core-survivable-liveness — STATUS

State: EXECUTING (user approved plan execution 2026-12-19)
Work type: fix | Purpose branch: dev
Target repo: /home/main/Projects/Repositories/own/sdks/core (write — user approved core writes for this initiative)
Read-only roots used in research: apps/quant-research-engine, sdks/infra-plane-integration-sdk

## Intake (locked)

Two production bugs from QRE docker deployment; fix core-side only, BC preserved, no JVM-wide workarounds:

1. Trust-all HTTP client doesn't actually bypass hostname verification
   (java.net.http always enforces SAN checks; `setEndpointIdentificationAlgorithm("")`
   is a no-op — reproduced on JDK 21.0.12). Fix: OkHttp-backed
   `java.net.http.HttpClient` adapter for the trust-all client only.
2. JVM exits on main()-return with all-daemon threads even when
   MAIN_MODULE_FAILSAFE_MODE/MAIN_MODULE_NEVER_TERMINATE_MODE=true.
   Fix: core-installed non-daemon liveness sentinel gated by those flags.

User constraints: no JAVA_OPTS, no `jdk.internal.httpclient.*` property,
no JVM-wide effects; BC mandatory; core repo writes approved ("create the
plan for agent which works on core" + "good").

## Artifacts

- research/jvm-liveness.md — thread/exit-path/mechanism map + sentinel design (evidence-backed)
- research/bug-1-trust-all.md — trust-all findings, OkHttp choice, BC surface
- sections/plan.md — design summary, hard constraints, 7 steps S0–S6
- sections/steps.md — handoff spec for the core agent (self-contained)

## Stage log

| Stage | Status | Evidence |
|---|---|---|
| Intake | DONE | user directives quoted above |
| Research | DONE | research/*.md |
| Plan | DONE | sections/plan.md + steps.md — user approved execution |
| Critique | SKIPPED | small fix-class initiative; plan is prescriptive — flag if user wants critic loop |
| Execute | DONE | S0–S4 implemented, each independently reviewed APPROVED (reviews/*.md) |
| Verify | DONE | mvn clean verify BUILD SUCCESS 2026-12-19: 1632 tests green; integration profile 1745 green; japicmp vs HEAD~1: 0 binary/source incompatible changes (additions only); docs gate OK; scope = core/pom+src+docs+CHANGELOG only |
| Publish | DONE | 4 split commits pushed to dev; CI green (run 50549132560); PR #37 merged to main 2026-12-19 (1f940de) on explicit user request |
