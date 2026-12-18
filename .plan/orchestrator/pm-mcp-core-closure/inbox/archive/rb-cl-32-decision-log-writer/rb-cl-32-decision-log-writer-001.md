envelope_version=1
sender_type=plan
sender_id=rb-cl-32-decision-log-writer
epic=pm-mcp-core-closure
kind=landing
created=2026-12-18T17:50:23Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-32-decision-log-writer
epic=pm-mcp-core-closure
pr=#1058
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

## Deliverables

- **D1 — one closed set of decider kinds, typed counters and amendments: met.** Tests: `DeciderKindTest`, `IdentifierCountersTest`, `AmendmentAppenderTest`, `WorkflowStatusSchemaParityTest`. Order `test-first`; failing run at `cc0afeb53` output `maven-2026-12-18-062333.log` and base `d9f4aa11` output `maven-2026-12-18-070442.log` (compile failures naming missing classes; no executed assertion red before implementation); commit `b0031488a`; passed at `maven-2026-12-18-062755.log` and final head `16585e192` in the build logs below. Includes ADR `core-store/126` and the typed `counters`/`amendments` status members.
- **D2 — decision record and strict codec: met.** Tests: `DecisionRecordCodecTest`, `DecisionRecordSchemaParityTest`, `DecisionRecordBuilderContractTest`. Order `test-first`; failing run at `b0031488a` output `maven-2026-12-18-063143.log` and base `d9f4aa11` output `maven-2026-12-18-070442.log` (compile failures naming missing `DecisionRecord`/`DecisionRecordCodec`); commit `a6535f3d1`; passed at `maven-2026-12-18-063711.log` and final head `16585e192`.
- **D3 — decision log in the deciding transaction: met.** Tests: `DecisionLogTest`, `PendingEntryCreationTest`. Order `test-first`; failing run at `a6535f3d1` output `maven-2026-12-18-070442.log` (compile failure naming missing `DecisionRecord`/`DecisionLog`; no executed assertion red before implementation); commit `532c3e73f`; passed at `maven-2026-12-18-064347.log` and final head `16585e192`. Includes the staged copied-log allocation repair and pending-entry facts copy.
- **D4 — facts snapshot, statements and package close: met.** Tests: `DecisionFactsTest`, `StatusAmendmentSourceTest`. Order `test-first`; failing run at `532c3e73f` output `maven-2026-12-18-064532.log` (fixture-order and no-target assertion failures; fixture corrected and byte-for-byte assertion restored) and base `d9f4aa11` `maven-2026-12-18-070442.log`; commit `9f4d7fb49`; passed at `maven-2026-12-18-064637.log` and final head `16585e192`. ADR `core-store/127`, developer guide, `PM-WF-19` traceability, watch amendment, `decision-log-renames` row `done` without link and package file deleted.
- **No claim outruns the evidence:** the decision points and their deciders, and the corpus export / `pm://plan/{plan_id}/decision-log` binding owed to `plan-marshall-mcp`, are reported as owed outside this plan (`order: none`).

## Personas and skills

- Persona: `persona-implementer` applied for all four deliverables.
- Skills read and applied: `pm-dev-java:java-core`, `pm-dev-java:java-lombok`, `pm-dev-java:java-null-safety`, `pm-dev-java:javadoc`, `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`; `pm-documents:ref-asciidoc` for D4 documentation.
- Standing rules: read revision `s5` (2026-12-17), applying R01, R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R19, R20.

## Hypotheses

- **D1 hypothesis confirmed:** no `DecisionRecord`, `DecisionRecordCodec` or `DecisionLog` existed at the head; `IntentRecord.Decider` had four values and no `server_rule`; `counters` and `amendments` were retained untyped.
- **D2 observed:** `decision-record.schema.json` had 110 lines with both forms and conditional requirements; `DecisionVote` was shipped by #850; no `DecisionRecordGenerator` extension yet.
- **D3 observed:** `QuestionLog` was the pattern; `PendingEntryCreation` copied the entry decision store raw with no counter update; no `DecisionLog` existed.
- **D4 observed:** `PM-WF-19` was absent; `PM-WATCH-DISP-46` was present in `model-work.adoc`; `decision-log-renames` row and package file were present; `status.schema.json` `amendments[].source` enum was `operator`/`role`/`quorum`/`fact`.

## Findings

