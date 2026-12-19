<!-- condense-generation: 1 --> pm-mcp-core closure: the verbatim record of the epic's narrative at the condense of 2026-12-14, kept append-only and cited as history.md:START-END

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
- **The predecessor's last plans have all landed** (PLAN-V2-03 `d9f4aa11`, -14 #849, -23 #850, -44, -52; 2026-12-11): CL-05, CL-25, CL-32, CL-49 and CL-71 no longer wait on them and re-read at the head of `main`.
- **No plan is parked.** PLAN-CL-66 was un-parked on 2026-12-11 (grilling G1): it depends on PLAN-CL-82, which builds the short landings; the unit text of `git.land-unit` stays owed to plan-marshall-mcp.
- **Edge policy** (grilling G4): a plan that only calls a later plan's seam declares a port and tests it with EasyMock; `Depends on:` names only plans whose real behaviour is needed.
- **Wait policy** (grilling pass 2, H1): a wait on a sibling epic's plan holds an emit only where the plan's own code must call the operation or compile against what that plan builds; otherwise the input comes as a value or through a port, and the wait does not hold the emit. Each spec's `Waits outside this epic` line says which kind it is.
- **Waits on the sibling epics that hold an emit** (three left):
  - CL-41 waits on AR-09 D2: deliverable 2 compiles against the `FailureEnvelope`.
  - CL-55 waits on PV-01's merge-base: `GitBranchSyncStatePrimitive` calls it.
  - CL-56 waits on AR-11 D2: deliverable 5 compiles against `BaseResultSource` (grilling pass 3, I5).
- **Waits that do not hold an emit** (value or port; the adapter is reported as owed until the sibling plan lands):
  - CL-12 (PV `ci.pr-observe`).
  - CL-16 (PV-04), CL-19 (PV-02, PV-04).
  - CL-43 (PV-09 trial merge; running it at the checkpoint is owed to plan-marshall-mcp).
  - CL-44 (AR build map, domain-detect, module graph).
  - CL-47 (PV-01).
  - CL-49 (PV-01, AR-06 D1).
  - CL-54 (AR-09 D1, PV-01).
  - CL-55's other waits (PV-09 D2, PV-02, PV-03).
  - CL-56's other wait (PV-04).
  - CL-57 (AR-07).
  - CL-58 (PV-01 `git.blame`).
  - CL-60 (PV-02).
  - CL-82 (PV-01 to PV-04; PV-09 D4, the capture snapshot commit and its ref, grilling pass 4 G-7).
  - CL-51 (PV-01 D3, the blob read behind the commit-file adapter, grilling pass 4 F-2).
  - CL-84 (PV-09 path-limited log; PV-09 D2 per-file diff (snapshot path list); PV-02–PV-04; PV-01 `git status`, through its own port, grilling pass 3 B-9).
  - CL-59 and CL-60 (PV-02: the pull request's `author`, grilling pass 3 I4; the operator's forge login already ships as `Identity.login`, grilling pass 4).
  - CL-83 (AR-09 D1 freshness, AR-11 baseline proof, PV-01: values or its own ports, grilling pass 3 E-5).
  - CL-85 (PV-09 diff hunks).

## Decisions

- 2026-12-11 — **Runbook lane only; the plan-marshall wave is dismissed** (operator: "Dismiss the plan-marshall plans. We start over again with runbook only"). The earlier idea of running three plans (CL-40, CL-04, CL-26, later PV-01, PV-02, CL-40) through `/plan-marshall` on Claude is withdrawn; no row was changed to that lane and nothing was emitted. Every emit uses the runbook lane (`/plan-marshall-runbook-lane plan=<spec>`), as before. The wave is chosen again at the first emit, after the ledger land, by the gate reads and with the sibling hubs (PV-01, PV-02, AR-04, AR-12, CL-40) weighed first.

- 2026-12-11 — **Grilling pass 5 over all 86 specs** (operator: "all as proposed"; threshold 70 %). Ten reviewers re-read every spec against `origin/main` 5e1cef34e (unchanged): 158 findings; fully clean: CL-02, -36, -64, -86. Eleven editors applied them. Eight questions were answered (M1–M8); the orchestrator settled the rest. The answers and settlements are in `restructure/decisions-2026-12-10.md` § grilling pass 5.
  - **Operator answers.** M1 revises H28: a chat accept is refused only while another revision is queued (CL-77, CL-80). M2: CL-17 gets a fifth deliverable, the `integrity_breach` raisers and a list of causes in the status schema. M3: `replan.apply` and the re-gate are the only re-derivations of `declared_files` (CL-87, CL-43). M4: the `corrected` records are appended at the closing sites (CL-34, -37, -43). M5: CL-72's resume gate sits in `pm-workflow`. M6: CL-30 gets a third deliverable, the recurring-waiver count; the mirror's append is owed to plan-marshall-mcp. M7: CL-23 slices its wait rows by sleep spans through a port. M8: the sibling-epic findings were first handed over in `restructure/pass5-sibling-handover.md`, then applied in the PV and AR specs on the operator's word the same day.
  - **Edges.** Added CL-72 → CL-70, CL-17 → CL-26, CL-21 → CL-26, CL-85 → CL-88, CL-68 → CL-29, CL-83 → CL-52 and CL-79 → CL-34. The graph stays acyclic (depth 7). No spec is over five deliverables.
  - **Standing rules s2** (A-3): every plan may append its own owed-outside lines; the three copies are identical at s2.
  - **Fact corrections.** The deferred tasks of `runtime-control` are 5 and 6, not 6 and 7. Every `doc/LogMessages.adoc` [append] is replaced by the generated listing `doc/log-messages/pm-*.adoc` (R12).

