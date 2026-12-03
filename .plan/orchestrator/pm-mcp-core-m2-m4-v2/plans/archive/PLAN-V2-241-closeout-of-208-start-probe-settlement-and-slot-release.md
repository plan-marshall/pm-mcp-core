# PLAN-V2-241: The closeout of PLAN-V2-208: the isolation of another start's probe that no test pins, the `@throws` and `awaitTurn` sentences stronger than the code, the worker that `register()` leaves unregistered, and the wall-clock bounds that need a clock

epic: pm-mcp-core-m2-m4-v2
workstream: WS-06
origin: the three-layer analysis of the landing of PLAN-V2-208 (`landings/PLAN-V2-208.md`, #697 `8e1f738b`, the orchestrator's analysis of 2026-12-01, a read-only leaf whose decisive points the orchestrator re-read at their lines): no blocker and no defect a caller can reach; one isolation the spec names as a design point and no test pins, two Javadoc sentences stronger than the code, a gap of the lease handoff that is unreachable today, and the two items PLAN-V2-208 carried and did not adopt (L3-6 `register()` throwing after a started worker, L3-9 the wall-clock bounds of `StartSpacingInterleavingTest`), whose named home, PLAN-V2-126's carried items, is not a staged plan. Staged by the orchestrator as one small plan. PLAN-V2-208 was delivered as specified except for the clause it reported as not met (D1(e) cannot fail at the base); nothing here reopens it.
lane: runbook

> Staged plan spec — one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off.
> Lives at `plans/PLAN-V2-241-closeout-of-208-start-probe-settlement-and-slot-release.md` and is queued as one row file, `queue/PLAN-V2-241.json`,
> in the epic ledger (lane `runbook`). The orchestrator EMITS the command below; it never launches the plan inline.
> This spec is SELF-SUFFICIENT together with the standing rules its First Instruction names.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-m2-m4-v2/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with their revision (`r7`; R21 binds the orchestrator's analysis and not this plan), and repeat the revision and the rule ids in your landing message.

Rules that apply to this plan: R02, R05, R06, R08, R10, R11, R13 (no stored format changes), R14 (the Javadoc, the developer document and the test of a changed rule agree in one commit; the plan touches the settlement of a durable protocol only in its statements), R18, R19, R20. R12: no log message is added unless the outline shows it must.

Plan parameters: R06 — developer documentation `pm-runtime/doc/developer/runtime-worker.adoc`; ADR directory `pm-runtime/doc/adr/runtime-worker/` (ADR 024 and 025 are amended only if a statement of them is found stronger than the code; no new ADR unless the ask-at-refine answer (A) or deliverable 4 takes a design decision); layout WS-06. **Read the skills first (R20):** `java-core`, `javadoc`, `junit-core` of `/home/oliver/git/plan-marshall/marketplace/bundles/pm-dev-java/skills/`, `cui-testing`, and `ref-asciidoc` of `pm-documents`; say in the first progress note which you read. After the last edit, scan every changed file for leftover tool-call markup (`</content>`, `</invoke>`, `<parameter`, `antml:`).

## Objective

PLAN-V2-208 put the settlement of the start-failure guard's probe back on every path of `start`, released the model slot on every throwing first block, made a drain stop the batch before a claim and stated the exclusion of `harness_update_unverified` in the specification. The analysis found no defect a caller can reach. What it left: the property the spec calls a design point — a held guard or a drained supervisor never settles another start's in-flight probe — is pinned by no test, the `start` `@throws` says a throwing start always settles the probe where the code leaves it with a worker an earlier request of the call started, the `awaitTurn` sentence describes a caller that gives up where the only caller proceeds, and two items carried since the landing of 201. This plan states, pins and closes each of them; it adds no feature and changes no behaviour of a passing start.

**Ask at refine (R07), ONE question, because the answer changes the file set:** `WorkerSupervisor.startOne` calls `register()` after `startWorker` returned `Started`; if `register()` throws (a contract violation of the `WorkerGeneration` constructor today), the worker runs unregistered, its model slot is not released and the batch's `outcomes` has no `Started`, so the settling `finally` calls `probeDeclined` for a probe the running worker owns (pre-existing: the base `a1aec1ea` had the same `finally`). (A) *Close it:* the second block ends the worker it started and releases the slot and the spacing turn when `register()` throws (a production change, a test that makes `register()` throw failing first, ADR 025 or 024 amended). (B) *State it:* no production change; the Javadoc of `startOne` and the developer guide say `register()` must not throw and that a throw leaves the started worker running, with the slot held, until the process ends. **Recommendation: (B), confidence 60** — the only way to reach it is a violation of a constructor contract the supervisor itself calls, the fix needs a decision on ending a worker from the start path, and the assembly never constructs a generation itself; below the run threshold: it is put to the operator at the refine and nowhere else.

## Deliverables

All references are read at `8e1f738b` (`origin/main`) and re-read at the head of `main` before editing; drop what a merge since then settled and name the commit.

1. **The isolation no test pins, and the assertions that stay one step short (layer 2).** (a) A held guard whose probe is in flight and a second start of the same role: the second start answers `ROLE_GUARD_HELD` and the first start's probe is still in flight afterwards (the guard's next `holds` still answers true through the in-flight branch, and the backoff does not restart); the same with a drained supervisor (`admitting` false) and an in-flight probe. Each fails on a scratch mutation that drops `probeAdmitted` or sets it before `holds()` (a log id each; both pass today). (b) `aThrowingRefusalWriteReleasesTheSlot` also asserts the consequence `declineRefused`'s Javadoc states (the refusal's count is lost), or the Javadoc stops stating it. (c) `aGateDeclineSettlesTheProbe` asserts the next probe's admission through a second `supervisor.start`, as the spec of 208 says, besides the guard's `holds` (an equivalent observable today; the one the spec names). (d) The drain test fails in seconds, not 30 s: the fixture's spacing bound is shortened for it, or the case does not reach the wait. The same default bound is read as the cause of the slowest tests of `pm-runtime` (sixty-first run, 2026-12-01): four tests of `WorkerGradingHarnessTest` (`contaminationStartsAnotherWorker`, `bothFormsThroughOneHarness`, `anUnansweredFreshOfferDoesNotRotateTheWarmWorker`, `freshStartsOneWorkerPerItem`) take 30.01 to 30.05 s each, 120 s of the 216 s the module's last surefire report sums, exactly `HarnessStartSpacing.SPACING_BOUND` (the constructor already takes a bound, `HarnessStartSpacingTest.java:75`); the outline confirms the cause by reading (a spacing wait between two starts on one harness) and sets a short bound in the shared fixture so no test of the module waits the production bound; the landing message names the module's before and after time of those classes (a log id each).
   - Skills: pm-dev-java:junit-core, pm-dev-java:java-core, pm-dev-java-cui:cui-testing
   - Persona: module-tester
