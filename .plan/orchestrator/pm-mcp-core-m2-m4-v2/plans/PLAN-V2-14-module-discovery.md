# PLAN-V2-14: Server-owned module discovery: the live crawl, the descriptor parsers and the build-file dependency parsers

epic: pm-mcp-core-m2-m4-v2
workstream: WS-08
origin: PLAN-142 of the epic pm-mcp-core-m2-m4

> Staged plan spec — one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off.
> Lives at `plans/PLAN-V2-14-module-discovery.md` and is queued as one row file, `queue/PLAN-V2-14.json`,
> in the epic ledger. The orchestrator EMITS the command below; it never launches the plan inline.
> This spec is SELF-SUFFICIENT together with the standing rules its First Instruction names:
> the emitted command is a one-line pointer and carries no brief, so every per-plan carry is
> authored here and the epic-wide rules are in `standing-rules.md`, read first.
> See `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and
> hand-off contract.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-m2-m4-v2/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`; from another repository: `/home/oliver/git/pm-mcp-core/.plan/orchestrator/pm-mcp-core-m2-m4-v2/standing-rules.md`). They bind this plan exactly as if they were written below, and a rule that is not named here does not apply. Say in your first progress note that you read them, with their revision (`r4`), and repeat the revision and the rule ids in your landing message.

Rules that apply to this plan: R01, R02, R03, R04, R05, R06, R07, R08, R09, R10, R11, R12, R13, R17, R18, R19, R20. Package bookkeeping (R01, R05): this plan is 4 of 7 plans of the package `domain-extensions-and-architecture` (`doc/plans/domain-extensions-and-architecture.adoc`). It deletes from the package file the bullets of _What_ and the _Done When_ paragraphs it delivers and drops its deliverables from the covered sections of the specification and watch items; the plan that delivers the last bullet removes the package's row from `doc/plans/README.adoc` and deletes the package file. The plans of the package edit different sections of the same documents; whichever merges second merges the base branch (the lane's step 7) before the merge gate. R09 applies: a crawl of a project reads the project's files and adopts the confinement check itself.

Plan parameters (the values the rules ask for):

- R06 — developer documentation: `pm-core/doc/developer/core-discovery.adoc` (new); ADR directory: `pm-core/doc/adr/core-discovery/` (new directory, from `001`); layout: workstream WS-10.
- R12 — log message holder: none expected (`CoreLogMessages`, prefix `PM_CORE`; next free: INFO 2, WARN 103, ERROR 201).

## Objective

Fourth part of the work package `domain-extensions-and-architecture`: the discovery of the modules of a project per build system (Maven, Gradle, npm, pyproject, documentation, marshall-plugin) in package `core.discovery` as a live crawl of the worktree, with per-descriptor failure isolation, the descriptor tree hash that keys the cached snapshot, and each build domain's build-file dependency parser that the change map and the pre-merge Dependency Delta Check read. The enrolled discovery jobs (`help:all-profiles dependency:tree`, `gradle properties dependencies tasks`) run lazily as jobs of the runtime and are not part of the crawl.

## Deliverables

