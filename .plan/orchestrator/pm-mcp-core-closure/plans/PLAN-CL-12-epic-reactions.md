# PLAN-CL-12: How an epic reacts to its plans: reconciliation, ended plans and a restart

epic: pm-mcp-core-closure
workstream: WS-03-epic-engine
lane: runbook
package: epic-auto

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-CL-12-epic-reactions.md` and is queued as one row file, `queue/PLAN-CL-12.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R18, R19, R20. (R14 binds the reconciliation pass: a durable multi-step write.)

Plan parameters:

- R06 developer documentation: `pm-workflow/doc/developer/workflow-epic.adoc` (additive sections); ADR directory `pm-workflow/doc/adr/workflow-epic/`.
- R12: a log record only if a deliverable needs one; the holder is `WorkflowLogMessages`, each record documented in `doc/LogMessages.adoc`.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `junit-core`, `cui-testing`, `cui-logging`; say in the first progress note which you read.

## Objective

An epic reacts to every end of one of its plans in both automatic modes. This plan builds the engine half in `pm-workflow`: the reconciliation pass that gives every shipped row its landing and settles every `handed_back` row by the observation of its pull request (retiring the plan's lesson only on a merge at the plan's last recorded push), and the reaction on a landed plan and on a plan that ended without landing (with the staging of a re-plan's follow-up as an epic row). The recovery of a row whose plan was created but whose row was never set `running` is not built here: `PLAN-CL-82` deliverable 3's `EpicRowStartedReconciler` owns that start-crash recovery. The record of an overlap found while running no longer exists in the schemas; its surviving substance, the landing's overlap note, is a fact given to the landing analysis here.

## Provenance

- old PLAN-V2-38 D7 (reacting on a finished plan), reactions half: deliverables 1 and 2, with the fourth doc-review round's addition (`handed_back` rows observed through `ci.pr-observe`) in deliverable 1. The recut half of old 38 D7 (= old PLAN-V2-32 D5) is `PLAN-CL-10`'s `RecutEvaluation`, called from deliverable 2.
- old PLAN-V2-38 D6 (overlap found while running, recorded on both queue rows, reported `epic.overlap_found`): not carried in that shape. The member and the report kind were removed from the schemas (`RemovedSchemaMembersTest.java:245-320`); the specification now says the overlap is noted in the plan's landing record and handled by the landing analysis (Model Work § Staging-Time Surface Disjointness, item 5). The surviving half is the overlap facts of deliverable 2.
- old PLAN-V2-38 D9 (restart): the read-back, the single run of `epic.next-work` and "no row started twice" are tested in `PLAN-CL-08`'s deliverable 3; the row recovery after a crash between the plan's creation and the row's `running` is `PLAN-CL-82` deliverable 3's `EpicRowStartedReconciler` (Orchestrator, grilling pass 3, B-1), not this plan's.
- pkg `epic-auto` T5 (reacting on an ended plan) and T7 (a handed-back plan's pull request observed): deliverables 2 and 1; T6 (through) is `PLAN-CL-09`; the closing of the package `epic-auto` falls to the last of `PLAN-CL-08`, `PLAN-CL-09`, `PLAN-CL-12`.
- Watch PM-WATCH-DISP-37 (second half: the reconciliation of a handed-back plan), PM-WATCH-DISP-22 (a landing reaches the staged rows through the recut before they start) and PM-WATCH-DISP-53 (a detached child plan writes nothing to its terminal epic): tested here where the engine half exists.
- regr-G carry of `overlap_found`: closed as above.
- `PLAN-CL-43` deliverable 4, its waiting half (the staging of a re-plan's follow-up as a row of the plan's epic): deliverable 2 (Orchestrator (2026-12-11, grilling pass)).

## Deliverables

Two deliverables, one commit per concern, tests first (R10). Each re-reads its points at the head of `main` first and says in its progress note what it found.

1. **The reconciliation pass: shipped rows and handed-back rows (`reconciled`).** `EpicReconciliation` is the pass `epic.next-work` runs before it starts anything. Every row in `terminal.shipped` without a landing record is listed as `unlanded_shipped` (the count always stated, zero included) and gets its landing facts derived through an input the caller supplies. Every `handed_back` row that has a pull request is settled from one observation: merged with a `head_sha` equal to the plan's last recorded push (`branch_pushed_at`) makes the row `merged` with its landing facts and retires the plan's lesson `applied` in that step while the lesson is unclaimed or still claimed by that plan, calling `LessonStore` directly (`retire`; this deliverable is the single owner of the retirement of a handed-back plan's lesson, `PLAN-CL-60` does not build it); merged with another head makes the row `abandoned` and leaves the lesson `active`; closed makes it `abandoned`; a row without a pull request (`merge_outcome` `local_only` or `no_pr`) is `abandoned`; an open pull request leaves it `handed_back` and the lesson `active`. A pass that wrote a row or a landing fact ends `reconciled`, and one that wrote nothing does not. The mapping of every other plan outcome onto the row is `PLAN-CL-08` deliverable 4's one table in `EpicPlanFollow`, which this pass calls and does not repeat; this deliverable keeps only the settlement of a `handed_back` row above (B-4). The pull-request observation is a small value of this module that the assembly fills from `ci.pr-observe`. Documentation inside this deliverable: guide section, ADR, Traceability rows of PM-WF-15 and PM-WF-17 for this half, the watch item DISP-37 deleted where covered.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:javadoc
   - Persona: implementer
2. **The reaction on an ended plan.** `EpicEndedPlanReaction` runs in both modes on every end that reaches the epic's inbox. For a landed plan it records the landing and hands the landing analysis its facts: the landing's unplanned changes and, among them, those that overlap the declared surface of another non-terminal row that is not ordered with it (the overlap count of `PLAN-CL-07`), so the analysis can judge whether staged rows are re-ordered or re-cut; a proposal the analysis returns goes through `PLAN-CL-10`'s `RecutEvaluation`, applied without the review when it only re-orders or amends and otherwise waiting in the decomposition review. For a plan that ended without landing (cancelled, abandoned, handed back, aborted) every row that relies on it is held with the reason `prerequisite_ended` and the inbox record stays `pending` for the `coordinate` task, which raises the operator's decision (unit text, foreign); a held row is skipped by `epic.next-work` until the effective role set changes or the operator acts. A plan whose epic linkage is `detached` writes nothing to the terminal epic. The follow-up of a re-plan (`PLAN-CL-43` deliverable 4: a follow-up record of kind `split`, `deferred` or `prerequisite` for a plan of a live epic) is staged as a row of that epic under the epic lock: through `PLAN-CL-05`'s queue store (the row's `follow_up` member naming the plan it continues, placed last by `position`), under `PLAN-CL-07`'s staging check, and with its section through `PLAN-CL-10`'s `EpicSpec`; a follow-up whose row fails the check stays a recorded proposal and is reported, never written. Documentation: guide section, ADR, the package tasks closed, the watch items DISP-22 and DISP-53 handled.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:javadoc
   - Persona: implementer

**Done when:**
- Re-read first at the head of `main` (the drafting read `d9f4aa11`); drop what a merge since settled and name the commit.
- D1: a `handed_back` row whose pull request merged with the head of the last recorded push becomes `merged` with its lesson retired `applied`, and the lesson stays as it is when another plan claimed it; merged with another head, closed, and without a pull request each become `abandoned`; while the pull request is open the row stays `handed_back` and the lesson `active`, and a merge observed on the next pass settles row, landing facts and lesson in one step; a pass that wrote a row or a landing fact ends `reconciled` and one that wrote neither does not; a row of any other ended outcome takes the status `PLAN-CL-08`'s `EpicPlanFollow` table gives (called, not re-tabled: no second outcome table exists in this plan). Fails at `d9f4aa11` (no class exists), passes after (a failing run id).
- D2: a landing's re-order or amendment of staged rows applied after the checks pass and an added, dropped or re-scoped plan waiting for the review, in both modes; a plan ended without landing holding each dependant with `prerequisite_ended` and a row without that dependency untouched; the overlap facts name the plans and paths for an unordered overlap and none for an ordered one; a detached plan writes nothing (matched control: an orchestrated plan does); a re-plan's follow-up of each kind is staged as one row with `follow_up` set and the next `position`, and a follow-up whose surface overlaps an unordered row is refused and stays a proposal.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed), `verify -Pcoverage` and `verify` of `pm-workflow` green; the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`.
- **Sonar:** the open-finding read at the head (open new-code findings, issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

- **Out of scope:** the landing record's store and the epic linkage resolver (`PLAN-CL-81` deliverables 2 and 3, consumed here); the landing envelope schema and `emit-landing` (owed to `plan-marshall-mcp`); the landing analysis and `coordinate` tasks and their unit text; the derivation of landing facts from the plan's archive and git history (an input here); the observation `ci.pr-observe` itself (`PLAN-PV-02`); the plan acts (WS-04); the re-planning record and actions themselves (`PLAN-CL-43`); the recovery of a started plan's row after a crash between the plan's creation and the row's `running` (`PLAN-CL-82` deliverable 3, `EpicRowStartedReconciler`).
- **Owed outside:** the unit text of `epic.next-work`, `epic.analyze-landing`, `epic.ingest` and the entities `landing` and `coordinate`; the assembly's adapter from `ci.pr-observe` to this module's observation value; the decision the `coordinate` task raises for a plan that ended without landing.
- **Operator decisions still owed (R07):** none.
- Orchestrator (2026-12-11, grilling pass 3, B-1, ~80 %): deliverable 3 (`EpicRowRecovery`, its test, the `RESUME_DRIVE` owed note) is dropped; `PLAN-CL-82` deliverable 3's `EpicRowStartedReconciler` is the single owner of the start-crash epic-row recovery. This plan has two deliverables.
- Orchestrator (2026-12-11, grilling pass 3, G-3, ~85 %): deliverable 1 is the single owner of the retirement of a handed-back plan's lesson (its pull request merged at the last recorded push), calling `LessonStore` directly; `PLAN-CL-60` no longer builds it.
- Orchestrator (2026-12-11, grilling pass): the landing store and the linkage resolver are `PLAN-CL-81` deliverables 2 and 3 (hard edge); the staging of a re-plan's follow-up as an epic row (the waiting half of `PLAN-CL-43` deliverable 4) is this plan's, in deliverable 2.
- Operator (2026-12-11, grilling pass 2, H1): a wait on a sibling epic's plan holds an emit only where this plan's own code must call the operation or compile against what the sibling plan builds. The emit wait on `PLAN-PV-02` (`ci.pr-observe`) is dropped: the observation is this module's own value, filled by the assembly.
- Orchestrator (2026-12-11, grilling pass 4, B-4, ~75 %): `PLAN-CL-08` deliverable 4's `EpicPlanFollow` owns the whole plan-outcome-to-row-status table; deliverable 1 calls it and keeps only the settlement of a `handed_back` row by the pull-request observation.
- **ADR rule:** the next free number in `pm-workflow/doc/adr/workflow-epic/` at outline time and again before finalize (R11); never assume one.
- No new hand-written double; no dependency or plugin; no `pom.xml` edit; format versions stay 1; pre-1.0, no shim.
- Where the project analyses its pull requests with Sonar: an open finding is fixed in a pushed commit, or DISMISSED ONLY ON THE OPERATOR'S SELECTION through `plan-marshall:workflow-integration-sonar:sonar_rest transition`; a dismissal the run cannot transmit is a blocker.

## Claim Labels

At HEAD `d9f4aa11` (origin/main; its one change since `820d9a5c` is the epic header record, #847).

- OBSERVED: `LessonStore` has `claimedBy(planId)`, `retire(transaction, lessonId, retirement)` and `release(transaction, lessonId, planId)` — `pm-core/src/main/java/de/planmarshall/core/store/LessonStore.java:331, 431, 506`.
- OBSERVED: the plan status codec has the member `branch_pushed_at` — `pm-core/src/main/java/de/planmarshall/core/store/WorkflowStatusCodec.java:168`.
- OBSERVED: the queue row's `held` member carries `reason` and `at`, and its description names `prerequisite_ended` as a reason a row relies on an ended plan — `queue-row.schema.json` (`held`).
- OBSERVED: `landing-record.schema.json` references the landing envelope and no resource holds that schema; no class holds `landings.jsonl`, the landing analysis state, or the plan mailbox; `emit-landing` is owed outside (the old epic's register D3) — `pm-core/src/main/resources/de/planmarshall/core/store/landing-record.schema.json`, `doc/plans/epic-ledger-records.adoc:19`.
- OBSERVED: the landing envelope carries the plan's unplanned changes with their provenance — `doc/specification/phase-workflows/05-finalize-review-metrics-descriptor.adoc` (Waivers & Gaps, `## Unplanned Changes`); no overlap member exists.
- OBSERVED: no resolver of the epic linkage exists in the three modules.
- OBSERVED: no `ci.pr-observe` type exists in `pm-provider-ci` (`PLAN-PV-02`'s).
- HYPOTHESIS: the epic linkage (`orchestrated`, `detached`, `not_orchestrated`, `indeterminate`) is read from `PLAN-CL-81` deliverable 3's resolver — confirm its landed API against `doc/specification/store-schemas/02-workflow-state-store.adoc` § Origin and Epic Linkage (verify-at-outline).
- HYPOTHESIS: the landing facts of a shipped row are read from `PLAN-CL-81` deliverable 2's landing store, their derivation from the plan's archive and git history supplied by the caller — settle against that plan's landed code at the outline.
- HYPOTHESIS: `PLAN-CL-43`'s follow-up record (`FollowUpRecord`, name at its outline) carries what a staged row needs (the plan it continues, the surface, the section) — confirm against that plan's landed code (verify-at-outline); a missing member is reported, not invented.
- Verify-first clause: `PLAN-CL-05`'s row statuses, `PLAN-CL-06`'s inbox and `PLAN-CL-08`'s `EpicNextWork` and `EpicPlanFollow` are read at the head before the deliverables are scoped; a refutation loops back to re-scope.

## Expected Surface

Declared by file; new files marked.

- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/epic/EpicReconciliation.java` (new)
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/epic/EpicEndedPlanReaction.java` (new)
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/epic/PullRequestObservation.java` (new)
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/epic/EpicNextWork.java` — created by `PLAN-CL-08`, extended here (`reconciled`, `rows_impacted`, `message_pending`)
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/epic/EpicReconciliationTest.java` (new)
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/epic/EpicEndedPlanReactionTest.java` (new)
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/epic/EpicNextWorkTest.java` — created by `PLAN-CL-08`, extended here
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/log/WorkflowLogMessages.java` [append] — only if a deliverable needs a record
- OBSERVED: `doc/LogMessages.adoc` [append] — only with the line above
- OBSERVED: `pm-workflow/doc/developer/workflow-epic.adoc`
- HYPOTHESIS: `pm-workflow/doc/adr/workflow-epic/NNN-a-handed-back-row-is-settled-from-one-observation.adoc` (new; the number is the next free one at outline)
- OBSERVED: `doc/specification/model-work/08-epic-coordination.adoc`
- OBSERVED: `doc/implementation-watch/model-work.adoc`
- OBSERVED: `doc/plans/epic-auto.adoc`
- OBSERVED: `doc/plans/README.adoc` [append]
- OBSERVED: `doc/Traceability.adoc` [append]

Not surface (R19): the queue, inbox and register stores, `LessonStore` (called), `EpicPlanFollow` and its outcome table (`PLAN-CL-08`, called), the plan acts, `queue-row.schema.json`, `message-event.schema.json`.

## Dependencies and Sequencing

- Depends on: PLAN-CL-08, PLAN-CL-10, PLAN-CL-43, PLAN-CL-81
- Waits outside this epic: none. The pull-request observation is this module's own value (`PullRequestObservation`: `pr_state`, `head_sha`, `merge_commit_sha`, `observed_at`, the field set the specification of `ci.pr-observe` fixes), filled by the assembly; this plan neither calls `ci.pr-observe` (`PLAN-PV-02`) nor compiles against it, so no emit waits on it (H1).
- Sequencing note (orchestrator, 2026-12-11): the landing store and the epic linkage are PLAN-CL-81 deliverables 2 and 3; this plan needs their real behaviour and runs after that plan (hard edge, G4).
- Overlaps with: `PLAN-CL-08` and `PLAN-CL-09` (`EpicNextWork`, the guide, the specification part; deliverable 1 calls `PLAN-CL-08`'s `EpicPlanFollow` outcome table, B-4); `PLAN-CL-10` (calls its recut evaluation; shares `doc/implementation-watch/model-work.adoc`).
- The edge to `PLAN-CL-43` (re-planning) serves the follow-up staging of deliverable 2: its follow-up record must exist before the epic row is staged from it.
- Adjacent to: `PLAN-CL-17`/`PLAN-CL-16` (the operator's acts that end plans and are told by `PLAN-CL-08`); `PLAN-CL-82` (its `EpicRowStartedReconciler` recovers a started plan's row, leaving a row whose plan ended to this plan's reconciliation); `PLAN-CL-60` (no longer retires a handed-back plan's lesson; this plan does).

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-12-epic-reactions.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