- **Self-review round 1:** F1–F9 fixed in `6e824b3f6` (composable status update, workspace facts path, counter fallback, decided-id freshness, restored assertion, decider context, codec parity, tests/docs).
- **Self-review round 2:** N2–N7 fixed in `6b36c367c`; F3 literal counter fallback accepted as low residual with behavioral fallback.
- **CodeRabbit review on `83459bdb6`:** 7 inline threads, 3 architecture findings and 9 additional comments handled in `0efa850ea`. Concrete fixes: monitor counter decrease guard and test; committed-transaction snapshot check and directory-before-target ordering; per-transaction decision-allocation marking; corrected-record `head_sha` refusal; omitted absent `votes` and rejected explicit null; staged copied-log allocation repair; enum-derived subsets; explicit invariant-failure branch; obsolete Javadoc refusals removed; derived parity populations and generated fixtures; pending-entry facts copy; workspace residue sweep retention of live entry references (S1075/S1117/S6213/S3776 follow-ups in `ad0add7bd`, `1545f16ed`, `77d28f560`). Three remaining inline threads were replied to with commit `0efa850ea`/reasons and resolved; the other four were marked addressed and resolved by the bot. `review-gate` reports 0 unresolved threads and `merge_allowed: true`.
- **CodeRabbit architecture finding (promotion split window):** accepted as owed to the assembly `plan-marshall-mcp` per ADR `core-store/086`; recorded in ADR `core-store/127` consequences, not a store-level writer obligation here.
- **Sourcery (optional):** refused on the 150,000 diff-character limit (non-gating).
- **Merge with main:** `ecc8c80bf`, `bd785123b`, `d248f10f4`, `d107d5e45`, `16585e192`; only conflict was `pm-core/doc/developer/core-store.adoc` at the first merge, resolved keeping both the decision-log section and main's Epic Settings section.
- **Local gate locale note:** main's new `AsciidocLinkCheckerTest` reports its localized over-long-name reason in German under this host's `LANG=de_DE.UTF-8`; the final local gates ran in-process with `LC_ALL=C.utf8 LANG=C.utf8 MAVEN_OPTS="-Duser.language=en -Duser.country=US"` and are green. CI on the same head is green.
- **Build at final head `16585e192`:** `verify -Ppre-commit -pl pm-core,pm-runtime -am` green (13,422 tests, `.plan/local/plans/NO_PLAN/build-results/pm-core,pm-runtime/maven-2026-12-18-172236.log`); `verify -Pcoverage -pl pm-core,pm-runtime -am` green (`.plan/local/plans/NO_PLAN/build-results/pm-core,pm-runtime/maven-2026-12-18-172837.log`); `verify -Pintegration-tests -pl pm-core -am` green (21 guards, `.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-18-173326.log`). CI runs Maven Build `50348612640` and Integration Tests `50348612920` green on `16585e192`; SonarCloud Code Analysis success.
- **Sonar at `16585e192`:** confirmed `open_issue_count: 0`, rules none, quality gate `OK`; `sonar-gate merge_allowed: true (no_open_issues)`. Post-merge PR read is `undecidable` (`head_revision_unavailable`) because the PR is closed; the merge-head read is the measured 0 above.

## Reviewers

- **coderabbit (required, `quota_limited: true`, `review_complete_after_handling: true`):** reviewed `83459bdb6` at 2026-12-18T12:59:03Z with the formal COMMENTED review; all inline/body/architecture findings handled in `0efa850ea`, threads resolved, and re-trigger not required after later heads under `review_complete_after_handling`. Earlier quota refusals (08:03, 09:34, 09:39 escalated, 11:12) are recorded; final `review-gate` on the merge head: `unresolved_review_threads: 0`, `review_body_findings_total: 0`, `review_body_findings_handled: 0`, `merge_allowed: true` (`all_handled`).
- **sourcery (optional):** refused on the diff-size hard quota; no review exists; non-gating.

## Operator questions

- No question-tool call was needed. None asked.

## Rule check

- `guard: none on this harness (unenforced)` — no guard log refusals to report.
- Spec read: `spec_source: ledger_worktree` (no `spec_differ`); executor-skew at start: `match` (`0.1.2266` / `0.1.2266`); final resolve reports `executor_version: 0.1.2304`, `plugin_version: unknown`.
- Build routing: build server was `down` at setup; later `ready`; final local gates ran `in_process_fallback` with the locale workaround stated above; fallbacks none for launch faults. Final merge queue settled with merge commit `6b1c7b772bf9931014464a2ab87f075e8003712c`; cleanup removed the clean worktree, pruned local and remote branch refs, and `switch-and-pull` brought `main` to `6b1c7b772`.
- Standing rules applied: R01, R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R19, R20.
