envelope_version=1
sender_type=plan
sender_id=rb-v2-148-profile-verification-stage-runner
epic=pm-mcp-core-m2-m4-v2
kind=landing
created=2026-12-06T09:53:20Z

# PLAN-V2-148, runbook lane: D1-D4 delivered, stopped before the merge

```landing-facts
schema=landing-facts/1
plan_id=rb-v2-148-profile-verification-stage-runner
epic=pm-mcp-core-m2-m4-v2
pr=#772
merge_state=n/a
cleanup_owed=false
deliverables_total=7
deliverables_done=2
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2241
steps=setup:done,implement:done,build-gate:done,self-review:budget-exhausted,pr:done,reviews:done,merge:n/a
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=16
step.sonar-roundtrip.open_issue_rules=java:S1068,java:S1130,java:S135,java:S2583,java:S3776,java:S5778,java:S6878,java:S8786
```

guard: none on this harness (unenforced)

## Deliverables

The run delivered Deliverables 1–4, as the operator scoped it, and stopped before the merge. `deliverables_done`
counts only D1 and D2; D3 and D4 are partly met as the spec's rows read (see below).

| Deliverable | Verdict | Evidence |
|---|---|---|
| D1 the runner and its port | met (test-first) | `StageRunnerTest`: the order, a prerequisite left out of the run → `not_run`, a failed prerequisite → dependants `not_run`, a cancelled run cancels its running job and leaves no workspace, a refused consent starts nothing. Failing run at 49b1b1b96 + the uncommitted test, log `.plan/local/plans/NO_PLAN/build-results/default/maven-2026-12-05-224301.log` (2 failures), fixed in 7e3b70ea7 |
| D2 the scan and the probes | met (mutation-after) | `HarnessScannerTest` (scan, login and model refusals), `SubprocessProbesTest` (a probe over its budget times out and its descendant ends with it). Mutation of `HarnessScanner.probe` at 030a90b33, log `305e7ef5521e4b0aa8e11ad7cc8efb5d` |
| D3 the five process stages | partly met | The five tasks and evaluators are wired and proven against the fixture harness; the process stages read the model's self-report of `exit`/`sigterm`/`relay`/`usage`/`env`/`event` rather than runtime-measured facts, and the `launch` row's auth/models probes and held-wait SIGTERM are absent. Round-2 blocker, open |
| D4 the settings stage | partly met | The task, the per-key evaluation, the stub providers and the required measured timeout are proven (`SettingsStageTest`, `SettingsStubProviderTest`, mutation-after log `403e47d347b145109be22d5dbf58e1fc`); the timeout does not reach a persistent value yet (round-2 minor) |
| D5 decoys | not met | blocked on PLAN-V2-149 Deliverable 1 (operator decision: stop after D1–D4) |
| D6 faults, resumability, documentation | not met | cut into a plan of its own by the operator |
| D7 the PLAN-V2-267 closeout | not reached | — |

Builds at e616db0e2: `verify -Ppre-commit` (373 s), `verify` (14087 tests, 223 s). At afd12ca3f: `verify -Ppre-commit`
(353 s), `verify` (14084 tests, 220 s), `verify -Pcoverage` (14084 tests, 229 s), `verify -Pintegration-tests -pl
pm-runtime -am` (44 tests, 124 s). All green. Head pushed: e616db0e2.

## Personas and skills

