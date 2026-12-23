#!/usr/bin/env bash
# Builds a stripped JDK 27 runtime image with jlink.
#
# The image contains JDK MODULES ONLY. Core and its dependencies
# (okhttp-jvm, okio, kotlin-stdlib, jackson) are automatic modules and
# CANNOT be linked by jlink — they stay on the classpath, launched by
# the image's own bin/java:
#
#   target/jlink-runtime/bin/java -cp "app.jar:deps/*" <main-class>
#
# This mirrors the japicmp-baseline.sh conventions: deterministic
# defaults, env-overridable knobs, clear logging, hard failure on
# misconfiguration. See tools/jlink/README.md for the full recipe and
# expl/jlink-runtime/run-with-runtime.sh for the end-to-end example.
#
# NOT wired into the default Maven lifecycle — it is a packaging
# artifact. Opt-in via the `jlink-runtime` Maven profile
# (`mvn -f core/pom.xml package -Pjlink-runtime`) or by running this
# script directly.
set -euo pipefail

MODULE_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "${MODULE_DIR}/../.." && pwd)"

log()  { echo "jlink-runtime: $*"; }
fail() { echo "jlink-runtime: ERROR - $1" >&2; exit 1; }

# ---------------------------------------------------------------------------
# JDK discovery (first hit wins):
#   1. JLINK_JDK      - explicit JDK home containing bin/jlink
#   2. ~/jdks/jdk-27  - the author's pinned JDK 27 install
#   3. JAVA_HOME      - whatever JDK the caller exported
#   4. PATH           - a bare `jlink` executable
# ---------------------------------------------------------------------------
JLINK_BIN=""

if [ -n "${JLINK_JDK:-}" ]; then
    if [ -x "${JLINK_JDK}/bin/jlink" ]; then
        JLINK_BIN="${JLINK_JDK}/bin/jlink"
    else
        fail "JLINK_JDK=[${JLINK_JDK}] does not contain bin/jlink."
    fi
elif [ -x "${HOME}/jdks/jdk-27/bin/jlink" ]; then
    JLINK_BIN="${HOME}/jdks/jdk-27/bin/jlink"
elif [ -n "${JAVA_HOME:-}" ] && [ -x "${JAVA_HOME}/bin/jlink" ]; then
    JLINK_BIN="${JAVA_HOME}/bin/jlink"
elif command -v jlink > /dev/null 2>&1; then
    JLINK_BIN="$(command -v jlink)"
else
    fail "no jlink found. Set JLINK_JDK, JAVA_HOME, or put JDK 27 on PATH."
fi

JLINK_JDK_HOME="$(cd "$(dirname "$(dirname "${JLINK_BIN}")")" && pwd)"
JLINK_JAVA_VERSION="$("${JLINK_BIN%/jlink}/java" -version 2>&1 | head -n 1 || true)"
log "using jlink: ${JLINK_BIN} (${JLINK_JAVA_VERSION})"

# ---------------------------------------------------------------------------
# Module list — JDK modules required by core's runtime surface
# (research §4): java.net.http for HttpClient paths, java.management for
# ManagementFactory, jdk.management for GcMonitorModule's
# com.sun.management imports, jdk.crypto.ec for ECDHE/ECDSA TLS,
# java.logging for OkHttp's JUL platform path.
# Override with JLINK_MODULES (comma-separated) for exotic consumers —
# e.g. add java.naming or jdk.crypto.cryptoki (PKCS11/HSM).
# ---------------------------------------------------------------------------
# jdk.localedata is required for --include-locales to have an effect —
# jlink fails without it. It carries only the en locale subset.
JLINK_MODULES="${JLINK_MODULES:-java.base,java.net.http,java.management,jdk.management,jdk.crypto.ec,java.logging,jdk.localedata}"

OUTPUT="${JLINK_OUTPUT:-${REPO_ROOT}/target/jlink-runtime}"

# JLINK_ADD_OPTIONS is passed verbatim to jlink's --add-options, baking
# consumer JVM flags (e.g. "-Xmx512m -XX:+UseParallelGC") into the image
# launcher. Left empty by default.
JLINK_ADD_OPTIONS="${JLINK_ADD_OPTIONS:-}"

if [ -d "${OUTPUT}" ]; then
    log "removing existing output: ${OUTPUT}"
    rm -rf "${OUTPUT}"
fi
mkdir -p "$(dirname "${OUTPUT}")"

log "building runtime image -> ${OUTPUT}"
log "modules: ${JLINK_MODULES}"

JLINK_ARGS=(
    --add-modules "${JLINK_MODULES}"
    --strip-debug
    --no-man-pages
    --no-header-files
    --compress zip-6
    --include-locales=en
    --output "${OUTPUT}"
)

if [ -n "${JLINK_ADD_OPTIONS}" ]; then
    JLINK_ARGS+=(--add-options "${JLINK_ADD_OPTIONS}")
    log "baked launcher options: ${JLINK_ADD_OPTIONS}"
fi

"${JLINK_BIN}" "${JLINK_ARGS[@]}"

# ---------------------------------------------------------------------------
# Size report — feeds the release-artifact decision (see README).
# ---------------------------------------------------------------------------
MODULE_COUNT="$("${OUTPUT}/bin/java" --list-modules | wc -l | tr -d ' ')"
UNCOMPRESSED="$(du -sm "${OUTPUT}" | cut -f1)"
log "image ready: ${OUTPUT}"
log "  modules linked : ${MODULE_COUNT}"
log "  uncompressed   : ${UNCOMPRESSED} MB"
log "  launcher       : ${OUTPUT}/bin/java"
log "smoke check     : ${OUTPUT}/bin/java --version"
