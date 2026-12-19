envelope_version=1
sender_type=plan
sender_id=rb-cl-33-decision-unit-read-back-and-waiver
epic=pm-mcp-core-closure
kind=landing
created=2026-12-18T23:35:19Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-33-decision-unit-read-back-and-waiver
epic=pm-mcp-core-closure
pr=#1081
merge_state=merged
cleanup_owed=false
deliverables_total=5
deliverables_done=5
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2304
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

guard: none on this harness (unenforced)

## 1. Deliverables

- D1 — **met**; test `OwnWordsInterpretationTest`; order `test-first`; failing run base `d9f4aa11` in `.plan/local/plans/NO_PLAN/build-results/pm-workflow/maven-2026-12-18-194828.log` (compile failure, decision classes absent); commit `72b5916fe`. PR body **Test evidence** carries this line. Form-only clauses: the append of the decided line in the task-ending transaction is the assembly's wiring; the clarification question wording is the role content owed outside.
- D2 — **met**; tests `ReadBackTest`, `DecisionConfirmationTest`; order `test-first`; failing run base `d9f4aa11` in the same log; commit `cc3359c77`. PR body **Test evidence** carries this line. Form-only clause: the runtime composition of what follows from an answer is supplied to `DecisionConfirmation.show` (assembly wiring).
- D3 — **met**; test `NoneFitsAndLaterTest`; order `test-first`; failing run base `d9f4aa11` in the same log; commit `10c824e66`. PR body **Test evidence** carries this line.
- D4 — **met**; test `WaiverRequestAnswerTest`; order `test-first`; failing run base `d9f4aa11` in the same log; commit `4e7117f1f`. PR body **Test evidence** carries this line; statements (developer guide, ADRs 001/002, Traceability PM-WF-12/18/20, decision-engine Task 1/3/4 and waiver part of Task 2 removal) included.
- D5 — **met**; tests `DecisionPartReaderTest.refusesSchemaBoundsWhileReading`, `DecisionEnvelopeReaderTest.refusesMoreThanSixPartsBeforeReadingTheSeventh`, `DecisionAnswerEndpointTest.unopenedPartIsClosedWithdrawn`; order `test-first`; failed at base `a69fa7afc` in `.plan/local/plans/NO_PLAN/build-results/pm-core,pm-workflow,pm-runtime/maven-2026-12-18-195121.log`, `.../pm-workflow/maven-2026-12-18-195155.log`, `.../pm-runtime/maven-2026-12-18-195217.log`; passed `93c03cb0a`. Refusal staging assertion order `mutation-after`: endpoint mutated to stage a line on refusal, `DecisionAnswerEndpointTest#conflictCarriesTheCurrentRevision` failed at `.plan/local/worktrees/cl-33-decision-unit-read-back-and-waiver/.plan/local/marshalld/job-logs/e4523b5cbbbf4160ad499f8598e04949.log`; mutation reverted. ADRs `runtime-question/005` and `006` Consequences amended; `doc/plans/decision-engine.adoc` no longer lists Task 1. PR body **Test evidence** carries these lines.
- `doc/plans/decision-engine.adoc` no longer lists Task 1 — met; `doc/plans/remediation-units.adoc` stale Task 1 reference corrected.
- Per-head test runs: `6b6e59f6b` module-tests pm-core+pm-workflow 13528 tests and pm-runtime 13582 tests, test-compile green; `f4e321958` coverage pm-core+pm-workflow 13531 tests and pm-runtime 13583 tests, integration pm-runtime 44 tests and pm-core 21 tests green; merged tree `403d2690d` pre-commit all three modules green and CI build + integration + SonarCloud green.

## 2. Personas and skills

- Production code: `persona-implementer`; tests: `persona-module-tester`; self-review and PR-comment triage: `persona-code-reviewer`.
- D1–D3 skills: `pm-dev-java:java-core`, `pm-dev-java:java-null-safety`, `pm-dev-java:javadoc`, `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`.
- D4 adds `pm-documents:ref-asciidoc`; D5 adds `pm-dev-java:java-lombok`. All loaded as standards; no skills added for surface drift.
- Surface delta (R19): `DecisionPart.PartOption` gained description/consequences and `DecisionPartReader` populates them (required by Model Work own-words facts); `DecisionPartReaderTest`, `DecisionEnvelopeReaderTest`, `core-store.adoc`, `workflow-decision` ADR 002 and the one-line `doc/plans/remediation-units.adoc` reference fix are undeclared in the spec's Expected Surface.

## 3. Hypotheses

