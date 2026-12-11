# Restructure of pm-mcp-core-m2-m4-v2: analysis and proposed structure (2026-12-10)

Basis: HEAD `820d9a5c` (origin/main). Seven read-only re-grounding passes:
- A to E: every deliverable of the 43 staged and parked specs, checked against the code.
- F: the 24 open packages that no spec covers.
- G: the old epic's open defects, watches, owner register and standing rules (running).
Per-spec details are in `regr-A.md` … `regr-F.md` beside this file.

## 1. What is left

| | Plans | Deliverables |
|---|---:|---:|
| Running (stay in the old epic until they land: 03, 14, 23, 44, 52) | 5 | 22 |
| Staged | 16 | 59 |
| Parked | 27 | 177 |
| **Remaining (staged + parked)** | **43** | **236** |

`doc/plans/README.adoc` has 52 packages: 48 `open`, 4 `blocked`, 20 `done` (several rows lag the code).

## 2. What the re-grounding found

- **Hardly anything of the parked corpus is built.** No deliverable of WS-03 (epic and plan control), the chat family, operator reports, own calls or change map is DONE. Partial pieces exist (schemas, records, seams).
- **The specs are stale in shape, not in substance.**
  - Almost every parked spec still quotes a package "What" bullet list. The package files have since been rewritten into Tasks, Trace and Done When.
  - About 20 specs open with a pure "Implements …" deliverable that carries no work.
  - Many `Depends on:` lines name plans that shipped long ago (83, 06, 09, 17, 36, 96, 219, 220, …). Some name the wrong edge (26→292, 55→290), and some miss the real one (133/296 → start-from-clients, 75 → re-planning, 38 → ci-contract, 32/64 → epic-surface).
- **Size.** Seven specs are over the hard cap of 5 deliverables: 21 (7), 24 (9), 26 (9), 29 (11), 41 (10), 69 (13), 74 (10).
- **Duplicates across specs:**
  - The epic toggle: 27-D3 = 38-D3.
  - The next-work start: 27-D4 = 38-D4.
  - The recut: 32-D5 = 38-D7.
  - The epic cancel: 21-D7 = 27-D6.
  - The registers: 64-D2 = 07.
  - The chat transcript: 29-D9 = 24-D7.
  - The completion-report sections: 280-D1 vs 41-D8 vs 78-D4.
  - The ledger directory: 296-D3 = 296-D2.
- **Foreign work hidden in the specs.** Every `/api/v1/…` route, all `.pmwf` unit text (epic, chat, decomposition, review, recipe, source units) and the role and skill content belong to plan-marshall-mcp. The pm-api contracts already exist in pm-mcp-clients. The in-repo share of 24, 29, 54, 64, 69 and 75 is much smaller than their deliverable lists suggest.
- **Work nobody owns.** These seams block planned work:
  - The `decision-log.jsonl` writer (blocks 77-D4 and 295-D5).
  - The plan archive writer, `finalize.archive-plan` (blocks 21-D3, 27-D5/D7, 41-D8, 74-D7).
  - A pm-core port through which pm-runtime ends a plan or epic (27-D7).
  - The git contract operations `git.status --ignored`, merge-base and tree listing (block 37-D4, 51-D2, 55-D2, 78-D2).
  - The `domain-detect` task of domain-extensions-and-architecture.
  - The build-parsers tasks 2, 4 and 5.
  - The two code packages PLAN-V2-294 creates: task-envelope-execution and task-diff-record. They gate 77, 78 and 280.
- **24 open packages have no spec at all.** Closing them needs roughly 70 more deliverables. The main ones:
  - phase-sub-workflows, initial-lane-router, re-planning, remediation-units.
  - finalize-pipeline-and-merge (8 to 10 deliverables), security-audit, commit-boundary.
  - lesson-lifecycle, access-grants, transcribe.
  - chat-reply-stream, chat-context, chat-narrative.
  - Build Egress (job-confinement T10), and the supervisor half of question-continuation.
