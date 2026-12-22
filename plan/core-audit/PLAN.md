# core-audit — pre-expansion audit of DP-3510/core

User directive 2026-12-22: audit core's implementation, focus on known issues
and potential problems, ahead of ~18 downstream repos being developed/changed/
bumped against core. Deliverable: findings report with severity + file:line
evidence + consumer impact, so fixes/awareness can be scheduled before the wave.

Lenses (4 parallel auditors, read-only):
1. KNOWN-ISSUES & DOCS TRUTH — docs/operations/known-issues.md vs code reality;
   docs claims vs implementation drift; frozen 2.0.0 snapshot accuracy.
2. SECURITY — secrets in char[] discipline, injection surfaces (terminal parser,
   network request sender, vault adapter, env-var commands), authz/scope checks,
   exception boundary discipline, log redaction.
3. CONCURRENCY & CORRECTNESS — ModuleManager static registry, terminal engine
   (parser/controller/chain executor/editor), execution engine, progress bars,
   shared-state races, jcstress coverage gaps, unbounded growth (RAM discipline §8).
4. API SURFACE & DOWNSTREAM RISK — public interfaces/contract stability for 18
   consumers, japicmp baseline health, env-knob completeness (§7 audit),
   ProcessingResult discipline coverage, anything a version bump would break.

Output: plan/core-audit/FINDINGS.md (severity-ranked, evidence-backed) +
per-lens review files under reviews/.

## ESCALATION (2026-12-22, user directive)

Goal upgraded: L0 core must be CLOSED and prod-ready — release the FIRST
STABLE non-SNAPSHOT version. Pipeline: audits (4 lenses, running) →
consolidated FINDINGS.md → user triage → fix pipeline for blockers →
release checklist (version bump off -SNAPSHOT, japicmp/baseline, docs
freeze, tag/push per explicit request) → then the 18-repo wave.
