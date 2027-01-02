# AGENTS.md

Guidance for coding agents working in this repository.

## Project

`pm-mcp-core` holds the plain-Java engine of plan-marshall-mcp (PM-MCP): the foundation `pm-core`, the workflow
engine `pm-workflow`, the provider modules under `pm-providers`, `pm-runtime` (the daemon's logic that needs no
framework) and `pm-corpus` (the model verification corpus's own items as resources, with no code). The daemon assembly
and all model-facing content live in `plan-marshall/plan-marshall-mcp`, the client contract `pm-api` and the client
binaries in `plan-marshall/pm-mcp-clients`, the public sets of the corpus in `plan-marshall/pm-mcp-verification`.

The only listing of the repositories, the modules, their responsibilities and allowed dependencies is the Module
Structure Specification of the product (`doc/specification/module-structure.adoc` in
`plan-marshall/plan-marshall-documentation`); name modules from there and never copy the listing here.

Read `../plan-marshall-documentation/doc/developer/project-setup.adoc` before starting work. It is the reference for the
repositories and their checkouts, building, work packages, and the way of a change from a branch to `main`; this file
holds only what is specific to this repository.

## Specifications and Documentation

- What this repository implements is specified here, beside the code (ADR `doc/adr/007`): `doc/Specification.adoc`
  with `doc/specification/`, `doc/ImplementationWatch.adoc` with `doc/implementation-watch/`, and
  `doc/Traceability.adoc`. Requirements, use cases, roadmap, shared specifications (`module-structure.adoc`,
  `implementation-watch/cross-cutting.adoc`) and the concept and user documentation live in the documentation
  repository; a plan opens a pull request there only to correct a requirement or to change a document that lives there.
- Every concrete implementation follows the project skill `traced-implementation`, which lives there with
  `doc-review`; the skills of the same names here only point to them.
- Links are relative, also into the documentation repository (sibling paths).
- Beside the code: `{module}/README.adoc` (purpose, packages, build and test commands),
  `{module}/doc/developer/{package}.adoc` (developer documentation of one package),
  `{module}/doc/adr/{package}/NNN-{slug}.adoc` (one ADR per design decision of the package) and `doc/adr/` (decisions
  of the whole repository; template `doc/adr/template.adoc`, index `doc/adr/README.adoc`). A plan writes the developer
  documentation of the packages it changes and one ADR per design decision it takes, in its own pull request.

## Build

Build and test through Maven and JUnit with the wrapper `./mvnw`; never run `javac` directly or write ad-hoc verifier
classes.

- Compile: `./mvnw compile`; full verify: `./mvnw verify`
- Quality gate: `./mvnw verify -Ppre-commit` (rewrites files: licence headers, OpenRewrite recipes, import order;
  review every resulting diff and commit it, then run the full verify again)
- Coverage: `./mvnw verify -Pcoverage` (minimum 80% instruction and branch coverage per module)
- Tests of one module: `./mvnw test -pl <path> -am`
- Integration tests, which only `pm-core` and `pm-runtime` have: `./mvnw verify -Pintegration-tests -pl pm-core -am`,
  and the same with `-pl pm-runtime -am`
- This repository builds no binary. Native-image metadata travels with its module
  (`META-INF/native-image/de.planmarshall/<name>/`); the native build of `pm-mcpd` in plan-marshall-mcp verifies it.
- The compiler runs with `failOnWarning`: fix deprecations and warnings, don't suppress them.
- The registry token is the server `plan-marshall` of `~/.m2/settings.xml`.

### Generator Artifacts

Six modules publish their test scope as a `tests`-classified test JAR, built by `verify` and deployed with the
`SNAPSHOT`. ADR `doc/adr/012-generator-artifacts.adoc` records what each holds and who may consume it. In short:

- Generators live in `de.planmarshall.<module>.testing.generators`, one `TypedGenerator<T>` per type, registered by the
  module's factory (`CoreGenerators`, `WorkflowGenerators`, `RuntimeGenerators`, `HttpGenerators`, `CiGenerators`,
  `GitGenerators`). A test that needs a generator for another module's type takes it from that module's artifact; a new
  generator for a type of this module goes into this module's artifact, not into a test class.
- A consumer declares the artifact as a test-scope dependency of type `test-jar`; its version comes from the root
  POM's `dependencyManagement`, never from a literal. A consumer of `pm-runtime:tests` also declares
  `de.cuioss.test:cui-test-generator` in its own test scope.

## Dependencies and Versions

- Never add a dependency or a plugin without asking the user first. Pre-1.0: no deprecation cycles, no
  backward-compatibility shims.
- The parent `de.planmarshall:pm-mcp-parent` supplies the Java release, the managed third-party versions, the plugin
  management, the quality-gate recipes and the deployment target; a module POM carries no version literal.
