# PLAN-CL-124: The mutation step in the form of the build tool

epic: pm-mcp-core-closure
workstream: WS-09-finalize-and-merge
lane: runbook
runner: land-spec

> Staged plan spec, one shippable unit of work, ready for the `/land-spec` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief. A later leftover on a similar location is added here while it is staged, up to eight deliverables (R22 item 3).

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file names, and repeat the revision and the rule ids in your landing message.

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R18, R19, R20, R24. (R10: a test holds a list of the specification as a literal; a changed section and that literal are changed together. "Tests first" in a deliverable means: every claim is proved by a test that fails first.)

Plan parameters:

- R06 developer documentation: `workflow-finalize.adoc` and `workflow-sanity.adoc` of `pm-workflow/doc/developer/`; `core-build.adoc` and `core-buildsystem.adoc` of `pm-core/doc/developer/`; `runtime-job.adoc`. ADRs: amend `workflow-finalize/006`; one in `core-build` for the report model and its two parsers; one in `core-buildsystem` for the changed record and the placeholders of a mutation template.
- **Read the skills first (R20).** Those the deliverables name; say in the first progress note which you read.

## Objective

The mutation step is built for Java and PIT alone: it asks with class names and knows a mutant by class and line. The specification now asks with changed files and line ranges and lets the build system's template and parser speak the language of the tool. This plan changes the request and the result, builds the rendering and the two report parsers, and ships the first template.

## Provenance

