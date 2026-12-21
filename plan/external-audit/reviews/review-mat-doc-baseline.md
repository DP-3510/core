# Review — mat-01, mat-02, doc-01 research artifacts (round 1)

- steps: mat-01 (baseline), mat-02 (feature inventory), doc-01 (docs inventory/gap audit)
- stage: expl/research (plan artifacts only; no production code in scope)
- review round: 1 — date: 2026-12-16
- verdict: **APPROVED** (all three)

## Evidence inspected (reviewer-produced unless noted)

| Claim | Verified | Result |
|---|---|---|
| mat-01: `interfaces/` = 78 files | grep file list | OK 78 `.java` (77 `Lx*Int` + `lifecycle/Processing.java`), 11 subpackages confirmed |
| mat-01: `execution/spi/` = 12 files | find | OK 11 `*Int` + `package-info.java` |
| mat-01: 118 `*Test.java` / 975 `@Test` | count check | OK for capture timestamp; current tree = 119 files / 988 `@Test` — delta fully attributable to in-flight ki-* additions (Ki03ProbeTest, TaskRunExecutionSupportTerminalOutcomeTest, ki-01 +4 tests), matching STATUS evidence (979 after ki-01) |
| mat-01: JaCoCo 75.12 % line / 67.33 % branch | — | NOT re-verifiable: `core/target/site/jacoco/jacoco.csv` absent (target/ cleaned). Internally consistent (294 classes, reproduce script included). Reused implementer evidence; mat-05 should re-measure |
| mat-01: per-package counts sum | arithmetic | OK sums to 311 iff `execution/` 66 includes `execution/spi/` 12 (presentation nit, see F3) |
| mat-02: 28 command classes | find | OK 7 main + 7 modules_secrets_management + 14 status |
| mat-02: 86 `*Module` classes | find count | OK 86 (75 counted + 11 in tools/progress) |
| mat-02: 44 models (27+17) | find | OK 27 `execution/models` + 17 `modules/perf/models` (each + package-info) |
| mat-02: builders 9 + controller + 3 | find | OK 13 files in `builders/` |
| mat-02: rename cross-ref, no duplicates | read | OK old→new table + per-row notes; no double listing |
| doc-01: secrets/vault arg pages | find | OK secrets/ 4, vault/ 4 (incl. KEY_STORE_PWD, NTW_VAULT_SECRET_*) |
| doc-01: 0 Javadoc `/**` | grep | OK zero hits across ALL main sources |
| doc-01: 0 mermaid, 0 doc CI | grep | OK no mermaid in docs/; no doc/markdown/mermaid in ci.yml |
| doc-01: 197 docs files | find | consistent (~105 arguments/ incl. 3 new ki-01 FALLBACK pages added post-audit) |
| STATUS.md rows vs artifacts | read | OK all three rows match their artifacts |

## Findings

No blocking findings. Non-blocking nits:

1. mat-02 §4.1 header reads "(5)" but lists 4 rows (actual `core/` has 4 `*Module` classes); §4.7 header "(11)" but lists 10 rows (actual `modules/perf/` has 10). Row totals still sum to the correct 86. Cosmetic header fixes recommended next time the file is touched; not worth a fix cycle alone.
2. mat-02 §1.5 header "(8)" vs 9 rows — already explained inline (8 `Lx*Int` + `Processing.java`); header could read "(9)" for symmetry.
3. mat-01 §5 table lists `execution/spi/` as a separate row while `execution/`'s 66 already includes it — a naive column sum gives 323, not 311. Suggest a footnote.
4. Baseline drift: mat-01 numbers are a correct point-in-time capture @ `4645419`; downstream mat-04/05/07/08 must treat 118/975 as "as-of" values since ki-* work has already moved the tree.
5. doc-01 OQ-1 (Javadoc-vs-style-rule conflict) correctly escalated rather than resolved — appropriate.

## STATUS.md note

Row states for mat-01/mat-02/doc-01 set to APPROVED by the orchestrator (reviewer lacked file-write scope for the verdict file and STATUS updates).

Re-review required after fixes: NO (no required fixes).
