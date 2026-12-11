# PLAN-V2-77: A writer states its own calls

epic: pm-mcp-core-m2-m4-v2
workstream: WS-03
origin: PLAN-100 of the epic pm-mcp-core-m2-m4

> Staged plan spec — one shippable unit of work, ready for `/plan-marshall` hand-off.
> Lives at `plans/PLAN-V2-77-own-calls.md` and is queued as one row file, `queue/PLAN-V2-77.json`,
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

Implement the work package `own-calls` of `doc/plans/own-calls.adoc`: own calls of a writer: the choices a task settled that the plan left open, submitted with the task, checked by the server, and recorded as decisions. The package file is written by PLAN-96 (which must have landed before this plan is emitted) from the text this spec carries; the specification it builds against is merged and no work package built it before (found by the analysis of PLAN-93, PLAN-2026-10-22). Serves: Milestone 9 (roadmap item _Implement the own calls of a writer_; `PM-WF-11`, `PM-WF-19`, `PM-TEST-6`). Where: pm-workflow (the parameter of `submit:TASK-NNN`, its checks, and the records); pm-core (the named parameter schema `own-call`, the decision record at the point `execute.own-call`).

## Deliverables

The bullets of the package file `doc/plans/own-calls.adoc` § What, in its words (authored by the orchestrator on 2026-10-22; the file itself is PLAN-96's).

1. *Implements* Phase Workflows § Own Calls of a Writer, the schema `own-call` of Hypermedia Format § Named Parameter Schemas, the decision point `execute.own-call` of Model Work § Decision Points, and the `submit:TASK-NNN` parameter of State Catalogue § Entity Units (watch PM-WATCH-PHASE-113).
2. *The submission*: `submit:TASK-NNN` carries the required parameter `own_calls:list<schema[own-call]>`, at most `10` items; an empty list states that the task settled nothing the plan left open. Each item carries `call` (`10..500` characters), `options` (one to four alternatives, each `1..200` characters; one alternative is the choice not to do it), `reason` (`10..500` characters, naming the evidence), `touches` (identifiers of the intent record and the outline: `AC-<n>`, `CN-<n>`, `NG-<n>`, `DC-<n>`, a deliverable number; may be empty), and `kind`: `design`, or `shortcut` with `site` (a path of the task's changed paths, with a line), `limit`, and `ends_when`.
3. *The server checks*, each violation refused with `invalid_link_args` and `rejected.detail` naming the item: every identifier of `touches` exists in the plan's current intent record or outline; a `shortcut`'s `site` is a path of the task's Task Diff Record; and a call may not choose against a decision of the intent record whose decider is `operator` or `quorum` (such a choice is a task question, `ask:TASK-NNN`).
4. *The records*: in the transaction that accepts the submit, each item becomes a decision record at the decision point `execute.own-call` with the decider `role`, its `options`, its `choice` (the `call`), and its `rationale` (the `reason`). A task that ends without its submit records no own call; a re-offer submits its own.
5. *Reading is the change map's*: the pull-request body, the landing record, the completion report, and the self-review read the calls; that is the roadmap item of `change-map` (Milestone 10), which also needs the module discovery. This package records the calls and nothing reads them yet.
6. *Left to the content repository*: the guidance in the skill of the `implement` role (what an own call is and is not) and the writer scenarios for own calls and shortcuts are model-facing content and evaluation of `plan-marshall-mcp`.
7. *Left out*: the reading of the calls at the pull request, the landing record, the completion report, and the self-review (`change-map`); the guidance of the `implement` role skill and the writer scenarios (`plan-marshall-mcp`); the rendering in both clients.

**Done when** (the package's own acceptance): The guards of PM-WATCH-PHASE-113 pass: a submit without `own_calls` is refused; one with a `touches` identifier the records do not hold is refused; one with a call against a `DC` item of decider `operator` is refused and the detail names the item; one with a `shortcut` whose `site` is outside the Task Diff Record is refused; an empty list is accepted. A decision record exists per call at `execute.own-call` with the decider `role`, its options, its choice, and its rationale, written in the transaction that accepts the submit; a task that ends without its submit records none, and a re-offer submits its own. **Sonar:** the SonarCloud search of the pull request (`pullRequest=<N>&resolved=false`) lists no open issue other than one dismissed with its reason, and its quality gate is green, before the pull request is reported ready.

**Trace starting set** (the requirements, use cases and roadmap live in `../plan-marshall-documentation`; the specifications and watch documents of the engine in this repository, `doc/specification/` and `doc/implementation-watch/`):

- Requirements: PM-WF-11; PM-WF-19; PM-TEST-6
- Specification: the sections the first bullet of _What_ names; Workflow DSL § Shortcut Marker
- Watch: Phase Workflows

## Standing Constraints

None beyond the standing rules named in the First Instruction above.

## Claim Labels

- OBSERVED: no work package builds this: none of the package files under `doc/plans/` names `own_calls`, `Own Calls`, `own-call`, and the index has no row for `own-calls` — `grep` of `doc/plans/` and `ls doc/plans/own-calls.adoc` at `4617865`
  - verdict: contradicted | checked_at: 1b9e4e91f8ea8264c4d152a247f99ca61340462a | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: yes | evidence: doc/plans/own-calls.adoc exists (A writer states its own calls); README:222-226 row own-calls, status blocked :224, Milestone 9; code unbuilt (no own_calls/OwnCall in pm-*/src). Correction: a package and its index row exist.
- OBSERVED: the specification this plan builds exists and carries the anchors it names — `doc/specification/phase-workflows/03-q-gate-and-execute.adoc`, `doc/implementation-watch/phase-workflows.adoc`, `doc/specification/hypermedia-format/02-link-grammar.adoc`
  - verdict: corroborated | checked_at: 1b9e4e91f8ea8264c4d152a247f99ca61340462a | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: n/a | evidence: phase-workflows/03-q-gate-and-execute.adoc:157 [#own-calls]; hypermedia-format/02-link-grammar.adoc:112 [#named-parameter-schemas], own-call schema row :158; implementation-watch/phase-workflows.adoc:1646 [#PM-WATCH-PHASE-113].
- OBSERVED: the dependencies named below are queue rows of this ledger (PLAN-96, PLAN-V2-23, PLAN-43); `PLAN-96` is the plan that writes the package file and the index row
  - verdict: contradicted | checked_at: 1b9e4e91f8ea8264c4d152a247f99ca61340462a | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: yes | evidence: The spec Dependencies now name PLAN-V2-83 and PLAN-V2-23; README:225 names packages (decision-engine, phase-sub-workflows, the task envelope with its submit link and the Task Diff Record), not queue ids. Correction: PLAN-96 shipped, PLAN-43 is no row here.
- OBSERVED: the packages this one waits on have no work package — the index and the package files under `doc/plans/` build none of `Task Diff Record`, `plan task envelope`; the index will keep this package `blocked` on them
  - verdict: corroborated | checked_at: 1b9e4e91f8ea8264c4d152a247f99ca61340462a | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: n/a | evidence: README:225 reads the task envelope with its submit link and the Task Diff Record (no work package); git grep of doc/plans hits only README:225, own-calls.adoc:33 and README:441 (the envelope packer, a different package).
- HYPOTHESIS: the Expected Surface below is inferred from the `Where` line and the specification parts — confirm/refute at the trace matrix (verify-at-outline)
  - verdict: unverifiable | checked_at: 1b9e4e91f8ea8264c4d152a247f99ca61340462a | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: n/a | evidence: Inference hypothesis about the Expected Surface, settled only at the trace matrix; every named existing file exists.
- HYPOTHESIS: the milestone in the `Serves` line and the edges of the `Dependencies` section are the orchestrator's reading of the roadmap and of the specification, not an operator decision — confirm/refute at `doc/plans/README.adoc` and the roadmap items of `plan-marshall-documentation` (verify-at-outline)
  - verdict: corroborated | checked_at: 1b9e4e91f8ea8264c4d152a247f99ca61340462a | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: n/a | evidence: README:222-226 carries Milestone 9 and the dependency edges; own-calls.adoc:9 says the index is the only place that states them.
- Verify-first clause: before scoping, check that PLAN-96 has landed (the package file and the index row exist), that the packages this one waits on are done or in flight, and list the open pull requests for one that names the package; a refutation loops back to re-scope.
  - verdict: unverifiable | checked_at: 1b9e4e91f8ea8264c4d152a247f99ca61340462a | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: n/a | evidence: Procedural clause (open pull requests not readable); PLAN-96 landed, own-calls.adoc and README:222 exist.

## Expected Surface

- OBSERVED: `doc/plans/own-calls.adoc` — the package file (exists), deleted when the package is done
- OBSERVED: `doc/specification/phase-workflows/03-q-gate-and-execute.adoc` — Own Calls of a Writer
- OBSERVED: `doc/specification/hypermedia-format/02-link-grammar.adoc` — named schema own-call
- OBSERVED: `doc/specification/model-work/11-decision-records.adoc` — decision point execute.own-call
- OBSERVED: `doc/specification/state-catalogue/10-entity-units.adoc` — submit:TASK-NNN parameter
- OBSERVED: `doc/implementation-watch/phase-workflows.adoc` — PM-WATCH-PHASE-113 retired with the package
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/task/TaskProtocol.java` — submit gains own_calls and its checks
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/task/CallResult.java` — Refused carries no rejected.detail naming the item
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/verify/SchemaRegistry.java` — registers the schema own-call
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/launch/LinkSchema.java` — named schema parameters
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/launch/LinkParameter.java` — list<schema[own-call]> parameter type
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/decision/` — decision records at execute.own-call; no class nameable yet
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/` — decision record write via ScopeTransaction; the Task Diff Record is read here; no class nameable yet
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/task/TaskProtocolSubmitTest.java` — guards of PM-WATCH-PHASE-113
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/task/TaskFixtures.java` — submit fixtures
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/verify/RegistriesAndRecordsTest.java` — schema registry defaults

## Re-grounding Record (2026-10-26, HEAD `f4a1bd07`)

Written by `pm-mcp-core-m2-m4/cleanup`, measured against `main` at `f4a1bd07`. This section is the **latest** reading; the earlier section below stays as the audit record, and **where they differ, this section is the later reading**.

- Claims re-read: 7: 4 corroborated, 3 contradicted (re-scoped by this section), 0 unverifiable. Verdicts are stamped on the claims above (`checked_at: f4a1bd07`).

### Premises corrected (contradicted at HEAD, re-scoped here)

- Claim 0 and 6: `doc/plans/own-calls.adoc` exists (7 What bullets equal the 7 Deliverables by count), row `blocked`, Milestone 9; PLAN-V2-23 and PLAN-43 are open and the task envelope and Task Diff Record have no package, so the plan is not ready.
- Claim 4: `workflow/task` holds 13 classes (`TaskProtocol`, `TaskRefusal` ...), no `own_calls`; `pm-workflow/doc/adr/workflow-task` holds 001 to 004 (next 005) and `workflow-task.adoc` exists; `SchemaRegistry.defaults` lists 6 schemas, no own-call.

### Surface

- Added to the Expected Surface above: `core-store` ADR directory and guide, `phase-workflows/03` and `state-catalogue/10`.
- wrong: `pm-workflow/.../workflow/task/` is annotated "package-info.java only"; it holds 13 classes.
- wrong: `pm-workflow/doc/adr/workflow-task/` is annotated "new directory"; it exists (001 to 004).
- wrong: `doc/plans/own-calls.adoc` is annotated HYPOTHESIS "written by PLAN-96"; it exists.
- wrong: `pm-core/.../core/store/` is annotated "the decision record"; no decision record exists (owner: decision-engine, PLAN-V2-23); `store/` holds `ChangeLedgerRecord` (`TASK_DIFF`), `ScopeTransaction`, `StoreRefusal`.

### Specification changes carried (not yet in the Deliverables above)

- None to the named files: #181 touched `workflow-dsl/07` but left the Shortcut Marker text unchanged; #186, #189, #191, #192 do not mention own calls (watch `PM-WATCH-PHASE-120` to `-123` were appended, unrelated).

### Shipped or superseded since the last grounding

- PLAN-104 (#185): `ScopeTransaction`-based appends, the seam for "recorded in the transaction that accepts the submit". #190: none. The task envelope, the Task Diff Record input, the decision record and the own-call schema do not exist.
- Dependencies: PLAN-96 shipped; PLAN-V2-23 and PLAN-43 open; the envelope and Task Diff Record have no package (the index agrees).

### Open questions for the outline

- Where the named schema `own-call` is registered (`SchemaRegistry` in `pm-workflow` and `LinkSchema` in `pm-runtime` vs the `pm-core` Where line); who owns the task envelope and the Task Diff Record.

## Re-grounding Record (2026-10-25, HEAD `88ec9c70`)

Written by `pm-mcp-core-m2-m4/cleanup`, measured against `main` at `88ec9c70` (the plans #172, #169 and #164 and the specification pull requests #141, #165, #168, #171, #173, #174 and #175 have landed since the grounding of `4617865`). The Objective, Deliverables, Dependencies and Hand-Off above are the earlier text and stay as the audit record; **where this section and that text differ, this section is the later reading**, and the outline records the departure. Spec-sourced items below are the specification's own content, not inferences of the orchestrator; every statement about the repository was read at the cited place.

- Claims re-read: 7: 4 corroborated, 3 contradicted (re-scoped by this section), 0 unverifiable. Verdicts are stamped on the claims above (`checked_at: 88ec9c70`).

### Premises corrected (contradicted at HEAD, re-scoped here)

- Claim 0: doc/plans/own-calls.adoc exists at HEAD (added by 9c9d99c6 #143, PLAN-96) and doc/plans/README.adoc lines 216-220 hold the row own-calls (blocked); its 7 What bullets equal the spec Deliverables.
- Claim 4: Surface text is false at HEAD: pm-workflow/.../workflow/task/ is not package-info only, it holds 14 files including TaskProtocol.submit (closes SUBMITTED, no argument model) and pm-workflow/doc/adr/workflow-task/ exists (001-004); the own-calls package file the first entry calls hypothetical now exists.
- Claim 6: PLAN-96 has landed (queue/PLAN-96 shipped, #143 9c9d99c6): the package file doc/plans/own-calls.adoc and the index row both exist, so the clause no package file and no index row is false at HEAD; open-PR list not re-read.

### Surface

- Added to the Expected Surface above: `pm-workflow/src/main/java/de/planmarshall/workflow/verify/SchemaRegistry.java`, `pm-runtime/src/main/java/de/planmarshall/runtime/launch/LinkSchema.java`.
- wrong: doc/plans/own-calls.adoc is no longer hypothetical (exists, #143) and the README row exists; pm-workflow/.../workflow/task/ is not package-info only (14 files, TaskProtocol.submit exists); pm-workflow/doc/adr/workflow-task/ exists (001-004, next 005) and workflow-task.adoc exists, neither is new.
- understated: Add pm-workflow/src/main/java/de/planmarshall/workflow/verify/SchemaRegistry.java (defaults() lists question-envelope, question-answer, vote-answer, triage-groups, simplify-proposal, commit-result, no own-call) and pm-runtime/src/main/java/de/planmarshall/runtime/launch/LinkSchema.java, LinkParameter.java (named schema parameters); no decision-record type exists in pm-core at HEAD (owner decision-engine PLAN-V2-23); the Task Diff Record input is ChangeLedgerRecord.Kind.TASK_DIFF in pm-core/.../core/store/.

### Shipped or superseded since the last grounding

- superseded premise (package file): The Objective says the package file is written by PLAN-96 which must land first: PLAN-96 shipped as #143 9c9d99c6 and doc/plans/own-calls.adoc plus the README row exist with the same 7 bullets; the Expected Surface hypothesis on that file is now observed.
- partly present (inputs): ChangeLedgerRecord.Kind.TASK_DIFF (pm-core store, #164 lineage) is the Task Diff Record row the shortcut site check reads; TaskProtocol.submit exists without own_calls; nothing records decisions or own calls (workflow/decision and workflow/envelope are package-info only).

### Open questions for the outline

- The named schema own-call is placed in pm-core by the Where line, but named schemas are registered in pm-workflow verify SchemaRegistry and used by pm-runtime launch LinkSchema; the home of the own-call schema and the shared registry entries for intent-record and outline-record (PLAN-43) is not stated.

### Second pass (HEAD `8233fffc`, after #177 and #179)

The specification pull requests #177 (capability specs: Proportion, Amended after refine, Verified by, the Capability Test Guard, the replan triggers `capability_conflict` and `intent_amended`) and #179 landed after the first pass. 7 claims were re-read: 4 corroborated, 3 contradicted (still re-scoped by this record), 0 unverifiable; stamped `checked_at: 8233fffc`.

Applicability:

- no deliverable made done or impossible or duplicated; the own-call touches grammar and the DC-decider refusal are untouched; amendments[].changes uses the same item-id grammar (AC DC CN NG) but is a different record and needs no change here; verify of this plan also meets the inherited FindingSchem…: phase-workflows/03 hypermedia-format/02 model-work/11 untouched; only PM-WATCH-PHASE-118 and -119 were appended to the watch file beside PM-WATCH-PHASE-113

## Dependencies and Sequencing

- Depends on: PLAN-V2-83, PLAN-V2-23, PLAN-V2-294
- Dependency notes (unparked 2026-12-10 on the operator's word): PLAN-V2-83 (`skills-conformance-foundation`) shipped; PLAN-96 (`spec-ahead-work-packages`) shipped (#143), no row of this ledger; PLAN-V2-23 is the package `decision-engine` (index status `open`, row parked); the package `phase-sub-workflows` (index status `open`) has no row of this ledger; the task envelope with its `submit` link and the Task Diff Record have no work package, and the index keeps `own-calls` `blocked` on them
- Blocks: PLAN-V2-78
- Overlaps with: computed by `corpus cross-check` at emit time
## Re-ground record (cleanup 2026-11-17, second pass at `d506e818`, BINDING over any contradicting older text of this spec)

Written by the orchestrator from the verdicts of a read-only leaf (its statements are not re-read here; the executing plan re-reads each at its outline). Since the first pass of the day (`3d453e6c`) the docs review #484 changed 128 documentation files (package files now carry Tasks, Trace and Done When instead of What; the index dependency sets changed; schema blocks are included JSON files); code under `pm-*/src` is unchanged. Each contradicted claim below is stamped `rescoped: yes` with this section as its record; where a claim and this section differ, this section is the later reading.

- Claim 0 (contradicted): doc/plans/own-calls.adoc exists at origin/main and doc/plans/README.adoc:240 has the row own-calls (blocked, Milestone 9) Correction: A work package own-calls exists (doc/plans/own-calls.adoc, index row blocked); the spec must stop saying no package builds this.
- Claim 2 (contradicted): own-calls.adoc and its index row exist at head; README:243 lists decision-engine, phase-sub-workflows and the task envelope/Task Diff Record as deps, not PLAN-96/V2-23/43 queue rows Correction: The package file and index row already exist; its dependencies are decision-engine, phase-sub-workflows and the task envelope with the Task Diff Record (no work package).

## Hand-Off Command

```text
/plan-marshall task="implement .plan/orchestrator/pm-mcp-core-m2-m4-v2/plans/PLAN-V2-77-own-calls.md"
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.

## Carried Open Items

Open items of the previous epic that this plan owns (register: `owner-register.md` of the epic; the full text is in the archived ledger `pm-mcp-core-m2-m4/epic.md`). They are not deliverables and extend no Done-when: read each while outlining, re-check it against `origin/main` (Claim Labels) and either adopt it into a deliverable of the outline or say in the landing why not.

- **#169 changed TaskProtocol outside PLAN-32's declaration, and a staged spec declares it (2026-10** (Wa52) — #169 made workflow.task.TaskProtocol refuse a consultation task's generic submit and infeasible with link_not_available (only submit:answer); read the changed protocol and ADR workflow-consult/004 before outlining

## Re-Ground Record of 2026-11-29 (cleanup, forty-ninth run, at `e3a62554`, BINDING over any contradicting older text of this spec)

Read by read-only leaves (R21) from the head; each contradicted claim is absorbed here (`rescoped: yes`); the claim bullets are not rewritten. Where a claim above and this record disagree, the record is what is true at the head.

- Claim 0: doc/plans/own-calls.adoc exists (title 'A writer states its own calls'); doc/plans/README.adoc:234 has the row own-calls, status blocked :236, Milestone 9 :238.
- Claim 2: own-calls.adoc and its index row README.adoc:234-238 exist; the dependencies cell :237 names decision-engine, phase-sub-workflows and the task envelope with its submit link and Task Diff Record, not queue rows PLAN-96, PLAN-V2-23, PLAN-43.

## Re-Ground Record of 2026-11-30 (cleanup, fifty-fifth run, at `3fbf2389`, BINDING over any contradicting older text of this spec)

Read by a read-only leaf (R21) from the head; each contradicted claim above is absorbed here (`rescoped: yes`); the claim bullets are not rewritten. Where a claim above and this record disagree, the record is what is true at the head.

- Claim 0: the package file doc/plans/own-calls.adoc exists and the index row own-calls is at README.adoc:228-232 (status blocked, Milestone 9, waits on decision-engine, phase-sub-workflows, and the task envelope with its submit link and the Task Diff Record which have no work package). Claim 2: PLAN-96 (shipped, PR #143, archived ledger) and PLAN-43 are not rows of this ledger; only PLAN-V2-23 is; the dependencies are the package names in README.adoc:231, and PLAN-96 has landed so nothing waits on it.

## Re-Ground Record of 2026-12-10 (cleanup, forty-first pass, at `1b9e4e91`, BINDING over any contradicting older text of this spec)

Read by a read-only leaf (R21) from the head of `origin/main`; each contradicted claim above is absorbed here (`rescoped: yes`); the claim bullets are not rewritten. Where a claim above and this record disagree, the record is what is true at the head. The executing plan re-reads each point at its outline.

- Package: `doc/plans/own-calls.adoc` EXISTS (four Tasks, Trace, Done When); index row `blocked`, Milestone 9, README:222-226, on `decision-engine` (`open`), `phase-sub-workflows` (`open`) and the task envelope with its `submit` link and the Task Diff Record (no work package). The Objective's sentence that PLAN-96 writes the package file is superseded.
- NOT startable: no `DecisionRecord` in code, `workflow/decision/` is package-info only, `SchemaRegistry.java:66-73` has no `own-call`, `CallResult.Refused` has no detail member, `TaskProtocol.submit :397` is the generic submit. No class named `TaskDiffRecord` exists and no doc names the envelope as a plan other than README:225. Seven deliverables stand, none built (seven is also over the cap of five).
