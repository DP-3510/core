# HttpRequestSender

`core.tools.other.HttpRequestSender` — retrying HTTP sender built on `java.net.http`.

```java
HttpRequestSender sender = new HttpRequestSender(client);       // 5 attempts
HttpRequestSender sender = new HttpRequestSender(client, 3);   // explicit attempts

ProcessingResult<HttpResponse<String>> result = sender.trySend(request, HttpResponse.BodyHandlers.ofString());
ProcessingResult<HttpResponse<String>> result = sender.trySend(request, handler, timeoutMs);
```

## Behaviour

- The one-arg-timeout overload uses `ModuleManager.getClientsConfigurations().HTTP_REQUESTS_TIME_OUT_MS`.
- The request timeout covers response headers; a future timeout covers headers **and** stream
  body buffering (`HttpResponseBodyReader` reads the stream under the same budget).
- Stream bodies are buffered into a replayable `BufferedHttpResponse` before the result is
  returned, so consumers can read the body without holding the connection.
- Interrupted while reading the body -> error result without retry.
- Retries are logged with the remaining attempt count.

Input validation failures (null client / request, zero attempts, timeout <= 0) return
`"Cannot processing, validations are not passed."` without touching the network.