1. **The crawl and its invariants:** `ModuleDiscovery` over a project root (confined through `PathConfinement`, R09) producing `DiscoveredModuleFacts`; the live worktree decides, uncommitted descriptors included, and a module directory on disk but absent from a snapshot is still discovered; a malformed descriptor (root or workspace member) is reported for its module with the parse diagnostic and does not abort the remaining modules; the descriptor tree hash covers the live descriptor content, not `HEAD`; the in-process crawl starts no child process (the single exception, `git rev-parse --git-common-dir`, is the caller's seam, not a process of the crawl).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The Maven, Gradle and npm descriptor parsers:** `pom.xml` (StAX, DTD and external entities off: coordinates, packaging, parent/reactor hierarchy, test directory presence, Java package roots), `settings.gradle(.kts)`/`build.gradle(.kts)` (subproject paths, a line-oriented reader of the subset; plugins, source sets, profiles and dependencies of a Maven or Gradle descriptor are NOT parsed, `03-module-discovery.adoc:56`), `package.json` with `workspaces` globs (Jackson streaming: workspace packages, scripts, dependencies, `tsconfig.json` presence).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **pyproject:** `pyproject.toml` (project metadata, `[project.dependencies]`, `[tool.pytest]`, `[tool.mypy]`, `[tool.ruff]`, top-level package directories and test roots) read by a compiled TOML subset reader in `pm-core` (decided in the specification: no TOML library, no new dependency; `pm-core/pom.xml` has none). **The Python import scan is NOT built:** the specification says Python imports are no edges (`03-module-discovery.adoc:56`) and has no import-scan text; adding one is a specification change first, put to the operator.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **The documentation and marshall-plugin scans:** the `documentation` module (a `doc/` or `docs/` directory holding `.adoc` or `.md` at any depth, or a root `README.adoc`; one module with its documentation root and its outbound `component_refs`) and the `marshall-plugin` modules (one per bundle of `marketplace/.claude-plugin/marketplace.json`, active only when the marketplace is named `plan-marshall`: skills, agents and commands as packages with their frontmatter descriptions, and `component_refs` to other bundles).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
5. **Documentation:** `core-discovery.adoc` (new), the ADRs, deletion of the implemented parts of `doc/specification/domain-extensions/03-module-discovery.adoc` § Server-Owned Module Discovery and PM-WATCH-EXT-6, -7 where covered. The persisted `module_discovery` derived fact is shaped by `fact-module-discovery.schema.json` (required: `descriptor_tree_hash`, `modules`, `diagnostics`) and the store exists (`DerivedFactStore.java:32`, `DerivedFactKind.MODULE_DISCOVERY`): this plan returns the snapshot as a value in that shape; writing it through the store is the caller's.
   - Skills: pm-documents:ref-asciidoc, pm-documents:ref-documentation
   - Persona: documenter

**Done when:** The discovery of a fixture repository of each build system yields its modules, kinds and packaging; a malformed descriptor is reported for its module and the rest are discovered; an uncommitted descriptor is discovered; the descriptor tree hash changes with the live content; the crawl starts no process; a path outside the project root is refused as the confinement check says. **Sonar:** the SonarCloud search of the pull request (`pullRequest=<N>&resolved=false`) lists no open issue other than one dismissed with its reason, and its quality gate is green, before the pull request is reported ready. **Build:** `verify -Ppre-commit` (its rewrites reviewed and committed), then `verify` of every module the plan changes (`pm-core`; where a full run does not finish inside the host's bound, the targeted `-Dtest` runs of the changed classes and the per-module run, each reported in the pull request body), `verify -Pcoverage` and the integration tests of every changed module with tests (`verify -Pintegration-tests -pl <module> -am`, only on `pm-core` and `pm-runtime`; here: `pm-core`) are green. **Links:** run the links check (R17) from the main checkout against the documentation checkout at its `origin/main` (`git -C ../plan-marshall-documentation fetch origin main`, then `trace.py` over a checkout of that revision, or fast-forward the sibling first): a `BROKEN LINKS` count that names an item deleted in the sibling is the sibling's own links, not a defect of this change.

**Trace starting set** (the requirements, use cases and roadmap live in `../plan-marshall-documentation`; the specifications and watch documents of the engine in this repository, `doc/specification/` and `doc/implementation-watch/`):

- Requirements: PM-EXT-3
- Specification: `doc/specification/domain-extensions/03-module-discovery.adoc` § Server-Owned Module Discovery & Enrolled Discovery Jobs; `doc/specification/store-schemas/09-derived-facts-and-build-timings.adoc` (derived fact `module_discovery`)
- Watch: `doc/implementation-watch/domain-extensions.adoc` PM-WATCH-EXT-6, -7

## Standing Constraints

Plan-specific constraints (the epic-wide rules are in `standing-rules.md`, named in the First Instruction above):

- **Operator questions** (R07): the owner of `derived-facts.json`. **TOML decided 2026-10-29 (operator walk, decision 11B of 18): a strict subset reader in `pm-core`, no library, no new dependency.** It reads tables, strings, numbers, booleans, arrays and inline tables; for any construct it does not support it reports "unsupported TOML construct" for that module and reads nothing from the file (it never guesses); the supported subset and the refusals are written into the developer guide and an ADR. Deliverable 3 and the `pyproject.toml` dependency parser of deliverable 5 use it.
- **Fixtures, not product content.** Where a component is ported from `plan-marshall`, the expected values are derived from the original at a pinned commit, committed as plain files and the commit recorded; no test runs Python or reads the sibling checkout.
- R09: a refused path is a `ConfinementOutcome` value; no checked exception is added.

## Claim Labels

- OBSERVED: the package file and its index row (`open`, waits on nothing) — `doc/plans/domain-extensions-and-architecture.adoc` (What: seven bullets, Done When: six paragraphs) and `doc/plans/README.adoc` at `origin/main` `a8da4104`; the package is cut into seven plans because the seven bullets hold about thirty testable parts
  - verdict: contradicted | checked_at: 2ee7d70ce8ef9d792bac1af7f2136b8fdb1fa598 | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: yes | evidence: doc/plans/domain-extensions-and-architecture.adoc has seven numbered Tasks (:11-21), Trace :25, two-bullet Done When :33; index row README.adoc:234-238 open, waits on nothing, Milestone 6. Correction: no What bullets.
- OBSERVED: the packages `core.domain`, `core.architecture` and `core.discovery` of `pm-core` hold only their `package-info.java` (15 lines each, Javadoc naming the specification part) at `a8da4104` — every class named in the plans of this package is new
  - verdict: contradicted | checked_at: 2ee7d70ce8ef9d792bac1af7f2136b8fdb1fa598 | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: yes | evidence: core/discovery/ holds only package-info.java (:1-18); core/domain/ holds 29 classes (DiscoveredModuleFacts, DomainDescriptor, DescriptorReader) and core/architecture/ EnrichmentOffer. Correction: only core.discovery is empty.
- OBSERVED: `doc/specification/domain-extensions/03-module-discovery.adoc` lines 16-62: the table of six build systems with their compiled-in descriptor parsers and enrolled discovery job templates, and the bullets (Python Import Scan, Live Crawl, In-Process Crawl vs. Lazy Discovery Jobs, Per-Descriptor Failure Isolation, Build-File Dependency Parser)
  - verdict: contradicted | checked_at: 2ee7d70ce8ef9d792bac1af7f2136b8fdb1fa598 | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: yes | evidence: 03-module-discovery.adoc six-system table :21-54, Live Crawl :58, In-Process :59, Failure Isolation :60 hold; no Python Import Scan bullet and no Build-File Dependency Parser bullet; :56 says Python imports are no edges and Maven/Gradle plugins, profiles, source sets and dependencies are never parsed from build files. Correction: D2 profiles/plugins/dependencies, D3 import scan and D5 have no specification.
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/ProjectEnrolment.java` line 219 has the host tool kind `ASCIIDOCTOR("asciidoctor")` and line 489 `templates(discoveryTemplates, "discovery_templates")`: the enrolment already carries `build.discovery_templates`
  - verdict: corroborated | checked_at: 2ee7d70ce8ef9d792bac1af7f2136b8fdb1fa598 | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: n/a | evidence: ProjectEnrolment.java:222 ASCIIDOCTOR; :494 templates(discoveryTemplates, "discovery_templates").
- OBSERVED: `grep -rn 'derived-facts\|DerivedFacts' pm-*/src/main` finds only `LockKey.java` (the lock name); no class reads or writes `derived-facts.json`, and no work package of the index names it
  - verdict: contradicted | checked_at: 2ee7d70ce8ef9d792bac1af7f2136b8fdb1fa598 | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: yes | evidence: DerivedFactStore.java:32 reads and writes derived-facts.json; DerivedFactKind.java:55 MODULE_DISCOVERY; fact-module-discovery.schema.json:6 requires descriptor_tree_hash, modules, diagnostics. Correction: the store exists; D6 open gap is false.
- OBSERVED: `PathConfinement`, `WorkspaceRoots`, `ConfinementOutcome` in `pm-core/src/main/java/de/planmarshall/core/store/` are the confinement check of R09
  - verdict: corroborated | checked_at: 2ee7d70ce8ef9d792bac1af7f2136b8fdb1fa598 | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: n/a | evidence: core/store/PathConfinement.java:84 confine(WorkspaceRoots, String) returns ConfinementOutcome.
- OBSERVED: `doc/plans/README.adoc`: `change-map` (blocked, no spec) waits on this package for "the module discovery and the build-file dependency parser", and `finalize-pipeline-and-merge` for the same through `domain-extensions-and-architecture`
  - verdict: contradicted | checked_at: 2ee7d70ce8ef9d792bac1af7f2136b8fdb1fa598 | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: yes | evidence: README.adoc:228-232 change-map row names only the module discovery; no build-file dependency parser in doc/; 05-finalize-review-metrics-descriptor.adoc:321 takes third-party coordinates from the sanity-check dependencies step. Correction: no index text asks this package for a dependency parser.
- HYPOTHESIS: no TOML library is on the classpath of `pm-core` (`pm-core/pom.xml` declares `lombok`, `pm-api`, `cui-java-tools`, `jackson-core` and test dependencies) — confirm with the dependency tree; adding one needs the operator
  - verdict: corroborated | checked_at: 2ee7d70ce8ef9d792bac1af7f2136b8fdb1fa598 | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: n/a | evidence: pm-core/pom.xml: jackson-core :46, snakeyaml :54, no toml artifact; the TOML subset reader is decided in the specification.
- Verify-first clause: before editing, confirm that PLAN-V2-09 (`domain-axes-and-descriptors`) is merged (`DiscoveredModuleFacts`), list the open pull requests touching `core/discovery/` (the parked PLAN-V2-78 `change-map` declares the directory), and re-read the originals (`discover_modules` modules of `pm-documents`, `plugin_discover.py` of `pm-plugin-development`) at the sibling checkout; a refutation loops back to re-scope.
  - verdict: unverifiable | checked_at: 2ee7d70ce8ef9d792bac1af7f2136b8fdb1fa598 | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: n/a | evidence: procedural clause (open pull requests, sibling checkout); PLAN-V2-09 is merged (d55ce439).

## Expected Surface

- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/discovery/package-info.java` — existing, extended
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/discovery/TomlSubsetReader.java` — new: the strict TOML subset reader of the decision of 2026-10-29 (verify-at-outline the final name)
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/discovery/TomlSubsetReaderTest.java` — new: supported constructs and the refusal of every unsupported one
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/discovery/` new classes: `ModuleDiscovery`, the parsers (`PomDescriptorParser`, `GradleDescriptorParser`, `PackageJsonParser`, `PyprojectParser`, `PythonImportScan`, `DocumentationScan`, `MarshallPluginScan`) and the build-file dependency parsers with their coordinate and diagnostic types (exact names at the outline)
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/discovery/` new test classes and fixture trees under `pm-core/src/test/resources/discovery/` (new)
- OBSERVED: `doc/plans/domain-extensions-and-architecture.adoc`, `doc/specification/domain-extensions/03-module-discovery.adoc` (the discovery section), `doc/implementation-watch/domain-extensions.adoc` (PM-WATCH-EXT-6, -7)
- HYPOTHESIS: `pm-core/doc/developer/core-discovery.adoc` and `pm-core/doc/adr/core-discovery/` — new

## Dependencies and Sequencing

- Depends on: PLAN-V2-05, PLAN-V2-09, PLAN-V2-83
- Dependency notes (cleanup 2026-12-10, the previous wording of the bullet above, moved because the bullet is machine-read; plans of the earlier epic and packages without a ledger row are named here only): PLAN-V2-83 (`skills-conformance-foundation`: the dependencies and rule R20); and then: PLAN-V2-09 (`domain-axes-and-descriptors`) (`DiscoveredModuleFacts`).; PLAN-V2-05 (`derived-facts-store-operations`) (the Derived Facts Store: records, kind registry, derivation and staleness rules; operator decision 12 of 18)
- Overlaps with: PLAN-V2-78 `change-map` (parked) declares the directory `pm-core/src/main/java/de/planmarshall/core/discovery/`: 1 shared entry; it waits on this package by the index, so it follows. None with PLAN-46, PLAN-105, PLAN-V2-39, PLAN-V2-43 (PLAN-V2-17/PLAN-46/PLAN-V2-74 declare `core/config/`, not `core/discovery/`). Documents: `03-module-discovery.adoc` is shared with PLAN-V2-35 (`build-map-and-derive-verification`) and PLAN-V2-80 (`architecture-queries`), in different sections.
- Adjacent to: PLAN-V2-79 (`architecture-resolvers`) (uses the import scan and the coordinates); `project-onboarding-unit` PLAN-V2-17 (`setup.discover-modules`).

## Re-ground record (cleanup 2026-11-17, BINDING over any contradicting older text of this spec)

Written by `pm-mcp-core-m2-m4-v2/cleanup`, measured against `main` at `3d453e6c`. The verdicts are stamped on the claims above (`checked_at: 3d453e6c`). Where this section and an older text of this spec differ, this section is the later reading; the outline re-reads every cited line at `main` before it relies on it. The evidence is the re-ground leaf's one-line reading, not a re-derivation.
- Claim 0 (the package file and its index row (open, waits on nothing) — doc/plans/domain-extensions-and-architecture.adoc (What: seven bullets, Done When:…) is contradicted at HEAD: README.adoc:246-250 row open waits on nothing holds; package file now 7 Tasks and Done When of 2 bullets (Watch, Tests), not What/six paragraphs (#286)
- Claim 4 (grep -rn 'derived-facts\|DerivedFacts' pm-*/src/main finds only LockKey.java (the lock name); no class reads or writes derived-facts.json, and n…) is contradicted at HEAD: DerivedFactStore.java:32,73 is now the reader and writer of derived-facts.json, plus DerivedFacts, DerivedFactsCodec, DerivedFactKinds in core.store

## Re-ground record (cleanup 2026-11-17, second pass at `d506e818`, BINDING over any contradicting older text of this spec)

Written by the orchestrator from the verdicts of a read-only leaf (its statements are not re-read here; the executing plan re-reads each at its outline). Since the first pass of the day (`3d453e6c`) the docs review #484 changed 128 documentation files (package files now carry Tasks, Trace and Done When instead of What; the index dependency sets changed; schema blocks are included JSON files); code under `pm-*/src` is unchanged. Each contradicted claim below is stamped `rescoped: yes` with this section as its record; where a claim and this section differ, this section is the later reading.

- Claim 0 (contradicted): domain-extensions-and-architecture.adoc now has Tasks (7 numbered), Trace, Done When (Watch, Tests), no What/Done When paragraphs; README row open, nothing, Milestone 6 Correction: The package file holds seven numbered Tasks, a Trace and a Done When of two bullets; its index row is open, waits on nothing, serves Milestone 6.
- Claim 4 (contradicted): DerivedFactStore, DerivedFacts and DerivedFactsCodec read and write derived-facts.json in core.store (+ DerivedFactKind(s), schema, tests); LockKey is no longer the only hit Correction: DerivedFactStore/DerivedFactsCodec in core.store already read and write derived-facts.json; the claim of 'only LockKey' no longer holds.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-m2-m4-v2/plans/PLAN-V2-14-module-discovery.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.

## Re-Ground Record of 2026-11-30 (cleanup, fifty-fifth run, at `3fbf2389`, BINDING over any contradicting older text of this spec)

Read by a read-only leaf (R21) from the head; each contradicted claim above is absorbed here (`rescoped: yes`); the claim bullets are not rewritten. Where a claim above and this record disagree, the record is what is true at the head.

- Claim 0: package file doc/plans/domain-extensions-and-architecture.adoc holds == Tasks (7 numbered :15-21), == Trace :25, == Done When :33 (2 bullets: Watch, Tests); README.adoc:240-244 row open, nothing, Milestone 6. Claim 1: core.domain and core.discovery still hold only package-info.java; core.architecture also holds EnrichmentOffer.java and its test (#496), unrelated to discovery. Claim 2: the specification no longer has bullets Python Import Scan and Build-File Dependency Parser (removed by #607); 03-module-discovery.adoc:55-62 has Resolved Dependencies for the Sanity Check (build tool listing, never parsed from a build file): a lane must NOT plan PythonImportScan or build-file dependency parsers without a specification. Claim 4: DerivedFactStore/DerivedFacts/DerivedFactsCodec exist in core.store. Claim 6: README.adoc:237 names only 'the module discovery'.

## Re-Scope of 2026-12-10 (cleanup, forty-first pass, operator "1, 2 yes", at `2ee7d70c`, BINDING over any contradicting older text of this spec)

The spec held six deliverables, one over the cap of five, and three of them asked for what the specification does not say. Re-scoped in place (premise refuted, apply-policy), without a cut:

- Deliverable 5 (the build-file dependency parsers and the "Dependency Delta Check") is DROPPED, and the Python import scan of Deliverable 3 with it: `doc/specification/domain-extensions/03-module-discovery.adoc:56` says Python imports are no edges and that Maven and Gradle plugins, profiles, source sets and dependencies are never parsed from build files, and no document under `doc/` names a dependency parser or a Dependency Delta Check. A rule found while planning goes into the specification first: if the operator wants an import scan or build-file coordinates, the specification gains the text and a plan is staged for it. PLAN-V2-79 (`architecture-resolvers`, parked) lists "the import scan and the coordinates" as its input and must be re-read when it is unparked.
- Deliverable 2 no longer parses Maven profiles or Gradle plugins, source sets and dependencies (`03-module-discovery.adoc:28,33,56`).
- The "store is an open gap" statement of the old Deliverable 6 is false: `DerivedFactStore` exists and the fact has its schema.
- The package `domain-extensions-and-architecture` has seven Tasks and a two-bullet Done When (no What bullets); its row is `open`, waits on nothing, Milestone 6. `core.discovery` is `package-info.java` only; `core.domain` (29 classes, PLAN-V2-09, #830) and `core.architecture` are built. Dependencies PLAN-V2-05, 09 and 83 are shipped.
- Five deliverables stand, none built (D1 the crawl, D2 the Maven/Gradle/npm descriptors, D3 pyproject, D4 the documentation and marshall-plugin scans, D5 the documents).
