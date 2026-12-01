# Landing Analysis: PLAN-V2-208 — The start probe settlement and the slot release residue

epic: pm-mcp-core-m2-m4-v2
workstream: WS-06
pr: #697 (squash-merged as `8e1f738b`, runbook lane, plan `rb-v2-208-start-probe-settlement-and-slot-release-residue`)

> Landing record for one shipped plan, written by the `analyze` verb on 2026-12-01 (sixty-first run) after the claims of the inbox message `rb-v2-208-start-probe-settlement-and-slot-release-residue-001.md` were checked against git, the pull request and the code.

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| 1. The failing tests first (a to e) | shipped-as-specified for (a) to (d); (e) shipped as a characterisation test, not a failing-first test (reported by the lane, judged acceptable) | (a) `aGateDeclineSettlesTheProbe`, (b) `aThrowingGateSettlesTheProbe`, (c) `aThrowingVerificationReleasesTheSlot`, `aThrowingCompositionReleasesTheSlot`, `aThrowingRefusalWriteReleasesTheSlot`, (d) `aDrainMidBatchDeclinesTheRemainingRequests`, (e) `countedRefusalsStopTheBatchAtTheHold`; the `break` after the post-`startOne` `holds()` check is an unchanged context line of the diff (`WorkerSupervisor.java:209-212`), so (e) cannot fail at the base and the spec's clause "all five fail at the head" is not literally satisfiable (the 201 landing's L2-2 was a coverage gap, not a defect) |
| 2. The settlement and the release on every path (a to d) | shipped-as-specified | (a) `startReplacing` `:187-220` (the guard's check outside, the gate and the batch inside one `try`/`finally`, a local `probeAdmitted`); (b) `startOne` first block `try`/`finally` with `handedOn`, `declineRefused` writes inside its own `finally`; (c) `admitting` tested at the head of the first block; (d) `start`'s `@throws` and `HarnessStartSpacing.awaitTurn`'s Javadoc (with the two wording defects below) |
| 3. The exclusion in the specification | shipped-as-specified | one sentence each in `model-work/03:131`, `job-runtime/01:51`, `store-schemas/11-enrolment-store.adoc:58`, agreeing with ADR `runtime-worker/025`, `countsAsStartFailure` and the guard's Javadoc; the watch (PM-WATCH-DISP-81) and `Traceability.adoc:1900` were read and rightly left alone |
| 4. The developer guide | shipped-as-specified | `runtime-worker.adoc` ordered list matches the code's order (call-level drain, per-request drain check before the claim, release on a throwing first block, settlement on every path that starts no worker) |
| Done-when (no behaviour of a passing start changes) | met | the head `admitting` check sits before the claim and the count; a started worker still keeps the probe |
| Done-when (gates, Sonar) | the lane's statement; Sonar re-read by this analysis (below) | |

The 9 changed files of the squash commit are all inside the spec's Expected Surface except `pm-runtime/src/test/java/de/planmarshall/runtime/worker/SupervisorTestFixture.java` (three seams: a verifier digest that can throw, a refusal write that can throw, a hook after a started answer), which the lane declared as an R19 delta; no new hand-written double.

## Three-Layer Analysis

The landing was read on three layers by one read-only leaf (`execution-context-level-3`, `orchestrator.analyze`), by reading only (`git show 8e1f738b:…`, `git diff a1aec1ea 8e1f738b`): no build, no test run, no write. The orchestrator re-read at their lines the points recorded here as `checked` and decisive: `WorkerSupervisor.java:146-149` (the `start` `@throws`), `:187-220` (the `try`/`finally`, `probeAdmitted`, the break at `:209-212`), `:317-321` (`settleProbeUnlessStarted` settles only when no outcome is `Started`), `:356` and `:366-367` (the lease handoff and the second block's `try`), `:429-435` (`awaitTurn` restores the interrupt flag and proceeds), and `HarnessStartSpacing.java:74-79` (the new Javadoc sentence). Not re-read, so leads only: the test method bodies and the mutation analysis of layer 2, the three specification sentences' agreement with the ADR, the guide lines `:295` and `:779`. The failing-first runs (D1 a to d) are the lane's statement and were not re-run.

**Layer 1 (specified).** D1 is partly met as written: (a) to (d) assert observables the base code cannot satisfy; (e) is green at the base. The deviation is acceptable: the clause cannot be met for behaviour that already existed, the lane reported it instead of inventing a failing run, and the test pins the behaviour (removing the `break` yields four outcomes instead of three). D2 to D4 are met. Info (L1-1): in `job-runtime/01:51` the general sentence "counts as a start failure" stays unqualified and its exception follows two sentences later.

**Layer 2 (implemented).** No new test is vacuous: each has a discriminating assertion that fails under a named mutation (settle after the gate or gate outside the `try`: the two probe tests fail on the next-probe observable; remove the lease `finally`: the verification and composition tests fail on `released == 1`, an assertion that also catches a double release; remove `declineRefused`'s own `finally`: `aThrowingRefusalWriteReleasesTheSlot` fails; remove the head check: the drain test fails with three claims). No wall-clock assertion, no latch hole; all new tests are single-threaded on the virtual clock or the start hook.
- **L2-1 (minor):** the isolation the spec names as a design point, "a held guard or a drained supervisor never settles another start's in-flight probe", is pinned by no test: no test gives a held guard with an in-flight probe a second start or a start of a drained supervisor and asserts the probe survives. Dropping `probeAdmitted`, or setting it before `holds()`, passes every test.
- **L2-2 (info):** the refusal-write test does not assert the stated consequence ("the count is lost" when `refuse()` throws, in `declineRefused`'s Javadoc).
- **L2-3 (info):** `aDrainMidBatchDeclinesTheRemainingRequests` takes about 30 s to fail because the fixture's default spacing bound applies (slow on failure, not flaky).
- **L2-4 (info):** D1(a) says "a second start after the backoff is admitted as a probe again"; the test asserts it through `guard.holds(...)`, not through a second `supervisor.start`. Equivalent observable.

**Layer 3 (correct).** No defect on main that a caller can reach. The probe settlement is correct on every path the leaf traced (gate decline and gate throw settle; a guard decline and a call-level drain return are not settled, correctly; a started worker keeps the probe; no double settle because `probeDeclined` is a no-op unless the probe is in flight; only `holds()` sets in-flight and both its callers run under the start lock, so another start's probe cannot be settled; the settle runs outside `synchronized (this)`, so ADR 024's lock order holds and the old ABBA edge is neither created nor widened). The lease is released exactly once on every first-block exit and never after a handoff.
- **L3-1 (minor, wording): `start`'s `@throws` (`:146-149`) is stronger than the code.** It says "the probe the guard admitted is settled before it propagates, so a throwing start never leaves the guard held with no future probe". `settleProbeUnlessStarted` (`:317-321`) settles only if no outcome of the call is `Started`: when an earlier request of one call started a worker and a later one throws, the probe stays with the running worker. The behaviour is the intended one and predates the PR; the sentence now states it unconditionally.
- **L3-2 (info, wording): the new `awaitTurn` Javadoc sentence** ("an interrupted start never owns the turn it gave up on", `HarnessStartSpacing.java:74-79`) describes a start that gives up, but the only production caller does not: `WorkerSupervisor.awaitTurn` (`:429-435`) restores the interrupt flag and proceeds, so the started worker owns no turn and the next start of the harness is unspaced while the worker is pending. A statement was what the spec asked for (L3-4 of the 201 landing); it should say what the caller does.
- **L3-3 (info):** a gap remains between the lease handoff (`:356`) and the second block's `try` (`:366-367`); an unchecked throw from `awaitTurn` would leak the lease. Unreachable with the current `HarnessStartSpacing` (it throws only `InterruptedException`).
- **L3-4 (info):** `start`'s `@return` does not mention the call-level drain (an empty list).
- **L3-5 (the lane's L3-6 carried, a wrong claim in the landing):** `register()` throwing after `startWorker` returned `Started` still leaves the worker running unregistered with its slot leaked. The landing calls it "sharper now" because the settling `finally` also calls `probeDeclined` for the running worker's probe; that is false: the base `a1aec1ea` already had `finally { settleProbeUnlessStarted }` around the same batch and `outcomes` lacks a `Started` in both versions, so this PR neither created nor sharpened it. It is reachable only through a contract violation in the `WorkerGeneration` constructor: minor, pre-existing, correctly carried.

## Metrics and Anomalies

- Tokens: `unknown` (the runbook lane measured none; recorded as unobserved, never as zero — owner-register E27). `plugin_version` is `unknown` too.
- Harness and model: `opencode`, `deepseek-v4.1-flash/high`, effort `high`, executor `0.1.2216`. `deliverables_done=3` of 4: the lane counted D1 as not done because of (e).
- Duration: the PR's last review landed at 13:32Z and the message at 13:54Z; the run's wall time is not recorded. Ten routed builds, all `daemon_longpoll`, no fallback; queue waits of 79 s to 1017 s on six of them (the lane's statement).
- Anomalies: (1) D1(e) is green at the base (L1, above). (2) The landing's "sharper now" claim on L3-6 is wrong (L3-5). (3) The base moved after the first CodeRabbit review: the summary carried `unchanged_files_carry_forward` for the merge head, `review-gate` answered `required_review_missing`, and the lane put one question to the operator and requested `@coderabbitai full review` (13:27Z), after which the gate answered `merge_allowed: true, all_handled`; this departs from the lane's "no re-trigger for a later head" rule and the lane reports it. (4) The pre-commit gate rewrote two `throws` clauses of the plan's own tests (`c0cce0fc`), reviewed and committed. (5) Round 2 of the self-review ran a targeted Maven test on its own initiative (28 tests green), uncommissioned and its log not recorded. (6) The lane's rule check lists 20-odd read-only `ls`/`grep`/`tail`/`sed` shell calls as violations of the Shell rule; none wrote a file.

## Routing and Merge Behavior

- Review (re-read 2026-12-01 by `pr reviews` and `pr comments --pr-number 697`): `0` review threads (`reviewThreads observed 0`), `0` review-body findings; Sourcery `APPROVED` on `d3f4958b` (12:57Z, after refusing twice on its review budget); CodeRabbit "No actionable comments were generated", Merge Risk Minimal up to `d3f4958`. The landing's `unresolved_review_threads=0`, `review_body_findings_total=0` and `handled=0` agree (the review gate always reads 0 handled; nothing needed a disposition). The `unresolved: 10` count of the comments read is the ten issue comments and the review body, which carry no thread.
- CI/merge: PR #697 `state: merged`, `merge_commit_sha 8e1f738bef298ef2345d028a57ba2937cdd841da`, head branch `fix/v2-208-start-probe-settlement-and-slot-release-residue`, base `main`; on `origin/main` after the ledger land #695 and `64b72ebc` (the organisation workflows v0.47.0 update).
- Sonar (re-read by plain HTTP, `pullRequest=697`): `0` open issues and `0` hotspots; the landing's `sonar_open_new_issues=0` agrees.
- Completeness: `landing-check` is `complete: false` with `missing_keys: total_tokens, plugin_version` (the recurring E27 pair); the surface delta is `unmeasured` (no declared or realized paths supplied). Recorded as an Open Defect in `epic.md`; the landing is reconciled in full.

## Reconciliation Actions

- [x] row `status` → `shipped` (the row was `running`, recorded on the operator's word)
- [x] row `pr` stamped `#697`
- [x] row `landing` stamped `landings/PLAN-V2-208.md`
- [x] row `plan_marshall_plan_id` stamped `rb-v2-208-start-probe-settlement-and-slot-release-residue` (the sender)
- [x] epic.md: Open Defect for the incomplete landing and the findings, queue annotation for PLAN-V2-241, the Decisions line
- [x] resume anchor updated, `queue-view.md` regenerated
- [x] message `rb-v2-208-start-probe-settlement-and-slot-release-residue-001.md` archived, then the pair of PLAN-V2-208 archived

## Follow-Ups

- L1-1, L2-1 to L2-4, L3-1 to L3-5 and the carried L3-9 (the wall-clock bounds of `StartSpacingInterleavingTest` need an injectable clock in `HarnessStartSpacing`): staged as **PLAN-V2-241** (WS-06, closeout of 208, four deliverables, one ask-at-refine: whether `register()` throwing after `Started` is closed in code (A) or stated as a contract (B)). The spec of 208 named PLAN-V2-126's carried items as the home of L3-6 and L3-9; no such plan is staged, so the leftovers went into one regular closeout plan.
- Nothing owed outside this repository.
- Reported to the operator at once: none (no defect a caller can reach).