- **Index rows that are already done or blocked:**
  - Can flip to `done`: worker-activity, supervision-scenarios, and profile-verification-stages (once 299 lands).
  - Partly blocked outside the repo: client-profile-measured-values and job-confinement (the enforcement tail).
  - Fold into the decision-engine plans: decision-log-renames, which has one refusal test left.

## 3. Deliverable accounting (old → new)

Each of the 236 remaining deliverables was classed as CARRIED or DROPPED. CARRIED includes the merged duplicates and the documentation deliverables folded into the code deliverables they document (R06). DROPPED covers pure "Implements" statements, OBSOLETE items, FOREIGN-only items and negative notes.

| Group | Old | Carried | Dropped |
|---|---:|---:|---:|
| A: 21, 27, 32, 38, 64, 74 | 46 | 31 | 15 |
| B: 41, 77, 78, 280, 294, 295, 133, 296, 221 | 47 | 40 | 7 |
| C: 26, 54, 69, 292, 24, 299, 29, 70, 75 | 58 | 47 | 11 |
| D: 07, 291, 300, 60, 42, 73, 37, 51, 55, 290, 297 | 52 | 49 | 3 |
| E: 30, 35, 61, 79, 80, 72, 293, 298 | 33 | 32 | 1 |
| **Total** | **236** | **199 (84 %)** | **37** |

The dropped items, for example:
- 41-D10 navigation figures (deferred as L-40).
- 42 OpenMetrics (deferred as L-86).
- 24-D9 and 27-D2 (obsolete).
- 77-D5 to D7 (notes).
- 69-D11 and D12, 29-D6 and D7, 32-D3, D4 and D6, 64-D3, D5 and D6 (unit or role text, or negative notes).

The foreign halves move to an owed-outside register, not into plans.

New work added on top: about 70 deliverables for the uncovered packages, plus about 12 for the unowned seams.

## 4. Proposed new structure: epic `pm-mcp-core-closure`

**Goal:** close pm-mcp-core. Every package of `doc/plans/README.adoc` ends `done`, `dropped`, or `blocked` on a named outside dependency.

**Ids:** `PLAN-V3-NN`. The cap is 5 deliverables per plan. Every spec is rewritten against HEAD from the package file's Tasks, and old text is never copied forward.

