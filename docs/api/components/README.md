# Utility components

Public utility classes consumers call directly — the non-contract half of the
`docs/2.0.0/components/` split (framework-internal modules live under
[core/README.md](../../core/README.md)). These are concrete classes, not `Lx*Int`
contracts; the interfaces they relate to are catalogued under
[README.md](../README.md#contract-pages) via the grouped contract pages.

| Page | Covers |
|------|--------|
| [ProcessingResult.md](ProcessingResult.md) | `io.github.dp3510.core.tools.debugging.ProcessingResult<T>` — universal result wrapper; construction prints according to `DebuggingModule` toggles |
| [Parse.md](Parse.md) | `io.github.dp3510.core.tools.Parse` — strict/defaulted env-string-to-typed-value parsers, always returning `ProcessingResult` |
| [Output.md](Output.md) | `io.github.dp3510.core.tools.Output` — terminal output formatter/printer (`format`, `formatSection`, redaction) |
| [Sensitive.md](Sensitive.md) | `io.github.dp3510.core.tools.security.Sensitive` — field annotation marking secret-bearing fields for `Output` redaction |

Related pages: [ProcessingResult factories and status conventions](../../core/output-and-progress-conventions.md),
the [result-statuses convention](../../reference/conventions/result-statuses.md), and the
[environment interface](../interfaces/environment.md) that `Parse` backs.

---

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
