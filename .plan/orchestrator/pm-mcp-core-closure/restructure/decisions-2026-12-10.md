# Delegated decisions of 2026-12-10

The operator: "yes. DEcide all where you are more than 70% confident" (after the PLAN-CL-03 question). Each decision is written into its spec's Standing Constraints. The questions under 70 % are put to the operator one at a time.

- PLAN-CL-03: (operator answer "yes") the plan runs its four deliverables; the six side items of PLAN-V2-297 are closed as "keep as is": the three copies stay (ADR 034), the Proxy of the generated check is part of the check and not a test double, the doubles scan is not widened, the scan tests keep their own parsers, the `pm-runtime:tests` includes and the `*IT` classes on `TestBases` stay. They go into `closing-register.md` as accepted. The outline does not ask again.
- PLAN-CL-01: the owed-outside register lives in `doc/plans/owed-outside.adoc` (~90 %).
- PLAN-CL-04: no standing scan guard for generic catches is added; the OpenRewrite recipe and Sonar S1181 suffice (~75 %). A `~user` include counts as unresolvable (~75 %).
- PLAN-CL-05: the store uses an absent-check under the epic lock (ADR core-store/094-096), not `CREATE_NEW` (~80 %). No status is cut without a located decision: the plan builds the statuses the specification and schema name at the head of `main` (`parked` and `split` included), and reports the 2026-10-29 cut as unlocated (~75 %).
- PLAN-CL-06: a processed message is annotated in the narrowest reading recorded on 2026-10-29 (~75 %). The left-out items are owned by PLAN-CL-81 and PLAN-CL-84.
- PLAN-CL-09: the completion review is recorded as a member of the epic header (`epic.schema.json`), changing the file set by that schema, its record and codec and their parity test (~70 %).
- PLAN-CL-10: the claim-section grammar is the one the orchestrator's own spec parser reads today; the plan writes it into the specification as the stated grammar and builds the parser to it (~70 %).
- PLAN-CL-11: the trust mark is derived from the item's `origin`, with no new schema member (~75 %); "new" in the count of new findings means opened after the last committed disposition (~75 %).
- PLAN-CL-13: the act's record and gate live in `pm-core`, the sequencing in `pm-runtime`, and the epic transition is an injected port (~80 %).
- PLAN-CL-24: the machine-wide needs-operator list is the assembly's (owed to plan-marshall-mcp, R24); this plan builds the machine summary only (~75 %).
- PLAN-CL-29: the split of the old PLAN-V2-74 D4 stands: the settings resolver and the `unenrolled_at` writer here, the due check in PLAN-CL-31 (~85 %).
- PLAN-CL-32: the writer covers the epic scope as well as the plan, entry and setup scopes (~70 %).
- PLAN-CL-35: an old qualification record without `profile_digest` reads as stale (re-qualification due), not as refused (~75 %).
- PLAN-CL-40: `FindingPhase` admits the sanity-check phase, because the sanity check reports its items as findings (~70 %).
- PLAN-CL-45: the Phase 5 remainder is PLAN-CL-83 (staged 2026-12-10); no further package question.
- PLAN-CL-47: the task snapshot is the digest set of the task's declared paths, read as the plan builds it; the outline cites the specification sentence it rests on or reports the gap (~70 %).
- PLAN-CL-75: the chat and turn records get a new store-schemas part with the next free number; PLAN-CL-78 and PLAN-CL-80 extend it (~80 %).
- PLAN-CL-82: the validator stays in this plan (deliverables 4 and 5); it is not split out (~70 %).
- PLAN-PV-06: the GitHub App permission list of the specification (`01-provider-credentials.adoc`) gains `security_events: read`, corrected by this plan, because the code-scanning reads need it (~85 %).
- PLAN-PV-08: `GhCommands` mirrors the whole of `GlabCommands`, not only the code-scanning reads (PM-EXEC-5, module structure) (~75 %).
- PLAN-PV-05: the Forgejo finalize operations and granted reads are PLAN-PV-08's; this plan stays at the CI half the package's Done When asks for.
- PLAN-AR-01: the axis interfaces stay unsealed until PLAN-AR-06 seals `EdgeDerivationAxis` with its permitted classes (~75 %).
- PLAN-AR-05: the residue threshold is a pinned constant, not a stored member of the timings store (~75 %).
- PLAN-AR-07: the `narrative` leg takes its matches from the caller; the plan builds no matching rule of its own (~70 %).

## Operator answers of 2026-12-11

