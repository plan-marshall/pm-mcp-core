# Landing Analysis: PLAN-V2-262 — The closeout of PLAN-V2-191, 194, 212, 196 and 207: the controls, the caps rule and the landing subject

epic: pm-mcp-core-m2-m4-v2
workstream: WS-01
pr: #741 (merge commit `f7a67ff05`, 2026-12-04)

> Landing record for one shipped plan. Written by the `analyze` verb (inbox scan, the sixty-fourth run, fourteenth pass) after verifying the lane's claims against ground truth. The lane's message is `inbox/rb-v2-262-closeout-of-191-194-212-196-207-controls-caps-and-landing-subject-001.md`; the lane is the runbook lane (harness `opencode`, model `deepseek-v4.1-flash/high`, guard unenforced). The landing is incomplete (`total_tokens`, `plugin_version` unknown), folded into the standing recurrence. Under R22 (standing-rules r8) only a blocker, major, false claim or test that cannot fail leaves this record; the rest stays here.

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 — the 191 controls | shipped-as-specified | 1(a) `RemovedSchemaMembersTest` (`:470-499`, a valid `merge_conflict` case proves the validator live), 1(b) `CompiledInvariantsTest` (`:348-395`, built over the parsed definition, the link form included), 1(c) `QuestionRecordCodecTest` (`:321-342`), 1(d) `RegistriesAndRecordsTest` (`:225-288`, the enum iterated at run time, `init` refused by type only with a positive control): each fails under its named mutation by hand-trace |
| D2 — the 194 residue | shipped-as-specified in code and tests, documents incomplete | `JudgeCheck.current` and `Verdict.of` share `staleness()` and `hasVerdict()` (`JudgeCheck.java:101-125,254-256`); the `hasVerdict` arm is no longer tautological (`JudgeCheckTest:156-204`, expected reason lists as literals); answer (B) is `RoleGrader.java:222-227` with `RoleGraderTest:279-310` (writes 0, no qualification record, prompts grow across the second grading); `followsReference()` is gone; four texts still state the old rule: L3-1 |
| D3 — the 212 residue | shipped-as-specified | `LessonClaimTest.unclaimedInTransaction` (`:421-444`, reads the file back), `CompiledInvariantsTest.mergedWithoutTheCleanupIsReported` (`:212-230`, its find text cannot hit `pr_merged`), `FinalizeInvariants` untouched, the row narrowed |
| D4 — the documents | shipped-as-modified | ADR `workflow-verify/046` is true against `InitInvariants:70-81` and the pre-191 loop; the watch items `DSL-50/51/52` and `DISP-87` exist with resolving anchors; ADR 008 and `core-role.adoc` carry false or stale sentences, `DISP-87` cites the wrong requirement, the narrowed row drops four statements owed nowhere: L3-1, L3-3 |
| D5 — the caps rule | shipped-as-modified, one named place missed | `CommitAttemptCaps:24-37`, `CommitAttemptCounter:24-37`, `core-store.adoc:336-355`, ADR 087, `status.schema.json:254` and `timeouts/01:630` are corrected; `core-store.adoc:358-359` ("a changed tree still ends the loop through the frame cap", the place spec 5(a) named at `:357-358`) is unchanged and unqualified; the lane's search for "ends the loop" missed it because the phrase wraps across two lines: L3-2 |
| D6 — the bracket statements | shipped-as-modified (6(a), (b), (c), (e) shipped; 6(d) reworded) | the Javadoc and ADR 011 statements match `BRACKET_PATH`; the reworded kept values (`GitStageAndCommitPrimitiveDeclarationsTest:261-263`) give the same result with an ASCII letter, so the Done-when's ASCII clause is vacuous for them (the spec contradicts itself under the permitted option); the leak and bracket pins (`:245-258`, `:277-292`) do fail the swap by hand-trace |
| D7 — the landing subject | shipped-as-specified | strip at `GitResolveMessagePrimitive.java:214-223`; `bodyWithLeadingLineBreak` fails with the strip reverted; the CRLF, `Co-Authored-By:`, empty-body and over-length pins hold (the exact 2000-code-point boundary is pinned in `CommitMessagesTest:85-96`, not here); `noPullRequestTitle` checks names; ADR 013, the guide and `06-reusable-sub-workflows.adoc:303` agree |
| D8 — the records | shipped-as-specified | `PM-WATCH-DSL-52` records the assembly's `finalize.land-main` binding (owner-register E32); both corrected narrative claims are true (`cd92892c` is the one-file `IconStoreTest` rewrite and its parent is the merge `ad00d99d`; `prTitle` appears at `aae07cfa` in four ADR 013 prose lines and in no test) |

