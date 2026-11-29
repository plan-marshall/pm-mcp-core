envelope_version=1
sender_type=plan
sender_id=rb-v2-202-submit-validates-the-consultation-ids
epic=pm-mcp-core-m2-m4-v2
kind=landing
created=2026-11-29T13:36:43Z

```landing-facts
schema=landing-facts/1
plan_id=rb-v2-202-submit-validates-the-consultation-ids
epic=pm-mcp-core-m2-m4-v2
pr=#663
merge_state=merged
cleanup_owed=false
deliverables_total=3
deliverables_done=3
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2184
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

guard: none on this harness (unenforced)

# PLAN-V2-202 — the `consultation_ids` of a submit are removed

Branch `chore/v2-202-submit-validates-the-consultation-ids`, PR #663, merged through the merge queue as
`1f1ae2dc715a3355ca4bee5a2e81e356e78fdef6`. The spec was read from the ledger worktree
(`spec_source: ledger_worktree`, no `spec_differ`). Standing rules: r7, plan-relevant ids R05, R06, R11, R13, R15,
R19, R20 read and applied; R14 is not applicable (no `pm-runtime` or `core.store` change), R21 binds the
orchestrator's analysis, not this plan.

## 1. Deliverables

| Done-when | Verdict | Order | Test / artifact | Failing run | Commit |
|---|---|---|---|---|---|
| D1: a delivered consultation closes `submitted` with a submit that names none and the closed record keeps id and role; no consultation → empty list; an answer landing between the worker's read and the submit is in the record | met | none | `TaskProtocolSubmitTest#submitKeepsTheDeliveredConsultation`, `#submitRecordsNoConsultation`, `#submitKeepsTheConsultationAnsweredAfterTheWorkerRead` | — (passes at head: log `c4b8c908137345299007313aefae6e60`) | `a9dae184` |
| D1/D2: the record test passes at the head and after the removal; the scenario suite passes with no validator call and no `consultation_ids` in any replayed script | met | none | `ScenarioReplayRunnerTest$Consultation#shouldAcceptTheSubmitAndRecordTheConsultation`; the suite at the merged head, log `4994776ab6534569a8c049d6ae1cc4d3` (3160 tests) | — | `a9dae184`, `f02ccaef` |
| D2: no `validateSubmit`, `SubmitValidation` gone, a script naming `consultation_ids` refused naming the member; fails at `90505ad2` | met | test-first | `ScenarioScriptTest#shouldRefuseTheConsultationIdsMember` (`ScenarioScript.Line.jsonMembers`) | branch head `2e0677bd`, whose touched code/test paths are byte-identical to `90505ad2` (`git diff --stat 90505ad2 origin/main` empty over them): log `36d7cfa48d694234abd2befd9f58cc96` — "Expected IllegalArgumentException to be thrown, but nothing was thrown" | `f02ccaef`, `64f41bcd` |
| A scratch mutation that drops the delivered consultation fails the new tests | met | mutation-after | `TaskProtocolSubmitTest` record tests | `TaskProtocol.close` mutated at commit `9a1ab181`, log `24ffd80cec7c480183bc3dd4d0749e7c` (red: 2 of 14 fail), mutation reverted | `a9dae184` |
| Build: `verify -Ppre-commit`, `verify` of `pm-workflow`, `verify -Pcoverage` | met | none | merged head `3ebc0342`: pre-commit `d4d573948e874140bf8cc7765a90d4a0` (reactor-wide, tree clean after), `verify -pl pm-workflow` `4994776ab6534569a8c049d6ae1cc4d3`, `verify -Pcoverage -pl pm-workflow` `59d7d2aa30df432e8d3c298aa9209314` | — | `3ebc0342` |
| Sonar: the open-finding read is `0` or each key selected for dismissal | met | none | `read_open_issues` at `3ebc0342`: `confirmed`, 0 issues, 0 hotspots; quality gate `OK` | — | `3ebc0342` |
| Companion: the `plan-marshall-mcp` `QuestionStub` change | not done — owed, named here | — | the lane's write boundary is this repository ("the plan touches only its own repository source and tests"), so no companion PR was opened; owed there: `pm-e2e/src/test/java/de/planmarshall/e2e/question/stub/QuestionStub.java:1881,2165-2167` (the `consultation_ids` member and its refusal), `QuestionStubTest.java:576-590,1263`, `QuestionDriver.java:2415` | — | — |

The base-sha recipe was attempted: a detached `v2-202-submit-validates-the-consultation-ids-base` at `90505ad2`
reported `executor_in_worktree: absent` (flat install: the generator writes nothing, copy-from-main is disabled for the
detached caller), so it is not evidence and was removed; the failing run was taken at the branch head instead, and the
0-diff proof above carries it to `90505ad2`.

## 2. Personas and skills

- D1 — persona `module-tester`; skills `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`.
- D2 — persona `implementer`; skills `pm-dev-java:java-core`, `pm-dev-java:java-null-safety`, `pm-dev-java:javadoc`,
  `pm-dev-java:junit-core`.
- D3 — persona `documenter`; skills `pm-documents:ref-asciidoc`, `pm-dev-java:javadoc`.
- Self-review — persona `code-reviewer` (three rounds).
- `skills added`: none; the spec named every skill the work needed.

## 3. Hypotheses