- Deliverable 6: the operator's decision of 2026-12-30 (`epic.md`, Decisions) on a question from the same analysis.
- Deliverable 5: the analysis of PLAN-CL-120 (`landings/PLAN-CL-120.md`), read at `614279637` on 2026-12-30.
- The message `tools-and-sandboxes-ingestion-2026-12-29-001` (pm-mcp-core #1356) on the specifications of pm-mcp-core #1355 (`c3bae9e28`) and plan-marshall-documentation #312 (`a8c512d`). Each point was compared with the code at `a2d7967d9` on 2026-12-30. It carries point 4. The message asks to look again at PLAN-CL-52 deliverable 3 and PLAN-CL-96 deliverable 3 before their emit: both have landed (#1038, #1098), so their rows in `owed-outside.adoc` are changed here. The watches are `PM-WATCH-PHASE-135` and `PM-WATCH-PHASE-138`.

## Deliverables

6 deliverables, one commit per concern, in this order.

1. **The step asks with changed lines and answers with files (tests first; `PM-WATCH-PHASE-135`).** (a) Verify first: re-read Phase Workflows 03 (_Mutation Step_) and 05 (_Pull-Request Body Sections_), Store Schemas 03 (_Finding Type_), `MutationStep`, `SurvivingMutant`, `SurvivingMutantsSection`, `ChangedLineSet`, ADR `workflow-finalize/006`. (b) The argument `changes` replaces `classes`: the sorted entries `<path>:<start>-<end>`, comma-separated; a path that is not printable ASCII or holds a comma or a colon, and a value over the bound of the port, are `not_derived` with the reason, and no job starts. (c) A surviving mutant has its file, line and mutator, the class where the report names one, and `reason`: `survived` or `no_coverage`. (d) What no mutant judged is told by the unit the report locates: a changed range where it gives line ranges, with no language server asked, and a changed method where it gives class and line. A range without a mutant is `no_mutant`. (e) An excluded mutant may name a comment or the status alone. (f) The findings carry `file_path`; the section of the pull request shows file and reason.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
2. **A record names its parser and a template takes the changes (tests first).** (a) Verify first: re-read Domain Extensions 06 (_Change Group of a `mutation` Template_) and 08 (_Build Systems_), Job Runtime 02 (_Server-only `mutation` verb_), `BuildSystemRecord` with validator, codec and schema, `ProjectEnrolment.Argv` with its codec, `EnrolmentPolicy`, `ArgumentCheck`. (b) The member `mutation_parser` with the ids `pit-xml` and `mutation-report-json`; a record with a `mutation` template and none is refused. (c) A template of `mutation` holds exactly one change group with exactly one of `{changed_classes}`, `{changed_ranges}` and `{changed_files}`; every other template holds none. One set of rules serves the record, the enrolment and the job. (d) The job renders the group from `changes` and the build map: a class name comes from the path below its source root. What cannot be rendered starts no job. (e) Such a template may also name `{job_dir}` and `{workers}`, which the server fills with the job's own directory and the number of processors the job may use; the specification gets the sentence. (f) `pm_build.command` and a worker cannot ask for the verb.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:java-security, pm-documents:ref-asciidoc
   - Persona: implementer
3. **Two parsers, one result (tests first; `PM-WATCH-PHASE-138`).** (a) Verify first: re-read Job Runtime 03 (_Native Mutation Report Parsers_, _Native Coverage Report Parsers_), `CoverageReportStream`, `CoverageXmlReader`, `StructuralLimits`, `CoverageParsers` as the pattern of a registry. (b) In `core.build` the parsers `pit-xml` and `mutation-report-json` read the report as a stream within the bounds of the coverage reports, XML without a DTD, and skip embedded source text. (c) The table of the specification decides each status; a timed-out mutant is no killed one. (d) A report that is missing, cut, older than the start of the job, or holds an unknown status or a mutant without an outcome is refused with the name of the format. (e) The report is read whatever the exit code; the exit alone never decides. (f) The result becomes the `MutationRun` of deliverable 1 through one conversion here.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:java-security, pm-documents:ref-asciidoc
   - Persona: implementer
4. **The Maven template, the four markers and the registers (tests first).** (a) Verify first: the options of PIT's Maven plugin in its own documentation, `MarkersStep`, Phase Workflows 09 (_`markers`_). (b) The shipped Maven record gets a `mutation` template that settles what the specification lists: no threshold, no failure without a mutant, no reuse of an earlier run, the workers, the XML report below the job's directory. npm, pyproject and Gradle get none, because the call has a name only the project knows; the project enrols one. (c) The marker list gets `nosemgrep` with its short form `nosem` as one item, `Stryker disable`, `@DoNotMutate`, `@CoverageIgnore` and `pragma: no mutate`. (d) `owed-outside.adoc`: the rows on the template and the parser of the mutation step go; those on the changed members, the caller and the binding name `changes`, the file and the reason. (e) The two watches say what is built.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
5. **What PLAN-CL-120 left at a tree its script sets up (tests first where code changes).** (a) Verify first: re-read Job Runtime 02 (_What else a new tree needs_, _What a worker still reads_), ADRs `runtime-job/042`, `046` and `047`, `TreeRequirements.hasBegun`, `TreeSetup.decide`, `SubprocessJobRunner.settleUnprepared`, `copyLog` and `isLeft`, `ExecutableCheck.projectScript`, `GitTreeRenewal.moveAside`, `JobConfinementComposer`. (b) A build that waited for a tree whose script or preparation failed never counts as work in that tree, also when the runtime ends between the copy of the log and the record: after the start the tree is created anew as before, and is not used half set up. The log alone no longer tells a job that ran from one that waited. (c) What stands in `.marshall/local/set-aside/` is closed to every worker: a tree moved there has lost its `.git` link, so a secret file git ignored in it, withheld until then, would be readable. The text of Job Runtime 02 and the guide say so. (d) A tree whose commit has no script at the enrolled path has none to run: it is used, and a `WARN` says so. One with another version of the script is refused as today; ADR `runtime-job/046` and the guide say that such a plan first takes the present base. (e) The real path of a tree is known before the admission lock is taken, so that no file system is asked under it, as ADR `runtime-job/042` promises. (f) Statements: Job Runtime 01 (_Job status_) no longer says that a job without a slot is `running` from its creation, since a short disk holds one; the Javadoc of `LONGEST_TERMINATION` counts the sweep of the tree or says that it does not; the Javadoc of `TREE_SET_ASIDE` names every cause; ADR `runtime-job/042` says that a group the recovery itself could not end is not noted either; the guide says that a repository with a filter driver cannot use `tree_setup` and why. (g) `owed-outside.adoc`: the proof with the real `pm-exec` that the script cannot write into the checkout, since the test here has a stand-in and is skipped without bubblewrap.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java-cui:cui-logging, pm-dev-java:java-security, pm-documents:ref-asciidoc
   - Persona: implementer

6. **The operator's own checkout keeps its `node_modules` (operator decision of 2026-12-30; tests first).** (a) Verify first: re-read ADR `runtime-job/045`, `TreePreparation.needOf`, `TreeRequirements`, the guide (_The Preparation of a Tree_), and npm's own documentation of `npm ci`, `npm link` and the file `node_modules/.package-lock.json`. (b) In the checkout the npm step `prepare` is due only when `node_modules` is missing or does not fit the lockfile. While it fits, no run starts there, also not at the first build after a start of the runtime. (c) It fits when what is installed has the versions the lockfile names; a package the operator linked by hand counts as fitting, and an optional package npm left out for this machine is no difference. A package without a lockfile is prepared only when `node_modules` is missing. What cannot be read or decided counts as not fitting. (d) A worktree the product creates is prepared as today. (e) The files are read before the admission lock is taken. (f) Statements: Job Runtime 02 (_Server-only `prepare` verb_) gets the sentence on the checkout; the guide no longer says "in a worktree and in the checkout alike"; ADR `runtime-job/045` is amended and names the cost: a damaged `node_modules` that still fits the lockfile is not noticed, and the operator deletes it by hand.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:** (1) a change of two files gives one argument in order, a path with a comma or an umlaut and a list over the bound start nothing; a survivor without coverage is filed with its reason, a changed range without a mutant is `no_mutant` with no member derived; the class name grammar is asked where classes are rendered and nowhere else; (2) each wrong template is refused at the record and at the enrolment by the same rule: no group, two groups, two placeholders, a change group in `verify`, a new placeholder in another verb; the three forms render from one change list, a file outside every source root starts no job when classes are asked; a worker's request for `mutation` is refused; (3) per parser, with a report recorded from a real run and named by its tool version: a red exit with a full report files its survivors, a red exit without one, an old, a cut and an unknown one are refused and never "all killed", a run without mutants is `no_mutant`; a DTD is refused and the source text is not held; (4) the Maven vector of a two-class change is compared element by element; each new marker is an item, `nosemgrep` is one and not two, and an accepted one is none; (5) a runtime that ends after the copy of the log and before the record finds the tree due for renewal at its start, and a build that really ran there still keeps it; the composed read set of a worker does not open a secret file of a tree set aside, and the file stays readable for the operator; a tree without the script starts its build with one `WARN`, one with another version is refused; a mount that does not answer, shown by a path whose resolution blocks, stops no start in another tree; no sentence named in deliverable 5 (f) contradicts the code any more; (6) in a checkout with a fitting `node_modules` the first build after a start of the runtime starts with no `prepare` job, and a package linked by hand is still a link afterwards; one `prepare` runs when `node_modules` is missing, when one version differs from the lockfile, and when the installed state cannot be read; a new worktree of the product gets its `prepare` as before.

## Standing Constraints

- **Runner (operator, 2026-12-22): the project skill `land-spec`** (`.claude/skills/land-spec/SKILL.md`), started by the operator on Fable; it replaces the runbook lane for this plan. "The lane" in this spec means that run, "the first progress note" its progress file, and "at outline" or "at refine" before the code that builds on the point is written. "One pull request" holds unless the 100-file limit of `land-spec` (Setup 1) forces a split. No deliverable is left out: where a "Done when" cannot be met as written, the run asks the operator before the merge; "reported as not built" applies only after the operator's answer.
- **The failing run (Orchestrator, 2026-12-23):** where this spec asks that a test fails at an older commit, the failing run is made at the merge base of the branch with `origin/main`. A behaviour that is already there is reported as held, with the test that shows it. No old commit is built.
- **Settled (Orchestrator, 2026-12-30):** `{job_dir}` and `{workers}` are added to a mutation template alone. The specification wants the report below the job's own directory and the workers from the job's allowance, but admits no placeholder that could say either; the local analysis of the same change has `{job_dir}` for the same need (~78 %). Only Maven gets a shipped template: its plugin is called by its coordinates, every other call rests on a name of the project (~75 %). The parsers and their result model stand in `core.build` beside the coverage parsers, because `pm-runtime` may not use `pm-workflow` and the job facts need them (~82 %). `nosem` is matched as a word (~80 %).
- **Settled for deliverable 5 (Orchestrator, 2026-12-30):** a tree without the script is used, because the script is a convenience of the project and no protection, and a refusal would stop every plan made before the script (~75 %). How `set-aside/` is closed, by the read set or by a place outside the project root, is decided at the outline; the operator must still find the files where the log line says (~80 %).
- **Decided by the operator (2026-12-30) for deliverable 6:** the runner prepares the operator's own checkout only when `node_modules` is missing or does not fit the lockfile.
- **Settled for deliverable 6 (Orchestrator, 2026-12-30):** a worktree the operator added outside `.marshall/local/worktrees/` is treated like the checkout, because `tree_setup` draws the same line (~75 %). A `prepare` the operator enrolled for another build system runs as today, since only npm's installed state can be compared (~80 %).
- **Operator decisions owed (R07):** none.
- Out of scope: the derivation of changed methods over `pm_lsp`, the calling unit and the binding of the ledger (`plan-marshall-mcp`, registered); a mutation tool as a dependency or plugin of this build.
- **Recorded reports:** the fixtures are reports of real runs of PIT and of Stryker over a small project made for it outside this repository, with the tool's version beside them. Where a run is not possible on the machine, the fixture is built from the tool's published format, says so, and the landing names it. No build of this repository downloads or runs such a tool.
- **A schema that changes under its version:** its pin becomes `Pin.changed(adr, digest)` in the `ConfigFileKindPinTest` of its module, and that ADR names the new digest; no line of `schema-first-digests.txt` changes (`CLAUDE.md`, Code Standards). A new schema adds its line.
- ADR rule: the next free number of each ADR directory at outline time (R11); never assume a number, and look at the open pull requests for one that takes it.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin. No `catch` of `Exception` or `RuntimeException` in production code beyond the sites ADR 035 records; a cited line that moves is derived again. No test writes below the real home of the machine it runs on, and no test opens a document R10 names.
- Sonar issues are fixed in a pushed commit. The run dismisses none: a finding it holds to be wrong is put to the operator with its key and reason before the merge (`land-spec`, _Run on your own_; for this plan this replaces the dismissal clause of R18).
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit), `verify -Pcoverage` green. The builds of the gates run as `land-spec` says (Builds, Gates 1), the full `verify` at the head included and with no `--timeout`; targeted `-Dtest` and per-module runs serve the work between the gates and replace none. With the build server down a build runs in-process: one that outlasts the 600 s Bash bound is started in the background and its log read to the end.
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Claim Labels

