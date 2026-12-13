# PLAN-AR-12: Module discovery confined, its module set decided, and its snapshot written as the derived fact

epic: pm-mcp-core-architecture
workstream: WS-02-build-map-and-domain-verbs
lane: runbook
package: domain-extensions-and-architecture (§ Server-Owned Module Discovery, the residue of PLAN-V2-14; task 3, the discovery jobs, is PLAN-AR-13)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-AR-12-module-discovery-hardening-and-fact.md` and is queued as one row file in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-architecture/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R01, R02, R05, R06, R07, R08, R10, R11, R13, R19, R20, R24. R12 only if a deliverable needs a log record (none expected).

Plan parameters:

- R06 developer documentation: `pm-core/doc/developer/core-discovery.adoc` (exists since #849); ADR directory `pm-core/doc/adr/core-discovery/` (004 is the last at staging; next free number at outline time, R11).
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `javadoc`, `junit-core` and `cui-testing`; say in the first progress note which you read.

## Objective

PLAN-V2-14 (#849, `106e1848`) landed the server-owned module discovery: the crawl, the descriptor parsers, the documentation and plugin scans and the snapshot. Its landing analysis (2026-12-11, `.plan/archived-orchestrators/pm-mcp-core-m2-m4-v2/landings/PLAN-V2-14.md`) found two layer-3 majors, one layer-2 major and one layer-1 major. This plan closes them: every read of the crawl is confined and tested with links; the set of modules is decided by a stated rule, not by every descriptor at any depth; and the snapshot becomes the derived fact `module_discovery` through `DerivedFactStore`, which nothing writes today.

## Provenance

- Landing analysis of PLAN-V2-14, layer 3: `MarshallPluginScan.scan` reads `marketplace/.claude-plugin/marketplace.json` unconfined (`MarshallPluginScan.java:127-134,331-337`): deliverable 1.
- Same, layer 2: no symlink, `ConfinedFiles`, 1 MiB or `MAX_FILES` test exists: deliverable 1.
- Same, layer 3: the module set is every descriptor at any depth minus eight directory names (`ModuleDiscovery.java:95-96,271-287`): 21 phantom modules from the tracked `src/guard-controls/**/pom.xml` in this repository; a `.venv` is crawled; a module in `build/`, `out/` or `target/` is skipped silently: deliverable 2.
- Same, layer 1: no class writes `module_discovery`; no mapping from the snapshot to `fact-module-discovery.schema.json` (`module_id`, `build_systems`, `facts`, `parent`); the coordinates and parent are parsed and dropped (`ModuleDiscovery.java:167-219`): deliverable 3. PLAN-AR-08's decision of 2026-12-11 named this residue.
- Minors of that landing (absolute paths in diagnostics, module-id stability, hash coverage, `DocumentationScan` memory) stay in the landing record; deliverable 3 decides the hash coverage only as far as the fact's `input_digest` needs it.

## Deliverables

Three deliverables, one commit per concern, in this order. Each re-reads its points at the head of `main` first and says in the progress note what it found.

1. **Every read of the crawl confined, and the confinement tested (tests first, R10).** `MarshallPluginScan` reads `marketplace.json` through `ConfinedFiles` with the descriptor size bound, never a bare `Files.readAllBytes` after a link-following `isRegularFile`; `ConfinedFiles` has only `canonicalUnder` at `5e1cef34` (`ConfinedFiles.java:36-57`), so it gains the size-bounded confined read that every read of the package uses, `plugin.json` included (confined at `MarshallPluginScan.java:206` but read unbounded at `:210`); a parse error of a refused file carries no content of the file into a diagnostic. Tests with links: a symlinked `marketplace.json`, a symlinked descriptor, a symlinked document and a symlinked plugin directory pointing outside the root are each refused with a diagnostic and nothing read; the 1 MiB descriptor bound, `MAX_FILES` and the skipped directories are each tested.
   - Done when: each link case is refused and its test fails when `ConfinedFiles` is bypassed; the size bound, `MAX_FILES` and the skip list each have a test that fails when the bound is removed; no read of the package bypasses `ConfinedFiles` (a reading of every `Files.read*` call names its guard in the progress note).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The module set decided by a stated rule (specification first).** Read `doc/specification/domain-extensions/03-module-discovery.adoc:56-62` (the module list from `<modules>`/workspaces against "any directory on disk", § Third-Party Trees with `pyvenv.cfg`) and state one rule in the specification. Settled (grilling 2026-12-11, operator, Q3), reactor plus independent roots: a descriptor is a module when a reactor names it (the Maven `<modules>`, the Gradle `settings.gradle(.kts)` `include` list, npm `workspaces` and pyproject members, from the root down; Gradle added, grilling pass 6, 2026-12-11) or when no ancestor directory up to the root holds a descriptor of the same build system (so a `package.json` frontend inside a Maven repository is a module, and `src/guard-controls/*/pom.xml` below the root `pom.xml` is not); a descriptor the rule excludes is a diagnostic. A directory holding `pyvenv.cfg`, a `node_modules` tree or a vendored tree is third-party and not crawled. A module below `build/`, `out/` or `target/` is a module only when a reactor names it; otherwise it is reported as a diagnostic, never skipped silently. Implement the rule; a descriptor the rule excludes is reported as a diagnostic, never silently.
   - Done when: crawling a fixture shaped like this repository (a reactor with `src/guard-controls/*/pom.xml` fixtures) yields the reactor's modules and no fixture module; a `.venv` with `pyvenv.cfg` is not crawled; a reactor module in `build/` is found, an unnamed descriptor in `build/` is a diagnostic; a `package.json` with no `package.json` ancestor inside a Maven reactor is a module; each case fails on the any-depth crawl at `106e1848`; the specification states the rule once.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
3. **The snapshot written as the derived fact `module_discovery` (tests first, R10).** Verify first ADR `core-discovery/004` ("the snapshot returns the schema members and the store writes it") against `fact-module-discovery.schema.json` and `DerivedFactStore`. Widen `DiscoveredModuleFacts` (`core.domain`) with `coordinates` (per build system: Maven `groupId:artifactId`, Gradle the project path, npm the package `name`, pyproject the `project.name`, so that PLAN-AR-06 can join a declared dependency to a module; grilling pass 6, 2026-12-11), `parent` and `componentRefs`, filled by `ModuleDiscovery` from what the parsers and the plugin and documentation scans already read and today drop (`ModuleDiscovery.java:167-179,258-264`); the resolvers of PLAN-AR-06 read them from there (grilling 2026-12-11, operator, Q2; ADR `core-discovery/004` bounds the snapshot's members, not this record's). Build the mapping from `ModuleDiscoverySnapshot` to the fact's value (`module_id`, `build_systems`, `facts`, `parent`; the coordinates, the parent and the component references are carried, not dropped), register the value schema of the kind `module_discovery` in `DerivedFactKinds` (without it a write fails with no registered value schema), and one write path in `pm-core` that stores it through `DerivedFactStore.refresh` under its lock with `input_digest` the descriptor tree hash. Settled (grilling 2026-12-11, operator, Q4): the digest stays the descriptor tree hash (cheap, so the skip check needs no crawl); the fact's value carries a per-module descriptor hash, which PLAN-AR-08's drift report certifies against; the ADR states that the facts beyond descriptor bytes (test directory, file sets, plugin lists) are not covered by the digest and are never certified unchanged.
   - Done when: a crawl of a fixture project written through the path reads back from `derived-facts.json` and validates against `fact-module-discovery.schema.json`; the parent and coordinates of a Maven child module are in the fact; a second write with an unchanged hash is a no-op or a refresh as the store's rules state (test); each module of the fact carries its descriptor hash; the ADR records the hash-coverage decision; the call of this path from the setup unit (`setup.discover-modules`) is recorded as owed outside (plan-marshall-mcp), not built.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer

## Standing Constraints

- Out of scope: the Maven and Gradle discovery jobs (package task 3, PM-WATCH-EXT-6 remainder: PLAN-AR-13, which extends this plan's write path and `ModuleDiscoveryFact`); the architecture queries (PLAN-AR-08); the resolvers (PLAN-AR-06); the minors kept in the landing record of PLAN-V2-14.
- Owed outside (R24): the call of the discovery and its fact write from `setup.discover-modules` (plan-marshall-mcp); the concept and user documentation of module discovery (documentation repository).
- ADR rule (R11): next free number of `core-discovery` at outline time, renumbered against `origin/main` before finalize.
- No dependency or plugin is added; `pom.xml` is not edited; format version 1 stays (R13); no new hand-written test double.
- Build: `verify -Ppre-commit` (rewrites reviewed and committed), targeted `-Dtest` and per-module `pm-core` runs, `verify -Pcoverage`, `verify -Pintegration-tests -pl pm-core -am` green.
- Sonar: where `runbook_lane resolve` reports `sonar: configured`, the open-finding read at the head is `0`, or each remaining finding's key is selected for dismissal by the operator and transmitted with `sonar_rest transition`; `unknown` for a failed read, never `0`.
- Staged 2026-12-11 by the orchestrator on the operator's order "Distribute the open tasks / findings to the corresponding orchestrators" (the PLAN-V2-14 landing analysis).

## Claim Labels

- OBSERVED: `MarshallPluginScan.java:127-134` tests `Files.isRegularFile(marketplaceJson)` and reads it with `bytes()` = `Files.readAllBytes` (`:331-337`), outside `ConfinedFiles` (re-read 2026-12-11 at `502e754f`).
- OBSERVED: `ModuleDiscovery.java:95-96` skips `.git`, `.gradle`, `.idea`, `.plan`, `build`, `node_modules`, `out`, `target`; `descriptorFiles` (`:268-288`) collects every descriptor file at any depth.
- OBSERVED: outside `core.discovery` and its tests no class calls `ModuleDiscovery` or `ModuleDiscoverySnapshot`; the only main-code hits of `MODULE_DISCOVERY` are `DerivedFactKind.java:55` and `ProjectEnrolment.java:359` (the leaf's grep, 2026-12-11).
- OBSERVED (re-grounding 2026-12-11): `git ls-files` lists 21 `pom.xml` below `src/guard-controls`, each crawled as a module; the root reactor names only `pm-core`, `pm-workflow`, `pm-providers` and `pm-runtime` (`pom.xml:30-33`).
- OBSERVED: `DerivedFactStore.refresh` exists (`DerivedFactStore.java:164`) and skips the derivation for an unchanged digest of a current fact (`:305-317`); nothing calls it in main code. The value schema of a kind is registered in `DerivedFactKinds` (`:29`, `:82`).
- OBSERVED: `DiscoveredModuleFacts(moduleId, path, packaging, declaredDependencies, buildSystems, testDirectoryPresent, files)` (`DiscoveredModuleFacts.java:41-43`) is read by `DomainCatalog`, `DeclarativeDomainAxisA`, `WhenPredicate` and `SkillLoadingAxis` and their tests; the widening keeps their reads.

## Expected Surface

- `pm-core/src/main/java/de/planmarshall/core/discovery/MarshallPluginScan.java`
- `pm-core/src/main/java/de/planmarshall/core/discovery/ConfinedFiles.java`
- `pm-core/src/main/java/de/planmarshall/core/discovery/ModuleDiscovery.java`
- `pm-core/src/main/java/de/planmarshall/core/discovery/ModuleDiscoverySnapshot.java`
- `pm-core/src/main/java/de/planmarshall/core/discovery/ModuleDiscoveryFact.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/store/DerivedFactStore.java` (read; edited only if the write path needs it)
- `pm-core/src/main/java/de/planmarshall/core/store/DerivedFactKinds.java`
- `pm-core/src/main/java/de/planmarshall/core/domain/DiscoveredModuleFacts.java`
- `pm-core/src/test/java/de/planmarshall/core/domain/DiscoveredModuleFactsTest.java`
- `pm-core/src/test/java/de/planmarshall/core/discovery/MarshallPluginScanTest.java`
- `pm-core/src/test/java/de/planmarshall/core/discovery/ModuleDiscoveryTest.java`
- `pm-core/src/test/java/de/planmarshall/core/discovery/ModuleDiscoverySnapshotTest.java`
- `pm-core/src/test/java/de/planmarshall/core/discovery/ModuleDiscoveryFactTest.java` (new)
- `pm-core/doc/developer/core-discovery.adoc`
- `pm-core/doc/adr/core-discovery/004-the-snapshot-returns-the-schema-members-and-the-store-writes-it.adoc`
- `pm-core/doc/adr/core-discovery/NNN-the-module-set-rule-and-the-digest-coverage.adoc` (new; number at outline, R11)
- `pm-core/doc/developer/core-domain.adoc` [append: the widened `DiscoveredModuleFacts`]
- `doc/specification/domain-extensions/03-module-discovery.adoc`

## Dependencies and Sequencing

- Depends on: none
- PLAN-AR-13 (the discovery jobs, on this plan's write path), PLAN-AR-06 (the coordinates, the parent and the component references) and PLAN-AR-08 (the fact and its per-module descriptor hash) depend on this plan (grilling 2026-12-11). PLAN-AR-01 reads `DiscoveredModuleFacts` as it stands and is file-disjoint.
- Overlaps with PLAN-AR-02 in `03-module-discovery.adoc` (different sections).

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-architecture/plans/PLAN-AR-12-module-discovery-hardening-and-fact.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
