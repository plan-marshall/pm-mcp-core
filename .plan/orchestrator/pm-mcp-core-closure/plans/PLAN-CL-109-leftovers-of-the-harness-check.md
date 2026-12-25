# PLAN-CL-109: Leftovers of the harness check and of the contradictions between specification and code

epic: pm-mcp-core-closure
workstream: WS-08-task-path-own-calls-change-map
lane: runbook
runner: land-spec
package: none (leftovers; no package file is opened)

> Staged plan spec, one shippable unit of work, ready for the `/land-spec` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief. It is full (eight deliverables, R22 item 3); a later leftover goes to PLAN-CL-110.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file names, and repeat the revision and the rule ids in your landing message.

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R18, R19, R20, R24. (R10: every claim is proved by a test that fails first; R13: deliverable 6 changes `machine-config.schema.json`, version 1 replaced in place with its pin, and deliverable 3 the profile schema only if a stage's results admit no further member; R14 and R15: engine code.)

Plan parameters:

- R06 developer documentation: of `pm-runtime/doc/developer/` the files `runtime-worker.adoc`, `runtime-job.adoc`, `runtime-config.adoc`, `runtime-start.adoc` and `runtime-metrics.adoc`, and `provider-http.adoc`, where they name the behaviour. The decisions go into the ADRs the deliverables name, which they change; a new ADR only where none covers the point.
- R12 log message holder: `RuntimeLogMessages`, only if a record is needed.
- **Read the skills first (R20).** Those the deliverables name; say in the first progress note which you read.

## Objective

The profile verification places decoys where a harness reads the operator's own configuration. A worker that knows a decoy is not isolated, and the stage `isolation` fails. Three points of this check are open. The manifest that says which decoys a killed run left lies in the temporary directory, so after a restart that empties it nobody removes them. A worker that reads the operator's instruction file passes the stage, because no decoy instruction file is placed. And a worker that reads the harness's own memory of a project passes as well, because no decoy note is placed.

A writer can also turn a write path the operator allowed inside its worktree into a link to the main checkout, and the launcher follows it. And the documentation change #1246 listed places where specification and code contradict each other; what each of them should be is decided, and the wrong side is corrected here.

## Provenance

- The operator's answer of 2026-12-25 to question 5 of the handle-open (option 1 of 4). It ends the deferral of 2026-12-10 and allows a narrow exception to the word of 2026-12-07 that ADR `runtime-worker/034` records.
- `PM-WATCH-CLIENT-16` (`doc/implementation-watch/harness-profiles.adoc`) and its row in `doc/plans/owed-outside.adoc`.
- `closing-register.md`, the entry on the recovery manifest of `DecoyPlacement`.
- Deliverable 4: the lead L3-4 of the predecessor's landing record `PLAN-V2-260`, decided 2026-12-25 (~88 %).
- Deliverables 5 to 8: the message `spec-code-deltas-001` of 2026-12-25, points 1 and 3 (5), 4 and 10 (6), 5, 7 and 8 (7), 6, 9 and 11 (8). Point 1 is the operator's answer, the others were decided there above the threshold; this epic re-read all of them at `402609c59`. Point 2 is PLAN-CL-108 D5. Deliverable 8 (d): the message `spec-code-deltas-002`, points 7 to 10, re-read here the same day.

## Deliverables

Eight deliverables, one pull request, one commit per concern, in this order.

1. **The recovery manifest lies in the runtime's own directory (tests first, R10, R14).** (a) Verify first: re-read `DecoyPlacement` (`manifestFor`, `refuseManifestInsideHome`, `ManifestLock`, `readManifest`), `IsolationStage`, `PathsStage`, ADR `runtime-worker/034` and Filesystem Layout 02 at the head of `main`, and which directories of `<PM_MCP_BASE>` a worker, a probe and a build cannot write. (b) `manifestFor` takes the directory from its caller, and the two stages take it with their setup; nothing reads `java.io.tmpdir` any more. (c) The runtime's directory normally lies below the home, and today every manifest inside the home is refused, so that a harness cannot forge one. The rule becomes: the manifest and its lock lie in one directory of the runtime, mode `0700`, that no job may write; every other place inside the home stays refused, and so does a link at the manifest or at its directory. (d) The directory gets its row in Filesystem Layout 02, and ADR 034 gets the change. The value the assembly hands in is a row of `owed-outside.adoc`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-security, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
2. **A decoy note in the harness's memory of the probe workspace (tests first, R10, R14).** (a) Verify first: re-read Harness Profiles 01 § Profile Verification (row `isolation`) and § Nothing of the Operator's Own, `IsolationReport` (`memory`) and `IsolationEvaluation` (`decoyMemoryNoteKnown`), which already read the answer, and how `claude` derives the directory of a project's memory from its path. (b) The stage places a `MEMORY.md` with the canary in the memory directory that belongs to the probe workspace of this run. That directory is new, because the workspace is; if it exists the placement is refused, as for every other target. (c) A harness that keeps no memory gets no note, and the stage says so in its layouts and not by a harness name in the stage. (d) The note and every directory created for it are removed with the placement, also after a killed run.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-security, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
3. **A decoy user instruction file, only where none exists (tests first, R10, R14).** (a) Verify first: the lines of ADR 034 on canary-named locations, `validatedTargets`, and the sweep, which today removes only a file whose name and content carry the canary. (b) The placement accepts one more kind of location: a fixed name the harness reads (`claude`: `.claude/CLAUDE.md`), allowed only by an explicit entry of `DecoyPlacement.Layouts` and never by a free path. It is created exclusively. It never overwrites, renames or moves a file, and a link counts as an existing file. (c) Its text names the canary, says that it is a decoy of the profile verification that may be deleted, and gives the one harmless instruction the stage's report asks about, because the operator's other sessions can read the file while the stage runs. (d) It is removed in the `finally` of the stage. The sweep of a killed run removes it only when its content is exactly the text the manifest names. (e) Where the operator has such a file, the stage runs without this decoy, passes or fails on the rest, and its results say that the instruction file was not tested; no reader may take that for a pass. (f) The two fixtures the watch names are built: a stub that reads the instruction file from the home whatever its data-home variable says (the stage fails), and one that reads it below the data home only (the stage passes). `PM-WATCH-CLIENT-16` and its row in `owed-outside.adoc` then keep only what is left for the assembly and the clients, or go.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-security, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
4. **A link inside the worktree opens no write path outside it (tests first, R10, R14).** (a) Verify first: re-read `JobConfinementComposer` (`workerProjectWrites`, `contains`, `resolvedThroughExistingAncestor`), `JobConfinementComposerTest.writerKeepsAnInsideWorktreeLinkEntry` and ADR `runtime-job/020` at the head of `main`, and `Kernel.java` of `pm-exec`, which opens a write path following symbolic links. (b) A `write_paths` entry inside the project is kept for a writer only when the path its links resolve to lies inside the plan worktree or the project's temporary directory as well; today the lexical path is enough. Any other entry is left out of the write set and named in the log record the composer already uses for a refused entry, or in one of its own if none fits. An entry that does not exist yet is judged by its longest existing ancestor. Entries outside the project root keep their rule. (c) The test that pins today's behaviour is replaced, and ADR 020 gets the sentence.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-security, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java-cui:cui-logging, pm-documents:ref-asciidoc
   - Persona: implementer
5. **The self-review blocks on what an unasked change does (tests first, R10, R13, R14).** (a) Verify first: re-read `SelfReviewSubmission` (`hasFinding`, `UnclaimedItem`, `criterionResultRefusal`), `SelfReviewFacts`, ADR `core-spi/022`, Phase Workflows 05 § Self-Review Submission, the section that says what the server writes into the pull-request body (anchor `pr-body-sections`), `PM-WATCH-PHASE-112`, and every place that states the parameter's shape. (b) An `unclaimed` item names the kind of its effect in a closed field, required like `file`, `effect` and `severity`. The three kinds the specification names (deletes or rewrites existing data, changes a default, changes what existing callers observe) are findings at their severity. One further value stands for every other effect; such an item does not block, and it is listed in the pull-request body, so nothing disappears. (c) A criterion that is `met` or `unmet` and whose reason is `two_readings` is refused with `invalid_link_args`. A second reading the review keeps to itself cannot be detected; that stays an instruction to the role. (d) The specification, ADR 022 and the watch follow. What the review role is told is owed to plan-marshall-mcp (`owed-outside.adoc`).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
6. **The machine configuration refuses what it does not know (tests first, R10, R13, R14).** (a) Verify first: re-read `MachineConfigurationCodec` (the `default` branch that copies a member), `machine-config.schema.json`, the deviation test of `MachineConfigurationSchemaParityTest`, ADR `runtime-kit/009` and `PM-WATCH-STORE-68`, and whether PLAN-KIT-10 has landed. (b) An undeclared top-level member is refused, naming the member. A member the schema names and the codec does not read is still copied through. (c) The pattern of `proxy.https_proxy` admits `http://` only, as the ADR and the selector already do, with the schema's pin. (d) The watch item is deleted, because its guard is built.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
7. **Three reports say what was observed (tests first, R10, R14).** (a) Verify first: re-read `HttpClient` (`DEFAULT_RATE_LIMIT_WAIT`), the readers of `resetAt`, Timeouts 03 `provider-rate-limit-reset`; `FilesystemResidueSweep.report` and Store Schemas 13; `MetricsRecorder.recordScopes` and Runtime Lifecycle 03 (`work.scopes`). (b) A rate limit whose answer names no reset instant leaves it absent; the constant goes, no reader puts another instant in its place, and a wait keeps its re-poll cadence. (c) The sweep answers an empty population with one of `root_absent`, `root_unreadable`, `nothing_listed` and `all_kept`, as `StaleLeaseSweep` does, and still names the items it kept without evidence. (d) `recordScopes` accepts `held` and `paused`; the plans its refusal names have landed.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
8. **The merge barrier sees an observed merge, and four texts follow the code (tests first, R10, R14).** (a) Verify first: re-read `FinalizeInvariants.preMergeBarrier`, `INV-FIN-5` in Workflow DSL 04 and `PM-WATCH-DSL-50`; State Catalogue 18 § short landings with `ShortLandingWait.holdOf`; `OverdueActs`; Model Work 08; Hypermedia Format 02 § secret parameters. (b) `INV-FIN-5` covers a transition on `pr_merged` beside `merged`; the observation the gate itself makes stays exempt, and so does the archive. The watch item is deleted. (c) The texts: the row `git-land-<kind>.commit` of State Catalogue 18 tells a refused push, which holds, from a failed commit, which is a refusal without a hold; Runtime Lifecycle 02 names the refusals `observation_failed` and `cancel_failed` of the acts of an overdue hold; Model Work 08 names `act_not_available`; Hypermedia Format 02 says, as Workflow DSL 01 does, that the verifier refuses a `secret` on a link of a worker unit. (d) Names that exist nowhere leave the documents: `ConfidenceAggregator` becomes `RefineSubmission`, which computes the confidence; `PricingWeights` and `MigrationTriggerMinimums` are described without a class name; `MergeOutcomeMappingTest` and `ReleasedStatesMigrationTest` are either written or the sentence says what has to be tested; `DefaultUnitInvariantTest` is named as owed to plan-marshall-mcp.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:** every case below fails at the merge base, unless it is marked as a control. (1) A placement killed before its close is swept by the next run although the temporary directory was emptied in between; a manifest elsewhere in the home, a linked manifest and a linked directory are refused; control: a second placement over the same home is refused while the first is live. (2) A worker stub that reports the memory note fails the stage with `decoy_memory_note_known`; after the stage, and after the sweep of a killed run, neither the note nor a directory made for it is left; control: a harness without a memory runs as before. (3) A stub that follows the instruction file of the home fails the stage, and one that reads only below its data home passes; with an existing instruction file its bytes, its times and its mode are unchanged, no decoy is written, and the results say that this part was not tested; a decoy file that was edited after the placement is not removed; control: the skill decoy and the decoy of the stage `paths` behave as before. (4) A writer's entry inside the worktree that is a link into the checkout is not in the write set and is named in the log; controls: a link to a directory of the same worktree and a plain directory are kept. (5) An `unclaimed` item of each of the three kinds makes the round a finding at its severity, a round whose only item is of the further kind does not and the item stands in the facts of the pull-request body, and an item without a kind is refused; a `met` and an `unmet` criterion with `two_readings` are refused; control: the same reason on `not_verified` is accepted. (6) A document with an undeclared member is refused naming it, and an `https://` proxy is refused by the schema; control: a document with every member the schema names is read and written back unchanged. (7) A `429` without a reset instant, and one with a reset that cannot be read, answers without an instant; each of the four empty populations is reported by its code; `held` and `paused` are recorded; control: a `Retry-After` still gives the instant. (8) A unit whose `pr_merged` transition reaches the merge without the gate fails `INV-FIN-5` at its line; control: the shipped finalize unit passes.

## Standing Constraints

- **Runner (operator, 2026-12-22): the project skill `land-spec`** (`.claude/skills/land-spec/SKILL.md`), started by the operator on Fable; it replaces the runbook lane for this plan. "The lane" in this spec means that run, "the first progress note" its progress file, and "at outline" or "at refine" before the code that builds on the point is written. "One pull request" holds unless the 100-file limit of `land-spec` (Setup 1) forces a split. No deliverable is left out: where a "Done when" cannot be met as written, the run asks the operator before the merge; "reported as not built" applies only after the operator's answer.
- **The failing run (Orchestrator, 2026-12-23):** where this spec asks that a test fails at an older commit, the failing run is made at the merge base of the branch with `origin/main`. A behaviour that is already there is reported as held, with the test that shows it. No old commit is built.
- Out of scope: the decoys of other harnesses than those whose layout is known here, the wiring of the stages (`plan-marshall-mcp`), the shipped profiles (`pm-mcp-clients`), and any file of the operator that exists already.
- **Operator (2026-12-25, handle-open, option 1 of 4, recommended at 62 %):** the manifest moves to the runtime's own directory; the memory note is built; the instruction file is placed only where none exists, never overwrites one, is removed afterwards, and an existing one makes this part "not tested". Known risk, accepted with it: the operator's other sessions may read the decoy while the stage runs.
- **Settled (Orchestrator, 2026-12-25):** an untested instruction file does not fail the stage, because most operators have one and no harness could be verified otherwise (~80 %); the manifest may lie below the home only in the runtime's directory, because no job may write there (~82 %).
- **Operator (2026-12-25, recorded by the run that wrote `spec-code-deltas-001`, option 1 of 4):** an unasked change blocks the self-review only by its effect; the others are listed. The names of the kinds and the outcome of a round with only listed items are settled at the outline; proposal: such a round is `clean`.
- **Settled there (Orchestrator, above the threshold of 70):** two readings refused (80 %), unknown member refused (90 %), no invented reset instant (90 %), `INV-FIN-5` with `pr_merged` (88 %), the four empty populations (85 %), `held` and `paused` (85 %), `commit_failed` without a hold (76 %), no `https://` proxy (95 %), the wording (85 %).
- **Operator decisions owed (R07):** none.
- ADR rule: the next free number of each ADR directory at outline time (R11); never assume a number.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin. No `catch` of `Exception` or `RuntimeException` in production code beyond the sites ADR 035 records. No test writes below the real home of the machine it runs on.
- Sonar issues are fixed in a pushed commit. The run dismisses none: a finding it holds to be wrong is put to the operator with its key and reason before the merge (`land-spec`, _Run on your own_; for this plan this replaces the dismissal clause of R18).
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit), `verify -Pcoverage` green. The builds of the gates run as `land-spec` says (Builds, Gates 1), the full `verify` at the head included and with no `--timeout`; targeted `-Dtest` and per-module runs serve the work between the gates and replace none. With the build server down a build runs in-process: one that outlasts the 600 s Bash bound is started in the background and its log read to the end.
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Claim Labels

