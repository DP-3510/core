# Output and module usage

## Strict output sections

Use `Output.printSection` for operator-facing command output. Pass ordered `LinkedHashMap` rows instead of manually concatenating output.

```java
LinkedHashMap<String, Object> rows = new LinkedHashMap<>();
rows.put("CUSTOM_HTTP_CLIENT", Output.OutputStatus.LOADED);
rows.put("TRUST_EVERY_ONE_HTTP_CLIENT", Output.OutputStatus.FALLBACK);
Output.printSection("Clients modules", rows);
```

Strict sections produce fixed-width topic lines and nested `[block]` groups. Indentation uses tab characters, while column alignment uses deterministic fixed-width padding. They suppress noisy container metadata such as `[Map size=4]`; the detailed type-oriented tree remains available through `Output.format` for diagnostics.

## Module statuses

`Output.OutputStatus` values render as linked module-status rows:

```text
[TERMINAL] => [ACTIVE]
[TRUST_EVERY_ONE_HTTP_CLIENT] => [FALLBACK]
```

Use `LOADED` for successfully integrated passive modules, `ACTIVE` for active runtime modules, `FALLBACK` for insecure/fallback modules, `FAILED` for failed modules, `MISSING` for required modules that are absent, and `DISABLED`/`INACTIVE` for intentionally inactive modules.

## Module registration

Prefer typed registration:

```java
ModuleManager.addModule(MyContract.class, implementation);
MyContract module = ModuleManager.getModule(MyContract.class);
```

Use `requireModule` when absence is a startup/configuration error. String-keyed additional modules remain available for dynamic legacy integration, but typed registration is the preferred new-code contract.
**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