- OBSERVED: `MutationStep` hands over the argument `classes`, a list of Java binary names.
  - verdict: corroborated | checked_at: a2d7967d9 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: MutationStep.java:84, startRequest
- OBSERVED: `SurvivingMutant` has a class, a line and a mutator, and no file and no reason.
  - verdict: corroborated | checked_at: a2d7967d9 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: SurvivingMutant.java:23
- OBSERVED: A mutation finding is filed without `file_path`.
  - verdict: corroborated | checked_at: a2d7967d9 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: MutationStep.java building(), :836
- OBSERVED: `BuildSystemRecord` has no mutation parser, and no shipped record has a `mutation` template, though the schema admits the verb.
  - verdict: corroborated | checked_at: 614279637 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: BuildSystemRecord.java:47; build-systems.json; build-system-v1.schema.json:89
- OBSERVED: A template knows literals and the module group; every placeholder but `{module}` is refused at three places, each with a check of its own.
  - verdict: corroborated | checked_at: 614279637 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: BuildSystemRecordValidator.java:361-376; EnrolmentPolicy.java:137-152; ArgumentCheck.java:187-200
- OBSERVED: The specification asks for a report below the job's directory and workers from the job's allowance, and its closed set of placeholders has neither.
  - verdict: corroborated | checked_at: a2d7967d9 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: job-runtime/02:382; domain-extensions/06 mutation-change-group
