envelope_version=1
sender_type=plan
sender_id=rb-cl-34-decision-setup-and-entry-scopes
epic=pm-mcp-core-closure
kind=landing
created=2026-12-20T00:51:29Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-34-decision-setup-and-entry-scopes
epic=pm-mcp-core-closure
pr=#1106
merge_state=merged
cleanup_owed=false
deliverables_total=4
deliverables_done=4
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

# PLAN-CL-34 landing — setup and entry decision scopes and the answer decision-log line

Spec: `.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-34-decision-setup-and-entry-scopes.md`; `spec_source: ledger_worktree` (`spec_differ` absent). Standing rules read: revision **s5 (2026-12-17)**, binding rule ids **R01, R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R16, R19, R20** (R24 owed-outside noted). Executor-skew: **match** (executor 0.1.2304, lane 0.1.2304). PR **#1106** merged through the merge queue; merge commit **f61e4f525bf80e089f9bc394ef009254055ed444**.

## 1. Deliverables

The PR body's **Test evidence** section carries the same order and evidence for a later reader after the branch is gone. All base failing runs were at `d9f4aa11` and are **compile-red** because the classes under test were absent there (recorded as met by form, not as an assertion-level fail-first); no test assertion failure is claimed at `d9f4aa11`.

- **D1 — the decision-log line of an answer: met (met by form; base compile-red at `d9f4aa11`).** Tests: `DecisionAnswerEndpointTest` (answer line per answer kind and channel, `follows`, revisiting `answered_differently` both choices, operator amendment, rollback, decision-log refusals) and `AnswerRequestTest`. Order **test-first**; failing run at `d9f4aa11` output `.plan/local/plans/NO_PLAN/build-results/pm-runtime/maven-2026-12-19-142620.log`; commit `1a714c409` (plus fixes `efcc35efe`, `439e63bc7`, `db3697410`, `e506039c3`, `da4cf4747`).
- **D2 — a project's setup asks: met (met by form; base compile-red at `d9f4aa11`).** Tests: `DecisionScopesTest`, `DecisionAnswerEndpointTest.setupAnswerRecordsToTheWorkspaceStores`. Order **test-first**; failing runs at `d9f4aa11`: `.plan/local/plans/NO_PLAN/build-results/pm-workflow/maven-2026-12-19-142536.log` and `pm-runtime/maven-2026-12-19-142620.log`; commit `bbe4e5f0b` (D2 and D3 in one commit, reported as a minor deviation from the spec's one-commit-per-deliverable order).
- **D3 — a start's entry asks and the statements: met (met by form; base compile-red at `d9f4aa11`).** Tests: `DecisionScopesTest`, `DecisionAnswerEndpointTest.entryAnswerRecordsToBothEntryStores`, `EntryDecisionCopyTest.entryDecisionMovesIntoNewPlan`. Order **test-first**; failing runs at `d9f4aa11`: `pm-runtime/maven-2026-12-19-142620.log` and `pm-workflow/maven-2026-12-19-142536.log`; commit `bbe4e5f0b` (documentation alignment in `439e63bc7` etc.).
- **D4 — the PLAN-CL-33 leftovers: met (met by form; base compile-red at `d9f4aa11`).** Tests: `DecisionPartReaderTest.optionBoundIsCheckedWhileReading`, `NoneFitsAndLaterTest.noneFitsConditionsEnforcedWhereProduced` and `laterChangesNoRecord`, `ReadBackTest.optionWithConditionKeepsItsCondition` and `promptAndResultMustMatch`, `OwnWordsInterpretationTest.recommendationLeakIsRefused`, `OwnWordsInterpretationTest.unclearWithoutPassagesIsNoPassageFailure`, `OwnWordsInterpretationTest.checkedIsBuiltByCheckOnly`, `WaiverRequestAnswerTest.outcomeProducesNoDecisionLogLine`. Order **test-first**; failing runs at `d9f4aa11`: `.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-19-142453.log` and `pm-workflow/maven-2026-12-19-142536.log`; commit `1d7f63b13`.
- **No claim that outruns the evidence: met.** The landing distinguishes the compile-only base evidence and lists the chat routing, routes and clients as owed outside.

