# Landing Analysis: PLAN-V2-254 — The closeout of PLAN-V2-197 and PLAN-V2-208: the worker port and the start probe

epic: pm-mcp-core-m2-m4-v2
workstream: WS-06
pr: #733 (merge commit `8844f0b33fe398b5481a3b95bddd0bca5707bd7b`, 2026-12-04)

> Landing record for one shipped plan. Written by the `analyze` verb (inbox scan, the sixty-fourth run, eleventh pass) after verifying the lane's claims against ground truth. The lane's message is `inbox/rb-v2-254-closeout-of-197-and-208-worker-port-and-start-probe-residue-001.md`; the lane is the runbook lane (harness `opencode`, model `deepseek-v4.1-flash/high`, guard unenforced). The landing is incomplete (`total_tokens`, `plugin_version` unknown), folded into the standing recurrence. Under R22 (standing-rules r8) only the false claims and the one lead below leave this record; every minor stays here.

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 — the release re-take, the close guard, the inexpressible choice, the zero-tool corpus context, the judge id | shipped-as-modified (the inexpressible-choice check is narrower than the grammar it protects) | `twoItemsOfOneCommitReleaseTheSharedCheckout` expects two `release` calls and the old code skips the second; `RoleGraderTest.aThrowingCloseKeepsTheOutcome` asserts `PM_WORKFLOW-102` through `LogAsserts` (the record is in `doc/log-messages/pm-workflow.adoc:19`, id 102 follows 100-101); `corpusContextLeavesAZeroToolItemUngraded`; `twoLongItemIdsThatAgreePastTheBoundShareTheJudgeId` (the slug cut is real, broader than the test: the fold `[^a-z0-9-]->-` alone collides `A/b` and `a-b`); `expressibleAnswer` `WorkerGradingHarness.java:119-129`, placed before `directory()` and so before any checkout |
| D2 — the order of `answerDelivered` (Q1 = B, state it), the count bound, the rotation | shipped-as-specified | stated in ADR 012, `WorkerCalls.java:94-96`, the guide and `aLateAnswerAfterTheHoldClosedArmsNothing`; ADR 027 "qualified by the room" is true for count 1 and for count at least 2 (`startWarm` computes `room()` before rotating); `aFreshRoleAtTheCountBoundLeavesTheNextItemUngraded` |
| D3 — the throwing offer, the replacement, the answer arms, the suppressions | shipped-as-modified (a symmetric leak remains) | `aThrowingOfferReleasesTheWorktree` (strict mock, one release), `aReplacementHandsTheSharedCheckoutOver` (a rotation that releases the shared path hits an unexpected call), the three answer-arm tests; `startFresh` (`:140`) and `startWarm` after `rotate(directory)` stay outside the `try` |
| D4 — the statements (enum, ADR, specification, watch E33) | shipped-as-specified | `ClosingReason`, ADR core-role/009, `01-roles-and-configuration.adoc:357`, PM-WATCH-DISP-77 |
| D5 — the probe in flight, the refusal write, the gate decline, the fixture bound | shipped-as-specified | `aSecondStartLeavesTheProbeInFlight` and `aDrainedStartLeavesTheProbeInFlight` fail if `probeAdmitted` is set early; `aThrowingRefusalWriteReleasesTheSlot` count 0 matches `declineRefused`; the 1 ms fixture bound: no arm passes vacuously (the arm that depended on the 30 s default is rebuilt over the production bound) |
| D6, D7, D8 — the register contract, the throwing registration, the clock seam | shipped-as-specified | `aThrowingRegistrationLeavesTheDocumentedState` pins the documented state (worker running, slot held, no generation, probe declined); the `(Duration, LongSupplier)` constructor and the 25 ms wait slice |

The carried 48(e) bullet "dropped as a separate change" is justified: current items use the project checkout for both forms (`directory` `:213-217`), pinned by `warmServesOneWorker` and `sameDirectoryWithoutNoteKeepsTheWorker`. The lane's counts are right: `WorkerJudgeScorerTest` 9 test methods (8 before), `ClosingReasonTest` 4 methods, `WorkerGradingHarnessTest` 26 to 32.

Files outside the Expected Surface: `ItemWorktrees.java`, `WorkflowLogMessages.java` and `doc/log-messages/pm-workflow.adoc` (R12), `GraderFixtures.java` (all disclosed); the two `AwaitingBounds*Test` re-indentations are not in the squash diff (net zero or already on `main`); `SubWorkflowExecutionTest.java` is in the diff (`throws IOException` widened to `throws Exception`, an import dropped) but appears in the lane's message only under "Rule check" as `3d72d51e5`, not in its surface-drift list.

