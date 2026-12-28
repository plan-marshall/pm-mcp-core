envelope_version=1
sender_type=plan
sender_id=rb-cl-108-leftovers-of-the-chat-subjects-landing
epic=pm-mcp-core-closure
kind=landing
created=2026-12-27T23:51:24Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-108-leftovers-of-the-chat-subjects-landing
epic=pm-mcp-core-closure
pr=#1303
merge_state=merged
cleanup_owed=false
deliverables_total=8
deliverables_done=8
total_tokens=unknown
harness=claude
model=claude-fable-5-2
effort=not-named
plugin_version=0.1.2350
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=13
review_body_findings_handled=13
sonar_open_new_issues=0
```

# Landing PLAN-CL-108: leftovers of the chat subjects landing

Pull request #1303, merged through the merge queue as `edfb3e734` on 2026-12-27 (UTC). Worktree removed, branch pruned locally and on the remote, main checkout on `main` at the merge commit. The three workflow runs of the merge commit on `main` are green (Maven Build with the snapshot deploy, Integration Tests, Scorecard).

## Standing rules

Revision **s6 (2026-12-22)**, read completely before the spec. Rules the spec lists: R02, R05, R06, R07, R08, R10, R11, R12, R14, R15, R13, R18, R19, R20, R24. Runner: the project skill `land-spec` on `claude-fable-5-2`, effort not named. Attribution lines were forbidden by the session: no commit and no pull request body carries a trailer. `executor-skew`: `match` at the start (0.1.2350 / 0.1.2350), `skew` at the end (executor 0.1.2350, lane 0.1.2355, last number only, within 10).

## Deliverables

All eight in #1303, one commit per concern.

1. A harness without resource tools is offered no chat (`8e8954c2f`): `role_unqualified` with the harness named, for all ten chat subjects; red 8, then green.
2. The tests of the transcript's place can fail (`755287df9`): three temporary changes run and not committed, each red, green without; `EndedWorkChat.PROPOSALS` removed.
3. A chat record that moved with its start is laid aside (`d254253b4`): `entry-<record name>`, readable through `ChatRecordStore.movedWithEntry`; ADR `core-store/177` (first written as 175, renumbered after `main` took that number).
4. A refused start holds its row and every run asks again (`9ada13e2d`, `c2bebd9f0`): `RefusedStartHolds`, `EpicNextWork.startRefused`, `Pass.startCheck`; ADR `workflow-epic/020`; `PM-WATCH-STORE-55` deleted.
5. A lost envelope task always hands the plan back (`0fd8e04ee`).
6. The registers and watch texts say what is true (`3ed737b30`): title refused outside a plan scope, `version.jgit` removed (JGit `8.0.0.202612020050-r` before and after), `paired_by` description (ADR `runtime-security/001`), guards of `PM-WATCH-DISP-39` and `-54`, the task-lease row of `PM-WATCH-GEN-64` removed.
7. The operator accepts unenforced egress through the consent store (`8bda629b1`): `ConsentKind.ACCEPT_UNENFORCED_EGRESS`, `UnenforcedEgressAcceptance`, suppliers in `ProfileWorkerEligibility` and `SelfCheckResult`; ADR `core-config/019`.
8. A row status no act sets leaves the vocabulary (`5ce1e3568`): `parked`, `superseded`, `split`, `resolved` gone from enum and schema; ADR `core-store/176`; `PM-WATCH-STORE-53` deleted.

"Done when" 1 to 8 are met as written, each with a test that was red before its fix; the evidence is listed in the body of #1303. Final head `f4ea00740`: `verify -Ppre-commit,coverage` green, 31,502 tests, nothing rewritten.

## Hypotheses

- "No caller starts an epic's scope with a title": confirmed for writers (`WorkflowEngine.start` passes a title for plans only). Refuted for readers: `EpicDeletion` and `CleanupCheck` of `pm-runtime` read a status title of an epic; both were changed.
- The points of deliverable 6 on `PM-WATCH-DISP-39`, `-54` and `PM-WATCH-GEN-64`: true at the head of `main` (`QueueTaskRecord.Lease` has no expiry).
- "A decision cannot be open after the creation" (deliverable 3): refuted. `QuestionLog.moveEntryQuestions` moves open questions, and `CreateScopeSequence` has no guard; the real move gave `Mismatch[store=chat/chat-decision-….json]` before the fix.
- `PM-WATCH-STORE-53` named `retired` as a status without a writer: refuted, `DecompositionCommit` writes it. `transferred` has no writer in this repository.

## Findings

- `sonar_open_issues`: 0 at the final head, quality gate `OK` (new coverage 95.6 %, duplication 0.0 %). Two findings were listed on the way and fixed, none dismissed: `java:S1117` in `ChatRecordStoreTest` and `java:S3776` on `WorkerSupervisor.startOne`.
- `transferred` stays a row status as the spec asks, but nothing here writes it; ADR `core-store/176` says so.
- Deliverables 4 and 7 are met at the level of this repository's library: no production caller here uses `EpicNextWork.startRefused`, `RefusedStartHolds.retry`, `Pass.startCheck`, `SelfCheckResult.buildEgressRefusal`, `refusal(needs, supplier)`, `ConsentKind.listedByAutoRun`, `UnenforcedEgressAcceptance` or `DecisionScopes.RoleState.of`. `SubprocessJobRunner` and `RunConsents`, which the expected surface names, are untouched. The wiring is the assembly's and is listed in `doc/plans/owed-outside.adoc`.
- "Recorded `unenforced`" of "Done when" 7 is asserted through the stated egress of the verdict, not through a written job record.
- Review: CodeRabbit reviewed `c31b2629d`, `8716a4681` and `b6a9f3729`. Five threads, all fixed and resolved. Thirteen body findings by my count (7 + 6, the second set being one architecture note and five nitpicks); `review-gate` also counts 13, with one id (`minor-1`) whose section I could not map with certainty. Seven fixed, six answered and not changed (a generated schema enum twice, a shared definition of the refusal reasons twice, subjects derived by reflection, scopes derived from the schema, and the architecture note below). Sourcery reviewed nothing: its monthly allowance was used up.
- A fresh reviewing agent read the diff before the pull request (one major: the re-check of a refused start asked about the row with its hold still on it; fixed with a red run) and the review fixes afterwards (no major, five small points fixed).

## Decisions taken without asking

- D1: the contract question `declaresResourceTools` is abstract, with `RoleState.of(route)` for a decision's chat.
- D3: the laid-aside name `entry-<record name>`; the exception for entry history in `current()` removed.
- D4: a closed reason list guarded by a reflection test against `StartGate` (an import would close a package cycle); an unknown reason holds nothing; a different refusal at the re-check lifts the hold; the re-check lives in `EpicReconciliation.run` behind a nullable `Pass.startCheck`; the check is asked about the row without its hold.
- D6: `EpicDeletion` takes the tombstone title from its cleanup item; a new ADR directory `runtime-security`.
- D7: `standing()` also covers the two transcription kinds, so a plain `yes` is now refused for them too (Store Schemas 12 offers them with `yes_remember` and `no` only; no caller here was affected); the acceptance reader lies in `pm-core`.
- D8: the fixtures of `ResumeAnchorTest` moved to `paused` and `staged`.
- From the review: `WorkerSupervisor` asks the eligibility gate again at each further start of a batch, behind the drain check (outside the expected surface; the spec's "read at each start" asks for it).
- Undeclared surface touched: `CreateScopeChatEndTest`, `store-schemas/19-chat-records.adoc`, `EpicDeletion`, `CleanupCheck`, `EpicDeletionTest`, `pm-runtime/README.adoc`, `ResumeAnchorTest`, `NarrativeLines` with its test, `doc/plans/job-confinement-and-environment.adoc`, ADR `runtime-worker/006`, `WorkerSupervisor` with `WorkerSupervisorStartTest`.
- `main` was merged five times (#1297–#1300, #1305, #1302, #1301, #1304, #1306). Gate 1 ran green at the head after each merge that brought code, the last one included.
- Commits no reviewer saw: the last two merges of `main`, `5c33248d7` and `f4ea00740`. The reviewer's last review is of `b6a9f3729`, and it confirmed `b18cf43f1` in its thread.
- I asked the sessions of PLAN-CL-113, -116, -110 and PLAN-KIT-14 by message to hold their merges for the last round of checks; all agreed, and I wrote to them after the merge.

## Questions asked

None.

## Residue

- **A failed write of a cleared hold ends the reconciliation pass** (CodeRabbit, architecture note on `8716a4681`). `RefusedStartHolds.lift` lets a refusal of the store through, as `PrerequisiteHolds.lift` does in the same pass; earlier clears stay committed and the next run asks again. Containing the failure to its row is a change for both kinds of hold and was not made here.
- The tombstone of a deleted epic has no title in production: the cleanup's scan names none, and the epic's header is not read for it.
- The reviewer's wish to derive `RefusedStartHolds.REASONS` from a shared type would move the gate's vocabulary out of `StartGate`; ADR `workflow-epic/020` keeps the parity test.
- Owed outside, all with rows in `doc/plans/owed-outside.adoc`: to `plan-marshall-mcp` the caller's half of the hold of a refused start, the consent state and the wiring of `accept_unenforced_egress`, the scenarios of `PM-WATCH-DISP-39` and `-54`; to `pm-mcp-clients` the texts and the machine settings of the acceptance; to `plan-marshall-documentation` closing the open question `unenforced-egress-acceptance`.
- The runbook's lessons (what the run cost) are in the message to the operator.
