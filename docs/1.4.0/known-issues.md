# Known issues and surprising behaviour

Places where the code does something other than what its naming implies, as of `1.3.0`.
Each entry states the observable behaviour and the workaround.

---

### Every variable is required, whatever the flags say

Each `*ConfigurationsBuilder` parses **all** of its variables before examining any flag and
returns `null` if any one fails. `SSL_ENABLED=false` does not excuse `KEY_STORE_PATH`, and
`VAULT_USE=false` does not excuse `VAULT_HOST`. A missing `KEY_STORE_PATH` discards the whole
`NetworkConfigurations` — including `APP_PORT` — so Tomcat starts on its default port.
Set placeholder values for everything a flag makes irrelevant.

### `MESSAGE_OUT_PUT` / `SECURITY_OUT_PUT` fail through an exception, not a check

`DebuggingConfigurationsBuilder` uses both values in the constructor but does not include them
in the success `if` — a missing one surfaces as a caught `NullPointerException` (logged as
`EXCEPTION`) rather than a clean parse error. Same outcome: the module is not built.

### A failed Phase 1 silently skips Phase 2

If `MainConfigurationsBuilder` fails, `MAIN_CONFIGURATIONS` keeps its no-arg default with
`CORE_AUTO_START=false` — Phase 2 never runs, and the only hints are the individual parse
errors. Check `ARE_SET` after the bootstrap.

### Two TLS-version variables are parsed but never used

`CUSTOM_HTTP_CLIENT_TLS_VERSION` and `DEFAULT_HTTP_CLIENT_TLS_VERSION` are validated, stored
and shown by `$ clnt-stats`, but no builder reads them — the custom client uses network
`TLS_VERSION`. They are still mandatory.

### `SecretManager.get(null)` returns a 48-element array

`new char['0']` — `'0'` is character 48 — so a null key returns an array of 48 zero chars
instead of an empty one. A merely *absent* key returns `null`, so null-check regardless.
Prefer `use()` over `get()`.

### `CallerUtil` returns its own frame

Its filter checks `com.bridge.tools.CallerUtil` — a package from an older project — which never
matches `core.tools.debugging.CallerUtil`, so the first returned frame is `getCallerElement`
itself. Nothing in core calls it.

### The `Lx*` interfaces have no implementations in core

`LxAppStarterInt`, `LxDataLoadControllerInt` and `LxModuleBuilderControllerInt` describe the
shapes of `CoreStarter`, `DataLoadController` and `ModuleBuilderController`, but the classes do
not declare `implements` — changing an interface will not produce a compile error in core.
Only `LxCommandInt` is genuinely used, by the terminal commands.

### `CORE_VERSION` is hard-coded

`MainConfigurations.CORE_VERSION` is the literal `"1.3.0"`, independent of the `<version>` in
`pom.xml`. Bump both together.

### `$ rebuild-tools` swaps the terminal back to simple mode

`buildBasicTools()` installs a fresh `Scanner(System.in)` over the console-stream scanner. The
terminal loop picks the new scanner up on the next line, but the isolated input stream is gone
afterwards — the prompt and the erase/redraw of typed input stop working, while the output
gate stays installed. Rebuild tools before starting the terminal, or accept simple-mode input
afterwards.

### The terminal sleep log message says 5 seconds, the sleep is 500 ms

`"Exception while placing terminal thread on sleep for 5 sec."` — the code sleeps half a
second. Cosmetic only.