Per-head test runs recorded against pushed PR heads: `439e63bc7` — `verify -Ppre-commit` 20861 tests (`default/maven-2026-12-19-143646.log`), `verify -Pcoverage` 20861 (`default/maven-2026-12-19-144858.log`), `verify -Pintegration-tests -pl pm-runtime -am` 44 (`pm-runtime/maven-2026-12-19-144705.log`); `db3697410` — targeted 108 (`pm-core,pm-workflow,pm-runtime/maven-2026-12-19-151247.log`); `e506039c3` — targeted 87 (`pm-core,pm-workflow,pm-runtime/maven-2026-12-19-224932.log`); `526251c80` — `verify -Ppre-commit` 21247 (`default/maven-2026-12-19-230437.log`); `da4cf4747` — targeted 61 (`pm-core,pm-runtime/maven-2026-12-19-232024.log`), `verify -Ppre-commit` 21247 (`default/maven-2026-12-19-233500.log`); `17a565322` — `verify -Ppre-commit` 21339 (`default/maven-2026-12-19-235619.log`), `verify -Pcoverage` 21339 (`default/maven-2026-12-20-000835.log`), `verify -Pintegration-tests -pl pm-runtime -am` 44 (`pm-runtime/maven-2026-12-20-001755.log`). All local builds ran with `LC_ALL=C.UTF-8 LANG=C.UTF-8` because the host's German locale fails the inherited English path-message tests; all succeeded with `in_process_fallback`.

## 2. Personas and skills

- Step personas: production code — `persona-implementer`; unit/module tests — `persona-module-tester`; multi-module integration — `persona-integration-tester`; documentation — `persona-documenter`; self-review and PR-comment triage — `persona-code-reviewer`. The spec declares `Persona: implementer` for all four deliverables.
- Skills per deliverable, as declared and loaded: D1 — `pm-dev-java:java-core`, `pm-dev-java:java-null-safety`, `pm-dev-java:javadoc`, `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`; D2 — the same five; D3 — the same five plus `pm-documents:ref-asciidoc`; D4 — `pm-dev-java:java-core`, `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`.
- Surface drift: `skills added: none`; the run touched `pm-core` `DecisionLog`, `QuestionRecord`, `QuestionRecordCodec` and `DecisionLogTest` beyond the Expected Surface's read-only framing, and `doc/specification/model-work/06-envelopes-questions-deadlines.adoc`, under the already-declared Java/document skills.

## 3. Hypotheses

- HYPOTHESIS (Expected Surface): the end-to-end test of the entry copy in `pm-runtime` `runtime.question` beside `DecisionAnswerEndpointTest` — **confirmed**: `pm-runtime/src/test/java/de/planmarshall/runtime/question/EntryDecisionCopyTest.java:56` and `:74` (`entryDecisionMovesIntoNewPlan`).
- Verify-first observations from the re-read at `30c54bea8`/`d9f4aa11`: no class wrote a decision-log line (`DecisionAnswerEndpoint.java` had none; `AnswerRequest.decisionId` at `:47`, checked `:64`/`:72`, copied to the answered line at endpoint `:534` at the earlier head); `PLAN-CL-33` landed (`landings/PLAN-CL-33.md`), `PLAN-CL-37` and `PLAN-CL-76` remained staged so Task 5 stayed and the package stayed open; `PendingEntryCreation` moves the question log and copies the decision log (`pm-core/src/main/java/de/planmarshall/core/store/PendingEntryCreation.java:158-163`, `:368-380`), and was read only.

## 4. Findings

