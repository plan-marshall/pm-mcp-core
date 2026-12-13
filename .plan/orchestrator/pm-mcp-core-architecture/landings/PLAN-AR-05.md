# Landing Analysis: PLAN-AR-05 — The adaptive timeout feeds its baseline: feed rules, residue classification, the observation step and the seeded CI wait

epic: pm-mcp-core-architecture
workstream: WS-03
pr: #883 (merge commit 22b3362319811e9dba52652e3e71ee5dc048695d, on `main`)

> Landing record for one shipped plan. Written by `analyze` from the inbox message `rb-ar-05-adaptive-timeout-001.md`, corroborated against git, the PR and the merged code. Profile: `default`.

## Deliverable Fidelity vs Spec

Corroborated first: PR #883 is `merged` with merge commit `22b33623` (`ci pr queue-state`: `pr_state merged`, merge-group run `49052166195` concluded `success`), the tip of `origin/main` at analysis time; `runbook_lane review-gate --pr-number 883` re-reads `unresolved_review_threads 0`, `review_body_findings_total 0`, `review_body_findings_handled 0` — equal to the landing's facts. `inbox landing-check`: `complete: false`, missing `total_tokens` and `plugin_version` (both `unknown`). Folded into the existing Open Defect of the incomplete landings.

Surface delta (`landing-check --declared-paths --realized-paths`): declared 18, realized 32, `expansion_detected`. Added (15), of which the **behaviour-bearing** ones are `pm-core/.../store/BuildTimingsStore.java` (declared *Not surface — read only*), `pm-providers/pm-provider-git/.../JGitOperations.java` (declared *Not surface: `pm-providers/`*) and `pm-runtime/.../verify/DecoyPlacement.java`; the rest are tests and a doc paragraph (`BuildTimingsStoreTest`, `JGitOperationsPathTest`, `DecoyPlacementTest`, `GitMetadataGuardTest`, `GitMetadataWorktreeAdvanceTest`, `SubprocessJobRunnerTest`, `AgentStartedDetectorTest`, `DocumentationScanTest`, `MarshallPluginScanTest`, `core-discovery.adoc`, `job/package-info.java`) and ADR `runtime-job/028` (the declared `NNN`). Missing (1): the ADR's `NNN` placeholder.

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 the feed rules | shipped-as-specified | `TimingFeedRule.decide` (`TimingFeedRule.java:72-97`, re-read), `TimingFeedDecision`, `TimingFeedFacts`; `TimingFeedRuleTest.rows` over a 26-row table (missing rows: a cancelled worker, a fresh worker `failed_unparsed`/`indeterminate`); `JobSettlement` and `SettlementStep` are not in the diff, as specified |
| D2 residue classification and its two seams | shipped-as-specified | `ResidueClassifier` (`RESIDUE_FILE_THRESHOLD = 500`, an unanswered residue seam is `poisoned`, an unanswered cold-start seam is no event); `ResidueProbe` and `ColdStartProbe` are interfaces so `pm-runtime` keeps no provider dependency; `ResidueClassifierTest` pins the threshold and both unanswered cases |
| D3 the `TIMING_OBSERVATION` step and the documentation | shipped-modified | `TimingObservationStep.run` (`:144-151`, re-read) observes or escalates; a nameable store failure is `Failed`; `budget_derivation` stays out of the report (`keepsTheDerivationOutOfTheReport`); `escalatesAndIsCleared` on a real `BuildTimingsStore`. **Modified:** a new public store operation `BuildTimingsStore.clearEscalation` (L2-1), and the clause "a `timed_out` outcome is `no_verdict` whatever the derivation" has no code and no test in the diff (L2-2) |
| D4 the seeded CI wait budget | shipped-as-specified | `SeededWaitBudget.expectedDuration` (`:64-107`): learned, else operator, else `3600`; a review-bot wait returns empty; returns an `Optional<Duration>`, no deadline; `SeededWaitBudgetTest` covers all four orders |
| Added, unplanned | — | the macOS fix the operator approved by answer (questions 2-4): `JGitOperations` (+193), `DecoyPlacement`, five test classes made canonical-path-safe or skipped on macOS (L2-3 to L2-6) |

