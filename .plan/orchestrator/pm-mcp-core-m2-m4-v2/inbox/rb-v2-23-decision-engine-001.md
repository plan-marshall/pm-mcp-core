envelope_version=1
sender_type=plan
sender_id=rb-v2-23-decision-engine
epic=pm-mcp-core-m2-m4-v2
kind=landing
created=2026-12-11T03:57:48Z

# Landing — PLAN-V2-23-decision-engine

```landing-facts
schema=landing-facts/1
plan_id=rb-v2-23-decision-engine
epic=pm-mcp-core-m2-m4-v2
pr=#850
merge_state=merged
cleanup_owed=false
deliverables_total=3
deliverables_done=3
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2266
steps=setup:done,implement:done,build-gate:done,self-review:budget-exhausted,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

guard: none on this harness (unenforced)

Standing rules: r8, R01–R16, R18–R20 (read in full at session start; the spec's First Instruction names r4 — the
installed file is r8, whose revision log runs to r9; the later revision is what was read and applies).

## Deliverables

1. **The decision as a structure with its id and revisions, what it blocks and the support per option; a worker envelope
   carrying `blocks` refused as a server-owned field — met**, with one qualification: the support derivation is
   `core.store.DecisionSupport.derive`, tested on fixture votes as the epic's re-ground states; the listing passes no
   votes until the decision log exists (PLAN-V2-295).
   Tests: `DecisionStructureTest.readsTheCurrentRevision` (address `fix-relay/Q-001`, revision, block, parts),
   `DecisionSupportTest` (count, roles, models, band, dissent), `DecisionEnvelopeReaderTest.refusesServerOwnedFields`
   (the `blocks` row among twelve server-owned fields), `DecisionPartReaderTest`, `DecisionVoteTest`.
   `order: none` (tests added with the code; no failing-before-fix run captured). Commits 7a799c7d, 36bfb70e, 42480288.
2. **The open decisions across scopes with since when each waits — met.** `OpenDecisionsTest.listsEveryScope` (plans,
   epic, entry, workspace; `since` asserted at 08:00 and 09:00), `skipsUndeliveredDecisions`, `skipsClosedDecisions`,
   `skipsAPlanThatIsNoLivePlan`, `skipsAStrayDirectory`. `order: none`. Commit 43a2769f.
3. **The first valid answer of either channel wins, also concurrently; a test per refusal, none changing the record —
   met.** `DecisionAnswerEndpointTest`: `firstValidAnswerWins`, `oneOfTwoConcurrentAnswersWins`,
   `conflictCarriesTheCurrentRevision`, `secondAnswerIsRefused`, `unknownOptionIsRefused`, `valueOutsideTheSchema`,
   `ownWordsWhereNotAllowed`, `noteWhereNotAllowed`, `delegationWhereNotAllowed`, `interpretedOptionNotOffered`,
   `interpretedOptionOffered`, `dependencyUnanswered`, `dependencyOptionNotNamed`, `dependencySatisfied`,
   `noneFitsWhereTheAskingRoleWaits`, `noneFitsOnTheRuntimesWord`, `noneFitsIsTheWholeDecision`,
   `quorumAnswersThroughTheEndpoint`, `webAnswerRecordsItsDevice`, `unopenedPartStaysOpen`, `unknownPartIsRefused`,
   `unreadableLogIsRefused`, `unreadableEnvelopeIsRefused`, `offeredPartLeftUnanswered`; every refusal asserts the log
   size unchanged. `order: none`. Commits 43a2769f, 36bfb70e, 8eaa5cbe, aa14a1e2.
4. **`decision.answer` and the record leave room for the Chat — met, with the reading that the transcript is kept in
   the chat store under `chat/` (Store Schemas Specification, Leases, Integrity & Testing) and the answered line names
   the chat and the turn.** `QuestionAnswerChatTest` (round trip, a chat without `afterChat` refused, a withdrawn line's
   reason), `DecisionAnswerEndpointTest.answerAfterChatRecordsItsChat`. `order: none`. Commit 57568265.
5. **Sonar: no open new-code issue and a green gate before the pull request is reported ready — met.** The first CI run
   failed on the gate (22 code smells); the findings were fixed across 7218251e … aa14a1e2, and the final read on
   aa14a1e2 is `count_status: confirmed`, 0 open, 0 hotspots, gate `OK` (new coverage 81.8%). No issue dismissed.
6. Per-head test runs: pm-core 6568/6681, pm-workflow 9980/9988, pm-runtime 10501/10518/10652, and the full gate
   15379 tests on aa14a1e2 (`maven-2026-12-11-034248.log`); CI `build / build (25)` green on aa14a1e2 and on the
   merge-group run 48708573857.

## Personas and skills

- Personas: `persona-implementer` for production code of every deliverable; `persona-module-tester` for the module
  tests; `persona-code-reviewer` for each self-review round and for the PR-comment triage; `persona-documenter` for the
  developer guides and ADRs.
- Skills per deliverable (declared): `pm-dev-java:java-core`, `pm-dev-java:java-null-safety`, `pm-dev-java:javadoc`,
  `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing` — loaded as standards before implementation (R20).
- No skill added for surface drift: the spec's Expected Surface named `pm-core` store, `pm-workflow` question/decision
  and `pm-runtime` question; nothing outside it was touched.

## Hypotheses

- The Expected Surface is inferred from the `Where` line (HYPOTHESIS): **refuted** on one file and corrected.
  `pm-core/.../store/DecisionRecord.java` is implemented as `DecisionStructure` (`DecisionStructure.java:40`) beside
  `DecisionAddress`/`DecisionBlocks`/`DecisionPart`/`DecisionVote`/`OptionSupport`/`DecisionSupport`, to keep it
  distinct from the decision-log record of `store-schemas/18`. `pm-workflow/.../decision/` is not populated: the
  decision's read model lives in `core.store` because `pm-runtime` may not depend on the engine.
- Third-round HYPOTHESIS on the assembly's worker stub (`plan-marshall-mcp` `QuestionStub`): not verified here — the
  spec's re-ground records that `blocks` is gone from `QuestionRecord` and its codec, so the stub has nothing to
  follow; no companion PR was opened, and the clients side of `blocks` stays with the clients epic.
- The spec's "Specification Added Since The Package File" (`rationale_origin`, `probabilities`, Judgment Votes):
  **refuted** at HEAD — neither exists in `doc/` nor in `pm-core`; the vote was implemented with the store-schemas/18
  members at HEAD.

## Findings

Self-review round 1 (persona-code-reviewer): F1–F20, majors fixed in 36bfb70e (answer kinds validated, chat by
reference, envelope bounds, part-level `blocks` refused) and F13/F15/F16 doc corrections.
Self-review round 2: N1 (critical: the schema-required `decision_kind` was refused by the part reader), N2–N12; fixed in
42480288, with N2's log fallback withdrawn as dead code.
Self-review round 3: F-1 (a schema-valid part without `part_key` refused), F-2–F-13; fixed in e7210db8 and 2558a900;
the three items the operator accepted as open are in Residue.
Self-review round 4 (operator-authorized after the three-round budget): N-1/N-2 tests unable to fail, F-7/F-10; fixed in
2558a900. Budget exhausted; `self-review: budget-exhausted`, never reported `clear`.
PR comments (CodeRabbit, 21 findings on f5ec56de + 6 on bc9af44e + 2 on 0512444b): every thread was triaged, the
substantive ones fixed in 8eaa5cbe, 95dc779f, aa14a1e2 and their follow-ups, four declined with a reason (the `several`
vote representation, one-answer-per-lock-transaction, the post-none-fits revision, the listing's fail-soft presentation),
and every thread resolved. `review-gate` on the merge head: 0 unresolved, 0 body findings, `merge_allowed: true`.
Pre-existing test assertions removed or relaxed: none (only the `Answer` constructor arity in fixtures).

## Reviewers

- `coderabbit` (required, quota_limited, review_complete_after_handling): refused on quota at 20:19 (no review), was
  re-triggered after each 90-minute window (22:05, 23:06, 00:41), reviewed f5ec56de at 01:01 and its findings were
  handled; later heads bc9af44e, 0512444b were reviewed too (its check SUCCESS), and its later findings were fixed and
  resolved. Its reviews cover f5ec56de and the later heads; the remaining heads are covered by the standing
  authorization (every finding handled) and the clean `review-gate` read on aa14a1e2.
- `sourcery` (optional): refused every trigger — the pull request exceeds its 150,000-character limit. Recorded, never
  gated.

## Operator questions

1. "The three self-review rounds are spent … How do you want to proceed?" — options: proceed to the PR; run a fourth
   review round; stop. The operator selected **"Run a fourth review round"**; it ran on e7210db8 and its findings were
   fixed in 2558a900.

No other question was asked; no free-text operator message changed a gate.

## Rule check

- Guard: `guard: none` on this harness (unenforced); `{guard_log}` has no line for the run.
- Violation, self-reported: the first 15 files were drafted in the **main checkout** before the worktree existed; they
  were relocated into the worktree with `rsync` and the main checkout cleaned with `git clean` before any build. No
  build, commit or PR ever used the main copy.
- Read-class shell file operations the run issued: `grep -c 'answer_type' …DecisionEnvelopeReaderTest.java` and
  `date -u`. Each was exploratory; every other read used the file tools.
- A leftover blank-line edit in `QuestionRecord.java` was found by the post-merge status check; it was restored with the
  edit tool (never `git checkout`) and the tree was clean before `git worktree remove`, which ran without force.
- The merge brought a new `core-store/094` ADR; this plan's ADR was renumbered to `097` against `origin/main` (R11) and
  its references updated.
- The PR body carried `core-store/094` after the renumber; it was corrected through `pr prepare-body --for edit` and
  `pr edit`. The ADR-number and constant-refactor fixes on the final heads were made after CodeRabbit's last review of
  them; each is covered by the green build, the clean `review-gate` read and the Sonar read on aa14a1e2, and the one
  review thread naming the subject was resolved with its commit.
- Base copy: none created (no Done-when asked for a base-sha run); `cleanup_owed=false`.

## Build server

Setup preflight `down` (unreachable); every one of the 20 builds resolved `in_process_fallback` with reason
`unreachable`, none retried, none killed; mechanism counts: `in_process_fallback: 20, daemon_longpoll: 0`.

## Residue

- A part whose dependency the answer does not take stays open in the log; how the decision unit closes it is
  PLAN-V2-295's (recorded in ADR runtime-question/005 and the developer guide).
- The open-decision listing shows no support until the decision log that holds the votes exists (PLAN-V2-295 writes
  it); `DecisionStructure` accepts the votes unchanged.
- The worker envelope's recommendation is read with the part but not yet required, and the two-to-five option bound is
  not enforced by the envelope reader: both belong to the submit wiring of the decision unit.
- The assembly's worker stub (`plan-marshall-mcp`) was not read; its companion change was not opened.
- The spec's First Instruction names standing-rules revision r4 while the file is r8: a spec correction for the
  orchestrator.
- `PLAN-V2-23` keeps the `decision-engine` row and package file because the package continues with PLAN-V2-295.
