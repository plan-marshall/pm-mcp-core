# Landing Analysis: PLAN-CL-34 — Decision setup and entry scopes and the answer decision-log line

epic: pm-mcp-core-closure
workstream: WS-05-operator-surfaces
pr: #1106 (merged by the merge queue as f61e4f525bf80e089f9bc394ef009254055ed444, 2026-12-20). The plan's earlier PR #1099 was closed unmerged.

> Landing record for PLAN-CL-34, a runbook-lane run (sender `rb-cl-34-decision-setup-and-entry-scopes`, message `-001`). The lane's message is a lead.

## Corroborated against ground truth

- PR #1106 merged; the merge is 34 files. `landing-check`: `complete: false`, `missing_keys` = `total_tokens`, `plugin_version`. Open Defect of the lane.
- Harness `opencode`, model `deepseek-v4.1-flash/high`. `steps`: all `done`, `self-review:clear`. `deliverables_done=4` of 4. Review numbers (0 unresolved, Sonar 0 open) are the lane's own, **not re-verified**.
- The lane says every deliverable is "met by form, base compile-red at `d9f4aa11`": the base failure is a compile failure, not an assertion failure. The lane states this itself.

## Surface delta (declared 34, realized 34)

`expansion_detected`: 13 added, 13 declared paths not in the merge.

- **Missing (13), mostly correct:** two directory tokens (`pm-core`, `pm-runtime`), five read-only entries (`doc/plans/README.adoc`, three specification files, `PendingEntryCreation` and its test, unedited as required), two ADR placeholders realized as runtime-question 007 and workflow-decision 003. Two matter mildly: `OpenDecisions.java` / `OpenDecisionsTest.java` are unchanged, so the setup and entry delivery were already present and no `OpenDecisions` case gained a setup or entry assertion.
- **Added (13):** `DecisionLog`, `DecisionLogTest`, `QuestionRecord`, `QuestionRecordCodec`, `core-store.adoc` (the spec said "no pm-core code", L1-1), `DecisionPartReaderTest`, `generated-builder-refusal-exceptions.txt`, `DecisionStore`, `EntryDecisionCopyTest`, two ADRs, `owed-outside.adoc`, `model-work/06-envelopes-questions-deadlines.adoc`. The lane's drift list omits three of them.

## Deliverable Fidelity vs Spec

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 decision-log line of an answer | shipped | `DecisionAnswerEndpoint` allocates the id and appends one decided line per answer, `AnswerRequest.decisionId` is gone, ADR 005 amended and ADR 007; tests per kind and channel, `follows`, correction both ways, rollback. The `revisits` writer is missing in production (L3-1) |
| D2 a project's setup asks | shipped, **partial** | the workspace answer is stored in the workspace logs (tested); announcement, chat and block live in `DecisionScopes`, which has no production caller; owed outside |
| D3 a start's entry asks and statements | shipped, **partial** | entry stores, `entry` block and the copy into the plan are tested end to end (`EntryDecisionCopyTest`); the announcement shares the D2 gap |
| D4 the PLAN-CL-33 leftovers | shipped, **partial** | (a), (d), (e), (f) met; (b) the `later()` test cannot fail (L2-2); (c) is two caller-supplied booleans; the recommendation-leak check is weak |

## Three-Layer Analysis

- **Dispatch:** one read-only leaf for this landing (`execution-context-level-3`), reading at `f61e4f525`: no build, no test run, no write.
- **Verdict:** layer 1 inconsistent (minor); layer 2 partial; layer 3 defects, **no blocker, one major**. The orchestrator **re-read** `DecisionAnswerEndpoint.java:229-247`, `NoneFitsAndLaterTest.java:172-192` with `NoneFitsAndLater.java:228-235`, and the `git grep` for `revisits` writers and `DecisionScopes` callers in `src/main`. The remaining points are the leaf's reading.

### Layer 1 — Specified