- PLAN-PV-05 (answer "1" = option A): Forgejo pull-request reviews stay out of the findings contract; accepted in `closing-register.md`. The package is retired by deliverable 4 with the findings half recorded as not built.
- PLAN-CL-28 (answer "D", 2026-12-11): the registry credential and the form of a release stay open until the runtime's first usage, then are checked again. The plan leaves the closure epic (row transferred and archived) into the project's milestone planning as a separate open issue; the documentation change is owed (closing-register.md, Blocked outside).
- PLAN-CL-08 / PLAN-CL-05 (answer "A", 2026-12-11): the admission order is a stored `position`; PLAN-CL-05 adds it to `queue-row.schema.json` (required integer, unique per epic, staged last), PLAN-CL-08 admits in `position` order, PLAN-CL-10 writes it at the commit and rewrites it on an applied reorder; the _Staging Order_ sentence of the specification stays.
- Documentation PR #237 (CL-28 deferral) merged as c7f4686 on the operator's word.
- PLAN-CL-08 (open question 4, 2026-12-11): a start takes no model slot; `parallelization_scope` is load balancing and overlap limiting, obeyed with no model reasoning; PM-WF-15 is corrected by CL-08 in the documentation repository and DISP-59 deleted.
- PLAN-CL-08 (open question 4b, answer "A"): with the scope full, _Next plan_ starts the next row once on the operator's confirmation; the scope stays unchanged, the extra plan counts toward it, the overlap limit still applies; CL-08 corrects `model-work/08` § Epic Actions and § Server-Started Plans.
- PLAN-AR-08 (open question 5, settled by the orchestrator over 90 %, not asked): the owner of `derived-facts.json` is decided by the specification (`store-schemas/09`: per-project cache store) and the code (`DerivedFactStore`, old PLAN-V2-05, operator decision 12 of 18); `module_discovery` is written by the module discovery (old PLAN-V2-14, running). The old question rested on a claim the re-grounding contradicted. The V2-14 landing analysis checks the write.
- PLAN-CL-06 (open question 6, delegated, ~75 %): the `rules` bound is 512; the schema follows the submit `submit:register_item` (`model-work/08:248`), because a rule may name a path and paths are bounded at 512 (`:164`).

## Operator answers of 2026-12-11 (grilling pass over all 83 specs; operator: "apply all as proposed")

Questions put to the operator, each answered with the recommendation:

- G1 PLAN-CL-66: un-parked to `staged`. Depends on PLAN-CL-64 and PLAN-CL-82; cut to its D2 (which unit is in force) plus the unit-specific glue CL-82 does not cover. Its D1 (change set per variant) and D3 (the `landing_failed` hold) are CL-82 D1/D2's and leave CL-66. The unit text of `git.land-unit` stays owed outside (plan-marshall-mcp).
- G2 The fix balance (`net_worse`, `fix_balance[]`, PM-WATCH-PHASE-116) is built: new PLAN-CL-85 (WS-05), depending on PLAN-CL-21 and PLAN-CL-41, waiting outside on PLAN-PV-09 (diff hunks). Closing-register entry closed as "folded into PLAN-CL-85".
- G3 New PLAN-PV-09 in pm-mcp-core-providers (WS-01 git-contract): trial merge (for CL-43 D2), diff hunks between two revisions (for CL-85), path-limited log of unpushed commits (for CL-84). No dependency.
- G4 Edge policy: a plan that only calls another plan's seam declares a port and tests it with EasyMock, no hard `Depends on:` edge; hard edges stay where the real behaviour is needed. Applied: CL-82 → CL-55, CL-09 → CL-84 and CL-48 → CL-44 become ports; CL-13 → CL-82 becomes a hard edge.
- G5 PLAN-CL-47: the task snapshot is the digest set of the paths changed in the worktree since the base (revises the delegated decision of 2026-12-10 "declared paths").
- G6 Chat: a new proposal replaces the open one (CL-78 D4's reading); CL-77 D1 is aligned. The outline verifies against State Catalogue `chat.read-back`.
- G7 `after_chat`: PLAN-CL-32 writes the shipped boolean and keeps the schema byte-stable; PLAN-CL-79 D5 changes it to `chat_id`+`turn_id`.
- G8 PLAN-CL-25: the adapter carries the edge-label text, the client places it.
- G9 PLAN-CL-10: `section_too_large` stays at more than six deliverables (the product's rule; five is this epic's working cap).
- G10 PLAN-CL-06: no `task` member in the register item (the specification statement is corrected); the drop reason is a new optional member.
- G11 The park of milestones 10 and 12 (2026-11-10) is lifted as of 2026-12-10, by the creation of this epic.
- G12 Outline defaults accepted: CL-81 (`resume_anchor.md` holds D5's sections; `outbox:send` not offered under linkage `indeterminate`; envelope members an open object recorded as a specification gap); CL-32 (copied ids are kept, the scope counter continues after the highest); CL-53 (harness rows compiled into the matcher, pinned by a test against the table text); CL-19 (a new overdue detector class; the acts `observe_now` and `cancel_run` are CL-19's).
- G13 A literal `{{` in a template: reserved and refused, no escape; one sentence in `02-placeholders.adoc` and one test (PLAN-CL-02 D4).
- G14 `tools.idioms`: the span form `{{#idiom:<name>}}canonical text{{/idiom}}` (rewrite → replacement, preserve → span text, omit → nothing), built like the technique markers; a new deliverable of PLAN-CL-71.
- G15 The configuration model (effective-configuration resolver, compiled-defaults table, `config_hash`; roadmap Milestone 6 `pm://project/config`): new PLAN-CL-86 (WS-04). The table's values are taken from the owners' current constants, none invented; the operator reviews the table at the outline. Until it lands, CL-08 and CL-29 read their defaults from the owners.

Settled by the orchestrator (over 90 %, or placement under the leftovers rule), not asked:

- Stale text: every "owed (R07)" line an answer exists for is deleted; the "still running" waits on PLAN-V2-03/14/23/44/52 are re-grounded (all five landed); `plan-register.md` follows each spec's `Depends on:`; `epic.md` watches for CL-36 and PLAN-V2-297 removed; the compiled-defaults watch is relabelled (not R13: the open defect "Remainder of the commit unit", 2026-10-29).
- Single owners: `EpicHeaderStore.update` → CL-05 D4; `pause` → CL-14, `outline_review_revisions` → CL-42, the other five status members → CL-22; support per option → CL-37 (out of CL-33 D5); the land lane's `actions=[retry]` rule → CL-40, CL-41 tests exhaustion; `HiddenCharacters` → CL-81 (`core/text/`), consumed by CL-57; the lesson claim write and recovery in create-scope → CL-82 D3, CL-60 D4 keeps the refusal states and the end of the claim.
- Leftovers placed: the mutation step (Milestone 10) → CL-52; `## Unplanned Changes` → CL-50; the `ext-point-sanity-check-step` registry → CL-57 D1; the follow-up row of a re-plan → CL-12; the `EpicPlanFollow` wiring → CL-08 D4 (edges to CL-14 and CL-16); `UsageRows` → CL-31 D2 (edge to CL-26); the needs-operator kinds → CL-14, CL-19, CL-31 (each names its call of `NeedsOperatorSource`), the rest in the owed-outside register; the report kinds `plan.revised` → CL-43, `decision.closed_elsewhere` → CL-37, `source.flagged` → CL-60, `project.onboarded` → the owed-outside register (the onboarding unit `project-onboarding-unit` is no plan of this epic), `task.off_track` → CL-46; the `hidden_characters` refusal of a submit → CL-57; the review ingestion and the participation writer → owed to plan-marshall-mcp; the `epic-ledger-records` row flip → the later of CL-81 and CL-84; the wiring of `EnvelopePacker` into `plan.describe-tasks` → a sub-item of CL-44 D3; the five evidence gatherings (ci, analysis, review, conflict, qgate) → CL-41 D2 (pure logic over the AR-09 envelope; job registration owed to plan-marshall-mcp); PM-WATCH-CLIENT-1/-2 → CL-71 (out of the package's Done When, standing watches, measurement owed to plan-marshall-mcp `pm-conformance`).
- Facts: `decision.blocks` (decision-engine Task 1) is built by PLAN-V2-23 (#850, `DecisionBlocks.java:71`); CL-33 removes Task 1 from `decision-engine.adoc`. Module edges: the V2-14 crawl yields modules only; CL-49 waits outside on PLAN-AR-06 D1, Maven/Gradle stay `edges_partial` by specification.
- Defaults: CL-51's ledger stays in `core.store`; CL-04 D3(b) pins the link-entry behaviour with a test and the watch stays open; CL-82 reports missing validator rules as not built.

## Operator answers of 2026-12-11 (grilling pass 2 over all 85 specs; operator: "apply all as proposed")

Questions put to the operator, each answered with the recommendation:

- H1 Wait policy: a wait on a sibling epic's plan holds an emit only where this plan's own code must call the operation or compile against what that plan builds; otherwise the input comes as a value or through a port. PLAN-CL-55 D2 keeps its wait on PV-01's merge-base. CL-12, CL-16, CL-41 (`ci` gathering: a neutral `pm-core` value), CL-43 (trial merge as a value; running PV-09 at the checkpoint owed to plan-marshall-mcp), CL-49, CL-56 and CL-57 drop theirs where the policy allows. The queue annotations of `epic.md` follow the specs.
- H2 PLAN-CL-38: the calibration run and its validity check live in `pm-workflow/decision` beside `QuorumRule`; the reader and the corpus port stay in `pm-core`.
- H3 `decision-log-renames`: PLAN-CL-32 D4 owns the refusal test and the close; PLAN-CL-01 drops that deliverable.
- H4 The amendment of source `quorum` is PLAN-CL-37's; PLAN-CL-34 writes `operator` amendments only.
- H5 The `runtime.disk.machine_store` port: PLAN-CL-26 declares it, PLAN-CL-29 implements it (`Depends on: PLAN-CL-26`).
- H6 PLAN-CL-42: `evidence_class` is derived on read, not stored.
- H7 PLAN-CL-27: the `upgrading` state is left out until the runtime-update work exists.
- H8 PLAN-CL-03 D4: the CLAUDE.md rule stays (a new hand-written double needs ADR 026 amended); the baseline is frozen debt, accepted in `closing-register.md`; no conversion plan.
- H9 `terminal_reason`: hard edges PLAN-CL-13 → PLAN-CL-22 and PLAN-CL-16 → PLAN-CL-22.
- H10 The worker end causes for cancel and release are added by PLAN-CL-13 D2.
- H11 PLAN-CL-01 D1: `worker-activity` and `supervision-scenarios` become `done`, their tails in the owed-outside register.
- H12 PLAN-CL-04 D2(c): the icon sweep is kept as written; the ADR states that the icon directory belongs to the store.
- H13 PLAN-CL-19 D2: equality follows the stalled threshold; `long_running` wins when both hold; a change of cause continues the episode.
- H14 The plan-task record lives in `pm-core` core.store (PLAN-CL-45, PLAN-CL-46).
- H15 PLAN-CL-47 D3 and PLAN-CL-52 D3 reuse `core.spi.JobStarter` (`JobKind.BUILD`); no "owed to pm-runtime".
- H16 Hard edge PLAN-CL-47 → PLAN-CL-53.
- H17 A task with a read-only profile is exempt from the non-empty-diff refusal; the verification re-run takes the build-job path.
- H18 PLAN-CL-49 depends on PLAN-CL-47 instead of PLAN-CL-48; PLAN-CL-58 → PLAN-CL-54 and PLAN-CL-61 → PLAN-CL-40 dropped.
- H19 One compiled harness-integration table in `pm-core`, built by PLAN-CL-53, read by PLAN-CL-60 (`Depends on: PLAN-CL-53`).
- H20 PLAN-CL-59 D5's `EpicSettingsStore` owns all three members of `settings.epic`; PLAN-CL-08 reads them through a port.
- H21 The commit of PLAN-CL-56's ADR renumbering is owed to plan-marshall-mcp (owed-outside register).
- H22 PLAN-CL-52 adds the `surviving_mutant` specification sentence and schema member (`Depends on: PLAN-CL-51`).
- H23 PLAN-CL-65 is folded into PLAN-CL-63 as its deliverable 5; its row is `superseded` and archived.
- H24 PLAN-CL-71: an idiom span whose name the profile does not declare renders its canonical text.
- H25 PLAN-CL-71 moves PM-WATCH-CLIENT-6 and PM-WATCH-EXT-23 out of the package's Done When (standing watches or owed outside).
- H26 PLAN-CL-72 drops the `resumability` scenario; PLAN-CL-70 owns that stage.
- H27 PLAN-CL-74 D1 corrects the existing gap between `ConsentKind` (14) and the schema enum (12) before adding its three kinds.
- H28 A new chat proposal replaces an open one within the same chat; across chats a second proposal is refused as `conflict` at accept (PLAN-CL-77, PLAN-CL-80).
- H29 PLAN-CL-79 D5: the codec refuses an old `after_chat` boolean (no shim).
- H30 PLAN-CL-84 D2 creates `.marshall/epics/<epic_id>/` inside the worktree.
- H31 PLAN-CL-85 D1 writes the `remediation_fix` origin and `{class, round}` at PLAN-CL-83's `ChainTailCommit` (soft order); `findings_cleared` reads a new PLAN-CL-41 D5, the per-round record of carried findings.

Settled by the orchestrator (over 90 %), not asked:

- Module boundaries: `UsageRows` is declared in `pm-core` `core.spi` (CL-26, CL-31); CL-19's `WaitObservation` and `RunCancellation` are adapted by the assembly; CL-14's pause/start port is in `core.spi`; CL-48's `own-call` schema is in `SchemaRegistry`; CL-44 D3 takes `envelope_budget_tokens` as a value.
- Single owners and wording: CL-47 and CL-49 declare their own git-read ports (PV-01 leaves them to the consumers); CL-55's changed paths come from PV-09 D2 and CL-32 is a port, not a prerequisite; CL-77 → CL-14 is a port; `plan.started` → CL-82 D3; CL-17 D4 also names CL-09's `epic.aborted`; CL-34 owns `question.answer`; CL-32 D1 replaces `IntentRecord.Decider`; CL-15 adds no journal kind; a paused plan adds no `needs_operator` kind (CL-14, CL-24; the runtime model `01-processes-and-transport.adoc:388`); CL-24's kind list follows the specification's 14; CL-29's default source is `default`; CL-85 fills the open fix-balance member of CL-81's landing envelope; CL-77 D3 kept.
- A deleted plan is left out of ended work (CL-24, CL-31): `timeouts/03-retention-harness-config.adoc:76` and use case `07-system.adoc:234`; the contradicting `roadmap.adoc:706` is a correction owed to plan-marshall-documentation (CL-01 register).
- Stale text: CL-01's register path and R08 range; CL-04's ADR in `doc/adr/`; CL-18 D2 per R05; CL-23 "reads"; CL-31 D1's conditional clause; CL-45 D2's settled gaps; CL-83's stale note; the integration-test lines and R15/R16 lists of CL-33, CL-34, CL-37 and CL-38; `epic.md`'s CL-84 annotation (CL-84 emits without PV-09).

## Operator answers of 2026-12-11 (grilling pass 3 over all 84 specs; operator: "I3: 2, I6: 2, the others as proposed")

Seven read-only reviewers re-read every spec against `origin/main` (5e1cef34e) and the other specs: 83 findings, 23 specs clean. The orchestrator settled every finding at or above 70 % (the operator's threshold for this pass) that is not operator-only; the rest were put as I1–I18. The full list of findings with their ids (A-n … G-n) is in the pass's register; each settlement is written into its spec's Standing Constraints as `Orchestrator (2026-12-11, grilling pass 3, <id>, ~NN %)`.

Questions put to the operator:

- I1 (revises H27) PLAN-CL-74: there is no gap between `ConsentKind` and the schema enum; the never-stored rule (`consents.schema.json:19`) is already pinned by `ConsentSchemaParityTest`. D1 adds only the three new kinds.
- I2 (revises H31's soft order) PLAN-CL-85: hard edges to PLAN-CL-83 (`ChainTailCommit.java`) and PLAN-CL-81 (`landing-envelope.schema.json`).
- I3 (answer "2", against the recommendation) `JobStarter.StartRequest` is widened with an argument map, and `SubprocessJobRunner` passes the arguments to the primitive. PLAN-CL-52 builds it as a new D4 (settled, ~70 %: CL-52 has 3 deliverables and a short chain); PLAN-CL-47 D3 passes the verb from the task's declaration and follows CL-52 (hard edge); CL-52 D3 passes the mutation scope. H15 is amended: a widened port, not a new one.
- I4 PLAN-CL-59 D3, PLAN-CL-60 D5: the pull request's `author` member and the operator's forge login are owed to PLAN-PV-02 (providers epic) as a non-holding wait; until it lands, the operator-authored branch is reported not built.
- I5 PLAN-CL-56 D5 consumes PLAN-AR-11's `BaseResultSource`; the wait holds CL-56's emit.
- I6 (answer "2", against the recommendation) the `references.json` record, the realized-footprint capture, the re-capture and the three-way reconciliation are folded into the new PLAN-CL-87 (with the Phase 4 remainder, E-1), which stays at five deliverables; PLAN-CL-44, -47, -49 and -50 follow it (hard edges).
- I7 the metrics `wait` row: PLAN-CL-26 D3 types it and records the `pm-runtime` waits; the `pm-workflow` waits are a new D5 of PLAN-CL-23 (4 → 5 deliverables, the leftovers rule), which follows CL-26.
- I8 the ledger-text check (`hidden_characters`) lives in `pm-core` beside `HiddenCharacters`, built by PLAN-CL-57 and called by PLAN-CL-10's writers (the later of the two wires it); PLAN-CL-50 applies only `HiddenCharacters`; the send-time three-check pipeline goes into the owed-outside register.
- I9 PLAN-CL-18 follows PLAN-CL-22 (parity test); PLAN-CL-14 D1 removes `pause` from the exclusion if CL-22 has landed.
- I10 PLAN-CL-79 D5 changes only the decision log's `after_chat`; the question record keeps #850's `afterChat` + `chat` pair; PLAN-CL-75 D2 makes `ChatReference` use `ChatId`/`TurnId`.
- I11 PLAN-CL-77 calls PLAN-CL-08's `EpicPlanFollow` for `revised` (hard edge).
- I12 the transcript-location resolver is in `pm-core`, built by PLAN-CL-78; PLAN-CL-76 follows CL-78.
- I13 PLAN-CL-84 follows PLAN-CL-06.
- I14 PLAN-CL-82 D3 writes the capture ref of a `local_changes` start with its reconciler and calls PLAN-CL-59's `overrides.json` base-branch write in the creation transaction.
- I15 PLAN-CL-24 D2's `RunningWork` lists in-flight short landings of all kinds through a port over PLAN-CL-82's state; PLAN-CL-66 drops its clause.
- I16 PLAN-CL-24 D4 reads ended epics from the epic-scope status and the header's `archived_at`; no edge to PLAN-CL-09.
- I17 the usage-aggregate row gains `epic_id` (exactly one of `plan_id`, `epic_id`); PLAN-CL-31 amends `12-machine-stores.adoc:292`.
- I18 PLAN-CL-26 owns `MetricsEventInterval`; PLAN-CL-23 reads it.

Settled by the orchestrator (at or above 70 %), not asked:

- Module boundaries (`pm-runtime`/`pm-workflow` reaching what they may not): CL-13 reaches the short landing, `LandingOutcome` and the chat end through `core.spi` ports (B-2); CL-79's pushed chat core is a `core.spi` port (B-14); CL-61's removal request is a `pm-core` value with a tracked-path port (G-8); CL-24's `ScopeEventStream` treats event names as opaque (D-7); CL-82 D1 is split: the git half is a `pm-provider-git` primitive with real-repository tests, the decisions stay in `pm-workflow` over a port (G-1); CL-83 declares its own `pm-core` worktree and status ports, adds R15, and takes AR-09's freshness and AR-11's proof as values (E-4, E-5); CL-84's status read is a port (B-9); CL-09 asks the worker end through a `core.spi` request, and the new end causes map to `withdrawn` (B-4).
- Single owners: the start-crash epic-row recovery → CL-82 D3 (CL-12 drops D3; B-1); the handed-back lesson retirement → CL-12 D1 (G-3); CL-60 D4 drops the shipped claim refusals and its edge to CL-40 (G-4); the retired-lesson-body sweep → CL-68 (D-2, G-5); the six hold kinds incl. `overdue` → CL-17, CL-19 derives (C-5); `NeedsOperatorSource` for the hold kinds → CL-24, for `overdue` → CL-19 (C-6, D-5); `chat-reply` read-only → CL-75 (B-7); the within-chat replacement → CL-78 D4 (B-12); the full `queued_revision` → CL-77 D2 (B-13); the CI-wait observing writer → CL-55 D5, detection stays CL-19's (F-1); the typed `amendments` member and its appender → CL-32, CL-34/-37 call it, CL-43 through a port, CL-83 drops its writer (C-2, E-3); `LifecycleGate` wiring into CL-59 and CL-82 → CL-13 (B-3); the grant port declared by CL-59, implemented by CL-69 (G-10); the absent-unit deferral → CL-62, CL-63 D2 shrinks to a pin test (G-7); CL-86 D5 switches CL-59's `EpicSettingsStore` (G-6); CL-70, -71, -72 and -73 flip their own index rows and write their own owed-outside lines, CL-01 drops D3(e) (A-4, A-5); the finding-type member → CL-52 D3, CL-58 writes `security_guard_removed` into it, CL-56 refuses its waiver (F-3); CL-58's fix commit comes from CL-41 D5's round record (F-4); an own call is named by its decision-log record id (E-8); CL-48's refusal of a call against an `operator`/`quorum` decision (E-11).
- New plan: PLAN-CL-87 "Phase 4 remainder and the footprint record" (E-1, with I6): `TaskGraphValidator`, the derivation and dry-run in `OutlineValidator`, the logic of `plan.describe-tasks`/`revise-tasks`/`qgate`, the references record, the footprint capture and reconciliation. It follows PLAN-CL-46; PLAN-CL-43, -44, -47, -49 and -50 follow it. CL-46 keeps reading the graph acyclic (no edge to CL-87, which would be a cycle).
- Edges: added CL-16 → CL-14 (C-3), CL-21 → CL-22 (D-8), CL-23 → CL-14 (D-9), CL-43 → CL-46 and CL-47 → CL-46 (E-6), CL-58 → CL-52 (F-3), CL-70 → CL-01 and CL-71 → CL-01 (A-4); dropped CL-57 → CL-54, CL-57 → CL-53 (soft order) (F-8), CL-60 → CL-40 (G-4). `ReportSink` declare-if-absent clauses in CL-16, CL-31, CL-37, CL-46 (C-9). Overlaps declared: CL-02/CL-71 (soft order CL-02 first; the idiom span is carved out of the `{{` refusal), CL-02/CL-72, CL-72/CL-73 never concurrent (A-6).
- Facts and corrections: CL-36's digest is bare hex over `CanonicalJson.write` (C-1); CL-35's path `core/profile/` (C-1); CL-52 `FindingSourceKind` (F-5); CL-72 six reasons (A-8); CL-02 D1 adds message assertions (A-9); CL-70 D2 settles on the unmeasured branch (A-7); CL-25's facade returns JSON text and D2's count correction is already done (D-13); CL-22's `not_in_this_plan` check covers `pm-*/` and `doc/`, and the pm-api line is void (D-3); `terminal_reason` is epic-only, a plan's end writes `outcome` (D-4); CL-53's protected-path check is `PLAN`-scope only (F-2) and its harness-table pin reads a committed golden copy (F-10); CL-81 builds a strict envelope codec, there is no production schema validator (A-1); CL-86's table has the 27 keyed rows and the 3 specification-pinned constants (C-11); CL-05's `create` assigns `position`, uniqueness is read-side with a `plan_id` tie-break, the crash test is filesystem-driven (A-3, A-10); CL-08 D3's Done-when tests the over-scope start (B-11); CL-14 builds the lock-free `PlanPause` (C-8); CL-18's record is a typed top-level member keyed by the wait's state id (C-12); CL-34's answer line is written in the answer transaction (C-7); CL-32 reuses `DecisionVote`, CL-37 `DecisionSupport.derive` (C-10); CL-39 keeps a derived round outcome and a `severity` on unclaimed items (E-7); CL-42 D4 is met by form while CL-22 is out (E-12); CL-29 adds `Enrolments` to its surface (D-10).

## Operator answers of 2026-12-11 (grilling pass 4 over all 85 specs; operator: "all as proposed")

Seven read-only reviewers re-read every spec against `origin/main` (5e1cef34e, unchanged since pass 3) and against the other specs and the sibling epics: about 165 findings (A-1 … G-24), no spec clean of all. The mechanical checks held before the pass: the graph acyclic (depth 7), every spec with a `Depends on:` line, no spec over the cap of five deliverables. The orchestrator settled every finding at or above 70 % (the operator's threshold for this pass); five were put as J1–J5. Each settlement is written into its spec's Standing Constraints as `Orchestrator (2026-12-11, grilling pass 4, <id>, ~NN %)`.

Questions put to the operator:

- J1 (C-16) PLAN-CL-35 D2: no reader for a qualification record without `profile_digest`. The strict codec refuses it and the qualification check treats a refused record as no valid record, so re-qualification is due; R13 is added to the spec.
- J2 (E-12) Five Phase 5 states had no builder in any epic (`execute.remediate-build`'s `sweep` cause, `execute.route-build-cause`, `execute.allocate-remediation` with `plan.allocate-remediation-tasks`, `execute.route-commit-cause`, the routing into `execute.remediation-commit`). New **PLAN-CL-88 "Phase 5 remediation routing"** (WS-08), four deliverables, following PLAN-CL-83 and PLAN-CL-41. The epic now has 86 plans.
- J3 (F-8) The review-bot rate-window claims (`review-bot-windows.json`: no trigger inside a closed window, ETA precedence, `attempt_ceiling`) → PLAN-CL-51 D5 (4 → 5). PLAN-CL-54 rewrites `PM-WATCH-PHASE-27` to that remainder and never deletes it; PLAN-CL-86 keeps only the `3600` floor pin.
- J4 (E-6) One `core.spi` worktree-read port, declared by PLAN-CL-87 D5; PLAN-CL-47 adds the content-digest read, PLAN-CL-49 the tree at a revision, PLAN-CL-83 reuses the status read. One adapter is owed to the assembly. Narrows pass 3's E-4.
- J5 (E-15) PLAN-CL-47's task snapshot is a new member of the plan-task record (one explicit exception to byte-stability, R13).

Settled by the orchestrator (at or above 70 %), not asked; the full register with each id and confidence was the pass's working file:

- **Reports.** The C-9 declare-if-absent `ReportSink` clause added to CL-08 (`epic.launchable`, `epic.waits_overlap`), CL-09 (`epic.through`, `epic.ended`), CL-10 (`epic.recut_applied`), CL-13 (`project.released`), CL-43 (`plan.revised`), CL-60 (`source.flagged`) and CL-82 D3 (`plan.started`) (B-3, D-1, E-18, G-6, G-13).
- **Single owners.** The plan-outcome → row-status table → CL-08 D4 `EpicPlanFollow`, CL-12 D1 calls it (B-4); the archived-directory rule → CL-84's `EpicLedgerResolver`, CL-09 and CL-61 take it through a port (B-6, G-15); the `findings` needs-operator kind → CL-11 (B-7); the in-flight short-landing port → CL-82's `core.spi` port, CL-24 drops `ShortLandingsInFlight` and CL-82 reuses CL-84's `EpicLandingPort` (B-11, G-8, D-9); the turn-record section → CL-78 (B-19); the 13 wait reasons → one `pm-core` enum beside the typed wait row, `WaitKind` dropped, `PauseSlices` to `pm-core`, each reason with a named writer or a not-built line (D-7, D-12); the CI-wait record's opening write → CL-55 D5 with AR-05 D4's figure as a value (C-7); `PM-WATCH-LIFE-2` → CL-19 (C-8); `PM-WATCH-PHASE-79` → CL-54, `-80` → CL-56 (F-9); the entry copy → CL-32 (C-15); the `infeasible` predicate → CL-46, CL-43 takes it (E-17); the footprint resolver (live diff, then capture) → CL-87 D5, read by CL-44, CL-49, CL-50 (E-1); the initial `references.json` → CL-87 D4's factory, called by CL-82 D3 (E-2); the `commit` row beside the `change` row → CL-83 D2, which serves both chain-tail and remediation commits (D-19, E-11).
- **Unowned work placed (leftovers rule).** The `source-epic-row` read → CL-08 D5 (G-11); the `integrity_held` engine refusal → CL-14 D5 (C-6); the capture snapshot commit and ref → PLAN-PV-09 D4 (providers epic), a wait of CL-82 that does not hold its emit (G-7); Task 6 and the close of `plan-and-epic-control` → the last lander of CL-08/-14/-16/-17/-19 (C-5); the build-time description bound over the served set → owed to plan-marshall-mcp (A-11); the `PrimitiveJobs` argument mapping → owed to the assembly (F-4); the blame adapter → owed (F-21); CL-83's worktree create/adopt and detached adapters → owed, only status rests on PV-01 (E-10); the entry-deletion recovery → the assembly (ADR `core-store/086`, G-5); the `config_drift` raise stays owed (G-19); the reused-plan-id creation refusal → CL-59 D1 (D-17).
- **Module boundaries.** CL-17's "step now" and plan-cancel through `core.spi` ports (C-4); CL-23's holds and steps through ports (D-5, F-10); CL-31 reads `UsageAggregate`, not `PlanTokens` (D-16); CL-72's `pm-workflow` tests (A-12); CL-87's derivation in `core.spi.validation` (E-5); CL-08 D4's linkage and inbox through a port (B-2); CL-58's archived-findings reader port (F-21); CL-80 composes `since_last_turn` in `pm-workflow` (B-29); CL-27 D5's round trip owed to pm-mcp-clients (D-14).
- **Specification conformance.** CL-82's change set per kind and per landing variant, validator stages 3–4 clamp-and-flag, exact reconciler predicates (G-1–G-4); CL-66 writes the primary checkout only under `landing.files` (G-2); CL-47 D3 starts the job and judges its end outcome (E-14); CL-32 types the counters (C-11); CL-34 names the allocated decision id (C-14); CL-74's `s` job prefix and provider-bound consent (A-15, A-16); CL-73 reuses `WorkerEgressProxy` with an amended exemption reason (A-13); CL-52 `PM-WATCH-DSL-21`, not `-3` (F-3); CL-51 strict codec (F-1).
- **Edges.** Added CL-37 → CL-36 (C-18), CL-79 → CL-32 (B-27), CL-87 → CL-40 (E-4), CL-74 → CL-01 (A-17), CL-88 → CL-83, CL-41 (J2); dropped CL-83 → CL-47 (E-13) and CL-48 → CL-42 (E-24). CL-55 → CL-54 kept with its use stated (F-14). CL-04/CL-70 overlap on `IsolationStage` declared (A-5).
- **Facts and stale text.** About 40 corrections (counts, paths, rule lists R13/R15/R16, surface entries, stale overlap and sequencing lines), and the workstream files WS-04, WS-08 and WS-09 refreshed from the specs.

## Operator answers of 2026-12-11 (grilling pass 5 over all 86 specs; operator: "all as proposed")

Ten read-only reviewers re-read every spec against `origin/main` (5e1cef34e, unchanged since pass 3) and against the other specs and the sibling epics. They returned 158 findings (A-1 … L-20). Fully clean: PLAN-CL-02, -36, -64 and -86. Before the pass, the mechanical checks held: the graph was acyclic (depth 7), every spec had a `Depends on:` line and a queue row, and no spec was over five deliverables.

The orchestrator settled every finding at or above 70 % (the operator's threshold for this pass). Eight questions went to the operator as M1–M8; the letter M avoids a clash with the reviewer ids K-n. Each settlement is written into its spec's Standing Constraints as `Orchestrator (2026-12-11, grilling pass 5, <id>, ~NN %)` or `Operator (2026-12-11, grilling pass 5, M<n>)`.

Questions put to the operator:

- **M1 (L-1)**, revises H28. A chat accept is refused `conflict` only while another revision of the plan is queued, from any chat including the same one. Open proposals of different chats coexist, as the specification says (`state-catalogue.adoc:140`, `phase-workflows/08:133`). Applies to PLAN-CL-77 D1/D3 and PLAN-CL-80 D3/D4.
- **M2 (C-3)**. PLAN-CL-17 gets a fifth deliverable:
  - the raisers of `integrity_breach`: `store_tampered`, `enrolment_tampered` and `git_metadata_changed`;
  - the in-place change of the status schema's `integrity` member to a list of causes (R13).
  
  PLAN-CL-14 names CL-17 as the raiser.
- **M3 (F-8)**. `replan.apply` and the re-gate after a loop-back to the outline are the only sanctioned re-derivations of `declared_files`. PLAN-CL-87 D4 exposes the re-derive entry and refuses every other write. PLAN-CL-43 D4 calls it inside the apply transaction. PLAN-CL-87 amends the immutability sentence of the specification to name both exceptions.
- **M4 (E-3)**. The `corrected` decision-log records are appended at the closing sites:
  - PLAN-CL-34 D1: `answered_differently`;
  - PLAN-CL-37 D5: the quorum case and `reverted`;
  - PLAN-CL-43 D4: `replanned`.
  
  PLAN-CL-38 D4 names them as its producers.
- **M5 (A-14)**. The resume-gate decision of PLAN-CL-72 sits in `pm-workflow` beside `QuestionContinuation`. `pm-runtime` hands in session age, harness version, configuration digest and head as values, and starts the resumed generation.
- **M6 (D-11)**. New PLAN-CL-30 D3: the recurring-waiver count over 90 days of `waiver_waived` audit records (cleanup task 9). CL-30 goes from two deliverables to three.
- **M7 (D-8)**. PLAN-CL-23 D5 slices its wait rows by `PauseSlices`, over sleep spans read through a `core.spi` port; its adapter over `SleepSpanObserver` is owed to the assembly. PLAN-CL-26 keeps the move to `pm-core`.
- **M8**. The sibling-epic findings are not edited here, because another session is editing those epics. They are handed over in `restructure/pass5-sibling-handover.md`. The closure-side halves are applied.

Settled by the orchestrator (at or above 70 %), not asked. The full register, with each finding and its confidence, was the pass's working file.

- **Single owners and unowned work placed.**
  - Each next-work outcome is named with its owner in CL-08 D3, and the predicates come in as values (B-2).
  - The archive act calls `EpicActGuard`, owned by CL-09 D1 (B-3). `cancel_landed → epic.aborted` goes to CL-09 (B-1).
  - The `epic-auto` close goes to the later of CL-09 and CL-12 (B-5). `epic.ended` for a released epic goes to CL-13 D2 (B-11).
  - The plan-end classification is one pure `pm-core` function built by CL-16 and called by CL-17 (C-4).
  - There is one `WorkerEndPort`, declared by CL-14, and CL-09 adds `cancel` (C-6). `activity.changed` has a single producer, CL-23 (C-7).
  - The `decision-engine` close goes to the last of CL-34, CL-37 and CL-76 (E-4).
  - The full outcome list of `merge.gate-entry` goes to CL-55 D4. CL-54 rewrites `PM-WATCH-PHASE-79` and CL-55 deletes it (H-1).
  - Wait rows:
    - `merge_mutex` → CL-55 D1, `server_retry` → CL-23 D5 (D-6, H-2);
    - `review_bot_window` → CL-51 D5 (D-7);
    - `prerequisite` → CL-43 D5 (D-5).
  - The `plan.hold_released` report on an act's release goes to CL-17 D4 (D-9).
  - Lesson claims:
    - `LessonClaimEnd` of CL-60 is the only release (K-1);
    - storing `epic-row.md` goes to CL-08 D5 (K-3).
  - `revised_intent` is applied by CL-43 D4 and only proposed by CL-77 D4 (L-4).
  - The `follow_up` outcome of `start.open` goes to CL-76 D5 (L-11).
  - The re-planning guards go to CL-87 D1 and CL-43 D4, and the outline-gate removal to CL-87 D2 (F-7, F-9).
  - `{remediation_class, round}` is handed from CL-88 D4 to CL-85 (G-7).
  - The `3600` floor constant is declared by CL-51 and referenced by CL-86 (G-16).
  - The retention-step contract of `SweepStep` goes to CL-29 D1 (D-10).
  - The decision-chat `queued_revision` set goes to CL-77 D3 (L-6).
  - The `after_chat` writer is CL-34's answer transaction, and CL-79 follows CL-34 (L-8).
  - Any plan may append its own lines to the owed-outside register, as shared bookkeeping (A-3; standing rules amended).
- **Values and ports instead of edges.**
  - The realized footprint comes as a value from CL-87 D5's resolver:
    - CL-08: `unresolved` falls back to the declared surface (B-10);
    - CL-54, -55 and -56 (H-7);
    - CL-50 reads `unplanned_changes[]` from the record (G-8).
  - Git inputs come as values:
    - CL-57 and CL-58 (H-5);
    - CL-54 D5's merge base (H-9);
    - CL-82's `git.land-setup` takes the changed paths as an input (K-12).
  - `ChainTailCommit` is a pure decision with no commit port (G-15).
  - CL-46 D5 drops its submit-link port clause (F-10, G-2).
  - The `pm-workflow` value types for CI refusals and pull-request observations are named in CL-55, and their mapping is owed (H-8).
  - CL-78's reply sink and stop port go through `core.spi` (L-10).
- **Edges.** Added CL-72 → CL-70 (A-13), CL-17 → CL-26 (C-8), CL-21 → CL-26 (D-12, revising pass 3's D-8), CL-85 → CL-88 (G-7), CL-68 → CL-29 (K-4), CL-83 → CL-52 (G-3) and CL-79 → CL-34 (L-8).
- **Facts and stale text.** About 120 corrections:
  - line numbers, counts and rule lists;
  - `OBSERVED` labels on files that do not exist yet, which become `HYPOTHESIS` under R19 (CL-71, -76 to -80);
  - the package task numbers of `runtime-control`, `cleanup` and `process-and-overview`: the deferred tasks of `runtime-control` are 5 and 6, not 6 and 7 (D-1);
  - the epic-wide replacement of `doc/LogMessages.adoc` [append] by the generated listing `doc/log-messages/pm-*.adoc` (R12; F-6, K-7);
  - wrong watch ids (B-7, G-9, F-11);
  - the land-lane binding, which already ships in `composition-rules.json` (F-2);
  - undeclared overlaps;
  - the refresh of `plan-register.md`, WS-06 and WS-12.
