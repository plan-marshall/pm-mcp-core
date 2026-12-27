# PLAN-AR-34: A domain rule on a file is answered, and the weak tests pin their rule

epic: pm-mcp-core-architecture
workstream: WS-06-recorded-red-leftovers
lane: runbook
runner: land-spec
package: none; this plan touches no package row of `doc/plans/README.adoc`

> Staged plan spec, one shippable unit of work, ready for the `/land-spec` hand-off. Lives at `plans/PLAN-AR-34-domain-file-rules-and-tests-that-pin-their-rule.md` and is queued as one row file in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-architecture/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states (s6), and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run. Re-trigger the required reviewer after the last code commit and read the review gate again after the last push (`runbook_lane review-gate`) before you merge.**

**The failing-at-base evidence is part of every Done-when, and a test that passes at the base is a pin test and is reported as one.** Write the test first and quote its failing assertion message in the pull request.

Rules that apply to this plan: R01, R02, R05, R06, R07, R08, R10, R11, R13, R14, R16, R19, R20, R23, R24.

Plan parameters:

- R06 developer documentation: `pm-core/doc/developer/core-discovery.adoc` and `pm-core/doc/developer/core-domain.adoc`. ADR `core-discovery/014` is amended in place with a dated amendment section; no new ADR is expected.
- R12: no log record is added or changed.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `javadoc`, `junit-core`, `cui-testing` and `ref-asciidoc`; say in the first progress note which you read.
- **Verify first.** Every code claim below was read at `main` `9d2fbb661` (2026-12-26, #1279) and again at `03507fc10` (2026-12-27, #1300), after the landing of PLAN-KIT-12. Re-read each point at the head you start from and say in the progress note what you found; a point that is already fixed there is reported as such and not built again. A line number here may have moved.

## Objective

A domain can say that it applies to modules that hold a certain file (`file_exists`). Such a rule is asked against the stored module record, and the crawl puts only descriptors, source and test directories, plugin names and link targets there. So a rule on a `Dockerfile` never holds, and nothing says so. PLAN-KIT-10 closed the same gap for the kit technologies; this plan closes it for the domains, in the one place that evaluates their rules. It also strengthens the tests which the landings of this epic recorded as too weak: the code is right today, but a change that breaks the rule would pass.

## Provenance

- Deliverable 1: `inbox/archive/pm-mcp-core-kit/pm-mcp-core-kit-001.md`, found by PLAN-KIT-10 (#1264) and recorded in ADR `core-discovery/014` as a gap that stays.
- Deliverables 2 to 4: the section on weak tests of `closing-register.md`; the records are `landings/PLAN-AR-01.md`, `-02`, `-04`, `-05`, `-06`, `-07`, `-10`, `-11`, `-12`, `-13`, `-20`, `-26` and `-27`. The operator asked for this plan on 2026-12-26 ("yes") and accepted the other minors.
- Orchestrator's decisions of 2026-12-26, each above the threshold of 70: the file is looked up when the rule is evaluated, and the stored record does not change (82); the lookup has the same limits as the one of the crawl and is the same code (88); a listing that is not complete makes the answer `indeterminate`, as the neighbouring queries do (74); the read guard looks at compiled calls instead of source text (80).

## Deliverables

Four deliverables, one commit per concern, in this order. Each re-reads its points at the head of `main` first.

1. **A domain rule that asks for a file is answered from the module's directory (tests first, R10).**
   - Done when: (a) `ArchitectureQueries.overview` and `module` see a domain apply whose rule asks for a file the module holds, although the stored `files` do not name it. A test with a `Dockerfile` fails at the base for both, and one shows the promoted skills and activated profiles of such a rule in `module`. (b) The names come from the rules of the catalogue's domains, the parents of an additive domain included, and those names alone are looked up; a catalogue without such a rule causes no lookup. (c) The lookup is the code the crawl uses, moved out of `ModuleDiscovery` to one place both call: the same names are refused (absolute, not in shortest form), and the same files do not count (outside the module or the project, git-ignored, in a third-party tree, no regular file). The rule for test roots, build outputs and fixture directories (ADR `core-discovery/015`, PLAN-KIT-12) holds for the list of the project's files alone; the lookup never asked it, and moving the code does not change that. The tests of the crawl's lookup stay green unchanged, and one test per limit runs through the queries. (d) The ignored paths come from `Inputs.fileInventorySource`. Where a rule asks for a file and that listing is not complete, `overview` and `module` answer `indeterminate` with the reason the neighbouring queries use; without such a rule their answer does not change. (e) The stored record, `descriptor_tree_hash` and the drift report do not change: a test adds a `Dockerfile` and finds the same drift answer. (f) A predicate with several members still needs all of them, and a stored path still meets a rule as before. (g) ADR `core-discovery/014` gets a dated amendment that replaces the consequence "keeps the gap"; both guides and the Javadoc of `DiscoveredModuleFacts.fileExists`, `WhenPredicate` and `DeclarativeDomainAxisA` say where the answer comes from; the four-axis specification says that a file rule is answered from the working tree when it is evaluated. (h) `doc/plans/owed-outside.adoc` gets one row: the renderer in `plan-marshall-mcp` that evaluates `technique_preconditions` uses the same lookup, whose entry point is public for it.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
2. **The tests of the merges, the discovery and the domain overrides pin their rule (test code only).**
   - Done when: (a) `DerivationMergeTest`: a failure text of exactly 200 characters stays whole and one of 201 is cut to exactly 200, the ellipsis included; `\r` and an exception without a message are covered. (b) `PathAttributionMergeTest`: every contender of a collision is told, not the first alone. (c) `BuildMapReaderTest`: refused are a link that leaves the root, an empty and a blank file, a duplicate key, the versions `1.0` and `"1"`, and a glob, role or class that is no string; a file of exactly the bound is read and one byte more is refused. (d) `DiscoveryJobOutputTest`: each of the six fact lists, and `reported`, is refused on its own for a job that did not run. (e) `ModuleDiscoveryTest`: the diagnostic of the hostile module entry is asserted by what it says, not by its path alone. (f) `DeriveVerificationTest`: no value is drawn from a generator before the test's seed is set, so a failure can be repeated from its seed. (g) `DomainOverridesReaderTest`: refused are an unknown profile, a root and a `domains` member that are no object, a missing version, a domain id outside the grammar, an empty and a non-array `file_globs`, and a glob of 257 characters; the parity test compares the schema's `maxLength` with `DomainOverridesReader.MAX_GLOB_LENGTH`. (h) `ConfinedFilesTest`: the read guard examines the compiled calls of the package and also finds `FileChannel.open`, `RandomAccessFile` and a statically imported `Files` method; a planted class for each is reported. ArchUnit is in the module already. (i) `DiscoveryJobFactsTest`: a Maven output is matched by `groupId:artifactId` and a Gradle output by its project path, each with the output of the real parser and with a second module that only a weaker key would match. (j) `DiscoveryJobFactsTest`: what the write path does with a stored value whose job entry is malformed is asserted. If it throws or loses facts of another module, the run reports it in the landing message and pins nothing false.
   - Skills: pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:java-core
   - Persona: module-tester
3. **The tests of the gate, the catalogues, the runtime and the formatter pin their rule (test code only).**
   - Done when: (a) `BaselineVerdictEngineTest`: the mixed case says which failure is the base's and which is the plan's, so swapped lists fail; `FailureFingerprint.of(Diagnostic)` is compared with a pinned digest. (b) `TimingObservationStepTest`: "both seams were asked once" fails when a seam is not asked or is asked twice. (c) `DecoyPlacementTest`: a manifest that records paths in the linked form of the home is recovered, and one that names the linked home itself is not removed. (d) `CatalogueNativeImageTest` of `pm-runtime`: the schema scan is proven with a planted source, because the module holds no schema literal and the test passes over an empty list today; the display name says so. In `pm-core`, a schema literal that names no shipped file is accepted only from a closed list. (e) `DomainDescriptorValidatorTest`: the orphan kit skill is refused with the reason `ORPHAN_KIT_SKILL`, and the display name of `duplicateIdWithDisabledParentIsRefused` says what the test does. (f) `DeclarativeBuildSystemAxisBTest`: the route guard exempts the owning methods and not the two classes; a planted copy beside them is reported. (g) `ArchitectureQueriesGraphTest`: the assertion on the constructed resolvers, which counts the test's own calls, is removed; the count of fetches stays. (h) `AsciidocFormatterTest`: the nested-table control has a line that only the protection of the closing delimiter keeps unchanged; the recorded Asciidoctor output of `asciidoctor-block-cases.tsv` is asserted against the formatter's class, or the column is described as a note in the file's header.
   - Skills: pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:java-core
   - Persona: module-tester
4. **Test data in eight older test classes follow the rule (test code only).**
   - Done when: in `BuildSystemEdgeResolversTest`, `CrossRefResolversTest`, `GradleDiscoveryOutputParserTest`, `SideStateFilterTest`, `ArtifactPatternTableTest`, `FreshnessGateTest`, `AsciidocFormatterTest` and `DomainDescriptorValidatorTest` each arbitrary value (a module id, a coordinate, a file name without meaning) comes from a generator, and each literal that is the contract (a build file's text, a recorded log, a document body, a path pattern, a reason) stays and is named as such once per class or fixture. No assertion becomes weaker, no case is dropped, and no fixture is split for it. A class in which every literal is a contract gets only that sentence.
   - Skills: pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:java-core
   - Persona: module-tester

The plan adds its own entry to `doc/Traceability.adoc` for deliverable 1, in the form of the neighbouring entries.

## Standing Constraints

- **Runner (operator, 2026-12-22): the project skill `land-spec`** (`.claude/skills/land-spec/SKILL.md`), started by the operator on Fable. "The progress note" in this spec means its progress file. One pull request. No deliverable is left out: where a "Done when" cannot be met as written, the run asks the operator before the merge.
- **Deliverables 2 to 4 change no production code.** Their tests pass at the base, so they are pin tests and are reported as such. The evidence is a trial instead: for each point of deliverables 2 and 3 the run breaks the rule once in the working tree, quotes the message of the failing test in the pull request, and takes the change back before the commit. A test that shows a real fault is reported to the operator before anything is repaired.
- Not changed: every format version and schema (R13), `DriftReport`, `TechnologyDetector`, the stored `files`, and the grammar of the rules.
- Not taken here: `PopulationCheckTest`, which PLAN-AR-33 changes; the points of `closing-register.md` that are accepted or open; the registration of the limit files for the native image, which waits for the native build of `plan-marshall-mcp`. Anything the run finds beyond this spec is recorded in its landing message, not built.
- No dependency or plugin is added; no `pom.xml` is edited; no new hand-written test double (R20, ADR `doc/adr/026`); a test that needs a double uses EasyMock.
- Build: `verify -Ppre-commit` (rewrites reviewed and committed; **run it again after the last review commit**), `verify -Pcoverage`, `verify -Pintegration-tests -pl pm-core -am` and `verify -Pintegration-tests -pl pm-runtime -am` green, run as `land-spec` says, the full `verify` at the head included. Where this line and `land-spec` differ on how a build is started, waited for or combined, `land-spec` holds. Every assertion carries a message of 20 to 60 characters.
- Known on `main`, not this plan's: on macOS `UnitPlacementTest` (three tests) and `EpicWorktreeTest.deletedWorktreeRecreated` fail; `land-spec` keeps the list and says how a full build is judged there.
- Review: `land-spec` says when a reviewer is triggered; this plan keeps the stricter form of its First Instruction. Every thread is replied to and resolved before the merge.
- Sonar: the open-finding read at the head is `0` and the quality gate is green before the merge; `unknown` for a failed read, never `0`. Issues are fixed in a pushed commit; the run dismisses none without the operator's word.

## Claim Labels

- OBSERVED: `DeclarativeDomainAxisA.evaluateApplicability` asks `WhenPredicate.matches`, whose `file_exists` reads `DiscoveredModuleFacts.files` alone — read at the three files.
  - verdict: corroborated | checked_at: 03507fc10 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: code unchanged since 9d2fbb661: evaluateApplicability calls rule.when().matches; WhenPredicate.fileHolds calls DiscoveredModuleFacts.fileExists, which is files.contains
- OBSERVED: `ArchitectureQueries` is the only production caller of `DomainCatalog.applies` and `resolveProfile` in this repository, and its `Inputs` hold the project root and the listing with the ignored paths — read at `ArchitectureQueries.java`.
  - verdict: corroborated | checked_at: 03507fc10 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: code unchanged since 9d2fbb661: git grep over src/main of pm-core, pm-runtime and pm-workflow: ArchitectureQueries lines 382, 390 and 669 alone; Inputs carries projectRoot and fileInventorySource
- OBSERVED: the crawl looks up the files a technology rule asks for in `ModuleDiscovery.presentFiles` and `isModuleFile`, both private — read at `ModuleDiscovery.java`.
  - verdict: corroborated | checked_at: 03507fc10 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: re-read after PLAN-KIT-12 (#1285): crawl calls presentFiles with TechnologyDetector.askedFiles (line 287); presentFiles, isModuleFile and isLeftOut are private static (lines 399-427) and unchanged; the new test-root rule is asked for ProjectFiles alone
- OBSERVED: `DriftReport` compares the stored `files`, so a file added there would show as drift — read at `DriftReport.java`.
  - verdict: corroborated | checked_at: 03507fc10 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: code unchanged since 9d2fbb661: DriftReport line 159 compares snapshot.files with the current files
- OBSERVED: no tracked descriptor of `plan-marshall-mcp` has a rule on a file, so no shipped domain changes its answer — searched at its `origin/main` `6ebbfe0`.
  - verdict: corroborated | checked_at: 03507fc10 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: git grep for file_exists and applicability_rules over origin/main 8fbcb52 of plan-marshall-mcp finds no tracked JSON or Java file
- OBSERVED: the tests of deliverable 2 leave the named rules open; the read guard is a pattern over source text — read at the eight test classes.
  - verdict: corroborated | checked_at: 03507fc10 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: code unchanged since 9d2fbb661: read test by test: one-sided length bound, first contender alone, one of six lists, path suffix alone, static generator fields, regex FILE_READ, output map keyed app
- OBSERVED: the tests of deliverable 3 leave the named rules open: the seams are nice mocks with stub answers, which `verify` does not check, and `pm-runtime` names no schema in a literal — read at the eight test classes.
  - verdict: corroborated | checked_at: 03507fc10 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: code unchanged since 9d2fbb661: read test by test: createNiceMock with andStubReturn, no schema literal in pm-runtime src/main, message contains core, whole-class exemption, constructions counted in the test supplier, table column 1 unused
- OBSERVED: `BuildSystemEdgeResolversTest`, `CrossRefResolversTest`, `GradleDiscoveryOutputParserTest`, `ArtifactPatternTableTest` and `AsciidocFormatterTest` use no generator — read at the five test classes.
  - verdict: corroborated | checked_at: 03507fc10 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: code unchanged since 9d2fbb661: count of Generators calls is 0 in each of the five classes
- HYPOTHESIS: a malformed job entry in the stored value neither throws nor costs another module its facts — confirm at `DiscoveryJobFacts.java` § the merge (verify-at-outline); a refutation is reported, see deliverable 2(j).
  - verdict: unverifiable | checked_at: 03507fc10 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: the merge was read, a malformed job entry was not run; no test covers it

## Expected Surface

- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/discovery/ArchitectureQueries.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/discovery/ModuleDiscovery.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/discovery/ModuleFiles.java` (new)
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/domain/DomainCatalog.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/domain/DeclarativeDomainAxisA.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/domain/DiscoveredModuleFacts.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/domain/WhenPredicate.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/discovery/ArchitectureQueriesOverviewTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/discovery/ModuleFileRulesTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/domain/SkillLoadingAxisTest.java`
- OBSERVED: `pm-core/doc/adr/core-discovery/014-a-file-rule-is-answered-by-the-crawl-and-stays-out-of-the-record.adoc`
- OBSERVED: `pm-core/doc/developer/core-discovery.adoc`
- OBSERVED: `pm-core/doc/developer/core-domain.adoc`
- OBSERVED: `doc/specification/domain-extensions/01-four-axis-architecture.adoc`
- OBSERVED: `doc/plans/owed-outside.adoc`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/architecture/DerivationMergeTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/architecture/PathAttributionMergeTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/discovery/BuildMapReaderTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/domain/DiscoveryJobOutputTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/discovery/ModuleDiscoveryTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/discovery/DeriveVerificationTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/discovery/DiscoveryJobFactsTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/discovery/ConfinedFilesTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/domain/DomainOverridesReaderTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/build/BaselineVerdictEngineTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/job/TimingObservationStepTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/verify/DecoyPlacementTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/catalogue/CatalogueNativeImageTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/catalogue/CatalogueNativeImageTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/domain/DomainDescriptorValidatorTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/domain/DeclarativeBuildSystemAxisBTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/discovery/ArchitectureQueriesGraphTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/domain/documentation/AsciidocFormatterTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/domain/BuildSystemEdgeResolversTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/domain/CrossRefResolversTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/discovery/GradleDiscoveryOutputParserTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/build/SideStateFilterTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/build/ArtifactPatternTableTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/build/FreshnessGateTest.java`
- OBSERVED: `pm-core/src/test/resources/asciidoc/asciidoctor-block-cases.tsv`
- OBSERVED: `doc/Traceability.adoc` [append]

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic: none (R23).
- Overlaps with: every plan appends to `doc/Traceability.adoc` and `doc/plans/owed-outside.adoc`, so the run reads the head of `main` first and keeps both hunks.
- Sequenced after: PLAN-KIT-12 of the kit epic, landed on 2026-12-27 (#1285, `e623b5883`). It changed `ModuleDiscovery.java`, `ModuleFileRulesTest.java`, `core-discovery.adoc` and ADR `core-discovery/014`, and added ADR `core-discovery/015`; the lookup of a module's file (`presentFiles`, `isModuleFile`, `isLeftOut`) is as it was.
- Adjacent to: PLAN-AR-33 changes other classes of `core.build` and `runtime.job`; no Java file is shared.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/pm-mcp-core-architecture/plans/PLAN-AR-34-domain-file-rules-and-tests-that-pin-their-rule.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