## Three-Layer Analysis

The landing was read on three layers by one read-only leaf (`execution-context-level-3`, `orchestrator.analyze`), by reading only. The orchestrator re-read at `file:line`, at the merge commit, the points marked **re-read**; every other point is the leaf's reading and is recorded as an **unverified lead**.

- **Dispatch:** one read-only leaf per landing — reason: reading merged code is the depth the dispatch rule exists for, and one landing's read must not share context with another's.
- **Verdict:** layer 1 findings (2 minor); layer 2 findings (**2 major**, 5 minor); layer 3 findings (**1 major**, 5 minor, 2 not shown by reading).

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence (file:line) |
|---------|-------|---------|----------|----------------------|
| none | `BuildTimingsStore.observe` at `:73` and `escalate` at `:104`, no hygiene-threshold member; `observe` clears the escalation in the same transaction | checked (leaf) | confirms | `BuildTimingsStore.java:73,104` at the base |
| none | nothing fed the store: `JobSettlement.java:119-120` mapped `TIMING_OBSERVATION` to `notImplemented`; the replacement seam is at `:105-107` | checked (leaf) | confirms | `JobSettlement.java:105-120` at the base |
| none | a poisoned observation is blended only while no clean one exists, so an unanswered residue seam stored `poisoned` is consistent; the CI-wait order is learned, operator, `3600` | checked (leaf) | confirms | `BuildTimings.java:156-167`; `01-job-budgets-and-waits.adoc:238` |
| L1-1 | Premise (c) is half wrong: `pm-runtime/pom.xml` has no provider dependency, but `GitOperations` **does** declare a status operation (`status(StatusInput)` with `listIgnored`); the real gap is a **count** of ignored files at job start, which the collapsed listing does not give. ADR `028` and the guide state this correctly | checked (leaf) | refutes | `GitOperations.java:58,384` at the base |
| L1-2 | "The CI key" of the seeded wait is never defined as a wait key; the only keys the spec defines for `ci` are operation keys `ci:<operation>`, fed by in-process operations whose duration is seconds. The test pins the wait to `ci:checks`; if the assembly passes an operation key, a learned figure of seconds outranks the operator budget and `3600` and the wait shows overdue after three times that | checked (leaf) | refutes | `SeededWaitBudgetTest.java:14`; `03-parsers-and-gates.adoc:42` |

**Layer 1 verdict:** findings — 2 minor. Not persisted by `corpus set-verdict`: the spec is archived in this same reconciliation.

### Layer 2 — Implemented

