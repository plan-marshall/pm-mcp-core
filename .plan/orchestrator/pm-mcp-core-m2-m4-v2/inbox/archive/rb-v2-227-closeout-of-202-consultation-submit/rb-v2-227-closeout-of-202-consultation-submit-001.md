envelope_version=1
sender_type=plan
sender_id=rb-v2-227-closeout-of-202-consultation-submit
epic=pm-mcp-core-m2-m4-v2
kind=landing
created=2026-11-30T13:55:53Z

## Landing — PLAN-V2-227 (closeout of PLAN-V2-202)

```landing-facts
schema=landing-facts/1
plan_id=rb-v2-227-closeout-of-202-consultation-submit
epic=pm-mcp-core-m2-m4-v2
pr=#683
merge_state=merged
cleanup_owed=false
deliverables_total=2
deliverables_done=2
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2209
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=1
review_body_findings_handled=1
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

guard: none on this harness (unenforced)

Standing rules: r7; R05, R06, R07, R08, R10, R15, R19, R20 apply (R11 no ADR, R12 no log message, R13 no stored format, R17 void).

PR #683 merged through the queue; merge commit `26217f31902176adfa8077f5e89e46f46dfd5821`. Worktrees removed, branch deleted (local and remote), `main` advanced to the merge commit.

## 1. Deliverables

### D1 — the stale statement and the retired-member refusal (`pm-workflow`)

1(a) Sweep. Pattern `validating a submit\|validate.*submit`, case-insensitive, over `*.java`, `*.adoc`, `*.md`, excluding `.plan/`: **29 lines at `1f1ae2dc`** — 19 in `doc/`, 3 in `pm-core/`, 7 in `pm-workflow/` (three of the seven are the two history ADRs `workflow-consult/005:20,43` and `workflow-scenario/009:50`). Per hit, whether it is the stale clause:

- **The stale clause (1):** `pm-workflow/src/main/java/de/planmarshall/workflow/consult/ConsultationRefusal.java:13` — removed in `eac066e8`.
- **Not stale (25):** `doc/specification/workflow-dsl/05-primitives.adoc:80`; `workflow-dsl/02-units-jobs-decisions.adoc:24`; `model-work/02-task-protocol.adoc:74`; `model-work/03-supervision-and-recycling.adoc:57`; `model-work/08-epic-coordination.adoc:158`; `model-work/09-completion-usage-and-spend.adoc:61,75`; `model-work/01-roles-and-configuration.adoc:351,375`; `domain-extensions/04-setup-state-machine.adoc:213`; `domain-extensions/05-recipes-and-extension-points.adoc:52`; `phase-workflows/01-planning-phases-1-2.adoc:238`; `phase-workflows/02-planning-lanes-phases-3-4.adoc:91,202,278`; `state-catalogue/10-entity-units.adoc:56`; `state-catalogue/12-re-planning.adoc:69`; `job-runtime/01-pipeline-and-subprocesses.adoc:205`; `store-schemas/12-machine-stores.adoc:353` (the match is `pairing_invalidated` + `the submitted code`); `pm-core/.../spi/validation/ConventionalCommitValidator.java:18`, `OutlineValidator.java:26`, `AsciiDocValidator.java:21`; `pm-workflow/doc/developer/workflow-dsl.adoc:508`; `pm-workflow/doc/developer/workflow-task.adoc:66`; `pm-workflow/.../task/TaskProtocol.java:378`. Each speaks of a submit validated against a schema, a record or an entity, or of a validator of submitted content — none names a consultation reference.
- **History ADRs, excluded (3):** `workflow-consult/005:20,43`, `workflow-scenario/009:50`.

`git grep -n "validating a submit that refers" -- '*.java'` finds the one line at `1f1ae2dc` (`ConsultationRefusal.java:13`) and none after (`Grep` over the branch). The Javadoc now reads "Why following a consultation link was refused."

1(b) The parameterized test. `ScenarioScriptTest#shouldRefuseRetiredMemberForEveryJsonDirective` (4 cases: `complete_job`, `answer_question`, `operator_do`, `worker_do`), each line naming `consultation_ids` besides its own valid members; it asserts the refusal by reason (member named, `line 3: `, `'consultation_ids' is retired`). `ScenarioScript.Line.jsonMembers` now says "retired"; the `RETIRED_MEMBERS` Javadoc stays true. The grammar is unchanged (`consultation_id` still passes silently). The old single `worker_do` test became one case.

Evidence: order **test-first**. Failing run at branch head `3fbf2389` (the branch was cut from `origin/main`; `git diff --stat 1f1ae2dc 3fbf2389` over `ScenarioScript.java`, `ScenarioScriptTest.java` and `ConsultationRefusal.java` is empty, so the code is the `1f1ae2dc` code), log `23b6e84b6d39438f8222418125c17aa0.log`: 4/4 cases failed the "retired" assertion only; the line-and-member assertions passed, including `worker_do` (preservation). Green after the wording change: log `ba833ab81d2f4203b18abddebbebd56a.log` (82 tests). Commit `eac066e8`.

