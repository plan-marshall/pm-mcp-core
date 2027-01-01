# PLAN-CL-124: The mutation step in the form of the build tool

epic: pm-mcp-core-closure
workstream: WS-09-finalize-and-merge
lane: runbook

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief. A later leftover on a similar location is added here while it is staged, up to six deliverables (R22 item 3).

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file names, and repeat the revision and the rule ids in your landing message.

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R18, R19, R20, R24. (R10: a test holds a list of the specification as a literal; a changed section and that literal are changed together. "Tests first" in a deliverable means: every claim is proved by a test that fails first.)

Plan parameters:

- R06 developer documentation: `workflow-finalize.adoc`, `workflow-sanity.adoc`, `workflow-selfreview.adoc` and `workflow-report.adoc` of `pm-workflow/doc/developer/`; `core-build.adoc`, `core-buildsystem.adoc` and `core-store.adoc` of `pm-core/doc/developer/`; `runtime-job.adoc`. ADRs: amend `workflow-finalize/006`, `workflow-selfreview/001` to `003`, `workflow-report/003` and `core-store/179` and `182`; one in `core-build` for the report model and its two parsers; one in `core-buildsystem` for the changed record and the placeholders of a mutation template.
- **Read the skills first (R20).** Those the deliverables name; say in the first progress note which you read.

## Objective

Deliverables 1 to 4: the mutation step is built for Java and PIT alone: it asks with class names and knows a mutant by class and line. The specification now asks with changed files and line ranges and lets the build system's template and parser speak the language of the tool. This plan changes the request and the result, builds the rendering and the two report parsers, and ships the first template. Deliverables 5 and 6 correct the self-review step and the quality report, which PLAN-CL-119 built and nothing calls yet: a round can close without a verdict it should have, and a report can call a plan clean whose reviews nobody read.

## Provenance

