# universal-registry — Core 2.0 Universal Registry Architecture, Logging Interception & Runtime Protection

Source: user-supplied "Core 2.0" engineering plan (2026-12-16), audited against dev @ 4645419.

## Scope (from source doc)

- PART III–V: Universal Registry API + Registry Manager + Registry of Registries +
  per-registry LOCK/UNLOCK + Root Registry Protection (LOCKED default after bootstrap,
  atomic transitions, WARNING via ProcessingResult only).
- PART VI: concurrency model audit/definition at every Core level.
- PART VII–X: universal logging interception (generation/interception/processing/routing
  separation), channel inventory, WARNING integration, registry-op logging classes.
- PART XI: function inventory + comprehensive test evidence (overlaps mat-* program).
- PART XII: backward-compatibility policy (DEV-004 — conflicts with 2.0.0-beta breaking
  posture; needs explicit policy decision).
- PART XIII: docs + Mermaid (overlaps doc-* program).
- PART XIV: 10 implementation stages; PART XV acceptance criteria.

## Known overlaps with existing initiatives (must reference, not duplicate)

| Source-doc item | Existing coverage | Owner |
|---|---|---|
| DEV-001 partial task submission | ki-02 (D1+D2 outcome race) + fix-11 — VERIFY whether already resolved | external-audit |
| DEV-002 fixed-root type↔key correspondence | fix-11/D7 added validation — VERIFY gap (type-key pair invariant) | external-audit |
| DEV-003 global HTTP memory budget | fix-05/D10 added per-response cap — aggregate budget is NEW | external-audit |
| DEV-004 compat policy | **RESOLVED 2026-12-16: NO backward compatibility required this time** — user: "for this time BC is not expected". 2.0.0-beta breaking posture confirmed; breaks still get documented in CHANGELOG/migration docs but no adapters/migration layer required unless a step spec says otherwise. | this plan |
| Part XI function inventory/testing | mat-02 inventory, mat-04 traceability, mat-05 coverage, mat-07/08/09 | external-audit |
| Part XIII docs/diagrams | doc-02..07 program | external-audit |
| docs/2.0.0 rewrite | execution-management initiative | execution-management |

## Status

INTAKE — awaiting planner decomposition (stage-1 inventory research first).

## Steps

(to be defined by planner — expected: inventory → API design → registry core → migration →
root protection → logging interception → WARNING integration → DEV-001..004 → testing → docs)
