# Landing Analysis: PLAN-AR-23 — Baseline separation, third round

epic: pm-mcp-core-architecture
workstream: WS-03
pr: #1158 (merge `df0043ad61a0cbe1f1f8d62865170739d6e2fa20`, on `origin/main`, its parent is #1163 `9d99a84c1`)

> Landing record for one shipped plan. Written by the `analyze` verb on 2026-12-22 from the inbox message `rb-ar-23-baseline-separation-third-leftovers-002.md` (a runbook-lane landing, stamped 2026-12-22T12:26:42Z, harness `opencode`), after verifying its claims against git, the CI abstraction and the merged code. A claim of the lane is a lead, never a fact.

## Deliverable Fidelity vs Spec

PR #1158 is `merged` at `df0043ad6` (`ci pr view`, `ci pr queue-state`; merge-group run 51054473164 succeeded); 54 files, +1205/-354. The lane reports `deliverables_done=2` of 5 and calls D3 to D5 "implemented, not fully evidenced". The reading finds no deliverable met in every lettered condition: 14 of 23 conditions met, 9 partly met, none untouched.

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 Fail-closed verdict, explained `baseline_red` | shipped-modified: (c), (d) met; (a) the engine reports no debt, one Javadoc still states the old rule (L2-1); (b) "the gate's only failure" is never established (L3-1) | `BaselineVerdictEngine.java:106-115`, `ChangeLedgerRecord.java:328-332`, `BaselineRedRow.java:161-173`, `ChangeLedgerRowStep.java:439-441` |
| D2 The worktree port is enforced | shipped, (d) partly: `classifyRun` is called by an `evaluate` overload that itself has no caller; the owed row for the `Optional` port return is missing (L2-4) | `BaselineWorktrees.java:142-160`, the overload at the end of the class |
| D3 Module directories, diagnostic paths | shipped, (c) partly: the linearity test cannot fail (L2-3) | `ChangeLedgerRowStep.java:311`, `DiagnosticPathsTest.java:362-373` |
| D4 Settlement report consumed, causes kept | shipped-modified: (a), (b), (c) met; (d) two required tests are missing (L2-2); (e) the summaries are scoped by category, not by producing parser (M-2) | `ChangeLedgerRowStepTest.java:600`, `BuildLogParsers.java:152-155` |
| D5 Link check, names, pins, hygiene | shipped-modified: (b), (d) met; (a), (c), (e) partly (L2-3, L2-5, M-4) | `AdrLinkTargetsTest.java:28-34,150-168`, `UncoveredChangesTest.java:195-216` |

## Three-Layer Analysis

Read by one read-only leaf (`execution-context-level-3`, the `orchestrator.analyze` surface) at the merge commit, by reading, no build, no test run, no write. The spec and the lane's narrative reached it as data; it opened no `.plan/` path and fetched nothing.

- **Dispatch:** one read-only leaf per landing — reason: five deliverables with 23 lettered conditions over 54 files.
- **Verdict:** layer 1 findings — 2 minors; layer 2 findings — 3 rated major; layer 3 findings — 1 major, 3 minors, 1 info.
- **Re-read by the orchestrator at the merge commit:** the four majors at every line cited, `ChangeLedgerRowStep.java:275-480,612-625`, `BaselineVerdictEngine.java:25-135`, `BaselineWorktrees.java:125-275`, `AdrLinkTargetsTest.java` (whole), the owed-outside rows, ADR `core-build/024`, `DiagnosticPaths` at the parent, `JobRecoveryStep.java:335-342`, the absence of a PLAN-AR-23 entry in `doc/Traceability.adoc`. The rest of the `checked` rows are the leaf's.

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence (file:line) |
|---------|-------|---------|----------|----------------------|
| L1-1 | the four OBSERVED claims and both HYPOTHESIS claims hold at the parent | checked (leaf) | confirms | `BaselineVerdictEngine.java:106` at the parent |
| L1-2 | D3(c): the quote-closing scan is quadratic, and the blank-message rewrite bypasses a fallback | checked | refutes | a scan that finds no quote can happen once per quote type and a successful one is consumed (`DiagnosticPaths.closingQuote` at the parent); `Diagnostic` rejects a blank message |
| L1-3 | D5(e) asks to remove the `@Builder` of `JoinIndex`, a record of four components, against CLAUDE.md | checked | refutes | `UncoveredChanges.java:311`; the exception was added to `GeneratedBuilderContractTest`; a defect of the spec, not of the lane |

**Layer 1 verdict:** findings — 2 minors, both defects of the orchestrator's spec.

### Layer 2 — Implemented