- The message `tools-and-sandboxes-ingestion-2026-12-29-001` (pm-mcp-core #1356) on the specifications of pm-mcp-core #1355 (`c3bae9e28`) and plan-marshall-documentation #312 (`a8c512d`). Each point was compared with the code at `a2d7967d9` on 2026-12-30. It carries point 4. The message asks to look again at PLAN-CL-52 deliverable 3 and PLAN-CL-96 deliverable 3 before their emit: both have landed (#1038, #1098), so their rows in `owed-outside.adoc` are changed here. The watches are `PM-WATCH-PHASE-135` and `PM-WATCH-PHASE-138`.
- Deliverables 5 and 6: the analysis of PLAN-CL-119 (`landings/PLAN-CL-119.md`), read at `e1cf2564b` on 2026-12-30: findings 1 to 5 with minors 1 to 3, and findings 6 to 8 with minor 4.

## Deliverables

6 deliverables, one commit per concern, in this order.

1. **The step asks with changed lines and answers with files (tests first; `PM-WATCH-PHASE-135`).** (a) Verify first: re-read Phase Workflows 03 (_Mutation Step_) and 05 (_Pull-Request Body Sections_), Store Schemas 03 (_Finding Type_), `MutationStep`, `SurvivingMutant`, `SurvivingMutantsSection`, `ChangedLineSet`, ADR `workflow-finalize/006`. (b) The argument `changes` replaces `classes`: the sorted entries `<path>:<start>-<end>`, comma-separated; a path that is not printable ASCII or holds a comma or a colon, and a value over the bound of the port, are `not_derived` with the reason, and no job starts. (c) A surviving mutant has its file, line and mutator, the class where the report names one, and `reason`: `survived` or `no_coverage`. (d) What no mutant judged is told by the unit the report locates: a changed range where it gives line ranges, with no language server asked, and a changed method where it gives class and line. A range without a mutant is `no_mutant`. (e) An excluded mutant may name a comment or the status alone. (f) The findings carry `file_path`; the section of the pull request shows file and reason.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
2. **A record names its parser and a template takes the changes (tests first).** (a) Verify first: re-read Domain Extensions 06 (_Change Group of a `mutation` Template_) and 08 (_Build Systems_), Job Runtime 02 (_Server-only `mutation` verb_), `BuildSystemRecord` with validator, codec and schema, `ProjectEnrolment.Argv` with its codec, `EnrolmentPolicy`, `ArgumentCheck`. (b) The member `mutation_parser` with the ids `pit-xml` and `mutation-report-json`; a record with a `mutation` template and none is refused. (c) A template of `mutation` holds exactly one change group with exactly one of `{changed_classes}`, `{changed_ranges}` and `{changed_files}`; every other template holds none. One set of rules serves the record, the enrolment and the job. (d) The job renders the group from `changes` and the build map: a class name comes from the path below its source root. What cannot be rendered starts no job. (e) Such a template may also name `{job_dir}` and `{workers}`, which the server fills with the job's own directory and the number of processors the job may use; the specification gets the sentence. (f) `pm_build.command` and a worker cannot ask for the verb. (g) `command_names` admits no `mutation`, as it admits no `prepare`: since PLAN-AR-37 the pyproject record names one, and the lookup would propose `mutation {module}`, a template (c) refuses. The name leaves the record, the validator and the schema refuse it, and Domain Extensions 08 (_Commands a project names itself_) says so.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:java-security, pm-documents:ref-asciidoc
   - Persona: implementer
3. **Two parsers, one result (tests first; `PM-WATCH-PHASE-138`).** (a) Verify first: re-read Job Runtime 03 (_Native Mutation Report Parsers_, _Native Coverage Report Parsers_), `CoverageReportStream`, `CoverageXmlReader`, `StructuralLimits`, `CoverageParsers` as the pattern of a registry. (b) In `core.build` the parsers `pit-xml` and `mutation-report-json` read the report as a stream within the bounds of the coverage reports, XML without a DTD, and skip embedded source text. (c) The table of the specification decides each status; a timed-out mutant is no killed one. (d) A report that is missing, cut, older than the start of the job, or holds an unknown status or a mutant without an outcome is refused with the name of the format. (e) The report is read whatever the exit code; the exit alone never decides. (f) The result becomes the `MutationRun` of deliverable 1 through one conversion here.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:java-security, pm-documents:ref-asciidoc
   - Persona: implementer
4. **The Maven template, the four markers and the registers (tests first).** (a) Verify first: the options of PIT's Maven plugin in its own documentation, `MarkersStep`, Phase Workflows 09 (_`markers`_). (b) The shipped Maven record gets a `mutation` template that settles what the specification lists: no threshold, no failure without a mutant, no reuse of an earlier run, the workers, the XML report below the job's directory. npm, pyproject and Gradle get none, because the call has a name only the project knows; the project enrols one. (c) The marker list gets `nosemgrep` with its short form `nosem` as one item, `Stryker disable`, `@DoNotMutate`, `@CoverageIgnore` and `pragma: no mutate`. (d) `owed-outside.adoc`: the rows on the template and the parser of the mutation step go; those on the changed members, the caller and the binding name `changes`, the file and the reason. (e) The two watches say what is built.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
5. **What PLAN-CL-119 left at the self-review step (tests first).** (a) Verify first: re-read Phase Workflows 04 (row `default:pre-submission-self-review`, _Second Code Reading_), State Catalogue 04 (_Finalize_, the rows of the self-review), Domain Extensions 05 (_Delta Round Narrowing_, the outcomes), ADRs `workflow-selfreview/001` to `003`, `RoundClosing`, `SelfReviewRound.close`, `ReferenceClosure`, `GuardMatching`. (b) A round is closed over the tasks it expects: each review role, and each reading of the code review as one of its own. One that is missing is a task without a verdict, so the round is `not_run` and closes nothing. (c) A blocking finding decides also where no detector covered the change; what was not covered stays named beside it. The two texts on a finding that does not block and a task without a verdict say one thing. (d) A path counts as a reference also behind an attribute (`{spec}/…`) and with a slash in front. (e) A removed guard counts as moved into a new member of the same name only where something besides the name connects the two: a caller of the old one that calls the new one, the old body, or the same parameter types; for a test the body. (f) The search for a renamed member ends at the first match and compares bodies by a value computed once per member; a test counts the comparisons for 100 renamed tests and measures no time. (g) Small ones in the same files: a reason outside the form of the record is refused where it is handed in and not at the store; a changed file without its versions is named; `null == x && y` is read as its mirror image; the Javadoc of `Surfacer.changedSymbols`, the two sentences on `seed` and the sentence of ADR 002 on an unrelated member say what the code does.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
6. **What PLAN-CL-119 left at the quality report (tests first).** (a) Verify first: re-read Phase Workflows 05 (_Post-Run Quality Report_, _Review Retrospective_), Store Schemas 03 (_No Backfill_), ADR `workflow-report/003`, `ReviewParticipationLog`, `ReviewRetrospective`, `QualityInputs`, `QualityChain.didRun`. (b) An absent participation log is told apart from an empty one, and a plan with a pull request and no log is `unassessable`: no reviewer reads as absent and no merge as bypassed because of it. A log with a refused line or a torn tail can be handed in as read in part, and its figures are lower bounds. (c) A stale review keeps its findings and its yield, but it counts neither for the review deficit nor for the coverage of the reviewers. (d) Every input that comes from a store can say that it was not read: the number of code readings, the phases entered again, the detected domains, the deliverables, whether the plan landed, and the roster, where "nobody was asked" stays a value of its own. What rests on an unread one is `unmeasured` or `not known`, never `0`, `closed`, `one_reading` or left out. (e) A step whose only firing ended `waived` did not run; one that ended `failed` did. (f) `QualityReportStore.read` refuses the report of another plan or of a corpus, as `replace` does. (g) Statements: Phase Workflows 05 names the inputs the engine has and the words the schema has; the description of the missing review section in the schema names both reasons; ADR `core-store/179` no longer says that the report reads the rounds.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:** (1) a change of two files gives one argument in order, a path with a comma or an umlaut and a list over the bound start nothing; a survivor without coverage is filed with its reason, a changed range without a mutant is `no_mutant` with no member derived; the class name grammar is asked where classes are rendered and nowhere else; (2) each wrong template is refused at the record and at the enrolment by the same rule: no group, two groups, two placeholders, a change group in `verify`, a new placeholder in another verb; the three forms render from one change list, a file outside every source root starts no job when classes are asked; a worker's request for `mutation` is refused; a record whose `command_names` hold `mutation` is refused, and a project with an alias of that name is proposed none; (3) per parser, with a report recorded from a real run and named by its tool version: a red exit with a full report files its survivors, a red exit without one, an old, a cut and an unknown one are refused and never "all killed", a run without mutants is `no_mutant`; a DTD is refused and the source text is not held; (4) the Maven vector of a two-class change is compared element by element; each new marker is an item, `nosemgrep` is one and not two, and an accepted one is none; (5) a full round without the verdict of one role, and one of two readings of which the first was lost, are `not_run` and close nothing; a blocking finding over a change no detector covers ends `findings`; a document that names a changed file as `link:{spec}/…` is a candidate of the delta round, and so is a class that loads it with a slash in front; a deleted `Foo.parse` beside an unrelated new `Bar.parse` with an equal check is a candidate, a moved one with its body or its caller is none; the comparisons for renamed tests grow with their number and not with its square; (6) a plan with a merged pull request and no participation log is `unassessable` and names no reviewer absent, an empty log is `required_absent`; a required reviewer with a stale review alone is not `clean`; each of the six inputs handed in as not read gives no `0`, no `closed` and no missing aspect; a step that was waived raises no coverage; the report of a corpus of one plan still equals that of the plan.

## Standing Constraints

- **Runner (operator, 2026-12-30): the runbook lane** (`plan-marshall:runbook-lane`). "At outline" or "at refine" in this spec means before the code that builds on the point is written; "the first progress note" is the lane's progress file. One pull request; if the change would pass the 100 files a review covers, the lane asks the operator before it splits it. No deliverable is left out: where a "Done when" cannot be met as written, the lane asks the operator before the merge; "reported as not built" applies only after the operator's answer.
- **The failing run (Orchestrator, 2026-12-23):** where this spec asks that a test fails at an older commit, the failing run is made at the merge base of the branch with `origin/main`. A behaviour that is already there is reported as held, with the test that shows it. No old commit is built.
- **Settled (Orchestrator, 2026-12-30):** `{job_dir}` and `{workers}` are added to a mutation template alone. The specification wants the report below the job's own directory and the workers from the job's allowance, but admits no placeholder that could say either; the local analysis of the same change has `{job_dir}` for the same need (~78 %). Only Maven gets a shipped template: its plugin is called by its coordinates, every other call rests on a name of the project (~75 %). No template of the verb is proposed from a name, because its change group depends on the tool behind the name (~85 %). The parsers and their result model stand in `core.build` beside the coverage parsers, because `pm-runtime` may not use `pm-workflow` and the job facts need them (~82 %). `nosem` is matched as a word (~80 %).
- **Settled for deliverable 5 (Orchestrator, 2026-12-30):** the expected tasks are handed to the round and not derived by it, because the binding of the roles and `code_readings` are the caller's (~88 %). A blocking finding wins over missing coverage, because State Catalogue 04 sends every finding to its remedy (~75 %). A finding of any task that submitted `findings` keeps the round open, also when it does not block; `not_verified` alone does not (~72 %; Domain Extensions 05 follows State Catalogue 04). Where a genuine move is no longer recognised, one candidate too many is the better error (~80 %).
- **Settled for deliverable 6 (Orchestrator, 2026-12-30):** a stale review counts as `required_absent` and not as `unassessable`, because its record was read (~75 %). Over several pull requests the deficit is judged on the merged one, and on all of them while none is merged (~70 %; the run may show otherwise from Phase Workflows 05, with its ADR).
- **Operator decisions owed (R07):** none.
- Out of scope: the derivation of changed methods over `pm_lsp`, the calling unit and the binding of the ledger (`plan-marshall-mcp`, registered); a mutation tool as a dependency or plugin of this build; the callers of the self-review step and of the report engine (`owed-outside.adoc`); the other minors of `landings/PLAN-CL-119.md`.
- **Recorded reports:** the fixtures are reports of real runs of PIT and of Stryker over a small project made for it outside this repository, with the tool's version beside them. Where a run is not possible on the machine, the fixture is built from the tool's published format, says so, and the landing names it. No build of this repository downloads or runs such a tool.
- **A schema that changes under its version:** its pin becomes `Pin.changed(adr, digest)` in the `ConfigFileKindPinTest` of its module, and that ADR names the new digest; no line of `schema-first-digests.txt` changes (`CLAUDE.md`, Code Standards). A new schema adds its line.
- ADR rule: the next free number of each ADR directory at outline time (R11); never assume a number, and look at the open pull requests for one that takes it.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin. No `catch` of `Exception` or `RuntimeException` in production code beyond the sites ADR 035 records; a cited line that moves is derived again. No test writes below the real home of the machine it runs on, and no test opens a document R10 names.
- Sonar issues are fixed in a pushed commit. The run dismisses none: a finding it holds to be wrong is put to the operator with its key and reason before the merge (for this plan this replaces the dismissal clause of R18).
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit), `verify -Pcoverage` green. The builds of the gate run as the lane says (its section _Build gate_): a full `verify` outlasts the shell's bound on this host, so its split form is used where the bound expires. Targeted `-Dtest` and per-module runs serve the work before the gate and replace none of it.
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Claim Labels

