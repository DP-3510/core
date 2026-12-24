#!/usr/bin/env bash
# Builds the baseline jar used by japicmp-maven-plugin for the API
# compatibility report during `mvn verify`.
#
# Baseline ref: ${JAPICMP_BASELINE_REF}. Default resolution order:
#   1. explicit JAPICMP_BASELINE_REF override (always wins)
#   2. newest v* tag reachable from HEAD (git describe --tags --match 'v*')
#   3. newest v* tag by version sort — covers release tags that live on
#      the release branch and are not ancestors of the working branch
#   A tag pointing at HEAD itself (the release commit) is never a valid
#   baseline — the diff against itself is guaranteed empty, the exact
#   failure mode this script exists to prevent — so it is skipped.
#   4. HEAD~1 — only when the repository has no usable v* tag
#      (pre-release history)
# For a stable release line the previous release tag is the baseline
# (see RELEASING.md / docs/guides/migration.md); pin an explicit ref to
# compare against a different baseline:
#   JAPICMP_BASELINE_REF=v1.5.0 JAPICMP_BASELINE_REQUIRED=1 mvn verify
#
# The baseline is produced in a detached git worktree so the main checkout
# is never touched. STRICT CONTRACT (audit B4): this script FAILS the build
# when the baseline cannot be produced — the old current-jar fallback
# yielded a guaranteed-empty diff that looked like a clean compatibility
# report. JAPICMP_BASELINE_REQUIRED=1 is accepted for explicitness (CI
# sets it) but is now the only mode; there is no advisory fallback. To run
# a build without the baseline check, skip the exec goal:
#   mvn verify -Dexec.skip=true
set -uo pipefail

# Guard: this script can also be invoked inside the baseline worktree's own
# Maven run when the baseline ref already contains this plugin block.
if [ "${JAPICMP_BASELINE_BUILD:-0}" = "1" ]; then
    exit 0
fi

MODULE_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "${MODULE_DIR}/.." && pwd)"
cd "${MODULE_DIR}"

if [ -n "${JAPICMP_BASELINE_REF:-}" ]; then
    REF="${JAPICMP_BASELINE_REF}"
else
    # Prefer the newest v* tag reachable from HEAD. Release tags can live
    # on the release branch rather than on the working branch, so when
    # describe finds nothing fall back to the highest-version v* tag in
    # the repo; HEAD~1 remains only for pre-release history with no tags.
    HEAD_SHA="$(git -C "${REPO_ROOT}" rev-parse HEAD)"
    CAND="$(git -C "${REPO_ROOT}" describe --tags --abbrev=0 --match 'v*' 2>/dev/null || true)"
    # A tag on HEAD itself is the release commit, not a baseline.
    if [ -n "${CAND}" ] && [ "$(git -C "${REPO_ROOT}" rev-parse "${CAND}^{commit}" 2>/dev/null)" = "${HEAD_SHA}" ]; then
        CAND=""
    fi
    if [ -z "${CAND}" ]; then
        while IFS= read -r tag; do
            [ -z "${tag}" ] && continue
            if [ "$(git -C "${REPO_ROOT}" rev-parse "${tag}^{commit}" 2>/dev/null)" != "${HEAD_SHA}" ]; then
                CAND="${tag}"
                break
            fi
        done <<EOF
$(git -C "${REPO_ROOT}" tag -l 'v*' --sort=-v:refname)
EOF
    fi
    REF="${CAND:-HEAD~1}"
fi
OUT_DIR="${MODULE_DIR}/target/japicmp-baseline"
BASELINE_JAR="${OUT_DIR}/core-baseline.jar"

mkdir -p "${OUT_DIR}"

fail() {
    echo "japicmp-baseline: ERROR - $1"
    echo "japicmp-baseline: the compatibility baseline could not be produced; refusing to emit an empty (current-jar) diff. Set JAPICMP_BASELINE_REF to a valid ref or skip the check with -Dexec.skip=true."
    exit 1
}

# resolve the requested ref; an unresolvable ref is a hard failure —
# silently degrading to HEAD would hide a misconfigured baseline
if ! git -C "${REPO_ROOT}" rev-parse --verify --quiet "${REF}^{commit}" > /dev/null 2>&1; then
    fail "baseline ref [${REF}] not found."
fi

WORKTREE="$(mktemp -d "${OUT_DIR}/worktree.XXXXXX")"
cleanup() {
    git -C "${REPO_ROOT}" worktree remove --force "${WORKTREE}" > /dev/null 2>&1 || true
    rm -rf "${WORKTREE}"
}
trap cleanup EXIT

if ! git -C "${REPO_ROOT}" worktree add --detach "${WORKTREE}" "${REF}" > /dev/null 2>&1; then
    fail "failed to create git worktree for [${REF}]."
fi

echo "japicmp-baseline: building baseline jar for [${REF}] (detached worktree, tests skipped) ..."
if ! (cd "${WORKTREE}/core" && JAPICMP_BASELINE_BUILD=1 mvn -B -ntp package -Dmaven.test.skip=true -Djacoco.skip=true); then
    fail "baseline Maven build failed for [${REF}]."
fi

BASELINE_BUILT="$(ls "${WORKTREE}/core/target"/core-*.jar 2>/dev/null | grep -v -e '-sources\.jar' -e '-javadoc\.jar' | head -n 1)"
if [ -z "${BASELINE_BUILT}" ] || [ ! -f "${BASELINE_BUILT}" ]; then
    fail "baseline jar was not produced by the Maven build for [${REF}]."
fi

cp "${BASELINE_BUILT}" "${BASELINE_JAR}"
echo "japicmp-baseline: baseline jar ready -> ${BASELINE_JAR} (ref ${REF})"
