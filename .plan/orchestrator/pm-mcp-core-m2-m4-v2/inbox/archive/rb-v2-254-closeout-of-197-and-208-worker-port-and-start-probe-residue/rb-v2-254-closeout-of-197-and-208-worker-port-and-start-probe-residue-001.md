envelope_version=1
sender_type=plan
sender_id=rb-v2-254-closeout-of-197-and-208-worker-port-and-start-probe-residue
epic=pm-mcp-core-m2-m4-v2
kind=landing
created=2026-12-04T11:16:30Z

```landing-facts
schema=landing-facts/1
plan_id=rb-v2-254-closeout-of-197-and-208-worker-port-and-start-probe-residue
epic=pm-mcp-core-m2-m4-v2
pr=#733
merge_state=merged
cleanup_owed=false
deliverables_total=8
deliverables_done=8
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

# Landing — PLAN-V2-254

Merged as `8844f0b33fe398b5481a3b95bddd0bca5707bd7b` through the merge queue (merge-group run 47322299591, success). Standing rules: r7 — R02, R05, R06, R07, R08, R10, R11, R12 (no new record beyond the close warning), R14, R19, R20; Part B's R13, R14, R18, R19, R20. The spec read `spec_source=ledger_worktree`, no `spec_differ`. `executor-skew` answered `match` (executor and lane 0.1.2235).

## Deliverables

All eight are fully met. Per Done-when:

- **Deliverables 1–4 hold at the head; the Q1 answer is in the landing and the PR.** Met, `none`: D1 (a) release re-take `WorkerGradingHarnessTest.twoItemsOfOneCommitReleaseTheSharedCheckout`; (b) close guard `RoleGraderTest.aThrowingCloseKeepsTheOutcome`; (c) inexpressible choice `WorkerGradingHarnessTest.aChoiceWithTheEnumSeparatorsIsRefused`; (d) zero-tool corpus-context `corpusContextLeavesAZeroToolItemUngraded`; (e) judge id `WorkerJudgeScorerTest.twoLongItemIdsThatAgreePastTheBoundShareTheJudgeId`. D2 (a) (B) ADR 012/`WorkerCalls`/guide + `aLateAnswerAfterTheHoldClosedArmsNothing`; (b) `WorkerGradingHarnessTest.aFreshRoleAtTheCountBoundLeavesTheNextItemUngraded` + ADR 027; (c) ADR 027 qualified by the room, `laterItemStartsAfterTheEndedWorker` unchanged. D3 (a) `aThrowingOfferReleasesTheWorktree`, `aReplacementHandsTheSharedCheckoutOver`; (b) the three answer-arm tests; (c) `PlantedCnItemTest` comment; (e) `@SuppressWarnings("java:S1181")` with reasons. D4 (a) enum/ADR/spec/watch; (b) schema; (c) ADR 027; (d) PM-WATCH-DISP-77 E33. Q1 = (B), recorded here and in the PR.
- **1(a) fails on the old code and passes after; 3(a) fails on a scratch mutation; under (A) a test per state.** Met as substituted, `mutation-after`: `twoItemsOfOneCommitReleaseTheSharedCheckout` failed with the re-take line removed at `12626bd5`, log `1c79249da2874e7696db37f9f98d7d8c`; `aThrowingOfferReleasesTheWorktree` and `aReplacementHandsTheSharedCheckoutOver` failed on their scratch mutations, log `47c5b9fc5974454589907ade617b7876` (control `aWrongTaskAnswerArmsNothing` passed). The `1e7f3275` base tree was blocked (no executor) and the operator accepted the HEAD run. (A) not taken.
- **No stronger sentence, no dead link, no tool-call markup.** Met, `none`: the changed Javadoc/ADRs/specification read against the code after three review rounds; no `xref`/`link` added; the changed trees carry no `</content>`, `</invoke>`, `<parameter`, `antml:`.
- **Build: `verify -Ppre-commit` and `test -pl pm-core,pm-workflow,pm-runtime -am`.** Met, `none`: the reactor `verify -Ppre-commit` green (13,646 tests) on the final head, log `68dea622b2774c9ca0038aca24b885d6` then re-run to stability at `9818550cf77546af9682d9127b9e2e66`; the module runs pm-runtime 9,163 (`ad48631330634624b53121859bb29099`) and pm-workflow/pm-core 9,203 (`07ac4a79696f46b9bbbdee569630c78b`).
- **Sonar: 0 or operator-selected keys.** Met: `read_open_issues` confirmed `0` on the merge head `3d72d51e5`; `sonar-gate` `no_open_issues`; quality gate `ok`.
- **Deliverables 5–8 hold; Q2 in the landing and the PR.** Met, `none`: D5 (a) `aSecondStartLeavesTheProbeInFlight`, `aDrainedStartLeavesTheProbeInFlight`; (b) `aThrowingRefusalWriteReleasesTheSlot` count assertion; (c) `aGateDeclineSettlesTheProbe` second start; (d) fixture 1 ms + `SupervisionPassTest` arm over the production bound. D6 (a)–(e); D7 (B) `aThrowingRegistrationLeavesTheDocumentedState`; D8 clock seam. Q2 = (B).
- **5(a) fails on the scratch mutation; under (A) the test of 3 fails on the old code.** Met, `mutation-after`: the three tests failed under the mutation (`probeAdmitted` before `holds()`, `settleProbeUnlessStarted` always declining), log `674eaec5ab564015bd81cada07eaf8b0`. (A) not taken.
- **No stronger sentence, link, markup (Part B).** Met, `none`, as above; ADR 024 now holds the interrupt record its citations name.
- **No behaviour of a passing start changes.** Met, `none`: the production spacing is entry-anchored with the same compiled bound; the start tests that assert a passing start are unchanged; `aGateDeclineSettlesTheProbe` was strengthened as D5(c) requires; the supervision-pass arm keeps its discriminating bound.
- **Build: `verify -Ppre-commit` and `verify -pl pm-runtime -am`.** Met, `none`: the reactor gate above covers both; the per-head module runs are listed.
- **D3(d), the carried 48(e) bullet and the counts I read.** The "a warm run shares the checkout for CURRENT items" bullet is **dropped as a separate change**: CURRENT items already use the project checkout for both forms, and `warmServesOneWorker` and `sameDirectoryWithoutNoteKeepsTheWorker` pin it; no diff line was owed. Counts read at the merge head: `WorkerJudgeScorerTest` 9 `@Test` methods (8 before the collision test), `ClosingReasonTest` 4 methods.
- **D5(d) timings.** `WorkerGradingHarnessTest` 26 tests / 210.1 s before, 32 / 0.087 s after; `StartSpacingInterleavingTest` 8 / 1.167 s before, 8 / 0.459 s after (maven logs `2026-12-02-192230`, `2026-12-03-223539`).

## Personas and skills

persona-implementer for D1, D2, D6, D7, D8; persona-module-tester for D3, D5; persona-documenter for D4; persona-code-reviewer for the three self-review rounds and the PR triage. Domain skills read before work: java-core, java-null-safety, javadoc, junit-core, cui-testing (pm-dev-java/pm-dev-java-cui) and ref-asciidoc (pm-documents), with their core standards. Surface drift, all reported: `ItemWorktrees.java` (D1's Javadoc, R19), `WorkflowLogMessages.java` and `doc/log-messages/pm-workflow.adoc` (R12 for the close warning), `GraderFixtures.java` (`closeFailure`), and the two `AwaitingBounds*Test` files (pre-commit re-indentation, own commit `2d86d54f`).

## Hypotheses

- D1(c) "a choice with `|` or `]` changes the enum type": confirmed — the type is rendered as `enum[a|b]` (`WorkerGradingHarness.answerParameter`), and the new test pins the refusal.
- D1(e) "two ids agreeing in the first 250 characters map to one judge id": confirmed — `WorkerJudgeScorer.slug` cuts to `ID_MAX_LENGTH - JUDGE_ROLE.length() - 1`; `twoLongItemIdsThatAgreePastTheBoundShareTheJudgeId` pins it.
- D2(b) "a fresh role at the count bound declines item N+1 while an earlier worker is non-terminal": confirmed — `aFreshRoleAtTheCountBoundLeavesTheNextItemUngraded`; ADR 027 states it.
- D5(b) "no test pins a held guard's in-flight probe": confirmed — the two new tests fail under the mutation.
- D6(d) "the lease/spacing gap cannot be reached by a test": confirmed by reading; the `startOne` Javadoc states why no unchecked throw escapes.
- D7 "`register()` throws only through a contract violation": the documented state is pinned by a clock failure; `startOne`/`register`/ADR 024 name it.

## Findings

- Self-review round 1: close-lives-in-the-assembly (fixed), warm-share release rule overstated (docs narrowed), the enum refusal leaked a taken checkout (validated before checkout), register reads the clock (statements corrected), "slot until process ends" unproven (narrowed), suppression reasons (corrected), `duration_ms` undescribed (described).
- Self-review round 2: residual finally comment (fixed), E33 mapping (corrected to implements/maps/wires/calls), ADR 024 interrupt record (added), two spacing arms removed and windows widened (restored, 500 ms), owner-claim bound (reverted to entry-anchored), exception out of the port (item left ungraded), specification/watch "a refusal" (removed).
- Self-review round 3: ADR 027 rotation sentence false for `count >= 2` (qualified by the room), `java:S112` vs `java:S1181` on the catches (changed), fixture 1 ms deadened `SupervisionPassTest:1219` (that arm rebuilt over the production bound; the fixture stays short). Info: the marginal "entry" wording, the pre-existing null-answer case, `[` outside the spec's named separators — accepted/out of scope.
- CI: `build (25)` red twice on a SonarCloud service failure (`CE Task finished abnormally`, HTTP 500), not a test failure; the operator chose wait-and-retry, the rerun passed.
- PR comments: CodeRabbit inline "synchronize wait entry" — fixed in `10ce7b2a`, then its follow-up (signal after the clock read) fixed in `739b57bd`; CodeRabbit body "a failed scenario can leave a start thread running" — fixed in `10ce7b2a` (threads tracked, interrupted, joined). Sourcery refused on its own quota (optional, not gating).
- Sonar findings on the first successful analysis (5) were fixed in `0777e378` (one break in the spacing wait, two unnecessary `throws`, two single-invocation `assertThrows` lambdas); the re-analysis is `0`.

## Reviewers

- **coderabbit** (required, quota-limited, review_complete_after_handling): reviewed `f11bd628` (COMMENTED, 1 inline + 1 body finding) and `0777e378` (reviewed, no actionable comments, low risk). Both findings handled; thread replied and resolved; `review-gate` true on the merge head. No re-trigger after the later heads (the standing exemption).
- **sourcery** (optional): refused on quota at 2026-12-04T07:44; optional, not gating, no re-trigger attempted before its window.

## Operator questions

1. "Q1 answerDelivered order — (A) accept again / (B) state the order": options (A)/(B), recommended (B); selected **(B) State the order**.
2. "Q2 register() throwing — (A) close it / (B) state it": options (A)/(B), recommended (B); selected **(B) State it**.
3. "1(a) Done-when names `1e7f3275`; the base worktree has no executor; accept the HEAD run or leave it not met?": options accept (recommended) / not met; selected **Accept the HEAD run**.
4. "PR #733 is blocked by a SonarCloud service failure; wait and retry / merge now with the gap / stop?": selected **Wait and retry**.
Free text: none acted on.

## Rule check

- `guard: none` on this harness (opencode has no pre-tool-use hooks), so nothing was enforced and no guard-log line exists; this is reported as unenforced, not as "all kept".
- My own rule breaks: two shell file listings with a pipe — `ls pm-runtime/target/surefire-reports | tail -5` and `ls -t .../build-results/pm-runtime | head -8`. Both were read-only inspections; no repository content was changed by them. No `sleep`, no inline Python, no CI CLI, no build wrapper was run directly.
- Spec read: `spec_source=ledger_worktree`, no `spec_differ`; `executor-skew: match` (0.1.2235).
- Restarts: none. Sub-agents: three self-review rounds, no killed agent, no re-dispatch.
- The two `AwaitingBounds*Test` rewrites and the merge-time `SubWorkflowExecutionTest` rewrite are separate commits (`2d86d54f`, `3d72d51e5`), as the spec requires.

## Build server

- Setup preflight: `ready` (registered, version 1). Landing-time resolve also reports `ready`.
- Mechanisms: every build was `daemon_longpoll` (routed); no `in_process_fallback`, no degraded routing, no launch-fault retry.
- One daemon bound expiry: job `461520983be547e4af2427297fedb310` on `package -pl pm-runtime -am` was killed at the learned 416 s bound after 6,003 green tests; re-submitted with `--timeout 1331` (job `6f1ebce9abdf4f48b4f81cd5b53d6bd0`, 560 s, green). No `killed` job.
- `runtime_stamp_reason`: none. `plugin_version` is `unknown` from the runtime stamp.

## Residue

- The `1e7f3275` base-sha run remains unproduced (no executor at that tree, per §1); its evidence is the accepted HEAD mutation run.
- SonarCloud's CE failed twice on a service error before recovering; the final analysis is clean.
- `executor_in_worktree` is `absent` at landing time because the worktree was removed after the merge, as the cleanup requires.
