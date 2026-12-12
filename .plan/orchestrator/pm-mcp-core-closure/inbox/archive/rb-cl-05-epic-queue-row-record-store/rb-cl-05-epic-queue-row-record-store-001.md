envelope_version=1
sender_type=plan
sender_id=rb-cl-05-epic-queue-row-record-store
epic=pm-mcp-core-closure
kind=landing
created=2026-12-12T04:29:57Z

# Landing — PLAN-CL-05 (rb-cl-05-epic-queue-row-record-store)

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-05-epic-queue-row-record-store
epic=pm-mcp-core-closure
pr=#859
merge_state=merged
cleanup_owed=false
deliverables_total=4
deliverables_done=4
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2268
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

Standing rules: s2, R01, R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R18, R19, R20.
Guard: none on this harness (unenforced).

Merged as `0a000e6892b30005d09029d58d8c76cd29e8fea8` through the merge queue on the head `2fd603803`.

## 1. Deliverables

Per Done-when: met. Every one names the test, the evidence `order`, the failing run where the order is not `none`, and the commit.

| Done-when | Verdict | Test | Order | Failing run | Commit |
|---|---|---|---|---|---|
| Re-read at the head of `main`, name the commit | met | — | `none` | — | base `7ef8c0490`, staging read `d9f4aa11` |
| D1 record, codec, every status × every optional combination, each refusal family, status names and partition, fails at `d9f4aa11` | met | `EpicQueueRowTest`, `EpicQueueRowCodecTest` | `test-first` | base tree at `d9f4aa11`, `maven-2026-12-11-212310.log` | `96b2ab2d6`, `0b1c28042`, `d9c9eda9a` |
| D2 store properties, `create` assigns `position`, duplicate reported, driven crash test, fails at `d9f4aa11` | met | `EpicQueueStoreTest` | `test-first` (create normalisation `mutation-after`) | base tree at `d9f4aa11`, `maven-2026-12-11-212310.log`; create `mutation-after` at `f8b1dce85`, `maven-2026-12-11-221913.log` | `92abb073b`, `11fe424f1`, `e1f66bfd9`, `2fd603803` |
| D3 parity test, scratch mutation, 16 statuses, `PM-WATCH-STORE-53` stays, cut unlocated in the PR body | met | `EpicQueueRowSchemaParityTest` | `mutation-after` | schema enum mutation at `92abb073b`, `maven-2026-12-11-212708.log` | `00674b6cb`, `e1f66bfd9` |
| D4 `update`, interleave test failing on the replace-only path, driven crash test, source round trips | met | `EpicHeaderStoreTest`, `EpicHeaderCodecTest`, `EpicHeaderSchemaParityTest` | `mutation-after` | replace-only mutation at `facd2d606`, `maven-2026-12-11-213258.log` | `facd2d606`, `e1f66bfd9` |
| Documentation: guide, ADR, condensed § Queue Row, package file, links | met | — | `none` | — | `00674b6cb`, `f8b1dce85`, `354ecfdbb`, `2fd603803` |
| Build: `verify -Ppre-commit`, `-Pcoverage`, `-Pintegration-tests`, rewrites committed | met | 7031 tests (pre-commit, merged head), 15840 (reactor `package`), 21 (integration) | `none` | — | `2fd603803` |
| Sonar: 0 open issues/hotspots or operator-selected, gate green before the PR was reported ready | met | read at `2fd603803`: 0, gate `OK` (96.1% new coverage) | `none` | — | — |

Per-head test runs against pushed heads: `366c43d0f` (reactor `package`), `f8b1dce85`, `11fe424f1`, `354ecfdbb`, `b182ab266`, `d9c9eda9a`, `e1f66bfd9` (`verify -Ppre-commit` plus coverage and integration at the code-bearing heads), `2fd603803` (pre-commit 7031 tests + reactor `package` 15840). CI green at every head; the PR body's Test evidence section is the record that survives the squash.

## 2. Personas and skills

Personas: `persona-implementer` for D1–D4 (production code and its tests), `persona-code-reviewer` for the three self-review rounds and for triaging the review. Declared skills loaded before the work: `pm-dev-java:java-core`, `pm-dev-java:java-null-safety`, `pm-dev-java:java-lombok`, `pm-dev-java:javadoc`, `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing` (D1, D2, D4); D3 adds `pm-documents:ref-asciidoc`. Skills added for surface drift: none.

## 3. Hypotheses

