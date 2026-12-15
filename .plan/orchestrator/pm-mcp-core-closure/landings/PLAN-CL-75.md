# PLAN-CL-75 landing — the chat engine

PR #930, merge commit `9e7d36fe2` (2026-12-14). Lane plan id: `rb-cl-75-chat-engine`. Harness `opencode`, model
`deepseek-v4.1-flash/high`.

Analysis: one read-only level-3 leaf over the merged code; the orchestrator re-read the claimed majors at the merge commit
(`ChatUnitContract.java:12-30,172-252` and `git grep` for its use in `src/main`; `package-info.java:12` and `pm-workflow/README.adoc:15`;
`ChatSubject.java:65-79`; `ChatRecordStore.java:65,88-96,174-194,215-226,258-272`) and the landing text (`Hypotheses`, line 54). Build,
coverage, Sonar and the "failing at base" log claims of the landing message were not re-run.

## Verdict

The subjects and their routing, the chat and turn identifiers, the chat record (codec, schema, parity, the one-open rule, one record per
plan or epic subject), the five chat primitives and the unit contract (called chat phase, designable unit refused) are implemented and
tested. The hosted-chat rule is not: it is reported as confirmed against the engine, and nothing was checked against it. 0 blockers,
5 majors, 20 minors. Deliverables 1 and 3 are met; deliverable 2 is partly met (the decision chat location, the unforced close);
deliverable 4 is partly met (the hosted-chat rule).

## Majors, placed in a staged plan (PLAN-CL-76, now 7 deliverables)

- F1: the landing says the hosted-instance rule "extends to chat without an engine change: confirmed by `ChatUnitContract.HostedChats`
  and its tests against the existing engine model". `ChatUnitContract` imports none of `WorkflowEngine`, `EntityAddress` or
  `InstanceHeaderReader` (`:12-30`), the spec's verify-first names; `HostedChats` (`:181-252`) is a new in-memory `LinkedHashMap` that
  no production class uses; ADR `workflow-chat/002:18` says the engine has no instance model for the chat unit yet; the ADR title and
  the guide speak of a lock the map does not have. `ChatUnitContractTest.hostedChatLeavesSubjectUntouched` (`:151-173`) asserts that a
  `SubjectPosition` handed in comes back equal, a tautology. Placed: **PLAN-CL-76 deliverable 6**.
- F2: `HostedChats` keys the rule by kind and id (`:249-251`): decision `D-0001` of two plans, or one register item id of two epics,
  collide and the second open is refused. Placed: **PLAN-CL-76 deliverable 6** (with F1).
- F4: `workflow.chat` `package-info` (`:12`) and `pm-workflow/README.adoc:15` say the package holds "the builders of the chat
  primitives"; no builders exist and the primitives are plain classes in `workflow.primitive`. Placed: **PLAN-CL-76 deliverable 6**.
- F3: a decision's chat location is wrong outside plan and epic. `ChatSubject.decisionScope` (`:65-79`) maps a `Decision`, `StartPlan`,
  `StartEpic` and `EndedPlan` to the workspace scope; `ChatRecord.ScopeType` and the schema offer plan, epic and workspace only;
  `ChatRecordStore` (`:90-94`) maps a workspace decision to `workspace/chat`. An entry decision `D-0001` and a workspace decision
  `D-0001` share one file; an entry's decision chat is not in `pending/<entry_id>/chat` as `state-catalogue.adoc:173` says; machine-scope
  decisions cannot be expressed; ADR `core-store/112` and the guide hide the gap; `directoryRows` (`ChatRecordStoreTest:309-340`) has
  no such row. PLAN-CL-78 reuses the mapping. Placed: **PLAN-CL-76 deliverable 7**.
- F5: `ChatRecordStore.UNFORCED_CLOSES` (`:65`) is filled when the directory fsync fails after a close (`:264-269`) and never cleared
  by `open` (`:174-194`): after a failed close and a re-open, a later close of the new chat returns the stale old record
  (`:222-225`) and leaves the new chat open. No test covers the branch. Placed: **PLAN-CL-76 deliverable 7** (with F3).

## Surface

All 43 changed paths are inside the Expected Surface or its declared modules. `doc/plans/chat.adoc` and `doc/plans/README.adoc` are in
the spec's surface and untouched by the merge.

