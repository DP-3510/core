# jlink runtime image

`build-runtime.sh` produces a stripped, self-contained JDK 27 runtime
image with `jlink`. The image contains **JDK modules only** — core and
its dependencies (`okhttp-jvm`, `okio`, `kotlin-stdlib`, `jackson`) are
automatic modules, which `jlink` cannot link, so they stay on the plain
classpath and are launched by the image's own `bin/java`. Consumers get
a self-contained app bundle; no local JDK/JRE is required.

This is a packaging artifact, **not** part of the default Maven build.
Two invocation paths exist:

```bash
# 1. directly (from anywhere in the repo)
bash tools/jlink/build-runtime.sh

# 2. opt-in Maven profile (requires core itself to be built)
mvn -B -ntp -f core/pom.xml package -Pjlink-runtime
```

The profile (`jlink-runtime` in `core/pom.xml`) simply execs this script
at the `package` phase. It is deliberately opt-in so default builds stay
fast.

## JDK discovery

The script picks the first available JDK 27 toolchain:

| Priority | Source | Notes |
|---|---|---|
| 1 | `JLINK_JDK` | Explicit JDK home containing `bin/jlink`. Hard-fails if missing. |
| 2 | `~/jdks/jdk-27` | The author's pinned JDK 27 install. |
| 3 | `JAVA_HOME` | Whatever JDK the caller exported. |
| 4 | `jlink` on `PATH` | Last resort. |

The image embeds the exact JDK it was built with — rebuilding with a
newer `27.x` at release time is recommended (see "JDK drift" below).

## Module list

Default module set (derived from `core/src/main` imports — see
`plan/java-27-runtime/research/java-27-features-and-jlink.md` §4):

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

Deliberately excluded: `jdk.httpserver` (test-only — the image runs the
consumer app on the classpath, not test fixtures).

Consumers with exotic needs extend the list via the
`JLINK_MODULES` env override (comma-separated, replaces the default):

```bash
JLINK_MODULES="java.base,java.net.http,java.naming,jdk.crypto.cryptoki,..." \
    bash tools/jlink/build-runtime.sh
```

- `java.naming` — only if the consumer app uses JNDI.
- `jdk.crypto.cryptoki` — only for PKCS11/HSM consumers.
- `jdk.incubator.vector` — only if the consumer uses the Vector API
  (see the deferred Vector API decision in `plan/java-27-runtime`).

**Automatic-module trap:** never pass app jars or dependency jars to
`--module-path`/`--add-modules` — jlink errors on automatic modules.
The script does not auto-detect app modules; that is why this is a
checked-in script rather than `maven-jlink-plugin`.

## Environment knobs

| Variable | Default | Effect |
|---|---|---|
| `JLINK_JDK` | — | JDK home containing `bin/jlink` (priority 1 discovery). |
| `JLINK_MODULES` | `java.base,java.net.http,java.management,jdk.management,jdk.crypto.ec,java.logging,jdk.localedata` | Full `--add-modules` list (replaces default). |
| `JLINK_OUTPUT` | `target/jlink-runtime` (repo root) | Image output directory. |
| `JLINK_ADD_OPTIONS` | empty | Passed verbatim to jlink `--add-options`, baking consumer JVM flags into the image launcher (e.g. `"-Xmx512m -XX:+UseParallelGC"`). |

Example:

```bash
JLINK_ADD_OPTIONS="-Xmx512m" bash tools/jlink/build-runtime.sh
```

## Launch recipe

```bash
target/jlink-runtime/bin/java -cp "app.jar:deps/*" com.example.Main
```

`-cp` is required — the image is a JRE, not a launcher that knows your
classpath. See `expl/jlink-runtime/run-with-runtime.sh` for a complete
copy-adapt example that builds the image, resolves dependencies, boots
`CoreBootstrapModule`, and asserts a marker line.

## Size expectations

| Measurement | Expected |
|---|---|
| Uncompressed image | ~60–75 MB expected; **actual 44 MB** (JDK 27.0.1.1, 7 modules) |
| `jlink-runtime.zip` (`zip -qr`) | **actual 24 MB** |
| Full JDK 27 for comparison | ~300 MB |

Actuals are printed by the script after each build (`modules linked`,
`uncompressed`). Release-time actuals on Temurin 27.0.1.1: **44 MB
uncompressed, 24 MB zipped, 7 modules linked**.

## Release packaging (s9 / publication stage)

The zipped image is a gitignored build artifact. The packaging command
for a GitHub release upload is:

```bash
bash tools/jlink/build-runtime.sh
(cd target && zip -qr jlink-runtime.zip jlink-runtime)
# upload target/jlink-runtime.zip as a release artifact
```

Actual release upload is a publication-stage action and is user-gated;
this document only records the recipe.

## Known limitations

- **Bash only.** A `.ps1` twin for Windows is a possible follow-up.
- **JDK drift.** The image is pinned to the JDK it was built with;
  rebuild with the latest `27.x` before each release.
- **Missing modules fail at runtime.** If core or a consumer lazily
  needs a module not in the list, the image fails with
  `ClassNotFoundException`/`NoClassDefFoundError` — extend
  `JLINK_MODULES` per the table above.