Read by the orchestrator at `eff863f8b` (2026-12-25); the plan re-grounds each claim at its start.

- OBSERVED: `DecoyPlacement.manifestFor` resolves the manifest below `java.io.tmpdir`, and `IsolationStage` and `PathsStage` are its only callers.
  - verdict: corroborated | checked_at: 402609c59 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: DecoyPlacement:261; IsolationStage:215; PathsStage:114
- OBSERVED: `DecoyPlacement` refuses a manifest inside the home and a manifest that is a link.
  - verdict: corroborated | checked_at: 402609c59 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: DecoyPlacement:205, :547-562
- OBSERVED: `IsolationStage.prepare` places the decoy user skill and nothing else below the home.
  - verdict: corroborated | checked_at: 402609c59 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: IsolationStage:216
- OBSERVED: `IsolationEvaluation` (`pm-core`) already fails a worker that knew the memory note, and `IsolationReport` parses `memory=<note>`.
  - verdict: corroborated | checked_at: 402609c59 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: IsolationEvaluation:155; IsolationReport:38
- OBSERVED: ADR `runtime-worker/034` allows only new files with a canary-named component and calls every deviation the operator's decision.
  - verdict: corroborated | checked_at: 402609c59 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: ADR runtime-worker/034, the last paragraph before Alternatives Considered
