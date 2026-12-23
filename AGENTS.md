# Repository workflow rules

This repository (`DP-3510/core`) is PUBLIC under the Apache License, Version 2.0.

- `main-dev` is the author's main development branch — all day-to-day work happens on it.
- All changes must be made first on the `main-dev` branch — never start work directly on `main`.
- Do not merge or promote anything to `main` until the GitHub CI run on `main-dev` passes.
- Only after a green CI run on `main-dev` may the change be merged to `main`.
