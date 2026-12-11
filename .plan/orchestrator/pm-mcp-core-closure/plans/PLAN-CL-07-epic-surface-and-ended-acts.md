# PLAN-CL-07: The epic's surface check and its acts on an ended epic

epic: pm-mcp-core-closure
workstream: WS-03-epic-engine
lane: runbook
package: epic-surface-and-ended-acts

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-CL-07-epic-surface-and-ended-acts.md` and is queued as one row file, `queue/PLAN-CL-07.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R01, R02, R05, R06, R07, R08, R10, R11, R15, R18, R19, R20. (R10: each behaviour is proved by a test that fails first; R15: the `pm-workflow` checklist, in particular a completeness test over an enum derived from the enum.)

Plan parameters:

- R06 developer documentation: `pm-workflow/doc/developer/workflow-epic.adoc` (exists; additive section) and the ADR directory `pm-workflow/doc/adr/workflow-epic/` (does not exist at `d9f4aa11`; the plan creates it).
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `junit-core` and `cui-testing` of the coding bundles; say in the first progress note which you read.

## Objective

An epic keeps the declared surfaces of its own unordered plans disjoint, and refuses every operator act once it has ended. This plan builds the engine half of both in `pm-workflow`'s `epic` package: the declared surface of a queue row with its `surface_undeclared` refusal, the staging-time check with its `surface_overlap` refusal and its shared-file count (which the admission of `PLAN-CL-08` reuses), and the guard that refuses the acts of Model Work § An Epic's Actions on an ended epic. Nothing of it exists at `d9f4aa11`: the `epic` package holds `EpicTokens` alone.

## Provenance

- pkg `epic-surface-and-ended-acts` T1 (the declared surface): deliverable 1.
- pkg `epic-surface-and-ended-acts` T2 (the staging check and its overlap): deliverable 2.
- pkg `epic-surface-and-ended-acts` T3 (an ended epic refuses its acts): deliverable 3.
- Watch PM-WATCH-DISP-16 and PM-WATCH-DISP-21 (the package's Done When): tested in deliverables 1 and 2; DISP-16 is deleted when its guard is covered, DISP-21 is rewritten to its remainder (the enumeration of dated snapshots is not built here), decided at the outline.
- regr-F: package opens "2 M after 291/27"; the edge to 27 is stale, the real edge is the queue row (`PLAN-CL-05`).
- The package's "Left out" (the toggle's refusal on an ended epic, admission at start against running plans): owned by `PLAN-CL-08`, which consumes deliverables 2 and 3.

## Deliverables

Three deliverables, one commit per concern, tests first (R10). Each re-reads its points at the head of `main` first and says in its progress note what it found.

1. **The declared surface of a row, with `surface_undeclared` (tests first).** `DeclaredSurface` in `de.planmarshall.workflow.epic` resolves a row's `declared_surface {paths, modules}` (Model Work § Staging-Time Surface Disjointness, item 1) against a `WorkspaceView` the caller hands in: the files git tracks at the epic's `HEAD`, the module directories of module discovery, and the ignored-path classification. A path is a file, a directory (prefix-matched) or a glob (expanded against the tracked files); an untracked path is admitted only inside a tracked directory (a file the plan will create). A surface that cannot be declared is refused `surface_undeclared` naming the offending entries: an empty surface, an entry under a git-ignored tree such as `.marshall/local/**`, an entry outside the workspace, an untracked path whose directory is not tracked, an entry that cannot be evaluated. The refusal is per row, never a population-wide indeterminate count, and an undeclarable surface is never read as empty or disjoint. Documentation inside this deliverable: the guide section and the ADR on the workspace view as a value (R06).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:javadoc
   - Persona: implementer
2. **The staging check and its overlap (`surface_overlap`).** `EpicStagingCheck` compares a candidate row's surface, under the epic lock the caller holds, with the surface of every other non-terminal row of the same epic (every live state of `PLAN-CL-05`'s partition) and answers the overlap: the tracked files both surfaces match plus the untracked entries they share (an untracked entry of one that the other names or matches by a directory or glob). An overlap is admitted only when the two rows are ordered through `prerequisites[]`, one depending transitively on the other; an unordered overlap is refused `surface_overlap` naming the overlapping plans and paths, and the row is not written. The same class exposes the shared-file count of two surfaces, the value `PLAN-CL-08` compares with `overlap_max_files`. The population is exactly the other non-terminal rows handed in; rows of other epics, plan-less queue entries and the epic's own archive are never members (PM-WATCH-DISP-16), and a refusal names its recovery (re-cut the plans or declare the ordering). Documentation inside this deliverable: guide section, ADR, `doc/Traceability.adoc` rows of PM-WF-15 for this half, the watch items.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:javadoc
   - Persona: implementer
