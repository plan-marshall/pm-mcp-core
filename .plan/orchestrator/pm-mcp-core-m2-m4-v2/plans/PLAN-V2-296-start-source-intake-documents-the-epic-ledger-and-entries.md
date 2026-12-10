# PLAN-V2-296: Start source intake, second half: documents copy or move, an epic's sources in its ledger, entries addressed like plans, and loopback only

epic: pm-mcp-core-m2-m4-v2
workstream: WS-03
origin: the cut of PLAN-V2-133 (ten deliverables, cap five), on the operator's word of 2026-12-10 ("1, 2 yes"); old Deliverables 2, 5, 9, 10 and 11 of PLAN-V2-133. PARKED like its parent (operator decision of 2026-11-10, Q11 of the issues pass).
lane: runbook

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-V2-296-start-source-intake-documents-the-epic-ledger-and-entries.md` and is queued as one row file, `queue/PLAN-V2-296.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-m2-m4-v2/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R05, R06, R07, R08, R09, R10, R11, R12, R13, R14, R15, R16, R17, R19, R20. (R10: every claim is proved by a test that fails first; R12: a log record is added where the trace matrix shows a message; R16 applies to the listing and the move in `pm-runtime`.)

Plan parameters:

- R06 developer documentation: `pm-runtime/doc/developer/` (the documents-intake package and the loopback listing), `pm-core/doc/developer/core-store.adoc` (the epic's sources) and ADRs of those packages; layout: workstream WS-03.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `javadoc`, `junit-core` and `cui-testing` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read.

## Objective

Implement the second half of the part of the work package `start-source-intake` that PLAN-V2-22 does not take: the documents of a start (copy or move), an epic's sources in its ledger, entries addressed like plans and epics, and the loopback-only listing of files. Serves: roadmap Milestones 10 and 12; `PM-WF-10`, `PM-SEC-1`; Filesystem Layout § The Source Directory (the epic-ledger part), State Catalogue § Documents as a Source. Where: `pm-runtime` (`config/DocumentsMode`, `MachineConfigurationCodec`, a documents-intake package, the loopback listing logic), `pm-core` (`PendingEntryCreation` for an epic target, the epic ledger's sources, `epic.schema.json`). The `/api/v1/entries` routes are `pm-mcp-server` classes of `plan-marshall-mcp`: only the framework-free logic is built here. The first half is PLAN-V2-133 (fetch, screening, the end of a claimed lesson; order free).

## Deliverables

Five deliverables, one pull request, one commit per concern, in this order. A deliverable not built is said so in the landing message.

1. Documents, copy or move: the machine key `sources.documents_mode` (`copy`, `move`, or `ask`, the default); with `ask` the operator wait `source-documents.mode` with _copy_ preselected, where _always_ stores `copy` or `move` as the machine's value; otherwise straight to `source-documents.store`. A move removes a file git tracks from git through the short landing `git.land-removal`, landed by the project's landing (`landing.pull-request` or `landing.main`); with `landing.files` the removal stays uncommitted in the working tree. It builds on the source unit `source-documents` of `start-from-clients`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. The epic-ledger part of the source directory and the move at creation (the rest of deliverable 5 of PLAN-V2-22 stays there: the move into `plans/<plan_id>/sources/`, the transcript, the entry's decision stores, the manifest, `origin` and `request.md`): for an epic, `start.create-scope` moves the source directory into the epic's ledger (deliverable 9), the epic header lists the sources, and `epic.decompose` reads them. It builds on the steps `start-epic.open` and `start.create-scope`, on deliverable 5 of PLAN-V2-22 and on the source units of `start-from-clients` (`source-documents`, `source-issue`, `source-lesson.*`, `source-local-changes.*`).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. An epic's sources in its ledger (`.marshall/epics/<epic_id>/sources/`, committed and landed), so that adoption and every decomposition read them.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. Entries addressed like plans and epics: created under their project (`POST /api/v1/projects/{project_id}/entries`, the kind `plan` or `epic`), addressed at the top level by id (`/api/v1/entries/{entry_id}`, its events at `/api/v1/entries/{entry_id}/events`); `POST /api/v1/entries` goes.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
5. Loopback only: the listing of files, a move, and documents outside the checkout only from the terminal client and the loopback listener.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer

**Done when:** documents are asked copy or move only with `ask`, with _copy_ preselected and _always_ storing the machine's value; an epic's sources are read from `.marshall/epics/<epic_id>/sources/` by adoption and by every decomposition, and `PendingEntryCreation` no longer refuses an epic target; an entry is created under its project and addressed by id at the top level with its events (the logic, not the route); the listing of files, a move and documents outside the checkout are available only to the terminal client and the loopback listener, each with a matched control that is refused otherwise. The Done-when of the package names no test for the epic-ledger part and for the entry addressing and the loopback restriction; the outline names one each. **Sonar:** the SonarCloud search of the pull request (`pullRequest=<N>&resolved=false`) lists no open issue other than one dismissed with its reason, and its quality gate is green, before the pull request is reported ready.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone), `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-core and pm-runtime -am` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

