envelope_version=1
sender_type=plan
sender_id=rb-se-02-the-interpreter-is-separated
epic=pm-mcp-core-shared-engine
kind=landing
created=2026-12-30T14:31:14Z

```landing-facts
schema=landing-facts/1
plan_id=rb-se-02-the-interpreter-is-separated
epic=pm-mcp-core-shared-engine
pr=#1361
merge_state=merged
cleanup_owed=false
deliverables_total=4
deliverables_done=4
total_tokens=unknown
harness=claude
model=claude-fable-5-2
effort=not-named
plugin_version=0.1.2361
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
```

# Landing: PLAN-SE-02 The interpreter is separated from what pm does between two states

## Standing rules

Revision s6 (2026-12-22); R02 R05 R06 R07 R08 R10 R11 R13 R14 R15 R18 R19 R20. Executor 0.1.2350 against lane
0.1.2361 (last number only, distance 11, one above the allowed 10): reported to the operator, who answered "ignore, will
be regenerated in a parallel plan".

## Deliverables

Two pull requests: #1354 (part 1, merge commit `0bb583327`, 46 files) and #1361 (part 2, merge commit `25aecabc7`,
71 files). The plan was split because the turn-around of the imports changes import lines in 37 test files.

1. *The engine no longer reaches back into its callers* (#1361). `workflow.engine` names its own package,
   `workflow.ast` and the packages below it (`dsl`, `input`, `finalize`, `verify`); the cycles engine/plan and
   engine/verify are gone. Engine-owned ports `VersionComposition`, `VersionOutcome`, `VersionUnits`, `BoundUnit`,
   `PlanLane`, implemented by the plan; `CompositionEvent`, `InstancePosition`, `PlanQGateVerdict` moved into the
   engine. `EngineImportsTest` reads every qualified name of the module in the engine's sources; its baseline
   `engine-caller-imports.txt` is empty. Proof: green at the head (pm-workflow 9,263 tests); red with
   `import de.planmarshall.workflow.plan.InstanceComposition;` planted in `StatePassage.java`
   (`importsNoCallerBeyondTheBaseline` failed, the found set named the line), source restored.
2. *What happens between two states has one place* (#1354): `StatePassage`, calls `left` and `entered`, order in its
   Javadoc.
3. *The walk is a type of its own* (#1354): `StateWalk` (interface), `EngineWalk`, `CallBinding`, `SlotFills`,
   `PlanPause`. `WorkflowEngine` keeps every public method; 789 lines, `StatePassage` 650, `EngineWalk` 462.
4. *The order of an advance is pinned by golden files first* (#1354): `DefaultUnitsAdvanceGoldenTest` with 18 files,
   recorded at `59b3e04a9` on unchanged code and identical at every later commit and after #1361.

ADRs `workflow-engine/043` and `workflow-engine/044`; developer guides `workflow-engine.adoc`, `workflow-plan.adoc`,
`workflow-task.adoc`, `workflow-input.adoc`; `doc/Traceability.adoc`. Nothing is owed to another repository, so
`doc/plans/owed-outside.adoc` has no new entry.

## Hypotheses

- FALSE: "the 18 import lines can be turned around with tests unchanged". The static functions the engine calls
  (`InputValidator`, `PhaseExitCompleteness.landed`, `DeclarationBounds.check`, `WorkflowParser.parse`,
  `PlanQGateVerdict.evaluate`) have no instance to put an interface in front of, and moving a type changes the import
  lines of every test that names it. Corrected by the decisions below.
- CONFIRMED by reading: `input`, `finalize`, `dsl` never import the engine; after #1353 (PLAN-SE-04) `workflow.verify`
  names only `ast` and itself (`VerifyImportsTest`).

## Findings

- `sonar_open_issues`: 0 at both final heads, quality gate OK. #1354 had 11 findings on its first analysis (S1192 x5,
  S2637 x2, S9435, S1612 x3; the gate was red on `new_reliability_rating`), #1361 one (S6878); all fixed.
- Review: CodeRabbit left 5 inline findings on #1354 and 1 on #1361, all fixed or answered and resolved; its review
  bodies held no further finding (own count 0, the gate's figure 0). On #1354 it raised a blocker that was false
  (`CallBinding` in the walk list) and withdrew it. Sourcery reviewed neither pull request (size, then monthly quota);
  it is optional.
- The gate-2 review agents found no behaviour difference in either part.
- Unstable test outside the change: the merge queue dropped #1361 once on
  `pm-core` `BuildLogBoundsTest.boundsTheUnparsedEvidenceCopyOfALogAtTheCap` ("the excerpt keeps fifty lines",
  expected 50, was 48; generator seed -146769884484215078; run 52761748943). The second queue run passed. The test
  depends on generated data.

## Decisions taken without asking

- `workflow.verify` is treated as a package below the engine, like `dsl`, `input` and `finalize`; the operator's
  answer of 2026-12-30 (option A) had named a turn-around of the verifier's facade. Engine-owned interfaces for
  `WorkflowCatalog`, `WorkflowValidator` and `VerificationResult` were written and taken back after #1353 merged:
  `workflow.verify` would import the engine for them, which `VerifyImportsTest` refuses, and with the remediation enums
  PLAN-SE-04 moved to `verify` the cycle would have been back. The enums stay in `verify`.
- `PlanQGateVerdict` moved into the engine instead of a port, because `RevisionGuards` calls it statically.
- The split classes and their names; `StatePassage` derives call, return and unwinding from the change of the call
  stack between two of its calls.
- Commits no reviewer saw: #1354 `6a626cad3`, `c486e40ee` (the review fixes) and the merges of `main` `bf6650536`;
  #1361 `2827e1e82` (the fix of its one finding) and the merges `e6f90e355`, `8453d870b`, `4db4655dc`, `5f925da74`.
  CodeRabbit is `review_complete_after_handling`.
- Merges of `main` that went the short way of gate 6: `5f925da74` (#1363, documents only). `4db4655dc` (#1359) was
  pushed after a clean merge and passed a full local gate build beside the checks.
- The order of merges with #1352, #1353, #1359 and #1341 was agreed with their sessions by message.

## Questions asked

1. Executor skew 0.1.2350 / 0.1.2361: "ignore".
2. Deliverable 1 cannot be met with tests unchanged; three options: the operator chose the full turn-around
   (2026-12-29), knowing it changes public signatures the spec lists as out of scope.
3. After part 1: turn only `plan` and the verify facade and allow the lower packages (A), or move the static helpers
   too (B): the operator chose A (2026-12-30).

## Residue

- Test edits that are more than nothing: a class-name literal in `WorkflowEngineRecordsTest`
  (`WorkflowEngine$Run$Pending` to `StatePassage$Pending`), comment edits, and import lines in 37 test files for the
  three moved types. No assertion changed.
- Public signatures whose types changed: `WorkflowEngine.Ports` (`composition`, `units`),
  `WorkflowEngine.OperatorComposition` (`result`), `ReplanDeclarations.read`, `ReplanUnit.GatherInput` (`lane`),
  `InstanceComposition.unitsOf`; `InstancePosition.missingFrom` became public. The assembly names none of them.
- `CompositionEventTest` and `PlanQGateVerdictTest` stay in the test package `workflow.plan`.
- My first estimate of the turn-around ("30 to 40 files") was wrong; it was 71.
- Runbook: one gate build was spent because I merged `main` into the worktree while it ran; one commit swept the
  gate's rewrites in with a fix (`git commit -a` after a gate run), reviewed afterwards and harmless.
- The workflow runs of the merge commit `25aecabc7` on `main` were still running when this was written.