- 2026-12-11 — **Grilling pass 4 over all 85 specs** (operator: "all as proposed"; threshold 70 %). Seven reviewers re-read every spec against `origin/main` 5e1cef34e (unchanged since pass 3): about 165 findings; seven editors applied them. Five questions were answered (J1–J5); the orchestrator settled the rest. The answers and settlements are in `restructure/decisions-2026-12-10.md` § grilling pass 4.
  - **New plan.** PLAN-CL-88 (WS-08, Phase 5 remediation routing; J2), following CL-83 and CL-41. The epic now has 86 plans.
  - **Placed work.** The review-bot rate window → CL-51 D5 (J3); the `source-epic-row` read → CL-08 D5; the `integrity_held` refusal → CL-14 D5; the capture snapshot commit and ref → PLAN-PV-09 D4 (providers epic).
  - **Shared seams.** One worktree-read port, declared by CL-87 (J4); the footprint resolver in CL-87 D5; one wait-reason enum in `pm-core`; `ReportSink` declare-if-absent clauses in seven more specs.
  - **Edges.** Added CL-37 → CL-36, CL-79 → CL-32, CL-87 → CL-40, CL-74 → CL-01; dropped CL-83 → CL-47 and CL-48 → CL-42. The graph stays acyclic (depth 7).
  - **Sibling specs.** PV-01 names CL-55 (holding) and CL-54 as consumers; AR-11 names CL-56 (holding); AR-07 names CL-44 D5 as the tie rule's caller.

- 2026-12-11 — **Grilling pass 3 over all 84 specs** (operator: "I3: 2, I6: 2, the others as proposed"; threshold 70 %). Seven reviewers re-read every spec against `origin/main` 5e1cef34e: 83 findings, 23 specs clean. Eighteen questions were answered (I1–I18); the orchestrator settled the rest. The answers and settlements are in `restructure/decisions-2026-12-10.md` § grilling pass 3.
  - **Revised operator decisions.** H27 (I1: no consent-kind gap) and H31's soft order (I2: CL-85 follows CL-83 and CL-81); H15 amended (I3: `JobStarter.StartRequest` widened by PLAN-CL-52 D4).
  - **New plan.** PLAN-CL-87 (WS-08): the Phase 4 remainder and the footprint record (`TaskGraphValidator`, the derivation and dry-run, the logic of `describe-tasks`/`revise-tasks`/`qgate`, `references.json`, the footprint capture and reconciliation). The epic now has 85 plans.
  - **Module boundaries.** Seven places where `pm-runtime` or `pm-workflow` reached code it may not use now go through ports or values (CL-13, -24, -61, -79, -82, -83, -84).
  - **Owners and edges.** About 20 duplicate or missing owners are resolved and the edges follow; the graph stays acyclic.
  - **Providers epic.** PLAN-PV-02 gains the pull request's `author` member and the operator's login (I4).

- 2026-12-11 — **Grilling pass 2 over all 85 specs** (operator: "apply all as proposed"). Thirty-one questions were answered (H1–H31). The orchestrator settled 25 further items, each over 90 %. The answers and settlements are in `restructure/decisions-2026-12-10.md` § grilling pass 2.
  - **Build boundaries.** The module-boundary errors that would have failed the build are corrected: `UsageRows`, the CL-38 calibration run, the CL-19 ports, the CL-26/CL-29 disk port and the CL-48 schema home.
  - **Owners.** Duplicate owners are resolved: `decision-log-renames` → CL-32, the `quorum` amendment → CL-37, `settings.epic` → CL-59, the harness table → CL-53.
  - **Waits.** The wait policy is H1.
  - **Fold.** PLAN-CL-65 is folded into PLAN-CL-63 and archived as `superseded`. The epic now has 84 plans.

