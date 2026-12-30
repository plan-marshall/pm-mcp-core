# PLAN-AR-36: No test reads the specification, and a guard keeps it so

epic: pm-mcp-core-architecture
workstream: WS-06-recorded-red-leftovers
lane: runbook
runner: land-spec
package: none; the package `adoc-reading-retired` (`done`) did this once, and this plan reopens no package row of `doc/plans/README.adoc`

> Staged plan spec, one shippable unit of work, ready for the `/land-spec` hand-off. Lives at `plans/PLAN-AR-36-no-test-reads-the-specification.md` and is queued as one row file in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-architecture/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states (s6), and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run. Re-trigger the required reviewer after the last code commit and read the review gate again after the last push (`runbook_lane review-gate`) before you merge.**

Rules that apply to this plan: R01, R02, R05, R06, R07, R08, R10, R11, R13, R18, R19, R20, R23, R24.

Plan parameters:

- R06 developer documentation: the guides that describe one of the changed tests as a comparison with the specification (deliverable 5(d) lists them). No new ADR: ADR `doc/adr/016` and ADR `doc/adr/015` are amended in place with a dated section.
- R10 describes the state this plan ends. It binds the run until the plan lands; the orchestrator changes the rule afterwards.
- **Read the skills first (R20).** `java-core`, `javadoc`, `junit-core`, `cui-testing` and `ref-asciidoc`; say in the first progress note which you read.
- **Verify first.** Every claim below was read at `main` `42d35319c` (2026-12-29); PLAN-CL-117 (#1332) and PLAN-CL-118 (#1334) had landed and added no reader. Re-read each point at the head you start from: PLAN-CL-119 and PLAN-CL-120 change the schema pins, and a plan that landed since may have added another reader. Read again at `3343202a4` (2026-12-29): the same readers. **One is on its way:** PLAN-SE-01, which runs, adds `GrammarProductionsHaveAPlaceTest` in `pm-workflow` (package `dialect`), which compares the productions of `doc/specification/workflow-dsl/01-grammar.adoc` with the table of the guide `workflow-dialect.adoc`. If it is on `main` when this plan merges `main`, it belongs to deliverable 3: the list of the productions becomes a literal of the test, and the comparison with the guide stays, because a guide counts as code (deliverable 5(b)).

## Objective

A pull request that changes only documentation skips the build. That is safe only while no test reads such a document, which ADR `doc/adr/016` decided (_Own inputs only_) and the package `adoc-reading-retired` had reached. Since then test classes that read the specification were written again. On 2026-12-28 this turned `main` red: #1328 added the verb `prepare` to a table of the specification ahead of the code, its build was skipped, and `BuildSystemRecordValidatorTest` failed for every code pull request after it (repaired by #1331). On 2026-12-29 it happened again: #1335 changed a table of Store Schemas 05, and `TimeGroupSpecificationTest` failed until #1337. The specification is changed ahead of the code by design, so such a test fails for a state that is right. This plan takes the reading out of every test, keeps what each test says about the code, and adds a guard so that the reading does not come back.

## Provenance

- The Open Defect "`main` fails a test for every code pull request since #1328" of `epic.md`, reported by the run of PLAN-AR-35, and #1331.
- Operator, 2026-12-29: a plan that stops the tests reading the specification, instead of building every documentation pull request again.
- Orchestrator's decisions of 2026-12-29, each above the threshold of 70: a closed list becomes a literal of its test, not a second file (80); the trees `doc/adr` and `doc/developer` count as code for the skip, because tests of the ADRs and guides stay (75); `AdrLinkTargetsTest` keeps its check as the one named exception (75).
- Measured on the first-parent history of `main` from 2026-11-28 to 2026-12-29: 663 merges, 312 with code, 309 with the ledger or skills alone, 31 with specification or package documents alone, 11 with an ADR or a guide among their documents. Deliverable 5(b) therefore costs about eleven builds a month.

## Deliverables

Five deliverables, one commit per concern, in this order.

**What "without reading" means, for deliverables 1 to 4.** The closed list or the value the test took from the specification stands in the test as a literal. Its comment names the section it comes from and says that it is the contract (`AGENTS.md`, _Testing_). The run takes the literal from the specification, not from the code, and records for each one that both were equal when it did. A difference is a finding: the run asks the operator and does not adjust the literal. A test that says something about a document alone and nothing about the code is deleted, and the pull request names it. No assertion about the code is lost. For each literal the run removes or changes one value in the code, sees the test fail, and takes the change back; the pull request lists these runs.

1. **The tests of `pm-core` hold their lists themselves.**
   - Done when: (a) these classes open no file below `doc/`: `BuildSystemRecordValidatorTest` (the canonical verbs, `prepare` among them), `FailureEnvelopeFingerprintParityTest` (the build kind of each category), `MetricsEventIntervalTest`, `IdentifierSpecificationParityTest` (the patterns of the command and the correlation id), `SettingsCodesSpecificationParityTest`, `RoleKeywordsSpecificationParityTest`, `ReadOnlyToolsTest` and `ProjectMarkTest` (whose glyph list stands in the test already). (b) `KitSpecificationTest` keeps `grammarAndSchemaPatternsAreNotWidened`, which reads the schema from the class path; its other four tests read wording and package states and are deleted. The kept test moves to the test class of the schema where one fits, else the class is renamed. (c) A class whose name says _SpecificationParity_ and compares with a literal now is renamed to what it checks, and the links to it in `doc/Traceability.adoc` follow. (d) The reserved keywords, which `RoleKeywordsSpecificationParityTest` here and `ReservedKeywordsSpecificationParityTest` of `pm-workflow` compare with one bullet, stand in each of the two tests; no shared helper is made for them.
   - Skills: pm-dev-java:java-core, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: module-tester
2. **The schema pins are checked against the schema files alone.**
   - Done when: (a) `SchemaPins.kindsOfTheTable` and `SchemaPins.kindsOfTheSpecification` are deleted with their cases in `SchemaPinsTest` and with the test _Should pin every kind the specification names_ in the `ConfigFileKindPinTest` of `pm-core`, `pm-runtime` and `pm-workflow`. (b) What stays is that every schema file of the module is pinned and every pin has its file (`SchemaPins.findings`). The run shows by a schema file added for the moment that this fails without a pin, in each of the three modules. (c) `SchemaPins` still reads the ADR a pin names; deliverable 5(b) makes that safe. (d) The Remaining part of `PM-WATCH-STORE-65` says what is no longer checked by a test: a kind the table of the configuration file kinds names before its schema file exists.
   - Skills: pm-dev-java:java-core, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: module-tester
3. **The tests of `pm-workflow` hold their lists themselves.**
   - Done when: (a) these classes open no file below `doc/`: `ReservedKeywordsSpecificationParityTest`, `ChatRoutingTest` (the four disabled reasons), `CatalogueWaitsTest` (the ids of the states it names), `PlanCountersTest` (the re-offer budget), `TimeGroupSpecificationTest` (the groups in their order, each with its reasons) and `OperatorFlowsAreNotWorkflowStatesTest` (the step names of the operator acts). (b) `IdentityMarkSpecificationTest` asks whether documents, `doc/Traceability.adoc` among them, contain the names the code has. Each name that no other test pins as a wire literal gets that pin in the test of its class; then the class is deleted. The pull request lists each name with the test that holds it. (c) Renames as in deliverable 1(c).
   - Skills: pm-dev-java:java-core, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: module-tester
4. **The tests of `pm-runtime` and `pm-provider-ci` hold their lists themselves.**
   - Done when: (a) `RuleTableStageTest` holds the ids and the patterns of the ingestion rules as literals. (b) `OutboundCallsArchTest` no longer asks whether the specification names each destination class and each exempt class; its rules, its controls and the two symmetry tests are unchanged. (c) `CiOperationListTest` reads the table of `provider-ci.adoc` as before and no specification file. The rows whose operation the specification spells need no evidence from there any more, and the rules on classes, granted reads and citations stay as far as they speak about the table. (d) The guides `runtime-guard.adoc` and `provider-ci.adoc` say who keeps the specification in step now: the pull request that changes the list, by the step the guide of the guard names already.
   - Skills: pm-dev-java:java-core, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: module-tester
5. **A guard keeps it so, and the build list and the documents say it (tests first, R10).**
   - Done when: (a) A scan in the published test package `de.planmarshall.core.testing.assertions` finds a test source that names `doc/specification`, `doc/plans`, `doc/implementation-watch` or `doc/Traceability.adoc` as a file to open, and each module with tests calls it over its own `src/test/java`, as the assertion-message scan does. It finds each form that is in the tree at the base: one literal (`"../doc/specification/…"`), a base with a variable rest (`Path.of("../doc", path)`), and separate segments (`Path.of("..", "doc", "specification", …)`). A comment or a display name is no hit. Its message says what to do instead and names ADR 016. A fixture for each form fails the scan and a clean control passes. A test may be excepted by its class name with a reason. The run writes the scan first and quotes what it reports at the base. The exceptions at the end are those whose literal opens no such file (`HarnessIntegrationTableTest`, which names the source of its golden copy, and fixtures such as those of `DeliverableLabellerTest` and of a temporary directory) and `AdrLinkTargetsTest`. (b) `maven-build.paths-code-extra` of `.github/project.yml` also names `**/doc/adr/**` and `**/doc/developer/**`, because tests read ADRs (`CatchAuditAdrTest`, `SvgSanitiserAllowListParityTest`, `AdrNumberUniquenessTest`, `AdrLinkTargetsTest`, `SchemaPins`) and guides (the CI operation tests of the providers). Its comment says so, and the run checks whether the integration-test workflow needs the same entry. (c) ADR `doc/adr/016` gets a dated amendment: what happened on 2026-12-28, that a list of the specification is a literal in the test, the guard, and why `AdrLinkTargetsTest` is excepted. It breaks only when a file is renamed or deleted, and `land-spec` names that case. ADR `doc/adr/015` gets the two entries with the measured cost. ADR `doc/adr/012` names the scan beside the others `pm-core:tests` carries. `AGENTS.md` gets one sentence under _Testing_; its section _Generator Artifacts_ refers to ADR 012 for the scans and needs none. `CLAUDE.md` only imports `AGENTS.md` since #1346 and is not changed. (d) The guides `core-buildsystem.adoc`, `core-config.adoc`, `core-domain.adoc`, `core-kit.adoc`, `core-role.adoc`, `runtime-ingest.adoc`, `runtime-metrics.adoc`, `workflow-chat.adoc`, `workflow-epic.adoc`, `workflow-plan.adoc` and `workflow-setup.adoc`, the Javadoc of `MetricsEventInterval`, and the watch documents `job-runtime.adoc` and `store-schemas.adoc` no longer say that a test compares with the specification. An ADR that says so as part of its history stays. (e) The proof for the whole plan: in a copy of the checkout without `doc/specification`, `doc/plans`, `doc/implementation-watch` and `doc/Traceability.adoc`, the tests of all modules run, and `AdrLinkTargetsTest` is the only class that fails. The pull request gives the same run at the base with the classes that fail there. A class this run finds and this spec does not name is part of the plan.
   - Skills: pm-dev-java:java-core, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

The plan changes the entries of `doc/Traceability.adoc` whose links or wording it makes wrong, and adds none.

## Standing Constraints

- **Runner (operator, 2026-12-22): the project skill `land-spec`** (`.claude/skills/land-spec/SKILL.md`), started by the operator on Fable. "The progress note" in this spec means its progress file. One pull request. No deliverable is left out: where a "Done when" cannot be met as written, the run asks the operator before the merge.
- No production code changes, except the Javadoc of `MetricsEventInterval`. No schema, no pin and no first digest changes (R13).
- No text of `doc/specification/` changes. Where a specification part says that a test compares with it, the run names the sentence in its landing message.
- Not changed: the generated listings `doc/log-messages/*.adoc` and their tests (ADR `doc/adr/019`), the reading of schema files through `SchemaResource`, the tests that walk the repository for another purpose (`AdrFilesTest`, `ReviewBotWindowsTest`), and the setting `skip-on-docs-only`.
- Not taken here: a check outside the build that compares the specification with the code. Whoever wants it builds it in the documentation repository beside `trace.py`; the landing message may recommend it.
- No dependency or plugin is added and no `pom.xml` is edited, except where a module with tests does not yet depend on `pm-core:tests`; then the run asks first. No new hand-written test double (R20, ADR `doc/adr/026`).
- The scan of 5(a) and the copy of 5(e) run without the network. The copy is made below `.plan/temp/` and removed afterwards; nothing is deleted in the checkout itself.
- Build: `verify -Ppre-commit` (rewrites reviewed and committed; **run it again after the last review commit**), `verify -Pcoverage`, `verify -Pintegration-tests -pl pm-core -am` and `verify -Pintegration-tests -pl pm-runtime -am` green, run as `land-spec` says, the full `verify` at the head included. Where this line and `land-spec` differ on how a build is started, waited for or combined, `land-spec` holds. Every assertion carries a message of 20 to 60 characters.
- Known on `main`, not this plan's: on macOS `UnitPlacementTest` (three tests), `EpicWorktreeTest.deletedWorktreeRecreated` and `CreateScopeMovedDocumentsTest` (`completes`, `stoppedAndReconciled`) fail and pass on Linux; `land-spec` says how a full build is judged there.
- Review: `land-spec` says when a reviewer is triggered; this plan keeps the stricter form of its First Instruction. Every thread is replied to and resolved before the merge.
- Sonar: the open-finding read at the head is `0` and the quality gate is green before the merge; `unknown` for a failed read, never `0`. Issues are fixed in a pushed commit; the run dismisses none without the operator's word.

## Claim Labels

- OBSERVED: nineteen test classes and the shared helper `SchemaPins` open a file of the four document trees, the three `ConfigFileKindPinTest` do it through the helper, and `AdrLinkTargetsTest` asks whether a file of them exists — read at the classes deliverables 1 to 4 name.
  - verdict: corroborated | checked_at: 3343202a4 | by: pm-mcp-core-architecture/next | rescoped: n/a | evidence: same reader set as at 42d35319c by search over all test sources; project.yml, ADR 016, SchemaPins and HarnessIntegrationTableTest unchanged since
- OBSERVED: the build skips a pull request whose files are all documentation outside `doc/log-messages` and the source trees, and its comment says that no test reads a specification any more — read at `.github/project.yml`.
  - verdict: corroborated | checked_at: 3343202a4 | by: pm-mcp-core-architecture/next | rescoped: n/a | evidence: same reader set as at 42d35319c by search over all test sources; project.yml, ADR 016, SchemaPins and HarnessIntegrationTableTest unchanged since
- OBSERVED: ADR 016 decides _Own inputs only_ and records that the package `adoc-reading-retired` moved the last reader off the `.adoc` files — read at `doc/adr/016-schemas-are-files-of-the-implementing-module.adoc`.
  - verdict: corroborated | checked_at: 3343202a4 | by: pm-mcp-core-architecture/next | rescoped: n/a | evidence: same reader set as at 42d35319c by search over all test sources; project.yml, ADR 016, SchemaPins and HarnessIntegrationTableTest unchanged since
- OBSERVED: `SchemaPins.findings` reports a schema file without a pin and a pin without its file, independent of the two methods that read the specification — read at `SchemaPins.java`.
  - verdict: corroborated | checked_at: 3343202a4 | by: pm-mcp-core-architecture/next | rescoped: n/a | evidence: same reader set as at 42d35319c by search over all test sources; project.yml, ADR 016, SchemaPins and HarnessIntegrationTableTest unchanged since
- OBSERVED: `HarnessIntegrationTableTest` compares with a committed golden copy and opens no specification file — read at `HarnessIntegrationTableTest.java`.
  - verdict: corroborated | checked_at: 3343202a4 | by: pm-mcp-core-architecture/next | rescoped: n/a | evidence: same reader set as at 42d35319c by search over all test sources; project.yml, ADR 016, SchemaPins and HarnessIntegrationTableTest unchanged since
- OBSERVED: no Java source of `plan-marshall-mcp` or `pm-mcp-clients` uses `SchemaPins` — read at `origin/main` of both repositories.
  - verdict: corroborated | checked_at: 3343202a4 | by: pm-mcp-core-architecture/next | rescoped: n/a | evidence: no Java source names SchemaPins at plan-marshall-mcp 96abd4391 and pm-mcp-clients d2980a7fd
- HYPOTHESIS: no other test reads one of the four trees — confirm with the run of deliverable 5(e) at the base, before deliverable 1 (verify-at-outline).
- HYPOTHESIS: the source view of the assertion-message scan (`CodeView`) serves the scan of 5(a): it blanks comments and the content of literals and keeps the delimiters of a string, so a literal is read from the source at the place the view shows it — confirm/refute at `CodeView.java` (verify-at-outline); a refutation means a small reader of its own in the same package.
- HYPOTHESIS: `paths-code-extra` takes a pattern with `**` in the middle for both workflows — confirm at the reusable workflow of `cuioss-organization` at the pinned version (verify-at-outline); ADR 015 used `**/doc/**` before.

## Expected Surface

- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/buildsystem/BuildSystemRecordValidatorTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/build/FailureEnvelopeFingerprintParityTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/config/MetricsEventIntervalTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/id/IdentifierSpecificationParityTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/profile/SettingsCodesSpecificationParityTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/role/RoleKeywordsSpecificationParityTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/role/ReadOnlyToolsTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/store/ProjectMarkTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/kit/KitSpecificationTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/testing/assertions/SchemaPins.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/testing/assertions/SchemaPinsTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/config/ConfigFileKindPinTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/config/ConfigFileKindPinTest.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/plan/ConfigFileKindPinTest.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/ast/ReservedKeywordsSpecificationParityTest.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/chat/ChatRoutingTest.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/plan/CatalogueWaitsTest.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/plan/PlanCountersTest.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/plan/TimeGroupSpecificationTest.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/setup/IdentityMarkSpecificationTest.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/unit/OperatorFlowsAreNotWorkflowStatesTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/ingest/RuleTableStageTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/guard/OutboundCallsArchTest.java`
- OBSERVED: `pm-providers/pm-provider-ci/src/test/java/de/planmarshall/provider/ci/CiOperationListTest.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/config/MetricsEventInterval.java`
- OBSERVED: `.github/project.yml`
- OBSERVED: `AGENTS.md`
- OBSERVED: `doc/adr/012-generator-artifacts.adoc`
- OBSERVED: `doc/adr/015-the-docs-only-build-skip-with-a-code-include-list.adoc`
- OBSERVED: `doc/adr/016-schemas-are-files-of-the-implementing-module.adoc`
- OBSERVED: `doc/implementation-watch/job-runtime.adoc`
- OBSERVED: `doc/implementation-watch/store-schemas.adoc`

New files the text implies: the scan and its test in `de.planmarshall.core.testing.assertions`, and one thin guard test in each module with tests. The guides of deliverables 4(d) and 5(d) and `doc/Traceability.adoc` are shared bookkeeping (R08, R19) and no surface.

## Dependencies and Sequencing

- Depends on: PLAN-AR-35
- Waits outside this epic (R23, checked by hand before the emit): none; the operator let this plan start beside PLAN-CL-120 on 2026-12-29. It shares three files with PLAN-CL-120 of `pm-mcp-core-closure`, which runs and changes the `ConfigFileKindPinTest` of `pm-core` and of `pm-runtime` and `doc/implementation-watch/job-runtime.adoc`. Whichever of the two lands second merges `main`, keeps the other's pins and their Javadoc entries, and runs its gates again. PLAN-CL-119 runs too and shares one file, the `ConfigFileKindPinTest` of `pm-core`; so do the staged PLAN-CL-121 and PLAN-CL-122.
- Not beside PLAN-AR-37 of this epic: three test classes of `pm-core` are shared.
- Overlaps with: PLAN-KIT-16 and PLAN-KIT-18 of `pm-mcp-core-kit`, both staged, whose declared surfaces cover 20 and 25 of the files above, so neither runs beside this plan; PLAN-SE-01 and PLAN-SE-07 of `pm-mcp-core-shared-engine` share `AGENTS.md` alone (their specs still name `CLAUDE.md`).
- Adjacent to: the package `worktree-build-and-wait-gaps`, whose plans change the build system record and its tests.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/pm-mcp-core-architecture/plans/PLAN-AR-36-no-test-reads-the-specification.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
