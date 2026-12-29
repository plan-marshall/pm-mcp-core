# PLAN-CL-119: The self-review step and the quality report

epic: pm-mcp-core-closure
workstream: WS-09-finalize-and-merge
lane: runbook
runner: land-spec

> Staged plan spec, one shippable unit of work, ready for the `/land-spec` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief. A later leftover on a similar location is added here while it is staged, up to eight deliverables (R22 item 3).

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file names, and repeat the revision and the rule ids in your landing message.

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R18, R19, R20, R24. (R10: every claim is proved by a test that fails first; R24: routes, unit text and adapters are owed outside.)

Plan parameters:

- R06 developer documentation: new `workflow-selfreview.adoc`, `workflow-report.adoc` and `workflow-sanity.adoc` of `pm-workflow/doc/developer/`, `core-store.adoc` and `core-findings.adoc` of `pm-core/doc/developer/`. ADRs: new ones in `pm-workflow/doc/adr/workflow-selfreview/`, `pm-workflow/doc/adr/workflow-report/` and `pm-core/doc/adr/core-store/`; amend `workflow-finalize/013` (its sentence on the package not cut yet).
- R12 log message holder: `WorkflowLogMessages`; no new record is expected.
- New package `de.planmarshall.workflow.selfreview` with its subpackages: the Module Structure Specification of plan-marshall-documentation lists the packages, so its row is a pull request there, opened by this run.
- **Read the skills first (R20).** Those the deliverables name; say in the first progress note which you read.

## Objective

Two pieces of engine work of this repository never had a plan. The finalize step `pre-submission-self-review` can select a surfacer and check a submission, but there is no surfacer, no detector, no round and nothing that says when the step may close. The retrospective's `quality-report.json` has a schema and nothing that writes or reads it. This plan builds both as logic without a framework; the unit text, the routes and the adapters stay with plan-marshall-mcp.

## Provenance

