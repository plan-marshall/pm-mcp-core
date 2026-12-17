envelope_version=1
sender_type=plan
sender_id=rb-cl-11-epic-review
epic=pm-mcp-core-closure
kind=landing
created=2026-12-16T22:21:40Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-11-epic-review
epic=pm-mcp-core-closure
pr=#996
merge_state=merged
cleanup_owed=false
deliverables_total=3
deliverables_done=3
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2268
steps=setup:done,implement:done,build-gate:done,self-review:budget-exhausted,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=1
review_body_findings_handled=1
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

guard: none on this harness (unenforced)

## Deliverables

1. **D1 — The semantics of the registers.** Met. The Done-when is met (`EpicRegistersTest`, `NeedsOperatorSourceTest`): a landing and an inbox finding each add an item; every move, including a finding kept as a watch and the reverse, and a watch that fires becoming a finding and being closed; the watch-trigger check answers for a fired `landing` and `base_advanced` and not for an unfired control; only an `open` finding is counted as new; the older/newer pair is tested with the `findings` item offered through `NeedsOperatorSource` while above zero and none at zero; a register record written by a plan's scope is refused. Order: `test-first`; failing run commit `f85f1a0a9`, log `/home/oliver/git/pm-mcp-core/.plan/local/plans/NO_PLAN/build-results/pm-workflow/maven-2026-12-16-080637.log`; base-sha run at `6448444ab` in a detached tree log `.../maven-2026-12-16-080955.log` (no class existed); passed at `db328a0a6` (rebased as `6404495ad`), later fixes `.../maven-2026-12-16-203208.log` etc. Note: the parenthetical "(EasyMock)" is met by EasyMock doubles of the store's `LockManager`/`AuditSink` collaborators; the port itself has no consumer seam to mock. The PR body **Test evidence** section is the durable record.
2. **D2 — The review draft and the read-back guard.** Met. The Done-when is met (`ReviewDraftStoreTest`, `ReviewDraftSchemaParityTest`): round-trip and resume after restart; a model proposal becomes a disposition only through accept, with accept, instruct-again, discard and an unchanged item after discard tested; unreadable draft refused; schema `review-draft.schema.json` extended under format version 1 with trigger, drafted row/section text, kind-specific conditions and watches rules; read-back `acceptRemaining` binds to shown proposal content. Order: `test-first`; failing run commit `d813e913f`, log `/home/oliver/git/pm-mcp-core/.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-16-081707.log`; passed at `aec9ff5a3` (rebased as `4e40c0cce`); later fixes through `77d72a4f5` (rebased `77d72a4f5` after branch rewrite) and merge head `428ab3f7d`. The PR body **Test evidence** section is the durable record.
3. **D3 — The one-write commit and the promotion.** Met. The Done-when is met (`ReviewCommitTest`): every disposition lands in one commit; crashes injected between writes resume to the same ledger; a promoted item is a staged row that passed `DecompositionChecks` and the section parse; failed promotions stay dispositions and `doneOffered` is false; `EpicActGuard` refuses terminal and released epics and offers active ones. Order: `test-first`; failing run commit `cdf85a54b`, log `/home/oliver/git/pm-mcp-core/.plan/local/plans/NO_PLAN/build-results/pm-workflow/maven-2026-12-16-082416.log`; passed at `2278b3024` (rebased as `9ccf8ef7d`); later fixes through `77d72a4f5`, final merge head `428ab3f7d`. The PR body **Test evidence** section is the durable record.
4. **Per-head runs.** Heads pushed and tested: `e8d0db90f` (`maven-2026-12-16-104618.log`, 12,687 tests), `f2189d5e8` (`.../maven-2026-12-16-143102.log`), `7a92a9634` (`.../maven-2026-12-16-150957.log`, 12,729), `9816737df` (`.../maven-2026-12-16-161534.log`, 12,736), `2e414c135` (`.../maven-2026-12-16-195615.log`, 12,737), `77d72a4f5` (`.../maven-2026-12-16-195615.log` pre-commit, `.../200046.log` coverage, `pm-core/200645.log` integration, `.../201151.log` verify), `545821f4a` (`.../203208.log` clean pre-commit 12,361, `.../203645.log` coverage, `pm-core/203923.log` integration 22, `.../204110.log` verify), `79977078d` (`.../210130.log` pre-commit, `.../213148.log` coverage, `pm-core/213342.log` integration, `.../213634.log` verify), and `428ab3f7d` (`.../215939.log` full verify, 12,361 tests, source tree identical to `79977078d`; only `.plan/orchestrator` ledger changed in the final merge) before the merge queue. `test-compile` is not a separate project command; compile phase ran in every `verify`/`package` build. `module-tests` at the latest source-equivalent content used the same Maven `verify`/`package` lifecycle as recorded in the progress log.

## Personas and skills

- Implementation: `persona-implementer`; tests: `persona-module-tester`; self-review and PR triage: `persona-code-reviewer`.
- Skills read: `java-core`, `java-null-safety`, `java-lombok`, `junit-core`, `cui-testing`, `javadoc`; no skills added at surface drift.

## Hypotheses

