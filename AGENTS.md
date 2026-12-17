# Repository workflow rules

This repository (`DP-3510/core`) is PUBLIC under the Apache License, Version 2.0.

- All changes must be made first on the `dev` branch — never start work directly on `main`.
- Do not merge or promote anything to `main` until the GitHub CI run on `dev` passes.
- Only after a green CI run on `dev` may the change be merged to `main`.