- `doc/plans/owed-outside.adoc`, section Unowned, _The self-review step and the retrospective's report engine_ (package `finalize-pipeline-and-merge`, closed with PLAN-CL-113). `landings/PLAN-CL-113.md`, minor 9.
- Operator, 2026-12-28: one plan of its own takes both, cut when PLAN-CL-117 has landed. It landed on 2026-12-29 (#1332).
- Read for this cut at `8d15d4173` by a read-only sub-agent; the claims below were re-read by the orchestrator.

## Deliverables

5 deliverables, one commit per concern, in this order.

1. **The surfacer, its reach, and the detectors over documents (tests first, R10).** (a) Verify first: re-read Domain Extensions 05 (_Pre-Submission Self-Review Surfacer_, all rules), `SurfacerSelection`, `SanityRun`, `WorktreeGitRead.treeAt`, `PM-WATCH-EXT-13` to `-15` and `-19`. (b) The contract of a surfacer: its domain, the content classes it covers, its detectors by name and family, `scope_statement`, `structural_limit` and `delta_coverage`; it is handed the changed files with their content at the base and at the head as values and answers candidates (detector, path, lines, the text that caused it). (c) Reach per content class: `files`, `files_with_candidates`, `detectors`; a class with files and no detector is `gap`, a detector without a matching file `unapplicable`, a path nobody examined `not_scanned`, a file examined without a candidate `examined_zero`. (d) The documentation surfacer over `asciidoc`: a count or an ordinal in prose or in a caption that does not match the list, table or enumeration of its section or of the target of its link, a file the plan did not edit included; and prose that calls a set closed and names another number of members than the list it stands at.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
2. **The Java surfacer (tests first, R10).** (a) Verify first: re-read `CloneDetector` (its private tokenizer), `SecurityGuardRemoved` with its `Candidate`, `PM-WATCH-EXT-13`, `-17`, `-18` and `-38`. (b) The tokenizer leaves `CloneDetector` and serves both; what `CloneDetector` answers does not change. (c) Detectors, each over token constructs: the removed guard by construct between base and head (a closed table: null and argument checks, a condition that throws, a containment or signature check, an escape call, a constant-time compare, a catch that prevents a loss, a test method), with the lines at the base, so that `SecurityGuardRemoved` can blame them; a guard moved within the footprint is none, one replaced by a weaker one of a listed pair is one; two guards written in one edit that differ in strength; a literal set that restates an enum or a constant set of the footprint. Unvalidated boundary input, narrow and lexical: a new parameter of a public method that no check in its body reads. Description against body: the body of a method changed and its Javadoc did not. (d) Target-class seeding: where the outline names the defect class the plan removes, candidates of it are seeded over the footprint in every round. A class no detector knows is said, not passed over.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
3. **The round, and when the step may close (tests first, R10).** (a) Verify first: re-read Domain Extensions 05 (_Consumers Outside the Footprint_ to _Delta Round Narrowing_), Phase Workflows 04 (row `default:pre-submission-self-review`, _Self-Review Submission_), `SelfReviewFacts`, `SelfReviewSubmission`, `Finding.reading`, `LandingEnvelopeCodec` (`self_review`), `PM-WATCH-EXT-16`, `-18`, `-24`, `-26` and `-39`. (b) One round from values: the realized footprint, the detected domains (never the recorded ones), the surfacers that apply, the candidates, the diagnostics of the plan's own run that touch the footprint, and the facts of the task. (c) The delta round: its anchor is the `head_at_completion` of the last reviewed round; its files are those changed since, with the whole passage around each hunk and every file of the footprint that names a changed path or symbol; the hunks stay measured against the plan's base. An anchor that is no ancestor of the head asks for a full round, a base that cannot be resolved is an error by name. A clean delta round never closes the step; a clean full round does. (d) The accounting, stored per round: `cohort_size` of the round and in total, `findings_total`, `findings_self_seeded`, `repeat_site` with its count, `observed_out_of_surface` with its count, the outcome and its reason. (e) `external_consumers[]` through a port the assembly implements over its language server: `test` by source set, `tested`, the bounds with `consumers_total` and `consumers_omitted`; whatever could not be derived is `not_derived` with its reason and never an empty list. (f) The typed member `self_review` of the landing facts comes from the stored rounds.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
4. **The quality report: its record, its instruments and the quality chain (tests first, R10).** (a) Verify first: re-read Phase Workflows 05 (_Post-Run Quality Report_: Instrument Contract, Quality Chain, Footprint Reconciliation), Store Schemas 05 (_Quality Report Record_), `quality-report.schema.json`, `FinalizePipelineValidator` (rule 8), `StepRecord`, `PlanInstanceHeader`, `FootprintReconciliation`, `PM-WATCH-PHASE-38`, `-47`, `-48` and `-50` to `-52`. (b) The schema gains what the contract demands and it cannot hold today: the version, the findings and the reason of an instrument, the stores reached and expected of a count, the reason of a missing review section. It has had no writer, so it stays at version 1. (c) The record with its strict codec and its store: written once per firing, replaced as a whole, covered by the digest sidecar. (d) The engine: every count with its population, `withheld`, `unmeasured`, `unmeasurable`, `floor` and `0` kept apart, every zero with its reason, every instrument in the census, the census itself too, `gates_merge` always `false`. (e) The quality chain from the derived set of steps: `presence`, the examination, coverage beside yield and never multiplied, the second reading, the escape distance; and the footprint section.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
5. **The report's other sections: reviews, usage, aspects, corpus (tests first, R10).** (a) Verify first: re-read Phase Workflows 05 (_Review Retrospective_, _Usage & Measurement Window_, _Corpus Mode_), Domain Extensions 05 (_Retrospective Aspect Extension Point_), `ReviewParticipationRecord` and its codec, `UsageAggregate`, `MetricsStore`, `PM-WATCH-PHASE-49` and `-53`. (b) The reader and writer of `review-participation.jsonl`. (c) The review section: a row per enabled reviewer, `review_deficit` in its order, the coverage of the reviewers, gate escapes, false positives, the reviewed tree, the audit of a bypassed merge, over every pull request of the plan. (d) The usage section over the plan's own usage rows, with `measured_until`, the steps outside the window and the three groupings of the tokens; what `record-metrics` composes beyond them stays owed and is said so. (e) A domain's aspect is an instrument like any other and runs only for a detected domain. (f) The corpus mode as a fold over the results per plan, with its populations and `repaired_landings`. (g) Texts: Phase Workflows 05 says that the report never reads `metrics.json`, which `record-metrics` writes later; the usage rows are written there at the end of every job.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:** (1) "the eight list flags" over nine items, "Thirteen" over fifteen and a wrong caption are candidates, also in a file the plan did not edit; a right count and content equal to the base are none; a class with files and no detector reads `gap`, and a round over `not_scanned` paths alone is `not_covered`; (2) the five fixtures of `PM-WATCH-EXT-38` give their stated number of candidates; a check inside a comment or a string is no guard; a literal set beside its enum is a candidate and a reference to the constant is none; a removed guard handed to `SecurityGuardRemoved` is filed with its base lines; a new public parameter nothing checks is a candidate and a checked one is none, and so is no parameter that was there before; a changed body under an unchanged Javadoc is a candidate, and one whose Javadoc changed with it is none; the tests of `CloneDetector` pass unchanged; (3) the scenarios of `PM-WATCH-EXT-16`, `-18`, `-24`, `-26` and `-39` pass; after a rebase the next round is a full one; no clean delta round closes the step; `not_run` and `not_covered` read as clean nowhere; (4) a written report is valid against its schema; three steps admitted and not fired are three entries with that presence; a plan without an instance is a population of its own; switching a gate off never raises the coverage; an empty section is still there with its zeros; a finding of each source lands in the stage decided for it, and one of the Q-Gate, the code review, the security audit or an analysis provider is listed apart and changes no figure of the distance; (5) the two merged pull requests of `PM-WATCH-PHASE-53` are classified as it says, an empty roster is `vacuous` and an omitted one `unestablished`; the report of a corpus of one plan equals the report of that plan; an aspect of a domain that was not detected does not run.

## Standing Constraints

- **Runner (operator, 2026-12-22): the project skill `land-spec`** (`.claude/skills/land-spec/SKILL.md`), started by the operator on Fable; it replaces the runbook lane for this plan. "The lane" in this spec means that run, "the first progress note" its progress file, and "at outline" or "at refine" before the code that builds on the point is written. The plan is expected to pass the 100-file limit of `land-spec` (Setup 1), about 116 files: it is split into two pull requests, deliverables 1 to 3 and then 4 and 5, each complete in itself. No deliverable is left out: where a "Done when" cannot be met as written, the run asks the operator before the merge; "reported as not built" applies only after the operator's answer.
- **The failing run (Orchestrator, 2026-12-23):** where this spec asks that a test fails at an older commit, the failing run is made at the merge base of the branch with `origin/main`. A behaviour that is already there is reported as held, with the test that shows it. No old commit is built.
- **Settled (Orchestrator, 2026-12-29):** both pieces belong to this repository: the register's newest row says so, and ADR `workflow-finalize/013` and `PM-WATCH-EXT-13` agree; the two older lines that give the removed-guard detector to plan-marshall-mcp (`owed-outside.adoc`, _The security calibration_, and Traceability, PM-WF-28) are corrected (~88 %). The delta round is anchored at `head_at_completion`: Domain Extensions 05 names the previous `worktree_sha` and asks whether it is an ancestor, but that is a digest of content and no commit, and the step's own row in Phase Workflows 04 names the head (~95 %; the sentence is corrected). A hand-written tokenizer and no parser library (~90 %). Rounds are stored in a file of their own, because a step record has no room for facts (~70 %; the run may take another place with its ADR). `fired_but_refused` is a step whose current firing is marked refused (~72 %). Coverage and yield have no common score, although `PM-WATCH-PHASE-50` names one; the watch item is corrected (~80 %). A removed security guard is filed as the code does it, a `self_review` finding of type `security_guard_removed`, and Domain Extensions 05 follows (~85 %).
- **Decided (operator, 2026-12-29):** the detectors that ship are those of deliverables 1 and 2, the narrow forms of _unvalidated boundary input_ and _description against body_ included. _Unguarded flags_ is left out, because no text defines it; the run says so where Domain Extensions 05 names it. Python and JavaScript read `not_scanned`.
- **Decided (operator, 2026-12-29):** the stages of the escape distance. `build` counts the compiler and the tests, CI, the architecture gate and mutation; `self_review` the self-review step; `automatic_review` a review comment by a bot; `human` one by a person. The Q-Gate, the code review, the security audit and the analysis providers have no place in the order: they are listed apart with their own counts, and no figure of the distance includes them. Phase Workflows 05 (_Escape Distance_) names the mapping.
- **Operator decisions owed (R07):** none.
- Out of scope: the unit text and the routes of the step, the wiring of the ports, the operator's command `quality-report` (`owed-outside.adoc`); the methods `references` and `call_hierarchy` of the language-server client, which the consumers' adapter needs; surfacers for Python and JavaScript; the rest of what `record-metrics` composes.
- **A schema that changes under its version:** its pin becomes `Pin.changed(adr, digest)` in the `ConfigFileKindPinTest` of its module, and that ADR names the new digest; no line of `schema-first-digests.txt` changes (`CLAUDE.md`, Code Standards). A new schema adds its line.
- ADR rule: the next free number of each ADR directory at outline time (R11); never assume a number, and look at the open pull requests for one that takes it.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin. No `catch` of `Exception` or `RuntimeException` in production code beyond the sites ADR 035 records; a cited line that moves is derived again. No test writes below the real home of the machine it runs on, and no test reads a file below `doc/` (PLAN-AR-36 of `pm-mcp-core-architecture` removes the ones that do).
- Sonar issues are fixed in a pushed commit. The run dismisses none: a finding it holds to be wrong is put to the operator with its key and reason before the merge (`land-spec`, _Run on your own_; for this plan this replaces the dismissal clause of R18).
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit), `verify -Pcoverage` green. The builds of the gates run as `land-spec` says (Builds, Gates 1), the full `verify` at the head included and with no `--timeout`; targeted `-Dtest` and per-module runs serve the work between the gates and replace none. With the build server down a build runs in-process: one that outlasts the 600 s Bash bound is started in the background and its log read to the end.
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Claim Labels