* "No class reads or writes a queue row at `d9f4aa11`" — confirmed; `core/store/` held only `EpicHeader`, `EpicHeaderCodec`, `EpicHeaderStore`, `EpicIntent`, `EpicIntentCodec`.
* "The header store writes through `AtomicStoreFile` under one `LockManager` transaction on the epic key" — confirmed (`EpicHeaderStore.java:81-119`, `AtomicStoreFile.java:81-95`).
* "The schema enum has 16 values, `parked` and `split` included" — confirmed (`queue-row.schema.json`).
* "`EpicHeaderStore` has no read-modify-write" — confirmed (it had `create` and `replace` only).

## 4. Findings

Self-review round 1: the specification's `model-work/08` writer-discipline cell still said `CREATE_NEW` (major); stale scoping in `doc/Traceability.adoc`; the guide's "Both writes" and its title; missing `@since` on two nested enums; `create` not enforcing the position it assigned; R14(9) path derivation; a loop instead of a parameterized test — all fixed in `f8b1dce85`.
Round 2: the gates had been recorded at the parent commit; "epic's rows" vs "readable rows"; a hard-coded workstream in a new test; no failing-run artifact for the create normalisation; a `position` overflow; an unused accessor — fixed in `11fe424f1`.
Round 3: all closed; the guide's bounds sentence vs the `position` narrowing — fixed in `354ecfdbb`.
CodeRabbit's review (6 minor findings, all handled in `e1f66bfd9`): nested header updates, nested queue writes, the schema's missing `position` bounds, the existence check following a dangling link, the missing identity check on reads, and a test whose decomposition value did not change per round — each fixed, and each thread answered with the commit and resolved.
CI: green at every head. No comment was left unhandled.

## 5. Reviewers

* `coderabbit` (required, quota-limited, `review_complete_after_handling`): refused on its review quota at 22:37:03Z and 00:28:44Z; re-triggered with the escalated `full review` once and with the trigger comment after each 90-minute bound; reviewed `d9c9eda9a` at 03:40:53Z with 6 minor findings, all fixed in `e1f66bfd9` and every thread resolved. Its summary carries `final_review_risk_coverage` `kind=reviewed` naming `d9c9eda9a`, so under `review_complete_after_handling` it is the review at the later heads too, and no re-trigger was posted for them.
* `sourcery` (optional, quota-limited): refused because the pull request is larger than its 150,000-character limit; optional, did not gate.

## 6. Operator questions

None asked.

## 7. Rule check

Guard: none on this harness (unenforced); the guard log therefore has no line for this run, and no line is claimed. Executor-skew: `match` (executor 0.1.2266, lane 0.1.2266). Spec read: `ledger_worktree`, no `spec_differ` marker. Self-reported shell file operations: one `cp` of the three test files into the detached base tree, one `cp` of the PR body into its `pr-edit` slot, and one `rm` of the same three copies and the owner marker out of the base tree. Two rule breaks are recorded: one command chained two invocations with `;` (the stray `python3 .plan/execute-tool` does not exist and had no effect), and one edit of `EpicQueueStore` merged a method signature with its body, found by the following compile and fixed before the commit. No `cat`, `ls`, `grep`, `find`, `head` or `sed`; no pipe, command substitution or heredoc; no write outside `.plan/temp/`, the `ci` body slots, the base tree's owner marker and the worktree. Mutation runs: four (the schema enum for D3, the replace-only `update` for D4, the create normalisation, and the base-sha test copies), each restored to no diff. The pre-commit gate rewrote nine unrelated decision files; they are committed on their own (`366c43d0f`).

## 8. Build server

Setup preflight: `down` (`reason: unreachable`). Every build resolved `in_process_fallback` with reason `unreachable` (the client's `[BUILD-SERVER] resolved build` line); none was routed, none degraded after a launch fault, none was killed, no retry was needed. Seventeen in-process runs: two compile probes, nine targeted module-test runs, the base-sha run, seven gate runs (pre-commit, coverage, integration), the two reactor `package` runs.

## 9. Residue

The `position` narrowing relative to an unbounded integer is closed: the schema now declares `minimum: 0` and `maximum: 2147483647`, and the parity test pins both bounds and the value beyond the ceiling. A duplicate `position` after a crash of a re-cut remains a read-side report by design (PLAN-CL-08 breaks the tie by `plan_id`). `origin`, `intake` and `disposition` are owed to the consumer plans; the `_A Row Staged from a Chat_` sentence stays in the specification for that reason. Nothing is left owed outside.
