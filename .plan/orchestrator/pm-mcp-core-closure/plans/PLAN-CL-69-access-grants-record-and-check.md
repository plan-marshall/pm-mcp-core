# PLAN-CL-69: Cross-project access grants: the record, the three stores, the operator act, the check and its hold

epic: pm-mcp-core-closure
workstream: WS-10-start-sources-units-lessons-grants
lane: runbook
runner: land-spec
package: access-grants

> Staged plan spec, one shippable unit of work, ready for the `/land-spec` hand-off. Lives at `plans/PLAN-CL-69-access-grants-record-and-check.md` and is queued as one row file, `queue/PLAN-CL-69.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R01, R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R16, R19, R20, R22. (R10: each refusal and each store is proved by a test that fails first; R12: every grant line is mirrored into the audit log; R16: `AccessGrantCheck` is `pm-runtime`.)

Plan parameters:

- R06 developer documentation: `pm-core/doc/developer/core-store.adoc` (the grant section), `pm-runtime/doc/developer/runtime-workspace.adoc`, `pm-workflow/doc/developer/workflow-engine.adoc` where the `grant_missing` condition is documented; ADRs in `pm-core/doc/adr/core-store/`, `pm-runtime/doc/adr/runtime-workspace/`, `pm-workflow/doc/adr/workflow-engine/` (a directory that does not exist is created with its first ADR).
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `java-security`, `cui-logging`, `javadoc`, `junit-core` and `cui-testing`; say in the first progress note which you read.

## Objective

A plan reads and writes its own project only; another enrolled project, an organisation, group or foreign repository exist for it only through an operator grant. This plan builds the engine side of that: the grant record and its codec with schema parity, the three append-only `grants.jsonl` stores (plan, pending entry, workspace) with the entry's lines moving into the plan's store at `start.create-scope`, the operator act with its four refusals and its audit mirror, and the check in front of every access outside the project with the `grant_missing` hold. The granted provider reads are PLAN-PV-07; the CLI verb is owed outside.

## Provenance

- Package `access-grants` T1 = deliverable 1; T2 = deliverable 2; T3 = deliverable 3; T4 = deliverable 4. T5 (the granted provider reads) is `PLAN-PV-07` of the providers epic.
- The `PLAN-V2` specs the package replaced named no deliverable of this scope; the package file and the specification sections it names are the single source (the register's mapping `access-grants` T1 to T4 is followed).
- Carried watch guard: PM-WATCH-CLI-31 (an access without a grant is held, the same access with one proceeds, for a project, an archived plan, a source issue, `--org` and `--repo`).

## Deliverables

1. **The grant record, its codec and the schema parity (T1).** The record of `grant-record.schema.json` as a Java type with its three target shapes (`project_id`; `org`, read only; `repo` with an optional `host`, read only), a codec that writes and reads a line and refuses every mixed, partial or unknown-key record, and a parity test that holds the type and the codec to the shipped schema. Done when: each target shape round-trips and a schema-valid line decodes to a record equal to the one encoded, a record with two targets, no target, a `host` on an `org` target, `read-write` on a provider target, an unknown key, a wrong `format_version` or an `operator.channel` outside `cli|web` is refused (fails at `820d9a5c`: the schema file ships and nothing in `pm-core/src/main` reads or writes it); the parity test fails when the schema and the type differ.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The three stores and the move at `start.create-scope` (T2).** The append-only `grants.jsonl` of a plan (`plans/<plan_id>/grants.jsonl`), of a pending entry (`pending/<entry_id>/grants.jsonl`) and of the workspace (`workspace/grants.jsonl`), each covered by the digest sidecar of its scope, each with the runtime executing the act as its only writer; the move of the entry's lines into the plan's store inside `PendingEntryCreation.move`, in the same two transactions as the other stores of the entry (as `QuestionLog.moveEntryQuestions` does), recording the start and granting the plan nothing; a read of the grants that applies to a start (the entry's lines and the workspace's). Done when: a line appended to each store is read back by that store only and is covered by its sidecar (a tampered line is a digest breach, fails at `820d9a5c`: no grant store exists); the entry's lines are in the plan's store after the move and the entry's file is deleted with its directory, and a check of the plan's access to the granted target after the move finds no grant for it (the move grants nothing, control: the same grant given to the plan directly is found); a torn tail of the store is handled as the other `jsonl` stores handle it.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **The operator act, its four refusals and its audit mirror (T3).** `grant-access` appends one line to the store the act belongs to and refuses, writing nothing, a grant for the plan's own project, for an unenrolled project, for an ended plan (`plan_ended`) and for a provider target with an access other than `read`; every appended line is mirrored into the audit log as an `operator` record `access_granted` with `details{plan_id, entry_id, project_id, target, access, reason}`; the act is the operator channel's alone (no link and no primitive writes a grant) and is idempotent on an identical line. Done when: each refusal returns its code with both stores byte-equal (fails at `820d9a5c`: no act exists), an accepted grant appends the line and the audit record in one transaction (a failed audit write leaves no grant line), a second identical act appends nothing, and an architecture test (ArchUnit, already a test dependency of `pm-core` and `pm-runtime`) shows that no implementation of `Primitive` in this repository depends on the grant store or the act; the registered set of primitives and links is the assembly's and is owed outside.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-security, pm-dev-java-cui:cui-logging, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: security-expert
4. **The check and its hold (T4).** The decision "may this plan access that target": for another enrolled project's checkout or archived plans, for an organisation, group or repository read, and for the issue or pull request of another repository named as a start's source, it consults the plan's store for a plan's access and, for a start's source (before a plan exists), the pending entry's store and the workspace's, for a grant of the needed access and, with none, raises `precondition_unmet` with the reason `grant_missing`, held for the operator with the grant as its act; the hold's bounded `retry` re-checks the grants before the phase's fallback. `AccessGrantCheck` implements the `core.spi` grant-check port that `PLAN-CL-59` deliverable 3 declares (refusal `grant_missing`); whichever of the two plans lands second adds the `implements` (H20 pattern); the port's input carries the plan id or, for a source, the entry id, so the check knows which store to read. Done when: an access without a grant returns the condition and the same access with one proceeds, for a project, an archived plan, a source issue, an `--org` and a `--repo` (fails at `820d9a5c`: no check exists beside `WorkspaceConfinement`); a `read` grant refuses a `read-write` access; a grant of another plan or of a project not equal to the target does not satisfy it; a retry after the grant clears the hold; a source issue of another repository is admitted by a grant in the entry's store named by the entry id, and the same grant in another entry's store does not satisfy it (matched control); where `PLAN-CL-59`'s port has landed, `AccessGrantCheck` implements it, else the `implements` is reported as owed to the later plan.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-security, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: security-expert

Documentation inside the deliverables (R06): the grant section of `core-store.adoc`, the workspace section of `runtime-workspace.adoc`, one ADR per decision (the three stores; the check as one function used by every access), the Traceability rows (PM-SEC-2, PM-SEC-6, PM-WF-10), the log records in `doc/log-messages/`, the index row; if PLAN-PV-07 has landed, the watch item `PM-WATCH-CLI-31` is deleted (where its guard is covered) and the package `access-grants` retired (`access-grants.adoc` deleted, the row flipped); otherwise `PM-WATCH-CLI-31` is trimmed to the part that needs PLAN-PV-07 and `access-grants.adoc` to T5.

Build and Sonar: `verify -Ppre-commit` (its rewrites reviewed, a foreign rewrite in its own commit), `verify -Pcoverage` per module and the integration tests of `pm-core` and `pm-runtime`. The builds of the gates run as `land-spec` says (Builds, Gates 1), the full `verify` at the head included and with no `--timeout`; targeted `-Dtest` and per-module runs serve the work between the gates and replace none. With the build server down a build runs in-process: one that outlasts the 600 s Bash bound is started in the background and its log read to the end. The Sonar open-finding read at the head is `0` or every remaining key is selected for dismissal by the operator (`unknown` for a failed read, never `0`).

## Standing Constraints

- **Runner (operator, 2026-12-22): the project skill `land-spec`** (`.claude/skills/land-spec/SKILL.md`), started by the operator on Fable; it replaces the runbook lane for this plan. "The lane" in this spec means that run, "the first progress note" its progress file, and "at outline" or "at refine" before the code that builds on the point is written. "One pull request" holds unless the 100-file limit of `land-spec` (Setup 1) forces a split. No deliverable is left out: where a "Done when" cannot be met as written, the run asks the operator before the merge; "reported as not built" applies only after the operator's answer.
- **The failing run (Orchestrator, 2026-12-23):** where this spec asks that a test fails at an older commit (`820d9a5c`, `5e1cef34e` or a landing's merge), the failing run is made at the merge base of the branch with `origin/main`. A behaviour that is already there is reported as held, with the test that shows it. No old commit is built.
- Out of scope: the granted provider reads, their completeness and rate limit (PLAN-PV-07); the screening cache and batch; the multi-repo epic landing.
- **Owed outside (plan-marshall-mcp):** the `pm-operator grant-access` verb on the terminal channel and the web act, the registration of the hold's act, the registered set of primitives and links (that none writes a grant; deliverable 3 proves it for this repository's `Primitive` implementations), and the wiring of every access path through the check. **Owed outside (pm-mcp-clients):** the clients' grant surface.
- Operator decisions still owed (R07): none.
- Orchestrator (2026-12-23, PLAN-CL-61 landing, `landings/PLAN-CL-61.md`): the entry's grant file joins `PendingEntryStore.storePaths`; without it the last step of `CreateScopeSequence` neither compares nor deletes it. `PendingEntryCreation.move` admits an epic target now.
- Orchestrator (2026-12-11, grilling pass 4, G-23, ~85 %): carrying the pass-3 G-10 settlement: `AccessGrantCheck` implements `PLAN-CL-59` deliverable 3's `core.spi` grant-check port (`grant_missing`); whichever of the two plans lands second adds the `implements` (H20 pattern); no edge.
- Orchestrator (2026-12-11, grilling pass 4, G-24, ~75 %): for a start's source, deliverable 4 reads the pending entry's store and the workspace's; the port's input carries the entry id (a plan's access carries the plan id).
- Orchestrator (2026-12-11, grilling pass 4, G-nit): the overlap on `PendingEntryCreation.java` is with `PLAN-CL-61` alone; `PLAN-CL-59`, `PLAN-CL-60` and `PLAN-CL-82` list it as not surface.
- ADR rule (R11): the next free number of each directory at outline time.
- There is no revocation verb: a grant holds until the plan ends, a start's grant until its start ends, a project's until the project is released or unenrolled. No code path deletes a grant line before then.
- `grant-record.schema.json` stays byte-stable; no dependency or plugin is added; no secret or credential is read or logged.

## Claim Labels

- OBSERVED: `pm-core/src/main/resources/de/planmarshall/core/store/grant-record.schema.json` ships; no Java type, codec, store or parity test names a grant (`pm-core/src` has none). Re-grounded 2026-12-23 at `341eb5d7a` (cleanup): contradicted — `GrantCheckPort` (`core.spi`) names the grant since PLAN-CL-59; there is still no record type, codec, store or parity test.
  - verdict: contradicted | checked_at: aa7550861d19408f8ce95c6ad2986d479a4b4142 | by: pm-mcp-core-closure/cleanup | rescoped: yes | evidence: spi/GrantCheckPort:27 names grant (d6a198cd7); still no record type, codec, store, parity test
- OBSERVED: the entry move is `PendingEntryCreation.move` (`PendingEntryCreation.java:127`), which moves the source files, the chat, the decision and the questions (`QuestionLog.moveEntryQuestions`) between two open transactions and refuses an epic target (`:127-131`); it moves no grant line. Re-grounded 2026-12-23 at `341eb5d7a` (cleanup): contradicted — `PendingEntryCreation.move` (`:157`) admits an epic target since PLAN-CL-61; it still moves no grant line.
  - verdict: contradicted | checked_at: aa7550861d19408f8ce95c6ad2986d479a4b4142 | by: pm-mcp-core-closure/cleanup | rescoped: yes | evidence: PendingEntryCreation.move :157 supports epic targets (4b16b169a); still moves no grant line (:201-203)
- OBSERVED: the append-only line stores are built on `JsonlStoreFile` (`JsonlStoreFile.java:68`): `QuestionLog`, `WaiverLog`, `PlanHistory`, `ChangeLedger`, `AuditLog`.
  - verdict: corroborated | checked_at: aa7550861d19408f8ce95c6ad2986d479a4b4142 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: JsonlStoreFile:68
- OBSERVED: `WorkspaceConfinement` (`pm-runtime/.../workspace/WorkspaceConfinement.java:33`) decides path confinement for the plan's own roots; it knows no grant.
  - verdict: corroborated | checked_at: aa7550861d19408f8ce95c6ad2986d479a4b4142 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: runtime WorkspaceConfinement:33
- OBSERVED: the audit schema is generic (the category enum includes `operator`); no code writes `access_granted` (`doc/specification/store-schemas/12-machine-stores.adoc` § Audit Log lists the event).
  - verdict: corroborated | checked_at: aa7550861d19408f8ce95c6ad2986d479a4b4142 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: audit-record.schema.json:17; nothing writes access_granted; store-schemas/12 :393
- HYPOTHESIS: the check lives in `pm-runtime` (`runtime.workspace`) and raises the condition through the engine's condition type in `pm-workflow`. Verify-first: `pm-workflow` cannot depend on `pm-runtime` and neither on the other; the check is a function of `pm-core` types (the stores) and the condition's raising is the engine's, so the seam is a port. Read `workflow/engine/` for the existing `precondition_unmet` raising and fix the port before building.
  - verdict: corroborated | checked_at: aa7550861d19408f8ce95c6ad2986d479a4b4142 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: GrantCheckPort unimplemented; WorkflowEngine :157, :427
- HYPOTHESIS: the hold's act (the grant) is registered by the assembly. Verify-first: the holds table of `state-catalogue/01-conventions-generic-conditions.adoc#holds` and PLAN-CL-17's hold records.
  - verdict: unverifiable | checked_at: aa7550861d19408f8ce95c6ad2986d479a4b4142 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: assembly is another repo; state-catalogue/01 :241, :286 hold