Files outside the Expected Surface: `timeouts/01` and `status.schema.json` (declared by the lane), and also `doc/Traceability.adoc`, `workflow-verify.adoc` and `core-role.adoc`, which spec 4(c) itself edits while its own "Not surface (R19)" line lists them (the spec contradicts itself; the lane's delta names two of five). The diff is 39 files, +745 -124.

## Three-Layer Analysis

One read-only leaf (`execution-context-level-3`, `orchestrator.analyze`) read the diff, the spec and the lane's message; the orchestrator re-read the decisive points at their lines (`core-store.adoc:355-360`, `RoleGrader.java:56-60,197-203`, `workflow-model.adoc:105-111`, ADR `core-role/008:37-40,69-73`), the review gate (`runbook_lane review-gate --pr-number 741`: 0 threads, 0 body findings, `all_handled`, merge allowed) and Sonar (`pullRequest=741`: 0 issues, gate OK). By reading: no build, no test run, no write.

### Layer 1 — Specified

- L1-1 (info): the Done-when of 6(d) ("the pins of 6(d) fail when the guarded character is replaced by an ASCII letter") contradicts the permitted reword ("ends in a BMP name character"); the lane's claim is right.
- L1-2 (info): the `test-first` / `fails at <sha>` wording is not unsatisfiable in principle: reverting the production hunk in the working tree is the same as the old code and the lane did that; only the literal detached-sha run was blocked by the environment (`executor_in_worktree: absent` at `394e868c` and `aae07cfa`). The spec also contradicts itself: "tests first" for controls that pin shipped behaviour has nothing to fail first. The lane's `mutation-after` is the right reading.
- L1-3 (minor): spec 4(c) edits files its own "Not surface" line names.

### Layer 3 — Correct (the carried findings, appended to PLAN-V2-260 deliverable 12(e))

- **L3-1 (false claims, documents that disagree with the code after D2(c)):** the new rule (a measured check without a verdict refuses, is not stored, the next grading measures again) is stated at `RoleGrader.java:197-203` and tested, and four texts say the old one: the class Javadoc `RoleGrader.java:58-59` ("the grading never runs such a check again, the caller does"), `workflow-model.adoc:107-110` (the same sentence and "runs and writes the project set's `judge-check.json`"), ADR `core-role/008:39` ("the caller the specification names runs the check again": the specification names no actor, as the ADR's Consequences and `PM-WATCH-DISP-87` say), `:70-72` ("the check record is written where the check runs", false for a measured check without a verdict) and its Alternatives bullet `:58-61` not scoped to a stored record, and `core-role.adoc:251`. Spec D4(b) asked for the rule "once, without contradiction".
- **L3-2 (false claim, D5 not met at a named place):** `core-store.adoc:358-359` as above.
- **L3-3 (minor, carried with the others):** the narrowed `INV-FIN-6` row (`04-ast-node-model.adoc:246`) says a late `stepped_out` call "targets `finalize.hand-back`"; `FinalizeInvariants:278-284` also accepts a fallback exit (`RemediationInvariants.isFallbackExit`); the narrowing dropped four statements (the worktree removal in the clearing transaction, `hand-back` the only fallback state, `emit-landing` never pruned for an epic plan, `archive-plan` last) and `PM-WATCH-DSL-51` names only the two routes; `PM-WATCH-DISP-87` anchors `PM-WORK-4` (Consultation through the Server) where the judge instrument check belongs to `PM-WORK-6` (Role Qualification).

### Minors kept here, no deliverable

- 5(c) reflow was not done for ADR `core-store/087:50-56` (ragged at 77, 88, 90 and 101 columns); new Javadoc and comment lines in `GitStageAndCommitPrimitive` (`:77-80`), `CommitAttemptCaps` (`:24-25,29`) and `GitResolveMessagePrimitive` (`:201-205,219`) run to 122 to 136 columns, the problem 5(c) targeted.
- The `BRACKET_PATH` field Javadoc (`GitStageAndCommitPrimitive.java:172-175`) still says "at least two segments", the simplification 6(b) corrected elsewhere; ADR 011:82-86 and the Javadoc still say "a longer segment starting with one … keeps its name" while the reworded kept values pin "ends in a BMP name character"; supplementary `Nl`/`No` characters are unpinned.
- `GitResolveMessagePrimitiveCallSiteTest:140`: the display name labels the case "(a refused composition)" while asserting it is not refused; `body.replaceFirst("^[\r\n]+", "")` strips only a leading line break (a body that starts with spaces and then a line break is still refused; unpinned, benign); the no-body branch returns the message unstripped and the comment says `withTrailer` strips again (it does, `CommitMessages:113`, and only validation matters there).
- `PM-WATCH-DSL-51` says "the `local_only` route of `finalize.merge-gate`" where the specification bullet names `local_only` of `merge.gate-entry`; ADR 013:55 still says "the `finalize.land-message` slot" where the slot is `landing_message` (pre-existing).
- `RegistriesAndRecordsTest` asserts the `init` refusal by type only (a positive control keeps it meaningful); the CRLF literal's contract appears only in a display name.
- `AwaitingBoundsCheckTest:434-455` is a re-indent from the pre-commit rewrite, unrelated to the plan and declared by the lane; whether it sits in its own commit is not shown by reading.
- CodeRabbit's outside-diff finding (derive the parser vocabulary from the enum) was declined by the lane as a production change outside the plan; it stays a candidate for a later plan and is carried here, not staged.
- Not run: the 6(e) non-UTF-8 locale check (a routed build inherits the daemon's UTF-8 environment), as the lane states.

**Layer 3 verdict:** no blocker and no test that cannot fail; the controls and the new behaviour tests are real. One false claim at a named place (D5) and a cluster of documents that disagree with the changed rule (D2/D4), all in texts. **Not shown by reading:** every log id (`d2289ce`, `75b7f5d`, `d9e7683`, `84a3704`, `38890bc`, `ebc767f`, `25700589`, `7faea2a`, `ec2d82b`, `85050f1`, `29b2280`, `bc951ba`, `e9d809e`), the 13,708-test full verify, the parser's acceptance of the link-form fixture beyond the lane's statement, whether any changed file carries stray tool-call markup, and the assembly's finalize unit passing `INV-FIN-6`.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md § Code Standards | assertion messages 20 to 60 characters | conforms | the new messages checked are 22 to 51 characters |
| CLAUDE.md § Code Standards | generators; `@DisplayName`; no AAA comments; no new fake (`followsReference()` removed); no generic catch; Optional only as return | conforms | contract literals are named in the display names |
| spec D4(b), R14 | the rule once, without contradiction, documents and code in one commit | deviates | L3-1 |

## Metrics and Anomalies

- Tokens: `unknown`; `plugin_version` unknown; executor 0.1.2235 equal to the lane's.
- Anomalies: two exact-sha base runs impossible (executor absent in a detached tree); two operator questions answered by selection (narrow the row; state the refusal); Sonar found `java:S6213` at the first head, fixed in `4a19c5698`; CodeRabbit filed four inline findings at `0e34e62ab`, fixed in `0b49200ba`.

## Routing and Merge Behavior

- Review: coderabbit reviewed `0e34e62ab` (four findings fixed, threads resolved; one outside-diff finding declined with a stated reason). Re-read: 0 unresolved threads, 0 body findings, merge allowed, equal to the landing.
- CI/merge: merged through the merge queue as `f7a67ff05`.
- Sonar: `sonar_open_new_issues=0` against the plain-HTTP read `pullRequest=741` (issues 0, gate OK): equal.

## Reconciliation Actions

- [x] row `status` → `shipped`; `pr` `741`; `landing` `landings/PLAN-V2-262.md`; `plan_marshall_plan_id` `v2-262-closeout-of-191-194-212-196-207-controls-caps-and-landing-subject`
- [x] epic.md narrative reconciled
- [x] L3-1 to L3-3 appended to the staged PLAN-V2-260 as deliverable 12(e) (no new deliverable; no staged plan of WS-01 exists, and 260 already collects the statements that disagree with the code); every minor stays in this record (R22)
- [x] resume anchor updated; `queue-view.md` regenerated

## Follow-Ups

- PLAN-V2-260 deliverable 12(e) (staged, 12 deliverables).
- Carried here, staged nowhere: the parser-vocabulary derivation (CodeRabbit outside-diff) and the minors above.
