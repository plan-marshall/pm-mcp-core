# WS-04: The kit's selection engine

epic: pm-mcp-core-kit

> Charter document for one workstream — a coherent slice of the epic with its own goal
> and surface. Lives at `workstreams/WS-04-kit-selection-engine.md` and is tracked in the
> `workstreams[]` field of the epic header, `status.json`. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier contract.

## Charter

The part of the kit that decides which items a project or a task sees, as pure functions over plain values in `pm-core`:
the label vocabulary and the match rule (`kits/03-labels-and-match.adoc`), the technology detection and its evidence on the
module record, the levels (the default whitelist of a project without `kit`, the checkout adoption, the epic's selection)
and the selection per task. It is the second `decompose` of the epic: the lines of Milestone 13 that no item of the
originating message owned (`roadmap.adoc:904`, `:906`, `:907`), plus PLAN-KIT-05's cut deliverable 3. The workstream is done
when a task's kit is a tested function of the vocabulary, the detections, the whitelist and the task's labels.

## Scope

- In scope: the plain-name id correction of the specification (operator decision 2026-12-21); `core.kit` (vocabulary,
  match rule, `provides` check, default whitelist, level operations, task kit, bound and explain data); technology detection
  and its evidence in `core.discovery` and the module record.
- Out of scope: the registry stores and the intake (WS-05); the task record's `tools[]` and the plan kit in the plan
  instance (WS-06); the `pm-operator kit` acts, the forms, the onboarding write (owed outside, `plan-marshall-mcp` and
  `pm-mcp-clients`); the real labels of the shipped descriptors (assembly content).

## Plans

| Plan | Status | Notes |
|------|--------|-------|
| PLAN-KIT-06-kit-labels-and-match-engine | staged | spec correction, vocabulary, match rule, `provides` check; every other plan here builds on it |
| PLAN-KIT-08-kit-technology-detection-evidence | staged | the typed source of detected ecosystems and technologies |
| PLAN-KIT-12-kit-levels-engine | staged | default whitelist (KIT-05 deliverable 3), levels, adoption, epic selection |
| PLAN-KIT-13-kit-task-selection-engine | staged | deliverable labels, task kit, bound, `kit explain --task` data |

## Sequencing and Surface Notes

- KIT-06 first (it corrects the spec the others read). KIT-08 and KIT-12/13 depend on it; KIT-12 also waits for KIT-10 (the
  `ProjectKit` leftovers) and KIT-08 (the detections).
- KIT-08 touches `core.discovery`, which the architecture epic's `PLAN-AR-*` plans also touch: align the record's shape with
  them at its verify-first.
