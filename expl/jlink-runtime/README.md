# jlink-runtime example

This example proves that a consumer application boots on a **stripped
JDK 27 runtime image** produced by `tools/jlink/build-runtime.sh`, with
core and its dependencies on the plain classpath — no local JDK/JRE
required at runtime.

The image contains JDK modules only. Core, `okhttp-jvm`, `okio`,
`kotlin-stdlib`, and `jackson` are automatic modules, which `jlink`
cannot link, so they stay on the classpath and are launched by the
image's own `bin/java`.

## Layout

| File | Purpose |
|---|---|
| `pom.xml` | Standalone consumer POM (not a reactor module) depending on `io.github.dp-3510:core:2.1.0` — the published release line; use `2.1.1-SNAPSHOT` only for a local core install during development. |
| `src/main/java/jlink_example/Main.java` | Boots `CoreBootstrapModule` (same shape as `expl/consumer-maven`), prints `JLINK_RUNTIME_SMOKE_OK java=<version>`. |
| `src/test/java/jlink_example/CoreBootstrapJlinkTest.java` | JUnit smoke mirroring the consumer-maven test style — run under a normal JDK, not the image. |
| `run-with-runtime.sh` | End-to-end smoke: builds the image, packages the app, launches it on `bin/java`, asserts the marker. Manual verification only — never wired into surefire/CI. |

## Prerequisites

1. JDK 27 on the build machine (the script discovers `~/jdks/jdk-27`,
   then `JAVA_HOME`, then `jlink` on `PATH`; override with `JLINK_JDK`).
2. Only when building against unreleased local core changes (developing core
   itself), install the current `2.1.1-SNAPSHOT` to the local Maven repo —
   the POM otherwise resolves the published `io.github.dp-3510:core:2.1.0`
   from Maven Central:

   ```bash
   mvn -B -ntp -f core/pom.xml install -DskipTests
   ```

   (`install` ≠ `verify`; no test execution. The same prerequisite
   applies to `expl/consumer-maven`.)

## Run the end-to-end smoke

From the repository root:

```bash
bash expl/jlink-runtime/run-with-runtime.sh
```

The script:

1. Runs `tools/jlink/build-runtime.sh` → `target/jlink-runtime/`
   (respects `JLINK_MODULES`, `JLINK_OUTPUT`, `JLINK_ADD_OPTIONS`,
   `JLINK_JDK`).
2. Runs `mvn -f expl/jlink-runtime/pom.xml package -DskipTests` and
   `dependency:copy-dependencies` into `expl/jlink-runtime/target/`.
3. Launches:

   ```bash
   target/jlink-runtime/bin/java \
       -cp "expl/jlink-runtime/target/jlink-runtime-example-1.0.0-SNAPSHOT.jar:expl/jlink-runtime/target/jlink-runtime-deps/*" \
       jlink_example.Main
   ```

   and asserts `JLINK_RUNTIME_SMOKE_OK` plus exit 0.

Expected output ends with:

```text
JLINK_RUNTIME_SMOKE_OK java=27.0.1.1
run-with-runtime: smoke OK — core booted on the jlink image
```

## Manual steps (if you prefer to drive each stage)

```bash
# 1. build the image
bash tools/jlink/build-runtime.sh

# 2. build the app + copy deps
mvn -B -ntp -f expl/jlink-runtime/pom.xml package -DskipTests
mvn -B -ntp -f expl/jlink-runtime/pom.xml dependency:copy-dependencies \
    -DoutputDirectory=expl/jlink-runtime/target/jlink-runtime-deps \
    -DincludeScope=runtime

# 3. launch on the image (from the repo root)
target/jlink-runtime/bin/java \
    -cp "expl/jlink-runtime/target/jlink-runtime-example-1.0.0-SNAPSHOT.jar:expl/jlink-runtime/target/jlink-runtime-deps/*" \
    jlink_example.Main
```

## Size expectations

The stripped image measured **44 MB uncompressed / 24 MB zipped**
(`target/jlink-runtime.zip`) on Temurin 27.0.1.1 — versus ~300 MB for a
full JDK. The script prints actuals after every build; see
`tools/jlink/README.md` for the module list rationale, var knobs, and
the release-packaging recipe.

## Consumers

Copy this POM shape for a real application: keep the
`io.github.dp-3510:core` dependency aligned with the installed/released
version, replace the example group/artifact metadata, and launch with
`runtime/bin/java -cp "app.jar:deps/*" <your-main>`.