- **L1-1** The spec says "Three deliverables" and lists four; D4's Done-when is glued to D3's line. "This plan changes no pm-core code" cannot hold: D1(b) needs a batch decision-log append and a `revisits` link on the question record, which only the pm-core types carry.
- **L1-2** D2 asks for chat offered-or-disabled tests while the spec says routing is PLAN-CL-76's; `ChatRouting` already existed. D1 does not say whose choice a multi-part decision records or how it is bounded.

### Layer 2 — Implemented

- **L2-1 (major) `DecisionScopes` has no production caller** (its only `src/main` reference is a comment at `DecisionAnswerEndpoint.java:351`); the announcement, chat and block guard of both scopes are exercised only by `DecisionScopesTest`. Disclosed: `doc/plans/owed-outside.adoc:1205` names `DecisionScopes` among the classes the assembly wires. Met by form, not a misstatement; no new placement.
- **L2-2 (major) The D4(b) `later()` test cannot fail.** Re-read. `NoneFitsAndLater.later()` takes no argument and returns `new Later(ANNOUNCE_STATE, true, List.of())` (`NoneFitsAndLater.java:231-233`); the test compares the question log's bytes before and after a call that cannot reach the log (`NoneFitsAndLaterTest.java:178-190`). It is the "test that cannot fail" the deliverable was to remove. **Placed:** PLAN-CL-37 deliverable 6.
- **L2-3 (minor)** `DecisionScopesTest` "stores of each scope" only compares three `storePath()` strings; the routing assertions live in `DecisionAnswerEndpointTest`. `OwnWordsInterpretation.refuseRecommendation` detects only the verbatim rationale; `NoneFitsAndLater` conditions are two adjacent booleans.

### Layer 3 — Correct

- **L3-1 (major) The `answered_differently` correction has no production trigger.** Re-read. The endpoint needs `QuestionRecord.Decision.revisits` on the asked line (`DecisionAnswerEndpoint.java:233-234`), but only the codec constructs that record (`QuestionRecordCodec.java:377`); nothing in `src/main` sets it. The envelope's own `revisits` is parsed by `DecisionEnvelopeReader` and is separate. `owed-outside.adoc` has no row for the hand-off. **Reported to the operator at once, not fixed inline. Placed:** PLAN-CL-37 deliverable 6 appends the owed-outside row.
- **L3-2 (minor)** "Every refusal is decided before anything is staged" holds only for the pre-checked refusals (`DecisionAnswerEndpoint.java:249-277`).
- **L3-3 (minor)** A revisiting answer is compared with the first decided line's choice, ignoring a later `corrected` line (`:237-245`); a quorum answer does not check that the decision log holds the adjudication id; multi-part answers keep only the first part's choice in the decision log.
- **L3-4 (minor)** `DecisionScopes` duplicates routing already in `ChatRouting` and `OpenDecisions`, three sources of truth. `IllegalStateException` / `IllegalArgumentException` are caught and become an "unreadable" refusal.
- Not shown by reading: whether the store schema spec lists the decision members closed (the new `revisits`), and whether a workspace status exists before enrolment.

### Conformance

Deviates: `@Nullable` returns (`DecisionScopes.java:309`, `OwnWordsInterpretation.java:254`), a five-component `Decision` constructor kept as a shim (`QuestionRecord.java:280-291`), literals in tests that are not contract literals, `DecisionAnswerEndpointTest` is 972 lines against the 400-line budget (named residue). Conforms: `@UtilityClass`, `@Builder` on four-component records, no Mockito, Traceability entries and ADRs present, no POM change.

## Metrics

Tokens `unknown`, plugin version `unknown`, executor `0.1.2304`, model `deepseek-v4.1-flash/high`, effort `high`.

## Routing

L2-2 and L3-1 become **PLAN-CL-37 deliverable 6** (decision engine, tasks 5 and 7 remain). PLAN-CL-37 stays held until its overlap with running work is settled (the surface grew by two files). Minors stay here.

## Reconciliation actions

Row stamped (`pr 1106`, this landing, `rb-cl-34-decision-setup-and-entry-scopes`), `shipped`, archived; inbox message archived; `epic.md` Open Defect entry written. CL-37's hold on CL-34 is released.
