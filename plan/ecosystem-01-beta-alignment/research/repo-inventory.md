# Repo inventory — 2026-12-11

Scope roots: `/home/main/Projects/Repositories/own/{apps,sdks,other}`. `poms` = count of `pom.xml` files; `gradle` = count of Gradle build files; `dirty` = uncommitted file count at inventory time.

| repo | branch | dirty | poms | gradle |
| --- | --- | ---: | ---: | ---: |
| apps/binance-data-collector | main | 2 | 1 | 0 |
| apps/console-controller | main | 3 | 1 | 0 |
| apps/feature-engine | impr/id-based-integrity-validation | 4 | 1 | 0 |
| apps/hyperliquid-order-execution | fix/infra-plane-sdk-coordinates | 0 | 1 | 0 |
| apps/infra-plane | impr | 1 | 1 | 0 |
| apps/market-data-collector | feature/sdk-1.5.0 | 0 | 1 | 0 |
| apps/network-controller | main | 1 | 0 | 0 |
| apps/order-execution-clients-messenger-tlg | main | 1 | 0 | 0 |
| apps/quant-research-engine | impr/cli-output-and-sim-correctness | 1 | 1 | 0 |
| apps/runtime-decision-engine | main | 1 | 0 | 0 |
| apps/runtime-exchanges-order-messenger | main | 0 | 0 | 0 |
| apps/runtime-feature-engine | main | 1 | 0 | 0 |
| apps/runtime-market-data-collector | early-impl | 0 | 1 | 0 |
| sdks/core | impr | 0 | 2 | 0 |
| sdks/core-test-layer | fix/single-id-request-tests | 0 | 1 | 0 |
| sdks/custom-strategy-01-parser-sdk | fix/custom-strategy-integrity-validation | 0 | 1 | 0 |
| sdks/hyperliquid-java-sdk | main | 0 | 1 | 0 |
| sdks/infra-plane-integration-sdk | impr | 0 | 1 | 0 |
| sdks/market-data-sdk | main | 0 | 1 | 0 |
| sdks/quant-sdk | feature/masked-comparison-details | 0 | 1 | 0 |
| sdks/silver-bullet-strategy-parser-sdk | fix-vector-lower-bound | 0 | 1 | 0 |
| other/docker-images | main | 0 | 0 | 0 |
| other/infr-test-repo | feature/mtls-test-ecosystem | 0 | 2 | 0 |

Notes:

- `sdks/core` already uses `io.github.dp3510.core.*` and is the style reference.
- `sdks/infra-plane-integration-sdk` target package root confirmed by user: `io.github.dp3510.infra_plane_integration_sdk`.
- Several apps have uncommitted changes; implementation must preserve them and avoid sweeping unrelated work into commits.
- Some apps have no `pom.xml` at repo root; they may use nested modules, scripts, or non-Maven builds and need per-repo inspection.
