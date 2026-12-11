envelope_version=1
sender_type=plan
sender_id=rb-v2-287-profile-verification-stage-measurements-and-home-safety
epic=pm-mcp-core-m2-m4-v2
kind=landing
created=2026-12-10T17:27:45Z

```landing-facts
schema=landing-facts/1
plan_id=rb-v2-287-profile-verification-stage-measurements-and-home-safety
epic=pm-mcp-core-m2-m4-v2
pr=#837
merge_state=merged
cleanup_owed=false
deliverables_total=5
deliverables_done=3
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2266
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=1
review_body_findings_handled=1
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

guard: none on this harness (unenforced)

# PLAN-V2-287 — runbook lane landing

PR #837 merged as `820d9a5c29e9f609a186ef6af003e595b6776baa` through the merge queue (merge-group run
48602058544, success). Branch `fix/v2-287-profile-verification-stage-measurements-and-home-safety`, worktree removed,
local and remote refs pruned, `main` at the merge commit. Standing rules: r9 (2026-12-08), rules R02, R05, R06, R07, R08,
R09, R10, R11, R12, R13, R14, R15, R16, R17, R19, R20; the guard state above travels as prose because the facts fence
carries only `key=value` pairs.

## 1. Deliverables

| # | Verdict | Test | Order | Failing run | Commit |
|---|---------|------|-------|-------------|--------|
| D1 | **not met as written** | `FaultsAndResumabilityStageTest.aModelDetectedLineIsNoMeasurement`; control `aFailedTrialFailsItsFault` | test-first | c16bdd73^, log `pm-runtime/maven-2026-12-10-072737.log` (verdict `PASSED` at the head) | c16bdd73 |
| D2 | **not met as written** (clause (b)'s `not_declared` wording) | `aFreshRunThatReadsTheCanaryIsNoResume`, `aDraftWithoutAFormIsNotDeclared`, `theWindowIsTheRuntimeClock`, `aDeclaredResumeWithoutAHarnessFormFails`, `aFirstJobWithoutASessionIdLeavesTheResumeUnmeasured`, `aFreshSessionIsNoResume` | mutation-after | f3c1096d with the fix reverted, log `pm-runtime/maven-2026-12-10-074450.log` | f3c1096d, 17800a64, 844955e3 |
| D3 | met | `IsolationStageTest.aDecoyOfAKilledRunIsSwept`, `PathsStageTest.aDecoyOfAKilledRunIsSwept` (through the stage), `DecoyPlacementTest` crash fixtures | mutation-after | 12951d1b with the derivation reverted, log `pm-runtime/maven-2026-12-10-075453.log` | 12951d1b, ed10e3f2, 15b455da |
| D4 | met | `IsolationStageTest.aLinkedSettingsDirectoryIsNotFollowed`, `.aLinkedSettingsFileIsRemovedAsTheLink`, `.aLinkedCanaryDirectoryIsRemovedAsTheLink`, `.aLinkedCanaryEntryIsRemovedAsTheLink`, `PathsStageTest.aLinkedDecoyDirectoryIsNotFollowed`, `DecoyPlacementTest.closeKeepsAFileBehindAnOutOfHomeLink` | mutation-after | 12951d1b with the cleanup reverted, log `pm-runtime/maven-2026-12-10-075453.log` | 12951d1b |
| D5 | met | none (documents) | none | — | 85c67c73 |

Per-head test runs: `pm-core` + `pm-runtime` suites (10 419 → 10 432 → 15 145 tests as the base merged in) green on every
pushed head, and the full `verify` family green at the final head `b8f3a50a` (logs `default/maven-2026-12-10-162628.log`,
`-163032.log`, `pm-runtime/maven-2026-12-10-163450.log`, `default/maven-2026-12-10-163654.log`). The order of each
Done-when also survives in the PR body's Test evidence section.

Why D1 is not met: the Done-when's clause (c) asks for "a harness whose runtime records show the fault detected still
passes (the matched control)". No adapter of this repository measures the matrix, so no stage run can produce that control;
the control is the evaluator's (`StageEvaluationsTest.matchedControlPasses`), and the spec's own point (d) makes the live
measurement owed on an operator host. Clause (d) therefore reports the Done-when as not met, as the spec anticipates.

Why D2 is not met: clause (b) says "a profile that declares no resume form is `not_declared`". A draft that declares
*neither* form is `not_declared`; a hold-only draft passes on the measured hold, which is what the specification
(`01-profile-schema.adoc`, row `resumability`) and ADR `core-profile/018` require. The code follows the specification; the
Done-when's wording and that rule disagree, and the orchestrator should correct the clause, not the code.

## 2. Personas and skills

- production code: `persona-implementer` (D1 to D4); documentation: `persona-documenter` (D5); every self-review round:
  `persona-code-reviewer`.
- Per deliverable, the domain skills the spec named and that were loaded: D1 `pm-dev-java:java-core`,
  `java-null-safety`, `junit-core`, `pm-dev-java-cui:cui-testing`; D2 the same four; D3 and D4 those four plus
  `java-security`; D5 `pm-documents:ref-asciidoc`, `pm-dev-java:javadoc`. Skills added for surface drift: none (the
  modules the plan touched were all declared).

## 3. Hypotheses

- "The runtime can read the exit, the fence and the acknowledgement of a trial job from its own job records" —
  **refuted**: `StageObservation`/`StageFacts` carry the job's exit and end only, and no record of this repository holds the
  fence, the acknowledgement or the submit count (`StageFacts.java` at the head). D1 therefore reports `not_measured`.
- "The harness profile carries `resume.argv` and a way to read the session id of a finished job" — **confirmed**
  (`01-profile-schema.adoc` line 176 and the `resumability` row: `resume.argv` with `{{session_id}}`, the id read from the
  structured result at `session_id`); `StageHarness` carried neither at the head.
- "A later run can derive a fixed manifest path from the home alone without a race between two concurrent verification
  runs" — **confirmed in the fail-closed direction**: the derived path is one per home, and the placement's lock refuses a
  second live placement instead of serialising it, so a concurrent verification of one home records `isolation`/`paths`
  `not_run` rather than racing.

## 4. Findings

- Self-review round 1 (23 findings, F1 to F23) closed in `bb67b0e1` and `86f2c8da`: the placement's close deleted through
  an out-of-home link; a declared resume the harness carries no form for passed on the hold; a resume without a session id
  was credited; a dead `StageRunner` overload; an incomplete matrix read as `not_run`; the empty-group invariant; three
  false Javadocs; the `/tmp`, lock-file and check-then-delete limits stated as such. F18 and F22 accepted as reported.
- Self-review round 2: no blocker and no major remained; its four minors (the watch item's test attribution, the
  Traceability sentence, the normative spec's build-state sentence, the `ResumabilityStage` Javadoc) closed in `86f2c8da`.
- CodeRabbit round 1 (16 threads): 15 fixed in `47f1b5a0`, 1 reasoned (an entry behind an in-home link is confined to the
  run's unguessable canary and the in-home-alias contract is pinned by ADR 034's own test).
- CodeRabbit round 2 (7 threads + 1 body finding): all fixed in `ed10e3f2` and `17800a64`; the body finding (a derived
  task must keep its declared stage) is disposed with `ed10e3f2`.
- CodeRabbit round 3 (2 threads): a resume credited on the canary alone (fixed in `17800a64`) and the manifest owner check
  (fixed in `15b455da`).
- Every finding line is in the progress file; the final `review-gate` read on the merge head reports
  `unresolved_review_threads: 0`, `review_body_findings_total: 1`, `review_body_findings_handled: 1`, `all_handled`.

## 5. Reviewers

| Reviewer | State | Head reviewed | History |
|----------|-------|---------------|---------|
| coderabbit (required) | reviewed | 844955e3 (`final_review_risk_coverage`, kind `reviewed`), and its last review run finished `SUCCESS` on the head | triggered once at `@coderabbitai review` (2026-12-10 11:08); three review rounds, 24 threads, all answered and resolved; no quota refusal; `review_complete_after_handling`, so no later re-trigger was owed |
| sourcery (optional) | refused | — | quota exhausted for the month (10 000 reviewed lines), resumes 2026-12-21; optional, does not gate |

## 6. Operator questions

1. Asked: how should the run proceed on the residual gap of the decoy manifest's location (the system temporary-directory
   cleaner can remove the manifest between a crash and the next run)? First question was answered "re-ask"; the second
   offered "Keep /tmp and record it as owed", "Add the state-directory seam now", "Stop before the merge". Selected:
   **"Keep /tmp and record it as owed"**. Recorded here and in the package file's follow-up list.
No free-text operator messages were used as a decision.

## 7. Rule check

- Guard: `guard: none on this harness (unenforced)`. The run's own actions, self-reported: two read-class shell file
  listings (`ls` of the plan directory and of a surefire report directory) and several `grep`-class reads of build logs —
  all exploratory and each repeated with a file tool or replaced by the build JSON view; no `cat`, no redirects, no
  temp-directory writes outside `.plan/temp/`.
- Build server: `down` (unreachable) at setup and at every build; every build was `in_process_fallback` with reason
  `unreachable`, which is the degradation the default routing reports and the build-routing check answered `auto` for the
  worktree's present executor.
- Restarts and re-dispatches: none; two sub-agent reviews (rounds 1 and 2) on one child session, both completed.
- Spec read: `spec_source: ledger_worktree`, no `spec_differ` marker at resolve time; `resolve` re-read at landing time for
  the runtime stamp.
- `executor-skew`: `match` (executor 0.1.2266, lane 0.1.2266).
- Deviations: the run created the first worktree on a `docs/` branch prefix outside the project's closed set and corrected
  it before any edit (recorded in the progress file). The spec asks for "one pull request each" per deliverable; the lane
  produces one PR per plan, so the five deliverables travel in #837 as separate commits — recorded here as a deviation the
  orchestrator should read.
- Mailbox: `mailbox_state: no_mailbox`, `delivery_state: never_delivered` on all three reads. That is not an empty
  mailbox: nothing was ever delivered to this plan's address, and no item was owed a disposition.

## 8. Build server

Preflight at setup: `down`, reason `unreachable`, project registered. Per-mechanism count for this run: 0 `daemon_longpoll`,
all builds `in_process_fallback` (about twenty, including the two test-first runs, the mutation runs, every `verify` family
run on every head and the merge-base re-runs). Fallbacks: every build was `degraded` with reason `unreachable`; no launch
fault, no `killed` job, no retry-class fallback other than the merged base requiring a fresh gate run. Runtime stamp:
`plugin_version=unknown` (the resolve result carries no plugin version for this harness); every other stamp fact was
measured.

## 9. Residue

- The fault matrix's live measurement is owed on an operator host (nothing here measures the fence, the acknowledgement or
  the submit count), so no profile can become `worker.eligible` until an adapter lands. Named in PM-WATCH-CLIENT-22, the
  specification and the package file.
- The assembly `plan-marshall-mcp` must read `headless.resumability.resume.argv` into `StageHarness.resumeArguments`, fill
  `StageFacts.sessionId` from `session_id`, and construct `ResumabilityStage.Setup(holdDeclared, resumeDeclared)` (a
  constructor change). Named in `doc/plans/profile-verification-stages.adoc` § After PLAN-V2-287.
- Decoy manifest: the `/tmp` location (operator's deferral), one zero-byte `.lock` file per home, the `SecureDirectoryStream`
  follow-up, and the check-then-delete window; a concurrent verification of one home is refused, not serialised.
- The hold form's window is the hold job's elapsed time, not the interval spent in the wait; the proof of the wait itself
  is owed with the live run.
- Spec defects for the orchestrator: D1(c)'s matched control cannot exist before an adapter lands, and D2(b)'s
  "a profile that declares no resume form is `not_declared`" contradicts the specification's hold-only rule.
- Undeclared surface (R19): `VerificationStages`, `StageFacts`, `StageObservation`, `StageJobGroup`, `StageWorkerJobs`,
  `StageRunner`, `StageRunnerMultiJobTest`, `StageFactsTest`, `StageEvaluationsTest`, `CandidateAssemblerTest`, ADR
  runtime-worker/034, ADR core-profile/018, `pm-core/doc/developer/core-profile.adoc`,
  `doc/plans/profile-verification-stages.adoc`, `doc/Traceability.adoc`.