| Finding | Severity | What is wrong | Evidence |
|---------|----------|---------------|----------|
| L2-1 | major (a false claim) | the Javadoc of `BASELINE_DEBT_ONLY` says "No base result or build was obtained ... fail-closed, debt-only red", the opposite of the merged rule and of ADR `core-build/024`; the file was in the Expected Surface and untouched | `ChangeLedgerRecord.java:328-331` (`@param baseCommit` at `:312` is untrue for such a row too) |
| L2-2 | major (a required condition not built, not disclosed) | D4(d) asks for a fault test of `FootprintLabels.evaluate` and for the two-thread test over the red, `baseline_red` and interrupted paths; neither exists, `concurrentSettlementsStampOnce` still covers `SUCCEEDED` alone | `ChangeLedgerRowStepTest.java:600-642` |
| L2-3 | major (tests that cannot fail) | `pathologicalQuotedMessageScansLinearly` has one quoted token, so one closing-quote scan runs and it passes at the parent; `largeJoinIsLinear` joins 2,000 exact paths in 2 s, which a quadratic join meets as well | `DiagnosticPathsTest.java:362-373`, `UncoveredChangesTest.java:195-216`; the lane disclosed the first |
| L2-4 | minor | the owed row for `Port.existingTree` returning `Optional` is missing, and the `GateInputs` adapter row does not name `discoveredModules`, which `GateInput` now requires | `owed-outside.adoc:1212-1216` |
| L2-5 | minor (false statements) | the register says "each owed item has exactly one row" while the PLAN-AR-11 row only points at another; `AdrLinkTargetsTest` says the planted link is in a test resource (it is in a `@TempDir`) and that every target resolves inside the repository (one outside is counted and not checked) | `owed-outside.adoc:16,906-910`, `AdrLinkTargetsTest.java:28-32,163-166` |
| L2-6 | minor | no traceability entry, although the spec and CLAUDE.md ask for it in the plan's own pull request; the lane lists it as open | `doc/Traceability.adoc` |

