# pm-mcp-core closure

epic: pm-mcp-core-closure

> This file is hand-written narrative only. START HERE and the Ordered Queue are generated into `queue-view.md` and nothing generated is pasted here. The ledger files (`status.json`, `queue/*.json`, `resume_anchor.md`) are the machine authority.

## Vision

Close the repository pm-mcp-core. The epic is done when all three of these hold:
- Every package of `doc/plans/README.adoc` is `done` or `dropped`, or is `blocked` on a named dependency outside this repository.
- Every piece of work owed to another repository is placed in the owed-outside register (PLAN-CL-01, standing rule R24).
- Every landing minor is dispositioned in `closing-register.md` (R22 point 7).

The epic succeeds `pm-mcp-core-m2-m4-v2`:
- That epic's staged and parked plans were re-grounded at `820d9a5c` on 2026-12-10, re-cut and transferred here and into two sibling epics. The analysis and the old → new register are in `restructure/`.
- Its five running plans (PLAN-V2-03, 14, 23, 44 and 52) finish and are analyzed there. Their residue is staged here.

Two sibling epics run in parallel and close their own parts of the index:
- `pm-mcp-core-providers` covers the CI contract operations, the Forgejo provider, the git contract operations, code scanning and the granted provider reads.
- `pm-mcp-core-architecture` covers the architecture graph and queries, the build map, the documentation verbs, domain-detect and the gate-honesty and build chain.

Prerequisites across the epics are named under `- Waits outside this epic:` and checked by hand at every emit (R23).

## Queue annotations

- **Lane and land.**
  - Every emit uses the runbook lane (`/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-NN-<slug>.md`), and a started plan keeps its lane.
  - The ledger is landed before an emit, because the lane reads the spec from the main checkout.
  - `parallelization_scope` is 4.
- **Waits on the predecessor's running plans** (R23):
  - PLAN-CL-05 waits on PLAN-V2-03 (epic header and queue).
  - PLAN-CL-25 waits on PLAN-V2-44 (positioned layout).
  - PLAN-CL-71 waits on PLAN-V2-52 (client profile renderer).
  - PLAN-CL-32 waits on PLAN-V2-23 (decision engine).
  - PLAN-CL-49 waits on PLAN-V2-14 (module discovery).
- **Parked, blocked outside:**
  - PLAN-CL-66 (project-level placing of a unit) waits on `git.land-unit` in plan-marshall-mcp.
- **Waits on the sibling epics** (the main ones):
  - CL-12 waits on PV `ci.pr-observe`.
  - CL-44 waits on the AR build map, domain-detect and module graph.
  - CL-49 waits on the PV tree listing.
  - CL-55 waits on the PV CI merge operations.
  - CL-56 waits on the AR baseline separation and PV `ci.checks`.
  - CL-57 waits on AR domain-detect.

## Decisions

- 2026-12-11: PLAN-CL-28 (runtime update: check, fetch, switch, rollback) leaves this epic. The operator left the registry-credential question open until the runtime's first usage and moved the work into the project's milestone planning as a separate open issue. The row is transferred and archived; the package `runtime-control` keeps tasks 6 and 7 as its remainder; the documentation change is owed (see `closing-register.md`).

- 2026-12-10 — **Epic created.** The operator asked: "analyze all remaining plans, create a new epic, create a new plan-structure, so we can close this repo. As an alternative, consider extracting certain partial domains, so we can continue in parallel … there must be a new epic with at least 3/4 of the remaining deliverables."
  - **Re-grounding.** Seven read-only passes re-grounded the 43 staged and parked specs (236 deliverables), the 24 open packages without a spec, and the old open defects, watches and standing rules (`restructure/`).
  - **Accounting.** 199 deliverables (84 %) carry over, merged and re-cut. 37 are dropped as statements, obsolete, foreign-only or negative notes. About 80 new deliverables cover the unplanned packages and the unowned seams.
  - **Operator answers.** Structure: "Main + providers + architecture". The operator chose it over the recommended main + providers, knowingly taking the main epic to about 65 % of the old deliverables; all three epics together hold 84 %. Scope: closure 4, providers 2, architecture 2. Profile: `default` for all three.
  - **Standing rules s1** are derived from r9 of the predecessor: R01, R05, R16 and R22 amended, R09 and R17 retired, R23 and R24 added.

## Open Defects

- None owned here yet. The carried code defects of the predecessor sit in plans:
  - PLAN-CL-04: the generic-catch sweep and the closing minors.
  - PLAN-CL-70: the job-root link and the hollow hold of the 287 landing.
  - PLAN-CL-73: the job record's egress and the WorkerEgressProxy caller.
  - PLAN-CL-53: ProtectedPaths has no caller.
  - PLAN-CL-35: the qualification digest does not bind the harness profile.
  [keep: open_item — a pointer list: each carried defect sits in the plan named on its line]

## Watches

- **Acceptance of unenforced egress** (the `accept_unenforced_egress` consent, its admission check and the runtime-status line) waits on pm-mcp-clients `exec-hardening`. Re-check when that package lands; it then becomes a deliverable of a staged plan.
- **The recovery manifest of `DecoyPlacement` sits in `java.io.tmpdir`** (`DecoyPlacement.java:254`). The operator deferred it on 2026-12-10: "Keep /tmp and record it as owed". Re-check at the PLAN-CL-70 landing.
- **Operator decisions owed before the plans that need them are emitted:**
  - The Micrometer dependency: none owed here. PLAN-CL-26 builds a seam that names no Micrometer type; the adapter is the server's (E30, 2026-11-30). Reconciled 2026-12-11.
  - "Its codec" vs "no codec of its own" for the decision-calibration record, and the byte form of the declaration digest (PLAN-CL-36).
  - The open items of the old PLAN-V2-297 (PLAN-CL-03).
  [keep: open_item — operator decisions owed; each is asked when its plan is outlined]

- **Carried from the predecessor at its closing preparation (2026-12-11)**; the copies are `restructure/predecessor-open-defects-and-watches.md` and `restructure/predecessor-owner-register.md`:
  - ADR 011 ignores `java:S4449` (R35). Re-check when a plan touches the Sonar exclusions.
  - A run on a harness other than Claude Code needs the extended verification (R37, old Wa19).
  - `/tmp` inode exhaustion (old Wa6); the assumption of Claude Code (old Wa18) (R65).
  - The recurring `unknown` landing keys `total_tokens` and `plugin_version` of the runbook lane (R09). All five last landings had them (PLAN-V2-03, -14, -23, -44, -52). This is a plan-marshall defect, so its lesson goes to plan-marshall's lessons-routing inbox.
  - The compiled-defaults table decision (R13). Operator-owned; asked when the plan that compiles the defaults is outlined.
  - The symlink lead of the PLAN-V2-260 landing: does a sandbox follow a link entry? Keep watching until there is evidence.
  [keep: open_item — the predecessor's watches, owned here from 2026-12-11]
- **Operator questions from the PLAN-V2-52 landing** (2026-12-11):
  - How does a template quote a literal `{{`?
  - Which placeholder form does `tools.idioms` take?
  - Which plan owns PM-WATCH-CLIENT-1 and -2 (reading rules that no renderer test covers)?
  [keep: open_item — operator questions, asked one at a time]