2. **The sentences stronger than the code (layer 3).** (a) The `@throws` of `WorkerSupervisor.start` (`:146-149`) says what `settleProbeUnlessStarted` (`:317-321`) does: the probe is settled before the exception propagates unless an earlier request of the call started a worker, which keeps the probe; a test pins the exception with a started worker (the earlier request starts, the later one throws, the probe stays in flight). (b) The `awaitTurn` sentence of `HarnessStartSpacing` (`:74-79`) says what the caller does: an interrupt records no turn for the caller, and `WorkerSupervisor.awaitTurn` (`:429-435`) restores the interrupt flag and proceeds, so the started worker owns no turn and the next start of the harness is not spaced behind it; the outline records whether that is the intended behaviour (it is stated, not changed, in 208; changing it is a decision, not this plan's unless the answer to the outline is no). (c) The `@return` of `start` names the call-level drain (an empty list). (d) The gap between the lease handoff (`:356`) and the second block's `try` (`:366-367`): the Javadoc of `startOne` says the spacing's `awaitTurn` throws nothing unchecked, or the block moves inside the `try`; the outline names which and why (a test cannot reach it). (e) `job-runtime/01-pipeline-and-subprocesses.adoc:51` qualifies "counts as a start failure" at the sentence itself ("except a refusal of `harness_update_unverified`"), not two sentences later.
   - Skills: pm-dev-java:java-core, pm-dev-java:javadoc, pm-documents:ref-asciidoc
   - Persona: implementer
3. **The worker `register()` leaves unregistered (the carried L3-6).** The answer to the ask-at-refine: (A) the second block ends the started worker and releases the slot and the spacing turn when `register()` throws, a test that makes `register()` throw failing first on the old code, ADR 025 (or 024) amended and the guide updated; (B) the Javadoc of `startOne`, `runtime-worker.adoc` and the ADR say that `register()` must not throw and what a throw leaves, and a test pins the documented state. Either way the settling `finally` is read once more for the probe a running unregistered worker owns, and the outline records what it found.
   - Skills: pm-dev-java:java-core, pm-dev-java:javadoc, pm-dev-java:junit-core
   - Persona: implementer
4. **The wall-clock bounds of `StartSpacingInterleavingTest` (the carried L3-9).** The test asserts upper bounds against a real 300 ms bound, the finding L3-9 of the 201 landing. `HarnessStartSpacing` gets an injectable clock (a constructor parameter or a `Clock`/`LongSupplier` seam, the outline names which) with the production default unchanged, and the test orders its steps by the clock and latches, never by a threshold against a real bound; the guide names the seam. If the outline reads that the test no longer asserts an upper bound, the deliverable shrinks to the statement and says so in the landing message.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer

**Done when:**
- Deliverables 1 to 4 hold at the head of `main`; the ask-at-refine answer is recorded in the landing message and the pull request.
- The tests of 1(a) fail on the scratch mutation of the code they guard (a log id each); under (A) the test of 3 fails on the old code (a log id).
- No sentence of the changed Javadocs, the specification and the developer document is stronger than the code or the test it names; no link or anchor the diff adds is dead; no leftover tool-call markup in any changed file.
- No behaviour of a passing start changes (the existing start tests hold unchanged at the head).
- Build: `verify -Ppre-commit` (rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit) and `verify -pl pm-runtime -am`, targeted `-Dtest` where a full verify exceeds the host's budget, each with a log id.
- Sonar: the open-finding read at the head is `0` or each key is selected for dismissal by the operator (`unknown` for a failed read, never `0`).

## Standing Constraints

- **Read every cited line at the head first** and drop what a merge settled.
- **Work to the Done-when.** The one question is asked at refine and nowhere else.
- **Not reopened:** the settlement and the release of 208 (`startReplacing`'s one `try`/`finally`, `startOne`'s `handedOn` lease release, the head `admitting` check, the lock order of ADR 024), the exclusion of `harness_update_unverified` (ADR 025), `countedRefusalsStopTheBatchAtTheHold` (kept as the characterisation test it is).
- **Not this plan's:** `StartFailureGuard`'s own rules; the assembly's call order (owner-register E33); whether an interrupted start should own the turn beyond what the outline records.
- **No dependency or plugin is added.** No more than 100 files per pull request.
- **Sonar:** an open finding is fixed in a pushed commit, or dismissed ONLY ON THE OPERATOR'S SELECTION through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`.
- **Tests that can fail.** A new test fails on the code it guards (a failing run or a mutation, by log id); a test of a refusal asserts the reason, not only the type (CLAUDE.md, R20).

## Claim Labels

All lines read at `origin/main` `8e1f738b` on 2026-12-01 (the leaf's reading; the orchestrator re-read each decisive point at its line).

- OBSERVED: `startReplacing` takes `probeAdmitted = true` after the guard's `holds()` answered false and before the gate; the `finally` settles only if `probeAdmitted` — `pm-runtime/src/main/java/de/planmarshall/runtime/worker/WorkerSupervisor.java:187-220`
- OBSERVED: `settleProbeUnlessStarted` calls `probeDeclined` only when no outcome of the call is `Started` — `WorkerSupervisor.java:317-321`
- OBSERVED: `start`'s `@throws` says the probe the guard admitted is settled before the exception propagates — `WorkerSupervisor.java:146-149`
- OBSERVED: `WorkerSupervisor.awaitTurn` catches `InterruptedException`, restores the flag and returns — `WorkerSupervisor.java:429-435`; `HarnessStartSpacing.awaitTurn`'s Javadoc says an interrupted start never owns the turn it gave up on — `pm-runtime/src/main/java/de/planmarshall/runtime/worker/HarnessStartSpacing.java:74-79`
- OBSERVED: the lease handoff `handedOn = true` is at `:356` and the second block's `try` at `:366-367`; `awaitTurn` runs between them — `WorkerSupervisor.java:356-367`
- OBSERVED: the base `a1aec1ea` already had `finally { settleProbeUnlessStarted }` around the batch, so the unregistered worker's probe handling of L3-6 predates #697 — `git diff a1aec1ea 8e1f738b -- WorkerSupervisor.java`
- HYPOTHESIS: no test gives a held guard with an in-flight probe a second start or a drained start and asserts the probe survives; dropping `probeAdmitted` passes the tests — confirm/refute at `WorkerSupervisorStartTest.java` (verify-at-outline; the leaf's reading, no mutation was run)
- HYPOTHESIS: `StartSpacingInterleavingTest` asserts upper bounds against a real 300 ms bound — confirm/refute at `pm-runtime/src/test/java/de/planmarshall/runtime/worker/StartSpacingInterleavingTest.java` (verify-at-outline; carried from the landing of 201)
- HYPOTHESIS: `register()` of `WorkerGeneration` throws only through a contract violation of its constructor — confirm/refute at `WorkerSupervisor.java` (the second block of `startOne`) and `WorkerGeneration.java` (verify-at-outline)
- Verify-first clause: if a merge since `8e1f738b` settled a statement, the deliverable shrinks to what is left; say so in the landing message.

## Expected Surface

- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/worker/WorkerSupervisor.java`, `pm-runtime/src/main/java/de/planmarshall/runtime/worker/HarnessStartSpacing.java`, `pm-runtime/src/test/java/de/planmarshall/runtime/worker/WorkerSupervisorStartTest.java`, `pm-runtime/src/test/java/de/planmarshall/runtime/worker/SupervisorTestFixture.java`, `pm-runtime/doc/developer/runtime-worker.adoc`, `doc/specification/job-runtime/01-pipeline-and-subprocesses.adoc`.
- HYPOTHESIS (the files whose exact names the outline reads at the head; each edited only where the statement is found): `pm-runtime/src/test/java/de/planmarshall/runtime/worker/StartSpacingInterleavingTest.java`, `pm-runtime/doc/adr/runtime-worker/024-*.adoc`, `pm-runtime/doc/adr/runtime-worker/025-*.adoc`, `pm-runtime/src/test/java/de/planmarshall/runtime/worker/HarnessStartSpacingTest.java`.
- Read only, not surface: `StartFailureGuard.java`, `WorkerGeneration.java`.

## Dependencies and Sequencing

- Depends on: none (PLAN-V2-208 is merged, #697).
- Overlaps with: the gate decides against the in-flight plans at emit. `WorkerSupervisor.java`, `HarnessStartSpacing.java` and `runtime-worker.adoc` are named by the worker plans PLAN-V2-146, 148, 150, 193, 222, 223 and 226; whichever merges second re-reads its lines.
- Adjacent to: PLAN-V2-240 (the closeout of 197 edits the grading harness and the supervisor's answer call and their tests, not `startReplacing`).

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-m2-m4-v2/plans/PLAN-V2-241-closeout-of-208-start-probe-settlement-and-slot-release.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source, tests and documents. It creates and edits NO file under `.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports its outcome through its PR and its inbox message. See `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