- OBSERVED: `MutationStep` hands over the argument `classes`, a list of Java binary names.
  - verdict: corroborated | checked_at: a2d7967d9 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: MutationStep.java:84, startRequest
- OBSERVED: `SurvivingMutant` has a class, a line and a mutator, and no file and no reason.
  - verdict: corroborated | checked_at: a2d7967d9 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: SurvivingMutant.java:23
- OBSERVED: A mutation finding is filed without `file_path`.
  - verdict: corroborated | checked_at: a2d7967d9 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: MutationStep.java building(), :836
- OBSERVED: `BuildSystemRecord` has no mutation parser, and no shipped record has a `mutation` template, though the schema admits the verb.
  - verdict: corroborated | checked_at: f2918a3c4 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: BuildSystemRecord.java:47; build-systems.json; build-system-v1.schema.json:90
- OBSERVED: the pyproject record names the command `mutation`, and `CommandNameLookup` makes a template with the module group alone of it.
  - verdict: corroborated | checked_at: f2918a3c4 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: build-systems.json:103; CommandNameLookup.java, propose, template
- OBSERVED: A template knows literals and the module group; every placeholder but `{module}` is refused at three places, each with a check of its own.
  - verdict: corroborated | checked_at: f2918a3c4 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: BuildSystemRecordValidator.java:422-438; EnrolmentPolicy.java:80, :137-146; ArgumentCheck.java:90