- 2026-12-11 — **Grilling pass over all 83 specs** (operator: "apply all as proposed"). Fifteen questions answered (G1–G15) and the orchestrator's settlements are recorded in `restructure/decisions-2026-12-10.md` § Operator answers of 2026-12-11 (grilling pass). New plans: PLAN-CL-85 (fix balance), PLAN-CL-86 (configuration model) and, in the providers epic, PLAN-PV-09 (trial merge, diff hunks, path-limited log). PLAN-CL-66 un-parked. About 40 stale lines, 14 dependency drifts and 15 duplicated or unowned items were corrected in the specs and in `restructure/plan-register.md`.
- 2026-12-11 — **The park of milestones 10 and 12 (2026-11-10) is lifted** as of 2026-12-10, by the creation of this epic, which stages their work (grilling G11; cited by PLAN-CL-60).

- 2026-12-11: PLAN-CL-28 (runtime update: check, fetch, switch, rollback) leaves this epic. The operator left the registry-credential question open until the runtime's first usage and moved the work into the project's milestone planning as a separate open issue. The row is transferred and archived; the package `runtime-control` keeps tasks 5 and 6 as its remainder; the documentation change is owed (see `closing-register.md`).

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
- **PLAN-CL-15 landing, layer 3 (2026-12-12; `landings/PLAN-CL-15.md`)**: three majors in merged code, reported to the operator, no fix plan staged without the operator's word.
  - `PlanArchiveRecovery.classify` takes an empty branch for `JOURNAL_OPEN`, so an ended plan whose roll-forward retains its journal stays under `plans/` at every start with no signal (`PlanArchiveRecovery.java:155-165`).
  - `PlanLocation.locate` decides absent against present with `Files.exists`, which answers false when existence cannot be determined, and an unreadable existing status throws `UncheckedIOException` instead of answering `Unreadable` (`PlanLocation.java:75-121`).
  - `ProjectRecovery.OPTIONAL_STEPS` lets the plan-archive step be left out, so until the assembly passes `PlanArchiveRecoveryStep` crash-cut plans stay un-archived with no failure (`ProjectRecovery.java:92`); owed outside to plan-marshall-mcp, a chosen trade (R16 point 2).
  - Builds on this code: PLAN-CL-16 (its crash test depends on recovery healing the plan), PLAN-CL-31, PLAN-CL-59.
  - Fix plan staged on the operator's word (2026-12-13): PLAN-CL-90 (`plan-archive-recovery-and-location-fail-closed`, WS-04, two deliverables for the first two majors, one operator decision owed at its outline). The third major (`ProjectRecovery.OPTIONAL_STEPS`) is a chosen trade owed to plan-marshall-mcp and is not in it. Run PLAN-CL-90 before PLAN-CL-16, -31 and -59.
  [keep: open_item — the PLAN-CL-15 majors are carried by the staged fix plan PLAN-CL-90 until it lands; the third is owed to plan-marshall-mcp]
- **PLAN-CL-07 landing, layers 2 and 3 (2026-12-12; `landings/PLAN-CL-07.md`)**: two majors in merged code, reported to the operator, no fix plan staged without the operator's word.
  - One unrelated live row with an undeclarable surface blocks every candidate: `EpicStagingCheck.checkAgainst` returns `surface_undeclared` naming that member at the first one (`EpicStagingCheck.java:84-86`), the hazard `PM-WATCH-DISP-16` records, and `EpicStagingCheckTest.java:266-280` enshrines it.
  - The D2 Done-when clause "a candidate checked against a population that holds another epic's row" is not built: `EpicQueueRow` carries no epic id, so the check cannot recognise a foreign row (`EpicStagingCheckTest.java:218-244`); the landing marks D2 met and names no deviation. ADR 002 also says DISP-16 was deleted, while the watch file keeps it (`002:49`).
  - D3 shipped with chat offered by the operator's decision; the spec's D3 contradicted itself (landing, L1-1).
  - Builds on this code: PLAN-CL-08 (admission, shared-file count), PLAN-CL-10 (decompose) and PLAN-CL-11.
  - Fix plan staged on the operator's word (2026-12-12): PLAN-CL-89 (`epic-staging-check-members-and-population`, WS-03, two deliverables, two operator decisions owed at its outline). Run it before PLAN-CL-10.
  [keep: open_item — the PLAN-CL-07 majors are carried by the staged fix plan PLAN-CL-89 until it lands]