- `pm-api` comes from `pm-mcp-clients` as a `SNAPSHOT`, named by the property `version.pm-mcp-clients` in the root
  POM; a change to it is a pull request there, and its merge deploys the `SNAPSHOT` this repository builds against.
- Already decided by the user (ADR `doc/adr/010`): `cui-test-generator`, `cui-test-value-objects` and `easymock`
  (test), `jspecify` (compile), `lombok` (provided and annotation processor; every module except `pm-corpus`
  declares it), and `cui-test-mockwebserver-junit5` (test) in `pm-core`, `pm-runtime` and the HTTP-based provider
  modules.
- `archunit-junit5` (test) is authorised for the architecture guard `OutboundCallsArchTest` of `pm-runtime` (ADR
  `doc/adr/023`). Its use in `pm-core` is a fact of the build, not an authorisation to add it elsewhere.
- `de.cuioss:workflow-core` (compile) and its `tests`-classified test JAR, the conformance kit (test), in `pm-workflow`
  alone: the generic half of the workflow engine, the open-source module `workflow-core` of `cuioss/cui-workflow`
  (decided by the user; ADR `doc/adr/038`). Its version is the property `version.cui-workflow` of the root POM, a
  `SNAPSHOT` until the library has a release, resolved from the Central snapshot repository by the profile
  `cuioss-snapshots` of `.mvn/settings.xml`.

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
  analysis adapter (`pm-provider-sonar`) on the shared HTTP base alone among the provider modules.
- `pm-runtime` depends on `pm-core` and `pm-api` alone among the modules of the product, and it is the only module
  that depends on `commonmark` and LSP4J.
- `pm-corpus` holds resources and no code and depends on `pm-core` in test scope only. No module here depends on the
  corpus import of `pm-mcp-verification`.
- No class of `pm-runtime` or `pm-core` opens a connection (a client socket, an HTTP client, a URL connection) except
  the classes the exemption map of the guard names with their reasons, and only the destination classes of the closed
  list use `cui-http`'s client; `OutboundCallsArchTest` proves both
  (`pm-runtime/doc/developer/runtime-guard.adoc`).
- The coordinates of the product come from the organisation registry: `.mvn/settings.xml` lists it before Maven
  Central, and the group id filter of `.mvn/rrf` (switched on in `.mvn/maven.config`) lets it be asked for
  `de.planmarshall` only.
- No module carries model-facing content: nothing below `workflows/`, `roles/`, `bundles/` or `skills/` in a JAR. The
  modules read such content by its classpath location; test fixtures are written for the test, never copied from the
  content of the product.

## Code Standards

- Java 25, Lombok (`@UtilityClass`, `@Value`, `@Builder`), prefer records, `var` for obvious types, final fields,
  package-private over public where possible. No Quarkus, no CDI: a class that needs a framework type belongs in
  `pm-mcp-server`.
- Every package has a `package-info.java` with Javadoc; every public type is documented. The `package-info.java` of
  every production package carries `@NullMarked` (JSpecify).
- Absence is returned as `Optional<T>`, never as `null` and never as a `@Nullable` return. `Optional` is a return type
  only: a parameter, field or record component that may be absent is `@Nullable`.
- A record of four or more components carries `@Builder`; a smaller one keeps its canonical constructor. A class that
  holds only static methods is a `@UtilityClass`. `GeneratedBuilderContractTest` (in `pm-core`, `pm-workflow` and
  `pm-runtime`) checks every such record: one whose constructor refuses the generated placeholders needs its entry in
  that module's `src/test/resources/generated-builder-refusal-exceptions.txt` or
  `generated-builder-null-placeholders.txt`.
- A schema file is pinned by its SHA-256 in the `ConfigFileKindPinTest` of its module (`pm-core`, `pm-workflow`,
  `pm-runtime`): a change to a schema changes its pin. A shape change under the same version names its ADR there, and
  that ADR names the new digest; a new version adds its line to `src/test/resources/schema-first-digests.txt`, in which
  no line ever changes.
- No method, a private one included, names in its signature a builder type Lombok generates in the same module: Javadoc
  reads that module's sources, where the type does not exist, and the Javadoc check of `verify -Ppre-commit` fails. Pass
  and return the built values. A builder type of another module passes.
- ADR `doc/adr/035` cites each kept generic `catch` by file and line, and `CatchAuditAdrTest` of `pm-runtime` fails
  when a cited line moves. Add new code to a file the table names below its cited lines, or re-derive the rows.

### Logging

- `private static final CuiLogger LOGGER = new CuiLogger(X.class);` (cui-java-tools), `%s` placeholders, exception
  first; no slf4j, log4j, `System.out`/`System.err`.
