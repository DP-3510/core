#!/usr/bin/env bash
# Builds the baseline jar used by japicmp-maven-plugin for the advisory
# API-compatibility report during `mvn verify`.
#
# No release or git tag exists yet for this project, so the baseline is the
# jar built from the previous commit (${JAPICMP_BASELINE_REF}, default HEAD~1).
#
# The baseline is produced in a detached git worktree so the main checkout is
# never touched. Advisory contract: this script NEVER fails the build. On any
# failure it copies the just-built jar as the baseline, which yields an empty
# (but still generated) compatibility report, and prints a loud warning.
#
# Once release tags exist, override the baseline ref via the environment:
#   JAPICMP_BASELINE_REF=v2.0.0-beta-01 mvn verify
#
# Strict mode for release branches: set JAPICMP_BASELINE_REQUIRED=1 to fail the
# build instead of silently falling back to an empty (current-jar) report:
#   JAPICMP_BASELINE_REQUIRED=1 JAPICMP_BASELINE_REF=v2.0.0-beta-01 mvn verify
set -uo pipefail

# Guard: this script can also be invoked inside the baseline worktree's own
# Maven run when the baseline ref already contains this plugin block.
if [ "${JAPICMP_BASELINE_BUILD:-0}" = "1" ]; then
    exit 0
fi

MODULE_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "${MODULE_DIR}/.." && pwd)"
cd "${MODULE_DIR}"

REF="${JAPICMP_BASELINE_REF:-HEAD~1}"
OUT_DIR="${MODULE_DIR}/target/japicmp-baseline"
BASELINE_JAR="${OUT_DIR}/core-baseline.jar"
CURRENT_JAR="$(ls "${MODULE_DIR}"/target/core-*.jar 2>/dev/null | grep -v -e '-sources\.jar' -e '-javadoc\.jar' -e '-tests\.jar' | head -n 1)"

mkdir -p "${OUT_DIR}"

fallback_to_current() {
    if [ "${JAPICMP_BASELINE_REQUIRED:-0}" = "1" ]; then
        echo "japicmp-baseline: ERROR - baseline build failed and JAPICMP_BASELINE_REQUIRED=1; failing the build instead of producing an empty compatibility report."
        exit 1
    fi
    echo "japicmp-baseline: WARNING - baseline build failed; copying the current jar as baseline so the compatibility report still runs (empty diff)."
    if [ -n "${CURRENT_JAR}" ] && [ -f "${CURRENT_JAR}" ]; then
        cp "${CURRENT_JAR}" "${BASELINE_JAR}"
    else
        echo "japicmp-baseline: WARNING - current jar not found either; japicmp will fail on the missing baseline file."
    fi
    exit 0
}

# resolve the requested ref; fall back to HEAD (committed state) when absent
if ! git -C "${REPO_ROOT}" rev-parse --verify --quiet "${REF}^{commit}" > /dev/null 2>&1; then
    echo "japicmp-baseline: ref [${REF}] not found; falling back to HEAD."
    REF="HEAD"
fi

WORKTREE="$(mktemp -d "${OUT_DIR}/worktree.XXXXXX")"
cleanup() {
    git -C "${REPO_ROOT}" worktree remove --force "${WORKTREE}" > /dev/null 2>&1 || true
    rm -rf "${WORKTREE}"
}
trap cleanup EXIT

if ! git -C "${REPO_ROOT}" worktree add --detach "${WORKTREE}" "${REF}" > /dev/null 2>&1; then
    echo "japicmp-baseline: failed to create git worktree for [${REF}]."
    fallback_to_current
fi

echo "japicmp-baseline: building baseline jar for [${REF}] (detached worktree, tests skipped) ..."
if ! (cd "${WORKTREE}/core" && JAPICMP_BASELINE_BUILD=1 mvn -B -ntp package -Dmaven.test.skip=true -Djacoco.skip=true); then
    echo "japicmp-baseline: baseline Maven build failed."
    fallback_to_current
fi

BASELINE_BUILT="$(ls "${WORKTREE}/core/target"/core-*.jar 2>/dev/null | grep -v -e '-sources\.jar' -e '-javadoc\.jar' | head -n 1)"
if [ -z "${BASELINE_BUILT}" ] || [ ! -f "${BASELINE_BUILT}" ]; then
    echo "japicmp-baseline: baseline jar was not produced by the Maven build."
    fallback_to_current
fi

cp "${BASELINE_BUILT}" "${BASELINE_JAR}"
echo "japicmp-baseline: baseline jar ready -> ${BASELINE_JAR} (ref ${REF})"