- OBSERVED: The specification asks for a report below the job's directory and workers from the job's allowance, and its closed set of placeholders has neither.
  - verdict: corroborated | checked_at: a2d7967d9 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: job-runtime/02:382; domain-extensions/06 mutation-change-group
- OBSERVED: `MarkersStep.MARKERS` holds none of the new markers.
  - verdict: corroborated | checked_at: a2d7967d9 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: MarkersStep.java:46-49
- OBSERVED: PLAN-CL-52 and PLAN-CL-96 have landed; the message takes them for staged.
  - verdict: corroborated | checked_at: a2d7967d9 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: queue/archive/PLAN-CL-52.json, PLAN-CL-96.json; #1038, #1098
- HYPOTHESIS: the job's own directory and its processor allowance are known where `ArgumentCheck` renders a template.
  - verdict: unverifiable | checked_at: a2d7967d9 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: no processor allowance is computed in the main sources; read at the outline
- OBSERVED: `RoundClosing.verdict` judges the verdicts it is handed and knows no expected task.
  - verdict: corroborated | checked_at: e1cf2564b | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: RoundClosing.java:75-84; SelfReviewRoundTest.java:139
- OBSERVED: `SelfReviewRound.close` asks for no verdict unless the coverage is `reviewed`.
  - verdict: corroborated | checked_at: e1cf2564b | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: SelfReviewRound.java:406-407
