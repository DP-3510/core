# jlink runtime image

Core `2.0.x` requires a Java 27 runtime (class-file version 71). For deployments where the
consumer host has **no local JDK/JRE**, core ships a recipe that builds a stripped, self-contained
JDK 27 runtime image with `jlink` — the application then runs on the image's own `bin/java`.

The image contains **JDK modules only**. Core and its dependencies (`okhttp-jvm`, `okio`,
`kotlin-stdlib`, `jackson`) are automatic modules, which `jlink` cannot link, so they stay on the
plain classpath:

```text
runtime/          <- the jlink image (bin/java, lib/, conf/, ...)
app.jar           <- the consumer application jar
 deps/            <- dependency jars (or a single deps/* wildcard dir)
```

## Prerequisites

- A **JDK 27** on the build machine (`jlink` ships with every full JDK).
- Core `2.0.0` or later resolves from Maven Central as a normal dependency. Install core to the
  local Maven repository only when building a consumer against unreleased local changes (i.e.
  when developing core itself):

  ```bash
  mvn -B -ntp -f core/pom.xml install -DskipTests
  ```

## Build the image

From the repository root, either run the script directly or use the opt-in Maven profile:

```bash
# direct
bash tools/jlink/build-runtime.sh

# opt-in profile (execs the same script at package phase)
mvn -B -ntp -f core/pom.xml package -Pjlink-runtime
```

The profile is deliberately **not** bound to the default lifecycle — default builds stay fast and
the image is a packaging artifact. Output lands in `target/jlink-runtime/`.

### JDK discovery

The script picks the first available JDK 27 toolchain:

| Priority | Source | Notes |
|---|---|---|
| 1 | `JLINK_JDK` | Explicit JDK home containing `bin/jlink`; hard-fails if missing. |
| 2 | `~/jdks/jdk-27` | Pinned JDK 27 install. |
| 3 | `JAVA_HOME` | Whatever JDK the caller exported. |
| 4 | `jlink` on `PATH` | Last resort. |

The image embeds the exact JDK it was built with — rebuild with the latest `27.x` before each
release (see [Known limitations](#known-limitations)).

## Module list

Default module set, derived from `core/src/main` imports:

```text
java.base,java.net.http,java.management,jdk.management,jdk.crypto.ec,java.logging,jdk.localedata
```

| Module | Why it is required |
|---|---|
| `java.base` | Everything. |
| `java.net.http` | `HttpClient` used across core's network/HTTP modules. |
| `java.management` | `ManagementFactory`/`java.lang.management` in memory/GC/metrics modules. |
| `jdk.management` | `com.sun.management.GcInfo`/`GarbageCollectionNotificationInfo` in `GcMonitorModule`. |
| `jdk.crypto.ec` | ECDHE/ECDSA TLS — the classic jlink gotcha for OkHttp + `javax.net.ssl`. |
| `java.logging` | OkHttp's `Platform` uses JUL on a plain JVM. Nearly free. |
| `jdk.localedata` | Required for `--include-locales=en` to take effect (jlink fails without it); carries the `en` locale subset only. |

Deliberately excluded: `jdk.httpserver` (test-only — the image runs the consumer app on the
classpath, not test fixtures).

### Environment knobs

| Variable | Default | Effect |
|---|---|---|
| `JLINK_JDK` | — | JDK home containing `bin/jlink` (priority 1 discovery). |
| `JLINK_MODULES` | the 7-module list above | Full `--add-modules` list (replaces the default) — extend for exotic consumers, e.g. `java.naming` (JNDI) or `jdk.crypto.cryptoki` (PKCS11/HSM). |
| `JLINK_OUTPUT` | `target/jlink-runtime` | Image output directory. |
| `JLINK_ADD_OPTIONS` | empty | Passed verbatim to jlink `--add-options`, baking consumer JVM flags into the image launcher (e.g. `"-Xmx512m -XX:+UseParallelGC"`). |

These are tool-level knobs of the packaging script, not core runtime configuration — they do not
follow the core `*_MODULE_*` env-var conventions.

**Automatic-module trap:** never pass app jars or dependency jars to `--module-path`/`--add-modules`
— jlink errors on automatic modules. That is why this is a checked-in script rather than
`maven-jlink-plugin`.

## Launch recipe

The image is a JRE, not a launcher that knows your classpath — `-cp` is required:

```bash
runtime/bin/java -cp "app.jar:deps/*" com.example.Main
```

A complete copy-adapt example lives in
[expl/jlink-runtime/](../../../expl/jlink-runtime/README.md): `run-with-runtime.sh` builds the
image, resolves dependencies, boots `CoreBootstrapModule`, and asserts a marker line. Full script
documentation: [tools/jlink/README.md](../../../tools/jlink/README.md).

## Size report

Measured on Temurin 27.0.1.1 (7 modules linked):

| Measurement | Actual |
|---|---|
| Uncompressed image | 44 MB |
| `jlink-runtime.zip` (`zip -qr`) | 24 MB |
| Full JDK 27 for comparison | ~300 MB |

The script prints actuals (`modules linked`, `uncompressed`) after every build.

## Release artifact

The zipped image is a **gitignored build artifact**, not committed source. The packaging recipe
for a GitHub release upload:

```bash
bash tools/jlink/build-runtime.sh
(cd target && zip -qr jlink-runtime.zip jlink-runtime)
# upload target/jlink-runtime.zip as a release artifact
```

GitHub releases for this project carry multiple build artifacts; the zipped runtime image is one
of them. Consumers unpack it next to `app.jar` + `deps/` and launch with the recipe above — no
JDK install step.

## Known limitations

- **Bash only.** A `.ps1` twin for Windows is a possible follow-up.
- **JDK drift.** The image is pinned to the JDK it was built with; rebuild with the latest `27.x`
  before each release.
- **Minimal module list.** If core or a consumer lazily needs a module not in the list, the image
  fails at runtime with `ClassNotFoundException`/`NoClassDefFoundError` — extend `JLINK_MODULES`
  per the table above.
- **Not a substitute for the Maven artifact.** The image only provides the runtime; consumers
  still resolve `io.github.dp-3510:core` and its dependencies normally.

For the bytecode-floor rationale behind this image, see
[migration §12](../migration.md#12-jdk-27-runtime-migration); runtime caveats are in
[operations/known-issues.md](../../operations/known-issues.md).

**Last verified:** 2.0.1 — 2026-12-23
