# WS-03: Epic engine

epic: pm-mcp-core-closure

> Charter document for one workstream — a coherent slice of the epic with its own goal
> and surface. Lives at `workstreams/WS-03-epic-engine.md` and is tracked in the
> `workstreams[]` field of the epic header, `status.json`. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier contract.

## Charter

This workstream owns the plain-Java engine of the epic coordination in `pm-workflow` (package `epic`) and the `pm-core` records it needs: the staging surface check and the guard that refuses acts on an ended epic, the epic's settings, launchability and next-work order, its archive, cancel and through, the decomposition with its draft, the review of the registers, the reactions to ended plans, the release of a project, and the shared epic worktree with the epic landing job. It closes when the pure engine classes of the epic exist, are tested at the head of `main`, and every route, unit text and role text they need is owed to `plan-marshall-mcp` or `pm-mcp-clients` in the landing messages.

## Scope

The slice is the engine half of the packages `epic-surface-and-ended-acts`, `epic-auto`, `epic-resource-and-release`, `epic-decomposition` and `epic-review`. Every fact the engine needs from git, the workspace, landings, the plan mailbox or a pull request is an input value, because `pm-workflow` depends on `pm-core` alone.

- In scope: `pm-workflow/.../epic/` (surface and staging check, act guard, settings, admission, next-work, plan follow, reconciliation, ended-plan reaction, row recovery, through, archive, cancel, decomposition checks and commit, recut evaluation, register semantics, review commit, epic release transition, epic landing snapshot and composition); `pm-workflow/.../land/` (`LandingOutcome`, shared with `PLAN-CL-82`); the `pm-core` records `DecompositionDraft`, `ReviewDraft`, the intent's `source_claims`, `EpicSpec`, the project release act with its gate state, and the shared epic worktree with its ledger resolver and stranded-change guard (`PLAN-CL-84`); the release's sequencing classes in `pm-runtime` (`PLAN-CL-13`); their developer guides, ADRs, specification parts, watch items and Traceability rows.
- Out of scope: the queue row, the inbox and the registers' stores, the landing store and envelope, the epic linkage and the resume anchor (WS-02, `PLAN-CL-05`, `PLAN-CL-06`, `PLAN-CL-81`); the plan engine and the plan end (WS-04, `PLAN-CL-15`, `PLAN-CL-16`); the operator's acts and holds on plans (`PLAN-CL-14`, `PLAN-CL-17`); the start paths and the start transaction (WS-10); the routes, unit text (`epic.pmwf`, `decomposition.pmwf`, `review.pmwf`), role and skill content and the assembly wiring (`plan-marshall-mcp`); the client contract and the client commands (`pm-mcp-clients`); the observation `ci.pr-observe` (`PLAN-PV-02`).

## Plans