- **Chat-contract gaps named by the `ui-improvements` epic (2026-12-12; inbox `ui-improvements-orchestrator-001`, `kind: finding`, absorbed as observed)**: three answers the clients need from the plans of this epic before the clients' PLAN-193 can build. The sender asks for no change before the owning plan is outlined, only that the plan states the answer. Each claim was checked against the staged specs here; the sender's file:line citations into the specification and the clients' repository were not re-read, and are leads.
  - 1. **The accepted follow-up of ended work returns no entry.** Holds: PLAN-CL-76 deliverable 5 owns the `follow_up` outcome of `start.open` and states its Done-when as "`start.open` answers `follow_up` ... and leads to `start.sources`", but names no id for the new entry, no event it announces itself with, and no listing a client reads to find it. Owner: PLAN-CL-76 (deliverable 5).
  - 2. **The project setup run has no chat subject.** Holds, and no plan owns it: PLAN-CL-34 deliverable 2 makes the setup question decidable in the workspace scope, and PLAN-CL-76 only reads that scope (its Dependencies line); neither says what chat belongs to the setup run, before or after enrolment, nor what `chat_disabled_reason` says while no subject exists. Candidate owner: PLAN-CL-76 or PLAN-CL-34 (the operator's word).
  - 3. **The draft's and the review's chats have no wire address.** Holds: PLAN-CL-76 deliverable 2 gives the draft and a register item a chat subject, but PLAN-CL-75 and PLAN-CL-76 list the routes as owed to plan-marshall-mcp for a plan, an epic, a decision, a start and ended work only, and PLAN-CL-10 and PLAN-CL-11 leave the chat out of scope. Owner: PLAN-CL-76 deliverable 2 (the address, below the epic or the epic's route with the draft or the review as the subject's scope); the routes themselves stay plan-marshall-mcp's.
  - Staged nowhere yet: whether these become R07 decisions in the owning specs, a deliverable, or a new plan is the operator's word. Not answered here: the answers are design decisions of the chat contract. The sender also asks that the same questions go to plan-marshall-mcp's owner once the engine's answer exists; no reply has been sent to the sender.
  [keep: open_item — three chat-contract answers owed to the ui-improvements epic; the owning specs do not state them yet]
- **PLAN-CL-06 landing, layer 3 (2026-12-13; `landings/PLAN-CL-06.md`)**: one major and one minor in merged code, reported to the operator, no fix plan staged without the operator's word.
  - A second readable `message` event with an id already seen is not detected: `MessageLog` adds the id to a `HashSet` and discards the duplicate (`MessageLog.java:199,212`), so two ledger branches that each allocated `msg-0005` and were merged fold into one message and one `processed` event closes both. The old `PM-WATCH-STORE-32` guard sentence ("a message event with an existing id is refused") was dropped from the watch with no read-side replacement. The leaf graded it minor; the orchestrator graded it major for the silent loss.
  - The raw-text fallback of `EpicLedgerIds` runs for any line without a top-level id, not only an unparseable one (`EpicLedgerIds.java:78-123`), so a nested payload `message_id` such as `msg-99999999999999999999` makes `number()` throw on every later append; `MessageLog.messageIdOf` (`:274-279`) shares it. This contradicts the Javadoc, ADR 101 and the guide, and `EpicLedgerIdsTest.nestedIdentityIsIgnored` never reaches the fallback.
  - Builds on this code: PLAN-CL-11 (the review reads the registers) and every plan that appends to the epic inbox or a mailbox.
  - Fix plan staged on the operator's word (2026-12-13): PLAN-CL-91 (`epic-message-identity-duplicates-and-fallback`, WS-02, now four deliverables since 2026-12-13, operator decisions owed at the outlines of deliverables 1 and 4). PLAN-CL-81 has landed and did not edit `MessageLog`, so no sequencing note remains.
  [keep: open_item — the PLAN-CL-06 findings are carried by the staged fix plan PLAN-CL-91 until it lands]
- **PLAN-CL-81 landing, layers 1 to 3 (2026-12-13; `landings/PLAN-CL-81.md`)**: four majors in merged code, placed on the operator's standing leftover rule of 2026-12-13 (a staged plan on a similar location, none created).
  - L3-1 fail-open: `LandingStore.find` and `contains` read `list().records()`, so a corrupt landing line reads as absent, `append` admits a second record and `LandingDelivery.reconcile` redelivers the kept envelope. Carried by PLAN-CL-91 deliverable 3.
  - L3-2 (arguable): `MailboxDelivery.originRefusal` skips the epic-ownership gate on an unreadable target status where `OutboxSend` refuses. Carried by PLAN-CL-91 deliverable 4 (operator decision owed at its outline).
  - L2-3: ADR `core-store/101` calls `PM-WATCH-STORE-32` deleted; it is narrowed. Carried by PLAN-CL-91 deliverable 1.
  - L1-1: the closed envelope top level omits `size_before_fix` and `size_at_landing`. Owned by PLAN-CL-85 deliverable 4 (it gives the fix-balance member its shape); nothing added.
  - Open for the operator: the lane's ZWJ question (`HiddenCharacters` refuses ZWJ as `Cf`, against the watch item's matched control).
  [keep: open_item — the PLAN-CL-81 majors are carried by the staged plans PLAN-CL-91 and PLAN-CL-85 until they land]
