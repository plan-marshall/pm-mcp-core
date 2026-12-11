# PLAN-AR-13: The discovery jobs of Maven and Gradle: their templates, their cache key, the parse of their output and its write into the module discovery fact

epic: pm-mcp-core-architecture
workstream: WS-01-architecture-graph-and-queries
lane: runbook
package: domain-extensions-and-architecture (task 3)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-AR-13-discovery-jobs-of-maven-and-gradle.md` and is queued as one row file in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-architecture/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R01, R02, R05, R06, R07, R08, R10, R11, R13, R19, R20, R24. R12 only if a deliverable needs a log record (none expected).

Plan parameters:

- R06 developer documentation: `pm-core/doc/developer/core-discovery.adoc` (exists since #849) and `pm-core/doc/developer/core-domain.adoc` (the value type); ADR directory `pm-core/doc/adr/core-discovery/` (next free number at outline time, R11; PLAN-AR-02, PLAN-AR-08 and PLAN-AR-12 take numbers there as well, so never assume one).
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `javadoc`, `junit-core` and `cui-testing`; say in the first progress note which you read.

## Objective

Build the in-repository share of task 3 of the package `domain-extensions-and-architecture`, the discovery jobs of Maven and Gradle: the compiled default job templates and their resolution against the enrolment's override, the cache key that decides whether a job's recorded output is reused or the job runs again, the parse of each job's text output into one structured value, and the write of that value into the derived fact `module_discovery` as its `job_facts`, including the record of a job that could not run. The `maven` and `gradle` resolvers of PLAN-AR-06 read that structured value and never parse text. Starting and confining the job is the job runtime's and the assembly's work, not this plan's.

## Provenance

- Package task 3 of `domain-extensions-and-architecture` (`doc/plans/domain-extensions-and-architecture.adoc`), owned by no plan until the grilling pass 6 of 2026-12-11 (operator: "A", a plan of its own).
- regr-E carry, the maven/gradle discovery-job output that no plan owned: its parse moves here from PLAN-AR-06 deliverable 1, so the text is parsed once, beside the descriptor parsers of `core.discovery`.
- The remainder of PM-WATCH-EXT-6 (the discovery-job caching and the `whole tree` widening that PLAN-V2-14 did not implement, `doc/implementation-watch/domain-extensions.adoc:106-122`): deliverables 1 and 3, as far as this repository can test them.

## Deliverables

Three deliverables, one commit per concern, in this order. Each re-reads its points at the head of `main` first and says in the progress note what it found.

1. **The compiled default templates, their resolution and the job's cache key (tests first, R10).** (a) The compiled defaults of the specification table (`03-module-discovery.adoc:27,32`): Maven `help:all-profiles dependency:tree -DoutputType=text`, Gradle `properties dependencies tasks --console=plain`, each keyed by build system and template name; the resolution reads `ProjectEnrolment.build().discoveryTemplates()` (`ProjectEnrolment.java:479-494`, "an absent entry means the compiled default") and answers the enrolled argument vector or the compiled one, never an empty vector. (b) The cache key of `03-module-discovery.adoc:59` as a pure value over its four inputs: the hash of the build system's own descriptor set (Maven: every `pom.xml`, `.mvn/maven.config`, `.mvn/jvm.config`; Gradle: `settings.gradle(.kts)`, every `build.gradle(.kts)`, `gradle.properties`, `gradle/libs.versions.toml` and the version catalogs the settings name, the build files under `buildSrc/`), the digest of the resolved template, the digest of the captured build environment and the digest of the build tool's user settings file; the decision `reuse` when the recorded entry carries the same key and `run` otherwise. The file bytes and the two environment digests arrive as input values (no file read of the user's home here); the descriptor set is selected from the crawl's confined file listing (PLAN-AR-12's `ConfinedFiles`).
   - Done when: an absent override answers the compiled default and an enrolled one the enrolled vector (matched control); a change of each of the four key inputs alone gives `run` and an unchanged key gives `reuse`; a file outside the build system's descriptor set (a `README.md`, a `package.json`) leaves the key unchanged; each fails at `5e1cef34` (no template or key class) with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The parse of the two job outputs into `DiscoveryJobOutput` (tests first, R10).** `DiscoveryJobOutput` in `core.domain` (so the resolvers of `core.domain` read it without importing `core.discovery`): the closed `outcome` (`ran`, `failed_to_start`, `timeout`, `refused`), and for `ran` the module's active and optional profiles (Maven), applied plugins, source sets (Gradle: `main`, `test`, `integrationTest` and others named), inter-module dependencies as coordinates and external dependencies as coordinates with their scope or configuration. The Maven parser reads the `help:all-profiles` and `dependency:tree -DoutputType=text` sections per reactor module; the Gradle parser the `properties`, `dependencies` and `tasks` sections per project. A section the parser cannot read is a diagnostic of that module and never an empty dependency list posing as a parsed one. The shape is stated once in the specification (§ Server-Owned Module Discovery) and the ADR; `fact-module-discovery.schema.json` keeps `value` an untyped object (R13, no schema change).
   - Done when: a recorded Maven output of a three-module reactor yields each module's inter-module and external dependencies and its profiles; a recorded Gradle output of a two-project build yields the inter-project dependencies and the source sets; a truncated output is a diagnostic, not an empty list; the fixtures are plain files of real tool output with the tool version and the recording command named in `PROVENANCE.txt`, never output of a run in the test. Each fails at `5e1cef34` with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **The write into `module_discovery`, the record of a job that could not run, and the documentation (tests first, R10).** A pure merge of one job result into the fact's value (`job_facts[<template name>] = {job_id, value}` of the module, the value carrying the cache key of deliverable 1 and the `outcome` of deliverable 2) and one write path through `DerivedFactStore.refresh` under its lock, on PLAN-AR-12's write path and `ModuleDiscoveryFact` mapping; a job that could not run (no enrolled wrapper, refused, failed to start, timed out) is recorded with its `outcome` and no dependencies, so that PLAN-AR-06's resolver reports `NOT_RUN` with the matching `NonRunReason` and PLAN-AR-02's widening flag is derived from it, never an empty edge set; a module the descriptor crawl no longer finds drops its `job_facts` on the next write. Documentation inside this deliverable (R06, R05): the section of `core-discovery.adoc` on the discovery jobs, the `core-domain.adoc` entry of `DiscoveryJobOutput`, one ADR (the value shape, the outcome record and the cache key), the condense of `03-module-discovery.adoc` § Server-Owned Module Discovery to what the code does not state, the amendment of PM-WATCH-EXT-6 to its remainder (the job start under the job runtime stays owed), the package task 3 marked built in this repository with its owed part named, and the Traceability rows of PM-EXT-3.
   - Done when: a recorded `ran` result written through the path reads back from `derived-facts.json` and validates against `fact-module-discovery.schema.json`; a `timeout` result reads back with its outcome and no dependencies; a second write of the same key is a no-op; the job facts of a vanished module are gone after the next write; each fails at `5e1cef34` with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

## Standing Constraints

- Out of scope: the start, confinement and egress of the discovery job (the job runtime and the assembly: an enrolled job of the job runtime with a `build` job's confinement, `03-module-discovery.adoc:59`); the resolvers (PLAN-AR-06); the descriptor crawl, the module-set rule and the fact's first write (PLAN-AR-12); `derive-verification` and its widening (PLAN-AR-02, which takes the flag as an input); npm and pyproject, which have no discovery job.
- Owed outside (R24): to `plan-marshall/plan-marshall-mcp`: the registration of the two discovery jobs, their lazy start when the key says `run`, the capture of the build environment digest and of the user settings digest, and the call of this plan's write path with the job's recorded output; the test that a discovery job never starts outside the job runtime (PM-WATCH-EXT-6) belongs there.
- Decided at staging (grilling pass 6, 2026-12-11, over 70 %): the outcome of a job that could not run lives in the `value` object of its `job_facts` entry, so no schema changes; the value type lives in `core.domain` because its readers do.
- ADR rule (R11): next free number of `core-discovery` at outline time, renumbered against `origin/main` before finalize; never assume a number.
- No dependency or plugin is added; `pom.xml` is not edited; format version 1 stays (R13); no new hand-written test double; no test runs Maven or Gradle.
- Build: `verify -Ppre-commit` (rewrites reviewed and committed), targeted `-Dtest` and per-module `pm-core` runs, `verify -Pcoverage`, `verify -Pintegration-tests -pl pm-core -am` green.
- Sonar: where `runbook_lane resolve` reports `sonar: configured`, the open-finding read at the head is `0`, or each remaining finding's key is selected for dismissal by the operator and transmitted with `sonar_rest transition`; `unknown` for a failed read, never `0`.

## Claim Labels

- OBSERVED: the enrolment carries the override map `discoveryTemplates` (`Map<BuildSystem, SortedMap<String, Argv>>`, `pm-core/src/main/java/de/planmarshall/core/store/ProjectEnrolment.java:479-494`, "An absent entry means the compiled default"), written by `EnrolmentCodec` (`:118,166,498`) and checked by `EnrolmentPolicy` of `pm-runtime` (`:118`); no compiled default template exists in `pm-*/src/main` at `5e1cef34` (no `dependency:tree` or `all-profiles` string).
- OBSERVED: `fact-module-discovery.schema.json:27-36` stores `job_facts` per module keyed by template name, each `{job_id, value}` with `value` an untyped object and `job_id` of the pattern `^[bcgp]-[0-9a-f]{16}$`; no main code reads or writes `job_facts`.
- OBSERVED: the cache key and its four inputs, and the `unknown` edges of a job that cannot run, are `doc/specification/domain-extensions/03-module-discovery.adoc:59`; PM-WATCH-EXT-6 names the caching and the widening as not implemented by PLAN-V2-14 (`doc/implementation-watch/domain-extensions.adoc:113-122`).
- HYPOTHESIS: the `job_id` of a job that never started (no enrolled wrapper) has no value of the pattern — verify-first at the job record's id allocation; if no id exists, the outcome is recorded under a reserved entry the ADR names, without a schema change.

## Expected Surface

- `pm-core/src/main/java/de/planmarshall/core/discovery/DiscoveryTemplates.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/discovery/DiscoveryJobKey.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/discovery/MavenDiscoveryOutputParser.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/discovery/GradleDiscoveryOutputParser.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/discovery/DiscoveryJobFacts.java` (new; the merge into the fact's value, name fixed at the outline)
- `pm-core/src/main/java/de/planmarshall/core/discovery/ModuleDiscoveryFact.java` (PLAN-AR-12's mapping, extended by the job facts)
- `pm-core/src/main/java/de/planmarshall/core/domain/DiscoveryJobOutput.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/discovery/DiscoveryTemplatesTest.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/discovery/DiscoveryJobKeyTest.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/discovery/MavenDiscoveryOutputParserTest.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/discovery/GradleDiscoveryOutputParserTest.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/discovery/DiscoveryJobFactsTest.java` (new)
- `pm-core/src/test/resources/discovery-jobs/PROVENANCE.txt` (new)
- `pm-core/src/test/resources/discovery-jobs/maven-reactor-output.txt` (new)
- `pm-core/src/test/resources/discovery-jobs/gradle-build-output.txt` (new)
- `pm-core/doc/developer/core-discovery.adoc` [append]
- `pm-core/doc/developer/core-domain.adoc` [append]
- `pm-core/doc/adr/core-discovery/NNN-the-discovery-job-output-is-parsed-once-and-recorded-with-its-outcome.adoc` (new; number at outline, R11)
- `doc/specification/domain-extensions/03-module-discovery.adoc`
- `doc/implementation-watch/domain-extensions.adoc`
- `doc/plans/domain-extensions-and-architecture.adoc`
- `doc/Traceability.adoc` [append]

Not surface (R19): `pm-core/src/main/java/de/planmarshall/core/store/ProjectEnrolment.java`, `EnrolmentCodec.java` and `fact-module-discovery.schema.json` (read only), `pm-core/src/main/java/de/planmarshall/core/store/DerivedFactStore.java` (called, not changed), the resolvers of PLAN-AR-06, `pm-runtime/`, `doc/plans/README.adoc`, `pom.xml`.

## Dependencies and Sequencing

- Depends on: PLAN-AR-12
- Dependency note (grilling pass 6, 2026-12-11): PLAN-AR-12 builds the fact's write path and `ModuleDiscoveryFact`, which deliverable 3 extends, and the confined file listing deliverable 1 selects from.
- Waits outside this epic: none. The job start is owed to the assembly (R24); the landing does not wait on it.
- Sibling plans: PLAN-AR-06 (its `maven` and `gradle` resolvers read `DiscoveryJobOutput`) and PLAN-AR-08 (the closer of the package) depend on this plan. PLAN-AR-02, PLAN-AR-08 and PLAN-AR-12 add to `core.discovery`, `core-discovery.adoc` and its ADR directory; the plan that merges later merges the base first and renumbers (R11).

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-architecture/plans/PLAN-AR-13-discovery-jobs-of-maven-and-gradle.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
