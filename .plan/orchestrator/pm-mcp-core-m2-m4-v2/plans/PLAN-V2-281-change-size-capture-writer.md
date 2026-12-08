# PLAN-V2-281: The writer of the change-size capture

epic: pm-mcp-core-m2-m4-v2
workstream: WS-08
origin: PLAN-V2-78 Deliverable 9, cut from it on 2026-12-08 (standing rules r9, at most five deliverables); the operator's answer 1 of the Open Defect "`head` in the change-size capture has no owner" (2026-11-17)

> Staged plan spec — one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off.
> Lives at `plans/PLAN-V2-281-change-size-capture-writer.md` and is queued as one row file, `queue/PLAN-V2-281.json`,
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

Cut from PLAN-V2-78 on 2026-12-08 (standing rules r9, at most five deliverables): the writer of the change-size capture, Deliverable 9 of that plan, added on 2026-11-17 by the operator's answer to the Open Defect that `head` in the change-size capture has no owner. It needs none of the prerequisites that keep PLAN-V2-78 parked and can therefore run first. Where: pm-workflow (the pure writer) and the seam that runs `git`, named at the outline.

## Deliverables

One deliverable.

1. *The writer of the change-size capture (ADDED 2026-11-17, operator answer 1 of the Open Defect "`head` in the change-size capture has no owner").* Store Schemas 13 § The Size of a Plan's Change (`#change-size`) says each capture of the realized footprint persists the size in `realized_state` from `git diff --numstat -M <base_ref>...HEAD`: `files_total`, `insertions_total`, `deletions_total` and `head`, the commit measured, and shows it only while `realized_state.state == measured` (an absent size is never `0`; a binary file counts as a file and adds no lines; git measures it, never a worker's report). The schema file carries the members (`pm-core` `references.schema.json`, `realized_state`: `head` is `null` unless `state == measured`), and no code in this repository, the assembly or the marketplace writes any of them. The plan adds the writer: the pure part in `pm-workflow` (parse of the `--numstat -M` output into the size, the `head` rule, the update of `realized_state` that leaves `realized_files`, `realized_renames`, `base_ref` and `captured_at` as the capture sets them, and an unmeasured state that carries no size), fed the git output by the caller because `pm-workflow` reads no git; the seam that runs the `git` job and hands the output over is named at the outline (the assembly's job runner, or a `GitOperations` read of the provider, which `pm-workflow` may not depend on). The clients' consumer event `PlanChangeCapturedEvent` (pm-mcp-clients #444) reads what this writes; the map of Deliverables 1 to 7 reads `realized_state` and is the only plan of the epic that does.

**Done when** (the package's own acceptance): the capture writer of Deliverable 9 turns the `--numstat -M` output of fixture diffs (added, deleted and renamed files, a binary file shown as `-	-`) into `files_total`, `insertions_total`, `deletions_total` and `head`, equal to the numbers `git` itself prints for the same fixture repository checked out in a scratch directory; `head` is `null`, and so are the three totals, for `unresolved` and `not_captured`, and `references.schema.json` accepts the result (`WorkflowStatusSchemaParityTest` or the parity test of the store the outline names); an absent size is never written as `0`. Beyond that: The guards of PM-WATCH-PHASE-114 pass: for fixture repositories whose base and head differ by an added module, a removed module edge, and a replaced coordinate (the map lists it, no result is asked for it), the map equals the crawl of each tree checked out in a scratch directory; a descriptor that fails to parse at `base_ref` yields `partial` with its diagnostic and never `modules_removed`; the status of the worktree is unchanged after the map is computed; the self-review facts carry the change map as review context (new behaviour: fails at the sha of the re-ground of the next outline) and no submission is refused for a replaced coordinate; a map of more than `20` boxes is rendered as the lists alone. The pull-request section, the landing record, and the completion report list the own calls and the change map of a fixture plan, shortcuts first. **Sonar:** the SonarCloud search of the pull request (`pullRequest=<N>&resolved=false`) lists no open issue other than one dismissed with its reason, and its quality gate is green, before the pull request is reported ready.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:** Deliverable 1: the capture writer turns the `--numstat -M` output of fixture diffs (added, deleted and renamed files, a binary file shown as `-	-`) into `files_total`, `insertions_total`, `deletions_total` and `head`, equal to the numbers `git` itself prints for the same fixture repository checked out in a scratch directory; `head` is `null`, and so are the three totals, for `unresolved` and `not_captured`, and `references.schema.json` accepts the result (`WorkflowStatusSchemaParityTest` or the parity test of the store the outline names); an absent size is never written as `0`. **Sonar:** the SonarCloud search of the pull request (`pullRequest=<N>&resolved=false`) lists no open issue other than one dismissed with its reason, and its quality gate is green, before the pull request is reported ready.

## Standing Constraints

None beyond the standing rules named in the First Instruction above.

## Claim Labels

Read at `origin/main` `63e5e80a` by the re-ground of PLAN-V2-78 of 2026-11-17 (the operator's word, answer 1 of the Open Defect "`head` in the change-size capture has no owner"); the outline re-reads each at the head.

- OBSERVED: no code writes `realized_state`'s size or `head`: `git grep` of `realized_state`, `files_total` and `insertions_total` finds only specifications, `references.schema.json`, `UnreadSchemaFilesTest` and ledger documents.
  - verdict: corroborated | checked_at: 15ff3718ab20c06c44cd11908a8dbef423b874fa | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: n/a | evidence: git grep realized_state|files_total|insertions_total: specifications, references.schema.json, UnreadSchemaFilesTest:182 only, no writer
- OBSERVED: the spec text is `doc/specification/store-schemas/13-leases-integrity-testing.adoc` (`[[change-size]]`): numbers from `git diff --numstat -M <base_ref>...HEAD`, `head` the commit measured, shown only while `measured`; `references.schema.json` forces `head` to `null` unless `state == measured`.
  - verdict: corroborated | checked_at: 15ff3718ab20c06c44cd11908a8dbef423b874fa | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: n/a | evidence: store-schemas/13:69 [[change-size]]; references.schema.json forces head null unless measured
- HYPOTHESIS: the writer belongs in `pm-workflow/.../finalize/` as a pure function over the git output, the git job run by the assembly's runner; confirm or refute at the outline against where the capture of `realized_files` itself lives (`store-schemas/13`, Capture Before Destruction).
  - verdict: unverifiable | checked_at: 15ff3718ab20c06c44cd11908a8dbef423b874fa | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: n/a | evidence: design hypothesis

## Expected Surface

Carried from PLAN-V2-78 (full repo-relative paths):

- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/finalize/ChangeSize.java` — the pure writer of Deliverable 9 (numstat parse, `realized_state` update); its test `pm-workflow/src/test/java/de/planmarshall/workflow/finalize/ChangeSizeTest.java`; the seam that runs the `git` job is named at the outline
- OBSERVED: `doc/specification/store-schemas/13-leases-integrity-testing.adoc` — § The Size of a Plan's Change (`#change-size`), read, edited only if the writer shows the text wrong
- OBSERVED (understated, added by the cleanup re-ground of 2026-11-23 at `origin/main` `8c7eac6f`; the three that belong to the writer): `pm-core/src/main/resources/de/planmarshall/core/store/references.schema.json`, `pm-core/src/test/java/de/planmarshall/core/store/WorkflowStatusSchemaParityTest.java`, `pm-core/src/test/java/de/planmarshall/core/store/UnreadSchemaFilesTest.java`, `pm-workflow/doc/developer/workflow-finalize.adoc`, `doc/LogMessages.adoc`, `doc/Traceability.adoc`.

## Dependencies and Sequencing

- Depends on: PLAN-V2-83
- No dependency on the parked prerequisites of PLAN-V2-78 (module discovery, own-calls): the plan reads a `git` output and writes `realized_state`, so it can run first. The change map of PLAN-V2-78 reads what it writes.
- Not here: the map (PLAN-V2-78), its readers (PLAN-V2-280).

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-m2-m4-v2/plans/PLAN-V2-281-change-size-capture-writer.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
