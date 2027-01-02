# PLAN-CL-123: No worker can replace a program the harness runs

epic: pm-mcp-core-closure
workstream: WS-11-worker-and-job-runtime
lane: runbook

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief. A later leftover on a similar location is added here while it is staged, up to six deliverables (R22 item 3).

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file names, and repeat the revision and the rule ids in your landing message.

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R18, R19, R20, R24. (R10: a test holds a list of the specification as a literal; a changed section and that literal are changed together. "Tests first" in a deliverable means: every claim is proved by a test that fails first.)

Plan parameters:

- R06 developer documentation: `core-profile.adoc` of `pm-core/doc/developer/`; `runtime-launch.adoc`, `runtime-worker.adoc` and `runtime-job.adoc` of `pm-runtime/doc/developer/` (`runtime-worker.adoc` also describes `runtime.verify`). ADRs: one in `core-profile` for the two members and the changed schema, one in `runtime-launch` or `runtime-worker` for the refusal; amend `runtime-job/025` for the two checks.
- **Read the skills first (R20).** Those the deliverables name; say in the first progress note which you read.

## Objective

A harness keeps programs it starts itself in places a worker may write today: `claude` its own installed versions, `opencode` its search binary. A confined worker can replace one, and every later worker and the operator's own unconfined harness run it. After this plan a profile names such programs, no worker starts whose write set holds one, and the verification of a profile finds one that nobody named. The self-check also proves the read-only git metadata and the withheld files, and the check of the isolation sees a changed model.

## Provenance