- OBSERVED: No class reads or writes `quality-report.json`; the schema and its pin exist, and the landing envelope admits an object or `not_run`.
  - verdict: corroborated | checked_at: 8d15d4173 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: quality-report.schema.json; LandingEnvelopeCodec; no codec or store in pm-*/src/main
- OBSERVED: `SurfacerSelection` takes the registered surfacers as values, and no surfacer and no detector exists in this repository.
  - verdict: corroborated | checked_at: 8d15d4173 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: SurfacerSelection.java:25-37; no implementation in pm-*/src/main
- OBSERVED: `CloneDetector` holds the only tokenizer over Java text as a private class.
  - verdict: corroborated | checked_at: 8d15d4173 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: CloneDetector.java:158-254
- OBSERVED: `worktree_sha` is a digest over the content of the tree (Job Runtime 03, _Working-Tree Hash_), and Domain Extensions 05 asks whether the previous one is an ancestor of `HEAD`.
  - verdict: corroborated | checked_at: 8d15d4173 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: job-runtime/03:245; domain-extensions/05:84
- OBSERVED: `review-participation.jsonl` has a record and a codec for one document and no reader or writer of the file.
  - verdict: corroborated | checked_at: 8d15d4173 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: ReviewParticipationCodec; BarrierPredicates reads values