- Self-review round 1 (subagent with `persona-code-reviewer`): blocker (refusal staging could leave staged writes) and majors fixed in `efcc35efe`; prevalidation of decision log/follow/revisit/status before staging, quorum per-part adjudicated id, unreadable-refusal catch, `DecisionScopes` chat `ChatRouting` reasons + `RoleState`/`EntryKind` and `of()` consistency refusal, correction-line refusal for an absent revisited decision, docs/Javadocs and test strengthening. Round 2 doc/guide/ADR mismatches fixed in `439e63bc7`. Round 3 **clear**; residual minors reported below in Residue.
- CI findings: first PR #1099 Sonar analysis reported 21 new issues, fixed in `db3697410`; PR #1106 second Sonar analysis reported 3 issues (`java:S3776`, `java:S2637`, `java:S1128`), fixed in `da4cf4747`; final Sonar read 0 open, gate `OK`. One CI run on `17a565322` failed `quarkus-alignment` because Maven Central returned HTTP 429 fetching `quarkus-bom:3.40.1`; after rerun the same run (50557599152) was green.
- CodeRabbit review (formal review on `db3697410`, 22:47:17Z): the five inline threads were each replied to and resolved — `PRRT_kwDOVBd2NM7GlCkO` (duplicate decided ids in batch) fixed in `e506039c3`; `PRRT_kwDOVBd2NM7GlCkQ` (`revisits` from the current decision revision) fixed in `e506039c3`; `PRRT_kwDOVBd2NM7GlCkT` (identifier capacity before staging) fixed in `e506039c3`; `PRRT_kwDOVBd2NM7GlCkP` (multi-part one record) reason: spec D1 defines one decided line per answer transaction on the lead question with one allocated identifier, per-part records change the contract — residue; `PRRT_kwDOVBd2NM7GlCkW` (choice truncation) reason: shipped decision-record schema bounds choice to 64 code points and shipped schemas stay byte-stable, full answer stays in the question record and rationale. Additional review-body comments 1, 2, 4, 5, 6, 7, 8, 9 fixed in `e506039c3` (Optional rationale; quorum adjudication revision match; refused batch adds no log target test; still-open dependent-line Javadoc; generated operator text; isolated read-back refusal; generated question text; derived permitted outcomes); additional comment 3 (shared intent-phase policy) reason: needless pm-core widening for a duplicated constant, recorded as residue. Architecture findings: revisits compatibility with merge-base readers — reason: pre-1.0 no compatibility shims and spec D1 requires `revisits`; facts-snapshot reference absent — reason: the answer contract/spec D1 carries no snapshot reference, exporter field, residue; multi-part evidence — same contract reason as `PRRT_kwDOVBd2NM7GlCkP`, residue. Every finding has a progress-file `finding:` line.
- Sourcery review (optional): refused on PR size (larger than 150,000 diff characters); no gate.
- PR #1099 was closed unmerged under the reviewer quota policy; PR #1106 was opened from the same branch and merged.

## 5. Reviewers

| Reviewer | Role | Result | Head reviewed | Trigger / wait history |
|---|---|---|---|---|
| coderabbit | required (`quota_limited=true`, `review_complete_after_handling=true`) | reviewed | formal review `coderabbitai` COMMENTED at 2026-12-19T22:47:17Z, `final_review_risk_coverage` `kind=reviewed`, `sourceCommitId=coveredCommitId=db3697410` | Triggered 14:56:25Z (`@coderabbitai review`) refused; 16:27:22Z refused; 17:47:55Z free-text retry refused; 19:19:23Z escalated `@coderabbitai full review` refused; PR #1099 closed and #1106 opened; 19:29:20Z refused; 20:29:20Z refused; 21:59:15Z refused; 22:37:01Z reviewed. Later pushes (`e506039c3`, `526251c80`, `da4cf4747`, `17a565322`) drew no re-trigger because the reviewer is `review_complete_after_handling` and holds the qualifying review; `review-gate` on the merge head `17a565322` returned `merge_allowed: true`, 0 unresolved threads, 0 body findings unhandled. |
| sourcery | optional | refused | none | Triggered 14:56:35Z on #1099 and 19:29:23Z on #1106; refused because the PR exceeds the 150,000 diff-character review limit; optional, no gate. |

Standing review authorization: not relied upon; the `review_complete_after_handling` done exemption applied once the qualifying review was on record. The review covered `db3697410`; the current PR head at merge was `17a565322`; every finding is listed with disposition in Findings above.

## 6. Operator questions

Question-tool calls: one — asked **"CodeRabbit quota blocked"**, options **Wait / Stop**, selected **"Wait and retry CodeRabbit"**.
Free-text operator messages, recorded separately: **"retry coderabbit"** at 2026-12-19T17:47:43Z.

## 7. Rule check

