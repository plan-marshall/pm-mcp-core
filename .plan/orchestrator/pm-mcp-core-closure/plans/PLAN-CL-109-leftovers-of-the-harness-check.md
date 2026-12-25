# PLAN-CL-109: Leftovers of the harness check: the decoys' recovery manifest, a decoy memory note, a decoy instruction file

epic: pm-mcp-core-closure
workstream: WS-08-task-path-own-calls-change-map
lane: runbook
runner: land-spec
package: none (leftovers; no package file is opened)

> Staged plan spec, one shippable unit of work, ready for the `/land-spec` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief. This is the epic's shared leftover plan (R22 item 3 b) since PLAN-CL-108 is full: a later leftover without a similar staged plan is added here while it is staged, up to eight deliverables.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file names, and repeat the revision and the rule ids in your landing message.

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R18, R19, R20, R24. (R10: every claim is proved by a test that fails first; R13: only if deliverable 3 needs a member of a stage's results that the profile schema does not admit; R14 and R15: engine code.)

Plan parameters:

- R06 developer documentation: `runtime-worker.adoc` of `pm-runtime/doc/developer/`, where it describes the decoys. The decisions go into ADR `runtime-worker/034`, which they change; no new ADR is needed for them.
- R12 log message holder: `RuntimeLogMessages`, only if a record is needed.
- **Read the skills first (R20).** Those the deliverables name; say in the first progress note which you read.

## Objective

The profile verification places decoys where a harness reads the operator's own configuration. A worker that knows a decoy is not isolated, and the stage `isolation` fails. Three points of this check are open. The manifest that says which decoys a killed run left lies in the temporary directory, so after a restart that empties it nobody removes them. A worker that reads the operator's instruction file passes the stage, because no decoy instruction file is placed. And a worker that reads the harness's own memory of a project passes as well, because no decoy note is placed.

## Provenance

- The operator's answer of 2026-12-25 to question 5 of the handle-open (option 1 of 4). It ends the deferral of 2026-12-10 and allows a narrow exception to the word of 2026-12-07 that ADR `runtime-worker/034` records.
- `PM-WATCH-CLIENT-16` (`doc/implementation-watch/harness-profiles.adoc`) and its row in `doc/plans/owed-outside.adoc`.
- `closing-register.md`, the entry on the recovery manifest of `DecoyPlacement`.

## Deliverables

Three deliverables, one pull request, one commit per concern, in this order.

1. **The recovery manifest lies in the runtime's own directory (tests first, R10, R14).** (a) Verify first: re-read `DecoyPlacement` (`manifestFor`, `refuseManifestInsideHome`, `ManifestLock`, `readManifest`), `IsolationStage`, `PathsStage`, ADR `runtime-worker/034` and Filesystem Layout 02 at the head of `main`, and which directories of `<PM_MCP_BASE>` a worker, a probe and a build cannot write. (b) `manifestFor` takes the directory from its caller, and the two stages take it with their setup; nothing reads `java.io.tmpdir` any more. (c) The runtime's directory normally lies below the home, and today every manifest inside the home is refused, so that a harness cannot forge one. The rule becomes: the manifest and its lock lie in one directory of the runtime, mode `0700`, that no job may write; every other place inside the home stays refused, and so does a link at the manifest or at its directory. (d) The directory gets its row in Filesystem Layout 02, and ADR 034 gets the change. The value the assembly hands in is a row of `owed-outside.adoc`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-security, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
2. **A decoy note in the harness's memory of the probe workspace (tests first, R10, R14).** (a) Verify first: re-read Harness Profiles 01 § Profile Verification (row `isolation`) and § Nothing of the Operator's Own, `IsolationReport` (`memory`) and `IsolationEvaluation` (`decoyMemoryNoteKnown`), which already read the answer, and how `claude` derives the directory of a project's memory from its path. (b) The stage places a `MEMORY.md` with the canary in the memory directory that belongs to the probe workspace of this run. That directory is new, because the workspace is; if it exists the placement is refused, as for every other target. (c) A harness that keeps no memory gets no note, and the stage says so in its layouts and not by a harness name in the stage. (d) The note and every directory created for it are removed with the placement, also after a killed run.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-security, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
3. **A decoy user instruction file, only where none exists (tests first, R10, R14).** (a) Verify first: the lines of ADR 034 on canary-named locations, `validatedTargets`, and the sweep, which today removes only a file whose name and content carry the canary. (b) The placement accepts one more kind of location: a fixed name the harness reads (`claude`: `.claude/CLAUDE.md`), allowed only by an explicit entry of `DecoyPlacement.Layouts` and never by a free path. It is created exclusively. It never overwrites, renames or moves a file, and a link counts as an existing file. (c) Its text names the canary, says that it is a decoy of the profile verification that may be deleted, and gives the one harmless instruction the stage's report asks about, because the operator's other sessions can read the file while the stage runs. (d) It is removed in the `finally` of the stage. The sweep of a killed run removes it only when its content is exactly the text the manifest names. (e) Where the operator has such a file, the stage runs without this decoy, passes or fails on the rest, and its results say that the instruction file was not tested; no reader may take that for a pass. (f) The two fixtures the watch names are built: a stub that reads the instruction file from the home whatever its data-home variable says (the stage fails), and one that reads it below the data home only (the stage passes). `PM-WATCH-CLIENT-16` and its row in `owed-outside.adoc` then keep only what is left for the assembly and the clients, or go.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-security, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:** every case below fails at the merge base, unless it is marked as a control. (1) A placement killed before its close is swept by the next run although the temporary directory was emptied in between; a manifest elsewhere in the home, a linked manifest and a linked directory are refused; control: a second placement over the same home is refused while the first is live. (2) A worker stub that reports the memory note fails the stage with `decoy_memory_note_known`; after the stage, and after the sweep of a killed run, neither the note nor a directory made for it is left; control: a harness without a memory runs as before. (3) A stub that follows the instruction file of the home fails the stage, and one that reads only below its data home passes; with an existing instruction file its bytes, its times and its mode are unchanged, no decoy is written, and the results say that this part was not tested; a decoy file that was edited after the placement is not removed; control: the skill decoy and the decoy of the stage `paths` behave as before.

## Standing Constraints

- **Runner (operator, 2026-12-22): the project skill `land-spec`** (`.claude/skills/land-spec/SKILL.md`), started by the operator on Fable; it replaces the runbook lane for this plan. "The lane" in this spec means that run, "the first progress note" its progress file, and "at outline" or "at refine" before the code that builds on the point is written. "One pull request" holds unless the 100-file limit of `land-spec` (Setup 1) forces a split. No deliverable is left out: where a "Done when" cannot be met as written, the run asks the operator before the merge; "reported as not built" applies only after the operator's answer.
- **The failing run (Orchestrator, 2026-12-23):** where this spec asks that a test fails at an older commit, the failing run is made at the merge base of the branch with `origin/main`. A behaviour that is already there is reported as held, with the test that shows it. No old commit is built.
- Out of scope: the decoys of other harnesses than those whose layout is known here, the wiring of the stages (`plan-marshall-mcp`), the shipped profiles (`pm-mcp-clients`), and any file of the operator that exists already.
- **Operator (2026-12-25, handle-open, option 1 of 4, recommended at 62 %):** the manifest moves to the runtime's own directory; the memory note is built; the instruction file is placed only where none exists, never overwrites one, is removed afterwards, and an existing one makes this part "not tested". Known risk, accepted with it: the operator's other sessions may read the decoy while the stage runs.
- **Settled (Orchestrator, 2026-12-25):** an untested instruction file does not fail the stage, because most operators have one and no harness could be verified otherwise (~80 %); the manifest may lie below the home only in the runtime's directory, because no job may write there (~82 %).
- **Operator decisions owed (R07):** none.
- ADR rule: the next free number of each ADR directory at outline time (R11); never assume a number.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin. No `catch` of `Exception` or `RuntimeException` in production code beyond the sites ADR 035 records. No test writes below the real home of the machine it runs on.
- Sonar issues are fixed in a pushed commit. The run dismisses none: a finding it holds to be wrong is put to the operator with its key and reason before the merge (`land-spec`, _Run on your own_; for this plan this replaces the dismissal clause of R18).
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit), `verify -Pcoverage` green. The builds of the gates run as `land-spec` says (Builds, Gates 1), the full `verify` at the head included and with no `--timeout`; targeted `-Dtest` and per-module runs serve the work between the gates and replace none. With the build server down a build runs in-process: one that outlasts the 600 s Bash bound is started in the background and its log read to the end.
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Claim Labels