- **PLAN-CL-70 landing, layers 1, 2 and 3 (2026-12-13; `landings/PLAN-CL-70.md`)**: three majors in merged code and tests, placed on the operator's standing leftover rule (no staged plan owned the profile verification stages, so the shared leftover plan PLAN-CL-92 was staged).
  - The stale-refusal form fails a correct harness: the stale job resumes the first job's real session after `delay + 1` seconds, a harness with a session limit of hours continues it, and the stage reports `resume_did_not_fail` (`ResumabilityStage.java:169`, `ResumabilityEvaluation.java:77-93`). The spec's clause was not decidable as worded; the lane disclosed it.
  - Two tests added for the resume residue cannot fail for their rule: `anOptionShapedSessionIdIsRefused` stays green with the leading-dash clause deleted, and `aZeroDelayStartsTheResumeAtOnce` asserts only that the resume job ran.
  - Also: the Javadoc of `ResumabilityEvaluation` still says a hold alone passes; the `owed-outside.adoc` row "The stage runner's caller" still waits on the closed package. The lane's undeclared-touch report was incomplete (12 undeclared, 3 named) and the `resumability` row of `01-profile-schema.adoc` now says the hold is not measured by the stage (correct; the operator should know).
  - Carried by PLAN-CL-92 (deliverables 1 to 3, one operator decision owed at its outline: the stale form) and PLAN-CL-72 deliverable 6 (the register row).
  [keep: open_item — the PLAN-CL-70 majors are carried by the staged plans PLAN-CL-92 and PLAN-CL-72 (deliverable 6) until they land]
- **PLAN-CL-89 landing (2026-12-13; `landings/PLAN-CL-89.md`)**: no blocker, no major. One minor to watch: a mixed refusal (an overlap and an unevaluable member) answers `surface_overlap` with both kinds in one list, so a client cannot tell what to repair (`EpicStagingCheck.java:97-103`); the guard of the population's epic is inert on the documented one-queue read. Kept in the record; it becomes a deliverable of PLAN-CL-08 or -10 if either needs the two causes told apart.
  [keep: open_item — the mixed-refusal contract is read by PLAN-CL-08, -10 and -11 when they call the staging check]
- **PLAN-CL-90 landing (2026-12-13; `landings/PLAN-CL-90.md`)**: no blocker, no major. The operator's choice (A), a retained journal of an ended plan is a fault, is in ADR core-store/109. Three minors share one theme, the store family's recovery and location, and wait for a store-family plan: the startup-recovery spec (`doc/specification/runtime-lifecycle/01-startup-recovery-drain.adoc:43`) does not yet say the retained journal is a fault, the `PM-WF-13` traceability row lacks ADR 109, and `PlanArchiveRecovery.livePlanIds` still answers "no plans" when `plans/` cannot be searched (pre-existing). Kept in the record.
  [keep: open_item — the three store-family minors become deliverables of the next staged plan that touches PlanArchiveRecovery or the recovery spec]
- **PLAN-CL-20 landing (2026-12-14; `landings/PLAN-CL-20.md`)**: no blocker; three majors in merged code, placed on the operator's standing leftover rule into PLAN-CL-31 (now 7 deliverables). The durable "owed report survives a stop and is written at the next start" claim is false for the one source that exists (the intent is written inside the sink call, the stalled release lives in memory, `recoverOwed` has no start caller): deliverable 6, one operator decision at its outline (make it true, or restate it to the real window and record the rest as owed outside, recommended). The `created_at` assertion that cannot fail and the unknown-id refusal that is not its own: deliverable 7. Minors F5 to F11 stay in the record; F8 (a stale intent after PLAN-CL-31's rewrite) is read by PLAN-CL-31 deliverable 5.
  [keep: open_item — the PLAN-CL-20 majors are carried by the staged plan PLAN-CL-31 (deliverables 6 and 7) until it lands]
- **PLAN-CL-14 landing (2026-12-14; `landings/PLAN-CL-14.md`)**: no blocker; five majors in merged code against deliverables reported met, placed on the standing leftover rule. PLAN-CL-17 (now 7 deliverables): the integrity gate fails open on an unreadable status document, with the test that pins it (deliverable 6, one operator decision at the outline for the pause port), and the consultation link that bypasses the hold (deliverable 7). PLAN-CL-16 (now 5): the `now` pause discards the worker-end refusal, cancels a merge-sync job mid-flight and matches the waiting merge states by prefix (deliverable 5). Minors F6 to F11 stay in the record.
  [keep: open_item — the PLAN-CL-14 majors are carried by the staged plans PLAN-CL-17 (deliverables 6 and 7) and PLAN-CL-16 (deliverable 5) until they land]
- **PLAN-CL-03 landing (2026-12-14; `landings/PLAN-CL-03.md`)**: no blocker; one major, placed into the shared leftover plan PLAN-CL-92 (now 4 deliverables, deliverable 4): the alternating boolean placeholder makes a dropped setter of an odd-position boolean invisible to the generated builder check, a loss the plan did not report. Minors m1 to m6 stay in the record.
  [keep: open_item — the PLAN-CL-03 major is carried by the staged plan PLAN-CL-92 (deliverable 4) until it lands]