- OBSERVED: `MarkersStep.MARKERS` holds none of the new markers.
  - verdict: corroborated | checked_at: a2d7967d9 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: MarkersStep.java:46-49
- OBSERVED: PLAN-CL-52 and PLAN-CL-96 have landed; the message takes them for staged.
  - verdict: corroborated | checked_at: a2d7967d9 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: queue/archive/PLAN-CL-52.json, PLAN-CL-96.json; #1038, #1098
- HYPOTHESIS: the job's own directory and its processor allowance are known where `ArgumentCheck` renders a template.
  - verdict: unverifiable | checked_at: a2d7967d9 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: no processor allowance is computed in the main sources; read at the outline
- OBSERVED: `copyLog` gives a waiting build a log before its record is written, and `hasBegun` takes a log for proof of a process.
  - verdict: corroborated | checked_at: 614279637 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: SubprocessJobRunner.java:2047-2060; TreeRequirements.java:285-292
- OBSERVED: A tree moved to `.marshall/local/set-aside/` loses its `.git` link, and nothing in the main sources names that directory for a worker's read set.
  - verdict: corroborated | checked_at: 614279637 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: GitTreeRenewal.java:335-343; no other hit in pm-*/src/main
- OBSERVED: The digest of a project script is read in the job's working directory.
  - verdict: corroborated | checked_at: 614279637 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: ExecutableCheck.java:94