3. **An ended epic refuses its acts.** `EpicAct` is the closed list of the acts of Model Work § An Epic's Actions (next plan, decompose again, automatic on/off, overlap and parallelization settings, review, archive, cancel; the action Chat is listed read-only), and `EpicActGuard` answers whether an epic offers an act: an epic that has ended refuses every one. An epic has ended when its header's lifecycle is `terminal` or its machine scope records a terminal reason (a released epic keeps its ledger header unchanged, so the header alone is not the test). The archive move sets lifecycle `terminal` with `archived_at` (`epic.schema.json:48`), so an archive committed but not yet landed already reads ended here; its remaining outcomes are `PLAN-CL-09`'s next-work outcomes, which the guard does not gate. The completeness test derives its expected set from the enum at run time (R15 (4)). This plan builds the guard and calls it nowhere; each engine caller adds the call with its own refusal test: _automatic on/off_ and the overlap and parallelization settings `PLAN-CL-08` deliverable 1, _next plan_ `PLAN-CL-08` deliverable 3, archive `PLAN-CL-09` deliverable 1, cancel `PLAN-CL-09` deliverable 3, decompose again `PLAN-CL-10` deliverable 4, review `PLAN-CL-11` deliverable 3; the guide section names the callers. Documentation inside this deliverable: guide section, ADR on what "ended" reads, Traceability rows of PM-WF-23 for this half, flip of the package row per Project Setup.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:javadoc, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:**
- Re-read first at the head of `main` (the drafting read `d9f4aa11`); drop what a merge since settled and name the commit.
- D1: an untracked path inside a tracked directory is admitted and one outside it is refused `surface_undeclared`; each refusal class has a test and a matched admitted control; a refusal names its entries. Each test fails at `d9f4aa11` (no class exists) and passes after (a failing run id).
- D2: two rows overlapping only in a tracked file, only in a shared untracked entry, and not at all; an unordered overlap refused with plans and paths; an overlap ordered directly and transitively admitted; a candidate checked against a population that holds another epic's row is a test of the population contract, not a silent success. Fails at `d9f4aa11`, passes after.
- D3: every act of the closed list refused on a terminal epic and on an epic ended `released`, offered on an active and on a decomposing epic; the completeness test fails when an act is added to the enum without a rule.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit), `verify -Pcoverage` and `verify` of `pm-workflow` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

- **Out of scope:** the toggle, the limit and the admission against running plans (`PLAN-CL-08`); the decomposition's own checks (`PLAN-CL-10`, which calls D2); the sibling-epic enumeration of both roots; any change to `EpicHeader`, the queue row or a schema file (`PLAN-CL-05` owns the row; a needed change there stops this plan and is reported).
- **Owed outside:** the assembly's `WorkspaceView` implementation (`git ls-files` at the epic's `HEAD`, the ignore check, module discovery) to `plan-marshall-mcp`; the git contract's tree listing is `PLAN-PV-01`'s and may serve it; the routes and refusal registrations of `surface_undeclared`, `surface_overlap` and the act refusal to `plan-marshall-mcp` (link grammar) and `pm-mcp-clients` (the error table).
- **Operator decisions still owed (R07):** none; the code of the refusal on an ended epic is verified at the outline (Claim Labels) and does not change the file set.
- **ADR rule:** the next free number in `pm-workflow/doc/adr/workflow-epic/` at outline time and again before finalize (R11); never assume one.
- No new hand-written double; EasyMock only. No dependency or plugin is added; no `pom.xml` edit. Format versions stay 1. Pre-1.0: no shim.
- Orchestrator (2026-12-11, grilling pass 4, B-1, ~70 %): `EpicActGuard` has one engine caller per act, each adding the call and its refusal test in its own plan (`PLAN-CL-08` deliverables 1 and 3, `PLAN-CL-09` deliverable 1 (archive, grilling pass 5, B-3) and deliverable 3 (cancel), `PLAN-CL-10` deliverable 4, `PLAN-CL-11` deliverable 3); deliverable 3 names them and wires none.
- Where the project analyses its pull requests with Sonar (`resolve` reports `sonar: configured`): an open Sonar finding is fixed in a pushed commit, or DISMISSED ONLY ON THE OPERATOR'S SELECTION through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`; a dismissal the run cannot transmit is a blocker. The merge gate reads the open-finding count at the head.

## Claim Labels