## Minors (kept in this record only)

- F6: the landing reports none of the verify-first findings for D1(a), D3(a) and D4(a), and does not name the commit at which the spec
  was re-read at the head of `main` (plan-level Done-when).
- F7: "The `chat-reply` task-kind carrier did not exist: confirmed" is wrong: `RoleUse.classesOf` was the carrier, with a default of
  `read_only`; the diff made the class explicit in `DECLARED_CLASSES`, so `chatReplyKindIsReadOnly` fails at base by missing symbols,
  not by behaviour. The B-21 clause was followed.
- F8: `ChatRouting.java:64-65,96-98`: a `SERVER_RULE` or `QUORUM` decision with `subject == null` yields `no_planning_role` with the
  detail "raised by the setup workflow", wrong for that case and untested.
- F9: `ChatRoutingTest.qualification` (`:152-158`) answers with `anyObject()` and no verify; the strict mock in
  `ChatPrimitivesTest.routing` (`:208-217`) does pin role, digest and form.
- F10: `ChatUnitContract.java:128-156` `calledChatPhase` re-implements `CallGraphExpansion.phases()` (package-private in
  `workflow.verify`); the test exercises the copy, not the engine, which already carries the rule (`Phase.java:24`,
  `CallGraphExpansion.java:44`). "A called chat stands on the call stack" has no test.
- F11: `CALL_SITES` (`:52`) is checked only against an identical literal in the test (`:87-89`); `chatReplyKindIsReadOnly`
  (`:206-207`) asserts a constant equals its literal.
- F12: `ChatUnitContract.java:111` requires `UnitType.SUBWORKFLOW`; the engine's type table reserves it for designable called units and
  the sibling `decision` unit is `type system` (`workflow-dsl/02-units-jobs-decisions.adoc:244`). The spec does not state the chat
  unit's type and the landing reports no D4(a) finding on it; if the product `chat.pmwf` is `system`, contract and fixture mismatch.
- F13: the fixture `chat.pmwf` is only parsed, not run through `WorkflowValidator`, and its `do chat.*` outcomes are not tied to the
  registered primitives' outcome enums.
- F14: `ChatUnitContract.java:74-85` hard-codes the designable list, duplicating `PlanInstanceComposer.BOUND_SUB_UNITS`.
- F15: `ChatRoutePrimitive` echoes a caller-supplied `proposalOpen`; `ChatApplyPrimitive` trusts `proposalId` and `change`: "nothing
  changes without an accepted proposal" is delegated to the caller and untested, while the Javadoc and the guide could be read as
  enforcement.
- F16: `ChatEndPrimitive` and `Carried` throw `IllegalStateException` (via `store.close`) when no chat is open, so the spec flow
  `chat.open` `refused` leading to `chat.end` with no record is outside the declared closed outcome set.
- F17: `ChatPrimitivesTest.openProducesBothOutcomes` runs the refusal after the successful open in the same store, so "records nothing
  on refusal" is not testable there.
- F18: `ChatRecordStore.relativeDirectory` (`:88-89`) does not check that the id of a draft, register or ended subject equals the scope
  id; `LOCKS` is never pruned; `.lock` files stay in chat directories.
- F19: the new `generated-builder-refusal-exceptions.txt` entries (`ChatRecord`, `ChatSubject$Decision`) widen the baseline.
- F20: reopening a closed subject overwrites the record, so the ended chat's id has no record; the ADR does not discuss the consequence
  for the transcripts PLAN-CL-78 keys by chat id.
- F21: no test shows that `ChatReference` holds no pattern of its own or that a malformed turn id is refused through it; `ChatIdTest`
  omits a trailing-newline case.
- F22: `state-catalogue.adoc:100` (no `headless.resource_tools` means chat is disabled with that reason) has no home in `ChatRouting`
  and is not named as declined; check it against PLAN-CL-79.
- F23: `state-catalogue.adoc:183` says `chat.open` renders the chat's `context` from the store; the plan and the code render none,
  consistent with the plan, the doc gap unflagged.
- F24: the "failing at base" proofs are compile failures (missing symbols), weak reds.
- F25: `ChatPrimitivesTest` has no test for the `chat.route` `proposalOpen` source.