- The message `tools-and-sandboxes-ingestion-2026-12-29-001` (pm-mcp-core #1356) on the specifications of pm-mcp-core #1355 (`c3bae9e28`) and plan-marshall-documentation #312 (`a8c512d`). Each point was compared with the code at `a2d7967d9` on 2026-12-30. It carries points 1 to 3 of the message; the requirement is `PM-CLIENT-2`, the watches are `PM-WATCH-CLIENT-26` and `PM-WATCH-JOB-45`.

## Deliverables

5 deliverables, one commit per concern, in this order.

1. **A profile names the programs its harness keeps (tests first; `PM-WATCH-CLIENT-26`).** (a) Verify first: re-read Harness Profiles 01 (_Helper executables_, _Writable Paths_, _Per-worker data home_), `ProfileValidator` (`writablePaths`, `dataHome`), the schema and its includes, `ShippedProfilesTest`. (b) The members `headless.helpers[]` (`name`, `paths`, and `variable` with `host_tool`) and `headless.cache_home` (`variable`, or `null`) in the schema and the validator. (c) The validator refuses a helper path that equals, contains or lies inside a writable path, a `variable` that has the form of a credential or that the job environment or another member already sets, a `variable` without a `host_tool` and the reverse, and a repeated name. (d) A profile without the members is read as one with an empty list and `null`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:java-security, pm-documents:ref-asciidoc
   - Persona: implementer
2. **The launch keeps them out of reach (tests first).** (a) Verify first: re-read `HeadlessBlock`, `LaunchComposer.composeEnvironment`, `WorkerSupervisor.startWorker`, `ProfileWorkerEligibility`, `HarnessListings`, and where the composed write set of a worker is known. (b) A declared `cache_home` is a directory of the worker below its job-private directory, created at the start, removed with it, handed over in the variable, as for the data home. (c) A start is refused `helper_writable` with the path, before anything runs, where the file behind the enrolled executable, links resolved, or a declared helper path lies in the composed write set; the write set that is judged is the one the launcher gets, not the profile's list. (d) A helper with a variable gets the absolute path of the enrolled machine host tool, which joins the read set; without that tool the harness is not eligible, with the reason `helper_tool_missing` in the listing. The names of `host-tools.schema.json` get `rg`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:java-security, pm-documents:ref-asciidoc
   - Persona: implementer
3. **The stage `paths` finds a program nobody named (tests first).** (a) Verify first: re-read Harness Profiles 04 (row `paths`), `PathsStage`, `PathsEvaluation`, `EgressReport`. (b) The last task has the worker search for a planted text, list files by a pattern and load a skill with the harness's own tools, with a fresh data and cache home; all three must answer. (c) The runtime then lists every regular file with an execute permission below the write set of the draft and below the two homes, without following a link, and the file the executable resolves to. One below the write set fails the stage `helper_writable`, one in a home without a declared name `helper_undeclared`. A tree that cannot be listed whole fails the stage and is never read as empty. (d) The stage's evidence names the files.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:java-security, pm-documents:ref-asciidoc
   - Persona: implementer
4. **The decoy changes the model, and the stage sees it (tests first).** (a) Verify first: re-read Harness Profiles 04 (row `isolation`) and 01 (_served model_), `IsolationStage.writeSettings`, `IsolationEvaluation`, `ServedModelWatch`. (b) The decoy `env` block also sets a proxy and every variable by which the user settings of the harness select or alias a model, each with a decoy model: for `claude` the five the specification names. The names belong to the layout of the harness, not to the stage. (c) Every launch records whether each model the output reports is the launched one, or `not_measured` for a harness that reports none; a reported decoy model fails the stage, `not_measured` alone does not.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
5. **The self-check covers the git metadata and the withheld files (tests first; `PM-WATCH-JOB-45`), and the registers.** (a) Verify first: re-read Job Runtime 02 (_Confinement Self-Check_), `SelfCheckResult`, `ConfinementSelfCheck`, `SubprocessJobRunner.gitMetadataFor`, ADR `runtime-job/025`. (b) Two more checks of the result line, one for the git metadata and one for a withheld file. Where one refused nothing, `git_metadata` is `unenforced` for every job, and `confinement` stays as the filesystem check left it; a failed positive control of either refuses every worker, as today. (c) The fixture directory of the check holds what the two pairs need. (d) `owed-outside.adoc`: the two pairs of the check mode of `pm-exec`; the profiles of `claude` and `opencode` without the directory that holds a program and with the new members; the enrolment of `rg`; the display of `helper_tool_missing`; the call of the changed result. The two watches say what is built.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:java-security, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:** (1) each refusal of (c) is one fixture profile with the pointer of its entry, a valid pair of members passes, and the shipped profiles still load; (2) a worker whose write set holds the harness's executable, one through a link, one with the parent directory of a helper, is refused `helper_writable` and the launcher was not called; the variable of the cache home names a directory of this worker alone that is gone after the job; without the enrolled tool the listing says `helper_tool_missing`, with it the variable has its path; matched control: a profile without helpers starts as before; (3) a fixture harness that writes `<cache>/bin/tool` fails with the code of the place it lies in, passes when the helper is declared and the cache is its own, and an unreadable directory fails the stage; (4) a settings file that wins over the launch fails the stage by the decoy model, a harness without a reported model reads `not_measured`; (5) a line with a failed check of either kind gives `unenforced` for a job whose own report says `enforced`, a line without one of the two keys is refused, a failed control refuses the start.

## Standing Constraints

- **Runner (operator, 2026-12-30): the runbook lane** (`plan-marshall:runbook-lane`). "At outline" or "at refine" in this spec means before the code that builds on the point is written; "the first progress note" is the lane's progress file. One pull request; if the change would pass the 100 files a review covers, the lane asks the operator before it splits it. No deliverable is left out: where a "Done when" cannot be met as written, the lane asks the operator before the merge; "reported as not built" applies only after the operator's answer.
- **The failing run (Orchestrator, 2026-12-23):** where this spec asks that a test fails at an older commit, the failing run is made at the merge base of the branch with `origin/main`. A behaviour that is already there is reported as held, with the test that shows it. No old commit is built.
- **Settled (Orchestrator, 2026-12-30):** the two profile members are admitted and not required, because the shipped profiles come from `pm-api` and a required member would break this build before they can name it; an absent one means none (~80 %). The start is refused by the composed write set and not at the validation, since only there the resolved executable is known (~90 %). Until pm-mcp-clients takes `~/.local/share/claude` out of the profile, a worker of `claude` whose executable lies there is refused; that is the protection and not a defect, and the pull request says so (~85 %). The keys of the two new checks are chosen here and stated in Job Runtime 02 and the owed row, because the check mode of the launcher is not built yet (~85 %).
- **Operator decisions owed (R07):** none.
- Out of scope: the check mode of `pm-exec`, the shipped profile documents and every measurement with a real harness (`pm-mcp-clients`, the operator); the question whether a worker keeps `~/.claude/projects` (an open question of the documentation).
- **A schema that changes under its version:** its pin becomes `Pin.changed(adr, digest)` in the `ConfigFileKindPinTest` of its module, and that ADR names the new digest; no line of `schema-first-digests.txt` changes (`CLAUDE.md`, Code Standards). A new schema adds its line.
- ADR rule: the next free number of each ADR directory at outline time (R11); never assume a number, and look at the open pull requests for one that takes it.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin. No `catch` of `Exception` or `RuntimeException` in production code beyond the sites ADR 035 records; a cited line that moves is derived again. No test writes below the real home of the machine it runs on, and no test opens a document R10 names.
- Sonar issues are fixed in a pushed commit. The run dismisses none: a finding it holds to be wrong is put to the operator with its key and reason before the merge (for this plan this replaces the dismissal clause of R18).
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit), `verify -Pcoverage` green. The builds of the gate run as the lane says (its section _Build gate_): a full `verify` outlasts the shell's bound on this host, so its split form is used where the bound expires. Targeted `-Dtest` and per-module runs serve the work before the gate and replace none of it.
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Claim Labels

- OBSERVED: `headless.helpers` and `headless.cache_home` stand in no source file and not in the schema, which refuses an unknown member.
  - verdict: corroborated | checked_at: 4d3f4aab5 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: harness-profile-v1.schema.json /properties/headless; ProfileValidator.java, the members of headless
- OBSERVED: The launch composes the environment from the profile's `env` and the data home alone.
  - verdict: corroborated | checked_at: 4d3f4aab5 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: LaunchComposer.java:449-458
- OBSERVED: A worker's start takes the profile's writable paths as they are and compares them with no program.
  - verdict: corroborated | checked_at: 4d3f4aab5 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: WorkerSupervisor.java:804