- OBSERVED: `ReferenceClosure.names` never matches a name that begins with a slash.
  - verdict: corroborated | checked_at: e1cf2564b | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: ReferenceClosure.java:123-129
- OBSERVED: `GuardMatching.becameMember` takes a new member of the same name with an equal guard for the old one.
  - verdict: corroborated | checked_at: e1cf2564b | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: GuardMatching.java:248-257; ADR workflow-selfreview/002:73
- OBSERVED: `ReviewParticipationLog.read` answers an absent file with no entries, and `complete` is then true.
  - verdict: corroborated | checked_at: e1cf2564b | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: ReviewParticipationLog.java, read, complete; ReviewParticipationLogTest withoutLog
- OBSERVED: `ReviewRetrospective.REVIEWED` holds `PARTICIPATED_STALE`, and the deficit and the coverage use it.
  - verdict: corroborated | checked_at: e1cf2564b | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: ReviewRetrospective.java:68, deficit, coverage
- OBSERVED: Six inputs of `QualityInputs` are plain values without a reason for not being read.
  - verdict: corroborated | checked_at: e1cf2564b | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: QualityInputs.java, components codeReadings and detectedDomains; Usage, Footprint, Landing, Reviews.roster

## Expected Surface

- `pm-workflow/src/main/java/de/planmarshall/workflow/finalize/MutationStep.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/finalize/MutationStepTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/finalize/SurvivingMutant.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/finalize/SurvivingMutantsSection.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/finalize/SurvivingMutantsSectionTest.java`
- HYPOTHESIS: `pm-workflow/src/test/resources/generated-builder-refusal-exceptions.txt`
- `pm-workflow/src/main/java/de/planmarshall/workflow/sanity/MarkersStep.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/sanity/MarkersStepTest.java`
- `pm-core/src/main/java/de/planmarshall/core/buildsystem/BuildSystemRecord.java`
- `pm-core/src/main/java/de/planmarshall/core/buildsystem/BuildSystemRecordValidator.java`
- `pm-core/src/main/java/de/planmarshall/core/buildsystem/BuildSystemRecords.java`
- `pm-core/src/test/java/de/planmarshall/core/buildsystem/BuildSystemRecordValidatorTest.java`
- `pm-core/src/test/java/de/planmarshall/core/buildsystem/BuildSystemRecordsParityTest.java`
- `pm-core/src/test/java/de/planmarshall/core/buildsystem/BuildSystemCommandNamesTest.java`
- `pm-core/src/test/java/de/planmarshall/core/buildsystem/CommandNameLookupTest.java`
- `pm-core/doc/adr/core-buildsystem/004-the-command-names-a-project-gives-its-build-verbs.adoc`
- `doc/specification/domain-extensions/08-catalogue-records.adoc`
- `pm-core/src/main/resources/de/planmarshall/core/buildsystem/build-system-v1.schema.json`
- `pm-core/src/main/resources/catalogues/build-systems.json`
- `pm-core/src/test/java/de/planmarshall/core/config/ConfigFileKindPinTest.java`
- `pm-core/src/main/java/de/planmarshall/core/store/ProjectEnrolment.java`
- `pm-core/src/main/java/de/planmarshall/core/store/EnrolmentCodec.java`
- `pm-core/src/test/java/de/planmarshall/core/store/EnrolmentCodecTest.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/enrolment/EnrolmentPolicy.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/enrolment/EnrolmentPolicyTest.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/job/ArgumentCheck.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/job/ArgumentCheckTest.java`
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/job/JobRequest.java`
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/build/MutationReport.java`
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/build/MutationReportParsers.java`
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/build/PitReportParser.java`
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/build/MutationReportJsonParser.java`
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/build/PitReportParserTest.java`
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/build/MutationReportJsonParserTest.java`
- `pm-core/doc/developer/core-build.adoc`
- `pm-core/doc/developer/core-buildsystem.adoc`
- `pm-runtime/doc/developer/runtime-job.adoc`
- `pm-workflow/doc/developer/workflow-finalize.adoc`
- `pm-workflow/doc/developer/workflow-sanity.adoc`
- `pm-workflow/doc/adr/workflow-finalize/006-the-mutation-step-is-non-blocking-and-files-through-the-seam.adoc`
- `doc/specification/domain-extensions/06-configuration.adoc`
- `doc/specification/job-runtime/02-confinement-and-environment.adoc`
- `doc/implementation-watch/phase-workflows.adoc`
- `doc/plans/owed-outside.adoc`
- `pm-workflow/src/main/java/de/planmarshall/workflow/selfreview/RoundClosing.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/selfreview/SelfReviewRound.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/selfreview/ReferenceClosure.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/selfreview/Surfacer.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/selfreview/java/GuardMatching.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/selfreview/java/GuardConstructs.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/selfreview/SelfReviewRoundTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/selfreview/ReferenceClosureTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/selfreview/java/RemovedGuardDetectorTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/report/QualityInputs.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/report/QualityChain.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/report/ReviewRetrospective.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/report/UsageSection.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/report/FootprintSection.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/report/InstrumentCensus.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/report/QualityReportEngine.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/report/CorpusFold.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/report/QualityFixtures.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/report/QualityChainTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/report/ReviewRetrospectiveTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/report/UsageSectionTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/report/InstrumentCensusTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/report/QualityReportEngineTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/report/CorpusFoldTest.java`
- `pm-core/src/main/java/de/planmarshall/core/store/ReviewParticipationLog.java`
- `pm-core/src/test/java/de/planmarshall/core/store/ReviewParticipationLogTest.java`
- `pm-core/src/main/java/de/planmarshall/core/store/QualityReportStore.java`
- `pm-core/src/test/java/de/planmarshall/core/store/QualityReportStoreTest.java`
- `pm-core/src/main/resources/de/planmarshall/core/store/quality-report.schema.json`
- `pm-workflow/doc/developer/workflow-selfreview.adoc`
- `pm-workflow/doc/developer/workflow-report.adoc`
- `pm-core/doc/developer/core-store.adoc`
- `pm-workflow/doc/adr/workflow-selfreview/001-a-surfacer-reads-values-and-its-detectors-decide-its-reach.adoc`
- `pm-workflow/doc/adr/workflow-selfreview/002-a-guard-is-compared-by-kind-and-subject.adoc`
- `pm-workflow/doc/adr/workflow-selfreview/003-a-delta-round-starts-at-the-reviewed-head-and-never-closes.adoc`
- `pm-workflow/doc/adr/workflow-report/003-one-engine-derives-the-quality-report-of-a-plan-and-of-a-corpus.adoc`
- `pm-core/doc/adr/core-store/179-the-self-review-rounds-are-a-log-of-their-own.adoc`
- `pm-core/doc/adr/core-store/182-the-quality-report-lists-rows-and-the-figures-derived-from-them.adoc`
- `doc/specification/phase-workflows/05-finalize-review-metrics-descriptor.adoc`
- `doc/specification/domain-extensions/05-recipes-and-extension-points.adoc`
- `doc/specification/state-catalogue/04-plan-finalize-terminal.adoc`
- `doc/Traceability.adoc` [append]

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic: none by content.
- Overlaps: Job Runtime 02 and `runtime-job.adoc` with PLAN-CL-123 and PLAN-CL-127; `ArgumentCheck` and the enrolment with PLAN-CL-125, so one after the other; PLAN-AR-37 of `pm-mcp-core-architecture` has landed (#1376), and this spec was read again at `f2918a3c4`; `ArgumentCheck` and Domain Extensions 08 with PLAN-AR-41 there, which changes the check of the package manager and not the rendering; `ArgumentCheck` with `EnrolmentPolicy` and `EnrolmentCodec` with PLAN-AR-40 there: not beside it, the later one reads the record again; the pins with PLAN-CL-121, PLAN-CL-123 and PLAN-CL-125.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-124-the-mutation-step-in-the-form-of-the-tool.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
