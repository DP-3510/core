# Presets

Remote-config / remote-report example documents for DP-3510 ecosystem repos.

Core is an **L0 library**: it defines no remote documents or persisted
collections of its own — the remote config/report documents an application
loads through the SDK belong to that consumer. Copy-pasteable documents for
those collections live in each consuming repo's `presets/` tree (see the
repo-organization standard, `standards/repo-organization.md` §5).

This directory intentionally holds no documents — it exists so the canonical
top-level layout is uniform across the ecosystem. If core ever ships an
example remote-config/report document of its own, it lands here as
`presets/<db>/<collection>/*.json` plus an `import.sh` when import tooling
exists.