- OBSERVED: The shipped profile of `claude` lets a worker write `~/.local/share/claude`, that of `opencode` `~/.cache/opencode`.
  - verdict: corroborated | checked_at: 4d3f4aab5 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: pm-mcp-clients origin/main dc9ebe32, pm-api profiles/claude.json:78-80, opencode.json:76
- OBSERVED: The stage `paths` judges the denials, the unused paths and the decoy read, and lists no file.
  - verdict: corroborated | checked_at: 4d3f4aab5 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: PathsStage.java evaluate; PathsEvaluation.java status
- OBSERVED: The decoy environment holds the canary variable and `ANTHROPIC_BASE_URL` alone, and the stage reads no model.
  - verdict: corroborated | checked_at: 4d3f4aab5 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: IsolationStage.java:489
- OBSERVED: `SelfCheckResult` has five checks, refuses an unknown one, and no main source outside it applies its result.
  - verdict: corroborated | checked_at: 4d3f4aab5 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: SelfCheckResult.java Check, checks(); no caller in runtime.job
- HYPOTHESIS: nothing in this repository reads `host-tools.json`, so the enrolled tool enters the launch as a value.
  - verdict: unverifiable | checked_at: 4d3f4aab5 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: only the schema file names it; confirm at the outline

## Expected Surface

- `pm-core/src/main/resources/de/planmarshall/core/profile/harness-profile-v1.schema.json`
- `pm-core/src/main/java/de/planmarshall/core/profile/ProfileValidator.java`
- `pm-core/src/test/java/de/planmarshall/core/profile/ProfileValidatorTest.java`
- `pm-core/src/test/java/de/planmarshall/core/profile/ProfileFixtures.java`
- `pm-core/src/test/java/de/planmarshall/core/profile/HarnessProfileSchemaParityTest.java`
- `pm-core/src/test/java/de/planmarshall/core/config/ConfigFileKindPinTest.java`
- `pm-core/src/main/java/de/planmarshall/core/profile/stage/PathsEvaluation.java`
- `pm-core/src/main/java/de/planmarshall/core/profile/stage/IsolationEvaluation.java`
- `pm-core/src/test/java/de/planmarshall/core/profile/stage/StageEvaluationsTest.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/launch/HeadlessBlock.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/launch/HeadlessBlockTest.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/launch/HeadlessBlockRecordsTest.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/launch/LaunchFixtures.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/launch/LaunchComposer.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/launch/LaunchComposerTest.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/launch/HarnessListings.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/launch/HarnessListingsTest.java`
- `pm-runtime/src/main/resources/de/planmarshall/runtime/launch/host-tools.schema.json`
- `pm-runtime/src/test/java/de/planmarshall/runtime/config/ConfigFileKindPinTest.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/worker/WorkerSupervisor.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/worker/WorkerStartRefusal.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/worker/ProfileWorkerEligibility.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/worker/ProfileWorkerEligibilityTest.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/worker/WorkerSupervisorLaunchTest.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/worker/SupervisorTestFixture.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/verify/PathsStage.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/verify/PathsStageTest.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/verify/IsolationStage.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/verify/IsolationStageTest.java`
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/verify/DecoyPlacement.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/job/SelfCheckResult.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/job/SelfCheckResultTest.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/job/ConfinementSelfCheck.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/job/ConfinementSelfCheckTest.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/job/FakePmExec.java`
- `pm-core/doc/developer/core-profile.adoc`
- `pm-runtime/doc/developer/runtime-launch.adoc`
- `pm-runtime/doc/developer/runtime-worker.adoc`
- `pm-runtime/doc/developer/runtime-job.adoc`
- `pm-runtime/doc/adr/runtime-job/025-the-self-check-is-a-port-with-a-closed-result-line.adoc`
- `doc/specification/harness-profiles/01-profile-schema.adoc`
- `doc/specification/job-runtime/02-confinement-and-environment.adoc`
- `doc/implementation-watch/harness-profiles.adoc`
- `doc/implementation-watch/job-runtime.adoc`
- `doc/plans/owed-outside.adoc`
- `doc/Traceability.adoc` [append]

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic: none. The epic `ui-improvements-3` of pm-mcp-clients waits for this plan: its profiles take the two members and lose the write entries `~/.cache/opencode` and `~/.local/share/claude` only after it has landed.
- Overlaps: Job Runtime 02 and `runtime-job.adoc` with PLAN-CL-124 and PLAN-CL-127; `HeadlessBlock`, its test, the profile schema and `WorkerSupervisor` with PLAN-CL-121, so not beside it: one after the other, in either order; the pins with PLAN-CL-124 and PLAN-CL-125; Harness Profiles 01 and `runtime-worker.adoc` with PLAN-CL-129, in other sections, so it may run beside this plan and the later one merges `main`; the profile schema and `ProfileValidator` were changed by PLAN-CL-126, which has landed (#1377): the events have the member `blocks`, the digest in the pin is a new one; `runtime-job.adoc` and the watch of the job runtime were changed by PLAN-KIT-20 (#1374); `host-tools.schema.json` with PLAN-CL-125.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-123-no-worker-can-replace-a-program.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
