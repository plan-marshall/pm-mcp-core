# CLAUDE.md

Guidance for Claude Code (claude.ai/code) when working in this repository.

## Project

`pm-mcp-core` holds the plain-Java engine of plan-marshall-mcp (PM-MCP): the foundation `pm-core`, the workflow
engine `pm-workflow`, the provider modules under `pm-providers`, and `pm-runtime`, the daemon's logic that needs no framework;
beside them `pm-corpus`, the model verification corpus's own items as resources, with no code. The public sets of the corpus
and their import are in the repository `plan-marshall/pm-mcp-verification`. The Quarkus assembly
`pm-mcp-server` that wires these modules into the daemon `pm-mcpd`, and all model-facing content, live in
`plan-marshall/plan-marshall-mcp`; the client contract `pm-api` and the client binaries in
`plan-marshall/pm-mcp-clients`.

The only listing of the repositories, the modules, their responsibilities and allowed dependencies is the Module
Structure Specification of the product (`doc/specification/module-structure.adoc` in
`plan-marshall/plan-marshall-documentation`); name modules from there and
never copy the listing here. This file names modules only where a build command, an artifact or a dependency rule of
this repository needs them. The specifications this repository implements live here, beside the code
(ADR `doc/adr/007-specifications-of-the-engine-in-this-repository.adoc`): `doc/Specification.adoc` with
`doc/specification/`, their implementation watch `doc/ImplementationWatch.adoc` with `doc/implementation-watch/`, and
`doc/Traceability.adoc`, which records what each requirement implemented here is implemented by, verified by and
documented in. The requirements, use cases, roadmap, the shared specifications (`module-structure.adoc` among them),
`implementation-watch/cross-cutting.adoc`, and the concept and user documentation live in the documentation
repository `plan-marshall/plan-marshall-documentation`; the developer documentation of a package and the architectural
decision-log records (ADRs) live in the module (section "Module Documentation"). The code documentation (Javadoc and
`package-info.java`) and the work package files with their index below `doc/plans/` live here as well. A plan changes
the specification, watch and traceability here in its own pull request; it opens a pull request in the documentation
only to correct a requirement or to change `cross-cutting.adoc` or a specification that lives there. Every concrete
implementation follows the project skill `traced-implementation`, which lives there with `doc-review`; the skills of
the same names here only point to them. Links here are relative, also into the documentation (sibling paths).

## Project Setup

`../plan-marshall-documentation/doc/developer/project-setup.adoc` is the reference for how the project is organised and
worked on: the repositories and their checkouts beside each other, building, how the repositories depend on each other,
what every repository is set up with, how the work is planned as work packages, and how a change gets from a branch to
`main`. Read it before starting work. This file holds only what is specific to this repository.

## Module Documentation

The documentation that belongs to the code lives beside it, in four places:

- `{module}/README.adoc`: the module's purpose, its packages, its build and test commands, and links to its
  developer documentation and ADRs.
- `{module}/doc/developer/{package}.adoc`: the developer documentation of one package.
- `{module}/doc/adr/{package}/NNN-{slug}.adoc`: one ADR per design decision of the package, numbered per directory.
- `doc/adr/NNN-{slug}.adoc`: one ADR per design decision that concerns the whole repository; the template is
  `doc/adr/template.adoc`, the index `doc/adr/README.adoc`.

A plan writes the developer documentation of the packages it changes and one ADR per design decision it takes, in
its own pull request.

## Build

### Build Commands

- Never hard-code a build tool command; call the build by its canonical name through the commands below.
- Compile: `python3 .plan/execute-script.py plan-marshall:build-maven:maven run --command-args "compile"`
- Quality gate: `python3 .plan/execute-script.py plan-marshall:build-maven:maven run --command-args "verify -Ppre-commit"`
  (rewrites files: licence headers, OpenRewrite recipes, import order; review every resulting diff and commit it,
  then run the full verify again)
- Full verify: `python3 .plan/execute-script.py plan-marshall:build-maven:maven run --command-args "verify"`
- Coverage: `python3 .plan/execute-script.py plan-marshall:build-maven:maven run --command-args "verify -Pcoverage"`
  (minimum 80% instruction and branch coverage per module)