Statements of the lane the merge does not bear out: "deliverable 1 met" and "2 met" (above), "fixed by naming all refused lines" (one refused line still fails every green stamp, which the spec's alternative allows), "no surface drift" (`BuildSystemRecords`, `SettlementStep`, `RuntimeLogMessages` and further ADRs are outside the declared surface; each is explained by a deliverable). No file of the diff is unexplained.

**Layer 2 verdict:** findings — 3 rated major, 3 minor. The failing-at-base runs of D1 to D3 are not shown by reading (the log ids are in the lane's progress file); for D4 and D5 the lane captured none.

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `ChangeLedgerRowStep.java:439-441`, `BaselineRedRow.java:168-172` | a failed gate with measured, passing test counts, a coverage failure in an unchanged module, and a second real error the parser did not file | the red is stamped `baseline_red` and so counts as a degraded pass; "the gate's only failure" (Javadoc, guide, ADR 024) is inferred from the presence of test counts, which says nothing about the cause. Reachable once the owed `GateInputs` adapter is wired | major |
| L3-2 | `BaselineRedRow.java:169` | a debt-only red beside a baseline warning | a failed build row instead of `baseline_red`; fails closed and is pinned on purpose | minor |
| L3-3 | `ChangeLedgerRowStep.java:286-289`, `SubprocessJobRunner.java` | the failed row cannot be recorded either | the second exception keeps its message and loses its cause; the runner logs `reason()` and never `cause()` | minor |
| L3-4 | `JobRecoveryStep.java:335-342` | `METRICS_ROW` fails and then the gate step fails | recovery reports the first failed step only (`METRICS_ROW` is not implemented here yet) | minor |
| L3-5 | `ChangeLedgerRowStep.java:323-328` | an empty or incomplete build map | an unclaimed source needs no coverage entry, so the join reads derived with nothing uncovered; this is what the specification and the guide say | info |

**Layer 3 not shown by reading:** whether the build, the coverage and the integration-test runs are green beyond the CI verdicts; whether the link floors (300 files, 800 links) hold on another checkout.

**Layer 3 verdict:** findings — 1 major, 3 minor, 1 info. Reported to the operator in the same turn, not fixed inline.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md § Code Standards | absence is `Optional` on return, `@Nullable` on a component | conforms | `Port.existingTree`, `Outcome.Failed.cause` |
| CLAUDE.md § Code Standards | a record of four or more components carries `@Builder` | deviates, ordered by the spec (L1-3) | `UncoveredChanges.java:311` |
| CLAUDE.md § Code Standards | a new `LogRecord` is documented and asserted | conforms | `PM_RUNTIME-169`, `doc/log-messages/pm-runtime.adoc`, `SubprocessJobRunnerTest` |
| CLAUDE.md § Code Standards | no new hand-written test double | conforms (one throwing lambda, read as in PLAN-AR-27) | `ChangeLedgerRowStepTest.java:506-508` |
| CLAUDE.md § Module Documentation | one ADR per design decision | deviates (info): the rule that every discovered module's build output is side state has a guide paragraph and no ADR | `core-build.adoc`, ADR `runtime-job/033` |
| CLAUDE.md § Project | traceability in the plan's own pull request | deviates (L2-6) | `doc/Traceability.adoc` |
| CLAUDE.md § Dependencies, § Dependency Rules | no dependency added, the module rules hold | conforms | no `pom.xml` in the diff |

## Minors kept here (no deliverable)

| Finding | Severity | File:line |
|---------|----------|-----------|
| M-1 L3-2, L3-3 and L3-4 above | minor | as above |
| M-2 the summary predicates run over all registered parsers; the Javadoc of the registry does not name `Test Suites` | minor | `BuildLogParsers.java:144-155` |
| M-3 `classifyRun` has no caller beyond an unused overload; the guide does not cite `dirtyingRunWithholdsFallback` | minor | `BaselineWorktrees.java` (last method) |
| M-4 the planted control covers `link:` and `include::`, not `xref:`; `fateFailureSkipsCleanup` is a pin; the recovery consumer of the skipped steps has no test | minor | `AdrLinkTargetsTest.java:104-122`, `JobRecoveryStep.java:339` |
| M-5 a display name says the output "is side state" where the assertion says it is not recorded; the coverage rule sits in ADR `runtime-job/033`, whose subject is another; `ModuleInput` still says "or Gradle project path" | info | `ChangeLedgerRowStepTest.java:556`, `FootprintLabels.java` |

## Metrics and Anomalies

- Tokens: `unknown`; `plugin_version` `unknown` (no concern, the operator's word of 2026-12-13 and 2026-12-21). Model `deepseek-v4.1-flash/high`, effort `high`.
- Duration: worktree 2026-12-21 22:29 local, merged 2026-12-22 before 12:26Z, with an external stop overnight.
- Anomalies: CI was red in the untouched `pm-provider-git` (a JGit snapshot) and Sonar undecidable; the operator answered "wait for 90 minutes and then rebase on main and continue", later "main is fixed. rebase and continue"; the lane merged `main` in, as its rule says. The self-review round was not run (`budget-exhausted`, reported by the lane).

## Routing and Merge Behavior

- Review: `runbook_lane review-gate --pr-number 1158`, re-read 2026-12-22: 0 unresolved threads, 0 body findings, 0 handled, `merge_allowed true`, equal to the landing's numbers. CodeRabbit reviewed four heads by the lane's account; its check on the merge head reads `NEUTRAL`. Sourcery was skipped (quota).
- CI/merge: 20 checks, overall `success`, merged through the merge queue. No conflict with a sibling plan is recorded.
- Halt-answer provenance: the two operator answers above, in the lane's message; no `answered_by` record.
- Sonar: 0 open issues and gate `ok` by the lane's account; the SonarCloud check of the PR passed; the open count is **not re-verified** (the server did not connect).

## Reconciliation Actions

- [x] row `status` → `shipped`, `pr` 1158, `landing` `landings/PLAN-AR-23.md`, `plan_marshall_plan_id` `ar-23-baseline-separation-third-leftovers`
- [x] epic.md narrative reconciled (the PLAN-AR-11 and PLAN-AR-19 entries retired, two watches brought up to date, one entry for this landing)
- [x] the leftovers appended to the staged PLAN-AR-28 (deliverables 6 and 7)
- [x] resume anchor written, `queue-view.md` regenerated

## Follow-Ups

Routing: standing rule R22 point 3a (revision s5) and the `default` plan profile. PLAN-AR-28 is staged, not started, and is the epic's one leftover plan, so it takes the items and grows from five deliverables to seven (cap eight); no new plan, none asked.

- L3-1 and L2-1 → PLAN-AR-28 deliverable 6. Design rule decided by the orchestrator at confidence 80 (threshold 70), reversible: "the gate's only failure" is a fact the `GateInputs` adapter supplies, and its absence fails closed.
- L2-2, L2-3, L2-4, L2-5 and L2-6 → PLAN-AR-28 deliverable 7.
- The minors M-1 to M-5 stay here.
- Owed outside (R24), unchanged: the `GateInputs` adapter, the registration of the step and the port implementations.