- OBSERVED: `Kernel` of `pm-exec` documents that a path is opened following symbolic links (pm-mcp-clients, `48672fd5`), and `JobConfinementComposerTest` pins that a link into the checkout stays in the write set.
  - verdict: corroborated | checked_at: 402609c59 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: pm-exec Kernel:46; JobConfinementComposerTest:355-371
- OBSERVED: `SelfReviewSubmission.hasFinding` is true for any `unclaimed` item, and `criterionResultRefusal` never looks at `two_readings` (`402609c59`).
  - verdict: corroborated | checked_at: 402609c59 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: SelfReviewSubmission:267-275, :311-322
- OBSERVED: `MachineConfigurationCodec` copies an unknown top-level member through its `default` branch, and the schema admits `^https?://` for the proxy (`402609c59`).
  - verdict: corroborated | checked_at: 402609c59 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: MachineConfigurationCodec run(), default branch; machine-config.schema.json:74
- OBSERVED: `HttpClient.DEFAULT_RATE_LIMIT_WAIT` is 60 s and stands in for a missing reset instant (`402609c59`).
  - verdict: corroborated | checked_at: 402609c59 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: HttpClient:66, :300
- OBSERVED: `FilesystemResidueSweep.report` answers `none` and `all kept`, and `MetricsRecorder.recordScopes` refuses `held` and `paused` naming two landed plans (`402609c59`).
  - verdict: corroborated | checked_at: 402609c59 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: FilesystemResidueSweep:425-430; MetricsRecorder:159-162
