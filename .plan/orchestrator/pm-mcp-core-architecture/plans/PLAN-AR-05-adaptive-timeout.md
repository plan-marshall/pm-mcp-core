# PLAN-AR-05: The adaptive timeout feeds its baseline: feed rules, residue classification, the observation step and the seeded CI wait

epic: pm-mcp-core-architecture
workstream: WS-03-gate-honesty-and-build-chain
lane: runbook
package: build-parsers-and-gate-honesty (task 3)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-AR-05-adaptive-timeout.md` and is queued as one row file in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-architecture/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R01, R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R16, R19, R20. R14 and R16 apply because the plan changes `pm-runtime`.

Plan parameters:

- R06 developer documentation: `pm-runtime/doc/developer/runtime-job.adoc` (exists, extended); ADR directory `pm-runtime/doc/adr/runtime-job/` (next free number at outline time, R11; the last at `5e1cef34` is 027, and PLAN-AR-11 takes a `runtime-job` number as well, so never assume one).
- R12 log message holder: `RuntimeLogMessages` (`PM_RUNTIME`) only if a message of `runtime.job` is needed; none expected.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `javadoc`, `junit-core` and `cui-testing`; say in the first progress note which you read.

## Objective

Close the loop of the adaptive timeout: the store of the learned budgets exists (`BuildTimingsStore`, with the clean, poisoned and cold baselines and the one-shot escalation) but nothing feeds it, because the settlement step `TIMING_OBSERVATION` is a seam that does nothing. Decide which finished runs feed the learned baseline, classify a run as `poisoned` or `cold`, implement the settlement step, and compute the seeded expected duration of a CI wait. A timed-out run never feeds the baseline and sets the escalation; a poisoned run is never read as a regression.

## Provenance

- PLAN-V2-51 D1 (the feed rules): deliverable 1.
- PLAN-V2-51 D2 (residue classification, `poisoned` and `cold`): deliverable 2. Its ignored-file count has no producer: the seam is declared here, the git contract operation that measures it is PLAN-PV-01 (owed in the providers epic), and the cold-start fact is owed to the assembly.
- PLAN-V2-51 D3 (the `TIMING_OBSERVATION` settlement step): deliverable 3.
- PLAN-V2-51 D4 (the seeded CI wait budget; regr-D "fold into the CI-wait record"): deliverable 4. The wait record that carries the figure is PLAN-CL-18's type (closure epic), and PLAN-CL-55 deliverable 5 passes the figure as a value when it opens the record (a wait that does not hold its emit; closure grilling pass 4, C-7, and pass 5, H-15); this plan delivers the pure function and its test.
- PLAN-V2-51 D5 (documentation): folded into deliverables 1 to 4 (R06); not a deliverable.
- Package task 3 of `build-parsers-and-gate-honesty`; PM-WATCH-JOB-15, -16 and -33 are covered here.

## Deliverables

Four deliverables, one commit per concern, in this order. Each re-reads its points at the head of `main` first and says in the progress note what it found.

1. **The feed rules (a pure decision in `runtime.job`; tests first, R10).** Every finished run, whatever its exit code, feeds the learned baseline `L` with its duration; `killed` and `cancelled` runs never do; a `timed_out` run never feeds `L` and sets the one-shot escalation (`BuildTimingsStore.escalate`, the cap from Timeouts & Budgets) that the next finished run of the key clears; a worker (key `llm:<role>`) feeds `L` only with successful work: a fresh worker with its spawn-to-exit duration when it ended `succeeded`, a warm worker with the duration of each attempt that closed its task with a submission (`AttemptEnd.CLOSED`), from the task's offer to the attempt's end and never its idle time; an in-process operation feeds with the time it took minus the time deferred by a provider rate limit. `SettlementStep.Settled(JobRecord, Slot)` carries neither the warm worker's attempt (it is in `QueueTaskRecord`) nor the rate-limit deferral, so both arrive through a feed-facts seam of `runtime.job` that the step reads; `JobSettlement` and `SettlementStep` are not edited, which keeps this plan file-disjoint from PLAN-AR-11 and PLAN-CL-26 (settled, grilling 2026-12-11, over 70 %).
   - Done when: one table-driven test row per fate and kind (finished with any exit code, killed, cancelled, timed out, fresh worker succeeded or not, warm worker closed attempt or not, in-process with and without deferral) shows whether the run feeds, escalates or is ignored. Each row fails at `820d9a5c` (no decision class) with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **Residue classification and its two seams (tests first, R10).** A finished run whose worktree held git-ignored build output above a named engine constant at its start is `poisoned`; a run that starts after a dependency sync or a build-cache invalidation since the key's previous observation (a changed resolved-dependency set or a cleared cache) is `cold`. `pm-runtime` may not depend on `pm-provider-git` (the module rules), so both facts arrive through two seams declared in `runtime.job` and implemented by the assembly; the engine constant is a named, test-pinned value. "Recorded with the observation" is the pinned constant in the guide, not a store member (decided 2026-12-10).
   - Done when: a poisoned run and a cold run are classified as such and a clean one is not (matched control); the classifier is pure over the two seam answers; the specification states no answer for a seam that cannot answer, so (grilling pass 6, 2026-12-11, over 70 %): an unanswered residue seam stores the run `poisoned` (fail-closed, and learning still proceeds, because poisoned observations are blended only while no clean one exists), and an unanswered cold-start seam is read as no cold-start event (the seam reports an event; its absence is no event); the ADR states both and a test pins each. Each fails at `820d9a5c` with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **The `TIMING_OBSERVATION` settlement step and the documentation of deliverables 1 to 3 (tests first, R10).** A new `SettlementStep` registered through the replacement seam of `JobSettlement.of(store, lockManager, replacements)`: it calls `BuildTimingsStore.observe(key, duration, residue, observedAt)` or `escalate` per the feed rules; a store failure it can name is `Failed`. `budget_derivation` (`learned` with its observation count, `escalated`, `operator`, `floor_default`) stays in the job record and in no representation, and a `timed_out` outcome is `no_verdict` whatever the derivation. Documentation inside this deliverable (R06, R05): the feed table in `runtime-job.adoc`, the ADR for the seams of residue and cold detection, the condense of `job-runtime/03-parsers-and-gates.adoc` § Adaptive Timeout Learning, the amendment or deletion of PM-WATCH-JOB-15, -16 and -33 where covered, and the Traceability rows of PM-EXEC-6 and PM-EXEC-4. Tests use a real `BuildTimingsStore` on a temporary directory.
   - Done when: the step observes into a real store; a timed-out run leaves the learned value unchanged and sets the escalation, which the next finished run clears; a poisoned and a cold run are stored in their own baselines and not blended while clean observations exist; `budget_derivation` appears in the job record and in no representation. Each fails at `820d9a5c` with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
4. **The seeded CI wait budget (a pure function; tests first, R10).** The expected duration of a CI wait when no learned figure exists: the learned figure of the CI key; else the operator budget of the CI key (`ProjectEnrolment` command budgets); else the compiled fallback `3600`. It sets only the expected duration recorded with the wait and never a failure deadline; review-bot waits are never bound by a learned or seeded figure.
   - Done when: each of the three sources wins in its case and the order is pinned; the function returns a duration and no deadline; for a review-bot wait the function returns no expected duration (an empty answer, never a figure; grilling pass 6, 2026-12-11) (matched control). Each fails at `820d9a5c` with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer

## Standing Constraints

- Out of scope: the CI wait record that carries the expected duration (PLAN-CL-18's type, opened by PLAN-CL-55 deliverable 5) and the hold `overdue` built on it (PLAN-CL-19); the blend formula, floors, allocation rule and escalation cap of Timeouts & Budgets (not touched); the metrics row step (`METRICS_ROW`, PLAN-CL-26) and the change-ledger step (PLAN-AR-11).
- Owed outside: `pm-provider-git` (the providers epic, PLAN-PV-01): the git contract operation that counts git-ignored files at job start; `plan-marshall/plan-marshall-mcp` (assembly): the registration of the step and of the two seam implementations, and the producer of the cold-start fact (a changed resolved-dependency set or a cleared build cache), which has no producer in any module at `820d9a5c`.
- Operator decisions owed (R07): none. Whether "recorded with the observation" is a stored member or a pinned constant is decided below (the constant).
- No learned value of `plan-marshall` is read or imported (`PM-MIG-2`). Format versions stay 1 (R13).
- ADR rule (R11): next free number of `runtime-job` at outline time, renumbered against `origin/main` before finalize; never assume a number.
- A log record, if one becomes necessary, goes to `RuntimeLogMessages` with its documentation in `doc/LogMessages.adoc` and joins the surface (R12); no dependency or plugin is added; `pom.xml` is not edited; no new hand-written test double.
- Build: `verify -Ppre-commit` (rewrites reviewed and committed), targeted `-Dtest` and per-module `pm-runtime` runs, `verify -Pcoverage`, `verify -Pintegration-tests -pl pm-runtime -am` green.
- Sonar: where `runbook_lane resolve` reports `sonar: configured`, the open-finding read at the head is `0`, or each remaining finding's key is selected for dismissal by the operator and transmitted with `sonar_rest transition`; `unknown` for a failed read, never `0`.
- Operator-delegated decision (2026-12-10, operator: "decide all where you are more than 70% confident"): the residue threshold is a pinned constant, not a stored member of the timings store (~75 %).

## Claim Labels

- OBSERVED: `BuildTimingsStore.observe(String, Duration, Residue, Instant)` at `pm-core/src/main/java/de/planmarshall/core/store/BuildTimingsStore.java:73` and `escalate(String, long, long)` at `:104`; `KeyTimings(clean, poisoned, cold, escalationSeconds, lastObservedAt)` at `BuildTimings.java:130` and the `Residue` enum at `:185`; the store has no member for a hygiene threshold.
- OBSERVED: nothing feeds the store: `JobSettlement.java:119-120` maps `TIMING_OBSERVATION` to `SettlementStep.notImplemented`; the replacement seam is `JobSettlement.of(JobRecordStore, LockManager, Map<Name, SettlementStep>)` (`JobSettlement.java:105-107`); `SettlementStep.run(Settled)` returns `Done` or `Failed` (`SettlementStep.java`).
- OBSERVED: `JobBudget(key, seconds, derivation)` exists (`pm-runtime/src/main/java/de/planmarshall/runtime/job/JobBudget.java:31`); `QueueTaskRecord.Attempt` carries the offer and end instants and `AttemptEnd.CLOSED` exists (`pm-core/src/main/java/de/planmarshall/core/queue/QueueTaskRecord.java:347-349,690`).
- OBSERVED: `pm-runtime/pom.xml` has no provider module dependency; `pm-provider-git` has no ignored-file count (`GitOperations` declares no status operation, `GitOperations.java:35-163`) and `WorktreeShaDigest` hashes changed and untracked paths only.
- OBSERVED: no composite-wait or CI-wait record exists in `pm-*/src/main`; the CI-wait rule is `timeouts/01-job-budgets-and-waits.adoc:237-240` (learned figure, else operator budget, else compiled `3600`).
- OBSERVED: PLAN-V2-36 and PLAN-V2-66 (the settlement seam, the process-tree tracker) are merged.
- HYPOTHESIS: the cold-start fact has no producer in this repository, so its seam stays without an implementation here — verify-first by a search for a dependency-set or cache-invalidation fact in `pm-core` and `pm-runtime`; a producer found would change deliverable 2.

## Expected Surface

- `pm-runtime/src/main/java/de/planmarshall/runtime/job/TimingFeedRule.java` (new)
- `pm-runtime/src/main/java/de/planmarshall/runtime/job/TimingFeedDecision.java` (new)
- `pm-runtime/src/main/java/de/planmarshall/runtime/job/ResidueProbe.java` (new)
- `pm-runtime/src/main/java/de/planmarshall/runtime/job/ColdStartProbe.java` (new)
- `pm-runtime/src/main/java/de/planmarshall/runtime/job/ResidueClassifier.java` (new)
- `pm-runtime/src/main/java/de/planmarshall/runtime/job/TimingObservationStep.java` (new)
- `pm-runtime/src/main/java/de/planmarshall/runtime/job/SeededWaitBudget.java` (new)
- `pm-runtime/src/main/java/de/planmarshall/runtime/job/TimingFeedFacts.java` (new; the seam of the warm-worker attempt and the rate-limit deferral, name fixed at the outline)
- `pm-runtime/src/test/java/de/planmarshall/runtime/job/TimingFeedRuleTest.java` (new)
- `pm-runtime/src/test/java/de/planmarshall/runtime/job/ResidueClassifierTest.java` (new)
- `pm-runtime/src/test/java/de/planmarshall/runtime/job/TimingObservationStepTest.java` (new)
- `pm-runtime/src/test/java/de/planmarshall/runtime/job/SeededWaitBudgetTest.java` (new)
- `pm-runtime/doc/developer/runtime-job.adoc` [append]
- `pm-runtime/doc/adr/runtime-job/NNN-the-residue-and-cold-start-facts-arrive-through-two-seams.adoc` (new; number at outline, R11)
- `doc/specification/job-runtime/03-parsers-and-gates.adoc`
- `doc/implementation-watch/job-runtime.adoc`
- `doc/plans/build-parsers-and-gate-honesty.adoc`
- `doc/Traceability.adoc` [append]

Not surface (R19): `pm-core/src/main/java/de/planmarshall/core/store/BuildTimingsStore.java` and `BuildTimings.java` (read only; the threshold is a pinned constant), `pm-runtime/src/main/java/de/planmarshall/runtime/job/JobSettlement.java` and `SettlementStep.java` (the step is registered through the existing replacement seam, not by editing them), `pm-providers/`, `doc/plans/README.adoc`, `pom.xml`.

## Dependencies and Sequencing

- Depends on: none
- Dependency note (grilling 2026-12-11): PLAN-AR-11 declares this plan as its prerequisite, so the package `build-parsers-and-gate-honesty` is closed by PLAN-AR-11; this plan does not touch `doc/plans/README.adoc`.
- Waits outside this epic: PLAN-PV-01 (providers epic) for the git operation behind the residue seam's production answer; the plan builds and tests the seam without it, so nothing blocks the landing, and the gap is stated in the guide and the landing message.
- Sibling plans: PLAN-AR-11 and PLAN-CL-26 implement the neighbouring settlement steps (`CHANGE_LEDGER_ROW`, `METRICS_ROW`) in `runtime.job` and may touch `JobSettlement.java`, which this plan does not edit; each registers through the replacement map, so the plans stay file-disjoint. PLAN-CL-55 deliverable 5 consumes deliverable 4 (as a value, when it opens PLAN-CL-18's record).

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-architecture/plans/PLAN-AR-05-adaptive-timeout.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
