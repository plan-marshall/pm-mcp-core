# pm-mcp-core closure

epic: pm-mcp-core-closure

> This file is hand-written narrative only. START HERE and the Ordered Queue are generated into `queue-view.md` and nothing generated is pasted here. The ledger files (`status.json`, `queue/*.json`, `resume_anchor.md`) are the machine authority.

> Condensed 2026-12-21: the full narrative of this file is preserved verbatim in `history.md` (generation 2, lines 222-527); each digest entry below cites the range it stands in for. `## Decisions` is carried unchanged.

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


- **Lane and land.** Every emit uses the runbook lane (`/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-NN-<slug>.md`) and a started plan keeps its lane; the ledger is landed before an emit because the lane reads the spec from the main checkout; `parallelization_scope` is 4. (history.md:247-250)
- **Predecessor's last plans landed** (PLAN-V2-03 `d9f4aa11`, -14 #849, -23 #850, -44, -52; 2026-12-11): closed; CL-05, CL-25, CL-32, CL-49 and CL-71 no longer wait on them. history.md:251-251
- **No plan is parked.** PLAN-CL-66 was un-parked on 2026-12-11 (grilling G1); it depends on PLAN-CL-82, which builds the short landings; the unit text of `git.land-unit` stays owed to plan-marshall-mcp. (history.md:252-252)
- **Edge policy** (grilling G4): a plan that only calls a later plan's seam declares a port and tests it with EasyMock; `Depends on:` names only plans whose real behaviour is needed. (history.md:253-253)
- **Wait policy** (grilling pass 2, H1): a wait on a sibling epic's plan holds an emit only where the plan's own code must call the operation or compile against what that plan builds; otherwise the input comes as a value or through a port. Each spec's `Waits outside this epic` line says which kind. (history.md:254-254)
- **Waits on sibling epics that hold an emit** (three left): CL-41 waits on AR-09 D2 (deliverable 2 compiles against `FailureEnvelope`); CL-55 on PV-01's merge-base (`GitBranchSyncStatePrimitive` calls it); CL-56 on AR-11 D2 (deliverable 5 compiles against `BaseResultSource`, grilling pass 3 I5). (history.md:255-258)
- **Waits that do not hold an emit** (value or port; the adapter is reported as owed until the sibling plan lands): CL-12 (PV `ci.pr-observe`); CL-16 (PV-04); CL-19 (PV-02, PV-04); CL-43 (PV-09 trial merge; the checkpoint run is owed to plan-marshall-mcp); CL-44 (AR build map, domain-detect, module graph); CL-47 (PV-01); CL-49 (PV-01, AR-06 D1); CL-54 (AR-09 D1, PV-01); CL-55's other waits (PV-09 D2, PV-02, PV-03); CL-56's other wait (PV-04); CL-57 (AR-07); CL-58 (PV-01 `git.blame`); CL-60 (PV-02); CL-82 (PV-01 to PV-04; PV-09 D4 capture snapshot commit and ref, pass 4 G-7); CL-51 (PV-01 D3 blob read, pass 4 F-2); CL-84 (PV-09 path-limited log and per-file diff; PV-02 to PV-04; PV-01 `git status` through its own port, pass 3 B-9); CL-59 and CL-60 (PV-02 pull request `author`, pass 3 I4; the operator's login already ships as `Identity.login`); CL-83 (AR-09 D1 freshness, AR-11 baseline proof, PV-01: values or own ports, pass 3 E-5); CL-85 (PV-09 diff hunks). (history.md:259-277)

## Decisions

- 2026-12-19 — **The R37 watch is retired as absorbed** (operator: "1", handle-open item 9 of 9; against the recommendation of restating it): the condition (a harness other than Claude Code) holds for every opencode landing and the three-layer analysis is the verification; the entry moved verbatim to `history.md` with a pointer. The R09 watch count was refreshed in the same pass (33 landings). Handle-open items 1 to 9 are all answered: CL-96 D1(b) restore the broad catch; CL-95 D3(d) leave a checked model in use; CL-95 D1(c) no local method before the launcher can refuse the network; CL-46 D6 (1) durable answers; CL-79 D6 row first; CL-23 D6 `WaitSlices`; CL-12 D3 process-local and documented; CL-31 D6 restate and register; R37 retired.

- 2026-12-19 — **CL-31 D6: restate the owed-report claim and register the rest as owed outside** (operator: "1", handle-open item 8 of 9; the recommendation): every claim of the durable owed report is restated to the window the code covers (a stop between the intent write and the journal append); the durable release record and the start entry point that runs `recoverOwed` are not built here; an owed-outside row names the assembly as recipient. Written into deliverable 6 of `PLAN-CL-31` (on main after the next land). Item 9 remains.

- 2026-12-19 — **CL-12 D3: the reported and pending sets stay process-local, documented and tested** (operator: "1", handle-open item 7 of 9; the recommendation): the Javadoc and the guide say for which lifetime the once and never-twice guarantees hold and what a restart loses, and a test over a new instance shows it; the sets are neither handed in nor made durable. Written into deliverable 3 of `PLAN-CL-12` (on main after the next land). Items 8 and 9 remain.

- 2026-12-19 — **CL-23 D6: `WaitSlices` is the one writer of a wait row** (operator: "1", handle-open item 6 of 9; the recommendation, option B): the `build`, `model_job` and `git` waits are recorded through `WaitSlices` like the other reasons and PLAN-CL-26's recorder keeps only the gauges. Written into deliverable 6 and the provenance of `PLAN-CL-23` (on main after the next land). Items 7 to 9 remain.

- 2026-12-19 — **CL-79 D6 (2): row first, no reservation marker** (operator: "1", handle-open item 5 of 9; the recommendation): the queue row is created before the register record is promoted; a crash between the two is resumed by the commit when the row came from the same register record, and a row of another writer is refused with a finding. Written into deliverable 6 of `PLAN-CL-79` (on main after the next land). Items 6 to 9 remain.

- 2026-12-19 — **CL-46 D6 (1): a delivered answer is made durable** (operator: "2", handle-open item 4 of 9; against the recommendation of a restart sweep that closes the suspension): a new strict record keyed by the task, written in the deciding transaction of the delivery, read by `resumable()`; a format change stated under R13 with an ADR. The deliverable, a one-line stub until now, is written out as D6 (a) to (f) (carried-answer key, gate no longer advisory, the scenario-matrix register row included) in `PLAN-CL-46` (on main after the next land); CL-46 stays at 6 deliverables. Items 5 to 9 remain.

- 2026-12-19 — **CL-95 D1(c): no local speech method before the launcher can refuse the network** (operator: "2", handle-open item 3 of 9; against the recommendation of an `off`-by-default method with a consent gap clause): `local` is refused with a named reason code until the launcher option exists; the option is an owed-outside row that lifts the refusal. Written into deliverable 1(c) and the Standing Constraints of `PLAN-CL-95` (on main after the next land); CL-95 has no owed decision left. Items 4 to 9 remain.

- 2026-12-19 — **CL-95 D3(d): a withdrawn `scan_speech_model` leaves a checked model in use** (operator: "1", handle-open item 2 of 9): as the specification says; the local method is not removed on withdrawal. Written into the Standing Constraints of `PLAN-CL-95` (on main after the next land). Items 3 to 9 remain.

- 2026-12-19 — **CL-96 D1(b): restore the broad catch, ADR verdict NECESSARY** (operator: "yes, as proposed", handle-open item 1 of 9): the two `AuditSink.append` catches of `SubprocessJobRunner` are broad again and the catch audit records NECESSARY; `AuditLogSink.append` keeps its lock-transaction faults. Written into the Standing Constraints of `PLAN-CL-96` (on main after the next land). Items 2 to 9 remain.

- 2026-12-18 — **Handle-open: 13 decided by the orchestrator over threshold 70** (cleanup, condense and handle-open pass; the operator's 70 % rule). Defects retired on a positive account: the PLAN-CL-04 pointer (rule removed, ADR 035 audit landed #1038), the PLAN-CL-35 pointer (the digest binds `profile_digest`, #917), the PLAN-CL-90 landing minors (PLAN-CL-94 deliverable 3, #1018), the PLAN-CL-01 landing register finding (PLAN-CL-72 deliverable 5, #1015), the PLAN-CL-18 landing defect (PLAN-CL-19 deliverable 6, #1039; the writer is PLAN-CL-55 deliverable 5); moved to `history.md`. Kept: the PLAN-CL-94 ADR 035 row `JobSettlement.java:229` (still wrong, carried by PLAN-CL-96 deliverable 1(d)); the R09 watch (rewritten with its count). Questions decided: PLAN-CL-74 D6 (settled by PLAN-CL-95 deliverable 4(c); not an open decision), PLAN-CL-94 D4 and PLAN-CL-02 D5 (decided and built, the landing records), PLAN-CL-84 D5 (the reconciliation keeps refusing; the texts that say "skips" are corrected, written into the spec), PLAN-CL-87 D6 (3) (the specification is corrected to what is built; the live read of every store is an owed-outside row), PLAN-CL-31 D8 (the periodic pass measures the store), and the qualification-settings layout (the codec reads and writes `qualification` at the root, as PLAN-CL-13 deliverable 7). Presented to the operator one per turn (confidence at or below 70): PLAN-CL-96 D1(b), PLAN-CL-95 D3(d) and D1(c), PLAN-CL-46 D6 (1), PLAN-CL-79 D6, PLAN-CL-23 D6, PLAN-CL-12 deliverable 3, PLAN-CL-31 D6, and the R37 watch.

- 2026-12-14 — **ZWJ stays refused** (operator: "A", handle-open item 3): `HiddenCharacters` keeps refusing U+200D as `Cf`; the watch item that lists the joined emoji sequence as written unchanged is corrected to "refused", as PLAN-CL-92 deliverable 5 (documentation only). An emoji sequence that must be shown goes in a code block.

- 2026-12-14 — **Chat-epic extraction: wait** (operator: "A", handle-open item 2). The chat plans (PLAN-CL-75, -76 and those that follow them) stay in this epic while PLAN-CL-40, -33 and -43 are unshipped (PLAN-CL-59 shipped 2026-12-18). Follow-up named: re-check the extraction once PLAN-CL-40 and PLAN-CL-59 have shipped.

- 2026-12-14 — **Chat-contract answers of the `ui-improvements` epic go to the owning outline** (operator: "A", handle-open item 1): the three open answers are R07 decisions of PLAN-CL-76 (PLAN-CL-34 points to it), asked at its outline; no new plan, no new deliverable. Follow-up named: send the reply to the sender after that outline.

- 2026-12-14 — **Handle-open: one item decided** (orchestrator, confidence 95 over threshold 70): the carried defect "PLAN-CL-70: the job-root link and the hollow hold of the 287 landing" is retired on its positive account, PLAN-CL-70 merged as #899 (`15c5f178b`); the item is marked in place. No follow-up plan: the landing's own majors were placed in PLAN-CL-92 and PLAN-CL-72 on 2026-12-13. Presented to the operator, one per turn: the three chat-contract answers, the chat-epic extraction, the CL-81 ZWJ question.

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

- **Generic catch rule (operator 2026-12-16, answering the open question of the PLAN-CL-04 and PLAN-CL-27 landings, ADR 035 class (c) against `CLAUDE.md`)**: the rule "never catch or throw generic `Exception`/`RuntimeException`/`Throwable` in production code; a last-resort handler that a specification names carries a `@SuppressWarnings`" is redundant and leaves `CLAUDE.md`. Placed in **PLAN-CL-52 deliverable 5**: the bullet is removed, and each of the 18 class (c) sites of ADR 035 is judged necessary or lazy by reading (lazy ones are narrowed, tests first); the five class (b) `MethodHandle` sites are confirmed only. The landings' "about thirteen" were the sites whose citations did not hold; the audit covers all 18, so they are included. The interpretation (the whole bullet goes, not only its last-resort clause) is mine, about 75% sure; the deliverable's wording states it. **Landed 2026-12-17 (#1038, `2f18acb70`)**: the bullet is gone from `CLAUDE.md` (a two-line removal, mirrored in `.opencode`); the audit narrowed the two `AuditSink.append` sites, one of which the landing analysis judged a regression (PLAN-CL-96 deliverable 1).
- 2026-12-21 — **Handle-open (threshold 70).** One read-only leaf re-checked every Open Defects and Watches entry against the carrier plans' landing records and the merged code. Closed on a positive account (re-read by the orchestrator for the ArchConstraintRecurrence and ResumabilityStage claims): PLAN-CL-06, -70, -20, -14, -03, -31 and -67; PLAN-CL-93, -94 and -52 closed with an owed-outside residue; 14 more entries re-marked to their true remaining carrier (PLAN-CL-81 to CL-85 D4, PLAN-CL-58 to CL-41 D6, PLAN-CL-24 to CL-99 D1, PLAN-CL-64 and -63 to CL-66 D3, PLAN-CL-26 and -74 owed outside). Nine questions at or below the threshold go to the operator one per turn in plain text: the PLAN-CL-68 match key (rule alone, or component and rule; the code, ADR 134 and `store-schemas/10` say rule alone, spec D5 says component and rule; recommended: amend the spec, 65), `store_tampered` scope (55), the `pm-workflow` networknt test dependency (60), the consequence-class behaviour test (60), the raw-text hash keys of `AddedLinesStep` (60), the call-site history schema and the Done-when pin sweep, the PLAN-CL-89 mixed refusal (55), the providers leads (50), the unbuilt CL-98 D4 clauses (65).

## Open Defects


- **Pointer list, "None owned here yet"** (history.md:352-356): PLAN-CL-70 (job-root link, hollow hold) retired 2026-12-14, closed by #899, residue in PLAN-CL-92 and -72; PLAN-CL-73 (job record egress, proxy caller) closed 2026-12-18, #1061, residue in PLAN-CL-95 D7-D8, identity marks D6-D8 moved to PLAN-CL-97; PLAN-CL-53 (ProtectedPaths no caller) closed 2026-12-17, #1036, its residue (path equal to a protected directory, no lexical normalisation, bounded facts, ADR overclaim) carried by PLAN-CL-47 D6.
  [keep: open_item — only PLAN-CL-53 residue remains, carried by PLAN-CL-47 D6; the PLAN-CL-70 residue is fixed and the PLAN-CL-73 residue is PLAN-CL-98 and the CL-98 entry below (re-marked 2026-12-21 handle-open)]
- **PLAN-CL-93 landing** (2026-12-16): four majors, M4 (`MachineConfigurationCodec.providers()` makes the whole `machine-config.json` unreadable for a key naming no effective record), M2 (`PM-WATCH-EXT-45`/`-47` deleted without their guards built; `ConfigHash` digest and `EffectiveConfiguration.catalogues` have no caller), M3 (`ProviderCatalogue.checkIntegrations` has no caller), M1 (home of the integrations check unsettled). Placed: M2 in PLAN-CL-54 D6; M4 in PLAN-CL-74 D6 (landed defective: an unrelated machine write deletes a skipped provider key, carried by PLAN-CL-95 D4); M1/M3 in PLAN-CL-74 D7 (landed #1032) with wiring owed to plan-marshall-mcp. (history.md:357-358)
  [keep: owed_outside — M4, M2 and M1/M3 are fixed or settled in the merged code (`MachineConfigurationCodec.java:719-733` copies the raw providers span; `PM-WATCH-EXT-45`/`-47` restored; checked 2026-12-21 handle-open); owed to plan-marshall-mcp: the callers of the `ConfigHash` digest, `EffectiveConfiguration.catalogues` and `ProviderCatalogue.checkIntegrations`]
- **PLAN-CL-15 landing** (2026-12-12): `ProjectRecovery.OPTIONAL_STEPS` lets the plan-archive step be left out, so crash-cut plans stay un-archived until the assembly passes `PlanArchiveRecoveryStep`; a chosen trade (R16 point 2). (history.md:359-360)
  [keep: owed_outside — owed to plan-marshall-mcp]
- PLAN-CL-07 landing minors: closed (both majors fixed by PLAN-CL-89, #901; relocation pointer to history.md). (history.md:361-362)
  > ↪ Archived to history.md § "Open Defects" — the subject is settled: both majors fixed by PLAN-CL-89, #901; relocation pointer to history.md
- **Chat-contract gaps from the `ui-improvements` epic** (2026-12-12): three answers (follow-up entry, setup-run chat subject, draft/review wire address) decided 2026-12-14 as R07 decisions of PLAN-CL-76 and answered in the specifications 2026-12-15; built by PLAN-CL-76 D5(c) and D2(c) and PLAN-CL-59 D2(b) (landed #1053); reply to the sender still owed. (history.md:363-370)
  [keep: open_item — closes when PLAN-CL-76 D2(c) and D5(c) land]
- PLAN-CL-06 landing: closed (ADR `core-store/101` reads the decoded record id and the fold refuses a duplicate `message_id`, PLAN-CL-91 D1/D2; checked 2026-12-21 handle-open). (history.md § Open Defects, generation 2)
  > ↪ Archived to history.md § "Open Defects" — the subject is settled: ADR `core-store/101` reads the decoded record id and the fold refuses a duplicate `message_id`, PLAN-CL-91 D1/D2; checked 2026-12-21 handle-open
- **PLAN-CL-81 landing** (2026-12-13): four majors: `LandingStore.find`/`contains` fail-open on a corrupt line (PLAN-CL-91 D3); `MailboxDelivery.originRefusal` skips the epic-ownership gate (PLAN-CL-91 D4); ADR `core-store/101` calls `PM-WATCH-STORE-32` deleted (PLAN-CL-91 D1); closed envelope omits `size_before_fix`/`size_at_landing` (PLAN-CL-85 D4). ZWJ stays refused (PLAN-CL-92 D5). (history.md:377-383)
  [keep: open_item — three of four majors fixed in the merged code (`LandingStore.java:85-140`, `MailboxDelivery.java:298-326`, ADR 101); only the closed envelope without `size_before_fix`/`size_at_landing` remains, PLAN-CL-85 D4; ZWJ stays refused (re-marked 2026-12-21 handle-open)]
- PLAN-CL-70 landing: closed (`ResumabilityStage.java:285-312` measures the stale form as `continued()`; tests and Javadoc repaired by PLAN-CL-92 D1-D3 and PLAN-CL-72 D6; checked 2026-12-21 handle-open). (history.md § Open Defects, generation 2)
  > ↪ Archived to history.md § "Open Defects" — the subject is settled: `ResumabilityStage.java:285-312` measures the stale form as `continued()`; tests and Javadoc repaired by PLAN-CL-92 D1-D3 and PLAN-CL-72 D6; checked 2026-12-21 handle-open
- **PLAN-CL-89 landing** (2026-12-13): one minor: a mixed refusal answers `surface_overlap` with both kinds in one list (`EpicStagingCheck.java:97-103`); may become a deliverable of PLAN-CL-08 or -10. (history.md:390-391)
  [keep: open_item — the contract is read by PLAN-CL-08, -10 and -11]
- PLAN-CL-90 landing minors: closed (delivered by PLAN-CL-94 D3, #1018; relocation pointer). (history.md:392-393)
  > ↪ Archived to history.md § "Open Defects" — the subject is settled: delivered by PLAN-CL-94 D3, #1018; relocation pointer
- PLAN-CL-20 landing: closed (`HoldReleasedReportTest.java:117-143` asserts subject, body and `created_at`; owed-report claim restated by PLAN-CL-31 D6; checked 2026-12-21 handle-open). (history.md § Open Defects, generation 2)
  > ↪ Archived to history.md § "Open Defects" — the subject is settled: `HoldReleasedReportTest.java:117-143` asserts subject, body and `created_at`; owed-report claim restated by PLAN-CL-31 D6; checked 2026-12-21 handle-open
- PLAN-CL-14 landing: closed (`PlanActivityActs.java:189-216` maps `EndResult.Refused`; `MergeSection.java:37-38` has an explicit state set; `StoredScopeIntegrityHold.java:75-84` fails closed; checked 2026-12-21 handle-open). (history.md § Open Defects, generation 2)
  > ↪ Archived to history.md § "Open Defects" — the subject is settled: `PlanActivityActs.java:189-216` maps `EndResult.Refused`; `MergeSection.java:37-38` has an explicit state set; `StoredScopeIntegrityHold.java:75-84` fails closed; checked 2026-12-21 handle-open
- PLAN-CL-03 landing: closed (`GeneratedBuilderContractTest` runs a second pass with every boolean set true, so a dropped setter is caught, PLAN-CL-92 D4; checked 2026-12-21 handle-open). (history.md § Open Defects, generation 2)
  > ↪ Archived to history.md § "Open Defects" — the subject is settled: `GeneratedBuilderContractTest` runs a second pass with every boolean set true, so a dropped setter is caught, PLAN-CL-92 D4; checked 2026-12-21 handle-open
- **PLAN-CL-26 landing** (2026-12-13): two majors: the runtime wait recorder has no production caller, `restoreGauges` has no durable source. Carried by PLAN-CL-23 D6 (one design decision at outline). (history.md:400-404)
  [keep: owed_outside — `WaitSlices` is the sole wait-row writer but no main code constructs it, sets `Ports.waits` or calls `MetricsRecorder.restore()`: assembly wiring owed to plan-marshall-mcp; the "fails at `820d9a5c`" Done-when pin awaits the operator (re-marked 2026-12-21 handle-open)]
- PLAN-CL-01 landing register major: closed (repaired by PLAN-CL-72 D5, #1015; relocation pointer). (history.md:405-406)
  > ↪ Archived to history.md § "Open Defects" — the subject is settled: repaired by PLAN-CL-72 D5, #1015; relocation pointer
- **PLAN-CL-11, -17, -72 landings** (2026-12-17): seven majors: review commit stale-item guard and write order (PLAN-CL-79 D6); PLAN-CL-72 delivered answers process-local (PLAN-CL-46 D6) and relay token in argv (PLAN-CL-79 D7); PLAN-CL-17 accept-edit majors landed in PLAN-CL-19 D5 (#1039). Unplaced: `store_tampered` raised only by startup recovery (`13-leases-integrity-testing.adoc:42`), awaiting the operator. (history.md:408-413)
  [keep: open_item — carriers: PLAN-CL-79 D6/D7 (review commit guard, relay token out of argv) and PLAN-CL-48 D4 (answer survives restart); the PLAN-CL-17 accept-edit majors are fixed; `store_tampered` raised only by recovery and per-act verification awaits the operator (re-marked 2026-12-21 handle-open)]
- **PLAN-CL-94 landing** (2026-12-17): no major; ADR 035 line numbers now agree except `JobSettlement.java:229` (catch at `:256`), carried by PLAN-CL-96 D1(d); `PlanSettingsChange.Validation.lane` nullable (assembly's, owed). (history.md:415-416)
  [keep: owed_outside — ADR 035 now cites `JobSettlement.java:274`, the catch (checked 2026-12-21 handle-open); `PlanSettingsChange.Validation.lane` nullable stays owed to the assembly]
- **PLAN-CL-74 landing** (2026-12-17): four blockers and seven majors (library with no entry point, unusable local speech path, `deliverables_done=3` of 7). Carried by PLAN-CL-95; the `transcribe` row of `doc/plans/README.adoc` reads `done` until then. (history.md:417-419)
  [keep: owed_outside — PLAN-CL-98 built the in-repo remainder; owed: a production caller of the speech engine, the real `pm-exec`/`whisper.cpp` run, the launcher network option (pm-mcp-clients) and `POST /api/v1/transcriptions` (plan-marshall-mcp) (re-marked 2026-12-21 handle-open)]
- PLAN-CL-18 landing: closed (leftovers built by PLAN-CL-19 D6, #1039; writer of the CI-wait record is PLAN-CL-55 D5; relocation pointer). (history.md:421-422)
  > ↪ Archived to history.md § "Open Defects" — the subject is settled: leftovers built by PLAN-CL-19 D6, #1039; writer of the CI-wait record is PLAN-CL-55 D5; relocation pointer
- **PLAN-CL-53 landing** (2026-12-17): one major (a path equal to a protected directory is not matched, `ProtectedPaths.java:217-228`) plus minors and two refuted claims; placed in PLAN-CL-47 D6. (history.md:424-425)
  [keep: open_item — carried by PLAN-CL-47 D6 until it lands]
- **PLAN-CL-02 landing** (2026-12-17): no major; residue (stale register row, drift pin, untested surrogate guard, ADR 025 count) placed in PLAN-CL-95 D6; `SurfaceBound.derive` caller owed to plan-marshall-mcp. (history.md:427-428)
  [keep: open_item]
- **PLAN-CL-52 landing** (2026-12-17): four majors (narrowed `AuditSink.append` catches lose `git_metadata_changed`; `FindingCodec` writes `finding_type: null`; `MutationStep` 4096-char cap; ADR 035 `:229` row); mutation wiring built and registered nowhere. Placed in PLAN-CL-96 (one owed decision: restore the broad catch). (history.md:430-431)
  [keep: owed_outside — `FindingCodec.java:171-173` writes `finding_type` only when set and the broad catch is restored (PLAN-CL-96 D1/D3; checked 2026-12-21 handle-open); the `MutationStep` wiring is registered nowhere and is owed to the assembly]
- **PLAN-CL-57 landing** (2026-12-18): D6 consequence class is a label, D4 is two unused constants, duplicate ADR `workflow-finalize/006`, step edges in `AddedLinesStep`. Placed in PLAN-CL-96 D5. (history.md:433-434)
  [keep: open_item — sanity wiring owed outside]
- **PLAN-CL-19 landing** (2026-12-18): weak tests (`untouchedHoldCallsNoPort`, `acceptEditDeletedStoreRefuses`), port failure answered `store_unreadable`, stale detail-type text. Placed in PLAN-CL-24 D5. (history.md:436-437)
  [keep: open_item]
- **PLAN-CL-59 landing** (2026-12-18): D6 pin cannot catch a rebaselined digest, thin D1 test, no register row for three port adapters, `ForgeUrl` drops `:443`. Placed in PLAN-CL-13 D6; the `QualificationSettingsCodec` layout question was later decided (codec reads and writes `qualification` at the root, history.md:299). (history.md:439-440)
  [keep: open_item — carried by PLAN-CL-13 D6]
- **PLAN-CL-58 landing** (2026-12-18): `SecurityCalibration.effectiveEvidenceLevel` filter hole (`:274`), fail-open blame (`SecurityGuardRemoved`), held-row miscount. Placed in PLAN-CL-96 D6; caller, adapter and `finalize.pmwf` declaration owed outside. (history.md:442-443)
  [keep: open_item — only the evidence binding remains (`SecurityCalibration.java:274`), PLAN-CL-41 D6; the filter hole, fail-open blame and held-row miscount landed in PLAN-CL-96 D6; caller, adapter and `finalize.pmwf` declaration owed outside (re-marked 2026-12-21 handle-open)]
- **PLAN-CL-73 landing** (2026-12-18): majors: read-set flip with empty deny list, `BuildEgress.failureEnvelope()` without caller or register row, untested supervisor close paths, R13 unreadable records. Carried by PLAN-CL-95 D7/D8; identity marks in PLAN-CL-97. (history.md:445-446)
  [keep: open_item — wiring and `--listed-read` handling owed outside]
- **PLAN-CL-32 landing** (2026-12-18): one major (ADR `core-store/126`/`127` exist twice) and minors; carried by PLAN-CL-43 D6/D7. (history.md:448-449)
  [keep: open_item — wiring and promotion window owed to plan-marshall-mcp]
- **PLAN-CL-78 landing** (2026-12-18): two security majors in the stored reply (`ChatReply.flushMasked` stores a secret prefix; multi-line quoted credential not masked) plus more majors; carried by PLAN-CL-80 D5/D6. (history.md:451-452)
  [keep: open_item — worker-pump and stop wiring owed outside]
- **PLAN-CL-62 landing** (2026-12-18): INV-EXEC-2, INV-FIN-4 and recipe applicability return early when the call graph lacks execute/finalize; `RecipeRegistry` checks only the last path component for a symlink. Carried by PLAN-CL-63 D6. (history.md:454-455)
  [keep: open_item — assembly wiring owed outside]
- **PLAN-CL-33 landing** (2026-12-19): minors only (late option bound check, tests that cannot fail, `ReadBack.act(CONFIRM)` drops a condition); carried by PLAN-CL-34 D4. (history.md:457-458)
  [keep: open_item — assembly wiring owed outside]
- **PLAN-CL-97 landing** (2026-12-19): three majors (archived-pair reuse and uniqueness borne by nothing, `restoreArchived` a second spelling, no production caller); carried by PLAN-CL-13 D8 (constructor removal also PLAN-CL-95 D5(e)). (history.md:460-461)
  [keep: open_item — carried by PLAN-CL-13 D8; the second `ProjectEnrolment` constructor is gone (PLAN-CL-98 D3); wiring owed outside (re-marked 2026-12-21 handle-open)]
- **PLAN-CL-84 landing** (2026-12-19): three majors and one unmet clause (ledger-write guard rests on caller convention; same-head landing enforced at record level only); carried by PLAN-CL-82 D6. (history.md:463-464)
  [keep: open_item — wiring owed outside]
- **PLAN-CL-54 landing** (2026-12-19): one major (`skip_basis` record not written from a decision; two parallel `SkipBasis` types) plus two unbuilt D2 clauses; carried by PLAN-CL-55 D6. (history.md:466-467)
  [keep: open_item — evaluator wiring owed outside]
- **Leads from the finished epic pm-mcp-core-providers** (2026-12-19): environment leads (`pm-runtime` branch coverage 0.79 on lane hosts, `EpicWorktreeTest.deletedWorktreeRecreated` fails on one host), provider minors, owed-outside items; not placed in a plan. (history.md:469-470)
  [keep: open_item — wait for the operator or a providers follow-up]
- **PLAN-CL-96 landing** (2026-12-19, #1098): D6 evidence binding cosmetic (`SecurityCalibration.java:274`) placed as PLAN-CL-41 D6; D2 literal schema test needs a `pm-workflow` test dependency (operator's word); D5 consequence-class test and two raw-text keys unplaced. (history.md:471-472)
  [keep: open_item]
- **PLAN-CL-23 landing** (2026-12-19, #1101): unstable timeline cursor and missing Traceability (placed as PLAN-CL-24 D6/D7); `work.waits` not live (assembly wiring owed); call-site conflation and the `820d9a5c` Done-when pin await the operator. (history.md:473-474)
  [keep: open_item]
- PLAN-CL-31 landing: closed (ADR `runtime-start/034` and the reopen rule of PLAN-CL-24 D8 shipped; checked 2026-12-21 handle-open). (history.md § Open Defects, generation 2)
  > ↪ Archived to history.md § "Open Defects" — the subject is settled: ADR `runtime-start/034` and the reopen rule of PLAN-CL-24 D8 shipped; checked 2026-12-21 handle-open
- **PLAN-CL-34 landing** (2026-12-20, #1106): `answered_differently` has no production trigger and the `later()` test cannot fail; placed as PLAN-CL-37 D6. (history.md:477-478)
  [keep: open_item]
- **PLAN-CL-42 landing** (2026-12-20, #1112): `PM-WATCH-PHASE-68` deleted without a test; `LaneRouter` and four siblings have no caller or register row; placed as PLAN-CL-82 D7. (history.md:479-480)
  [keep: open_item]
- **PLAN-CL-63 landing** (2026-12-20, #1110): minors for PLAN-CL-64 (self-referential directory check, name canonicalisation, no `place` size bound). (history.md:481-482)
  [keep: open_item — PLAN-CL-64 shipped without taking these; the size bound is PLAN-CL-66 D3; the self-referential directory check (`UnitNames.java:205-214`) and name canonicalisation wait for the next plan on the unit-name code (re-marked 2026-12-21 handle-open)]
- **PLAN-CL-24 landing** (2026-12-20, #1118): seven majors (hash-tie timeline sequence, offset cursor, `RunningWork` ignores `InFlightLandingStatePort`, `NeedsOperator.summarize` ignores scope, `ScopeEventStream` not thread-safe, unregistered wiring); placed as PLAN-CL-98 D6-D8. (history.md:483-484)
  [keep: open_item — the hash-tie sequence is fixed (PLAN-CL-98 D6); the remaining majors are PLAN-CL-99 D1; minors wait for the next plan on the overview code (re-marked 2026-12-21 handle-open)]
- **PLAN-CL-95 landing** (2026-12-20, #1117): merged with `deliverables_done=0` of 8; majors (stderr file never removed, no total deadline, second `ProjectEnrolment` constructor). Placed as PLAN-CL-98 D1-D5; real `whisper.cpp` run owed outside. (history.md:485-486)
  [keep: open_item]
- **PLAN-CL-64 landing** (2026-12-20, #1121): `UnitValidation.validate` has no byte check while loaders refuse a file above `MAX_UNIT_FILE_BYTES`; PLAN-CL-66 D3. (history.md:487-488)
  [keep: open_item — the unit-file size cap is PLAN-CL-66 D3; two minors unplaced (catalogue digest ignores bodies; the hand-written-doubles baseline gains `DesignerFixtures#MessageOutcome#1`) (re-marked 2026-12-21 handle-open)]
- PLAN-CL-67 landing: closed (`ArchConstraintRecurrence.java:251-255` matches `ACTIVE` or `UPSTREAM_PENDING` by normalised rule, PLAN-CL-68 D5; the match key itself is the operator question under PLAN-CL-68; checked 2026-12-21 handle-open). (history.md § Open Defects, generation 2)
  > ↪ Archived to history.md § "Open Defects" — the subject is settled: `ArchConstraintRecurrence.java:251-255` matches `ACTIVE` or `UPSTREAM_PENDING` by normalised rule, PLAN-CL-68 D5; the match key itself is the operator question under PLAN-CL-68; checked 2026-12-21 handle-open
- **PLAN-CL-46 landing** (2026-12-20, #1125): two majors (`TaskProtocol` fallback deletes the durable delivered-answer sidecar; `EnvelopeEntity.offTrack` reports before commit); PLAN-CL-48 D4/D5 (waits on PLAN-CL-47). (history.md:491-492)
  [keep: open_item]
- **PLAN-CL-37 landing** (2026-12-21, #1129): two majors (`AdjudicationRecord.planQuestion` false `answered_differently` corrections; `NoneFitsAndLater.recordOutcome` no caller); PLAN-CL-38 D5. (history.md:493-494)
  [keep: open_item — wiring waits for the adjudication unit]
- **PLAN-CL-98 landing** (2026-12-21, #1130): two majors (workspace setup count multiplied by plans; `RunningWorkTest.pausedPlanAddsNoItem` calls no production code) plus the `ScopeEventStream.resume()` burn, in PLAN-CL-99 D1; unbuilt D4 clauses unplaced. (history.md:495-496)
  [keep: open_item]
- **PLAN-CL-68 landing** (2026-12-21, #1132): no major; ten minors, among them `ArchConstraintRecurrence.matches` keying on the rule alone. (history.md:497-498)
  [keep: open_item — the match key needs the operator's call]
- **PLAN-CL-56 landing** (2026-12-21, #1133 at `2e4b02acc`): no blocker; all five deliverables shipped as libraries (no production caller, the assembly's). One major: the operator-path matcher in `BarrierEvaluator` (`:431-443`, `:455-567`) needs a whole-path match, so a directory-form operator path never matches and the barrier passes instead of `pass_hand_back`; the translator is tested for `**` only; placed as PLAN-CL-55 D7 (CL-55 now at 7). Minors in the record, among them m15: the quality gate rewrote the import order of 291 files (a doubled blank line, `lombok` ahead of project imports) against the order `main` had; watch whether the next gate run flips it back. (`landings/PLAN-CL-56.md`)
  [keep: open_item — the major is PLAN-CL-55 deliverable 7; the minors wait for the plan that wires the barrier; watch the import-order rewrite when PLAN-CL-38, -99 and -41 land]

## Watches


- **Acceptance of unenforced egress** (`accept_unenforced_egress` consent, admission check, runtime-status line) waits on pm-mcp-clients `exec-hardening`; re-check when that package lands, then it becomes a staged-plan deliverable. (history.md:502-502)
- **`DecoyPlacement` recovery manifest in `java.io.tmpdir`** (`DecoyPlacement.java:256`): operator deferral of 2026-12-10 stands, re-checked 2026-12-13. (history.md:503-504)
  [keep: open_item — until the operator reopens it]
- **Operator decisions owed before emit:** none owed at present (Micrometer seam, PLAN-CL-36 codec form, PLAN-V2-297 items answered). (history.md:505-508)
  [keep: open_item — open operator forks of 2026-12-21 handle-open: the CL-68 match key, `store_tampered` scope, the `pm-workflow` networknt test dependency, the consequence-class test, the raw-text hash keys, the call-site history schema and Done-when pin sweep, the PLAN-CL-89 mixed refusal, the providers leads, the unbuilt CL-98 D4 clauses; each is put to the operator one per turn]
- **Carried from the predecessor** (2026-12-11): ADR 011 ignores `java:S4449` (R35), re-check when a plan touches Sonar exclusions; R37 retired as absorbed (relocated); `/tmp` inode exhaustion and the Claude Code assumption (R65); recurring `unknown` landing keys `total_tokens`/`plugin_version`, 33 landings counted 2026-12-19, a plan-marshall defect; compiled-defaults table homed in PLAN-CL-86 (operator reviews at its outline); PLAN-V2-260 symlink lead, keep watching. (history.md:510-518)
  [keep: open_item — owned here from 2026-12-11; the compiled-defaults table now lives in PLAN-CL-13 D6/D7 (PLAN-CL-86 shipped) (re-marked 2026-12-21 handle-open)]
- **From the first closure wave** (2026-12-12): `title` scope rule open (re-check at PLAN-CL-09/-13/-24 outlines); PLAN-CL-45 package gaps (settle at PLAN-CL-44 and -46 outlines); test-strength minors of PLAN-CL-05/-22; driven crash tests skip as root; declared surfaces under-state fixture rewrites after `WorkflowStatus` changes (CL-41, -42, -54, -43, -83 read the merged tree first). (history.md:519-525)
  [keep: open_item — carried by the live plans PLAN-CL-13 and PLAN-CL-44; PLAN-CL-09, -24, -32, -40 and -46 shipped (re-marked 2026-12-21 handle-open)]
- PLAN-V2-52 operator questions: closed (answered in the grilling pass, G13/G14 and PM-WATCH-CLIENT-1/-2; relocation pointer). (history.md:526-527)
  > ↪ Archived to history.md § "Watches" — the subject is settled: answered in the grilling pass, G13/G14 and PM-WATCH-CLIENT-1/-2; relocation pointer

<!-- condensed: history.md -->
