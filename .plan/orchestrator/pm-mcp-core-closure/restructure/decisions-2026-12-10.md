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
