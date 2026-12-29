envelope_version=1
sender_type=plan
sender_id=rb-cl-117-what-the-engine-forgets-on-the-way
epic=pm-mcp-core-closure
kind=landing
created=2026-12-29T11:19:27Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-117-what-the-engine-forgets-on-the-way
epic=pm-mcp-core-closure
pr=#1332
merge_state=merged
cleanup_owed=false
deliverables_total=5
deliverables_done=5
total_tokens=unknown
harness=claude
model=claude-opus-5-6
effort=not-named
plugin_version=0.1.2350
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=9
review_body_findings_handled=9
sonar_open_new_issues=0
```

# Landing: PLAN-CL-117, what the engine forgets on the way

## Standing rules

Revision s6 (2026-12-22). Rules R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R18, R19, R20, R24. Executor
0.1.2350, lane 0.1.2358 (a distance of 8, allowed). The two copies of the spec differed in verdict stamps only.

## Deliverables

All five are met, in one pull request: #1332, merged as `1bfb3171d` (2026-12-29), 96 files.

1. The window of a revision is closed on every way out of the run, and a return whose composition was refused is composed
   later, also after a restart. Red before: `RevisionWindowEngineTest` (2 tests), `InstanceVersionEngineTest` (3).
2. The configuration clause of a guard decides at run time through `GuardFacts.configured`, and the verifier refuses a
   state that a combination of the values leaves without a way on. Red before: 13 tests of `GuardEvaluatorTest`,
   `OperatorWaitTest`, `ConfigReachabilityTest`, `WorkflowValidatorTest`, `WorkflowDiagramGeneratorTest`.
3. The commit of a stopped remediation is recorded beside kept leftovers, once. Red before: `RemediationCommitTest` (2).
4. A start refused for good is held with its reason, `lifecycle_closed` included. Red before: `RefusedStartHoldsTest`
   (8), `EpicNextWorkTest` (2; a third failed by a mock error of the test itself), `EpicRowSourceReadTest` (1).
5. A provider with the wire name of a finding source is refused at the registration and as an analysis key; the test of
   the hidden character fails for another code; the texts of the short landing, the locks and the provider of a finding
   follow the code. Each code change was seen red with its guard disabled.

The runs on `main` for the merge commit are green: Maven Build with the deploy of the `SNAPSHOT`, Integration Tests and
Scorecard.
The worktree and the branch are removed; the main checkout is on `main` at `1bfb3171d`.

## Hypotheses

- H1 confirmed, with an addition: the history alone did not tell whether an instance line belongs to an entry, so the
  `instance` line now names its composition event in `outcome` (ADR `workflow-engine/042`).
- H2 confirmed: the values reach the engine through a new optional port, `WorkflowEngine.Ports.guardFacts`, with no new
  dependency.
- H3 confirmed: no shipped unit is refused by the new check. One test unit (`shouldEnumerateAnAbsentKey`) was stranded
  for a key without a value and needed a plain link.

## Findings

- `sonar_open_issues`: 0 open at the merged head `5194aefd5`, quality gate OK, coverage of the new code 96.5 %. The
  first analysis, at `638206bb9`, listed 2 (`java:S1192`), both fixed, none dismissed.
- Builds at `5194aefd5`: `verify -Ppre-commit,coverage` green with nothing rewritten, 31956 tests;
  `verify -Pintegration-tests` of `pm-core` (21) and `pm-runtime` (42, 2 skipped) green.
- Review by a fresh agent before the pull request: no major finding, 8 minor ones, 7 fixed, one left (Residue).
- CodeRabbit, three reviews: 9 findings in the body of the first (8 minor; 1 major which it marked as not confirmed) and
  3 inline, all minor. 5 body findings and the 3 inline ones are fixed. 4 body findings are kept with a reason: two asked
  for references from the specification to `owed-outside.adoc`, one for a derived list of the refusals, and the major one
  is under Residue. My count of the body findings and that of `review-gate` agree.
- Sourcery reviewed nothing: its monthly allowance is used up until 2027-01-01.
- `main` was red from #1328 to #1331 (`BuildSystemRecordValidatorTest.canonicalVerbsAreTheSpecificationList`). The
  repair #1331 was made by the session of PLAN-AR-35; this plan waited for its merge.

## Decisions taken without asking

- Two pinned schemas changed in a description only, under their version: `history-line` (pin names ADR
  `workflow-engine/042`) and `queue-row` (pin names ADR `workflow-epic/020`).
- The `failed` record of a firing still open at the hand-back is the caller's to write, in the same transaction as the
  entry. The engine writes no step record but that of a landing step.
- An engine without the port `guardFacts` answers an act on a link with a configuration clause with an internal fault.
- Another reason for a refusal replaces a hold (`Result.holdsRestated`) instead of lifting it. `row_unknown` holds
  nothing. The constant `RefusedStartHolds.LIFECYCLE_CLOSED` is removed.
- The provider id is checked against the finding sources before its pattern, and `FindingSourceKey` refuses the same
  names for an analysis key.
- `ArchiveFetcher.endedBy` is a package-private seam, so that a test asserts the refusal of a transfer that reached its
  time limit.
- Commits no reviewer saw: `5194aefd5` (two constants, a blank line, one sentence in Store Schemas 13), because
  CodeRabbit was at its limit. Its review counts as complete after the handling.
- Changed beyond the Expected Surface and the bookkeeping of R08, R11 and R12, main sources: `WorkflowStatus`,
  `FindingSourceKey`, `ConfigCondition`, `GuardSpec`, `PlanChatApply`, `WorkflowPrinter`, `FileLockManager` (Javadoc) and
  two `package-info`; the two schemas above; the specification files `identifiers/02`, `phase-workflows/01` and
  `state-catalogue/03`; and the test fixture `ShortLandingRepository` of `pm-provider-git`.

## Questions asked

One, repeated and not answered in this session: whether the session of PLAN-AR-35 may merge #1331. It was merged at
09:23 UTC on 2026-12-29, about ten hours after its checks were green.

## Residue

- Not proven, from the review by the fresh agent: a composition refused on the entry to a state that waits for the
  operator (`InteractiveLinks`, `QuestionWait`) may not be made again there. No test shows it and no path to it was
  found; nobody has ruled it out.
- Raised by CodeRabbit as major and not confirmed by it: an `accept` of a credential-shaped line passes to a later secret
  on an equal redacted line when the history is rewritten so that the later one comes first. ADR `workflow-finalize/013`
  now states this limit in full. Whether a caller rewrites the history without the operator's word is decided in
  `plan-marshall-mcp`.
- Unstable test: `JGitOperationsLeftoverTest.unstageReadsTheFileOfAnAssumedEntry` (`pm-provider-git`) failed once, in run
  52411569988, and passed in every later run and locally with the logged seed. Probable cause, not proven: the generated
  text has the length of the old one and is written within the same timestamp, so `jgit.add()` takes the file for
  unchanged and stages nothing.
- Owed to `plan-marshall-mcp`, in `doc/plans/owed-outside.adoc`: two new rows (the implementation of `GuardFacts`; the
  `failed` records at the entry of a fallback state) and six corrected ones. Until `GuardFacts` exists there, an act on a
  link with a configuration clause is an internal fault.
- The runbook: a check that waits for another session's pull request had no rule. A listener with a bound of six hours
  ended without a merge and had to be started again.
