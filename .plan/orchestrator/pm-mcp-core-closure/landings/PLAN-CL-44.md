# Landing Analysis: PLAN-CL-44 — Q-Gate bypass, build scope and lane gate

epic: pm-mcp-core-closure
workstream: WS-07
pr: #1185 (merged by the merge queue as 341eb5d7ae9ef8affc540c1be2ff2a56daaf6500, 2026-12-23)

> Landing record for PLAN-CL-44, a `land-spec` run (sender `rb-cl-44-qgate-build-scope-and-lane-gate`, message `-001`). The run's message is a lead; what the orchestrator re-read is said below.

## Corroborated against ground truth

- #1185 is merged at `341eb5d7a` (56 files); review gate `all_handled`. `total_tokens` unknown (not a defect). Gate builds and Sonar are as the run states them.
- No new entry point has a caller in `src/main`, and all are registered in `owed-outside.adoc`. Nothing that runs is affected.
- `BuildMapRouting`, `FileNeighbourSource` and `DomainDetectionPort` have no adapter (owed outside).

## Deliverable Fidelity vs Spec

The run claims 6 of 6.

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 bypass and filing | partial | built; M2 and M4 |
| D2 realized composition, verification scope | met, M1 applies | the clause "recomposed after a loop-back adds tasks" is met by form: the test composes twice with other footprints and adds no task |
| D3 build scope, second derivation, packing | **partial** | packing met; M1, M3 |
| D4 light gate | met | unknown neighbours go to the deep lane first, then the two limits |
| D5 tie rule | met on the caller's side | over the port |
| D6 leftover of PLAN-CL-87 | met | M1 and M2 of that landing closed; the amend guard has no caller (registered) |

## Three-Layer Analysis

- **Dispatch:** one read-only leaf (`execution-context-level-3`) at `341eb5d7a`; the orchestrator re-read all four majors and the specification lines behind them.
- **Verdict:** 0 blockers, 4 majors. M1 is a gate that opens when it should not.
- **M1 (layers 1 and 3): an unclaimed path builds nothing and ends `succeeded`.** `VerificationScope.java:104,180`, `DeliverableBuildScope.java:103`; the Javadoc states it as intended. Phase Workflows 02 (`:154-155`) says `unknown` blocks, and State Catalogue 03 (`:112`) gives `succeeded` to entries that changed no path. An unplanned change can bring such a path in after the outline gate.
- **M2 (layer 3): a build map refusal is an ordinary blocking finding.** `PlanQGateVerdict.java:235,279`. Phase Workflows 02 (`:209`) never routes it to a remediation and stops the plan in `precondition_unmet`. The filed finding stays pending after the map is seeded.
- **M3 (layers 2 and 3): the declared paths are lost at the description.** `TaskDescriptionSubmission.java:453,495`, `PlanQGateVerdict.java:277`. `revise` and the Q-Gate do not derive over the declared paths, against Phase Workflows 02 (`:209`); ADR `workflow-plan/045` claims it for `revise`. The run names the gap.
- **M4 (layer 3): a glob counts as one file in the bypass.** `QgateBypass.java:111-115`. One deliverable with a delete glob over a source tree skips the Q-Gate. The specification does not say how a glob counts; the orchestrator settles it fail-closed (~90 %).

## Minors kept here (no deliverable)

- Each evaluation files the mechanical findings again under new ids, and names the task only in the text.
- `Applied.unverified` of the task derivation is persisted by nobody, and no owed row says so.
- The order of the light gate's triggers is in ADR 043 only.
- The criterion refusal of `RevisionGuards` has no test of its own.
- Envelope ids start again at `envelope-1` on each description; a clash after a loop-back is not settled.
- A blank criterion passes, and a deliverable without a file bypasses: both in PLAN-CL-83 deliverable 8.

## Metrics and Anomalies

- Harness `claude`, model `claude-fable-5-2`, plugin 0.1.2311. No operator question.
- `LessonOperatorActsTest.editedLessonAccepted` is flaky on CI.
- The spec asked for failing runs at `820d9a5c`; the run gives them at its branch base, and they are compile failures.

## Reconciliation Actions

- [x] row shipped, `pr`, `landing` and plan id stamped; message archived; pair archived
- [x] `epic.md`, resume anchor and view

## Follow-Ups

- M1: **PLAN-CL-83 deliverable 6**; M3: **deliverable 7**; M2 and M4: **deliverable 8** (PLAN-CL-83 now has 8). It is the first reader of the build scope and waited for this landing anyway.
- The composition of the event `plan` over the task list has no plan (`owed-outside.adoc`, Unowned): handled in the handle-open pass of 2026-12-23.