- Tests (`{module}`): `python3 .plan/execute-script.py plan-marshall:build-maven:maven run --command-args "test -pl {path} -am"`
  — only on the modules with tests: `pm-core`, `pm-workflow`, `pm-runtime`, `pm-corpus`, and below `pm-providers/` each of
  `pm-provider-http`, `pm-provider-ci`, `pm-provider-git`, `pm-provider-github`, `pm-provider-gitlab`,
  `pm-provider-forgejo`, `pm-provider-sonar`
- Integration tests (`pm-core`): `python3 .plan/execute-script.py plan-marshall:build-maven:maven run --command-args "verify -Pintegration-tests -pl pm-core -am"`
  — only on `pm-core`
- Integration tests (`pm-runtime`): `python3 .plan/execute-script.py plan-marshall:build-maven:maven run --command-args "verify -Pintegration-tests -pl pm-runtime -am"`
  — only on `pm-runtime`
- Run a build with a Bash timeout of 600000ms.
- Analyse the TOON result of every build: `status`, `errors[N]{file,line,message,category}`, `log_file`.

### Build Rules

- This repository builds no binary. Native-image metadata of a class travels with its module
  (`META-INF/native-image/de.planmarshall/<name>/`); a change to it is verified by the native build of `pm-mcpd` in
  plan-marshall-mcp against the deployed `SNAPSHOT`.