Plan-specific constraints (the epic-wide rules are in `standing-rules.md`):

- **PARKED** until the operator unparks the milestones 10 and 12 (decision of 2026-11-10); the spec is staged for it.
- **No route is built:** the `/api/v1` routes are `pm-mcp-server` classes in `plan-marshall-mcp`.
- **The log records collide with PLAN-V2-133 on the next free identifier** of `RuntimeLogMessages` and `doc/log-messages/pm-runtime.adoc`: resolved at the second merge.
- **Quality must not fall.** No assertion is weakened to make a merge fit.
- **No new hand-written double.** Doubles are EasyMock; no dependency or plugin is added; `pom.xml` is not edited.
- **Shipped `.properties` and `.schema.json` files stay byte-stable.**
- **The pre-commit gate's canonical output is not undone** (see PLAN-V2-284 Deliverable 3).
- Where the project analyses its pull requests with Sonar (read it over plain HTTP: `pullRequest=N`, never `branch=<feature>`): an open Sonar issue is fixed in a pushed commit, or dismissed with a stated reason recorded as `{issue-key}: {reason}` and transmitted through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`. A dismissal the run cannot transmit is a blocker.

## Claim Labels

The points are the findings of the re-ground of the parent spec at `2ee7d70c` (2026-12-10, a read-only leaf); the outline re-reads each.

- OBSERVED: `DocumentsMode.java:16` and `MachineConfigurationCodec.java:76` read `documents_mode`; no `source-documents`, no `by_others` and no `git.land-removal` in code.
- OBSERVED: `epic.schema.json:13` has a `sources` header member; `PendingEntryCreation.java:128` still refuses an epic target.
- OBSERVED: no entries route, no file-listing class in `pm-runtime` or `pm-core` at `2ee7d70c`.
- OBSERVED: `pm-workflow/doc/developer/workflow-screening.adoc` and its ADR directory are absent (PLAN-V2-133's).
- Verify-first clause: the outline re-reads each point at the head of `main` before it acts; a point settled by a merge since is dropped with the commit named.

## Expected Surface

Declared by file.

- OBSERVED: `doc/specification/filesystem-layout/03-*.adoc`, `doc/specification/state-catalogue/09-*.adoc` (documents-source, `:171`), `state-catalogue/18-*.adoc`, `doc/plans/start-source-intake.adoc`, `doc/Traceability.adoc`, `doc/log-messages/pm-runtime.adoc`.
- OBSERVED: `pm-runtime/.../config/DocumentsMode.java`, `MachineConfigurationCodec.java`; `pm-core/.../store/PendingEntryCreation.java`, `epic.schema.json`.
- HYPOTHESIS: a new documents-intake package in `pm-runtime` and the listing logic.

Not surface (R19): `doc/plans/README.adoc`.

## Dependencies and Sequencing

- Depends on: PLAN-V2-01, PLAN-V2-16, PLAN-V2-17, PLAN-V2-22, PLAN-V2-43, PLAN-V2-83
- All six are shipped; nothing blocks the plan but the operator's park. PLAN-V2-24 (`start-from-clients`), PLAN-V2-29 (`chat`) and PLAN-V2-69 (`process-designer`), which wait on PLAN-V2-133, read this half as well where their text names documents or entries.
- Overlaps with: PLAN-V2-133 shares `doc/plans/start-source-intake.adoc`, `doc/Traceability.adoc`, `RuntimeLogMessages` and `doc/log-messages/pm-runtime.adoc` (the identifier collision above) and `state-catalogue/09`.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-m2-m4-v2/plans/PLAN-V2-296-start-source-intake-documents-the-epic-ledger-and-entries.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
