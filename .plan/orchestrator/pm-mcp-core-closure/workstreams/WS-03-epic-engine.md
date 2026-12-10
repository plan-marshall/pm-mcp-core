# WS-03: Epic engine

epic: pm-mcp-core-closure

> Charter document for one workstream — a coherent slice of the epic with its own goal
> and surface. Lives at `workstreams/WS-03-epic-engine.md` and is tracked in the
> `workstreams[]` field of the epic header, `status.json`. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier contract.

## Charter

This workstream owns the plain-Java engine of the epic coordination in `pm-workflow` (package `epic`) and the `pm-core` records it needs: the staging surface check and the guard that refuses acts on an ended epic, the epic's settings, launchability and next-work order, its archive, cancel and through, the decomposition with its draft, the review of the registers, the reactions to ended plans, and the release of a project. It closes when the pure engine classes of the epic exist, are tested at the head of `main`, and every route, unit text and role text they need is owed to `plan-marshall-mcp` or `pm-mcp-clients` in the landing messages.

## Scope

The slice is the engine half of the packages `epic-surface-and-ended-acts`, `epic-auto`, `epic-resource-and-release`, `epic-decomposition` and `epic-review`. Every fact the engine needs from git, the workspace, landings, the plan mailbox or a pull request is an input value, because `pm-workflow` depends on `pm-core` alone.

- In scope: `pm-workflow/.../epic/` (surface and staging check, act guard, settings, admission, next-work, plan follow, reconciliation, ended-plan reaction, row recovery, through, archive, cancel, decomposition checks and commit, recut evaluation, register semantics, review commit, epic release transition); the `pm-core` records `DecompositionDraft`, `ReviewDraft`, the intent's `source_claims`, `EpicSpec`, and the project release act with its gate state; their developer guides, ADRs, specification parts, watch items and Traceability rows.
- Out of scope: the queue row, the inbox and the registers' stores (WS-02, `PLAN-CL-05`, `PLAN-CL-06`); the plan engine and the plan end (WS-04, `PLAN-CL-15`, `PLAN-CL-16`); the operator's acts and holds on plans (`PLAN-CL-14`, `PLAN-CL-17`); the start paths and the start transaction (WS-10); the routes, unit text (`epic.pmwf`, `decomposition.pmwf`, `review.pmwf`), role and skill content and the assembly wiring (`plan-marshall-mcp`); the client contract and the client commands (`pm-mcp-clients`); the observation `ci.pr-observe` (`PLAN-PV-02`).

## Plans

| Plan | Status | Notes |
|------|--------|-------|
| PLAN-CL-07-epic-surface-and-ended-acts | staged | Declared surface, the staging check with its overlap count, and the guard that refuses acts on an ended epic |
| PLAN-CL-08-epic-next-work-and-toggle | staged | Settings, launchability, admission, `epic.next-work` order with on/off and next plan, the plan-follow of a row |
| PLAN-CL-09-epic-archive-cancel-and-through | staged | Through and archive check, the ledger archive move and its landed end, cancel with the choice for the plans |
| PLAN-CL-10-epic-decomposition | staged | Intent `source_claims`, the draft and the staged specification, the checks, agreement, recut evaluation, operator edits kept |
| PLAN-CL-11-epic-review | staged | Register semantics, the review draft and read-back guard, the one-write commit with promotion |
| PLAN-CL-12-epic-reactions | staged | Reconciliation of shipped and handed-back rows, reaction on an ended plan, row recovery after a crash |
| PLAN-CL-13-project-release | staged | The release act: short-landing wait, plan and epic ends `released`, entries, onboarding and report |
| PLAN-CL-84-epic-worktree-and-landing-job | staged | The shared epic worktree with its stranded-change guard, the one ledger resolver and path rule, the epic landing snapshot and composition, the outcome stamped from the observed state, the hold and the resync |

## Sequencing and Surface Notes

- Chain: `PLAN-CL-07` first (after `PLAN-CL-05`), then `PLAN-CL-08` (after `PLAN-CL-06` too); `PLAN-CL-09` and `PLAN-CL-12` follow `PLAN-CL-08`; `PLAN-CL-10` needs only `PLAN-CL-05` and `PLAN-CL-07` and can run beside `PLAN-CL-08`; `PLAN-CL-11` after `PLAN-CL-06` and `PLAN-CL-10`; `PLAN-CL-13` last, after `PLAN-CL-09` and `PLAN-CL-16`.
- Undeclared edges to settle before emit: `PLAN-CL-09 -> PLAN-CL-16` (cancel of the plans needs the plan end); `PLAN-CL-08 -> PLAN-CL-10` (launchability reads the claim-section parse state; `PLAN-CL-08` takes it as an input until then); the call sites of the plan-follow of `PLAN-CL-08` live in the act transactions of `PLAN-CL-14` and `PLAN-CL-16`.
- Shared surface: all seven plans edit `pm-workflow/doc/developer/workflow-epic.adoc`, append to `doc/Traceability.adoc` and `doc/plans/README.adoc`, and most edit `doc/specification/model-work/08-epic-coordination.adoc` and `doc/implementation-watch/model-work.adoc`; run no two in parallel against one file, or accept a rebase of additive sections. `EpicNextWork` is created by `PLAN-CL-08` and extended by `PLAN-CL-09` and `PLAN-CL-12`; `EpicHeaderStore` gains at most one read-modify-write method, by whichever of `PLAN-CL-08` and `PLAN-CL-10` runs first.
- `PLAN-CL-12` waits outside the epic for `PLAN-PV-02` (`ci.pr-observe`); the landing store (`landings.jsonl`, the landing envelope) and the shared epic worktree with its landing seam have no owner and are inputs.
- Open operator questions: the order of admission (the specification orders staged rows by `position`, the row schema has none), whether a start takes a model slot (PM-WATCH-DISP-59), where the completion review is recorded, the claim-section grammar, the trust mark of a register item, and the module split of the release.
