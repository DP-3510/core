# Network contract

**Source:** `io.github.dp3510.core.interfaces.network`
**Audience:** consumers issuing HTTP requests through core's client stack
**Built-in implementation:** `NetworkRequestSenderModule`

## `LxNetworkClientInt`

```java
public interface LxNetworkClientInt {
    public <T> ProcessingResult<HttpResponse<T>> trySend(HttpRequest request, BodyHandler<T> bodyHandler);
    public <T> ProcessingResult<HttpResponse<T>> trySend(HttpRequest request, BodyHandler<T> bodyHandler, long timeout);
}
```

Single entry point for outbound HTTP through core's configured client
(default / custom / trust-everyone `HttpClient` selected by `ClientsModule`).
Returns `ProcessingResult<HttpResponse<T>>` — transport failures, timeouts and
body-read errors (including the `HTTP_RESPONSE_MAX_BODY_BYTES` cap, fix-05)
arrive as error results with classified `LogStatus`, never as thrown
exceptions. Obtain via `ModuleManager.getNetworkClient()`.

**Usage** — the real call site in
`tools/adapters/VaultServerAdapterModule.java`:

```java
LxNetworkClientInt requestsSender = ModuleManager.getNetworkClient();

HttpRequest request = /* built request */;
ProcessingResult<HttpResponse<String>> responseResult =
    requestsSender.trySend(request, HttpResponse.BodyHandlers.ofString());

if (!responseResult.getSuccess())
    return ProcessingResult.error(LogStatus.ERROR, "Cannot proceed, vault request failed.");
```

The two-arg overload applies the module's default timeout; pass the three-arg
form for per-request budgets. Internally the sender wraps each request in a
step-progress session (see [progress.md](progress.md)) and classifies failures
into `NetworkRequestStage` tags.

---

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