| WS | Workstream | Main code area | Content (old specs → new) | Est. plans |
|---|---|---|---|---:|
| 01 | Closure and index truth | doc/plans, renames, test hygiene | index flips and dependency fixes, decision-log-renames residue, harness-names-in-code, 297 | 3 |
| 02 | Epic ledger records | core.store `Epic*` | 291, 07 (re-cut to 4) | 2 |
| 03 | Epic engine | workflow.epic | 27-D3…D7, 38, 32, 64, 21-D5, epic-surface-and-ended-acts, project release | 7 |
| 04 | Plan control and holds | workflow.engine/task, core.store status, runtime.start | 21-D2…D4 and D7, archive writer and abort port (new), 293, 221 | 6 |
| 05 | Operator surfaces | runtime.web/start, core.store journals | 41 (in 2), 26 (in 3), 292, 42, 73 (+ runtime-update, parked), 74 (in 3) | 12 |
| 06 | Decisions, roles, qualification | workflow.decision, core.role | decision-log writer (new), 295 (in 2), 300, 60, decision-quorum (in 2) | 7 |
| 07 | Planning phases, lanes, re-planning | workflow.plan/verify/unit | phase-sub-workflows (in 2), self-review shape, initial-lane-router (in 2), re-planning, remediation-units | 7 |
| 08 | Task path, own calls, change map | workflow.task/envelope/finalize | 294, task-envelope-execution, task-diff-record, 77, 78, 280 | 6 |
| 09 | Finalize and merge | workflow.finalize, findings | findings seam and security members, prune, commit-boundary, finalize-pipeline (in 4), security calibration | 8 |
| 10 | Architecture, domains, build chain | core.architecture/discovery/domain/build, runtime.job | 30, 35, 61, 79, 80, domain-detect, 37 (in 2), 55 (+290), 51, build-parsers T2/T4/T5 | 11 |
| 11 | Start, sources, units, lessons, grants | workflow.unit/screening, core.recipe, core.store entries | 24, 133, 296, 54 + 69 (in 3, + D13 alone), lesson-lifecycle (in 2), access-grants | 11 |
| 12 | Worker and job runtime | runtime.worker/launch/job/verify, core.profile | 299, 70, question-continuation, inline settings, Build Egress, transcribe | 5 |
| 13 | Providers and git contract | pm-providers/* | 298 (in 2), 72, git.status/merge-base/tree ops (new), github code scanning, granted provider reads | 6 |
| 14 | Chat | workflow chat, chat worker | 29 (in 2), 75, chat-reply-stream, chat-context, chat-narrative | 6 |

That is about 97 plans and about 280 deliverables. The runnable-now front (no open prerequisite) is wide:
- 291, 300, 299, 70, 61, 30, 293 and 294.
- 297, the index truth plan and harness-names.
- 74 sweeps, 41 store, 26 parity, 73 runtime control, 69-D13, 221-D1…D3.
- lesson-lifecycle I, the findings seam, the git contract ops, 298.

### Running plans and the old epic

- 03, 14, 23, 44 and 52 land in the old epic and are analyzed there. Their residue is staged in the new epic.
- Every staged and parked row of the old epic is transitioned `transferred` and archived once its successor spec is staged in the new epic.
- When the last running plan lands, the old epic is closed into `history.md` and archived.
- Live open defects and watches move into the new epic only when they are code work in this repo (triage G). Everything else stays in the old epic's history.

### Extraction for parallel work

| Candidate | Disjointness | Old deliverables it takes | Main epic keeps |
|---|---|---:|---:|
| **WS-13 Providers and git contract** as `pm-mcp-core-providers` | module-disjoint (pm-providers/*); gates finalize-merge and the baseline | 7 | 192 / 236 = **81 %** |
| WS-10 Architecture and build chain as well | mostly package-disjoint (core.architecture/discovery/build) | 39 more | 153 / 236 = 65 % (below the 3/4 floor) |
| WS-14 Chat | last in the chain; extracting it gains no parallelism | 12 | — |

**Recommendation:** one closure epic, plus the providers domain extracted as a parallel epic. WS-10 stays a separately cut workstream inside the main epic, so it can be transferred later if the floor allows.

## 5. Decisions owed by the operator

These came out of the re-grounding and are put to the operator one at a time, later:
- The Micrometer dependency for runtime-metrics (no CLAUDE.md line).
- The registry credential, which blocks runtime-update.
- The codec of the decision-calibration-record: "no codec of its own" or "its codec".
- The byte form of the declaration digest (60-D2).
- Whether the PLAN-V2-297 open items are taken.
- The owed-outside recipients that have no package in plan-marshall-mcp: routes, unit text, the pm-conformance D6/D7, and the resolver and verb registrations.

## 6. Operator decisions (2026-12-10)

- **Structure: three epics** ("Main + providers + architecture"). The operator chose this over the recommended two-epic split, accepting that the main epic keeps about 65 % of the old deliverables:
  - `pm-mcp-core-closure` (PLAN-CL-NN) has the WS-01…WS-12 of section 4 except providers and architecture, and keeps 153 carried deliverables.
  - `pm-mcp-core-providers` (PLAN-PV-NN) takes 298 and 72 (7 carried) plus new work.
  - `pm-mcp-core-architecture` (PLAN-AR-NN) takes 30, 35, 61, 79, 80, 37, 51, 55 and 290 (39 carried) plus new work.
  - All three together carry 199 of the 236 (84 %).
- **Parallelization scope:** closure 4, providers 2, architecture 2.
- **Plan profile:** `default` for all three.
- **The plan register** (`plan-register.md`) is the authoritative list of the successor plans and of the old deliverables each carries. Every spec's `## Provenance` section makes the mapping auditable.
