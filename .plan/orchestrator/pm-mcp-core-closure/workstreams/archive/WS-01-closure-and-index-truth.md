# WS-01: Closure and Index Truth

epic: pm-mcp-core-closure

> Charter document for one workstream — a coherent slice of the epic with its own goal
> and surface. Lives at `workstreams/WS-01-closure-and-index-truth.md` and is tracked in the
> `workstreams[]` field of the epic header, `status.json`. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier contract.

## Charter

This workstream makes the work-package index of `pm-mcp-core` true and closes the residue of the earlier conformance epics that no package owns. It corrects rows and package files that name finished or obsolete work, records the work owed to other repositories in one durable register, renames the harness in the engine's messages, Javadoc and tests, completes the generated builder check and the classification of the hand-written doubles, and sweeps the generic catches and the closing minors. It is closed when the index states only what is open, no closing item of the old epics lacks a carrier, and every residue item has been fixed or dispositioned with a reason.

## Scope

- In scope: `doc/plans/README.adoc` and the package files whose state is wrong; a register of what is owed outside this repository; the `harness-names-in-code` package with the renderer's conformance carry of PLAN-V2-52 (`core-profile.adoc`, `02-placeholders.adoc`, the reserved `{{`); the three `GeneratedBuilderContractTest` copies, the three hand-written-doubles baselines and the ADR and `CLAUDE.md` statements that name them; the generic `catch` sites of production code; the closing minors of the icon store, the SVG sanitiser, the Git metadata digest, the job confinement composer and the worker eligibility test.
- Out of scope: the epic ledger records (WS-02); any behaviour change in a module beyond the three failure paths PLAN-CL-04 names; the packages other plans of this epic own.

## Plans

| Plan | Status | Notes |
|------|--------|-------|
| PLAN-CL-01-index-truth-and-package-closures | staged | Flip the two built packages to done, correct stale rows, close `decision-log-renames` with its test, and write the owed-outside register (`doc/plans/owed-outside.adoc`) |
| PLAN-CL-02-harness-names-in-code | staged | Say harness where the harness is meant in messages, Javadoc, the module document and test names; close the package; the renderer's trace and table conformance and the reserved `{{` (refused, no escape; G13) as the landing carry of PLAN-V2-52 (#851) |
| PLAN-CL-03-generated-builder-check-and-doubles | staged | The generated check carries the container and boolean assertions and enforces the equality branch; correct the stale figures and statements; classify the doubles baselines; the six side items of PLAN-V2-297 are closed as "keep as is" (operator, 2026-12-10) |
| PLAN-CL-04-conformance-sweep-and-closing-minors | staged | Narrow or record all twenty-two generic catches (no standing scan guard added); fix or close six minors with tests first (`~user` counts as unresolvable; D3(b) pins the link-entry behaviour, the watch stays open) |

## Sequencing and Surface Notes

- PLAN-CL-01 lands first: it edits `doc/plans/README.adoc` and the package files that PLAN-CL-02 and the plans of other workstreams touch (the `harness-names-in-code` row, `phase-sub-workflows`, `client-profile-measured-values`, `job-confinement-and-environment`). Later plans rebase on its rows.
- PLAN-CL-02 is comment, message and test-name work in the `runtime.worker` classes; run it when few other plans are in flight there (the worker-and-job-runtime plans, PLAN-CL-40), and rebase rather than hold.
- PLAN-CL-03 touches only the three test trees' generated-check and scan classes, their baselines, three ADRs, two documents and `CLAUDE.md`; it is disjoint from the others. The operator answered its open items on 2026-12-10 (four deliverables; the side items accepted in `closing-register.md`); the outline does not ask again.
- PLAN-CL-04 edits production classes that the worker-and-job-runtime plans also edit (`SubprocessJobRunner`, `StageRunner`, `StageWorkerJobs`, `JobSettlement`, `JobConfinementComposer`, `WorkerGradingHarness`); run it before them where the gate allows. It overlaps PLAN-CL-02 on no file.
- PLAN-CL-01, PLAN-CL-02 and PLAN-CL-04 share no code file; PLAN-CL-01 and PLAN-CL-02 share the README row of `harness-names-in-code` (each edits its own row only, R08).
- No plan of this workstream depends on another; the order above is a preference, not a gate.