- `last-reviewed-from-updated_at` — confirmed: `register-item.schema.json` has `updated_at` and no reviewer member; `doc/specification/store-schemas/04-epic-and-change-ledger.adoc:97` names the current record as the last readable line; `EpicRegisters.lastCommittedDisposition` reads complete lines through `JsonlStoreFile.snapshot()` + `EpicRegisterItemCodec`.
- `promoted-section-through-EpicSpec` — confirmed: `EpicSpec.writeSection` at `pm-core/src/main/java/de/planmarshall/core/store/EpicSpec.java:283`; `DecompositionCommit` writes sections through `EpicSpec` under the same lock at `pm-workflow/src/main/java/de/planmarshall/workflow/epic/DecompositionCommit.java:325`.
- No review-draft class existed at the re-grounding base (`6448444ab`); the register item and its store existed from `PLAN-CL-06` — confirmed at `doc/specification/store-schemas/04-epic-and-change-ledger.adoc` and the base tree.

## Findings

- Self-review rounds 1–3 found and fixed: lock-wrapped register transitions, historical last-disposition decoding through complete JSONL lines with torn-tail coverage, read-back/commit prechecks, conflict tests, schema parity bounds, docs overclaims and Javadoc; status is `budget-exhausted` after three rounds (the only residue is the D1 "(EasyMock)" wording recorded above; no open code defect).
- SonarCloud: `java:S3776` on `ReviewDraft.acceptRemaining` and `ReviewCommit.allDispositionsApplied` fixed in the cognitive-complexity commit (`eb59601db`); `java:S135` on `ReviewCommit.validateDispositions` fixed in `77d72a4f5`; final read at `428ab3f7d`: `0` confirmed open issues, gate `OK`.
- CodeRabbit inline threads: all 14 threads were fixed/answered and resolved, including recover-before-draft-binding and pending-journal audit refusal, schema kind/trigger/watches rules and null disposition, input-leading blank canonicalization, unreadable queue rows, expected-register retry binding, advanced-row acknowledgment, and durable row ownership. `review-gate` on the merge head: `unresolved_review_threads=0`, `review_body_findings_total=1`, `review_body_findings_handled=1`, `merge_allowed=true`, `reason=all_handled`.
- Architecture findings: recovery, batch preflight, stale-register refusal, durable promotion ownership, and row-before-admission ordering were fixed in the engine (`9816737df`, `3ab21f6d4`, `77d72a4f5`); the assembly handoff/reconciliation obligations are recorded in `doc/plans/epic-review.adoc`; two findings need follow-up beyond PLAN-CL-11's decided schema surface — per-item reviewed-register revision binding, and a durable reservation/compensation marker for an interrupted register-before-queue handoff — and are recorded as residues in the progress file.
- CI blocker: the merged base briefly had a corpus-spec/corpus-guard mismatch (`OutboundCallsArchTest.specificationNamesEveryListedClass`, #1014 vs the then-unlanded corpus refactor); the operator selected "Is fixed. rebase and continue"; rebased onto `446ae469e` and merged subsequent ledger/main commits through `428ab3f7d`. Final CI green including SonarCloud and integration tests.

## Reviewers

| Reviewer | Result | Heads and history |
| --- | --- | --- |
| `coderabbit` (required, `quota_limited=true`, `review_complete_after_handling=true`) | Reviewed; quota refusals at `2026-12-16T10:34:44Z` and `12:06:36Z`; triggered `10:20:07Z`, `12:06:26Z`, `13:38:28Z` with `@coderabbitai review`; qualifying review `13:57:16Z` on `e8d0db90f`, later reviews/confirmations on `f2189d5e8`, `d9f9979ed`, `3ab21f6d4`, `77d72a4f5`; public `final_review_risk_coverage` marker names the reviewed heads. | Standing review authorization applies (quota-limited; qualifying review on record; every finding handled; re-triggered once after the last push by the bot's automatic review; final `review-gate` clean). No later re-trigger required by the `review_complete_after_handling` rule. |
| `sourcery` (optional) | Refused: `2026-12-16T10:20:22Z`, PR diff larger than 150,000 characters. | Not reviewed; no blocking gate. |

## Operator questions

- One `question` call: "PR #996 is locally ready and reviewed, but CI on the merged head fails in pm-runtime's OutboundCallsArchTest.specificationNamesEveryListedClass ... How should I proceed?" Options: "Wait for a main fix (Recommended)", "Stop; report blocker to operator", "Add compatibility fix in this PR"; selected free text: "Is fixed. rebase and continue". No other questions asked; no free-text operator messages outside this answer.

## Rule check

- `guard: none on this harness (unenforced)`; `.plan/temp/guard.log` does not exist; no guard refusal recorded. Spec read `spec_source=ledger_worktree`; `spec_differ` absent. `executor-skew`: `verdict=match`, executor `0.1.2266`, lane `0.1.2266`.
- Build server: `down` (`unreachable`); all routed builds used `mechanism=in_process_fallback` (`daemon_longpoll=0`), every build degraded with `reason=unreachable`; no killed jobs; one local timeout during an early merged `-Ppre-commit` run was retried with `-Dtimeout 900`/explicit `--timeout 900` and green; the stale-target failure after merging main was fixed by `clean verify`.
- Section 1 rules observed: tests-first order for each deliverable, evidence logs and PR body Test evidence, self-review before PR and fixes committed, required reviewer gate and quota policy (90-minute waits, no sleep, re-triggers), Sonar read and gate, base-branch re-check with merge/rebase, worktree clean removal and branch cleanup. Tool-use deviations: a few log inspections used shell `grep`/`tail` and two commands were chained; no product or process rule was knowingly waived.

## Residue

- Self-review status `budget-exhausted` with the D1 "(EasyMock)" interpretation recorded in the PR body and above; architecture follow-ups for reviewed-register revision binding and interrupted promotion reservation/compensation remain outside this engine plan; no open Sonar finding, no unresolved review thread, and no merge-gate failure.