- OBSERVED: `isLeft` resolves the real path of the tree while it holds the admission lock.
  - verdict: corroborated | checked_at: 614279637 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: SubprocessJobRunner.java:2164-2176; OccupiedTrees.java:182
- OBSERVED: `needOf` makes no difference between a checkout and a worktree, and what was prepared is held in memory alone, so each start of the runtime prepares the checkout again.
  - verdict: corroborated | checked_at: 6e1fbab64 | by: pm-mcp-core-closure/handle-open | rescoped: n/a | evidence: TreePreparation.java:185-190, class Javadoc; runtime-job.adoc:217-220
- HYPOTHESIS: `node_modules/.package-lock.json` names the installed versions and marks a package linked by hand, so that it can be compared with the lockfile.
  - verdict: unverifiable | checked_at: 6e1fbab64 | by: pm-mcp-core-closure/handle-open | rescoped: n/a | evidence: npm's behaviour, not in this repository; read at the outline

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
- `doc/Traceability.adoc` [append]
- `pm-runtime/src/main/java/de/planmarshall/runtime/job/SubprocessJobRunner.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/job/TreeRequirements.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/job/TreeSetup.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/job/TreePreparation.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/job/TreePreparationTest.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/job/PreparedBuildTest.java`
- `pm-runtime/doc/adr/runtime-job/045-the-runner-prepares-a-tree-before-its-first-build.adoc`
- `pm-runtime/src/main/java/de/planmarshall/runtime/job/OccupiedTrees.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/job/TerminationProtocol.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/job/ExecutableCheck.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/job/JobConfinementComposer.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/job/TreeSetupJobTest.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/job/OccupiedTreesTest.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/job/ExecutableCheckTest.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/job/JobConfinementComposerTest.java`
- `pm-providers/pm-provider-git/src/main/java/de/planmarshall/provider/git/GitTreeRenewal.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/log/RuntimeLogMessages.java`
- `pm-runtime/doc/adr/runtime-job/042-a-process-that-outlives-sigkill-occupies-its-tree.adoc`
- `pm-runtime/doc/adr/runtime-job/046-a-project-script-sets-a-new-tree-up.adoc`
- `doc/specification/job-runtime/01-pipeline-and-subprocesses.adoc`
- `doc/adr/035-the-generic-catch-sweep-narrows-or-records-every-site.adoc`

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic: none by content.
- Overlaps: `SubprocessJobRunner` with PLAN-CL-121; `ExecutableCheck` and `JobConfinementComposer` with PLAN-CL-125; Job Runtime 01 and 02 with PLAN-CL-123; `BuildSystemRecord` with validator, schema and catalogue and `ArgumentCheck` with PLAN-AR-37 of `pm-mcp-core-architecture`, and `ArgumentCheck` with `EnrolmentPolicy` with PLAN-AR-38: not beside either, the later one reads the record again; `EnrolmentCodec` and the pins with PLAN-CL-122; the pins with PLAN-CL-121, PLAN-CL-123 and PLAN-CL-125; `workflow-finalize.adoc` and the registers with the running PLAN-CL-119.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-124-the-mutation-step-in-the-form-of-the-tool.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
