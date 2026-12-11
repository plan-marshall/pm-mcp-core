# WS-09: Finalize and Merge

epic: pm-mcp-core-closure

> Charter document for one workstream — a coherent slice of the epic with its own goal
> and surface. Lives at `workstreams/WS-09-finalize-and-merge.md` and is tracked in the
> `workstreams[]` field of the epic header, `status.json`. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier contract.

## Charter

This workstream builds the decisions of phase 6 that no code holds at `820d9a5c`: verdict currency and the typed step records of a firing, the composite wait, the merge path with its cross-plan mutex, the pre-merge review barrier with its waivers, the sanity check, the commit boundary's protected paths and the security audit's calibration. It also builds the findings seam they read, and settles the two prune and order rules of the composed finalize instance. It is closed when each of the packages `finalize-pipeline-and-merge`, `finalize-prune-and-land-files` (minus the roster entry owed to the assembly), `commit-boundary`, `security-audit-and-code-scanning` (minus the provider of `PLAN-PV-06`) and the remediation-units seam task has its decisions built as tested logic, with what the assembly and the provider plans owe named in its landing message.

## Scope

- In scope: the finding record's security members, its codec and ledger, located grounding and the disposition seam; the `no_production_delta` prune and the order rule over a composed instance; the protected-path families of `ProtectedPaths` and the footprint check's hold; the verdict-currency evaluator, the step records, the composite wait, the review-bot records and the landing message's facts; the merge mutex, the sync decision, the refusal routing, the gate entry and the stall-watched waits; the barrier predicates, the waiver lookup, the ADR number at landing and the base-red outcomes; the sanity-check engine and its five steps, and the surfacer selection; the security caps, the threat-model and history facts and the removed-guard finding.
- Out of scope: the unit text (`.pmwf`), the default roster, the daemon wiring and the operator's acts (`plan-marshall-mcp`, `pm-mcp-clients`); the CI and git contract operations and the `github-code-scanning` provider (the providers epic, `PLAN-PV-01` to `-06`); the build-neutral derivation, `domain-detect` and the baseline separation (the architecture epic, `PLAN-AR-07`, `-11`); the `Phase` enumeration entry `phase-sanity-check` and the extension-point registry (`PLAN-CL-40`, `-44`).

## Plans

| Plan | Status | Notes |
|------|--------|-------|
| PLAN-CL-51-findings-seam-and-security-members | staged | The finding's security members, its codec and ledger, located grounding and the disposition seam; re-enables the parity test |
| PLAN-CL-52-finalize-prune-and-step-order | staged | The `no_production_delta` prune of the mutation step and one order per kept step of a composed instance; the roster entry is owed outside |
| PLAN-CL-53-commit-boundary-protected-paths | staged | Every protected-path family in the matcher and the footprint check's hold, covering exactly the accepted diff; closes the unused-matcher carry |
| PLAN-CL-54-finalize-pipeline-records | staged | Verdict currency, typed step records, the composite wait, the review-bot records and the landing message; gate of the finalize plans |
| PLAN-CL-55-finalize-merge-path | staged | The merge mutex, the branch-sync probe and sync decision, the refusal routing, the gate entry and the stall-watched waits |
| PLAN-CL-56-finalize-pre-merge-barrier | staged | Both barrier predicates, waivable gates and lookup, the ADR number at landing and the base-red outcomes |
| PLAN-CL-57-finalize-sanity-check-phase | staged | The sanity-check engine, its steps, the team files and the surfacer selection by the realized footprint |
| PLAN-CL-58-security-calibration | staged | The security severity caps, the threat-model and history facts and the removed-guard finding |

## Sequencing and Surface Notes

- Independent first: PLAN-CL-51, PLAN-CL-52 and PLAN-CL-53 depend on nothing in the epic and share no code file with each other; run them first and in parallel where the gate allows.
- PLAN-CL-40 (WS-07) gates PLAN-CL-54 and PLAN-CL-57 (the `Phase` entry for the sanity check and the step-record schema work of the status). PLAN-CL-54 gates PLAN-CL-55, -56, -57 and -58: it holds the step records, the currency verdicts and the review-bot registry the others read. PLAN-CL-51 gates PLAN-CL-58 and WS-07's PLAN-CL-41 and -44; PLAN-CL-15 and PLAN-CL-18 and -19 gate PLAN-CL-58 and PLAN-CL-55.
- PLAN-CL-55 and PLAN-CL-56 can run in either order after PLAN-CL-54; PLAN-CL-56's evaluator is called under the lease of PLAN-CL-55's mutex, but each is tested over ports and does not wait for the other.
- Shared surface to rebase on: `doc/plans/finalize-pipeline-and-merge.adoc`, `workflow-finalize.adoc`, `finalize/package-info.java` and `FinalizePipelineValidator` (PLAN-CL-54 to -57); `status.schema.json`, `WorkflowStatus` and `WorkflowStatusCodec` (PLAN-CL-54 with PLAN-CL-40 and the status plans of WS-02/WS-03); `finding-record.schema.json`, `FindingPhase` and `FindingSchemaParityTest` (PLAN-CL-51 with PLAN-CL-40); `composition-rules.json` and `CompositionRules` (PLAN-CL-52 with PLAN-CL-40 and -43); `ProtectedPaths` and the footprint check (PLAN-CL-53 with the sanity check's team-file admission in PLAN-CL-57); `CoreGenerators` and `doc/plans/README.adoc` and `doc/Traceability.adoc` (every plan). Each plan edits only its own rows (R08); the later plan merges `main` first.
- Soft edges the register does not record, for the orchestrator to decide: PLAN-CL-57 on PLAN-CL-53 (admission of the server-written `.marshall/sanity/<check>.json`), PLAN-CL-55 and PLAN-CL-57 on PLAN-CL-32 (the decision-log records for the base retarget and `sanity.item`), PLAN-CL-56 on PLAN-CL-51 (the findings ledger; read through a port until it lands).
- Waits outside the epic: PLAN-PV-01 (merge-base, changed paths), PLAN-PV-02 to -04 (CI operations, refusal class, `ci.checks`), PLAN-AR-07 and -11, and the build-neutral derivation of `build-parsers-and-gate-honesty` (Task 1; no plan of the register builds it). Every such input is a port in the plan that reads it, and the adapter is reported as owed.
- Open gap: the git blame at the plan's base commit that PLAN-CL-58's removed-guard rule reads has no owner in any plan of the three epics.
- Plan size: PLAN-CL-54, -55, -56 and -57 each carry the five deliverables of the hard cap and each deliverable is large; if an outline finds one too large for one pull request, it reports that to the orchestrator rather than splitting itself (R22).