## Three-Layer Analysis

One read-only leaf (`execution-context-level-3`, `orchestrator.analyze`) read the 30-file diff, the spec and the landing message; the orchestrator re-read the decisive claims at their lines (`expressibleAnswer` and `answerParameter`, the grammar `02-link-grammar.adoc:96,101`, `room()` and `startWarm`) and re-read the review gate (`review-gate --pr-number 733`: 0 threads, 0 body findings, merge allowed) and Sonar (`pullRequest=733`: 0 issues). By reading: no build, no test run, no write; the lane's job logs, mutation runs, timings and counts of tests run are in `.plan` and unread.

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity |
|---------|-------|---------|----------|
| L1-1 | Done-when 1(a) demands failure "at `1e7f3275` on the old code", a base far behind `main` with no executor: unproducible as written; the operator accepted the HEAD mutation run. A testable clause is "fails with the fix removed" | checked | confirms |
| L1-2 | Part B's Done-when "the existing start tests hold unchanged" contradicts D5(c), which rewrites `aGateDeclineSettlesTheProbe`, and D5(d), which changes the fixture default; D8 asks for a production clock seam while saying the default is unchanged; the lane read it as "start tests that assert a passing start" | checked | confirms |
| L1-3 | D1(c) names only `|` and `]`, while the grammar the choices render into is stricter (see Layer 3) | checked | refutes |
| L1-4 | D2(b) asks only to state the count-bound behaviour, not to resolve it, which leaves the hazard below without an owner | checked | confirms |

### Layer 2 — Implemented

All eight deliverables trace to production code and a test that can fail (table above). Minors:
- The mutation runs for the stray and late answer arms are not shown (D3(b) asked for one); only the two harness tests and the control `aWrongTaskAnswerArmsNothing` are named.
- "No behaviour of a passing start changes" holds for the deadline (still captured at entry) but omits that the production wait now wakes every 25 ms (`WAIT_SLICE_NANOS`); the new constructor and the slice are exercised only through the interleaving test, `HarnessStartSpacingTest` was not extended.
- `StartSpacingInterleavingTest`: "no test compares an elapsed time with the bound" is literally true (an injected clock), but the 200 ms "still held" assertions are negative evidence over real time and can pass vacuously on a slow host, and the 500 ms positive waits can flake under load.
- New tests carry literals not marked as contract (`new IllegalStateException()` with "the offer failed", the judge prompt strings, `"review/" + "a".repeat(250)`, which hard-codes the slug bound instead of deriving it from `ImportedItem.ID_MAX_LENGTH - JUDGE_ROLE.length() - 1`); `|` is untested in `aChoiceWithTheEnumSeparatorsIsRefused` (only `]`).

### Layer 3 — Correct

- **False claim (carried, re-read at the lines):** `WorkerGradingHarness.java:119-129` refuses a choice only for `|` and `]`; the grammar `enum_val = alpha , { alpha | digit | "_" | "-" }` (`02-link-grammar.adoc:96,101`) refuses every other character and a leading digit, so a choice with a space, `[` or `.` still yields an ill-formed `enum[...]`, and the Javadoc of `answerParameter` (`:435-436`, "only receives choices it can express") is stronger than the check. The lane filed `[` as "accepted/out of scope"; the gap is wider. The validation is placed correctly before any checkout. No other validator in `pm-core` checks the grammar. Whether the assembly's `ItemTaskOffers` renders its own enum for warm items is unknown, and the refusal applies to every form while the enum envelope is built only for `FRESH && !zeroTool` (`:383`), so a `|` choice is also refused for forms that never render it (not shown by reading).
- **Symmetric leak (carried):** D3(a) releases the checkout when `offers.offer` throws, but `startFresh` (`:140`) is outside the `try`: a throwing `workers.start` (documented `@throws RuntimeException`) leaks the checkout taken at `:218`; in `startWarm` a throw after `rotate(directory)` has handed the checkout over leaks it too. `ItemWorktrees`' "no checkout of a run outlives the run" is false on this path. The run aborts on the throw, so the impact is low.
- **A lead the lane's own hypothesis confirms, not carried (not shown by reading):** `fresh()` neither ends the fresh worker nor adds it to `ended`, and `WorkerSupervisor.existing()` counts every non-terminal generation of the role and form, so a role with `count` N declines item N+1 until the supervision pass registers an earlier exit; with count 1 almost every item after the first is ungraded, and the new test uses a fixture whose worker never exits, so it pins the window as permanent. ADR 027 states "stays ungraded for that run", true but not a way to make the role gradable. The spec asked only to state it and the operator selected "(B) State the order" and (B) for Q2; whether the assembly's offer returns only after the exit is registered is not visible here. Recorded as a watch for the operator; it is not a deliverable (no evidence a caller reaches the permanent window).
- Minors kept here: `@SuppressWarnings("java:S1181")` sits on methods that catch `RuntimeException` (S1181 is Throwable/Error; Sonar reports 0), and the cited specification (Model Work § Grading) does not name the handler, only ADR 027 does; the close guard and `PM_WORKFLOW-102` are described only in a code comment and the log record (ADR core-role/009 still says only that `close()` runs in a `finally`, the port Javadoc is untouched: R14); `WorkerSupervisor.java:329-333,495-506` "a clock failure is the only runtime failure it can raise" is stronger than the code (the spec itself names a `WorkerGeneration` constructor violation) and its backticks render literally in `/** */`; `ClosingReason.java:15-28` keeps the rationale that the other protocol reasons "run under a qualified role and no deadline", unverified, and a role under grading is not yet qualified; "owner-register E33" is cited in a Javadoc and two ADRs and is defined only in the epic ledger, and ADR 024 says "this plan records" with no plan named; the interrupt behaviour of `awaitTurn` is recorded as "intended" in ADR 024 with no reason beyond "the spacing only delays" (two starts of one harness can overlap after an interrupt, in tension with PM-WORK-3).