| Deliverable | Code trace | Test that can fail | Unexplained file / unborne claim | Verdict |
|-------------|------------|--------------------|---------------------------------|---------|
| D1 | `TimingFeedRule.java:72-97` | `TimingFeedRuleTest.rows` | — | checked |
| D2 | `ResidueClassifier.java:56-72` | `ResidueClassifierTest` | — | checked |
| D3 | `TimingObservationStep.java:144-217` | `TimingObservationStepTest` | **L2-1 (major):** `BuildTimingsStore.clearEscalation` (+23, `:127-136`, re-read) is a new public store operation in a file the spec declares read-only, with two tests; it is explained by D3 (an ignored finished run must still clear the escalation) but has no entry in the Store Schemas specification. It is additive: `observe` and `escalate` are unchanged | checked (re-read) |
| D3 | `no_verdict` clause | — | **L2-2 (minor):** "a `timed_out` outcome is `no_verdict` whatever the derivation" has no code and no test in the diff (no `NO_VERDICT` hit in `pm-core` or `pm-runtime` `src`); the step cannot derive verdicts. "D1-D4 all met" over-claims this clause | checked (leaf) |
| D3 | `TimingObservationStepTest.java:163-166,203` | `observesIntoTheCleanBaseline` | **L2-3 (minor):** `verify(residueProbe, coldStartProbe)` is asserted as "both seams were asked once", but `seamsAnswer` builds nice mocks with `andStubReturn`; EasyMock does not verify stubs, so the assertion passes with neither seam called (re-read). Only `seamsUnasked` (a strict mock) checks | checked (re-read) |
| undeclared | `JGitOperations.java:452-652` | `JGitOperationsPathTest` (one new test) | **L2-4 (major):** +193 lines in a tree the spec declares *Not surface* rewrite the commit staging and index restore (`stage`, `replacingLink`, `stageReplacingLink`, `restore`, `rebuildIndex`; the snapshot type changes from a map to a list; `restoreIndex` and `restoreWholeIndex` are deleted). It is **not** explained by D1-D4. The lane attributes it to the macOS fix, but the diff handles a symbolic link that replaces a tracked directory, not a canonicalised temp path; production behaviour of `git.commit` changed. Whether it fixes the failure needs a run | checked (leaf) |
| undeclared | `DecoyPlacement.java:483-488` | `DecoyPlacementTest` | **L2-5 (minor):** `outsideHome` now accepts a manifest path under the home's unresolved form as well as the real home (re-read); the test change records real-path entries, so no test covers the new branch; `physicallyInside(path, realHome)` still guards | checked (re-read) |
| undeclared | `SubprocessJobRunnerTest.java:1519` | `pidReuse` | **L2-6 (minor):** a fifth pm-runtime test class is touched and it is a **skip**, not a canonicalisation fix: `pidReuse` gets `@EnabledOnOs(OS.LINUX)` (re-read), so the reused-PID-not-signalled property is no longer tested on macOS | checked (re-read) |
| undeclared | `core-discovery.adoc:92`, `DocumentationScanTest`, `MarshallPluginScanTest` | — | **L2-7 (minor):** the narrative "a discovery fix" is not borne as a code fix: `pm-core` discovery production files are untouched; `DocumentationScan` and `MarshallPluginScan` already called `ConfinedFiles.canonicalRoot` at the base; the landing adds two regression tests and a doc paragraph | checked (leaf) |

**Layer 2 verdict:** findings — 2 major (L2-1, L2-4), 5 minor. "Test-first", "failing at `820d9a5c`" and "16 tests in four classes" are run-only and **not shown by reading**; all eight production classes and four tests are new in the merge, so they cannot compile at `820d9a5c`.

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `SettlementStep.java:62-72`, `JobSettlement.java:203-204` (re-read) | a corrupt or unreadable `build-timings.json` (`StoreRefusal`, `UncheckedIOException`), or any fault of the probe or the facts function | the order is `FATE, WORKER_QUEUE_TASK, METRICS_ROW, CHANGE_LEDGER_ROW, TIMING_OBSERVATION, SLOT_RELEASE` and the settlement breaks on the first `Failed`, so `SLOT_RELEASE` never runs and the lease is held until the next runtime start. Today the runner settles with no slot, so the effect is an ERROR `PM_RUNTIME-207` and an unfed key; once a slot is passed, a bookkeeping step gates a resource release. The lane called this "latent" and it is real | **major** (latent today) |
| L3-2 | `TimingObservationStep.java:163-176` (re-read) with `TimingFeedRule.java:79-81` (re-read) | a `timed_out` run sets the escalation; the retry of the same key is `cancelled` (plan pause) or `killed` (drain) | `TimingFeedRule` ignores killed and cancelled runs, but `ignored()` clears the escalation for every `ENDED`, non-fixed-budget run, so the cancelled retry consumes it and the next run starts at the unescalated budget and can time out again. The spec says the *next finished run* clears it and excludes killed and cancelled from finished feeding; no test pins either way | minor |
| L3-3 | `TimingObservationStep.java:191-203` (re-read) | a `ResidueProbe` or `ColdStartProbe` that throws `UncheckedIOException` | classification runs inside the `try` whose catch is `UncheckedIOException \| StoreRefusal`, so a throwing probe fails the step (and stops the settlement, L3-1) and the run is lost; only `Optional.empty()` is fail-closed (`poisoned`). Inconsistent with ADR `028`'s fail-closed rule; a cold-start probe fault is likewise not "no event" | minor |
| L3-4 | `TimingFeedRule.java:94` (leaf; the fall-through re-read at `:94-97`) | an `indeterminate` in-process operation of at least one second | falls through to `feed()` with the measured duration; the spec says an operation "has finished when it returned a result of its contract" and an out-of-contract end is not that; a `rate_limited` transport outcome also feeds | minor |
| L3-5 | `TimingObservationStep.java:194-196,228` (re-read for the loop) | a failure on attempt *k* of a warm worker's batch | each attempt is its own store transaction, all with the run's `endedAt`; attempts `1..k-1` are fed, `k..n` lost, and recovery skips settled jobs; documented. A slightly short baseline, no double feed | minor |
| L3-6 | `BuildTimingsStore.java:128-132` (re-read) | a concurrent `observe` between the unlocked `timings(key)` check and `update` | the `Optional` is non-empty although the escalation was already cleared, so the step reports "the escalation is cleared" wrongly in that race; the locked `update` is benign | minor |
| L3-7 | `JGitOperations.java:573-575,505-513` (leaf) | an invalid path in `new DirCacheEntry(path)` between `lockDirCache` and `commit` | no `try/finally` unlock, so `index.lock` stays held; the window grew with the rewrite; the `rebuildIndex` Javadoc names a `repository` parameter that is `DirCache index`; whether the restore is correct for staged and racily-clean entries needs a run | not shown by reading |
| L3-8 | `ResidueProbe.java:27` (leaf) | an assembly implementation that measures live at settlement | the contract is the count at the run's *start* but the probe is asked at the end and `JobRecord` carries no start-time count; a live measure would poison every run (the run's own build output). No producer exists, so nothing can fail on it yet | not shown by reading |

