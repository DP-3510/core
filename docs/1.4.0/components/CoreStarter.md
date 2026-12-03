# CoreStarter

`core.main.CoreStarter` — the single entry point of the library.

## Constructors

```java
public CoreStarter()               // no version, keeps the current ModuleManager value
public CoreStarter(String appVersion)   // sets ModuleManager.APP_VERSION immediately
```

Since 1.3.0 the application version is code-provided: `new CoreStarter("2.5.0").processing()`
or `ModuleManager.setAppVersion("2.5.0")` at any time. The no-arg constructor never overwrites
a manually set value.

## processing()

Runs the two boot phases (see [architecture](../architecture/)). Everything is wrapped in
try/catch — a bootstrap failure logs an `EXCEPTION` result and returns instead of throwing.

```java
new CoreStarter("1.0.0").processing();
```

Logs `<=== L0 CORE STARTED ===>` after Phase 1 and `<=== L0 CORE LAYER LOGS ENDS HERE ===>`
after a successful Phase 2.