- **PLAN-CL-26 landing, layers 1 and 3 (2026-12-13; `landings/PLAN-CL-26.md`)**: two majors in merged code, both disclosed by the lane as "met by form", placed on the operator's standing leftover rule (a staged plan, none created).
  - The runtime recorder (`MetricsRecorder.beginWait` for `build`, `model_job` and `git`) has no production caller: no class opens or closes a wait. `restoreGauges` has no durable source, and `restartEqualsBefore` proves a copy of a caller-supplied snapshot, not a recovery. The lane's "all five fully met" is overstated.
  - Carried by PLAN-CL-23 deliverable 6 (the plan is now at six deliverables; one design decision owed at its outline: one writer of a wait row, the recorder or `WaitSlices`). The three minors it makes live (non-idempotent `restore`, a wait under 1 ms, a backward clock step) travel with it.
  - Reconciled: PLAN-CL-26 changed 0 lines of `ProjectRecovery.java`, so the declared overlap of PLAN-CL-90 with it is gone; run PLAN-CL-90 before PLAN-CL-16, -31 and -59 as before.
  [keep: open_item — the PLAN-CL-26 majors are carried by the staged plan PLAN-CL-23 (deliverable 6) until it lands]
- **PLAN-CL-01 landing, layer 3 (2026-12-13; `landings/PLAN-CL-01.md`)**: one major in the merged owed-outside register, reported to the operator, no fix plan staged without the operator's word.
  - Four rows of the register's Unowned table (`doc/plans/owed-outside.adoc`, after the D5/D6/D7 row) say a gap has no owner, and the tree or a staged spec says otherwise: `DeclarativeDomainAxisD` exists in `pm-core` (built by PLAN-AR-01); the commit-boundary families are PLAN-CL-53 deliverables 1 and 2 (`PLAN-CL-53:30`); the `no_code_delta` prune is built and tested (`PLAN-CL-52:89`); the enrolment's egress members are PLAN-CL-73 deliverable 1 (`PLAN-CL-73:37`). The rows came from the older `regr-E` and `regr-F` notes and were not re-read at the head. Two minors travel with the repair: the D5/D6/D7 row is half owned (D5 has `worker-integration-tests`), and four items are entered twice.
  - Also open, no owner: ADR `workflow-scenario/007` is partly self-contradictory (Status `Accepted`, alternative 3 and the first consequence still say the package stays open, `:6`, `:49-56`, `:14`, `:70`), and five ADRs name the deleted package files by path (`core-queue/012`, `013`, `runtime-worker/028`, `workflow-scenario/009`, `010`).
  - Builds on this code: the register is read by PLAN-CL-72 and PLAN-CL-73 (which write their own tails into it) and by every later routing of an owed-outside item.
  - Placed on the operator's standing leftover rule of 2026-12-13: the Unowned-table correction (the four rows, the half-owned row and the repeated items) is PLAN-CL-72 deliverable 5 (the plan already declares the register and now has five deliverables). The ADR `workflow-scenario/007` contradiction and the five ADR pointers stay in the landing record (minors).
  [keep: open_item — the PLAN-CL-01 register findings are carried by the staged plan PLAN-CL-72 (deliverable 5) until it lands]

## Watches