| Plan | Status | Notes |
|------|--------|-------|
| PLAN-CL-07-epic-surface-and-ended-acts | staged | Declared surface, the staging check with its overlap count, and the guard that refuses acts on an ended epic; depends on PLAN-CL-05 |
| PLAN-CL-08-epic-next-work-and-toggle | staged | Settings, launchability, admission in stored `position` order, `epic.next-work` order with on/off and next plan (a start takes no model slot; a full scope starts the next row once on the operator's confirmation), the plan-follow of a row wired into the acts of PLAN-CL-14 and PLAN-CL-16 (D4); depends on PLAN-CL-05, -06, -07, -14, -16 |
| PLAN-CL-09-epic-archive-cancel-and-through | staged | Through and archive check, the ledger archive move and its landed end, cancel with the choice for the plans, the completion review as a member of the epic header; depends on PLAN-CL-08, -15, -16; PLAN-CL-84's `LandingOutcome` and PLAN-CL-81's linkage through ports (G4) |
| PLAN-CL-10-epic-decomposition | staged | Intent `source_claims`, the draft and the staged specification (claim-section grammar of the orchestrator's parser; `section_too_large` above six deliverables), the checks, agreement, recut evaluation writing `position`, operator edits kept; depends on PLAN-CL-05, -07 |
| PLAN-CL-11-epic-review | staged | Register semantics (trust mark derived from `origin`), the review draft and read-back guard, the one-write commit with promotion; depends on PLAN-CL-06, -10 |
| PLAN-CL-12-epic-reactions | staged | Reconciliation of shipped and handed-back rows, reaction on an ended plan, the follow-up row of a re-plan, row recovery after a crash; depends on PLAN-CL-08, -10, -43, -81; waits outside on PLAN-PV-02 |
| PLAN-CL-13-project-release | staged | The release act: short-landing wait, plan and epic ends `released`, entries, onboarding and report; record and gate in `pm-core`, sequencing in `pm-runtime`, epic transition a port; depends on PLAN-CL-09, -15, -16, -82 (hard edge, G4) |
| PLAN-CL-84-epic-worktree-and-landing-job | staged | The shared epic worktree with its stranded-change guard, the one ledger resolver and path rule, the epic landing snapshot and composition, the outcome stamped from the observed state, the hold and the resync; depends on PLAN-CL-05; PLAN-CL-55's merge dispatch through a port (G4); waits outside on PLAN-PV-01, PLAN-PV-09 and PLAN-PV-02 to -04 for the real operations |

## Sequencing and Surface Notes

- Chain: `PLAN-CL-84` and `PLAN-CL-07` first (after `PLAN-CL-05`), then `PLAN-CL-08` (after `PLAN-CL-06`, `PLAN-CL-14` and `PLAN-CL-16` too); `PLAN-CL-09` follows `PLAN-CL-08`, `PLAN-CL-15` and `PLAN-CL-16`; `PLAN-CL-10` needs only `PLAN-CL-05` and `PLAN-CL-07` and can run beside `PLAN-CL-08`; `PLAN-CL-11` after `PLAN-CL-06` and `PLAN-CL-10`; `PLAN-CL-12` after `PLAN-CL-08`, `PLAN-CL-10`, `PLAN-CL-43` (WS-07) and `PLAN-CL-81` (WS-02); `PLAN-CL-13` last, after `PLAN-CL-09`, `PLAN-CL-15`, `PLAN-CL-16` and `PLAN-CL-82` (WS-10).
- Edges are declared in the specs (edge policy G4: a plan that only calls another plan's seam declares a port and tests it with EasyMock; hard edges stay where the real behaviour is needed). `PLAN-CL-08` takes the claim-section parse state of `PLAN-CL-10` as an input value, with no edge; `PLAN-CL-09` reads PLAN-CL-84's `LandingOutcome` and PLAN-CL-81's linkage through ports; `PLAN-CL-84` consumes PLAN-CL-55's merge dispatch through a port.
- Shared surface: all eight plans edit `pm-workflow/doc/developer/workflow-epic.adoc`, append to `doc/Traceability.adoc` and `doc/plans/README.adoc`, and most edit `doc/specification/model-work/08-epic-coordination.adoc` and `doc/implementation-watch/model-work.adoc`; run no two in parallel against one file, or accept a rebase of additive sections. `EpicNextWork` is created by `PLAN-CL-08` and extended by `PLAN-CL-09` and `PLAN-CL-12`; the one read-modify-write method of `EpicHeaderStore` (`update`) is `PLAN-CL-05` D4's, and neither `PLAN-CL-08` nor `PLAN-CL-10` adds one. `PLAN-CL-84` creates the package `workflow.land` (`LandingOutcome`), shared with `PLAN-CL-82`; the `epic-ledger-records` row flip is the later of `PLAN-CL-81` and `PLAN-CL-84`.
- `PLAN-CL-12` waits outside the epic for `PLAN-PV-02` (`ci.pr-observe`). The landing store and envelope are `PLAN-CL-81`'s (WS-02); the shared epic worktree and the landing seam are `PLAN-CL-84`'s.
- Settled questions (no operator question open): admission by a stored `position` (CL-05 adds it, CL-08 admits by it, CL-10 writes it); a start takes no model slot and a full scope admits the next row once on confirmation (CL-08 corrects PM-WF-15 and `model-work/08`, DISP-59 deleted); the completion review is a member of the epic header (CL-09); the claim-section grammar is the orchestrator's parser's (CL-10); the trust mark derives from `origin` (CL-11); the release splits record and gate in `pm-core`, sequencing in `pm-runtime` (CL-13). Until PLAN-CL-86 lands, PLAN-CL-08 reads its defaults from their owners.
