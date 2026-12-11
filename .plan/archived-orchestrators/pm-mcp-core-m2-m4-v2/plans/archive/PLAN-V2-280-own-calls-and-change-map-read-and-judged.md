# PLAN-V2-280: The change map and the own calls are read and judged

epic: pm-mcp-core-m2-m4-v2
workstream: WS-08
origin: PLAN-V2-78 Deliverables 5 and 6, cut from it on 2026-12-08 (standing rules r9, at most five deliverables)

> Staged plan spec — one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off.
> Lives at `plans/PLAN-V2-280-own-calls-and-change-map-read-and-judged.md` and is queued as one row file, `queue/PLAN-V2-280.json`,
> in the epic ledger. The orchestrator EMITS the command below; it never launches the plan inline.
> This spec is SELF-SUFFICIENT together with the standing rules its First Instruction names:
> the emitted command is a one-line pointer and carries no brief, so every per-plan carry is
> authored here and the epic-wide rules are in `standing-rules.md`, read first.
> See `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and
> hand-off contract.


## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-m2-m4-v2/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`; from another repository: `/home/oliver/git/pm-mcp-core/.plan/orchestrator/pm-mcp-core-m2-m4-v2/standing-rules.md`). They bind this plan exactly as if they were written below, and a rule that is not named here does not apply. Say in your first progress note that you read them, with their revision (`r4`), and repeat the revision and the rule ids in your landing message.

Rules that apply to this plan: R01, R02, R03, R04, R05, R06, R07, R08, R09, R10, R11, R12, R13, R14, R15, R17, R18, R19, R20.

Plan parameters (the values the rules ask for):

- R06 — developer documentation: the developer file of each package it changes (`{module}/doc/developer/{package}.adoc`); ADR directory: `{module}/doc/adr/{package}/`; layout: workstream WS-03.
- R12 — log message holder: a record, if any, goes into `WorkflowLogMessages` or `CoreLogMessages`, at the next free identifier of its level, and into `doc/LogMessages.adoc`.

## Objective

Cut from PLAN-V2-78 on 2026-12-08 (standing rules r9, at most five deliverables): the two deliverables that read the change map and the own calls and judge them: the server-owned sections of the pull-request body, the landing record, the completion report and the resource of the plan, and the self-review that receives the map as review context and judges each own call against the intent record. Where: pm-workflow (the facts of the finalize step, the judgement at the self-review). It builds nothing of the map itself and nothing of the own-calls recorder.

## Deliverables

Two deliverables, one commit each, in this order.

1. *Where it and the own calls are read*: the server-owned sections `## Own Calls` (shortcuts first, each with its limit and ending condition) and `## Change Map` of the pull-request body, the landing record, and the completion report, and the resource of the plan; the calls themselves are recorded by `own-calls`. The `simplify` review receives the shortcuts as facts and proposes the removal of none whose `ends_when` has not occurred.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
2. *Judged at the self-review*: the facts of `review-requirement` carry the map and the calls, and the self-review judges each own call against the intent record, and the map is review context only: no coordinate result, no forced conflict and no refusal for a replaced or removed coordinate (doc-review fold of 2026-11-25; removed coordinates are items of the sanity step `dependencies`).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:** Deliverables 1 and 2: The self-review facts carry the change map as review context (new behaviour: fails at the sha of the re-ground of the next outline) and no submission is refused for a replaced coordinate. The pull-request section, the landing record, and the completion report list the own calls and the change map of a fixture plan, shortcuts first. **Sonar:** the SonarCloud search of the pull request (`pullRequest=<N>&resolved=false`) lists no open issue other than one dismissed with its reason, and its quality gate is green, before the pull request is reported ready.

## Standing Constraints

None beyond the standing rules named in the First Instruction above.

## Claim Labels

All points are those of PLAN-V2-78 before its cut (2026-12-08); the outline re-reads each at the head of `main`.

- OBSERVED: no `ChangeMap` or `change_map` type exists at the head and the facts of `review-requirement` carry neither the map nor the own calls (the re-ground of PLAN-V2-78 at `4e0ee0cfb`).
  - verdict: corroborated | checked_at: 1b9e4e91f8ea8264c4d152a247f99ca61340462a | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: n/a | evidence: No ChangeMap/change_map/ReviewRequirement in pm-*/src; phase-workflows/05-finalize-review-metrics-descriptor.adoc:259 states the review-requirement facts and its own calls, :325 the map as review context.
- OBSERVED: the server-owned sections `## Own Calls` and `## Change Map` are specified in `doc/specification/phase-workflows/05-finalize-review-metrics-descriptor.adoc` (`:313`).
  - verdict: corroborated | checked_at: 1b9e4e91f8ea8264c4d152a247f99ca61340462a | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: n/a | evidence: 05-finalize-review-metrics-descriptor.adoc:313 == Change Map; :350 ## Change Map, :358 ## Own Calls (server-owned sections table).
- HYPOTHESIS: the sections of Deliverable 1 read the result record that PLAN-V2-78 builds and the own calls that PLAN-V2-77 records; verify-first: both are parked, so the outline reads their specs and states what it assumes.
  - verdict: unverifiable | checked_at: 1b9e4e91f8ea8264c4d152a247f99ca61340462a | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: n/a | evidence: A hypothesis about the unbuilt result records of PLAN-V2-78 and PLAN-V2-77; the package rows own-calls (README.adoc:222-226) and change-map (:228-232) are both blocked.

## Expected Surface

Carried from PLAN-V2-78 (full repo-relative paths):

- OBSERVED: `doc/specification/phase-workflows/04-finalize-step-bands.adoc` — self-review and create-pr rows carry change map and own calls
- OBSERVED (understated, added by the cleanup re-ground of 2026-11-23 at `origin/main` `8c7eac6f`): `pm-core/src/main/resources/de/planmarshall/core/store/references.schema.json`, `pm-core/src/test/java/de/planmarshall/core/store/WorkflowStatusSchemaParityTest.java`, `pm-core/src/test/java/de/planmarshall/core/store/UnreadSchemaFilesTest.java`, `pm-workflow/doc/developer/workflow-finalize.adoc`, `pm-workflow/doc/developer/workflow-diagram.adoc`, `doc/LogMessages.adoc`, `doc/Traceability.adoc`, `doc/plans/README.adoc`.

## Dependencies and Sequencing

- Depends on: PLAN-V2-78, PLAN-V2-77
- PLAN-V2-78 builds the change map this plan reads and judges; PLAN-V2-77 (own-calls, parked) records the calls. Both are unbuilt, so this plan is blocked until both land.
- Not here: the map itself (PLAN-V2-78), the writer of the change-size capture (PLAN-V2-281), the module discovery, the build-file dependency parser and the Dependency Delta Check (Milestone 10, no work package).

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-m2-m4-v2/plans/PLAN-V2-280-own-calls-and-change-map-read-and-judged.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.

## Re-Ground Record of 2026-12-10 (cleanup, forty-first pass, at `1b9e4e91`, BINDING over any contradicting older text of this spec)

Read by a read-only leaf (R21) from the head of `origin/main`; each contradicted claim above is absorbed here (`rescoped: yes`); the claim bullets are not rewritten. Where a claim above and this record disagree, the record is what is true at the head. The executing plan re-reads each point at its outline.

- Claims 0 and 1 hold at the head (no ChangeMap or review-requirement code; `05-finalize-review-metrics-descriptor.adoc:259,313,350,358`). The spec stays blocked behind PLAN-V2-78 and PLAN-V2-77, both unbuilt and themselves blocked on unbuilt packages. Two deliverables stand, none built; premise ok.