**Layer 3 not shown by reading:** L3-7 and L3-8 — a run alone shows whether the commit restore is correct and what an assembly probe measures.

**Layer 3 verdict:** findings — 1 major (L3-1, latent), 5 minor, 2 not shown by reading.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md § Code Standards | `@NullMarked`; absence as `Optional`; no generic `Exception` catch; `@UtilityClass` for static-only classes; no logger or `System.out` in the new classes | conforms | `job/package-info.java:122`; `TimingFeedRule`, `ResidueClassifier`, `SeededWaitBudget` are `@UtilityClass`; the step catches `UncheckedIOException \| StoreRefusal` only; no new `LogRecord` so no `LogMessages.adoc` entry is owed |
| CLAUDE.md § Code Standards | test doubles are EasyMock, no new hand-written fake | conforms | the probes are EasyMock mocks; but see L2-3, the nice-mock `verify` is vacuous |
| CLAUDE.md § Code Standards | assertion messages of 20-60 characters | conforms | pattern scan of the four new test classes; not a compile check |
| CLAUDE.md § Code Standards | test data from `cui-test-generator`; a literal only where it is the contract | deviates | `TimingFeedRuleTest`, `TimingObservationStepTest` and `ResidueClassifierTest` use fixed durations and budgets (`Duration.ofSeconds(60)`, `PT15S`, `100_000L`) as inputs, beyond the part the class Javadoc names as contract literals |
| CLAUDE.md § Dependency Rules | no dependency added; `pm-runtime` depends on no provider | conforms | `pm-runtime/pom.xml` is not in the diff |
| CLAUDE.md § Work Packages | a landing stays inside its declared surface | deviates | `BuildTimingsStore.clearEscalation`, `JGitOperations` (+193) and `DecoyPlacement` are undeclared and behaviour-bearing; the link to the operator-approved macOS fix is shown by reading only for the four `toRealPath` test classes |
| CLAUDE.md § Code Standards (Javadoc, `failOnWarning`) | every public type documented; no warnings | not_shown_by_reading | whether the stale `@param` in `JGitOperations.rebuildIndex` raises a doclint warning needs a build |

## Minors kept here (no deliverable)

Per the `default` profile, minors and infos stay in the landing record and are not separately chased: L1-1, L1-2; L2-2, L2-3, L2-5, L2-6, L2-7; L3-2 to L3-6. The lane's own residue items are the same population: `SettlementStep` and `JobSettlement` Javadocs still describe the timing observation as a seam (the spec marks both files not-surface; PLAN-AR-11 may touch `JobSettlement`); the batch is not atomic (L3-5); the residue and cold-start seams answer empty until `pm-provider-git` produces the count and the assembly the cold-start fact, so every run is stored `poisoned` until then; the CI wait record that carries the seeded duration is owed to the closure epic (PLAN-CL-18's type, PLAN-CL-55).

