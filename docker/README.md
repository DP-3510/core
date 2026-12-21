# Docker Presets

Core is an **L0 library** — it ships no deployable image and no preset
scenarios of its own. The `docker/` tree holds a single reusable template
that consuming applications copy to containerize a Java 21 JAR built on
core.

## Layout

```text
docker/
└── java-21/                        # Java 21 base-image template
    ├── .env.example                # container, paths, network, JVM, JAR values
    ├── docker-compose.yml          # eclipse-temurin:21-jdk service definition
    ├── add-env/                    # application-side env templates
    │   ├── add.env.example         #   application-specific additional config
    │   └── infr.env.example        #   infrastructure integration config
    └── core-env/                   # core module env templates
        ├── <module>.env.example    #   one per core module family
        └── <module>.filled.env.example  # filled custom-value examples
```

`core-env/` carries one `*.env.example` per core configuration family
(`main`, `debugging`, `network`, `clients`, `vault`, `execution`,
`performance`, `progress`, `root-protection`, `secrets`, `security`), each
with a `*.filled.env.example` sibling that sets concrete custom values.
`secrets.filled.env.example` is a reference example only — never commit
real secret values.

`docker-compose.yml` references the operator-created real files
(`core-env/*.env`, `add-env/*.env`, `.env`) via `env_file`; only the
`.example` templates are tracked. The optional `add-env/shared.env` and the
commented `network_mode` / static-`ipv4_address` blocks are opt-in.

## Usage

Copy `docker/java-21/` into the application deployment workspace, create the
real `.env` files from the `.example` templates, and run
`docker compose up`. The full copy/edit/run walkthrough — including every
env family — is in
[../docs/guides/integration/docker-java-21.md](../docs/guides/integration/docker-java-21.md);
the template's expectations are mirrored under
[../expl/docker/java-21-template-expectations.md](../expl/docker/java-21-template-expectations.md)
and the env knobs under `expl/environment/`.

Unlike L2 apps there are no `development/` or `production-*/` preset
directories here: core has no runtime profile of its own — preset profiles
belong to the consuming application.

---

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-21