- **Acceptance of unenforced egress** (the `accept_unenforced_egress` consent, its admission check and the runtime-status line) waits on pm-mcp-clients `exec-hardening`. Re-check when that package lands; it then becomes a deliverable of a staged plan.
- **The recovery manifest of `DecoyPlacement` sits in `java.io.tmpdir`** (`DecoyPlacement.java:254`). The operator deferred it on 2026-12-10: "Keep /tmp and record it as owed". Re-checked at the PLAN-CL-90 landing (2026-12-13), after PLAN-CL-70 landed: unchanged, now at `DecoyPlacement.java:256`; the operator's deferral stands.
  [keep: open_item — the operator's deferral of 2026-12-10 stands; the manifest stays in java.io.tmpdir until the operator reopens it]
- **Operator decisions owed before the plans that need them are emitted:**
  - The Micrometer dependency: none owed here. PLAN-CL-26 builds a seam that names no Micrometer type; the adapter is the server's (E30, 2026-11-30). Reconciled 2026-12-11.
  - None owed at present: the PLAN-CL-36 codec and digest form (operator "yes", 2026-12-10) and the PLAN-V2-297 items (closing register) are answered.
  [keep: open_item — operator decisions owed; each is asked when its plan is outlined]

- **Carried from the predecessor at its closing preparation (2026-12-11)**; the copies are `restructure/predecessor-open-defects-and-watches.md` and `restructure/predecessor-owner-register.md`:
  - ADR 011 ignores `java:S4449` (R35). Re-check when a plan touches the Sonar exclusions.
  - A run on a harness other than Claude Code needs the extended verification (R37, old Wa19).
  - `/tmp` inode exhaustion (old Wa6); the assumption of Claude Code (old Wa18) (R65).
  - The recurring `unknown` landing keys `total_tokens` and `plugin_version` of the runbook lane (R09). All five last landings had them (PLAN-V2-03, -14, -23, -44, -52). Recurrence 2026-12-12: all four landings of the first closure wave (PLAN-CL-05, -15, -22, -45) and the first of the second wave (PLAN-CL-07) carry `total_tokens=unknown` and `plugin_version=unknown`, and PLAN-CL-45 also `sonar_open_new_issues=unknown`, so each is `complete: false` on those keys. This is a plan-marshall defect, so its lesson goes to plan-marshall's lessons-routing inbox.
  - The compiled-defaults table (the predecessor's open defect "Remainder of the commit unit", 2026-10-29; earlier mislabelled R13): its home is PLAN-CL-86 (grilling G15). The operator reviews the table of values at that plan's outline.
  - The symlink lead of the PLAN-V2-260 landing: does a sandbox follow a link entry? Keep watching until there is evidence.
  [keep: open_item — the predecessor's watches, owned here from 2026-12-11]
- **From the first closure wave (2026-12-12; the records are `landings/PLAN-CL-05.md`, `-15`, `-22`, `-45`)**:
  - The scope rule for `title` is open: PLAN-CL-22 shipped `title` as a typed member but enforces only the epic-only `terminal_reason`; `title` for non-plan scopes conflicts with Store Schemas § Titles and Names and is deferred to PLAN-CL-09, PLAN-CL-13 and PLAN-CL-24 (ADR `core-store/100`). Re-check at each of those plans' outline.
  - The two new packages of PLAN-CL-45 carry gaps later plans read: `task-diff-record` does not wait on the Milestone 6 package `build-parsers-and-gate-honesty`; the packer's wiring into `plan.describe-tasks` (PLAN-CL-44 Deliverable 3) has no index row and is no one's wait; the `infeasible:TASK-i` exit has no task; and `task-diff-record` states "listed" in its Done-when while its "Left out" excludes the listing. Settle at the outline of PLAN-CL-44 and PLAN-CL-46.
  - PLAN-CL-05 and PLAN-CL-22 left test-strength minors in their records (the half-pinned `position.maximum`; the vacuous instant assertions and the untested `ended` and `returnFromFrame` phase-change sites). Re-check when a plan next edits `EpicQueueRowSchemaParityTest` or `WorkflowEngineTest`.
  - The driven crash tests of `EpicQueueStoreTest` and `EpicHeaderStoreTest` skip as root (`assumeFalse(Files.isWritable(...))`); whether CI ran them is not shown. Re-check when the build evidence of those tests is read.
  - PLAN-CL-15's landing reports the pre-commit gate's rewrite of eight files outside the plan (`pm-runtime` `question/*`, `pm-workflow` `DecisionEnvelopeReader`) without naming them; PLAN-CL-22 declared none of the 13 fixtures it rewrote. Declared surfaces under-state fixture rewrites that follow a `WorkflowStatus` or builder change; when PLAN-CL-32 and PLAN-CL-40 are gated, read their fixture surface against the merged tree.
  [keep: open_item — watches carried by several live plans (CL-09, -13, -24, -32, -40, -44, -46); no single plan absorbs them]
- **Operator questions from the PLAN-V2-52 landing** (2026-12-11): answered in the grilling pass — a literal `{{` is reserved and refused (G13, PLAN-CL-02 D4); `tools.idioms` takes the span form (G14, PLAN-CL-71); PM-WATCH-CLIENT-1 and -2 stay standing watches, moved out of the package's Done When by PLAN-CL-71, their measurement owed to plan-marshall-mcp `pm-conformance`.
<!-- end-condense-generation: 1 -->

## Relocated from epic.md (cleanup and handle-open, 2026-12-18)

Settled entries moved here verbatim by the cleanup of 2026-12-18; each has a positive account of what closed it, named in `## Decisions` of `epic.md`.

- **PLAN-CL-18 landing (2026-12-17; `landings/PLAN-CL-18.md`)**: no blocker, no major; both deliverables built and every traced clause has a test that can fail, except two construction refusals of `CiWaitRecord` (`observed_at` before `last_change`, a sub-second expected duration) that no test names, and an `observed_at` near `Instant.MAX` that would escape `read()` as a raw `DateTimeException`. One false landing claim: the pre-commit rewrites of five `pm-core` files "committed in `332b0c0f6`" are not in the merge and that commit is not on `main` (the same rewrites reached `main` inside the PLAN-CL-74 merge). Placed: PLAN-CL-19 deliverable 6 (now 6 deliverables); the writer of the record is PLAN-CL-55 deliverable 5 (outside wait).
  [keep: open_item — PLAN-CL-19 deliverable 6 landed 2026-12-18 (#1039, `bde9e5ff9`): the two refusals and the overflow minor are built and tested (`CiWaitRecord.capFrom`); the false claim about `332b0c0f6` stays recorded in `landings/PLAN-CL-18.md`; the writer of the record is PLAN-CL-55 deliverable 5 (outside wait)]

- **PLAN-CL-01 landing, layer 3 (2026-12-13; `landings/PLAN-CL-01.md`)**: one major in the merged owed-outside register, reported to the operator, no fix plan staged without the operator's word.
  - Four rows of the register's Unowned table (`doc/plans/owed-outside.adoc`, after the D5/D6/D7 row) say a gap has no owner, and the tree or a staged spec says otherwise: `DeclarativeDomainAxisD` exists in `pm-core` (built by PLAN-AR-01); the commit-boundary families are PLAN-CL-53 deliverables 1 and 2 (`PLAN-CL-53:30`); the `no_code_delta` prune is built and tested (`PLAN-CL-52:89`); the enrolment's egress members are PLAN-CL-73 deliverable 1 (`PLAN-CL-73:37`). The rows came from the older `regr-E` and `regr-F` notes and were not re-read at the head. Two minors travel with the repair: the D5/D6/D7 row is half owned (D5 has `worker-integration-tests`), and four items are entered twice.
  - Also open, no owner: ADR `workflow-scenario/007` is partly self-contradictory (Status `Accepted`, alternative 3 and the first consequence still say the package stays open, `:6`, `:49-56`, `:14`, `:70`), and five ADRs name the deleted package files by path (`core-queue/012`, `013`, `runtime-worker/028`, `workflow-scenario/009`, `010`).
  - Builds on this code: the register is read by PLAN-CL-72 and PLAN-CL-73 (which write their own tails into it) and by every later routing of an owed-outside item.
  - Placed on the operator's standing leftover rule of 2026-12-13: the Unowned-table correction (the four rows, the half-owned row and the repeated items) is PLAN-CL-72 deliverable 5 (the plan already declares the register and now has five deliverables). The ADR `workflow-scenario/007` contradiction and the five ADR pointers stay in the landing record (minors).
  [keep: open_item — the PLAN-CL-01 register findings: PLAN-CL-72 deliverable 5 landed (2026-12-17, #1015); the leaf found its content consistent with the spec, two rows fewer than the lane counted (210 against 208); kept one pass for the operator to see it]

- **PLAN-CL-90 landing (2026-12-13; `landings/PLAN-CL-90.md`)**: no blocker, no major. The operator's choice (A), a retained journal of an ended plan is a fault, is in ADR core-store/109. Three minors share one theme, the store family's recovery and location, and wait for a store-family plan: the startup-recovery spec (`doc/specification/runtime-lifecycle/01-startup-recovery-drain.adoc:43`) does not yet say the retained journal is a fault, the `PM-WF-13` traceability row lacks ADR 109, and `PlanArchiveRecovery.livePlanIds` still answers "no plans" when `plans/` cannot be searched (pre-existing). Kept in the record. Placed 2026-12-15 as PLAN-CL-94 deliverable 3 (no staged plan touched PlanArchiveRecovery; PLAN-CL-92 was launched).
  [keep: open_item — the three store-family minors were delivered by PLAN-CL-94 deliverable 3 (landed 2026-12-17, #1018; `landings/PLAN-CL-94.md`); the leaf found D3 and its tests sound, and the spec and Traceability statements in the diff; kept one pass, then relocated]

- (Open Defects pointer list, retired 2026-12-18) PLAN-CL-04: the generic-catch sweep and the closing minors. — PLAN-CL-04 (#944): the rule on generic catches was removed from CLAUDE.md on 2026-12-17 and PLAN-CL-52 deliverable 5 audited all class (c) sites (ADR 035, #1038); the sweep is moot, the minors stay in `landings/PLAN-CL-04.md`

- (Open Defects pointer list, retired 2026-12-18) PLAN-CL-35: the qualification digest does not bind the harness profile. — PLAN-CL-35 (#917, `12dc07672`): `HarnessProfile` and `EffectiveRole` carry `profileDigest` and `RoleDigests.qualification` binds `profile_digest` (`landings/PLAN-CL-35.md`)

## Relocated from epic.md (handle-open, 2026-12-19)

- (Watches, carried from the predecessor, retired 2026-12-19; operator: "1", handle-open item 9 of 9) A run on a harness other than Claude Code needs the extended verification (R37, old Wa19). — Retired as absorbed: since the closure epic began every runbook lane has run on opencode (`deepseek-v4.1-flash/high`), so the condition holds for every landing, and the three-layer analysis of each landing (a read-only level-3 leaf, the orchestrator's re-read of each major at the merge commit, the corroboration of the review gate, the PR state and the lane's claims) is the verification; each `landings/PLAN-CL-NN.md` states what was and was not checked.
