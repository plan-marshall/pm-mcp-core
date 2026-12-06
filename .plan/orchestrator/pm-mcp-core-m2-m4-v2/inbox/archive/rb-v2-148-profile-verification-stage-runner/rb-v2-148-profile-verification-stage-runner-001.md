envelope_version=1
sender_type=plan
sender_id=rb-v2-148-profile-verification-stage-runner
epic=pm-mcp-core-m2-m4-v2
kind=landing
created=2026-12-06T09:53:20Z
revision=1
amended=2026-12-06T12:51:36Z

# PLAN-V2-148, runbook lane: D1-D4 delivered and merged

```landing-facts
schema=landing-facts/1
plan_id=rb-v2-148-profile-verification-stage-runner
epic=pm-mcp-core-m2-m4-v2
pr=#772
merge_state=merged
cleanup_owed=false
deliverables_total=7
deliverables_done=2
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2241
steps=setup:done,implement:done,build-gate:done,self-review:budget-exhausted,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
```

guard: none on this harness (unenforced)

## Deliverables

The run delivered Deliverables 1–4 and merged them; the plan is not complete. `deliverables_done` counts only D1 and
D2; D3 and D4 are partly met as the spec's rows read.

| Deliverable | Verdict | Evidence |
|---|---|---|
| D1 the runner and its port | met (test-first) | `StageRunnerTest`; failing run at 49b1b1b96 + the uncommitted test, log `.plan/local/plans/NO_PLAN/build-results/default/maven-2026-12-05-224301.log` (2 failures), fixed in 7e3b70ea7 |
| D2 the scan and the probes | met (mutation-after) | `HarnessScannerTest`, `SubprocessProbesTest`; mutation of `HarnessScanner.probe` at 030a90b33, log `305e7ef5521e4b0aa8e11ad7cc8efb5d` |
| D3 the five process stages | partly met | wired and proven against the fixture harness; the process stages read model-reported facts for `env`/`event`/`usage`, and the launch row's auth/models probes and held-wait SIGTERM are owed; the exit code and signal are the runtime's |
| D4 the settings stage | partly met | task, per-key evaluation, stub providers, required timeout and the failed-job guard are proven; the timeout is not carried into a persistent record value |
| D5 decoys | not met | blocked on PLAN-V2-149 Deliverable 1 at the time of the run (149 landed during the run's final merge of `main`; D5 remains the follow-up) |
| D6 faults, resumability, documentation | not met | cut into a plan of its own by the operator |
| D7 the PLAN-V2-267 closeout | not reached | — |

Builds on the merged head `dc8401b15` (after merging `origin/main`): `verify` (14171 tests), plus `verify -Ppre-commit`
(14090 tests at `80f46c8ab`). CI green on `dc8401b15`; Sonar 0 open; `review-gate` `all_handled`; merged as
`27a85233ed56b303b78c276f2698e70f8aee69ef`.

## Personas and skills

`persona-implementer`, `persona-code-reviewer` (both self-review rounds and the review triage), `persona-security-expert`
(the untrusted-input lens). Skills: `pm-dev-java:java-core`, `java-lombok`, `java-null-safety`, `javadoc`, `junit-core`,
`pm-dev-java-cui:cui-testing`. Skills added: none.

## Hypotheses

- The runner sits behind an injected port in `pm-runtime/.../verify/` — confirmed (the package did not exist at 49b1b1b96).
- PLAN-V2-147 has no evaluator for `identity`, `events` and `usage` — confirmed; the operator approved adding them (ADR 031).
- The loopback decoys are not blocked by `OutboundCallsArchTest` — not re-verified by a run in this scope; the arch test
  is unchanged and green.

## Findings

Self-review round 1 (3 blockers, 7 majors, 7 minors) fixed in `afd12ca3f`; round 2 (1 blocker open, majors closed or
documented) in `e616db0e2`. The operator then instructed "fix the findings (all) and land them": 18 Sonar findings and
CodeRabbit's 20 threads were answered — 16 fixed across `92c0cb1`, `a96a8ed`, `a6ca91e2`, `dfab190` and `80f46c8ab`
(including the settings failed-job guard), and the heavy-lift gaps (workspace binding for worker jobs, login exit codes,
the event/usage/detection measurement tasks) were recorded as stated reasons with follow-ups. No pre-existing assertion
was removed or relaxed. No unresolved thread, no body finding.

## Reviewers

`coderabbit` (required, quota-limited): reviewed `92c0cb1` and `dfab190`; all its findings are handled; the standing
review authorization covered the later heads; its CI check ended `NEUTRAL` (rate-limited) on the final heads. `sourcery`
(optional): declined — the PR exceeds its 150 000-character review limit.

## Operator questions

1. D5 depends on PLAN-V2-149 D1 — implement D1–D4 then stop (selected).
2. D3's identity/events/usage have no PLAN-V2-147 evaluator — add them to `pm-core` (selected).
3. D3 probe task text — compiled list with the observable fixed here (selected).
4. D5 decoy placement — canary-only new files (selected).
5. D6 cut line — cut into its own plan (selected).
6. Free text: "fix the findings (all) and land them" — acted on as the instruction to clear the found issues and take
   the PR through the merge gate; it is not a question-tool selection and is listed as free text.

## Rule check

guard: none on this harness (unenforced). The run's own actions: shell file reads (`grep`, `sed`, `cat` while reading
build logs and once `sed -i` on a test file to strip `throws Exception`) — rule breaks: the `sed -i` edit of a
repository file with a shell tool, and several read-class shell file operations; every build routed through the build
server except the last ones when the daemon became unreachable (in-process fallback, recorded); `ci` for every CI
action; no `gh`/`glab`, no inline python, no sleep. One `maven run` was interrupted by a server restart and re-run; the
lane text was not re-fetched after that restart (it was already in context) — a rule bend. The spec read was the ledger
worktree copy (`spec_source: ledger_worktree`, no `spec_differ`). `executor-skew`: `match` (0.1.2241 both).

## Build server

Setup preflight `ready`; early builds routed (`daemon_longpoll`). After the server restart the daemon became unreachable
and the last builds fell back in-process (`in_process_fallback`, reason `unreachable`), including the post-merge `verify`
and the pre-commit gates. No killed job.

## Residue

- D3's model-reported `env`/`event`/`usage` facts and the launch auth/models/held-wait probes are owed to the outline's
  task text (CodeRabbit majors, answered with stated reasons).
- D4's measured timeout is required and parsed but not carried into a persistent record value.
- D5 needs the decoy placement (149 has now landed); D6 is a plan of its own; D7 not started.
- Surface drift (R19): `SubprocessProbes` + `SubprocessProbesTest`; `IdentityEvaluation`, `EventsEvaluation`,
  `UsageEvaluation` and the `StageEvaluationsTest` additions (operator-approved).
- Standing rules read at revision r8 (the spec names r7); applying ids R02, R05, R06, R07, R08, R09, R11, R12, R15, R16,
  R17, R18, R19, R20.
