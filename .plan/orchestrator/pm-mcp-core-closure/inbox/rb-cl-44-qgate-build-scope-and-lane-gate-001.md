envelope_version=1
sender_type=plan
sender_id=rb-cl-44-qgate-build-scope-and-lane-gate
epic=pm-mcp-core-closure
kind=landing
created=2026-12-23T03:17:42Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-44-qgate-build-scope-and-lane-gate
epic=pm-mcp-core-closure
pr=#1185
merge_state=merged
cleanup_owed=false
deliverables_total=6
deliverables_done=6
total_tokens=unknown
harness=claude
model=claude-fable-5-2
effort=none named in the call
plugin_version=0.1.2311
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=4
review_body_findings_handled=4
sonar_open_new_issues=0
```

# Landing PLAN-CL-44: qgate-build-scope-and-lane-gate

Merged as `341eb5d7a` (#1185) through the merge queue. Run by `/land-spec` on `claude-fable-5-2`; executor 0.1.2311
against lane 0.1.2313 (allowed skew, last number only).

## Standing rules

Revision s6 (2026-12-22). Rules the spec lists: R02, R05, R06, R07, R08, R10, R11, R12, R13, R15, R19, R20.

## Deliverables

All six are built in one pull request, #1185. All of it is pure decision logic; no state calls it yet.

1. **Q-Gate bypass and filing**: `workflow.classification.QgateBypass` (one deliverable, at most three files, type
   bug_fix, tech_debt or verification; audit record `phase-3-outline:qgate-bypass`). `PlanQGateVerdict` files its
   mechanical findings as source `qgate` with their phase through the port `FindingFiler`, ids from a supplier.
2. **Realized composition and verification scope**: `PlanInstanceComposer.composeRealized`,
   `PlanFacts.withRealizedFootprint`, `VerificationScope`, port `BuildMapRouting`.
3. **Deliverable build scope, second derivation, packing**: `DeliverableBuildScope`; `TaskDescriptionSubmission`
   derives again and packs envelopes from handed-in values; `TaskRevision` derives again.
4. **Light gate**: `LightGate` (cap 25, band 8, `neighbours_indeterminate`, ratchet), port `FileNeighbourSource`.
5. **Tie rule and documents**: `DomainTieRule`, port `DomainDetectionPort`; guides of seven packages, ADRs
   workflow-plan/042 to 046 and core-spi/026, Traceability PM-WF-10, 11, 14, 16, the plan files.
6. **Derivation rules**: `VerificationDerivation.Derived` carries `unverified`; `TaskDerivation` flags a partly claimed
   deliverable, refuses an all-unclaimed one and a task without a required criterion; the amend and the Q-Gate apply
   the same rule.

Met by form, as the pull request says: the "double of the footprint resolver" is an EasyMock double of
`WorktreeGitRead` under the real static resolver; "a declared delete widens nothing" holds because the function takes
no declared intent; "the tie asks no question" is structural; the filing runs into a port, no ledger append runs here.

Fail-first evidence is at the branch base `4d77f4121`, not at `820d9a5c`: the tests name types that did not exist, so
the failing runs are test-compile failures (pm-core job `0715766b3c964cfda4183c5476abb0ae`, pm-workflow job
`d9f092f1928b462dacbd56fd137322fc`). The exemption of ended tasks in the Q-Gate failed as a test first (job
`1c0e39c9629d4b7389abce10b21a3b81`).

Package bookkeeping: `initial-lane-router` is `done` (file deleted, index row without link); tasks 3 and 4 of
`phase-sub-workflows` are removed. That file held no text on the mutation step, so nothing was there to keep.

## Hypotheses

- "`BuildMapRoute` carries path to module": **refuted**. `core/discovery/BuildMapRoute.java:26` is
  `record(glob, role)`. Under constraint H1 the routing is the port `BuildMapRouting`, declared here.
- The event `realized` and the composer's reading of the footprint: **held** by the composer, reported as held.
- `EnvelopeBudget.resolve` gives the precedence operator, role, harness, compiled: **held**.
- PLAN-AR-01/02/07/08, PLAN-CL-87 and PLAN-CL-43 have landed: **confirmed** at the head of `main`.

## Findings

- `sonar_open_issues`: 0 at head `98b2f512c`; quality gate OK, coverage on new code 97.8 %. The first analysis listed
  8 findings and the second 1 (`java:S1192`, `java:S6878`); all fixed, none dismissed.
- `review-gate` reported `review_body_findings_total: 0`; my own count of CodeRabbit's review body is 4 (three fixed,
  one already so). Nine threads: eight fixed, one answered as a stated limit (next point).
- **Open gap for a follow-up**: the declared paths of a deliverable reach the second derivation at `describe` only.
  The task record keeps the submitted `target_files` alone, so a revision and the Q-Gate do not flag again an
  unverified declared path the submission dropped. Closing it needs a member of the task record (schema change),
  which this plan could not make. Stated in the Workflow Plan guide.
- **No owner**: the composition of the event `plan` over the task list. `PlanInstanceComposer` takes no task list;
  neither PLAN-CL-87 nor this plan builds it. Recorded under Unowned in `doc/plans/owed-outside.adoc`.
- **Owed to `plan-marshall-mcp`** (three lines in `owed-outside.adoc`): the adapters of `BuildMapRouting`,
  `FileNeighbourSource` and `DomainDetectionPort`; the callers in the states (`execute.verify-sweep`,
  `execute.deliverable-build`, `plan.describe-tasks`, `plan.revise-tasks`, `plan.qgate`) with the persistence of
  their results, the filer binding and the audit and decision-log appends; reading `envelope_budget_tokens` through
  PLAN-CL-86's resolver. What only the real readers prove is listed there.
- **Owed to the documentation**: `doc/requirements/15-extensions-and-recipes.adoc` still links watch item
  PM-WATCH-PHASE-66, which therefore stays; the roadmap text on the Phase 4 remainder (line in `owed-outside.adoc`).
- **Two flaky tests outside this plan**, each failed once and passed on the rerun:
  `LessonOperatorActsTest.editedLessonAccepted` (pm-core; its generated edit can equal the original) in a local
  `verify`, and `SpeechTranscriptionTest.interruptedWaitRemovesStderrFile` (pm-runtime; timing) in the first
  merge-queue build (run 51231477722), which dropped the pull request from the queue. Neither is fixed here.
- Sourcery declined the pull request for its size (over 2,500 changed lines); it is optional.

## Decisions taken without asking

- Light gate trigger precedence: `neighbours_indeterminate`, then `budget_cap`, then `budget_band`.
- The second derivation adds commands to a task and removes none.
- Unknown deletions (a footprint from the persisted capture, `deletedPaths` null) decide `indeterminate`; a copy
  widens like a rename.
- A `removed` or `infeasible` task needs no criterion and is read by no per-task check of the Q-Gate.
- `PlanQGateVerdict.evaluate(tasks, findings)` stays as a bundle-only overload for PLAN-CL-43's `RevisionGuards`;
  PLAN-CL-43's `ReplanFixtures` tasks got a criterion.
- `PlanTaskWriter` changed although the spec's surface does not name it (the amend rule of deliverable 6).
- The Q-Gate has its own port `FindingFiler` instead of reusing `MutationStep.FindingFiler` (ADR workflow-plan/044).
- Watch item PM-WATCH-PHASE-66 kept and reworded, after first deleting it: a test covers half of its guard.
- The normative specification text was not condensed; one stale pointer in it was corrected.
- Re-enqueued after the queue dropped the pull request on the flaky `pm-runtime` test, without a change.
- Commits no reviewer saw (CodeRabbit reviewed `4c2f769`): `1b8be7bf0` (the review fixes), the merge `f8099fd41` of
  `main`, `98b2f512c` (gate rewrites).

## Questions asked

None.

## Residue

- The spec asks for failing runs "at `820d9a5c`"; a run at a commit that old was not made, the evidence is at the
  branch base. A spec should name the base of the run or accept the branch base.
- `review-gate` parses none of the findings in CodeRabbit's current review-body layout (0 of 4).
- `ci` has no verb that lists merge-group runs; the dropped queue entry was found with a read-only `gh run list`.
- `main` moved four times during the run, each move costing a full gate round of about 35 minutes.