## Metrics and Anomalies

- Tokens: `unknown` — the `opencode` harness reports none; recorded as unobserved, never as zero.
- Duration: not measured by the lane.
- Anomalies: four operator questions at the build gate (the lane asked whether to exclude failing host-specific classes; the operator chose to fix them in this PR each time, which is the origin of the undeclared footprint); one `git checkout --theirs` to resolve four conflicted `pm-core` discovery files in the merge of `main` (the lane forbids `git checkout -- <path>`); one inline `python3 -` heredoc; one launch-fault `execution_failed` re-run in-process; one CI `quarkus-alignment` job failed on an HTTP 429 from Maven Central and was re-run.

## Routing and Merge Behavior

- Review: `coderabbit` (required) was refused on quota twice (19:29Z, 21:00Z), reviewed at 22:41Z and later; every finding fixed and every thread resolved; `sourcery` (optional) refused on its monthly line limit until 2026-12-21. `review-gate` re-read equals the landing's numbers, so no difference to classify. Sonar's 7 findings across the heads were fixed.
- CI/merge: merged through the merge queue as `22b33623`. Local gate green at the head (`verify -Ppre-commit` 16,414 tests, coverage, `pm-runtime` integration tests 39).
- Sonar: `sonar_open_new_issues 0`, `quality_gate_status ok`, as claimed.
- Collision observed: none with a running plan at merge. The footprint overlaps staged specs at `doc/Traceability.adoc`, `03-parsers-and-gates.adoc` and `job-runtime.adoc` (AR-09, AR-10, AR-11, AR-14: declared, expected), and `core-discovery.adoc` (AR-02, AR-08, AR-13). **The overlap that held AR-14 back is gone**: AR-05 has landed.

## Reconciliation Actions

- [x] row `status` → `shipped` — `orchestrator queue --transition PLAN-AR-05 --status shipped`
- [x] row `pr` stamped — `883`
- [x] row `landing` stamped — `landings/PLAN-AR-05.md`
- [x] row `plan_marshall_plan_id` stamped — `ar-05-adaptive-timeout`
- [x] epic.md narrative reconciled (queue annotations, Open Defects, Watches)
- [x] defects opened: L2-1 / L2-4 (undeclared production change), L3-1 (settlement stops before the slot release); recurrence on the incomplete-landing defect
- [x] resume anchor updated; `queue-view.md` regenerated

## Follow-Ups

Routing applied per `standards/plan-profiles/default.md` (Handling leftovers): no follow-up became a spec without the operator's word.

- **L3-1 (major, layer 3, latent)** and **L2-1 / L2-4 (major, layer 2)** — reported to the operator in the same turn; none fixed inline. Recorded as Open Defects in `epic.md`; each becomes a fix plan only on the operator's word. L2-4 is in `pm-provider-git`, which the providers epic (`pm-mcp-core-providers`) owns; the operator may want that epic told (a write to its inbox is the sanctioned channel, but it is not made without the operator's word).
- **L3-2 (a cancelled or killed retry clears the escalation)** — recorded as a Watch for PLAN-AR-11, which edits `runtime.job` settlement neighbours.
- **L1-2 (the wait key)** — recorded as a Watch for PLAN-CL-55 deliverable 5 (the closure epic), which opens the wait record and passes the key.
- **Owed outside** — the registration of the step and of the two probes, the cold-start fact producer (assembly); the git count behind the residue seam (providers epic, PLAN-PV-01); the wait record (closure epic). Already in the landing's residue.

## Addendum 2026-12-13 (operator's standing rule for leftovers, R22 s3)

- L3-1 and L2-1 are placed in PLAN-AR-11 deliverable 5 (staged, same `runtime.job` settlement and `core.store`).
- L2-4 is withdrawn as a defect: the merged PR body names the `JGitOperations` change as an operator-directed gate fix (a symbolic link replacing a tracked directory is staged through the index) and the merge carries `JGitOperationsPathTest` for it. It stays here as an undeclared surface of the landing; nothing is placed.
- The minors of this record stay here; none is a leftover under R22 point 1.