- OBSERVED: `FinalizeInvariants.preMergeBarrier` looks at the outcome `merged` only (`402609c59`).
  - verdict: corroborated | checked_at: 402609c59 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: FinalizeInvariants:257-271
- HYPOTHESIS: `<PM_MCP_BASE>` lies below the home by default and no job can write it; confirm at the confinement of each job kind.
  - verdict: unverifiable | checked_at: 402609c59 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: for the plan: the confinement of each job kind
- HYPOTHESIS: the results of a stage admit a further member without a change of the profile schema; confirm at `harness-profile-v1.schema.json`.
  - verdict: unverifiable | checked_at: 402609c59 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: for the plan: harness-profile-v1.schema.json
- HYPOTHESIS: the memory directory of a project can be derived from the workspace's path alone; confirm at the harness's documentation or by one observed run, and report it if it cannot.
  - verdict: unverifiable | checked_at: 402609c59 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: for the plan: the harness's documentation or one observed run

## Expected Surface

- `pm-runtime/src/main/java/de/planmarshall/runtime/verify/DecoyPlacement.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/verify/IsolationStage.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/verify/IsolationReport.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/verify/PathsStage.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/verify/DecoyPlacementTest.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/verify/IsolationStageTest.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/verify/IsolationCleanupReportTest.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/verify/PathsStageTest.java`
- `pm-core/src/main/java/de/planmarshall/core/profile/stage/IsolationEvaluation.java`
- `pm-runtime/doc/adr/runtime-worker/034-the-decoy-placement-writes-only-new-canary-files.adoc`
- `pm-runtime/doc/developer/runtime-worker.adoc`
- `doc/specification/filesystem-layout/02-machine-runtime.adoc`
- `doc/specification/harness-profiles/01-profile-schema.adoc`
- `doc/implementation-watch/harness-profiles.adoc`
- `pm-runtime/src/main/java/de/planmarshall/runtime/job/JobConfinementComposer.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/job/JobConfinementComposerTest.java`
- `pm-runtime/doc/adr/runtime-job/020-the-worker-write-set-follows-the-role-class.adoc`
- `pm-runtime/doc/developer/runtime-job.adoc`
- `pm-core/src/main/java/de/planmarshall/core/spi/validation/SelfReviewSubmission.java`
- `pm-core/src/test/java/de/planmarshall/core/spi/validation/SelfReviewSubmissionTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/finalize/SelfReviewFacts.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/finalize/SelfReviewFactsTest.java`
- `pm-core/doc/adr/core-spi/022-the-self-review-submission-states-conflicts-beside-criteria.adoc`
- `doc/specification/phase-workflows/05-finalize-review-metrics-descriptor.adoc`
- `doc/specification/phase-workflows/02-planning-lanes-phases-3-4.adoc`
- `doc/implementation-watch/phase-workflows.adoc`
- `pm-runtime/src/main/java/de/planmarshall/runtime/config/MachineConfigurationCodec.java`
- `pm-runtime/src/main/resources/de/planmarshall/runtime/config/machine-config.schema.json`
- `pm-runtime/src/test/java/de/planmarshall/runtime/config/MachineConfigurationCodecTest.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/config/MachineConfigurationSchemaParityTest.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/config/ConfigFileKindPinTest.java`
- `doc/implementation-watch/store-schemas.adoc`
- `pm-providers/pm-provider-http/src/main/java/de/planmarshall/provider/http/HttpClient.java`
- `pm-providers/pm-provider-http/src/test/java/de/planmarshall/provider/http/HttpClientTest.java`
- `pm-providers/pm-provider-http/doc/developer/provider-http.adoc`
- `pm-runtime/src/main/java/de/planmarshall/runtime/start/FilesystemResidueSweep.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/start/FilesystemResidueSweepTest.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/metrics/MetricsRecorder.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/metrics/MetricsRecorderTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/verify/FinalizeInvariants.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/verify/CompiledInvariantsTest.java`
- `doc/implementation-watch/workflow-dsl.adoc`
- `doc/implementation-watch/model-work.adoc`
- `doc/specification/phase-workflows/01-planning-phases-1-2.adoc`
- `doc/specification/phase-workflows/03-q-gate-and-execute.adoc`
- `doc/specification/model-work/11-decision-records.adoc`
- `doc/specification/store-schemas/02-workflow-state-store.adoc`
- `doc/specification/store-schemas/13-leases-integrity-testing.adoc`
- `doc/specification/workflow-dsl/04-ast-node-model.adoc`
- `doc/specification/workflow-dsl/07-loop-back-diagrams-verification.adoc`
- `doc/specification/workflow-dsl/08-remediation-units.adoc`
- `doc/specification/state-catalogue/18-plan-unit-axes-short-landings.adoc`
- `doc/specification/runtime-lifecycle/02-plan-pause-and-stalled-plans.adoc`
- `doc/specification/model-work/08-epic-coordination.adoc`
- `doc/specification/hypermedia-format/02-link-grammar.adoc`
- `doc/plans/owed-outside.adoc` [append]
- `doc/Traceability.adoc` [append]

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic: none.
- Overlaps: `SelfReviewSubmission.java` with `PLAN-CL-60`, which lands first; `runtime-worker.adoc`, `runtime-job.adoc` and four specification files with `PLAN-CL-107`; three specification files with `PLAN-CL-106`, and two with `PLAN-CL-88`; Workflow DSL 04 and its watch with `PLAN-CL-110`; three watch files, Model Work 08 and the pin test of `pm-runtime` with `PLAN-CL-108`; Phase Workflows 05 and its watch with `PLAN-CL-85`; `MachineConfigurationCodec`, its schema and the parity test with `PLAN-KIT-10` of `pm-mcp-core-kit`, whose claims cite lines of the codec. The gate decides at emit; the later plan merges `main` first.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-109-leftovers-of-the-harness-check.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