guard: none on this harness (unenforced). Guard refusals: none (no guard installed). Spec read: `spec_source: ledger_worktree`, no `spec_differ`. Executor-skew verdict: `match` (executor 0.1.2304, lane 0.1.2304). No restarts; one subagent dispatch (self-review round 1, not killed); no model switch. Routed builds: 22 recorded in the progress file, all `in_process_fallback` (4 failed base-evidence red runs included: the aggregate `d9f4aa11` run and the three per-module base runs); every build result status and log is in the progress file. Operator messages: the question selection and one free-text message listed above. Shell file operations issued by the run: read-class shell inspections (`ls`/`wc`/`grep`/`find`/`head` over skill text, temp files, progress/log files and git output) — 9 in the resumed session — plus one failed `rm` of a stale worktree `index.lock`; all content edits used Edit/Write. Rules/deviations not kept: (1) spec asked one commit per concern in order; D2 and D3 share commit `bbe4e5f0b`; (2) the spec's "changes no `pm-core` code" sentence conflicts with D1/D4, which necessarily changed `pm-core` `DecisionLog`, `QuestionRecord`, `QuestionRecordCodec`, `DecisionPartReader` and `DecisionLogTest`; (3) after the context compaction the lane text was re-read in sections, not end-to-end, before resuming. No rule was bent to obtain or bypass a review, gate or merge.

## 8. Build server

Setup preflight: **down** (`reason: unreachable`). Per-mechanism build count recorded in this run: **daemon_longpoll: 0, in_process_fallback: 22**; each build's own stderr line was `[BUILD-SERVER] resolved build (requested=auto, resolved=in_process, reason=unreachable, notation=plan-marshall:build-maven:maven, plan=NO_PLAN, mechanism=in_process_fallback, serialization=directory-only)`. Fallback entries: **none** (no `degraded`, `launch-fault-retry` or `executor_absent_from_worktree`); killed jobs: **none**. No `runtime_stamp_reason` was returned; model `deepseek-v4.1-flash/high`, effort `high`, harness `opencode`, plugin version `unknown`, executor version `0.1.2304`.

## 9. Residue

- **Surface delta against the spec:** the spec says this plan changes no `pm-core` code and keeps the decision-log store out of scope, but D1/D4 necessarily changed `DecisionLog` (batch append and capacity refusal), `QuestionRecord.Decision.revisits` plus `QuestionRecordCodec`, `DecisionPartReader`, and `DecisionLogTest`; recorded in the PR body and here as required, not hidden.
- **Commit shape:** D2 and D3 share commit `bbe4e5f0b` despite the spec's one-commit-per-concern ordering; no red-test-before-fix clause exists in Standing Constraints (commit-order read as `none`).
- **CodeRabbit residual review comments:** one decided line per answer transaction for multi-part answers (per-part records would change spec D1/ADR 007 — spec owner decision); `choice` bounded to 64 code points by the shipped byte-stable schema; no facts-snapshot/facts-digest reference on the answer line (not in the answer contract/spec D1; exporter field); `revisits` is not readable by merge-base readers (pre-1.0 has no compatibility shim); `INTENT_PHASES` duplicated across `pm-runtime` and `pm-workflow` instead of a shared pm-core constant.
- **Self-review residual minors:** `Checked` is a final class rather than a record; `DecisionAnswerEndpointTest` exceeds the 400-line test budget; rare I/O-failure-after-staging edge; the `pm-core` surface delta above.
- **Owed outside:** chat routing (`PLAN-CL-76`), routes and clients (`plan-marshall-mcp`, `pm-mcp-clients`); `doc/plans/decision-engine.adoc` keeps Task 5 because `PLAN-CL-37` is not landed, and keeps the `decision-engine` package open because `PLAN-CL-37` and `PLAN-CL-76` are staged.
- **Optional reviewer:** Sourcery refused for PR size (150,000 diff-character limit); optional, no gate.
- **Mailbox:** `mailbox_state: no_mailbox`, `never_delivered`, count 0 (not an empty mailbox); read at setup, before self-review and three further times including immediately before the successful enqueue.
- **Merge queue:** first enqueue at position 2 was dropped when `origin/main` moved to `e3440303e` (#1102); branch re-merged `origin/main` as `17a565322`, gates re-run green, then enqueued at position 1 and merged as `f61e4f525`. Base-evidence worktrees were cleaned and removed after each use; cleanup_owed=false.
