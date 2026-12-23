#!/usr/bin/env bash
# End-to-end smoke: builds the stripped JDK 27 runtime image via
# tools/jlink/build-runtime.sh, packages this example app with its
# dependency jars, launches jlink_example.Main on the image's bin/java,
# and asserts the marker line + exit 0.
#
# NOT a unit test — this is a manual verification script (see
# plan/java-27-runtime/sections/s7-jlink-tooling.md). It is never wired
# into surefire or CI test lanes.
#
# PREREQUISITE: core must be installed to the local Maven repo first:
#   mvn -B -ntp -f core/pom.xml install -DskipTests
set -euo pipefail

EXAMPLE_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "${EXAMPLE_DIR}/../.." && pwd)"
RUNTIME="${JLINK_OUTPUT:-${REPO_ROOT}/target/jlink-runtime}"
APP_TARGET="${EXAMPLE_DIR}/target"
APP_JAR="${APP_TARGET}/jlink-runtime-example-1.0.0-SNAPSHOT.jar"
DEPS_DIR="${APP_TARGET}/jlink-runtime-deps"
MARKER="JLINK_RUNTIME_SMOKE_OK"

log()  { echo "run-with-runtime: $*"; }
fail() { echo "run-with-runtime: ERROR - $1" >&2; exit 1; }

# 1. Build the runtime image (respects JLINK_* env overrides).
bash "${REPO_ROOT}/tools/jlink/build-runtime.sh"
[ -x "${RUNTIME}/bin/java" ] || fail "runtime launcher missing: ${RUNTIME}/bin/java"

# 2. Build the example app jar and copy its runtime dependencies.
log "building example app + resolving dependencies ..."
mvn -B -ntp -f "${EXAMPLE_DIR}/pom.xml" package -DskipTests
mvn -B -ntp -f "${EXAMPLE_DIR}/pom.xml" dependency:copy-dependencies \
    -DoutputDirectory="${DEPS_DIR}" -DincludeScope=runtime
[ -f "${APP_JAR}" ] || fail "app jar not produced: ${APP_JAR}"
[ -d "${DEPS_DIR}" ] || fail "dependency dir missing: ${DEPS_DIR}"

# 3. Boot on the image's bin/java — classpath app pattern.
log "launching ${RUNTIME}/bin/java -cp \"${APP_JAR}:${DEPS_DIR}/*\" jlink_example.Main"
RC=0
OUTPUT="$("${RUNTIME}/bin/java" \
    -cp "${APP_JAR}:${DEPS_DIR}/*" \
    jlink_example.Main)" || RC=$?

echo "${OUTPUT}"
[ "${RC}" -eq 0 ] || fail "app exited with code ${RC}"
echo "${OUTPUT}" | grep -q "${MARKER}" \
    || fail "marker [${MARKER}] not found in app output"

log "smoke OK — core booted on the jlink image"
