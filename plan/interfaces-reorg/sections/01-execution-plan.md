# interfaces-reorg — execution plan

## Proposed subpackage map (pending user approval)

11 subpackages under `io.github.dp3510.core.interfaces.*`, grouped by role and
mirroring existing repo packages — full per-file mapping in
`research/role-classification.md` §3:

| subpackage | files | role |
|---|---|---|
| `lifecycle` | 10 | start/stop/init/executable/app-starter/app-activity + `LxProcessingInt`/`Processing` base contracts |
| `commands` | 4 | `Lx*CommandInt` family + `LxCommandControllerInt` |
| `terminal` | 7 | terminal registry, lease, progress renderers, footer metrics rows |
| `progress` | 4 | progress session/controller/task/completion contracts |
| `logging` | 6 | logger, sinks, parsers, file reader, log-audit visitor/resolver |
| `execution` | 20 | workload/task/cycle/cancellation/data-strategy engine contracts |
| `configuration` | 9 | all `Lx*ConfigurationInt` contracts |
| `performance` | 9 | perf module/metrics/memory/GC/adaptive policy |
| `modules` | 4 | registry/factory/builder wiring (`LxModuleRegistryInt` etc.) |
| `environment` | 4 | env access, secret store, remote secrets, env/remote data loaders |
| `network` | 1 | `LxNetworkClientInt` |

APPROVED by user 2026-12-16: 11 subpackages as mapped; `LxConfigurableInt` (empty marker)
placed in `interfaces.configuration` (not `lifecycle`).

## Steps

### ir-01 — Mechanical move + import rewrite
- `git mv` all 79 files into the approved subpackages; fix `package` declarations.
- Add required cross-subpackage imports inside moved files (research §4 lists them).
- Rewrite all `import io.github.dp3510.core.interfaces.X` → `...interfaces.<sub>.X` across
  src/main, src/test, `expl/consumer-maven`, and the 4 docs snippets.
- Update tests asserting the old package (`PublicCoordinatesTest`,
  `BackwardCompatibilityTest` — verify what they assert; `Processing` alias stays in
  `interfaces.lifecycle` beside `LxProcessingInt`).
- Verify no `module-info.java`/`exports` exists (research found none; confirm).
- `mvn -B -ntp -f core/pom.xml clean verify` green (975+ tests).
- CHANGELOG entry: package restructure under 2.0.0-beta-01 (API break, beta-accepted).

### ir-02 — Docs actuality audit (user requirement, 2026-12-16)
- After the move, audit ALL docs (`docs/2.0.0/**`, README, CHANGELOG, AGENTS.md if it
  references packages) for outdated info — not only the interface imports: stale class
  names, removed/renamed methods, outdated defaults, dead links, outdated package paths.
- Cross-check docs claims against current code; fix inaccuracies; `git diff --check` clean.

### ir-03 — Verification sweep + review
- Independent review of the whole diff; full `clean verify`; STATUS evidence.

## Risks
- 221 files / 672 import lines — mechanical but large; scripted rewrite + compile-error
  driven fixup is the safe sequence (single commit or split per subpackage? — propose ONE
  commit " reorganized interfaces package" since partial states don't compile).
- `execution/spi/` non-Lx interfaces stay put (they're not in the flat package).
- Downstream repos (infra-plane-integration-sdk etc.) break until their import sweep —
  record as follow-up initiative, out of scope here.