At HEAD `d9f4aa11` (origin/main; its one change since `820d9a5c` is the epic header record, #847). Labels: OBSERVED is VERIFIED by this drafting read.

- OBSERVED: the `epic` package of `pm-workflow` holds `EpicTokens` and `package-info.java` only; no surface, overlap or act-guard class exists — `pm-workflow/src/main/java/de/planmarshall/workflow/epic/`; `surface_undeclared` and `surface_overlap` occur in no Java file.
- OBSERVED: `queue-row.schema.json` carries `declared_surface {paths, modules}` (both arrays of non-empty strings, closed) and `prerequisites`; its `status` enum holds 16 values and keeps them: `PLAN-CL-05` cuts no status (it builds the statuses the specification and the schema name, the 2026-10-29 cut reported as unlocated) — `pm-core/src/main/resources/de/planmarshall/core/store/queue-row.schema.json:29`.
- OBSERVED: `EpicHeader.Lifecycle` has `decomposing`, `active`, `terminal`; `TerminalReason` has `completed` and `cancelled` only; the archive sets `lifecycle` `terminal` together with `terminal_reason` and `archived_at` (`EpicHeader.terminated`, `EpicHeader.java:130`; `epic.schema.json:48`) — `EpicHeader.java:204, 230`, `epic.schema.json` (`lifecycle`, `terminal_reason`, `archived_at`).
- OBSERVED: the released epic's `terminal_reason` is recorded in the machine store only, its ledger header unchanged — `epic.schema.json` description of `terminal_reason`; `doc/specification/filesystem-layout/03-project-store.adoc` § Epic Archive.
- OBSERVED: `pm-workflow` relies on `pm-core` alone among the product modules and cannot reach git (CLAUDE.md, Dependency Rules); the tracked-file set is therefore an input value.
- HYPOTHESIS: the act on an ended epic is refused `act_not_available` — confirm/refute at `doc/specification/state-catalogue/06-setup-epic-other.adoc` § Epic Workflow and Runtime Model § Error codes (verify-at-outline; the Runtime Model line 254 states that code for an act the state does not offer).
- HYPOTHESIS: the machine scope's terminal reason of an epic is readable through a type of `pm-core` — confirm/refute at `doc/specification/store-schemas/02-workflow-state-store.adoc` § `terminal_reason` and the workflow state store of `pm-core` (verify-at-outline); if no reader exists, the guard takes the ended fact as an input value.
- HYPOTHESIS: the shape `WorkspaceView` (tracked files, module directories, ignore classification as one value) is the smallest input that satisfies Model Work item 1 — settle at the outline against the specification; a different split of the input does not change the file set.
- Verify-first clause: `PLAN-CL-05` has landed `EpicQueueRow` and its status partition; read both before naming the live states of D2. A refutation loops back to re-scope.

## Expected Surface

Declared by file; new files marked.

- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/epic/DeclaredSurface.java` (new)
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/epic/WorkspaceView.java` (new)
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/epic/EpicStagingCheck.java` (new)
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/epic/EpicAct.java` (new)
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/epic/EpicActGuard.java` (new)
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/epic/DeclaredSurfaceTest.java` (new)
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/epic/EpicStagingCheckTest.java` (new)
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/epic/EpicActGuardTest.java` (new)
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/testing/generators/DeclaredSurfaceGenerator.java` (new)
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/testing/generators/WorkflowGenerators.java` [append]
- OBSERVED: `pm-workflow/doc/developer/workflow-epic.adoc`
- HYPOTHESIS: `pm-workflow/doc/adr/workflow-epic/NNN-the-surface-check-takes-the-workspace-as-a-value.adoc` (new; the number is the next free one at outline)
- OBSERVED: `doc/specification/model-work/08-epic-coordination.adoc`
- OBSERVED: `doc/implementation-watch/model-work.adoc`
- OBSERVED: `doc/plans/epic-surface-and-ended-acts.adoc`
- OBSERVED: `doc/plans/README.adoc` [append]
- OBSERVED: `doc/Traceability.adoc` [append]

Not surface (R19): `EpicHeader`, `queue-row.schema.json` and the queue types (`PLAN-CL-05`), `pm-provider-git` (`PLAN-PV-01`), the unit text `epic.pmwf`.

## Dependencies and Sequencing

- Depends on: PLAN-CL-05
- Waits outside this epic: none.
- Overlaps with: every plan of WS-03 edits `pm-workflow/doc/developer/workflow-epic.adoc`, `doc/specification/model-work/08-epic-coordination.adoc` and `doc/Traceability.adoc` (additive sections; the guide and the specification condense are rewrites). `PLAN-CL-10` and `PLAN-CL-11` also edit `doc/implementation-watch/model-work.adoc`. Run this plan first of the WS-03 plans: `PLAN-CL-08`, `PLAN-CL-10` and `PLAN-CL-11` call its classes.
- Adjacent to: `PLAN-CL-05` (the queue row, read only here) and the future `epic.pmwf` unit text in `plan-marshall-mcp`, which stays untouched.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-07-epic-surface-and-ended-acts.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
