# PLAN-V2-79: The Axis C resolvers: build-system, cross-reference, LSP and project-script

epic: pm-mcp-core-m2-m4-v2
workstream: WS-08
origin: PLAN-131 of the epic pm-mcp-core-m2-m4

> Staged plan spec — one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off.
> Lives at `plans/PLAN-V2-79-architecture-resolvers.md` and is queued as one row file, `queue/PLAN-V2-79.json`,
> in the epic ledger. The orchestrator EMITS the command below; it never launches the plan inline.
> This spec is SELF-SUFFICIENT together with the standing rules its First Instruction names:
> the emitted command is a one-line pointer and carries no brief, so every per-plan carry is
> authored here and the epic-wide rules are in `standing-rules.md`, read first.
> See `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and
> hand-off contract.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-m2-m4-v2/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`; from another repository: `/home/oliver/git/pm-mcp-core/.plan/orchestrator/pm-mcp-core-m2-m4-v2/standing-rules.md`). They bind this plan exactly as if they were written below, and a rule that is not named here does not apply. Say in your first progress note that you read them, with their revision (`r4`), and repeat the revision and the rule ids in your landing message.

Rules that apply to this plan: R01, R02, R03, R04, R05, R06, R07, R08, R09, R10, R11, R12, R13, R17, R18, R19, R20. Package bookkeeping (R01, R05): this plan is 3 of 7 plans of the package `domain-extensions-and-architecture` (`doc/plans/domain-extensions-and-architecture.adoc`). It deletes from the package file the bullets of _What_ and the _Done When_ paragraphs it delivers and drops its deliverables from the covered sections of the specification and watch items; the plan that delivers the last bullet removes the package's row from `doc/plans/README.adoc` and deletes the package file. The plans of the package edit different sections of the same documents; whichever merges second merges the base branch (the lane's step 7) before the merge gate. Scope note: the package file's _What_ does not list the concrete resolvers as a bullet, but the specification's sealed Axis C interface permits eight (the Python import resolver was removed, see the Re-scope of 2026-12-10), the Done-When says every edge carries the ID of the resolver that found it, and PM-WATCH-EXT-3 and -4 are guards of the `markdown` resolver; this plan covers them and says so: if the operator reads the package otherwise, the plan is cut or dropped.

Plan parameters (the values the rules ask for):

- R06 — developer documentation: `pm-core/doc/developer/core-architecture.adoc` (created by PLAN-V2-30 (`architecture-merges`), extended); ADR directory: `pm-core/doc/adr/core-architecture/` (the next free number); layout: workstream WS-10.
- R12 — log message holder: none expected (`CoreLogMessages`, prefix `PM_CORE`; next free: INFO 2, WARN 103, ERROR 201).

## Objective

Third part of the work package `domain-extensions-and-architecture`: the eight permitted implementations of Axis C that derive directed module dependency edges — Maven, Gradle, npm, pyproject, Markdown cross-reference, documentation cross-reference, the LSP resolver that reports `NOT_RUN` with its reason until Milestone 13, and the project-script resolver that runs the enrolled `edge_resolver` scripts of the project as `project_script` jobs.

## Deliverables

1. **The build-system resolvers** `maven`, `gradle`, `npm`, `pyproject`: `maven` and `gradle` take their inter-module edges from their build system's discovery job output, never from a parse of the build files; `npm` and `pyproject` join the dependencies the descriptors declare (`01-four-axis-architecture.adoc:82`, Module Discovery); resolver IDs as in `plan-marshall` (`derivation_resolver_id()` of `build-maven`, `build-npm`, `build-pyproject`). A module dependency the build files do not declare is no edge. Ported tests, expected values committed as plain files.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The `markdown` and `documentation` cross-reference resolvers:** edges from the cross-references of documents and plugin bundles; the `markdown` resolver resolves both the exact GitHub slug (strip `[^\w\s-]`, space to `-`, hyphens never collapsed, so a spaced em dash becomes `--`) and the collapsed form (PM-WATCH-EXT-3), and a dropped cross-reference note carries the source file, the locator and the target (PM-WATCH-EXT-4).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **The `lsp` and `project-script` resolvers:** `LspSymbolEdgeResolver` answers `NOT_RUN` with an explicit reason until the language-server milestone, never an empty list; `ProjectScriptEdgeResolver` runs every enrolled project script of `worker_kind: edge_resolver` as a confined `project_script` job through `JobStarter` (`core.spi`) and unions their edges, `NOT_RUN`/`ABSENT` where the project has none. Tests with a fake `JobStarter`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **Documentation:** extend `core-architecture.adoc`, the ADRs, delete the covered parts of `02-merge-algorithms.adoc` and PM-WATCH-EXT-3, -4; name the resolver registration in the assembly as owed to `plan-marshall-mcp`.
   - Skills: pm-documents:ref-asciidoc, pm-documents:ref-documentation
   - Persona: documenter

