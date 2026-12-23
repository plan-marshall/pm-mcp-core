envelope_version=1
sender_type=plan
sender_id=rb-cl-101-shared-leftovers-six
epic=pm-mcp-core-closure
kind=landing
created=2026-12-23T00:25:27Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-101-shared-leftovers-six
epic=pm-mcp-core-closure
pr=#1167
merge_state=merged
cleanup_owed=false
deliverables_total=5
deliverables_done=5
total_tokens=unknown
harness=claude
model=claude-fable-5-2
effort=none named in the call
plugin_version=0.1.2311
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=7
review_body_findings_handled=7
sonar_open_new_issues=0
```

# Landing of PLAN-CL-101 (shared leftovers, six)

Pull request #1167, merged through the merge queue as `b848a6931` on 2026-12-23. Worktree removed, branch
`fix/cl-101-shared-leftovers-six` pruned locally and on the remote, main checkout at the merge commit.

## Standing rules

Revision s5. Rules the spec lists: R02 R05 R06 R07 R08 R10 R11 R12 R13 R14 R15 R19 R20 R24.

## Deliverables

The spec implemented is the ledger-worktree copy with five deliverables (`resolve`: `spec_source: ledger_worktree`,
`spec_differ: true`; the copy in the main checkout held two). All five in #1167.

1. Done. The three footprint test classes draw their data from generators (`CommitShaGenerator`, `RepoPathGenerator`
   in `WorkflowGenerators`); `PlanNeedsOperator.Records.status()` is the seam and
   `PlanNeedsOperatorTest.contributionsReadStatusOncePerCall` counts its reads. A second status read was seen to fail
   it. Stated in `workflow-plan.adoc`.
2. Done. Four owed rows for the six entry points of PLAN-CL-87; no row calls PLAN-CL-87 staged (merge `a4aa8658c`).
3. Done. `AdoptionWritePort` (retarget, base stamp and decision-log append in one transaction of the adapter);
   `MergeRefusalRouting.Decision.leaseReleased`; a retarget without its observed base head is refused. ADR
   `workflow-finalize/020`. See the question below for the control.
4. Done. `CiWaitObservation.QueueOutcome` / `QueueObservation` and the five-argument `mergeQueueWait`;
   `MergeSync.pushStepOut`; `PhaseExitCompletenessPropertyTest`. Watch remainders PHASE-18, -79, -83 restored;
   PHASE-78 and -45 stay deleted.
5. Done. `MergeMutexTest.concurrentUpdatesAreNotLost` and `generatedHolderRoundTrips`; two parity tests in
   `StepRecordSchemaParityTest`; `CompositeWaitEvaluatorTest.matrixIsTotal` from text tables;
   `CompositeWaitEvaluator.botStateTableEntries()` deleted; `released` documented in store schema 13.

## Hypotheses

- PLAN-CL-43 and PLAN-CL-47 as recipients of the owed entry points: confirmed for `ReferencesStore.write`
  (PLAN-CL-43 spec :76, :92); PLAN-CL-47 names the record but not `snapshot`. Both were running, not staged, and both
  merged while this plan ran; the rows say so.
- Premise corrected: deliverable 3 asks for a refusal that "leaves the lease held". State Catalogue 07
  (`finalize.merge-refused`) releases the lease on every `not_mergeable` refusal, on `head_moved` and on an enqueue.
  No refusal keeps it.

## Findings

- sonar_open_issues: 0 (issues and hotspots) at the head `ccccdaced`; quality gate OK, new coverage 99.1 %.
  One finding during the run (`java:S5778` in `MergeGateEntryTest`) was fixed in `bc0f60ef5`, none dismissed.
- Reviews: CodeRabbit twice (at `cea9a06ee`, five body findings; at `d217222de`, two). All seven fixed or
  answered in pull request comments. `review-gate` counted 0 body findings both times; the figure 7 is my own count.
  Sourcery (optional) did not review: monthly quota used.
- Gates at the merged head: `verify -Ppre-commit`, `verify`, `verify -Pcoverage` (23,629 tests each), integration
  tests of `pm-core` (21) and `pm-runtime` (60), all green; CI green.

## Decisions taken without asking

- Commits no reviewer saw (CodeRabbit is `review_complete_after_handling`; its last review is at `d217222de`):
  `2d65d6b6c` (the handling of its two findings), `c8fd6a447` (gate import order), and the merges of `main`
  `e1e0188f5` and `ccccdaced`.
- All builds ran in-process under `LC_ALL=C.UTF-8`: on this host's German locale two cases of
  `AsciidocLinkCheckerTest` fail on the routed build server, in `main` since #1090.
- The quality gate's rewrites of files this plan does not own are separate commits: `0f5b18697` (17 files of
  `pm-runtime`, `waitFor(Duration)`) and `e0afd0df3` (files that came with a merge of `main`).
- `main` moved five times during the gates; each time it was merged (not rebased, as the skill prescribes) and the
  full gate set run again. One conflict, in the PLAN-CL-47 row of `owed-outside.adoc`: `main`'s text kept, this
  plan's sentence on the record shipped with PLAN-CL-87 appended.
- The merge queue dropped the first enqueue: its Java 27 build got a 429 from Maven Central for the parent POM.
  Enqueued again at the same head; merged.
- `botStateTableEntries()` deleted instead of kept for the test; owed rows use `phase-sub-workflows` because
  `plan-footprint` is no package.

## Questions asked

1. The lease control of deliverable 3 cannot be met as written (see Hypotheses). Answer: accept
   `MergeRefusalRouting.returned()` (no merge act, `leaseReleased` false) as the control.
2. CI red at `42f8af68e` for a cause outside the change (`JGitOperationsTreeTest.largeBlobOnTheCommonDirectoryIsRefused`
   after `de.cuioss:git-core:0.1.0-SNAPSHOT` was published again on 2026-12-22 14:50 UTC). Answer: the fix is on
   `main`; bring it in and land.

## Residue

- `PathConfinement.canonicalizationFailure` classifies "name too long" from the operating system's message, so
  `AsciidocLinkCheckerTest` fails on a non-English host.
- Flaky on CI: `SpeechTranscriptionTest.interruptedWaitRemovesStderrFile` (Java 27 leg, an interrupt race), and
  Maven Central 429 for `cui-quarkus-parent` in three runs, one of them in the merge queue.
- A republished `git-core` SNAPSHOT turned every branch red for some hours; no pin guards against it.
- Owed to `plan-marshall-mcp` (rows written): the adapter of `AdoptionWritePort`, the lease release as its own
  machine-store transaction, and the sync after an adoption that the assembly must keep across an interruption
  (CodeRabbit's architecture finding).
- Notes of the reviewer agent left as they are: the adoption tests assert what the port's EasyMock answer wrote;
  the four-argument `mergeQueueWait` assumes `QUEUED`; state-id constants are duplicated across classes.
- For this runbook: with gates of about 80 minutes and a busy `main`, "merge and pass the gates again" repeated five
  times; `review-gate` parsed none of the seven body findings.
