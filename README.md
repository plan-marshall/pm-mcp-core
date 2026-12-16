# pm-mcp-core

## Status

[![Java CI with Maven](https://github.com/plan-marshall/pm-mcp-core/actions/workflows/maven.yml/badge.svg)](https://github.com/plan-marshall/pm-mcp-core/actions/workflows/maven.yml)
[![Integration Tests](https://github.com/plan-marshall/pm-mcp-core/actions/workflows/integration-tests.yml/badge.svg)](https://github.com/plan-marshall/pm-mcp-core/actions/workflows/integration-tests.yml)
[![License: proprietary](https://img.shields.io/badge/license-proprietary-lightgrey.svg)](LICENSE.md)

[![Quality Gate Status](https://sonarcloud.io/api/project_badges/measure?project=plan-marshall_pm-mcp-core&metric=alert_status)](https://sonarcloud.io/summary/new_code?id=plan-marshall_pm-mcp-core)
[![Lines of Code](https://sonarcloud.io/api/project_badges/measure?project=plan-marshall_pm-mcp-core&metric=ncloc)](https://sonarcloud.io/summary/new_code?id=plan-marshall_pm-mcp-core)
[![Coverage](https://sonarcloud.io/api/project_badges/measure?project=plan-marshall_pm-mcp-core&metric=coverage)](https://sonarcloud.io/summary/new_code?id=plan-marshall_pm-mcp-core)

## What is it?

**pm-mcp-core** is the plain-Java engine of [plan-marshall-mcp](https://github.com/plan-marshall/plan-marshall-mcp):
the foundation `pm-core`, the workflow engine `pm-workflow`, the daemon logic that needs no framework
`pm-runtime`, and the provider modules under `pm-providers`. The Quarkus assembly that wires the engine into
the daemon `pm-mcpd` is `pm-mcp-server` in plan-marshall-mcp. Beside them, `pm-corpus-sources` holds the import of the
public sources of the verification corpus, which only the local verification runs: no shipped module depends on it.

No module here uses Quarkus, CDI, Vert.x or an MCP library. The engine is consumed by the assembly and by the
client modules of plan-marshall-mcp; it consumes `pm-api` of
[pm-mcp-clients](https://github.com/plan-marshall/pm-mcp-clients) the same way.

The modules are proprietary software; see [LICENSE.md](LICENSE.md). They are deployed as `SNAPSHOT` versions to
the GitHub Packages registry of the organisation `plan-marshall` on every merge to `main` and are never
released.

## Documentation

The requirements, use cases, roadmap, shared specifications and user documentation live in
[plan-marshall-documentation](https://github.com/plan-marshall/plan-marshall-documentation). The
specifications the modules here implement are kept beside the code:

* [Specification](doc/Specification.adoc) — the index of the technical specifications implemented here
* [Implementation Watch](doc/ImplementationWatch.adoc) — the watch items of those specifications
* [Traceability](doc/Traceability.adoc) — what each implemented requirement is implemented by, verified by and
  documented in
* [Log Messages](doc/LogMessages.adoc) — the log message catalogue of the modules
* [Architecture Decision Records](doc/adr/README.adoc) — the ADR index of the repository
* [Work Packages](doc/plans/README.adoc) — the work-package index and its package files

Each module documents its packages, developer documentation and ADRs in its own README:
[`pm-core`](pm-core/README.adoc), [`pm-workflow`](pm-workflow/README.adoc),
[`pm-runtime`](pm-runtime/README.adoc), [`pm-corpus-sources`](pm-corpus-sources/README.adoc) and
[`pm-providers`](pm-providers/README.adoc).

## Modules

The listing of the modules, their responsibilities and the dependencies each is allowed lives only in the
[Module Structure Specification](../plan-marshall-documentation/doc/specification/module-structure.adoc#modules)
of plan-marshall-documentation. The relative links above into sibling repositories resolve when the repositories
are checked out beside each other, not in the web view of a single repository.

## Technology

* Java 25, built with Maven and the Maven wrapper
* Lombok and JSpecify (`@NullMarked` packages, `Optional<T>` for absence)
* JUnit 5 with EasyMock and the `cuioss.test` libraries; ArchUnit for the architecture guards
* `cui-java-tools` for logging, `cui-http` in the HTTP-based provider modules, `pm-runtime` and `pm-corpus-sources`,
  JGit in `pm-provider-git` and `pm-corpus-sources`, and commonmark and LSP4J in `pm-runtime`

## Build

The primary build path is the plan-marshall build executor. It runs the Maven wrapper with the given argument
string and reports a structured result:

```bash
python3 .plan/execute-script.py plan-marshall:build-maven:maven run --command-args "verify"
```

The full set of executor commands is listed in the "Build Commands" section of [CLAUDE.md](CLAUDE.md). Each
one passes its `--command-args` string to the Maven wrapper, so the `./mvnw` equivalents below run the same
build:

```bash
./mvnw compile                                  # Compile
./mvnw verify -Ppre-commit                      # Quality gate: rewrites licence headers and applies the OpenRewrite recipes (review and commit the diff)
./mvnw verify                                   # Full verify
./mvnw verify -Pcoverage                        # Coverage (minimum 80% instruction and branch coverage per module)
./mvnw test -pl pm-core -am                     # Tests of one module (pm-core, pm-workflow, pm-runtime, pm-corpus-sources or a provider)
./mvnw verify -Pintegration-tests -pl pm-core -am   # Integration tests of pm-core
./mvnw verify -Pintegration-tests -pl pm-runtime -am # Integration tests of pm-runtime
```

NOTE: AI coding agents use the executor commands from `CLAUDE.md` and do not hard-code `./mvnw`/`mvn` when
the executor is available. Contributors without plan-marshall have no `.plan/execute-script.py` — the executor
is generated per machine and gitignored, so a fresh clone does not contain it — and run the `./mvnw`
equivalents above instead.

## Registry

A machine that builds needs a token for the GitHub Packages registry of the organisation `plan-marshall`; the
one-time setup is described in [Registry Setup](../plan-marshall-documentation/doc/developer/registry-setup.adoc).
The Maven CLI reads the registry profile from [`.mvn/settings.xml`](.mvn/settings.xml) through
`.mvn/maven.config`; in an IDE, keep the same `plan-marshall` profile and repositories in `~/.m2/settings.xml`
beside the token as well.

## License

pm-mcp-core is proprietary software; all rights reserved. See [LICENSE.md](LICENSE.md). This repository does
not accept external contributions ([CONTRIBUTING.md](CONTRIBUTING.md)).
