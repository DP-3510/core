# Docker Presets

Core is an **L0 library** — it ships no deployable image and no preset
scenarios of its own. The `docker/` tree holds a single reusable template
that consuming applications copy to containerize a Java 27 JAR built on
core.

## Layout

```text
docker/
└── java-27/                        # Java 27 base-image template
    ├── .env.example                # container, paths, network, JVM, JAR values
    ├── docker-compose.yml          # eclipse-temurin:27-jdk service definition
    ├── add-var/                    # application-side var templates
    │   ├── add.env.example         #   application-specific additional config
    │   └── infr.env.example        #   infrastructure integration config
    └── core-var/                   # core module var templates
        ├── <module>.env.example    #   one per core module family
        └── <module>.filled.env.example  # filled custom-value examples
```

`core-var/` carries one `*.env.example` per core configuration family
(`main`, `debugging`, `network`, `clients`, `vault`, `execution`,
`performance`, `progress`, `terminal`, `runtime-resilience`, `variables`,
`root-protection`, `secrets`, `security`), each
with a `*.filled.env.example` sibling that sets concrete custom values.
`secrets.filled.env.example` is a reference example only — never commit
real secret values.

`docker-compose.yml` references the operator-created real files
(`core-var/*.env`, `add-var/*.env`, `.env`) via `env_file`; only the
`.example` templates are tracked. The optional `add-var/shared.env` and the
commented `network_mode` / static-`ipv4_address` blocks are opt-in.

## Usage

Copy `docker/java-27/` into the application deployment workspace, create the
real `.env` files from the `.example` templates, and run
`docker compose up`. The full copy/edit/run walkthrough — including every
var family — is in
[../docs/guides/integration/docker-java-27.md](../docs/guides/integration/docker-java-27.md);
the template's expectations are mirrored under
[../expl/docker/java-27-template-expectations.md](../expl/docker/java-27-template-expectations.md)
and the var knobs under `expl/variables/`.

Unlike L2 apps there are no `development/` or `production-*/` preset
directories here: core has no runtime profile of its own — preset profiles
belong to the consuming application.

---

**Last verified:** 2.0.0 — 2026-12-21
