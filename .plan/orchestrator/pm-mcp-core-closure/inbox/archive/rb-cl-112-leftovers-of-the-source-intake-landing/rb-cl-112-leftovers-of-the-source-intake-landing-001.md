envelope_version=1
sender_type=plan
sender_id=rb-cl-112-leftovers-of-the-source-intake-landing
epic=pm-mcp-core-closure
kind=landing
created=2026-12-27T01:16:12Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-112-leftovers-of-the-source-intake-landing
epic=pm-mcp-core-closure
pr=#1277
merge_state=merged
cleanup_owed=false
deliverables_total=5
deliverables_done=5
total_tokens=unknown
harness=claude
model=claude-opus-5-6
effort=not-named
plugin_version=0.1.2339
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=6
review_body_findings_handled=6
sonar_open_new_issues=0
```

# Landing of PLAN-CL-112: leftovers of the source intake landing

Merged through the merge queue as `2d37849733e3472563b3a93a69ff537a5c69d3b2` (#1277, 79 files, +3478/-341). Worktree and branch are removed.

## Standing rules

Standing rules: s6 (2026-12-22), read completely. R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R18, R19, R20, R24.

## Deliverables

All in #1277. Each case of "Done when" was seen failing before its fix, the controls green; the table with the test names is in the body of the pull request.

1. **What enters a plan is what was judged.** `CreateScopeSequence` asks the gate's rule under the lock of the first write, before the plan's directory exists, and verifies the entry again before the commit. `SourceScreening.accept` takes the digest of the source that was shown.
2. **A renamed or linked file does not pass the hold.** The adapters answer `ChangedFile(path, oldPath, renamed)`; a rename without its old path makes the list a cut one. A path that is a directory of the instruction-file patterns, or one above a protected path, is flagged.
3. **The hold works once the plan exists.** `PlanSourceScreening` (re-check and accept over a plan, live or archived), with the new plan store `accepted-changes.json` (ADR workflow-screening/004).
4. **What a start leaves behind ends as recorded.** `LessonClaimEnd` retires by the recorded write of `landing.files`, and keeps the claim where the status leaves the write open (`PM_CORE-108`). `MovedDocumentsCompletion` keeps an original below a directory that became a link.
5. **Cleaning.** `role_override` reads linearly; a link loses its title; `<plaintext>`, CDATA, and markup in `noscript`, `select` and `foreignObject` hide what a browser may hide; the hidden characters of every removed part are reported.

## Hypotheses

- `entry_baseline` tells whether `finalize.land-files` wrote its files: **REFUTED**. It is recorded in the creation transaction of every plan and again by `land.worktree-init`. Used instead: the step record `default:land-files` with `work_performed`, together with `merge_outcome` and the recorded gaps.
- GitLab and Forgejo answer the old path of a rename in the list already read: **CONFIRMED** (GitLab `old_path`, `renamed_file`; Forgejo `previous_filename`). Gitea before 1.22 never fills it, so such a rename makes the list a cut one.

## Findings

- Sonar at the merged head `a3861e4eb`: `sonar_open_issues` = 0 (confirmed, issues and hotspots), quality gate OK, new code covered at 95.5 %.
- Local gate at `a3861e4eb`: `verify -Ppre-commit` green, nothing rewritten (job 8e6322d8e238440e856070c2585ad595). `verify -Pcoverage` was green at `a51eefdb7` (job 17bed326fb82472894c8e079e2f5b71a), not run again after the last merge of `main`.
- CodeRabbit reviewed `f77c9c026` (5 threads, 6 findings in the body) and `a51eefdb7` (1 thread). All 6 threads are fixed, answered and confirmed or accepted by the reviewer. Of the 6 body findings 4 are fixed and 2 answered without a change (below). The count of `review-gate` agrees with mine.
- Three rounds of a fresh reviewing agent: 9 findings, 8 findings, 5 findings. The third, over the fixes of CodeRabbit's review, found that my fix had split the sharp s from its capital in the case fold, and that a hidden character in a removed part went unreported.
- The reviewer's major finding was real: a store was read again after its digest was verified. The same pattern stood in three more places of the plan's code, which are fixed too.
- Sourcery (optional) refused the pull request: 3,131 changed lines over its limit of 2,500.
- Runs on `main` for the merge commit: Integration Tests (52033139138) and Scorecard (52033139212) green; **Maven Build (52033139203) red in both attempts**, first item under Residue.

## Decisions taken without asking

- Commits no reviewing bot saw: `fe5292efa` (texts, a constant, a test) and the merge `a3861e4eb` with its three conflicts (log identifier 107, taken by #1283, became 108 here; the release text of Credentials 02 is that of #1283 with the sentence on lesson claims added).
- CodeRabbit's architecture finding (a rollback to the older reconciler would release a kept claim): no change. Nothing is released, no rollback procedure exists, and `CLAUDE.md` rules out compatibility code before 1.0.
- A creation whose entry was edited outside the runtime while the plan took it ends with an `IllegalStateException`; the check sees what still stands, not an edit undone before it (documented).
- A second CodeRabbit review was requested although `resolve` marks the first as complete, because the fixes changed what a model may read and what an operator's word covers.
- The title of an inline link stays no finding in refusing mode; the spec asks for the cleaning mode only.
- Executor and lane: 0.1.2339 and 0.1.2339 at the start, 0.1.2339 and 0.1.2345 at the end (six apart, within the owner's bound).
- No attribution lines in commits and body, because the session forbids them.

## Questions asked

None.

## Residue

- **The Maven Build of the merge commit on `main` is red, so its `SNAPSHOT` is not deployed** (run 52033139203, both attempts; the one rerun is spent). Only the job `build / quarkus-alignment` failed; `build (25)` and `build (27)` passed in both attempts. Cause, outside the change: Maven Central answered HTTP 429 for `de.cuioss:cui-java-parent:pom:2.2.1`, the parent of `de.cuioss:git-core:0.1.0-SNAPSHOT`, which was built anew on 2026-12-27 at 00:04Z. The restored Maven cache does not hold that POM, so the job has to download it. From this machine the URL answers 200. Open: a rerun once the throttling ends, or the next merge, whose push run deploys `main` with this change; until then `plan-marshall-mcp` builds against the `SNAPSHOT` of #1283.

Follow-ups, each outside the surface or older than this plan:

- **Tool schemas of an upstream server are checked for length only.** Job Runtime 03 says that they pass stages 1 to 3 in refusing mode; `KitLevelOne.checkTools` applies the stages to the description alone (`pm-runtime`, `runtime/kit/KitLevelOne.java`). A statement the code refutes; the specification was left as it is.
- **An unstable test**: `GitMetadataJobTest.worktreeJobAdvancesTheBaseline` failed once in a full build. It starts a second job, does not await it, and that job's script rewrites `gitdir` and `commondir` while `guard.verify` reads them.
- `PendingEntryStore.replaceSources` and `recordMovedDocuments` rewrite the record of moved documents from an unverified read, so an edit made in that moment gets a new digest. Older than this plan.
- A link or a submodule of an ordinary name is not flagged, although an instruction file can lie behind it (documented).
- The content of `<template>` is delivered; the specification names no such element. An exported SVG with CDATA in its `<style>` hides the rest of the text (fail closed).
- `PlanEndActs.Ended.Done` does not count the kept claims (said in its Javadoc).
- No test covers an edit between the two reads in `SourceScreening`: there is no place to interrupt them.
- Owed to `plan-marshall-mcp` (`doc/plans/owed-outside.adoc`): the calls of the re-check and accept of `PlanSourceScreening`, the recording of `work_performed`, both calls of `LessonClaimEnd`.

Surface: 39 files beyond the expected surface. New classes and their tests (`ChangedFile`, `AcceptedChanges`, `PlanSourceScreening`, `CreateScopeScreenedSourcesTest`), the three `*CiProvider` classes with their tests in place of the `*ClientTest` the spec names, `AuditEvent`, `ProviderReadPort`, `PendingEntryStore`, `ScopeIntegrity`, `PlanDeletion`, `PlanEndActs`, and the specification files whose statements changed. Shared bookkeeping is among them. Changed test classes over the 400 lines of `junit-core`: twelve, the largest `GitHubCiProviderTest` (3,295), `GitLabCiProviderTest` (2,325) and `ForgejoCiProviderTest` (1,065).

What the runbook missed or got wrong:

- CodeRabbit's one review per hour is shared by every session of the account. Five sessions had to agree the order by message, and about three hours of this run were waiting. The label `skip-bot-review` lets pushes, checks and Sonar run without using a slot; the runbook does not name it.
- The fetch before a gate has to be read in a call of its own (the runbook says so; I chained them once and spent a build of 13 minutes on a head already behind).
- The runbook asks for a fresh review of review fixes only when they are more than a few lines. Here that review found two errors I had made in the fixes, so it paid for itself at once.
- `read_open_issues` answers `undecidable: head_revision_unavailable` while the local branch is ahead of the pushed one.