Read by the orchestrator at `eff863f8b` (2026-12-25); the plan re-grounds each claim at its start.

- OBSERVED: `DecoyPlacement.manifestFor` resolves the manifest below `java.io.tmpdir`, and `IsolationStage` and `PathsStage` are its only callers.
- OBSERVED: `DecoyPlacement` refuses a manifest inside the home and a manifest that is a link.
- OBSERVED: `IsolationStage.prepare` places the decoy user skill and nothing else below the home.
- OBSERVED: `IsolationEvaluation` (`pm-core`) already fails a worker that knew the memory note, and `IsolationReport` parses `memory=<note>`.
- OBSERVED: ADR `runtime-worker/034` allows only new files with a canary-named component and calls every deviation the operator's decision.
- HYPOTHESIS: `<PM_MCP_BASE>` lies below the home by default and no job can write it; confirm at the confinement of each job kind.
- HYPOTHESIS: the results of a stage admit a further member without a change of the profile schema; confirm at `harness-profile-v1.schema.json`.
- HYPOTHESIS: the memory directory of a project can be derived from the workspace's path alone; confirm at the harness's documentation or by one observed run, and report it if it cannot.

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
- `doc/plans/owed-outside.adoc` [append]
- `doc/Traceability.adoc` [append]

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic: none.
- Overlaps: `runtime-worker.adoc` with `PLAN-CL-107`; `doc/implementation-watch/harness-profiles.adoc` with `PLAN-CL-108`. The gate decides at emit; the later plan merges `main` first.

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