- OBSERVED: `LspClient` offers `definition` and neither references nor a call hierarchy.
  - verdict: corroborated | checked_at: 8d15d4173 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: LspClient.java:183,191
- HYPOTHESIS: the report engine needs nothing of `pm-runtime`, because the usage rows are in `pm-core`; confirm at `UsageAggregate` and `MetricsStore`.
  - verdict: corroborated | checked_at: 8d15d4173 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: UsageAggregate and MetricsStore in core.store
- OBSERVED: the block reader of `core.domain.documentation` (`BlockTracker`) is private to its package in `pm-core`, so the detector over documents needs a reader of its own (`ProseStructure`).
  - verdict: corroborated | checked_at: 8d15d4173 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: BlockTracker.java:43

## Expected Surface

- `pm-workflow/src/main/java/de/planmarshall/workflow/selfreview/package-info.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/selfreview/Surfacer.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/selfreview/Detector.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/selfreview/SurfaceCandidate.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/selfreview/ChangedContent.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/selfreview/SurfacerReach.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/selfreview/SelfReviewRound.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/selfreview/DeltaScope.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/selfreview/ReferenceClosure.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/selfreview/EnclosingPassage.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/selfreview/RoundAccounting.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/selfreview/ConsumerLookup.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/selfreview/ExternalConsumers.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/selfreview/asciidoc/package-info.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/selfreview/asciidoc/DocumentationSurfacer.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/selfreview/asciidoc/CountProseDetector.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/selfreview/asciidoc/ClosedSetProseDetector.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/selfreview/asciidoc/ProseStructure.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/selfreview/java/package-info.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/selfreview/java/JavaSurfacer.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/selfreview/java/JavaTokens.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/selfreview/java/GuardConstructs.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/selfreview/java/RemovedGuardDetector.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/selfreview/java/PairStrengthDetector.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/selfreview/java/RestatedSetDetector.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/selfreview/java/BoundaryInputDetector.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/selfreview/java/StaleDescriptionDetector.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/selfreview/SurfacerReachTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/selfreview/SelfReviewRoundTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/selfreview/DeltaScopeTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/selfreview/RoundAccountingTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/selfreview/ExternalConsumersTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/selfreview/asciidoc/CountProseDetectorTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/selfreview/asciidoc/ClosedSetProseDetectorTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/selfreview/java/JavaTokensTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/selfreview/java/RemovedGuardDetectorTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/selfreview/java/PairStrengthDetectorTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/selfreview/java/RestatedSetDetectorTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/selfreview/java/BoundaryInputDetectorTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/selfreview/java/StaleDescriptionDetectorTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/finalize/CloneDetector.java`
- `pm-core/src/main/java/de/planmarshall/core/store/SelfReviewRoundRecord.java`
- `pm-core/src/main/java/de/planmarshall/core/store/SelfReviewRoundCodec.java`
- `pm-core/src/main/java/de/planmarshall/core/store/SelfReviewRoundLog.java`
- `pm-core/src/main/java/de/planmarshall/core/store/QualityReport.java`
- `pm-core/src/main/java/de/planmarshall/core/store/QualityReportCodec.java`
- `pm-core/src/main/java/de/planmarshall/core/store/QualityReportStore.java`
- `pm-core/src/test/java/de/planmarshall/core/store/SelfReviewRoundCodecTest.java`
- `pm-core/src/test/java/de/planmarshall/core/store/SelfReviewRoundLogTest.java`
- `pm-core/src/test/java/de/planmarshall/core/store/QualityReportCodecTest.java`
- `pm-core/src/test/java/de/planmarshall/core/store/QualityReportStoreTest.java`
- `pm-core/src/main/resources/de/planmarshall/core/store/self-review-round.schema.json`
- `pm-core/src/main/resources/de/planmarshall/core/store/quality-report.schema.json`
- `pm-core/src/test/java/de/planmarshall/core/config/ConfigFileKindPinTest.java`
- `pm-core/src/test/resources/schema-first-digests.txt` [append]
- `pm-core/src/main/java/de/planmarshall/core/findings/ReviewParticipationLog.java`
- `pm-core/src/test/java/de/planmarshall/core/findings/ReviewParticipationLogTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/report/QualityReportEngine.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/report/QualityInputs.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/report/Instrument.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/report/InstrumentCensus.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/report/QualityChain.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/report/FootprintSection.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/report/ReviewRetrospective.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/report/UsageSection.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/report/RetrospectiveAspectInstrument.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/report/CorpusFold.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/report/package-info.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/report/QualityReportEngineTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/report/InstrumentCensusTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/report/QualityChainTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/report/ReviewRetrospectiveTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/report/UsageSectionTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/report/CorpusFoldTest.java`
- `pm-workflow/doc/developer/workflow-selfreview.adoc`
- `pm-workflow/doc/developer/workflow-report.adoc`
- `pm-workflow/doc/developer/workflow-sanity.adoc`
- `pm-core/doc/developer/core-findings.adoc`
- `pm-core/doc/developer/core-store.adoc`
- `pm-workflow/doc/adr/workflow-finalize/013-a-sanity-step-reads-only-values.adoc`
- `pm-workflow/README.adoc`
- `doc/specification/domain-extensions/05-recipes-and-extension-points.adoc`
- `doc/specification/phase-workflows/05-finalize-review-metrics-descriptor.adoc`
- `doc/specification/store-schemas/03-findings-and-review-records.adoc`
- `doc/specification/store-schemas/05-metrics-and-quality-report.adoc`
- `doc/implementation-watch/domain-extensions.adoc`
- `doc/implementation-watch/phase-workflows.adoc`
- `doc/plans/owed-outside.adoc`
- `doc/Traceability.adoc` [append]

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic: none. The adapters over git, the language server and the domain detection are the assembly's.
- Overlaps: the pins of `pm-core` and `core-store.adoc` with PLAN-CL-120 and PLAN-CL-121; the register with every plan. No shared production class with either.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-119-the-self-review-step-and-the-quality-report.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