- HYPOTHESIS: the plan-ended refusal reads the plan's status through an existing port. Verify-first: `PlanStatusStore`/`ScopeIntegrity` for the ended state. Re-grounded 2026-12-23 at `341eb5d7a` (cleanup): contradicted — no `PlanStatusStore` and no port reads a plan's status; the reader is `WorkflowStatusStore` (`read()` `:66`, `read(transaction)` `:101`).
  - verdict: contradicted | checked_at: aa7550861d19408f8ce95c6ad2986d479a4b4142 | by: pm-mcp-core-closure/cleanup | rescoped: yes | evidence: no PlanStatusStore and no spi port reads plan status; it is cs/WorkflowStatusStore:34 (:66, :101). ScopeIntegrity exists

## Expected Surface

- `pm-core/src/main/java/de/planmarshall/core/service/AuditEvent.java` [deliverable 3; added by the cleanup of 2026-12-23]
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/store/GrantRecord.java` (new) — deliverable 1
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/store/GrantCodec.java` (new) — deliverable 1
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/store/GrantLog.java` (new) — deliverable 2
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/PendingEntryCreation.java` — the move of the entry's grant lines (shared with PLAN-CL-61)
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/JsonlStoreFile.java` — read
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/QuestionLog.java` — the model of the entry move, read
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/AuditLog.java` — the mirror
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/store/GrantAct.java` (new) — deliverable 3
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/workspace/AccessGrantCheck.java` (new) — deliverable 4; implements `PLAN-CL-59`'s grant-check port (G-23)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/spi/` the grant-check port — read (`PLAN-CL-59` deliverable 3 declares it; name as landed)
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/workspace/WorkspaceConfinement.java` — read
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/store/GrantCodecTest.java` (new)
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/store/GrantSchemaParityTest.java` (new)
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/store/GrantLogTest.java` (new)
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/store/GrantActTest.java` (new)
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/store/PendingEntryCreationTest.java` — the move of the entry's grants
- HYPOTHESIS: `pm-runtime/src/test/java/de/planmarshall/runtime/workspace/AccessGrantCheckTest.java` (new)
- OBSERVED: `pm-core/doc/developer/core-store.adoc` — the grant section
- OBSERVED: `doc/implementation-watch/credentials-and-enrolment.adoc` — PM-WATCH-CLI-31 trimmed, or deleted if PLAN-PV-07 has landed
- OBSERVED: `doc/plans/access-grants.adoc` — trimmed to T5, or deleted if PLAN-PV-07 has landed
- HYPOTHESIS: an `*ArchTest` class (new; name and module, `pm-core` or `pm-runtime`, at outline) — deliverable 3, no `Primitive` implementation on its classpath depends on the grant store or act (K-15); no ArchUnit dependency is added to another module
- OBSERVED: `doc/plans/README.adoc` [append]
- OBSERVED: `doc/Traceability.adoc` [append]
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/log/CoreLogMessages.java` [append]
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/log/RuntimeLogMessages.java` [append]
- OBSERVED: `doc/log-messages/pm-core.adoc` [append]
- OBSERVED: `doc/log-messages/pm-runtime.adoc` [append]

## Dependencies and Sequencing

- Depends on: PLAN-CL-61
- Waits outside this epic: none.
- Sequencing: PLAN-CL-61 edits `PendingEntryCreation.java` (the epic-ledger target of a start's sources); this plan edits the same class for the move of the entry's grant lines (deliverable 2 only), so deliverables 1, 3 and 4 do not wait and deliverable 2 rebases on it. PLAN-PV-07 (the granted provider reads) builds without this plan (it takes a checked target); no edge either way, and whichever of the two lands last retires the package `access-grants`. The hold record of PLAN-CL-17 is read, not required. `AccessGrantCheck` implements PLAN-CL-59's grant-check port; the later of the two adds the `implements` (G-23).
- Overlap: `PendingEntryCreation.java` with PLAN-CL-61 (PLAN-CL-59, PLAN-CL-60 and PLAN-CL-82 do not edit it); `CoreLogMessages.java` and `RuntimeLogMessages.java` with every plan that adds a log record (append only).

## Hand-Off Command

```text
/land-spec .plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-69-access-grants-record-and-check.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