- INFO/WARN/ERROR messages are `LogRecord` constants in the holder of the module that logs them, one holder per module
  in its own `log` package (`CoreLogMessages` `PM_CORE`, `RuntimeLogMessages` `PM_RUNTIME`, `WorkflowLogMessages`
  `PM_WORKFLOW`, a provider's `<X>LogMessages` `PM_PROVIDER_<X>`, created with its first record). A module logs only
  through its own holder and that of `pm-core`.
- Ranges in every holder: INFO 001–099, WARN 100–199, ERROR 200–299; a new record takes the next free identifier of
  its level. `doc/LogMessages.adoc` lists the records; the tables below `doc/log-messages/` are generated (ADR
  `doc/adr/019`).

### Testing

- JUnit 5 only (`@DisplayName`, `@Nested`, AAA without phase comments, `@ParameterizedTest` for 3+ variants), on the
  JVM without Quarkus. Forbidden: Mockito, PowerMock, Hamcrest.
- Test doubles are EasyMock, and no new hand-written fake is added. The remaining hand-written doubles are the closed
  list of ADR `doc/adr/026` plus the frozen debt each module's scan baseline names, pinned in its scan test (the debt
  may only fall); a new one needs that ADR amended.
- Test data come from `cui-test-generator` (`@EnableGeneratorController`, `Generators.*`, `@GeneratorsSource`). A
  literal stays only where it is the contract (a wire format, an error or reason code, a schema or specification
  string, a golden file, a fixture path), and the test says so in its display name or a one-line comment. No `Random`,
  no `UUID.randomUUID()` as test data.
- A class with a hand-written `equals`/`hashCode` (not a record or an enum) has a contract test through
  `ShouldHandleObjectContracts`.
- Every assertion carries a message of 20 to 60 characters that says what is checked; the heading of an `assertAll` is
  exempt (ADR `doc/adr/012`).
- Every `LogRecord` a class logs is asserted by its constant with `LogAsserts` (`@EnableTestLogger`); no hand-made log
  handler.
- HTTP tests use `@EnableMockWebServer` with `@MockResponseConfig` or `@ModuleDispatcher` and an injected `URIBuilder`;
  no hand-written `Dispatcher` (ADR `doc/adr/017`).
- OS-specific behaviour (Secret Service, Keychain) is tested with `@EnabledOnOs`.
- No test opens `doc/Specification.adoc`, `doc/ImplementationWatch.adoc`, a file below `doc/specification`, `doc/plans`
  or `doc/implementation-watch`, nor `doc/Traceability.adoc`: a list or a value from the specification is a literal in the test, with a comment that names
  its section, and each module's `DocumentReadScanTest` fails for a literal that names one of them as a file to open
  (a scan of text, which finds no path put together otherwise; ADR `doc/adr/016`).

## Publishing Only to the Organisation's Registry

The product is proprietary. Artifacts go to the GitHub Packages registry of the organisation `plan-marshall`
(`https://maven.pkg.github.com/plan-marshall/pm-mcp-core`) and nowhere else, never to Maven Central or another
registry. The modules are deployed as `SNAPSHOT` versions on every merge to `main` and are never released. The
deployment target, its pin and the build check that guards it come from the parent POM; `pm.repository` in the root
POM names this repository. No workflow receives a Sonatype or GPG credential. Never weaken any of this, and never add a
deployment target, without the user's explicit decision.

## Work Packages

Work is planned as work packages in `doc/plans/` (index `doc/plans/README.adoc`); Project Setup (_Planning the Work_)
alone says how.

## Git Workflow

Project Setup (_From a Branch to `main`_) holds the way from a branch to `main`. The hard rules:

- `main` is protected by rulesets and merges go through the merge queue; nothing is pushed to `main`, and no session
  merges outside the queue.
- Who merges: the plan lifecycle (`plan-marshall`), the runbook lane (`runbook-lane`) and a `/land-spec` run
  (`.claude/skills/land-spec/SKILL.md`, which the user starts with the spec path to implement one staged orchestrator
  spec) merge their own pull request through the merge queue when the process reaches that step (checks green, review
  gate met) and do not ask for another permission; the user's decision to start the plan is the permission. Any other
  work, an ad-hoc change outside a plan, lane or `/land-spec` run, never merges without the user's word.
- Commit trailer: `Co-Authored-By: plan-marshall <noreply@cuioss.de>` ends a commit and the body of a pull request,
  unless the instructions of the session forbid attribution lines. Then no commit and no pull request body carries
  one, also where Project Setup, a skill or the `commit_trailer` a script returns asks for it. A branch follows one of
  the two from its first commit on; commits already pushed are not rewritten for it.

CI: reusable workflows of `cuioss/cuioss-organization`, pinned by full SHA with a version comment (`.github/project.yml`).

## Temporary Files

Use `.plan/temp/` for all temporary and generated files.
