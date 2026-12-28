envelope_version=1
sender_type=plan
sender_id=rb-cl-110-the-configuration-a-guard-needs
epic=pm-mcp-core-closure
kind=landing
created=2026-12-28T04:03:13Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-110-the-configuration-a-guard-needs
epic=pm-mcp-core-closure
pr=#1318
merge_state=merged
cleanup_owed=false
deliverables_total=8
deliverables_done=8
total_tokens=unknown
harness=claude
model=claude-fable-5-2,claude-opus-5-6
effort=not-named
plugin_version=0.1.2350
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=8
review_body_findings_handled=8
sonar_open_new_issues=0
```

# Landing PLAN-CL-110: the configuration a guard needs

## Standing rules

Revision s6 (2026-12-22), read completely before the spec. Rules of this plan: R02, R05, R06, R07, R08, R10, R11, R12,
R13, R14, R15, R18, R19, R20, R24. No rule bent. R13: no schema or format version changed. R18: `sonar_open_issues` 0
and quality gate OK on both pull requests (see Findings).

Executor 0.1.2350, lane 0.1.2351: a skew in the last number only, by 1 (allowed, owner's decision of 2026-12-22).
The first setup reads ran on claude-opus-5-6 and were interrupted; the run itself is claude-fable-5-2.

## Deliverables

The plan landed in two pull requests, because the estimate passed the reviewer's limit of 100 files (part 1 alone had
86 files):

- **#1316**, merged as `18404bcd3`: deliverables 1 to 7.
- **#1318**, merged as `99e415729`: deliverable 8. It completes the plan.

1. **A guard clause names a key and a value; reachability is checked per configuration.** `ConfigCondition`,
   `GuardSpec.dependsOnConfig`, `ConfigReachability` (bound of 256 combinations, the value "(unset)" for a key without
   a compiled default), parser refusals (missing value, key twice). ADR `workflow-verify/056`, Workflow DSL 04,
   `PM-WATCH-DSL-5` deleted.
2. **Credential markers keep the order of the commits.** Control test and texts (Phase Workflows 09, ADR
   `workflow-finalize/013`).
3. **Kept leftovers hand back.** `RemediationCommit.settleLeftovers` refuses an empty kept set, empty changes and
   changes outside the kept set.
4. **A follow-up of a running source gets its place.** `EpicAdmission` and `EpicNextWork` (admission order, no sort
   by position); Model Work 08, Store Schemas 04, ADR `workflow-epic/018`.
5. **A misspelled machine setting is refused by its name.** `MachineConfigurationCodec`, `MachineQualification`, new
   `SharedSettings` with a parity test.
6. **Statements say what the code does; a locked leftover is refused.** `ShortLandingGitPrimitive.clearLeftover`
   answers `WORKTREE_LOCKED` before anything is touched, also for a lock placed after the listing; eight text points.
7. **The withheld files of a bare repository's worktrees are listed.** `GitWithheldFiles.worktreesOfBare` and
   `registered`; ADR `provider-git/025`, Job Runtime 02. Reviewed by a security expert agent, with a second reading of
   its fixes.
8. **A refused `zero_tool` start closes its task; the guard keeps an owed close back during a probe; the pump's first
   offer notes no hand-over.** `WorkerStartRequest.queueTaskId`, `WorkerProtocol.closeRefused`,
   `WorkerSupervisor.closeRefused()`, `StartFailureGuard` (`probing`, `stillOwed`), `WorkerActivityPump.offered`, the
   record `PM_RUNTIME-186`. Model Work 03 and 07, ADRs `runtime-worker/025`, `042`, `044`, the guide, one row of
   `doc/plans/owed-outside.adoc`.

Every "Done when" is met as written. Every fix has a test that was seen to fail without it (base runs or mutation
runs, each restored before the commit).

## Hypotheses

- D1, "the domain of every nameable key can be read": **partly refuted**. Enum and bool keys are enumerable; a
  `derived.<kind>` key has no value domain (`DerivedFactKind` declares none), so the verifier refuses a clause that
  names one.
- D6, text point 8 ("without it the stage ends `not_run`"): **not confirmed** in code and left out; the row says what
  `IsolationEvaluation` does. The other seven points held at the head.
- D7, "the library fails on a bare repository's worktrees": **confirmed by a run** (`NoWorkTreeException`).
- D8: confirmed by reading and by the failing tests (`WorkerSupervisor.startFailed` reported a `zero_tool` refusal
  and closed nothing; `closeHeld` made an owed close good during a probe; `offered` noted a hand-over at the first
  offer).

## Findings

- `sonar_open_issues`: 0 on #1316 at `939b6d13d` and 0 on #1318 at `180fedb25`; quality gate OK on both (new coverage
  96.1 % and 95.7 %, duplication 0.0 %).
- Gate 2 on D1 to D7: all "Done when" met, minor findings fixed; the security review gave F1 to F11 and, on its second
  reading, N1 to N5: fixed, except the limits named under Residue.
- Gate 2 on D8 found two major gaps, both fixed before the pull request: an owed close lost when a probe is admitted
  while the close waits for the queue lock, and noted tasks lost on a fault outside the contract.
- CodeRabbit, #1316: 5 threads and 7 body findings; 10 fixed, 2 declined with a reason the reviewer accepted (a
  missing `.git` link follows the library's prunable rule; deriving `SharedSettings` from the schema is what
  `CatalogueNativeImageTest` forbids). #1318: 2 threads fixed, 1 body finding declined and withdrawn by the reviewer
  (an unexpected close fault is passed on as for `closeHeld`, ADR `runtime-worker/042`; no generic catch, ADR 035).
  `review_body_findings_total` is my own count, 7 + 1; `review-gate` counted 7 and 3 (it lists the two inline
  findings of #1318 as body findings too).
- The runs on `main` of both merge commits, `18404bcd3` and `99e415729`, are green (Maven Build, Integration Tests,
  Scorecard).

## Decisions taken without asking

- The split into two pull requests, along the commit of deliverable 8.
- D1: no new `VerificationRule` constant (`REACHABILITY` and `CONFIG_KEY_BINDING` carry the refusals); the bound is
  256 combinations; an absent key is enumerated as the value "(unset)".
- D3: `settleLeftovers(scope, transaction, changes, kept)`; the catalogue row `land.remediation-commit` stays as it
  was.
- D4: the change is in the admission and the next-plan order only.
- D5: direct members only are checked by name.
- D6: the refusal comes before the foreign-content check, so a person-locked dirty leftover now answers
  `WORKTREE_LOCKED`.
- D7: the registrations are read here, not in `git-core`; a repository marked bare is read this way also when its
  common directory is its git directory.
- D8: the supervisor keeps the noted tasks in a set until their close succeeded; a later successful start for a task
  forgets its owed close; a failed close has a record of its own (`PM_RUNTIME-186`) that names the task; a blank
  `queueTaskId` is refused.
- Merges of `main` into the branches: `dbd753545` and `edfb3e734` into part 1 (two document conflicts, both sides
  kept), `270c87e40` (#1317) into part 2 without a conflict; gate 1 was run again at each merged head.
- **Commits no reviewer saw:** `939b6d13d` of #1316 (the fixes of its review; the reviewer answered every thread and
  said it checked the source at that commit, but posted no review of it) and `7cb380553` with the merge `180fedb25`
  of #1318 (the reviewer inspected the new test in its answer). `resolve` marks CodeRabbit
  `review_complete_after_handling`.
- Sourcery (optional) refused both pull requests: its monthly quota is used up.
- #1318 waited about 45 minutes behind #1317 on the request of the session of PLAN-CL-116.
- No attribution trailer on any commit or pull request body: the session forbids them.

## Questions asked

None.

## Residue

- **For the assembly** (`doc/plans/owed-outside.adoc`): the adapter of `WorkerProtocol.closeRefused`, and the caller
  that names the queue task in the `WorkerStartRequest` of a `zero_tool` start. Until then no production caller sets
  `queueTaskId`, and a refused `zero_tool` start closes nothing. The notes on `-z` for the build scope
  (`--no-relative`, `--ignore-submodules=none`, a base that starts with `-`).
- A probe that started and then ends without a first call, a counted failure or a decline keeps the role's probe open,
  as before this plan; an owed close now waits with it until the guard is cleared. A follow-up should settle such an
  end.
- A fault outside the contract of `closeRefused` or `closeUnavailable` replaces the result of the start that made the
  close, a `Started` one included. It is the rule of ADR `runtime-worker/042`; changing it needs a decision on ADR 035.
- No test proves that `closeRefused()` runs outside the private `startLock`; the test checks the supervisor's own
  monitor.
- D1: the advisories of Rule 3 are not shown by `UnitValidation` or the loaders; `derived.*` keys are refused; the
  closing of issue #71 is owed in the documentation.
- D5: the closed objects the codec still copies through unread (below `project_defaults`: `commit_identity`, `epic`,
  `commit_trailer`, `retention`, an entry of `derivation_resolvers`; at the top level `audit_rotation`,
  `harness_profiles`, `proxy`, `web`, `language`, `diagrams`, `harnesses`, `credentials`, `console`).
- D7 limits: a bare repository without a `core.bare` line, a linked worktree of a non-bare repository whose main
  checkout is gone, and the security note N4 are named in the Javadoc and not closed; F10 is left.
- Runbook: `sonar read_open_issues` answered `undecidable (head_revision_unavailable)` once on #1316 while the
  analysis was there; `sonar_rest search` and a later read gave the count. `review-gate` counts the inline findings of
  a review body as body findings on one pull request and not on the other.
