# Review — expl-expectations-verify (round 1)

- Step: `expl-expectations-verify`, stage `expl`, review round 1, date 2026-12-12.
- Verdict: **APPROVED** (REVIEWED-ACCEPTED).

## Evidence inspected (reviewer-produced)

- `git diff expl/docker/java-21-template-expectations.md docs/1.5.0/integration/docker-java-21.md`
  — shows exactly two minimal edits: stale placeholder examples
  (`true / false`, `5000x`, `name-version-SNAPSHOT.jar`, `RAM_Q`) replaced by
  `<boolean>` / `<application-name>` / `<application-jar-name>` in both files. No other
  changes in either file.
- `find docker/java-21 -type f` → 10 files; matches the file tree documented in both
  docs exactly (root `.env.example`, `docker-compose.yml`, `add-env/` 2 files,
  `core-env/` 6 files).
- `grep -rn 'true / false\|5000x\|name-version-SNAPSHOT.jar\|RAM_Q' docker/ expl/ docs/`
  → no hits (exit 1).
- `grep -rn '<boolean>\|<application-name>\|<application-jar-name>' docker/java-21/` →
  `<boolean>` at 9 sites; `<application-name>` at `core-env/main.env.example:3`
  (`APP_NAME=`); `<application-jar-name>` at `.env.example:23` (`JAR_NAME=`).
- `git log -S 'name-version-SNAPSHOT.jar' -- docker/java-21` → placeholders removed by
  commit `3f932a2` ("Hardened environment templates and repository hygiene."); claim
  verified.
- Compose claims spot-checked against `docker/java-21/docker-compose.yml`:
  `eclipse-temurin:21-jdk` (line 6), `tty: true`/`stdin_open: true` (10-11), env_file
  list matching real `core-env/*.env` names (13-18), commented optional
  `add-env/shared.env` (21), TLS mount `:ro` (24), external `docker_subnet` (31,37-38),
  entrypoint `java ${JAVA_OPTS} -jar ${APP_DATA_PATH}/${JAR_NAME}` (33) — all consistent
  with both docs.
- `git status` — no production code touched by this step; the only modified files
  attributable to `expl-expectations-verify` are the two declared doc files.

## Findings

None blocking. No stale claims remain; every spot-checked claim (file tree, copy
commands, compose references, image, ports, mounts, placeholders) is accurate.

## Non-blocking observations

- `docs/1.5.0/integration/docker-java-21.md` line 7 references the
  `DP-3510/docker-images` repo mirror; out of scope for this step (covered by
  `docker-images-sync`).

## Follow-up

No further review pass required.
