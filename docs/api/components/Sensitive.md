# Sensitive

`io.github.dp3510.core.tools.security.Sensitive` — field annotation used by `Output` to redact secret-bearing object
fields.

```java
@Sensitive
private String vaultToken;
```

`Output` also redacts common secret-like variable, field, map-key, and section names containing
password, pwd, token, secret, credential, private key, API key, or access key terms. Redaction
prints `<redacted>` instead of the value and does not traverse nested content.

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
