# Conventions

This directory indexes the binding conventions of core `2.0.0-beta-01-SNAPSHOT`.
Each convention has exactly one canonical owner page — other pages link to it
instead of restating the rules.

| Convention | Canonical page | Scope |
|------------|----------------|-------|
| Module orientation | [architecture/module-orientation.md](../../architecture/module-orientation.md) | Role interfaces (`Lx...Int`), the `Module` suffix naming rule, fixed vs replaceable module boundary, `ModuleManager` registers, orientation audit |
| `$` command naming | [command-naming.md](command-naming.md) | Rules R1–R10, scope codes, full registry of built-in commands, rename log |
| Coding style | [coding-style-pointer.md](coding-style-pointer.md) | Pointer to the repository `STYLE_GUIDE.md` — no duplication here |
| Progress vs `MESSAGE` reporting | [guides/progress-and-messages.md](../../guides/progress-and-messages.md) | When to emit a progress bar vs a `LogStatus.MESSAGE` milestone |
| `success`/`error` under `WARNING` | [result-statuses.md](result-statuses.md) | `error(WARNING)` = refused/failed/missing target; `success(WARNING)` = end-state reached but degraded |

## Notes

- `module-orientation.md` lives under [architecture/README.md](../../architecture/README.md)
  because it documents the package/module architecture; this index links to it
  rather than duplicating it under `conventions/`.
- `command-naming.md` is owned by the command-naming step (NMT-01) and
  `progress-and-messages.md` by the progress-convention step (CNV-01). This
  index only links and cross-checks them.
- Consumer-facing role contracts themselves are documented per interface under
  [api/README.md](../../api/README.md) and per component page under
  [core/README.md](../../core/README.md); the layered-starter catalog lives in
  [guides/integration/interfaces.md](../../guides/integration/interfaces.md).

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