1(c) The undelivered consultation — **finding, no production change.** A task can be `executing` and submit while carrying an open (`deliveredAt == null`) consultation. Evidence: `ConsultationService.java:200-212` opens the entry `OPEN` with `deliveredAt`/`deliveredTo` null and sets the asker `CONSULTING`; `TaskProtocol.report` (`:443-461`) ends the attempt for `RESTART`, `DRAIN`, `START_FAILURE`, `WORKER_LOST`, `WAITED_AGAIN`, `BUDGET` etc. (`REPORTABLE`, `:463-465`) with no status guard; `endAttempt` (`:970-976`) requeues to `QUEUED` and leaves `consultations[]` untouched; `select` (`:280-287`) re-offers a queued task, `acknowledge` (`:364-374`) sets `EXECUTING`; `submit` (`:386-402`) accepts any `EXECUTING` non-`CONSULTATION` task and reads no consultations; `close`/`settle` (`:982-993`) never touch `consultations[]`; the record's only invariant is `(deliveredAt == null) == (deliveredTo == null)` (`QueueTaskRecord.java:806-808`). So a requeued asker can be offered and acknowledged before the answer arrives, and the watch item DISP-78's "exactly the consultations delivered" does not cover that window. `TaskProtocol` and the record are unchanged.

### D2 — an owner for PM-WATCH-DISP-78, and the sentences that agree with it (documents)

- 2(a) `doc/implementation-watch/model-work.adoc` § PM-WATCH-DISP-78 (`:138-147`): "no staged plan of this ledger owns it" replaced by the owner — the plan that gives `TaskCall` its arguments, the submit wire of the assembly `plan-marshall-mcp` — and the condition: when `TaskCall` carries arguments, that plan adds the submit-path test (a submit outside the link's closed schema is refused `invalid_link_args` with an actionable reason, the task stays `executing`, the corrected submit closes it); the entry states this repository does not build the check before then. The three `TaskProtocolSubmitTest` record tests stay. Commit `46eb6cac`.
- 2(b) `doc/Traceability.adoc` PM-WORK-2 (`:3435-3437`): one "not wired here" clause for the submit-argument closed-schema check, `TaskCall` carrying none, with the `PM-WATCH-DISP-78` anchor. The added link resolves.
- 2(c) `pm-workflow/doc/developer/workflow-task.adoc:40-43`: reconciled; the entity representation is the assembly's submit wire where the check belongs, and this repository does not build it yet (watch anchor). The package still refuses `invalid_link_args` only for the off-track signal.
- 2(d) `pm-workflow/doc/developer/workflow-scenario.adoc:100-102`: the grammar accepts and ignores other scalar members, so a misspelled `consultation_id` passes silently, and the retired `consultation_ids` is refused as "retired".
- 2(e) `doc/specification/model-work/02-task-protocol.adoc:72` read and left; "required reference" means a skill reference. No specification and no schema changed.

`no staged plan of this ledger owns it` appears nowhere in `doc/` after the change. No dead link or anchor was added.

**Every Done-when clause: met.** Deliverables 1 and 2 are the first clause. Sweep clause met. Parameterized-test clause met (test-first). 1(c) clause met (finding, below and in this message). Watch-item clause met. "No production class of `pm-workflow` except the Javadoc; no specification/schema; no tool-call markup" met: the only `pm-workflow/src/main` file in the diff is `ConsultationRefusal.java`, `doc/specification/**` is untouched, and a scan of the changed files for `</content>`, `</invoke>`, `antml:` is empty. Build clause met. Sonar clause met (`0` confirmed at the head).

## 2. Personas and skills

- D1: persona `module-tester`; skills `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`, `pm-dev-java:javadoc` (read before work).
- D2: persona `documenter`; skill `pm-documents:ref-asciidoc` (read before work).
- Self-review: `persona-code-reviewer` (one read-only sub-agent, `OPEN: none`).
- R20: `java-core`, `javadoc`, `junit-core`, `cui-testing`, `ref-asciidoc` read before the outline.
- Skills added: none. The pre-commit rewrites touched `pm-core`/`pm-runtime`; they are formatter output, not authored work, and the same `pm-dev-java` standards cover those modules.

## 3. Hypotheses

- Stale Javadoc: **confirmed** — `ConsultationRefusal.java:13` at HEAD named "validating a submit that refers to a consultation"; no code validated a submit.
- Remaining specification sweep hits speak not of a consultation reference: **confirmed** — the 19 `doc/` hits are submits validated against a schema, record or entity (list in §1).
- A requeued asker with an open consultation can be `executing` at its submit: **confirmed** — see the `TaskProtocol`/`ConsultationService`/`QueueTaskRecord` lines in §1 (1(c)).
- The entity representation of `workflow-task.adoc:41` is the assembly's, not an engine class: **confirmed** — `TaskProtocol.submit` takes no arguments; `LinkSpec.freeParams` is only the DSL declaration; no runtime closed-schema check exists in `pm-workflow/src/main`.

## 4. Findings

- Self-review round 1 (read-only sub-agent): `OPEN: none`. F1 (`workflow-task.adoc` present-tense "lives") = preference/low, kept as the spec's own wording, qualified by "does not build it yet"; F3 (the retired check runs before each directive's own validation) = informational, the check is the member grammar; F4 (`class_mismatch` wording vs the `ZERO_TOOL` producer) = pre-existing, out of scope.
- `coderabbit inline inline-1` (the retired diagnostic for structured values): fixed in `6718c980`, pinned by `ScenarioScriptTest#shouldRefuseRetiredMemberBeforeValueShape`. Disposition line: `finding: coderabbit inline inline-1 — 6718c980`.
- Sourcery's duplicate of the same issue: fixed in `6718c980`.
- Sourcery's answer/close-Javadoc request (2 threads): declined with a stated reason — deliverable 1(a) settles "the refusal names of following a consultation link, nothing more"; `invalid_link_args` is the task protocol's own name and reuse by `answer` adds no enum value.
- Sonar `java:S5778` (2 issues at `ScenarioScriptTest.java:521,537`): fixed in `78b8c90d` by moving `thirdLine(...)` out of both `assertThrows` lambdas; re-read `0`.
- The pre-commit profile rewrote 7 files outside the plan's surface (import order in `pm-core`/`pm-runtime` tests, record-header indentation in `Awaited`/`CorrelationIds`); committed separately in `63678808` as the Done-when requires.