**Done when:** Each resolver derives the expected edges for its fixture and stamps its ID; an edge found by two resolvers carries both IDs through `DerivationMerge`; the `markdown` resolver resolves both slug forms and its drop notes carry file, locator and target; the `lsp` resolver reports `NOT_RUN` with its reason; the `project-script` resolver runs the enrolled scripts through the job seam and reports `NOT_RUN`/`ABSENT` for a project without one; no resolver joins Python imports, and a module dependency the build files do not declare is no edge (a fixture tree with an import and a string literal that looks like one yields no edge from either). **Sonar:** the SonarCloud search of the pull request (`pullRequest=<N>&resolved=false`) lists no open issue other than one dismissed with its reason, and its quality gate is green, before the pull request is reported ready. **Build:** `verify -Ppre-commit` (its rewrites reviewed and committed), then `verify` of every module the plan changes (`pm-core`; where a full run does not finish inside the host's bound, the targeted `-Dtest` runs of the changed classes and the per-module run, each reported in the pull request body), `verify -Pcoverage` and the integration tests of every changed module with tests (`verify -Pintegration-tests -pl <module> -am`, only on `pm-core` and `pm-runtime`; here: `pm-core`) are green. **Links:** run the links check (R17) from the main checkout against the documentation checkout at its `origin/main` (`git -C ../plan-marshall-documentation fetch origin main`, then `trace.py` over a checkout of that revision, or fast-forward the sibling first): a `BROKEN LINKS` count that names an item deleted in the sibling is the sibling's own links, not a defect of this change.

**Trace starting set** (the requirements, use cases and roadmap live in `../plan-marshall-documentation`; the specifications and watch documents of the engine in this repository, `doc/specification/` and `doc/implementation-watch/`):

- Requirements: PM-EXT-2
- Specification: `doc/specification/domain-extensions/01-four-axis-architecture.adoc` § Sealed Java Interfaces (Axis C), Project-script resolver; `doc/specification/domain-extensions/02-merge-algorithms.adoc`; `doc/specification/domain-extensions/05-recipes-and-extension-points.adoc` § Out-of-Process Project Script Jobs
- Watch: `doc/implementation-watch/domain-extensions.adoc` PM-WATCH-EXT-3, PM-WATCH-EXT-4

## Standing Constraints

Plan-specific constraints (the epic-wide rules are in `standing-rules.md`, named in the First Instruction above):

- **Fixtures, not the sibling checkout.** Where a component is ported from `plan-marshall`, the expected values are derived from the original at a pinned commit, committed as plain files and the commit recorded; no test runs Python or reads the sibling checkout.

## Claim Labels

- OBSERVED: the package file and its index row (`open`, depends on nothing) — `doc/plans/domain-extensions-and-architecture.adoc` (What: seven bullets, Done When: six paragraphs) and `doc/plans/README.adoc` at `origin/main` `a8da4104`; the package is cut into seven plans because the seven bullets hold about thirty testable parts
  - verdict: contradicted | checked_at: 3fbf23897d911a246e14984cdf1ed0ee9f4f497d | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: yes | evidence: doc/plans/domain-extensions-and-architecture.adoc has == Tasks :11 (seven), == Trace :25, == Done When :33 (two bullets); no What section or six paragraphs; README.adoc:240-244 open, depends on nothing.
- OBSERVED: the packages `core.domain`, `core.architecture` and `core.discovery` of `pm-core` hold only their `package-info.java` (15 lines each, Javadoc naming the specification part) at `a8da4104` — every class named in the plans of this package is new
  - verdict: contradicted | checked_at: 3fbf23897d911a246e14984cdf1ed0ee9f4f497d | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: yes | evidence: core.architecture also holds EnrichmentOffer.java (9695e3f4, PLAN-V2-17 #496) with package-info.java of 18/20/18 lines; core.domain and core.discovery hold only package-info.
- OBSERVED: `doc/implementation-watch/domain-extensions.adoc` lines 46-64: PM-WATCH-EXT-3 (both slug forms) and PM-WATCH-EXT-4 (dropped references carry identity) name the `markdown` resolver of Axis C; `01-four-axis-architecture.adoc` lines 127-131 permit the nine classes
  - verdict: contradicted | checked_at: 3fbf23897d911a246e14984cdf1ed0ee9f4f497d | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: yes | evidence: Watch EXT-3 :45 and EXT-4 :56 still name the markdown resolver, but EdgeDerivationAxis permits (01-four-axis-architecture.adoc:133-137) only eight classes, PythonImportEdgeResolver removed (50773c49 #607).
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/spi/JobStarter.java` exists as the seam that starts a job from a primitive
  - verdict: corroborated | checked_at: 3fbf23897d911a246e14984cdf1ed0ee9f4f497d | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: n/a | evidence: pm-core/src/main/java/de/planmarshall/core/spi/JobStarter.java exists at origin/main (git ls-tree).
- HYPOTHESIS: the resolvers read `DiscoveredModuleFacts` (declared dependencies) and the file tree, and need no process, except the project-script resolver; the edge rules of each (coordinates matched to reactor modules) are those of the originals in `plan-marshall` (`derivation_resolver_id` modules of `build-maven`, `build-npm`, `build-pyproject`, `pm-dev-python`, `pm-plugin-development`, `pm-documents`) — read at the pinned commit before the outline (verify-at-outline)
  - verdict: contradicted | checked_at: 297944ef4520f75e94d89cb3bcab1ea0583d57a4 | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: yes | evidence: 01-four-axis-architecture.adoc:45-51,82: eight resolvers, no Python import join; maven/gradle take edges from the discovery job output, npm/pyproject join descriptor-declared dependencies; PLAN-V2-14 carries no dependency coordinates after its re-scope; operator dropped the import scan and the coordinates 2026-12-10
- HYPOTHESIS: this plan's inclusion in the package is a reading of the specification, not of the package file — see the scope note of the First Instruction; the operator can drop it without affecting the other plans
  - verdict: unverifiable | checked_at: 3fbf23897d911a246e14984cdf1ed0ee9f4f497d | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: n/a | evidence: A scope reading of the specification versus the package file; an operator choice, not settleable by reading.
- Verify-first clause: before editing, confirm that PLAN-V2-30 (`architecture-merges`) and PLAN-V2-14 (`module-discovery`) are merged, list the open pull requests touching `core/architecture/`, and read the originals at the head of the sibling checkout; a refutation loops back to re-scope.
  - verdict: unverifiable | checked_at: 3fbf23897d911a246e14984cdf1ed0ee9f4f497d | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: n/a | evidence: Procedural: merge state of PLAN-V2-30 and PLAN-V2-14 and open pull requests are not settleable by reading the tree.

## Expected Surface

- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/architecture/` (or `core/domain/`, as the permits clause fixes) new classes: `MavenEdgeResolver`, `GradleEdgeResolver`, `NpmEdgeResolver`, `PyprojectEdgeResolver`, `MarkdownCrossRefResolver`, `DocumentationCrossRefResolver`, `LspSymbolEdgeResolver`, `ProjectScriptEdgeResolver`
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/architecture/` new test classes and fixtures under `pm-core/src/test/resources/ported/architecture/` (new)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/domain/EdgeDerivationAxis.java` (created by PLAN-V2-30 (`architecture-merges`)) — the `permits` clause is completed here
- OBSERVED: `doc/plans/domain-extensions-and-architecture.adoc`, `doc/specification/domain-extensions/02-merge-algorithms.adoc`, `doc/implementation-watch/domain-extensions.adoc` (PM-WATCH-EXT-3, -4)

## Dependencies and Sequencing

- Depends on: PLAN-V2-14, PLAN-V2-30, PLAN-V2-83
- Dependency notes (cleanup 2026-12-10, the previous wording of the bullet above, moved because the bullet is machine-read; plans of the earlier epic and packages without a ledger row are named here only): PLAN-V2-83 (`skills-conformance-foundation`: the dependencies and rule R20); and then: PLAN-V2-30 (`architecture-merges`) (the Axis C contract) and PLAN-V2-14 (`module-discovery`) (the descriptors and the discovery output the build-system resolvers read; it carries no Python import scan and no build-file dependency parser).
- Overlaps with: code-disjoint from every plan except the two it follows; none with PLAN-46, PLAN-105, PLAN-V2-39, PLAN-V2-43 or the parked PLAN-V2-78.
- Adjacent to: PLAN-V2-80 (`architecture-queries`) (the graph the resolvers feed); `plan-marshall-mcp` (registration of the resolvers).

## Re-ground record (cleanup 2026-11-17, BINDING over any contradicting older text of this spec)

Written by `pm-mcp-core-m2-m4-v2/cleanup`, measured against `main` at `3d453e6c`. The verdicts are stamped on the claims above (`checked_at: 3d453e6c`). Where this section and an older text of this spec differ, this section is the later reading; the outline re-reads every cited line at `main` before it relies on it. The evidence is the re-ground leaf's one-line reading, not a re-derivation.
- Claim 0 (the package file and its index row (open, depends on nothing) — doc/plans/domain-extensions-and-architecture.adoc (What: seven bullets, Done When:…) is contradicted at HEAD: README.adoc:246 row open, depends on nothing (holds), but domain-extensions-and-architecture.adoc now has 7 Tasks and Done When of Watch plus Tests, not What bullets and six paragraphs (#286)

## Re-ground record (cleanup 2026-11-17, second pass at `d506e818`, BINDING over any contradicting older text of this spec)

Written by the orchestrator from the verdicts of a read-only leaf (its statements are not re-read here; the executing plan re-reads each at its outline). Since the first pass of the day (`3d453e6c`) the docs review #484 changed 128 documentation files (package files now carry Tasks, Trace and Done When instead of What; the index dependency sets changed; schema blocks are included JSON files); code under `pm-*/src` is unchanged. Each contradicted claim below is stamped `rescoped: yes` with this section as its record; where a claim and this section differ, this section is the later reading.

- Claim 0 (contradicted): domain-extensions-and-architecture.adoc has Tasks (seven) and Done When (two bullets), no What section or six paragraphs; README.adoc:253 row is open, nothing Correction: The package file has seven Tasks and a two-bullet Done When (no What section, not six paragraphs); the row is open and depends on nothing.

## Re-scope of 2026-12-10 (the operator's "yes, drop it", BINDING over any contradicting older text of this spec)

Written by the orchestrator in the forty-second pass. The question was whether this plan keeps the Python import scan and the dependency coordinates it listed as the input of PLAN-V2-14, which the specification does not have. Answer: **drop them.**

- **Deliverable 2 (the `python` import resolver) is removed.** The specification permits eight resolvers and says "no resolver joins Python imports (`pm-dev-python`'s import join has no counterpart), so a module dependency the build files do not declare is no edge" (`doc/specification/domain-extensions/01-four-axis-architecture.adoc:45-51, 82`); `PythonImportEdgeResolver` was removed from the permits clause in `50773c49` (#607). The plan has four deliverables now (the old 3 to 5 renumbered 2 to 4), so it also sits under the cap of five.
- **The input of the build-system resolvers is restated from the specification (`:82`):** `maven` and `gradle` take their edges from the build system's discovery job output and never from a parse of the build files; `npm` and `pyproject` join the dependencies the descriptors declare. The "dependency coordinates of `DiscoveredModuleFacts`" and "the declared-dependency join" of all four, which the old Deliverable 1 and the dependency note named as PLAN-V2-14's output, are dropped: PLAN-V2-14 was re-scoped the same day to descriptors without profiles, plugins or dependencies and to no build-file dependency parser (its Re-Scope of 2026-12-10).
- **To settle at the outline, with a stop if it fails:** where the declared dependencies of an `npm` or `pyproject` descriptor and the `maven`/`gradle` discovery job output come from once PLAN-V2-14 carries neither. If no discovery step of the specification (`03-module-discovery.adoc`) yields them, Deliverable 1 stops and reports to the operator which resolver has no input, rather than adding a parser the specification does not name.
- Skills and Persona lines were added to each deliverable; the Python import claims of the older sections are void.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-m2-m4-v2/plans/PLAN-V2-79-architecture-resolvers.md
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

- Claim 0: package file has == Tasks (seven, :15-21), == Trace (:25), == Done When (:33, two bullets); no What section; README.adoc:240-244 open, waits on nothing. Claim 1: core.architecture holds EnrichmentOffer.java (PLAN-V2-17 #496) besides package-info.java; package-info.java are 18/20/18 lines; core.domain and core.discovery still only package-info. Claim 2: the watch items are EXT-3 (domain-extensions.adoc:45) and EXT-4 (:56); the sealed EdgeDerivationAxis permits EIGHT resolver classes at 01-four-axis-architecture.adoc:133-137 (no PythonImportEdgeResolver, removed by #607), not nine at :127-131.