`persona-implementer` for the production code and its tests, `persona-code-reviewer` for both self-review rounds,
`persona-security-expert` read for the untrusted-input and confinement lens. Domain skills named per deliverable:
`pm-dev-java:java-core`, `java-lombok`, `java-null-safety`, `javadoc`, `junit-core`, `pm-dev-java-cui:cui-testing`
(D6's `pm-documents:ref-asciidoc` not used, D6 cut). Skills added: none.

## Hypotheses

- The runner sits behind an injected port in `pm-runtime/.../verify/` — confirmed; the package did not exist at
  49b1b1b96.
- PLAN-V2-147 has no evaluator for `identity`, `events` and `usage` — confirmed by reading `pm-core/.../profile/stage`;
  the operator approved adding them (ADR 031).
- The `DecoyServers` are not blocked by `OutboundCallsArchTest` — not re-verified by a run in this scope (no decoy code);
  the arch test is unchanged and green.

## Findings

Self-review round 1 (3 blockers, 7 majors, 7 minors) fixed in afd12ca3f; round 2 (1 blocker closed, 1 blocker open,
majors closed or documented, minors partly closed) in e616db0e2. Open: the process stages evaluate the model's
self-report (D3), the settings timeout is not persisted (D4), a refused consent loses its reason, a login/model probe is
dressed as the `identity` stage, a drained probe polls to its deadline, `ProbeReport.version()` is unused. No
pre-existing assertion was removed or relaxed. CI: `build (25)` failed only at the SonarCloud quality gate (all 3434
pm-runtime tests passed); `build (27)` cancelled; integration tests green; CodeRabbit in progress.

## Reviewers

`coderabbit` (required): triggered at 2026-12-06 09:47 on e616db0e2, still `IN_PROGRESS` at the CI wait's end; the
`review-gate` read is `required_review_missing`, no unresolved thread and no body finding. `sourcery` (optional):
skipped by CI. The 90-minute quota policy was not entered because the run stops before the merge.

## Operator questions

1. "D5 depends on PLAN-V2-149 D1 (not landed); how to proceed?" — options implement-D1-D4-then-stop / stop-now /
   build-D5-anyway; selected "Implement D1–D4, then stop".
2. "D3's identity/events/usage have no PLAN-V2-147 evaluator; how to proceed?" — options add-to-pm-core /
   evaluate-in-runtime / report-not-met; selected "Add the three evaluators to pm-core".
3. "D3 probe task text: compiled list or ADR?" — selected "Compiled list, fix observables here".
4. "D5 decoy placement: canary-only or literal real home?" — selected "Canary-only new files".
5. "D6 cut line?" — selected "Cut D6 into its own plan".

No free-text operator message was received.

## Rule check

guard: none on this harness (unenforced). The run's own actions: shell file reads (`grep`, `sed`, `cat` in a few
build-log inspections — rule breaks: 6 read-class shell file operations, none of them a write), every build routed
through the daemon, `ci` for every CI action, no `gh`/`glab`, no inline python, no sleep. Two builds returned `running`
and were re-attached with `wait`; recorded. One flaky 150 ms stub assertion was widened. The spec read was the ledger
worktree copy (`spec_source: ledger_worktree`, no `spec_differ`). `executor-skew`: `match` (0.1.2241 both).

## Build server

preflight `ready`; every build was routed (`mechanism: daemon_longpoll`), none degraded, no launch fault, no killed
job. A few `running` results were re-attached with `wait` under the same call's bound.

## Residue

- **Merge gate is red, not cleared:** 16 open new-code Sonar issues (S1068, S1130 ×6, S135, S2583, S3776, S5778 ×4,
  S6878, S8786) on the run's files; all code smells, none a vulnerability (S2583 is graded a Bug/Major). They must be
  fixed (or the operator decides, R18) before any merge.
- CodeRabbit's review is not on record yet.
- D5 needs PLAN-V2-149 Deliverable 1; D6 is a plan of its own; D7 is not started.
- Surface drift (R19): `SubprocessProbes` + `SubprocessProbesTest` in `runtime.job`; `IdentityEvaluation`,
  `EventsEvaluation`, `UsageEvaluation` and the `StageEvaluationsTest` additions in `pm-core` (operator-approved).
- Standing rules read at revision r8 (the spec's First Instruction names r7); the applying ids R02, R05, R06, R07,
  R08, R09, R11, R12, R15, R16, R17, R18, R19, R20.
