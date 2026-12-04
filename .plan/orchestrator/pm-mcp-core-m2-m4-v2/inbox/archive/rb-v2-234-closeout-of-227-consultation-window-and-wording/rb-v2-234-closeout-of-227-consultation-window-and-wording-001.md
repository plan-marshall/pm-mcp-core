envelope_version=1
sender_type=plan
sender_id=rb-v2-234-closeout-of-227-consultation-window-and-wording
epic=pm-mcp-core-m2-m4-v2
kind=landing
created=2026-12-04T09:57:32Z
revision=1
amended=2026-12-04T09:58:18Z

```landing-facts
schema=landing-facts/1
plan_id=rb-v2-234-closeout-of-227-consultation-window-and-wording
epic=pm-mcp-core-m2-m4-v2
pr=#728
merge_state=merged
cleanup_owed=false
deliverables_total=2
deliverables_done=2
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2235
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

guard: none on this harness (unenforced)

# PLAN-V2-234 — landing

The one question was answered **(A) close it in code**: `TaskProtocol.select` no longer offers a task whose
`consultations[]` holds an entry with `deliveredAt == null`. The pull request #728 merged as
`bd83f15af226bbeb663d6fe9b7d85034e0e5700e`. Two operator decisions amended the work: the § Offer bullet was added on
the operator's word (Done-when 5), and the reviewer's derived-population refactor was implemented on the operator's
word. A third, unrelated finding — the pre-commit rewrite of `SubWorkflowExecutionTest.java` — is carried in the
follow-up PR #734, which waits for the operator.

## 1. Deliverables

Deliverable 1 — the window of the undelivered consultation. Met.

- Done-when "Deliverables 1 and 2": met. The three sentences state the guard (`doc/implementation-watch/model-work.adoc`
  130-133, `pm-workflow/doc/developer/workflow-task.adoc` 66 and 72-74, `doc/specification/model-work/05-consultation.adoc`
  56), plus § Offer's bullet (`doc/specification/model-work/02-task-protocol.adoc` 50, see section 6).
- Done-when "Under (A): the parameterized test fails at the head for each reason, a log id each, and passes after;
  `TaskProtocolSubmitTest` passes unchanged": met, `order: test-first`. Test
  `TaskProtocolOfferTest.openConsultationHoldsTheTaskBack`; failing run at commit `382035ee` (head of main) with job log
  `/home/oliver/.plan-marshall/marshalld/job-logs/6e4a7c79a59f4864b78ef58a948c2775.log`, six failures, each naming its
  reason (WORKER_LOST, WAITED_AGAIN, BUDGET, START_FAILURE, RESTART, DRAIN); green at `c739ede0` and at `51bff07a`.
  `TaskProtocolSubmitTest` is unchanged by the diff. Commit `c739ede0`.
- Done-when "The duplicate statement of the submit-path test ... is stated once": void at the head — settled before this
  branch by `382035ee` (#715), whose condensation removed the "has an owner:" duplicate; no diff was produced for it.
- Deliverable 1(c) as a whole: met on that basis.

Deliverable 2 — the sentences and the test the landing left unsaid. Met.

- 2(a) `ConsultationRefusal` Javadoc names the three uses: commit `f13ab63c`, `4de58035`.
- 2(b) `workflow-task.adoc`'s `TaskCall` paragraph says what this repository checks (`WorkflowEngine.linkOf`'s two
  refusals) and anchors the rest to PM-WATCH-DISP-78: commit `f13ab63c`.
- 2(c) the control: met, `order: mutation-after`. Test
  `ScenarioScriptTest.shouldAcceptExtraMemberInEveryDeclaredJsonReadingDirective`; failing run at commit `f13ab63c`
  with a scratch grammar in `ScenarioScript.jsonMembers` refusing `consultation_id` (reverted), job log
  `/home/oliver/.plan-marshall/marshalld/job-logs/04bb9d2b179b44ea939aa4bb789bb7ad.log`, four failures; green at
  `f13ab63c` and at `51bff07a`. The population is now declared once (`ScenarioScript.JSON_SHAPED_ARGUMENT`) and a guard
  test holds the fixtures equal to it: commits `f13ab63c`, `0e957e24`, `10b5ad79`.
- 2(d) the four items are decided in the PR body: all four adopted.

Done-when "The answer to the one question is recorded in the landing message and the pull request; the three sentences
agree with the code at the head": met. One `exactly the consultations` hit under `doc`/`pm-workflow`
(`model-work.adoc:129`), immediately followed by the window at 130-133; the answer is in the PR body and here.

Done-when "No specification file other than `05-consultation.adoc:53-54` changes, by one clause; no schema file, no
POM, no log record": **not met as written** — two specification files change. `05-consultation.adoc` by one clause and
`02-task-protocol.adoc` § Offer by one bullet, on the operator's explicit decision (section 6, question 3), because
option (A)'s guard contradicts the normative offer rule unless stated there. No schema file, no POM and no log record
changed. Both deliverables are counted as met on the amended criterion; the deviation is the orchestrator's to weigh.

Done-when "`no staged plan of this ledger owns it` finds no line; no dead added link or anchor; no leftover tool-call
markup": met. No hit; `verify-links` reports 0 broken on both developer guides (the other two files carry only
pre-existing links into `plan-marshall-documentation`); no `</content>`, `</invoke>`, `<parameter` or `antml:` in any
changed file.

Done-when "Build: `verify -Ppre-commit` ..., `test -pl pm-workflow -am`": met. `verify -Ppre-commit`, `package`
(module-tests) and `verify` all green on `f13ab63c`, `4de58035`, `9dd4be70`, `0e957e24`, `10b5ad79` and `51bff07a`.

Done-when "Sonar: 0 at the head, or every key selected": met. Read on the merge head `51bff07a`:
`count_status: confirmed`, `open_issue_count: 0`; quality gate passed (0 new issues, 0 hotspots, 100 % coverage on new
code).

Per-head test runs against pushed heads: `f13ab63c` (29 + 87 + 119 tests scoped, then the gate), `4de58035` (119),
`9dd4be70` (119), `0e957e24` (105, then the gate), `10b5ad79` (139, then the gate), `51bff07a` (gate trio).

## 2. Personas and skills

- Deliverable 1: `persona-documenter` per the spec, with `persona-implementer` applied to the `TaskProtocol` change;
  skills `pm-documents:ref-asciidoc`, `pm-dev-java:junit-core`.
- Deliverable 2: `persona-module-tester` per the spec; skills `pm-documents:ref-asciidoc`, `pm-dev-java:junit-core`,
  `pm-dev-java:javadoc`, `pm-dev-java-cui:cui-testing`.
- Every self-review round and every PR comment: `persona-code-reviewer` (four rounds, one sub-agent each).
- Skills added for surface drift: none. No module outside the declared surface was touched.

## 3. Hypotheses

- "WAITED_AGAIN reaches the window only through `report`" — **confirmed**, `TaskProtocol.java:250` (the `CONSULTING`
  branch answers `wait_again` and calls no `endAttempt`) and `:443-461` (`report` requeues).
- "No other document restates `exactly the consultations delivered`" — **confirmed**: the only hit under `doc` and
  `pm-workflow` is `doc/implementation-watch/model-work.adoc:129`.

## 4. Findings

Self-review round 1 (11): § Offer did not carry the guard; "one case per reason that requeues" was false
(EXITED_WITHOUT_SUBMIT, `pausePlan`, `offTrack` missing); "open and undelivered" under-described the predicate; the test
class Javadoc; the control proved acceptance only; the `lost` use missing from the Javadoc. All fixed in `28ca5c5f` and
`4de58035` except the release-half coverage note (accepted, covered obliquely by
`ConsultationServiceTest.unavailableDeliveredToSuccessorAllowsReconsult`).

Self-review round 2 (12): the two remaining "open undelivered" sentences; PM-WATCH-DISP-71's bar list; the scenario
sentence "accepted and not used" (false for `operator_do`/`worker_do`); the missing `@EnableGeneratorController`; the
helper Javadoc; "per `report` reason". Fixed in `fe3d9ca6` and `84c6ce21`; the `16-task-queue.adoc` and "ADR none"
items reported as follow-ups (section 9).

Self-review round 3 (4): datum comment, DISP-71's guard naming the test, the Javadoc's release condition, the control
naming. Fixed in `9dd4be70`; the operator chose a fourth verification round.

Self-review round 4: `OPEN: 0`. Self-review clear.

CodeRabbit (required reviewer, reviewed `9dd4be70`): four findings.

- `extra member, not a misspelling` — fixed, `0e957e24`.
- `name the members operator_do and worker_do refuse` — fixed, `0e957e24`.
- `correct the worker_do forwarding description` — fixed, `0e957e24`.
- `derive the JSON-reading population from the dispatch` — implemented on the operator's word, `10b5ad79`; the reviewer
  re-reviewed `10b5ad79` and its check passed.
- Nitpick, `define the requeueing reasons once` — declined with the reason that `report` decides per reason (two close
  instead of requeueing) and the spec names the population; recorded as a follow-up.

No pre-existing assertion was removed or relaxed. No changed file falls outside the spec's Expected Surface except
`02-task-protocol.adoc`, declared in section 1.

## 5. Reviewers

- `coderabbit` (required, `quota_limited`, `review_complete_after_handling`): first trigger at 22:52 UTC on `9dd4be70`
  was refused on quota ("review limit reached"); re-triggered after the 90-minute policy window at 00:24 UTC, reviewed
  `9dd4be70` at 00:30 UTC (COMMENTED, `coveredCommitId 9dd4be70`), then `10b5ad79` after the refactor (check SUCCESS).
  The merge head `51bff07a` is a merge of `main` with no review of its own; the exemption applies — the qualified review
  is on record and every finding of it is handled, with no unresolved thread. Head reviewed: `10b5ad79`; current head at
  merge: `51bff07a`.
- `sourcery` (optional): triggered at 22:52 UTC, refused on budget (18 h); its check later ran with no findings. It never
  gated the merge.

## 6. Operator questions

1. Executor skew (executor 0.1.2228, lane 0.1.2235) — options "I regenerate it now", "You run /marshall-steward", "Stop
   the run"; answered in free text "is regnereated"; verified: `executor-skew` then answered `match` at 0.1.2235.
2. The one question at refine — options "(B) State it in prose (Recommended)", "(A) Close it in code"; selected
   "(A) Close it in code".
3. § Offer versus Done-when 5 — options "Add the bullet to § Offer (Recommended)", "Keep the Done-when, report the
   drift"; selected "Add the bullet to § Offer".
4. Self-review at the three-round limit — options "Dispose them, record budget-exhausted", "Run a fourth verification
   round", "Leave them open"; selected "Run a fourth verification round".
5. CodeRabbit's last word said its concern remained — options "Merge, record the follow-up", "Do not merge; stop and
   report", "Implement the refactor first"; selected "Implement the refactor first".
6. The post-merge stray rewrite of `SubWorkflowExecutionTest.java` — options "Discard it, report it", "Leave it, cleanup
   owed", "Carry it in a follow-up PR"; selected "3, but use skip-bot-review as pr label".

Free-text operator messages: none besides answer 1 above.

## 7. Rule check

`guard: none on this harness (unenforced)`, so no refusal was recorded and none can be. Against the run's own actions:

- Shell file operations issued by the run: one `ls -la` of the progress directory at setup — a read-class shell listing
  the rules forbid; and one `cp` between two PR-body slot files. Both are reported here as violations; neither touched a
  repository file.
- One executor call ran with the shell in the worktree rather than the main checkout: `asciidoc verify-links` on the
  changed `.adoc` files, because the check must read the worktree's content. Reported as a deviation from the executor
  rule.
- Every other script call ran as `python3 .plan/execute-script.py …` with the shell in the main checkout; every build ran
  through the resolved `build` commands with `--project-dir`; every CI action through `ci`.
- No `sleep`; no CI CLI; no `git grep`; no `git stash`, `restore`, `checkout -- <path>`, `rebase` or forced push; no
  `git branch -D`; no heredoc, pipe, `&&` or command substitution.
- Sub-agent dispatches: four (the self-review rounds), all read-only, none killed, none re-dispatched.
- Restarts: none.
- Spec read: `spec_source: ledger_worktree` from `/home/oliver/git/pm-mcp-core/.plan/local/worktrees/_orchestrator/.plan/orchestrator/pm-mcp-core-m2-m4-v2/plans/PLAN-V2-234-…md`;
  no `spec_differ` marker.
- `executor-skew`: `skew` at the start (0.1.2228 against 0.1.2235), regenerated by the operator, then `match`.

## 8. Build server

- Setup preflight: `ready` (project enrolled).
- Mechanism: `daemon_longpoll` for every routed build; no build ran `in_process_fallback`, no launch-fault retry.
- One bound expiry: the quality gate at `0e957e24` returned `timeout` with `timeout_used_seconds: 1097`,
  `timeout_source: learned`; re-submitted with `--timeout 1800` and green at 1140 s (the client rule: `--timeout` can
  only raise the daemon's bound).
- One flake: `module-tests` at `9dd4be70` failed `BuildLogBoundsTest.boundsTheUnparsedEvidenceCopyOfALogAtTheCap` in the
  untouched `pm-core`; it passed alone and in the `verify -Ppre-commit` run of the same head.
- One CI failure at `51bff07a` in the SonarCloud upload only (its API answered HTTP 500 and the CE task failed; every
  test green); `ci checks rerun` of the same run is green.
- `killed` jobs: none.
- `runtime_stamp_reason`: absent; `plugin_version` resolved `unknown`.
- **Landing completeness**: `inbox landing-check` reports `complete: false`, naming `total_tokens` and
  `plugin_version`. Neither is measurable in this lane: no metrics store is written, and a `resolve` re-run at landing
  time returns `plugin_version: unknown` on this harness. Both are written `unknown` rather than guessed.

## 9. Residue

- **#734 open**: `chore(test): apply the pre-commit rewrite to SubWorkflowExecutionTest`, labelled `skip-bot-review`,
  from worktree `v2-243-rewrite-subworkflow-test` (kept for the open PR). The file belongs to PLAN-V2-243 (#725); it
  waits for the operator's word because it is outside any plan.
- **`doc/specification/store-schemas/16-task-queue.adoc`** defines `queued` without the new bar. Not this plan's — a third
  specification file was not authorised.
- **"ADR none"**: the spec's parameters say no ADR while option (A) versus (B) is an operator decision. Named for the
  orchestrator.
- **Declined nitpick**: the requeueing reasons are not a production constant; `report` decides per reason.
- **Pre-existing**: `doc/specification/model-work/05-consultation.adoc:48` sits in tension with `:50` and `:56` about
  delivery to a fenced asker's successor.
- Main is at `bd83f15a`; the plan worktree is removed and the plan branch deleted.