- D1 hypothesis (states' logic is plain classes in `workflow.decision` called through the primitive registry) — confirmed that `workflow/decision` held `package-info.java` only at the base; refuted at head that the `primitive` package holds only `package-info.java` (`ChatOpenPrimitive.java:30` exists; no decision primitive exists yet).
- D2 hypothesis (clarification bound is a unit declaration) — confirmed by `doc/specification/model-work/06-envelopes-questions-deadlines.adoc:203` (shipped 2, bounds 0 to 3); engine takes the bound parameter with `OwnWordsInterpretation.CLARIFY_MAX=2`.

## 4. Findings

- Self-review round 1 (persona-code-reviewer): TaskFacts lacked option descriptions/consequences, own-option on value part inconsistency, stale AnswerOutcome/endpoint Javadocs, false workflow-decision doc statements, dead condition branch, unused NoneFitsAndLater Answer/Refused, constant-false getters, weak tests — fixed in `ce74077b1` (diagnostics in `16c6dfdc5`), tests green job `b502e5484349466e8f32166be0b20be6`.
- Self-review round 2: code/doc/test findings resolved; gate at new head and PR-body paths were open and addressed (gate reruns; paths corrected).
- Self-review round 3: one minor PR-body path citation open, corrected immediately; no blocker/major/code false-claim open.
- Sonar first read at `f4e321958`: 11 findings (S6878, S1192 x3, S1854/S1481, S5778 x3, S3776, S1144) — all fixed in `cd3cb84c2`; second read at `b5f109f85`: 1 finding (S107 parameter count) — fixed in `3697c9807`; final read at merged head `403d2690d`: 0 confirmed, 0 hotspots, gate OK.
- CodeRabbit findings: two majors (exclude already-closed parts from withdrawals; waiver `remediationContinues` true only for `RAISED`), two inline minors (AsciiDoc links; interpreting task execution identity), outside-diff doc (runtime-question catalogue), additional comments (schema-derived required-list — answered with reason that pm-core cannot depend on the pm-workflow schema resource and a build-time seam would exceed this plan; interpretation decision kind — fixed to the part's kind; enum-derived test variants — fixed parameterized), architecture minor (first-part-dependent whole-decision outcome — answered as accepted minor follow-up outside PLAN-CL-33 and recorded in residue), second-round inline (decline test display name — fixed) and additional (nullable effort — fixed in `78fd1e2ab`). Every inline thread answered and resolved; `review-gate` reports 0 unresolved, 0 total body findings, `merge_allowed: true`.

## 5. Reviewers

- `coderabbit` (required, quota_limited, review_complete_after_handling): triggered `@coderabbitai review` at 2026-12-18T21:17:29+01:00; reviewed `f4e321958` (formal COMMENTED review, coverage marker `f4e321958`), follow-up review `6db7e3945`; all findings handled; later head `403d2690d` covered by the review-complete-after-handling rule; no re-trigger needed. Wait history: `ci checks wait` 540s + 300s (first CI), later pushes 540+300s each; queue wait 540s timeout then 135s settle merged.
- `sourcery` (optional, quota_limited): triggered `@sourcery-ai review` at 2026-12-18T21:17:37+01:00; refused because the monthly free open-source reviewed lines are exhausted; optional, not gating.

## 6. Operator questions

none asked. Free-text operator messages: none.

## 7. Rule check

- guard: none on this harness (unenforced); no guard log line exists for the run.
- Spec read facts: `spec_source=ledger_worktree`, no `spec_differ` marker.
- `executor-skew`: `match` (executor `0.1.2304`, lane `0.1.2304`), recorded.
- Self-reported section 1 shell rule misses in this run: one `ls` at startup to check the progress file; shell `grep` used several times to inspect files (instead of the grep tool); one `find` for surefire reports; one `git show ... | head` pipe; `cp`/`rm` used for the base-sha evidence copies and cleanup. All executor calls went through `python3 .plan/execute-script.py`; all builds through the resolved build seam; no writes to main-checkout source; temp files under `.plan/temp/`; base worktrees returned to clean tracked state and removed with `git worktree remove` (no cleanup owed).
- No restart, no killed sub-agent, no re-dispatch; three self-review rounds.

## 8. Build server

- Setup preflight: `ready` (worktree registered).
- Mechanism counts: all 39 recorded build invocations resolved `daemon_longpoll`; `in_process_fallback: 0`.
- Fallbacks/retries: none; one bound expiry — pm-runtime pre-commit `-am` job `5cce15475bb34196a6e0d1f4074e1da5` hit `timeout_used_seconds=330` (`timeout_source=explicit`), continued with raised bound 540 in job `d0378f07bafd452dbc5440da03bbccc4` which succeeded; no killed jobs.
- `runtime_stamp_reason`: absent.

## 9. Residue

- Accepted minor follow-up: when the first part is itself a dependent part not taken, its withdrawal makes the decision address read `withdrawn` rather than `answered`; a distinct whole-decision outcome in `QuestionLogRecordReader`/`OpenDecisions` is outside PLAN-CL-33.
- Minor follow-up: the reader's required-member list mirrors `question-envelope-v1.schema.json`; a schema-derived generator would cross the `pm-core`/`pm-workflow` boundary and is left open.
- Form-only/owed outside: assembly wiring of the decision unit, `decision.pmwf`, the `interpret` role and `own_words` content, answer routes and clients' rendering (`plan-marshall-mcp`, `pm-mcp-clients`; already in `doc/plans/owed-outside.adoc`).
- Pre-existing local environment failures: `AsciidocLinkCheckerTest` (2 locale-dependent long-name message assertions) fails identically on base `a69fa7afc`; excluded in local runs; CI green at merged head.
- Optional reviewer Sourcery refused on its monthly quota; `coderabbit` required review complete and handled.
