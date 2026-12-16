# NetworkRequestStage

`io.github.dp3510.core.tools.network.NetworkRequestStage` — fixed enum naming
the pipeline stage a classified network failure is attributed to. Used inside
`NetworkRequestSenderModule` failure messages as a kebab-case `[tag]`.

| Constant | Tag | Meaning |
|----------|-----|---------|
| `VALIDATION` | `validation` | Input validation failed before network I/O |
| `DNS_RESOLVE` | `dns-resolve` | Host name resolution failed |
| `CONNECT` | `connect` | TCP connect refused / unreachable |
| `TLS_HANDSHAKE` | `tls-handshake` | SSL/TLS negotiation or certificate failure |
| `REQUEST_WRITE` | `request-write` | Sending request bytes failed |
| `RESPONSE_HEADERS` | `response-headers` | Reading response status/headers failed |
| `BODY_READ` | `body-read` | Streaming/buffering the response body failed |
| `TIMEOUT` | `timeout` | A deadline elapsed |
| `INTERRUPTED` | `interrupted` | Calling thread interrupted; no retry |
| `UNKNOWN` | `unknown` | Failure not attributable to a finer stage |

`getTag()` returns `name().toLowerCase().replace('_', '-')`.

Because `java.net.http` exposes no phase hooks, stages are **inferred** from the
exception type plus operational context (send window vs body-read window) — see
[error-model.md](error-model.md) for the inference table
and its limits (`VALIDATION`, `REQUEST_WRITE`, `RESPONSE_HEADERS` are reserved
vocabulary, never inferred today).

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