## 5. Reviewers

- `coderabbit` (required, `review_complete_after_handling`): reviewed `63678808` with a marker-bearing summary (`final_review_risk_coverage`: `sourceCommitId = coveredCommitId = 63678808`, `kind=reviewed`, risk Minimal) and the Merge Risk block `up to 63678`; its one actionable comment was fixed and the thread resolved. No re-trigger for the later heads (`6718c980`, `78b8c90d`), per the done exemption; `review-gate --required-reviewer coderabbit` answers `merge_allowed: true`.
- `sourcery` (optional): reviewed `63678808` (2 findings), then `6718c980` (COMMENTED), then **APPROVED** `78b8c90d` at 2026-11-30T13:05:58Z. Its findings were fixed or declined with a reason.

## 6. Operator questions

None asked; no free-text operator message. The one merge does not need a selection: every gate condition held on the merge head.

## 7. Rule check

- `guard: none on this harness (unenforced)` — no line for this run. The run's own shell operations were build, git, executor, CI and Asciidoc calls; files were read and searched with the file tools.
- Spec read: `spec_source: ledger_worktree`, no `spec_differ`. Executor skew: `match` (0.1.2209 / 0.1.2209).
- Base-sha evidence: `worktree-create --detach --base 1f1ae2dc` answered `executor_in_worktree: absent` ("generation exited 0 but wrote nothing new …; copy-from-main is disabled for this caller"). Per §1 that tree is not evidence, so it was never run; it was removed clean before the landing (`git worktree remove`, no force), so `cleanup_owed=false`. The "fails at `1f1ae2dc`" clause is proved by `test-first` at branch head `3fbf2389`, whose `ScenarioScript`/`ScenarioScriptTest`/`ConsultationRefusal` are byte-identical to `1f1ae2dc`; the failing log is `23b6e84b6d39438f8222418125c17aa0.log`. This is the one deviation from the base-worktree recipe, forced by the executor-less tree.
- Sub-agents: one self-review dispatch (read-only, report-only). No restarts, no killed sub-agent.
- The stale `Awaited`/`CorrelationIds` rewrites are the project formatter's established output (nine other `pm-runtime` files on `main` carry the same flush-left continuation), not a defect.

## 8. Build server

Setup preflight `ready`. Every build was submitted with the default routing and resolved `routed` / `mechanism=daemon_longpoll`: 3 gate/test runs (`verify -Ppre-commit` ×3, `test -pl pm-workflow -am` ×1, the scoped `ScenarioScriptTest` runs). None degraded, none `in_process_fallback`, no launch-fault retry, no `killed` job. `runtime_stamp_reason` not reported; `plugin_version` is `unknown` on this harness.

## 9. Residue

- **1(c) finding (recorded, not fixed here):** a submitted task's record can keep an undelivered consultation (`deliveredAt == null`) when the asker was requeued and re-acknowledged before the answer. DISP-78's "exactly the consultations delivered" should state this window. No change to `TaskProtocol` or the record; the orchestrator decides.
- **Owed in `plan-marshall-mcp` (no epic there):** the assembly's `QuestionStub` still requires the removed `consultation_ids` (`pm-e2e/.../QuestionStub.java:1881`, `:2165-2167`, `QuestionStubTest.java:576-590`, `:1263`, `QuestionDriver.java:2415`). This plan opened no PR there.
- **Layer-2 observation:** F1 (the `workflow-task.adoc` present-tense "lives") and F4 (`class_mismatch` described as the composition check's while the producer is the `ZERO_TOOL` guard) are left for the analysis.
