envelope_version=1
sender_type=plan
sender_id=rb-cl-43-re-planning
epic=pm-mcp-core-closure
kind=landing
created=2026-12-22T22:52:05Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-43-re-planning
epic=pm-mcp-core-closure
pr=#1170
merge_state=merged
cleanup_owed=false
deliverables_total=8
deliverables_done=8
total_tokens=unknown
harness=claude
model=claude-fable-5-2
effort=not-named
plugin_version=0.1.2311
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=10
review_body_findings_handled=10
sonar_open_new_issues=0
```

# Landing PLAN-CL-43 — re-planning a running plan

Pull request #1170, merged through the merge queue as `86b024c71` (2026-12-22). Runner: `/land-spec`, one session,
no effort named in the call.

## Standing rules

Revision s5 (2026-12-17). Rules the spec lists: R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R19, R20.
R18 as the runbook applies it (Sonar read on the pull request only).

## Deliverables

All eight in the one pull request #1170 (89 files against `main` at the merge):

- D1 typed re-planning members of the status (`ReplanTrigger`, `ReplanRecord`, `FollowUpRecord`, `ReplanCodec`).
- D2 triggers (`ReplanTriggers`), D3 the unit (`ReplanUnit`, `ReplanDeclarations`), D4 actions and guards
  (`ReplanActions`, `RevisionGuards`, `PrerequisiteCycle`, `ReplanApply`), D5 budget and fallback
  (`LoopBackBudget.renewAll`, `fixSpent`/`retrySpent`), all in `de.planmarshall.workflow.engine` with declared ports.
- D6 decision-log tests, counter guard and ADRs; D7 the residue sweep of facts snapshots (`StoreResidueSweep`);
  D8 `ReferencesStore` reads the outline gate from the plan's status and narrows the re-derive entry.
- Documents: guides, ADRs core-store 142 (amended), 146–150, workflow-engine/034, runtime-start/036,
  `doc/Traceability.adoc`, watch items, `doc/plans/owed-outside.adoc`.

## Hypotheses

- Confirmed at base `69b8833f4`: `replan_pending`/`replans`/`follow_ups` were retained opaque
  (`WorkflowStatusCodec` members :242, retained :260); `Renewal` carries `replan_id` (`WorkflowStatus` :756).
- False premises, corrected in the work: "`WorkflowStatus` refuses null counters/amendments" (it defaults them to
  empty); "one append call per log per transaction" (the limit is on the log; `DecisionLogPort` now states that its
  implementation gathers the lines of a transaction and appends once); the schema's `chat` origin has no
  `chat_id`/`turn_id` although the specification prose names them (the byte-stable schema was followed).

## Findings

- `sonar_open_issues`: 0 open (issues and hotspots), `count_status: confirmed`, analysed revision = head
  `8f9bcd559`; quality gate OK, coverage of new code 94.8 %. 27 findings were raised on earlier heads and fixed,
  none dismissed.
- Review: CodeRabbit reviewed `54b772c74`: 12 inline threads (answered and resolved) and 10 body findings by my
  count (2 architecture, 8 low), each answered in a comment. `review-gate` reports 0 body findings (it parsed none),
  0 unresolved threads, `merge_allowed: true`. Sourcery refused the size (not a required reviewer).
- Own reviewer agent: 9 findings, 7 fixed, 1 false premise, 1 documented hole.
- Real defect found by a test: `PrerequisiteCycle` missed a cycle when the submitting plan was not in the running list.
- The first merge-queue run failed outside the change (Maven Central answered 429 on the parent POM); the second
  merged.
- CI was red on two heads through `JGitOperationsTreeTest.largeBlobOnTheCommonDirectoryIsRefused` of
  `pm-provider-git`, which a newer `de.cuioss:git-core` snapshot broke for every pull request; fixed on `main` by
  others. Locally the newer snapshot is not downloadable, so the failure could not be reproduced here.

## Decisions taken without asking

- Commits no reviewer saw: `5d935b059` (the review's fixes), `b176de9f9`, the merges `762f752ec` and `4ccee6851`,
  `39901cb0d`, `599995011`, `b44be9fd3`, `8f9bcd559`.
- Merge of `main` twice. Second merge: `PathConfinement.java` taken as `main` has it (PLAN-CL-47 fixed the same
  message-language defect), so my own fix of it is dropped; the decider-kind ADR renumbered 145 → 150 because `main`
  brought its own core-store 145; `UnplannedChanges` and `TaskSubmitVerificationTest` of PLAN-CL-47 adapted to
  `ReferencesStore.write` without the gate argument (the merge did not compile otherwise).
- Gate rewrites of foreign files (`ChangeLedgerRowStep`, six files of PLAN-CL-82) went into their own commits.
- At the final head the local builds were `verify -Ppre-commit` (green, no rewrite) and targeted tests;
  `verify -Pcoverage` and both integration-test builds last ran locally at `6d8e9d779`, at the head they are CI's
  runs and Sonar's coverage figure.
- Design: extra ports `GapPort` and `InstanceVersionPort`; the protected path is a value; a ceiling already judged
  takes the fallback with no `fallback_reason` (the schema's enum has no value for it); D7's orphan snapshot is
  removed only when older than `retention.workspace_rows_days` (the sub-agent's addition, accepted); watch items
  133/134 narrowed, not deleted.
- One operator question during the run (see below); after the answer the branch was brought up to date by merging
  `main`, not by a rebase, so that no force-push was needed.

## Questions asked

- One: how to proceed with the CI failure that came from `main` (`pm-provider-git`). Answer: the fix is on `main`,
  update and land.

## Residue

- Deep lane: after an outline-review `revise` no durable member of the status says the gate had passed; it needs a
  new status member (schema change), recorded in ADR core-store/142. CodeRabbit keeps that finding open.
- The whole revision is not bound to the accepted record (only action, re-entry and rationale are compared); a
  binding needs a digest member.
- Owed to the assembly `plan-marshall-mcp` (rows in `doc/plans/owed-outside.adoc`): the wiring of the states, the
  `DecisionLogPort` adapter that appends once per transaction, the durable `plan.revised` report, the real default
  unit text (the fixture `replan.pmwf` stays the toy unit).
- Follow-ups of a `wait_for_prerequisite` are not recorded as `FollowUpRecord`s.
- Foreign, pre-existing: the prose line numbers of ADR `doc/adr/035` for `GitConfigurationListing` are off by one;
  the duplicate ADR numbers of core-store (baseline 104, 121, 126, 131, 132, 133, 140).
- Runbook: a misplaced import (a non-static one inside the static block) makes the gate rewrite the import layout
  of a whole module (601 files), after which `CatchAuditAdrTest` fails on shifted line numbers; the learned build
  bound fell below the gate's duration after two fast failures and ended one run as `timeout`.
