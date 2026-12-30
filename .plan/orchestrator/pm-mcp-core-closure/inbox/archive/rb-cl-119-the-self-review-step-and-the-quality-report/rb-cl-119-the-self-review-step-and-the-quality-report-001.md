envelope_version=1
sender_type=plan
sender_id=rb-cl-119-the-self-review-step-and-the-quality-report
epic=pm-mcp-core-closure
kind=landing
created=2026-12-30T20:48:44Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-119-the-self-review-step-and-the-quality-report
epic=pm-mcp-core-closure
pr=#1369
merge_state=merged
cleanup_owed=false
deliverables_total=5
deliverables_done=5
total_tokens=unknown
harness=claude
model=claude-opus-5-6
effort=not-named
plugin_version=0.1.2361
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=1
review_body_findings_handled=1
sonar_open_new_issues=0
```

## Standing rules

Revision s6; R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R18, R19, R20, R24.

## Deliverables

* 1 to 3, #1341 (merged as a7a6be85a): the contract of a surfacer with the documentation detectors, the Java surfacer, and the round with its scope and closing.
* 4 and 5, #1369 (merged as e1cf2564b): the record, codec, store and digest sidecar of the quality report, the reader of the review participation, and the engine that derives the report of a plan or a corpus.
* Documentation: plan-marshall-documentation #315, merged as 8bd778097 (package table, four links to closed watch items removed).
* The specification, implementation watch, traceability, developer documentation and ADRs went into the two pull requests.

## Hypotheses

* The report engine needs nothing of `pm-runtime`: confirmed. `UsageAggregate` and `MetricsStore` are in `de.planmarshall.core.store`, and `UsageSection` imports no other usage type. The Enforcer keeps `pm-workflow` off `pm-runtime` as well.
* The OBSERVED claims held, with two corrections of the text the plan builds on: PM-WATCH-PHASE-50 spoke of one "score", and the reviewed tree is judged by any review that covers the merged head, not by the newest one.

## Findings

* CodeRabbit on #1341: eight reviews, 97 inline findings in 96 threads and one in a review body. The `review-gate` counts no body finding; the 1 above is my own count, and it was answered. Declined: 20, 32, 33 and the guide table; CodeRabbit withdrew 20, 32 and 33.
* CodeRabbit on #1369: three reviews with 17, six and one inline findings, 23 of the 24 fixed. Declined: to generate the lists of the schema from the enums at build time, because a schema is a pinned contract. CodeRabbit withdrew it.
* sonar_open_issues=0 on both pull requests, quality gate OK (new code covered 94.2 % and 97.9 %). No finding was dismissed.
* Sourcery, optional, refused the size of both (more than 2,500 changed lines).
* Readings by agents: fourteen of #1341 and fourteen of the report. Most of what the later ones found was in fixes of earlier findings.

## Builds

* #1341: `verify -Ppre-commit,coverage` green at 4697fba99; the `pm-core` integration tests green at 56a7e4c5b and in the checks of the head.
* #1369: the same build green at f76d54c37 (12,919 tests in `pm-core`, 10,299 in `pm-workflow`, 8,820 in `pm-runtime`; it changed no file); the `pm-core` integration tests green at 89e19a4b5 (24 of 24), after which nothing of `pm-core` changed, and in the checks of the head.
* Merge without a local build, by the rule of gate 6: 60b5f6909 (`main` with #1367, text of this skill only). The full build above came after it.

## Decisions taken without asking

* Two pull requests, because of the reviewers' limit of 100 files.
* The coverage of the quality report counts the steps that ran over all finding-filing steps of the window, with `admitted` beside it. Over the admitted ones alone, switching a gate off would raise it.
* The yield of the review step is split when the step or a reviewer that took part had two versions, in one plan or over a corpus. An enabled reviewer that never came, a person's comment and a different set of reviewers split nothing.
* The output of the engine is checked against its schema by the strict codec and the parity test of `pm-core`. `pm-workflow` runs no schema validator, since that would be a new dependency.
* `JavaTokens` moved to `workflow.finalize`, because #1361 forbids that package to name one above it.
* The rules of AsciiDoc for text shown as written, list continuation and `cols` follow Asciidoctor 2.0's own parser.
* Commits no reviewer saw as a whole: of #1341 1e801ed60, 9c526d919, 4697fba99 and the merge 78089764e; of #1369 what came after 3ca167b3f, the head of the third review (d7b539c6b to f76d54c37). An agent read these commits.
* Executor 0.1.2350 and lane 0.1.2360 at the start, now 0.1.2361 and 0.1.2365.

## Questions asked

None.

## Residue

* The limits ADR `workflow-selfreview/002` accepts: a reused old path, the catch of a lambda, a second member, delete and write anew, and equal guards of which one goes and the other comes back.
* The shape of the report on an unread participation: a silent review is not known then, and neither is its version (ADR `workflow-report/003`).
* The specification does not say when a round of a pull request ends. The report relies on a new round after each loop-back; a review that is triggered again within one round replaces the record of the earlier one, whose finding then reads as one without a review.
* A finding of a review that names neither its pull request nor its commit is compared with all reviews of the reviewer, so a contradiction can stay unnamed (ADR `workflow-report/003`).
* CodeRabbit keeps a learning on `ReviewRetrospective` that is outdated since 42acfd931 and says so itself in the thread. It stays until someone tells it to undo it.
* The pull request in plan-marshall-documentation was opened and merged with plain `gh`, because `ci` has no provider configured there.
* Owed outside, as the spec says: the unit text and routes of the step, the wiring of the ports and the operator command.
* Unstable tests: `JGitOperationsLeftoverTest.unstageReadsTheFileOfAnAssumedEntry` (`pm-provider-git`, not touched) failed once in CI at 20796b3eb and passed on the one rerun; the cause was not read. Another session reported `BuildLogBoundsTest.boundsTheUnparsedEvidenceCopyOfALogAtTheCap` as depending on its seed.
* The Maven run of #1341 on `main` was cancelled by the ledger merge #1368 right after it, and that one builds nothing. It was run again and is green with its deploy. The runs of #1369 on `main` (Maven build with deploy, integration tests, Scorecard) are green at e1cf2564b.