- Always build and test through Maven and JUnit; never run `javac` directly or write ad-hoc verifier classes.
- The compiler runs with `failOnWarning`: fix deprecations and warnings, don't suppress them.
- `.mvn/maven.config` passes `.mvn/settings.xml` (the organisation's package registry, no token) as global
  settings; the token is the server `plan-marshall` of `~/.m2/settings.xml`.

### Generator Artifacts

Six modules publish their test scope as a `tests`-classified test JAR, built by `verify` and deployed with the
`SNAPSHOT` like every other artifact of the repository. The five generator artifacts carry only their generator
package, and `pm-core:tests` also the schema loader `SchemaResource` (ADR `doc/adr/016`), the assertion-message
scanner and the check of the schema pins `SchemaPins` (ADR `doc/adr/012`) and the shared routing helper `de.planmarshall.core.testing.routing` of the HTTP tests
(ADR `doc/adr/017`); `pm-runtime:tests` carries
its whole test scope, because the assembly already consumes `TestBases` and the
fakes there:

- `pm-core:tests` — consumable by `pm-workflow`, `pm-runtime` and every provider module.
- `pm-provider-http:tests` — consumable by `pm-provider-github`, `pm-provider-gitlab`, `pm-provider-forgejo` and
  `pm-provider-sonar`.
- `pm-provider-ci:tests` — consumable by `pm-provider-github`, `pm-provider-gitlab` and `pm-provider-forgejo`.
- `pm-provider-git:tests` — no consumer in this repository; the assembly `plan-marshall-mcp` may consume it.
- `pm-workflow:tests` and `pm-runtime:tests` — consumable by the assembly `plan-marshall-mcp` only, because neither
  may depend on the other and the rules forbid `pm-runtime` and the providers to depend on the engine.

A consumer of `pm-runtime:tests` declares `de.cuioss.test:cui-test-generator` in its own test scope as well:
`TestBases` draws the random suffix of its directory names from `Generators`, and a test scope is not inherited through
a test JAR, so without the dependency `TestBases.create(String)` fails with a missing class.

The two provider artifacts `pm-provider-ci:tests` and `pm-provider-git:tests` are the operator's decision of
2026-11-06 (PLAN-V2-92): a provider module that needs a generator for its own type in two or more of its own test
classes publishes it.

The assertion-message scanner (`de.planmarshall.core.testing.assertions`, PLAN-V2-103) is shared the same way: each
module guards its own test tree with a thin test that names its base package and reads its own `src/test/java`; the
scan logic is published once in `pm-core:tests`, never copied per module.

A consumer declares the artifact as a test-scope dependency of type `test-jar`; its version comes from the root
POM's `dependencyManagement`, never from a literal. The generators live in
`de.planmarshall.<module>.testing.generators`, one `TypedGenerator<T>` per type, registered by the module's factory
(`CoreGenerators`, `WorkflowGenerators`, `RuntimeGenerators`, `HttpGenerators`, `CiGenerators`, `GitGenerators`). The
convention and the consumers of each artifact are recorded in
`doc/adr/012-generator-artifacts.adoc`.

## Dependencies and Versions

- Parent `de.planmarshall:pm-mcp-parent`, resolved from the organisation's registry. It supplies the Java release,
  the managed third-party versions, the plugin management, the quality-gate recipes and the deployment target.
- `pm-api` comes from `pm-mcp-clients` as a `SNAPSHOT`, named by the property `version.pm-mcp-clients` in the root
  POM; a change to it is a pull request there, and its merge deploys the `SNAPSHOT` this repository builds against.
- The coding-skill dependencies are allowed (operator decision 2026-10-30; ADR `doc/adr/010`):
  `de.cuioss.test:cui-test-generator` (test), `de.cuioss.test:cui-test-value-objects` (test),
  `org.jspecify:jspecify` (compile), `org.projectlombok:lombok` (provided and annotation processor), and
  `org.easymock:easymock` (test). Every module except `pm-corpus` declares Lombok.
  `de.cuioss.test:cui-test-mockwebserver-junit5` (test) in `pm-runtime`, `pm-provider-http`, `pm-provider-github`,
  `pm-provider-gitlab`, `pm-provider-forgejo` and `pm-provider-sonar` is the R04 dependency (operator
  decision 2026-10-09), and in `pm-core`, for the shared routing helper of `pm-core:tests`, it is the operator's word of
  2026-11-28. Their versions come from the parent POM; a module POM carries no version literal.
- `com.tngtech.archunit:archunit-junit5` (test) in `pm-runtime` and in `pm-core`, the version from the parent POM. In
  `pm-runtime` it carries the architecture guard `OutboundCallsArchTest`, for which the operator gave the word on
  2026-10-29 (decision A1 of the spec of PLAN-V2-53; ADR `doc/adr/023`). `pm-core` has carried it for its `*ArchTest`
  classes since #31 (2026-10-11), before that word; that is a fact of the build, not an authorisation.
- `de.cuioss:workflow-core` (compile) and its `tests`-classified test JAR, the conformance kit (test), in `pm-workflow`
  alone: the generic half of the workflow engine, the open-source module `workflow-core` of `cuioss/cui-workflow`
  (operator's word of 2026-12-28; ADR `doc/adr/038`). Its version is the property `version.cui-workflow` of the root
  POM, a `SNAPSHOT` until the library has a release, resolved from the Central snapshot repository by the profile
  `cuioss-snapshots` of `.mvn/settings.xml`.
- Never add a dependency or a plugin without asking the user first. The six coding-skill dependencies above are the
  operator's answers — the five of 2026-10-30 and the R04 dependency of 2026-10-09 — for the coding-skill conformance
  family (PLAN-V2-83 to PLAN-V2-108), and ArchUnit's word is the one of 2026-10-29 its bullet names; anything else
  still needs a decision.
- Pre-1.0: no deprecation cycles, no backward-compatibility shims.

## Dependency Rules (enforced by the build)

The enforcer executions of the root POM fail the build for a violation; `BuildGuardsIT` of `pm-core` proves each of
them with a fixture project below `src/guard-controls`:

- No module depends on Quarkus, CDI, Vert.x or an MCP library, nor on `pm-mcp-server` or a client binary module.
- `pm-core` depends on `pm-api` alone among the modules of the product, and never on JGit or `cui-http`.
- `pm-workflow` depends on `pm-core` alone among the modules of the product, and never on JGit or `cui-http`.
- Only `pm-workflow` depends on the shared workflow core `de.cuioss:workflow-core`; the build refuses it in every other
  module.
- A provider module depends on `pm-core`, on `pm-provider-http` for the shared HTTP base and on `pm-provider-ci` for
  the CI contract; the contract modules `pm-provider-git` and `pm-provider-http` on no other provider module; a code
  analysis adapter (`pm-provider-sonar`) on the shared HTTP base alone among the provider modules, because Sonar is no
  CI provider and depends on no CI module.
- `pm-runtime` depends on `pm-core` and `pm-api` alone among the modules of the product, and it is the only module
  that depends on `commonmark` and LSP4J.
- `pm-corpus` holds resources and no code and depends on `pm-core` in test scope only, for the corpus validator. The import
  of the public corpus sources is in `pm-mcp-verification`, which no module here depends on and no release holds.
- No class of `pm-runtime` or `pm-core` opens a connection (a client socket, an HTTP client, a URL connection)
  except the four classes the exemption map of the guard names with their reasons, and only the destination classes of
  the closed list use `cui-http`'s client; `OutboundCallsArchTest` of `pm-runtime` proves both within its set
  ([Outbound-Call Guard Developer Guide](pm-runtime/doc/developer/runtime-guard.adoc)).
- The coordinates of the product come from the organisation registry: `.mvn/settings.xml` lists it before Maven
  Central, and the group id filter of `.mvn/rrf` (switched on in `.mvn/maven.config`) lets it be asked for
  `de.planmarshall` only. This check is inherited from the parent POM; its fixture here has its own `.mvn` with Maven
  Central listed first.
- No module carries model-facing content: nothing below `workflows/`, `roles/`, `bundles/` or `skills/` in a JAR.
  The modules read such content by its classpath location; test fixtures are written for the test, never copied
  from the content of the product.

## Code Standards

- Java 25, Lombok (`@UtilityClass`, `@Value`, `@Builder`), prefer records, `var` for obvious types, final fields,
  package-private over public where possible. No Quarkus, no CDI: a class that needs a framework type belongs in
  `pm-mcp-server`.
- Every package has a `package-info.java` with Javadoc; every public type is documented. The `package-info.java` of
  every production package carries `@NullMarked` (JSpecify).
- Absence is returned as `Optional<T>`, never as `null` and never as a `@Nullable` return. `Optional` is a return
  type only: a parameter, field or record component that may be absent is `@Nullable`.
- A record of four or more components carries `@Builder` (the documented rule of `java-lombok`); a smaller one keeps
  its canonical constructor. A class that holds only static methods is a Lombok `@UtilityClass`.
  `GeneratedBuilderContractTest` of `pm-core`, `pm-workflow` and `pm-runtime` checks every such record: one whose
  constructor refuses the generated placeholders needs its entry in that module's
  `src/test/resources/generated-builder-refusal-exceptions.txt` or `generated-builder-null-placeholders.txt`.
- A schema file is pinned by its SHA-256 in the `ConfigFileKindPinTest` of its module (`pm-core`, `pm-workflow`,
  `pm-runtime`): a change to a schema changes its pin. A shape change under the same version names its ADR there, and
  that ADR names the new digest; a new version adds its line to `src/test/resources/schema-first-digests.txt`, in which
  no line ever changes.
- No method, a private one included, names in its signature a builder type Lombok generates in the same module: Javadoc
  reads that module's sources, where the type does not exist, and the Javadoc check of `verify -Ppre-commit` fails. Pass
  and return the built values. A builder type of another module is read from its compiled classes and passes.
- The audit table of ADR `doc/adr/035-the-generic-catch-sweep-narrows-or-records-every-site.adoc` cites each kept
  generic `catch` by file and line, and `CatchAuditAdrTest` of `pm-runtime` fails when a cited line moves. Add new
  code to a file the table names below its cited lines, or re-derive the rows.
- Logging: `private static final CuiLogger LOGGER = new CuiLogger(X.class);` (cui-java-tools), `%s` placeholders,
  exception first; no slf4j, log4j, `System.out`/`System.err`. INFO/WARN/ERROR messages are `LogRecord` constants in
  the holder of the module that logs them, one holder per module in its own `log` package: `CoreLogMessages`
  (`de.planmarshall.core.log`, prefix `PM_CORE`), `RuntimeLogMessages` (`de.planmarshall.runtime.log`, `PM_RUNTIME`),
  `WorkflowLogMessages` (`de.planmarshall.workflow.log`, `PM_WORKFLOW`), a provider `<X>LogMessages`
  (`de.planmarshall.provider.<x>.log`, `PM_PROVIDER_<X>`), created with its first record. Ranges in every holder:
  INFO 001–099, WARN 100–199, ERROR 200–299; a new record takes the next free identifier of its level. A module logs
  only through its own holder and that of `pm-core`. Each record is documented in `doc/LogMessages.adoc` (of this
  repository).
- JUnit 5 only (`@DisplayName`, `@Nested`, AAA, `@ParameterizedTest` for 3+ variants), on the JVM without Quarkus.
  Forbidden: Mockito, PowerMock, Hamcrest; test doubles are EasyMock, and no new hand-written fake is added. The
  hand-written doubles that remain are the closed list of ADR
  `doc/adr/026-the-kept-hand-written-test-doubles-are-a-closed-list.adoc` plus the frozen debt each module's scan
  baseline names, accepted as it stands and pinned in that module's scan test (the debt may only fall); a new one
  needs that ADR amended. No AAA phase comments.
- Test data come from `cui-test-generator` (`@EnableGeneratorController`, `Generators.*`, `@GeneratorsSource`). A
  literal stays only where it is the contract — a wire format, an error or reason code, a schema or specification
  string, a golden file or a fixture path — and the test says so in its display name or a one-line comment. No
  `Random`, no `UUID.randomUUID()` as test data. The reusable generators of a module live in that module's
  generator artifact (a test JAR deployed with the `SNAPSHOT`); _Generator Artifacts_ above lists which modules may
  consume each one. A test that needs a generator for another module's type takes it from that module's artifact.
- A class with a hand-written `equals`/`hashCode` (not a record or an enum) has a contract test through
  `ShouldHandleObjectContracts` (`cui-test-value-objects`).
- Every assertion carries a message of 20 to 60 characters that says what is checked (`junit-core`). The heading of
  an `assertAll` is exempt: it labels a group whose assertions carry their own messages (ADR `doc/adr/012`).
- Every `LogRecord` a class logs is asserted by its constant with `LogAsserts` (`@EnableTestLogger`); no hand-made
  log handler.
- HTTP tests use `@EnableMockWebServer` with `@MockResponseConfig` or `@ModuleDispatcher` and an injected
  `URIBuilder`; no hand-written `Dispatcher` (ADR `doc/adr/017`).
- OS-specific behaviour (Secret Service, Keychain) is tested with `@EnabledOnOs`.
- `pm-runtime` builds a test JAR with the fixtures the assembly's tests share (`TestBases`, `FakeBus`,
  `FakeSecretService`); it is deployed with the `SNAPSHOT`.

## Publishing Only to the Organisation's Registry

The product is proprietary. Artifacts go to the GitHub Packages registry of the organisation `plan-marshall`
(`https://maven.pkg.github.com/plan-marshall/pm-mcp-core`) and nowhere else, never to Maven Central or another
registry. The modules are deployed as `SNAPSHOT` versions on every merge to `main` and are never released. The
deployment target, its pin and the build check that guards it come from the parent POM; `pm.repository` in the root
POM names this repository. No workflow receives a Sonatype or GPG credential. Never weaken any of this, and never
add a deployment target, without the user's explicit decision.

## Work Packages

The work of this repository is planned as work packages in `doc/plans/`, one file per package, with the index
`doc/plans/README.adoc`. How the work is planned, what a package file holds, when a package is ready, and what happens to
a package when it is done are stated only in
[Project Setup § Planning the Work](../plan-marshall-documentation/doc/developer/project-setup.adoc#_planning_the_work).

## Git Workflow

The way from a branch to `main` is in Project Setup (_From a Branch to `main`_). The hard rules: `main` is protected by
rulesets and merges go through the merge queue, so nothing is pushed to `main`.

Commit trailer: `Co-Authored-By: plan-marshall <noreply@cuioss.de>` ends a commit, and the body of a pull request,
unless the instructions of the session forbid attribution lines (as in a Claude Code session whose operator has
switched attribution off in the settings). Then no commit and no pull request body carries one, also where Project
Setup, a skill or the `commit_trailer` a script returns asks for it. A branch follows one of the two from its first
commit on; commits already pushed are not rewritten for it.

Who merges: the merge of a plan's pull request is part of the process, so the plan lifecycle (`plan-marshall`), the
runbook lane (`runbook-lane`) and a `/land-spec` run (`.claude/skills/land-spec/SKILL.md`, which the user starts with
the spec path to implement one staged orchestrator spec) merge their own pull request through the merge queue when the
process reaches that step (checks green, review gate met) and do not ask the operator for another permission; the
operator's decision to start the plan is the permission. Any other work, an ad-hoc change outside a plan, lane or
`/land-spec` run, never merges without the user's word. No session merges outside the merge queue.

CI: reusable workflows of `cuioss/cuioss-organization`, pinned by full SHA with a version comment; configuration in
`.github/project.yml`.

## Temporary Files

Use `.plan/temp/` for ALL temporary and generated files (covered by `Edit(.plan/**)` permission — avoids permission prompts).

## Tool Usage

- Use proper tools (Edit, Read, Write) instead of shell commands (echo, cat)
- List and search files with Glob and Grep where the session has them. Where it does not, use read-only Bash
  (`find`, `grep`, `ls`).