**Layer 3 not shown by reading:** every mutation run, build and test count, the timings (210.1 s to 0.087 s, 1.167 s to 0.459 s), the Sonar read beyond the plain-HTTP check, `owner-register E33`.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md § Code Standards | assertion messages of 20 to 60 characters | conforms | scripted over every added line |
| CLAUDE.md § Code Standards | generators; literals only where the contract and said | partial | the unmarked literals above; no `Random`, no `UUID.randomUUID()` |
| CLAUDE.md § Code Standards | no AAA comments; `@DisplayName`; no new fake; every LogRecord asserted and documented | conforms | `GRADING_HARNESS_CLOSE_FAILED` asserted by its constant |
| CLAUDE.md § Code Standards | generic catch only with `@SuppressWarnings` and reason | partial | the key does not match the catch (minor) |
| R14 | Javadoc, ADR, guide and test agree | partial | the close guard is in neither ADR 009 nor the port Javadoc |

## Metrics and Anomalies

- Tokens: `unknown`; `plugin_version` unknown; executor 0.1.2235 equal to the lane's (`match`).
- Duration: one daemon bound expiry (`package -pl pm-runtime -am` killed at the learned 416 s bound after 6,003 green tests, re-submitted with `--timeout 1331`, 560 s); SonarCloud failed twice on its own service error (HTTP 500) before the clean analysis; coderabbit reviewed `f11bd628` and `0777e378`.
- Anomalies: the lane's own rule breaks (two piped `ls` listings); four operator questions; `1e7f3275` has no executor, the HEAD mutation run was accepted on the operator's word.

## Routing and Merge Behavior

- Review: `coderabbit` (required): one inline finding and one body finding, both fixed and the thread resolved; reviewed `0777e378` with no actionable comments; `sourcery` refused on quota. Re-read: 0 unresolved threads, 0 body findings, merge allowed, equal to the landing.
- CI/merge: merged through the merge queue as `8844f0b33` (merge-group run 47322299591).
- Sonar: `sonar_open_new_issues=0` against the plain-HTTP read `pullRequest=733` (issues 0): equal.

## Reconciliation Actions

- [x] row `status` → `shipped`; `pr` `733`; `landing` `landings/PLAN-V2-254.md`; `plan_marshall_plan_id` `v2-254-closeout-of-197-and-208-worker-port-and-start-probe-residue`
- [x] epic.md narrative reconciled
- [x] the false claim and the symmetric leak appended to PLAN-V2-146 as deliverable 6 (WS-06, the same `runtime.worker` package; no new plan); every minor stays in this record
- [x] resume anchor updated; `queue-view.md` regenerated

## Follow-Ups

- PLAN-V2-146, deliverable 6: the enum check against the grammar and the leak on a throwing start.
- The count-bound lead (a fresh role with `count` N and a worker that exits late): the operator's, with the assembly's offer; recorded in `epic.md` § Watches.