- `consultations[]` on the asking task already is the record with its id and role — confirmed
  (`pm-core/src/main/resources/de/planmarshall/core/queue/queue-task.schema.json:98-117`, `QueueTaskRecord` and its
  codec); the re-ground record of 2026-11-28 settles the ask-at-refine, so no question was owed.
- `ConsultationRefusal.INVALID_LINK_ARGS` has another producer than `validateSubmit` — confirmed
  (`ConsultationService.java:159` question, `:238` answer).
- PM-WATCH-DISP-78's argument half is unbuilt — confirmed (`task/TaskCall.java` is
  `record TaskCall(String queueTaskId, String generationId)`); adopted as the watch item's remaining guard, no
  behaviour change here.
- WS-06 — unverifiable from this repository (an epic workstream id under `.plan/`).

## 4. Findings

Self-review round 1 (20 findings): 16 fixed — two false lines in the scenario guide, the watch item's adoption wording,
the consult guide's heading, the DSL link-table sentence, the refusal's placement (moved into `ScenarioScript`, so
`ScenarioDirective` is unchanged), the class Javadoc, the Traceability documentation link, a wrap and two wording nits.
Four needed no change: the Sonar read and the companion are post-PR steps (both now settled above), the two ADRs are
history per the spec, and two were spec-side preferences. Round 2 (5): 3 fixed (a duplicated `answer` clause, a
misattributed test row, the Javadoc grammar), 1 was the missing fresh gate at the reviewed head (now supplied), 1 was
an R19 observation (the DSL surface delta). Round 3: `open findings: 0`.

CI: green on both heads; two `ci checks wait` calls hit their 540 s deadline while builds were in progress — a wait
deadline, not a failure.

PR comments: CodeRabbit `No actionable comments were generated in the recent review`; Sourcery refused on its review
budget (twice, at trigger and re-trigger). No code comment or review-body finding existed to dispose of.

## 5. Reviewers

- `coderabbit` (required, quota-limited, `review_complete_after_handling`): reviewed at `4ce134fd` with a
  `final_review_risk_coverage` marker naming `coveredCommitId` `4ce134fd`, `kind=reviewed`, and 0 findings. Under
  `review_complete_after_handling` it is the review at any head of this PR; no re-trigger was posted for the later head
  `3ebc0342`. Trigger: `@coderabbitai review` at 2026-11-29T11:05:59Z; its check was green at 11:06Z.
- `sourcery` (optional): refused at 2026-11-29T11:06:15Z on its 250 000-character budget, naming a window of 1 day
  3 hours; triggered once. Optional, so the refusal did not gate; not re-triggered inside its stated window.

## 6. Operator questions

None asked. The spec's one ask-at-refine was settled by the operator's re-ground record of 2026-11-28 before this run,
so no question was put.

## 7. Rule check

- `guard: none` on this harness (unenforced), so nothing was enforced by a guard and nothing is claimed as kept by one.
- The run's own actions, counted by hand (the guard log has no line for it): shell file operations that the Shell rule
  forbids — `ls` three times (progress directory, base worktree `.plan`, worktree listing), `sed -n` twice to read
  documentation ranges, and one `rm` to delete the removed `SubmitValidation.java` (no delete tool exists). These are
  rule breaks, not guard refusals; no other `cat`/`grep`/`find`/`head` was used.
- No `git grep`, no `git stash`/`restore`/`checkout --`, no rebase, no forced push. One `git worktree remove` (the base
  tree, and the plan worktree at cleanup) — sanctioned by §1/§7.
- Every build went through the resolved `build` commands in the default routing; every CI action through `ci`; every
  script through the executor. No retries were needed beyond re-issuing `build_server wait` within its bound.
- `executor-skew`: `match` (executor `0.1.2183`, lane `0.1.2183`).
- `spec_source: ledger_worktree`, no `spec_differ`, so no older copy was read silently.
- No restart, no killed sub-agent, no re-dispatch.

## 8. Build server

Setup preflight: `ready` (registered). Every build ran with the default routing and resolved `mechanism:
daemon_longpoll`; no `in_process_fallback`, no launch fault, no killed job. 21 routed builds in all: 2 exploratory reds
by design (negative control, mutation), 1 compile error fixed, 1 selector miss (`-Dtest=A+B` is not Maven syntax), 1
mutation red on the committed fix, and 16 green runs, ending with the pre-commit/verify/coverage triple at
`3ebc0342`. `runtime_stamp_reason`: none reported; `plugin_version` is `unknown` in the stamp.

## 9. Residue

- Companion PR in `plan-marshall-mcp` for the `QuestionStub` (`consultation_ids` and its refusal), owed and named in §1.
- PM-WATCH-DISP-78 keeps its argument half open: a submit with an argument outside the link's closed schema refused
  `invalid_link_args` — nothing to test until `TaskCall` carries arguments; no staged plan owns it.
- Surface delta: `doc/specification/workflow-dsl/02-units-jobs-decisions.adoc:92` (R05 correction of a statement this
  change proves wrong) and two `pm-runtime` test files whose `throws` clause the pre-commit profile rewrote
  (`JobConfinementComposerTest`, `WorkerJobTest`), both reported in the PR body.
- The two history ADRs (`workflow-consult/005`, `workflow-scenario/009`) keep their text; no stamp was owed.
