envelope_version=1
sender_type=plan
sender_id=rb-cl-12-epic-reactions
epic=pm-mcp-core-closure
kind=landing
created=2026-12-24T19:38:02Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-12-epic-reactions
epic=pm-mcp-core-closure
pr=#1222
merge_state=merged
cleanup_owed=false
deliverables_total=5
deliverables_done=5
total_tokens=unknown
harness=claude
model=claude-fable-5-2,claude-opus-5-6
effort=not-named
plugin_version=0.1.2311
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=6
review_body_findings_handled=6
sonar_open_new_issues=0
```

## Standing rules

Revision s6 (2026-12-22), read completely. Rules of the spec: R01, R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R18, R19, R20.
Executor 0.1.2311 against lane 0.1.2316: last number only, distance 5, continued.
The commits carry no `Co-Authored-By` trailer: an instruction of the session's harness forbade attribution lines, against `CLAUDE.md`.

## Deliverables

One pull request, #1222, merged as `e04964031`. Evidence per "Done when" is in its body.

1. Reconciliation: `EpicReconciliation`, `EpicNextWork` (`reconciled`), ADR workflow-epic/017.
2. Reaction on an ended plan: `EpicEndedPlanReaction`, ADR workflow-epic/018; package `epic-auto` closed.
3. Admission: an admitted row counts as running for the rest of its pass; `startFailed`; lifetime of the guarantees stated and tested.
4. The epic is told as the last step of each act, after its commit. The documentation change of PM-WF-15 was already merged (plan-marshall-documentation#246), so no pull request was opened there.
5. Recut report: nothing for an applied proposal; otherwise at least once, handed over before the last row write.

## Hypotheses

- Epic linkage from PLAN-CL-81's resolver: confirmed (`EpicLinkage.State`).
- Landing facts from PLAN-CL-81's store, derivation by the caller: confirmed (`LandingStore`).
- `FollowUpRecord` carries what a row needs: refuted, no declared surface. The caller hands it in; without it the follow-up stays a proposal (`surface_missing`).
- A new `PullRequestObservation`: refuted, `workflow.finalize.PullRequestObservation` exists and is reused.
- `LessonStore.retire` for the lesson: refuted, it refuses every claimed lesson. `endClaimApplied` is used.

## Findings

- R18 `sonar_open_issues`: 0 at the final head `5118ac59c`; quality gate OK, new coverage 97.6 %. The first read had one (`java:S135`), fixed.
- CodeRabbit reviewed `249b854`: 5 threads and 6 body findings (own count; `review-gate` reported 0 for the body). Threads: 4 led to a code change; the order of the recut report was kept, with the reason in its thread, and CodeRabbit leaves that finding marked as not addressed. Body: 4 fixed, 2 answered and moved to the owed-outside register.
- The self-review agent reported 14 findings: fixed or documented.
- Sourcery refused the pull request for its size (3,156 changed lines); optional.

## Decisions taken without asking

- Enqueued although `main` had moved: #1220 (13eaeb58f, 40 files, most in pm-workflow, three of them also changed here) arrived in the same call that enqueued, because the check and the enqueue were chained. Gates 1 and 3 to 5 were NOT repeated on that merge. The merge queue built the merged result (run 51636912204, success) before it merged.
- `verify -Pcoverage` last ran locally at `8ec5f625b`, not at the final head; the final head's coverage is Sonar's.
- Commits after CodeRabbit's one review: `524c7e1d8`, `8ec5f625b` (merge of main), `a7438f337`, `5118ac59c`. No full review covers them; CodeRabbit checked parts of the first and third in its thread replies.
- The body of #1222 names the builds of `8ec5f625b`; it was not updated for the last two commits (gate job dd10449300fc45418499ac5098a2a95e, then `verify` job 2a9c8db391ea401a8b66bba2eab7d90b, both green).
- Settings changes tell the epic through `ScopeTransaction.afterCommit`; "skipping held items" removed from Javadoc, ADR 005 and the specification part.
- `epic-auto` closed although watch items its Done When named still exist (below).

## Questions asked

None.

## Residue

- Watch items DISP-38, DISP-39, DISP-50, DISP-54, STORE-53 and STORE-55, named by the closed package `epic-auto`, still exist and need an owner.
- `epic.recut_applied` is no proof that the last row was written; a durable pending report needs a ledger member (specification first).
- A section of the epic specification has no owner member; an interrupted staging is recognised by its text.
- A `prerequisite` follow-up on its source's surface stays a proposal: admission knows no enforced prerequisite wait.
- A failed follow of a pause, a start or a settings change is told to the epic by nothing later.
- Holds `prerequisite_ended` are lifted by the operator only, also when the prerequisite ships later.
- In off mode an overlapping second row is reported both as launchable and as waiting for the overlap.
- Owed to the assembly (`doc/plans/owed-outside.adoc`): the reaction for each plan of `endsOwedAReaction`, `epic.commit-ledger` at start for a ledger left uncommitted, the expiry of a prerequisite wait.
- Runbook: a test whose imports are out of block order makes the pre-commit gate rewrite the whole source set (369 files here). The check of `origin/main` before the enqueue has to be a call of its own.
