# Epic: The kit: registry, intake, ecosystems, levels, local upstream servers and its fetches

slug: pm-mcp-core-kit

> Hand-written narrative for one epic under `.plan/orchestrator/pm-mcp-core-kit/`. The layout and
> authority contract live in the central standard — see
> `persona-plan-orchestrator/standards/orchestration-model.md`. The ledger JSON files
> (`status.json`, the `queue/{PLAN-ID}.json` rows) and `resume_anchor.md` are the machine
> authority; any statement here that conflicts with them is stale prose.
>
> START HERE and the Ordered Queue are not in this file. They live in the generated,
> git-tracked `queue-view.md` next to it. `queue-view.md` is never hand-edited. A merge conflict in
> it is never merged by hand: merge the source files, run
> `python3 .plan/execute-script.py plan-marshall:plan-orchestrator:orchestrator regenerate-view --slug pm-mcp-core-kit`
> on the merged tree, and `git add` the result.

## Vision

The code of pm-mcp-core that the kit (Milestone 13 of the hub roadmap) needs: the kit's registry and its levels, the
intake with its screening and qualification, the ecosystems, local MCP server templates and local upstream servers as
pool processes, and the kit's fetches on the closed outbound list. It is its own epic, split out of
`pm-mcp-core-closure` on the operator's word of 2026-12-16, because the closure epic's Vision counts only index
packages and the kit is milestone work that also reaches the providers, the server assembly and the clients. The epic
is done when each item below is built in this repository, verified against the specifications named in it, and the
parts owed outside this repository are delivered there. Decomposed 2026-12-16 into five staged plans in three workstreams (PLAN-KIT-01 to KIT-05, all shipped by 2026-12-21), and
decomposed a second time on 2026-12-21 into fourteen staged plans in four workstreams (PLAN-KIT-06 to KIT-19, WS-04 to
WS-07): the lines of Milestone 13 no item of the message owned, the leftovers of the five shipped plans, and the cut
deliverable 3 of PLAN-KIT-05 (see Decisions). Nothing of this epic is left undecomposed; what is not a plan here is owed
outside and named in `## Watches`. The next step is `next`.

The sources are the message `doc-review-2026-12-15-001` (the adversarial document review of 2026-12-15, landed as
pm-mcp-core#968, merge `c60b9a1f3`), items 9 (the `ecosystems` half), 10, 11, 15, 16, 18 and 19, which the
orchestrator of `pm-mcp-core-closure` re-sends here as inbox message `pm-mcp-core-closure-001`. The decision ids are
the review's own (D3, D4, D5, D6, D7, R4-5, Z1). The "Built today" claims of those items were read at pm-mcp-core
`c7e7ec9b6`; every plan re-grounds them at its emit.

## Queue annotations

- PLAN-KIT-01 (WS-01): SHIPPED 2026-12-19 as #1105 (`559669a8c`), landing `landings/PLAN-KIT-01.md`; the server template records live in `pm-core` (ADR `core-catalogue/004`). `history.md:37-38`.
- PLAN-KIT-02 (WS-01): SHIPPED 2026-12-20 as #1114 (`285b83d41`), landing `landings/PLAN-KIT-02.md`; the pool process lives in `pm-runtime` `runtime.upstream`; three layer-3 majors, carried by PLAN-KIT-14. `history.md:39-43`.
- PLAN-KIT-03 (WS-02): SHIPPED 2026-12-20 as #1119 (`8ca532125`), landing `landings/PLAN-KIT-03.md`; the fetchers live in `pm-runtime` `runtime.kit` (ADR `runtime-guard/001`). `history.md:44-47`.
- PLAN-KIT-04 (WS-02): SHIPPED 2026-12-21 as #1128 (`14a8ae728`), landing `landings/PLAN-KIT-04.md`; `kit-labeller` exempt from qualification, machine scope on `ModelJob`/`ModelQueue`, `Topic.KIT_ITEM`, `EnvelopePacker` closes on `tools[]`. `history.md:48-52`.
- PLAN-KIT-05 (WS-03): SHIPPED 2026-12-21 as #1137 (`407e64e83`), landing `landings/PLAN-KIT-05.md`; `ecosystems` and `kit` stores, deliverable 3 cut and now PLAN-KIT-12. `history.md:53-57`.
- Overlaps the cross-check reports for every KIT plan are the shared documents (`doc/Traceability.adoc`, `doc/plans/README.adoc`, `doc/plans/owed-outside.adoc`, `doc/implementation-watch/`), each an append on the KIT side. `history.md:58-59`.
- PLAN-KIT-06 (WS-04): SHIPPED 2026-12-22 as #1151 (`b08c54128`), landing `landings/PLAN-KIT-06.md`; the specification now makes a shipped skill's plain name its id, `ShippedLabelsCheck` has the two plain-name rules, and `pm-core` `core.kit` holds `KitVocabulary`, `TaskLabels`, `KitOrder` and `ProvidesCheck`. One layer-3 major (the duplicate rule compares short names, not skill ids), carried by PLAN-KIT-10 deliverable 6. Every plan of WS-04 and WS-05 builds on it. It resolves the PLAN-KIT-05 shipped-id major (history.md:110-116).
- PLAN-KIT-07 (WS-05): SHIPPED 2026-12-23 as #1192 (`0d00ff09c`), landing `landings/PLAN-KIT-07.md`; the credential rule has a typed `Lookup` (a failing store is `StoreFailed`, WARN 171), `ArchiveFetcher` refuses a time bound above 24 h (`time_bound_invalid`), checks the digest's shape and stores `<sha256>.archive` by a hard link, `OperatorProxySelector` is new and not installed (owed to `plan-marshall-mcp`), the scan is linear. No major; `ReleaseLookup` was touched at one call site and its unguarded `Duration` calls are an input of PLAN-KIT-11.
- PLAN-KIT-08 (WS-04): SHIPPED 2026-12-24 as #1221 (`b862ef79d`), landing `landings/PLAN-KIT-08.md`; `pm-core` `core.kit` holds `TechnologyDetector`, `FileAttributor`, `ModuleKit` and `DetectedKit`, the module record carries ecosystems and technologies with their evidence; ADRs `core-discovery/013`, `core-kit/006` to `008`. THREE layer-3 majors (a file rule never holds on a crawled project, `sveltekit` is never detected, a project's ecosystems ignore its files), latent because nothing on `main` reads the facts yet; see `## Open Defects`, carried by PLAN-KIT-10 deliverables 7 and 8.
- PLAN-KIT-09 (WS-05): SHIPPED 2026-12-22 as #1163 (`9d99a84c1`), landing `landings/PLAN-KIT-09.md`; `pm-runtime` `runtime.kit` holds the registry and vocabulary stores under `locks/kit.lock`, the `kit check` report, the `kit update` diff and the two import parsers. No major; three minors are named as inputs in PLAN-KIT-11.
- PLAN-KIT-10 (WS-07, 8, no dependency): the data-layer leftovers of KIT-01 and KIT-05 (`TemplateVerdict`, the `ecosystems` codec, `ProjectKit`, schema parity), and since 2026-12-25 (operator) the major of KIT-06 (the duplicate rule of the shipped names) and the three of KIT-08 (file rules on a crawl, `sveltekit`, a project's ecosystems from its files); at the leftover cap of 8, nothing more is added. KIT-12 depends on it. Re-grounded 2026-12-25 at `6a308f0be`, after KIT-13 and the first part of PLAN-CL-106 (#1242): every observed claim holds. The second part of CL-106 (#1257) does not touch `core/discovery`, so the wait for it is over; what is left is the codec, its parity test and a pin test with the running PLAN-CL-109, a pin test with PLAN-CL-60, a parser test and an ADR with PLAN-AR-32. The operator accepted that overlap on 2026-12-25: start now.
- PLAN-KIT-11 (WS-05): SHIPPED 2026-12-23 as #1206 (`dd9efa3e6`), landing `landings/PLAN-KIT-11.md`; `pm-runtime` `runtime.kit` holds the intake driver over ports (`KitIntake`, `KitIntakeRecorder`, `KitIntakePorts`, level 1, the screening with `KitVerdictCache`, the labelling), `ReleaseLookup` follows the recorded release URL and "newer" is published after the pin; ADRs `runtime-kit/011` to `016`. THREE layer-3 majors (the unchanged-pin refusal, two defects of the recorder's take-back), see `## Open Defects`; carried by PLAN-KIT-12 deliverables 5 and 6.
- PLAN-KIT-12 (WS-04, 7, after KIT-06, 08, 10): default whitelist (the cut KIT-05 deliverable 3), level operations, checkout adoption, the epic's selection. Part of deliverable 3 exists since PLAN-KIT-11 (the `CHECKOUT` source kind, its pin form and origin; claim added 2026-12-24); its surface now names `runtime/kit/` as a directory. Carries the three PLAN-KIT-11 majors since 2026-12-25 (operator, deliverables 5 and 6) and the PLAN-KIT-13 major F1 with F2, F3 and F7 (operator, deliverable 7). Re-worded 2026-12-25: a project that detects nothing gets the shipped items of `general`, as the specification says, not an empty default. Since the landing of PLAN-KIT-13 a claim of its spec names the unchecked layer of a `refines` (F5).
- PLAN-KIT-13 (WS-04): SHIPPED 2026-12-25 as #1241 (`71bbc472e`), landing `landings/PLAN-KIT-13.md`; `pm-core` `core.kit` holds `DeliverableLabeller`, `TaskKitResolver` with `dryRun`, `TaskKitBound`, `PlanKit` and the explanation (`SourcedLabel`, `LabelMatch`); ADRs `core-kit/009` to `013`; no caller in the engine yet. ONE layer-3 major (F1, a detected technology reads as introduced), see `## Open Defects`. It also repaired `GitWithheldFiles` of `pm-provider-git` against a new `git-core` SNAPSHOT.
- PLAN-KIT-14 (WS-07, 5, no dependency): the three KIT-02 majors: owner-end hooks in `runtime.worker` and `runtime.workspace`, the upstream confinement (decided: a listed read set), the proxy's advisory nature. Since 2026-12-25 its spec names the removal port of #1223 and asks whether the withheld secret files of #1229 bind an upstream server too.
- PLAN-KIT-15 (WS-07, 4, after KIT-14): the KIT-02 minors on the same package.
- PLAN-KIT-16 (WS-06, 5, after KIT-13): the task record's `tools[]` producer (`PM-WATCH-DISP-90`), the plan kit, `adopt`, and since 2026-12-25 (operator, deliverable 5) the stored labels of a deliverable and the `kit_reasons` of a task (F6 of PLAN-KIT-13). The gate decides when it starts: on the morning of 2026-12-24 it shared 17 files (weight 16.0) with the closure epic's PLAN-CL-79, which merged the same day (#1214); its dependency PLAN-KIT-13 shipped 2026-12-25, and a claim of its spec names the merged types and what `owed-outside.adoc` books wrongly (F6). On 2026-12-25 it shares 26, 23, 14 and 12 files with the running PLAN-CL-106, 88, 60 and 107; the waits of 2026-12-21 for PLAN-CL-38, 41, 87 and 99 are over (`history.md` § "Watch: cross-check of 2026-12-21 over the 14 staged specs (relocated 2026-12-24)").
- PLAN-KIT-17 (WS-06): SHIPPED 2026-12-25 as #1255 (`4ad005890`), landing `landings/PLAN-KIT-17.md`; `CorpusValidator` refuses a `kit-item` item of a role outside `RoleCatalog.SHIPPED_ZERO_TOOL_ROLES` (`kit_item_role`), `MachineQualification` reads its block whole and `MachineQualificationSchemaParityTest` pins the bounds, `CoreGenerators.queueTaskScopes()` is new; ADRs `core-role/014`, `workflow-model/006`. No major; F1 (see `## Watches`) goes with PLAN-CL-109, F2 is a claim of PLAN-KIT-16.
- PLAN-KIT-18 (WS-07, 1, no dependency): the two dropped gate rewrites (288 and 291 files) in their own commit. Run it ALONE (the closure branch's rewrite landed as #1144; decided 2026-12-21), which the gate enforces: its surface is the main and test trees of three modules (corrected 2026-12-24: most files of both dropped rewrites are main sources), so it collides with every running plan and is admitted only into an empty running set. Re-grounded 2026-12-24: the carried rewrite is on `main` (#1133 and #1144), so the gate run is likely to rewrite little or nothing.
- PLAN-KIT-19 (WS-06): SHIPPED 2026-12-22 as #1171 (`2ea5f79de`), landing `landings/PLAN-KIT-19.md`; `pm-corpus` holds 20 `kit-item` items (ten pairs) and 6 `kit-labelling` items, guarded by `CorpusValidationTest`; the placement is repository ADR 037. No major; two minors are inputs of PLAN-KIT-17.

## Decisions

- 2026-12-16 — The kit work is its own epic, not a workstream of `pm-mcp-core-closure` (operator, 2026-12-16).
  Alternative: a kit workstream in the closure epic; rejected because of the Vision of that epic and the
  deliverable caps of its leftover plans. `parallelization_scope` 1 and plan profile `default` (operator, at `init`).
- 2026-12-16 — Not in this epic: the kit's git fetch of a pin (the providers epic, `pm-mcp-core-providers`), the
  `pm-e2e` native catalogue test and the D5 corpus items (plan-marshall-mcp), the kit's client side
  (`PM-WATCH-CLIENT-24`, `PM-WATCH-CLI-33`, in pm-mcp-clients). The catalogue mechanism the kit's templates ride on
  (item 1 of the message) is `PLAN-CL-93` of `pm-mcp-core-closure`, landed (#991): the kit's item 10 builds on it, and its Open Defect M2
  (the catalogue digest and `EffectiveConfiguration.catalogues` have no production caller) binds PLAN-KIT-01.
- 2026-12-16 — Decomposed at `origin/main` `186abed6b`: three workstreams, five plans, 18 deliverables, lane `runbook` on every row (operator,
  2026-11-27). Item 10 is split into the records (PLAN-KIT-01) and the pool process (PLAN-KIT-02), because a catalogue like
  `ReviewBotCatalogue` and a process lifecycle with confinement are two reviews.
- 2026-12-16 — Item 19 (an envelope closes on a different `tools[]`) stays here as deliverable 4 of PLAN-KIT-04 and does not travel back to
  `PLAN-CL-46` (orchestrator, confidence 85, the operator can reverse). Reasons: the spec of CL-46 declares no `tools[]` on its task record and
  no plan of either epic builds the per-task source, so moving the rule buys it no caller; it is one rule on one file the packer owns; and
  moving it means editing another epic's staged spec, which this orchestrator does not do. The landing of the packer rule says that its input
  stays empty until a `tools[]` source exists.
- 2026-12-16 — Item 18 (the unit text of D5, D6, D9: `kit-intake` terminals and the call states) is owed outside, as the message says: no
  engine work was found for it here, and the exhaustiveness rule it relies on (every call state routes all outcomes of the called unit) is
  no validator in `pm-workflow/src/main` either, so it lives in `StateCatalogueDriftTest` of plan-marshall-mcp (R24). No plan here.
- 2026-12-16 (handle-open, decided by the operator, proposal 1 of 3, recommended at confidence 60 against threshold 70) — The kit work no item
  of the message owns (the machine registry, `roadmap.adoc:902`; the intake driver, `:903`; the levels engine, `:906`; the selection per task,
  `:907`, or Milestone 9 for it) stays in THIS epic. Alternatives: leave it to another epic and tell the closure orchestrator; leave it open.
  Follow-up named, not staged: a second `decompose` of this epic after PLAN-KIT-01 has landed, because the registry's shape settles
  PLAN-KIT-05 deliverable 3 (shipped items and labels). Until then PLAN-KIT-05 keeps its licence to split deliverable 3 out.
- 2026-12-21 (analyze of PLAN-KIT-05, decided by the operator, option (b) of two) — The id of a shipped skill is its plain name; `shipped:<domain>/<name>`
  is a display form only. The kit item id grammar `^[a-z][a-z0-9-]{1,47}$` (`identifiers/02-registry-stores-to-web.adoc:195`) stays, and the merged
  `ProjectKit.ITEM_ID_PATTERN` and the `kit` schema patterns need no widening. Alternative not taken: widen the grammar to admit the `shipped:`
  form in `ProjectKit`, the schema and the fixtures. Consequence, named and not staged: the spec cell (and the wording in `kits/04` and
  `store-schemas/08` that puts shipped ids in the whitelist) must be corrected, and the plain names of shipped skills must not collide with an
  extension skill name on the same axis (a collision rule belongs to the registry the second `decompose` builds). The correction travels in the
  second `decompose`, ahead of PLAN-KIT-05 deliverable 3.
- 2026-12-21 (second decompose, on the operator's word: "distribute all open issues to existing or new plans"; plans staged, none emitted) — The kit
  work no plan had owned is decomposed: WS-04 the selection engine (KIT-06, 08, 12, 13), WS-05 the registry and intake (KIT-07, 09, 11), WS-06
  delivery and model-work leftovers (KIT-16, 17, 19), WS-07 hardening (KIT-10, 14, 15, 18); fourteen plans, 59 deliverables, none over the cap of 5,
  lane `runbook` on every row. The leftovers of the five shipped plans were folded into the plan on the same files rather than a plan of their own
  (the review bots limit plans per hour); only the gate rewrites stand alone, because they touch three test trees. Drafted by one read-only leaf
  against `origin/main` `2e4b02acc`, adjudicated here; claims are OBSERVED or HYPOTHESIS in each spec and re-ground at the plan's own verify-first.
  Every inventory item is placed (84 rows of the leaf's distribution): minors by landing id in the specs' deliverables, the three majors in KIT-14,
  the shipped-id correction and the plain-name rules in KIT-06, the cut deliverable 3 in KIT-12.
- 2026-12-21 (orchestrator, confidence 90) — The five "landing incomplete" Open Defects (`total_tokens` and `plugin_version` unknown, KIT-01 to KIT-05) are
  retired as not this repository's: the runbook lane's collector measures neither on the `opencode` harness. No plan here; the facts of each
  landing are in its record. STANDING RULE (operator, 2026-12-21): an unknown `total_tokens` or `plugin_version` is always ignored, here and in
  every later landing; no Open Defect is written for it.
- 2026-12-21 (handle-open, decided by the operator, proposal 1 of 4, recommended at confidence 70) — The read set of a local upstream server is a LISTED read set
  composed like a build job's, without the enrolment's build credential files and the home credential locations (PLAN-KIT-14 deliverable 4, M-B).
  Alternatives: keep the enumerated read set and extend the deny list; keep it and record it as advisory; leave it open.
- 2026-12-21 (handle-open, decided by the operator, proposal 1 of 3, recommended at confidence 75 after the question was restated) — The release URL of a
  source is recorded WHEN THE ITEM IS ADDED (`kit add` carries a `release_url`, or an explicit none, for an archive or release-asset source); `kit check` reads
  the recorded URL and derives nothing; "newer" means a release published after the recorded pin (a required `published` timestamp), never string
  inequality; a source recorded with none answers `no_release_source`. Built by PLAN-KIT-09 (the record member) and PLAN-KIT-11 deliverable 1.
  Alternatives: optional at add time with no explicit none (a source is then silently never checked); leave it open.
- 2026-12-21 (handle-open, decided by the operator, proposal 1 of 4, recommended at confidence 70) — The `kit-item` corpus items live in `pm-corpus` of THIS
  repository, as the roadmap and `CLAUDE.md` say; this supersedes the decision of 2026-12-16 that left them with `plan-marshall-mcp`. PLAN-KIT-19 is no longer weak
  and corrects the `owed-outside.adoc` row. Alternatives: `plan-marshall-mcp` (KIT-19 retired); split by model-facing against engine-facing; leave it open.
- 2026-12-21 (handle-open, decided by the operator, proposal 1 of 4, recommended at confidence 75) — A corpus item with topic `kit-item` for a role that is not
  `zero_tool` is REFUSED at corpus load with a named reason (PLAN-KIT-17 deliverable 1; the guard test of PLAN-KIT-19 deliverable 4 relies on it). Alternatives: give
  the item back to `own`; keep the silent gap and document it; leave it open.
- 2026-12-21 (handle-open, decided by the operator, proposal 1 of 4, recommended at confidence 65) — The shipped-labels build check FAILS on a shipped skill name that
  is no kit item id or that two domains both ship (`shipped_name_not_an_id`, `shipped_name_duplicate`, PLAN-KIT-06 deliverable 2); the assembly renames the skill, and the
  owed-outside row says its next build fails if an existing name violates. The id grammar and the `kit` schema patterns stay. Alternatives: warn first and fail from
  the next release; widen the id grammar to the short-name grammar; leave it open.
- 2026-12-21 (handle-open, decided by the operator, proposal 1 of 3, recommended at confidence 60) — The compiled default of an absent `ecosystems` member stays
  `["general"]`; "`docs` is chosen by default" in the Kits specification is the onboarding's proposal, not the code's fallback, and PLAN-KIT-10 deliverable 3 states it in
  the spec and pins it with a test. Alternatives: `["general", "docs"]` as the compiled default; leave it open.
- 2026-12-21 (handle-open, decided by the operator, proposal 1 of 3, recommended at confidence 80) — `workerEnded` takes the GENERATION id, equal to the job id, not the
  stable worker name: a restarted worker is a new owner and its previous-generation `per_worker` servers end with it (PLAN-KIT-14 deliverable 1, documented and pinned by a test).
  Alternatives: the stable worker name; leave it open.
- 2026-12-21 (handle-open, decided by the operator, proposal 1 of 3, recommended at confidence 80, restated after #1144 `0395cddc2` landed on `main`) — PLAN-KIT-18
  stays a plan with a verify-first: the gate runs on the then-current `main`, and the plan closes without a commit, recorded as already clean, if it rewrites nothing. It no
  longer waits for the closure branch `chore/cl-38-pre-commit-rewrites`, whose rewrite landed; it still runs alone. Alternatives: retire it now; leave it as written.
- 2026-12-21 (orchestrator, recorded not decided) — Owed outside, not plans of this epic: the assembly's registration of the owner-end listeners, the drain
  participant, the artifact-set record writer and the adaptation to `ModelJob`/`ModelQueue` carrying `Scope`, the model-call adapters of the intake
  ports, the role artifact `kit-labeller` and the prompt `kit-item`, the real labels and short names of the shipped descriptors
  (`plan-marshall-mcp`); the onboarding's write of `kit` and `ecosystems`, `pm-operator kit` and the forms, real `pm-exec` enforcement
  (`pm-mcp-clients`); the git fetch of a pin (`pm-mcp-core-providers`); the roadmap statuses and the user documentation of the kit
  (`plan-marshall-documentation`); the public data set rows (`pm-mcp-verification`). Each plan records its own rows in `doc/plans/owed-outside.adoc`.
- 2026-12-22 (operator: "for the next plans until further notice we change to run at fable with .claude/skills/land-spec/SKILL.md as actual command") — Every plan
  emitted from now on is `/land-spec <spec>`, pasted into a session on Fable (the operator sets the effort, their word of the same day); this replaces the runbook-lane form of 2026-11-27. PLAN-KIT-09 had started, kept
  its lane and landed the same day. Adapted: the 12 other staged specs (First Instruction, build and Sonar lines after the skill's gates, "outline" wording, Hand-Off Command; the waits of KIT-16
  and KIT-17 for PLAN-CL-38 removed, landed as #1141; the 100-file split named in KIT-18). No deliverable and no "Done when" changed, except that KIT-19
  deliverable 4 names both `owed-outside.adoc` rows instead of one. Orchestrator's choices, the operator can reverse them: the First Instruction binds the rule
  ids a spec cites, and those `land-spec` cites, to the closure epic's `standing-rules.md`, because the kit specs cited R10 to R13 with no file behind them; the row `lane` is
  `runbook`, because the vocabulary has no `land-spec` and the skill uses that lane's worktree and inbox.
- 2026-12-25 (operator: "1: yes 2: yes 3. yes") — The seven open layer-3 majors get a carrier: PLAN-KIT-10 takes the one of PLAN-KIT-06 (deliverable 6) and the three of PLAN-KIT-08
  (deliverables 7 and 8), 8 in all, the leftover cap; PLAN-KIT-12 takes the three of PLAN-KIT-11 (deliverables 5 and 6), 6 in all. Orchestrator's choices in the wording, the operator can reverse them:
  `docs` from a file is shown at the level of the project and never on the module record (a Java task without a document must not get `docs` items), and where a probed file is carried is an ADR of the plan,
  because `files` is stored and compared by the drift report. Alternatives not taken: a shared leftover plan of its own; leaving them open.

## Open Defects

- 2026-12-19 to 2026-12-21, the five "landing incomplete" defects of PLAN-KIT-01 to KIT-05: RETIRED, not this repository's (see `## Decisions`, 2026-12-21). `history.md:97-109`.
  [keep: open_item — the standing rule of 2026-12-21 (unknown `total_tokens` and `plugin_version` are ignored) applies to every later landing; the entry is its record]
- 2026-12-20, PLAN-KIT-02 layer-3 majors M-A (owner-end events), M-B (upstream confinement), M-C (egress advisory): carried by PLAN-KIT-14, deliverables 1 to 5; the assembly's registration of the listeners and the real `pm-exec` enforcement are owed outside. Open until KIT-14 lands; M-B is decided (a listed read set, see `## Decisions`). `history.md:117-124`.
- 2026-12-22, PLAN-KIT-06 layer-3 major L3-1: `ShippedLabelsCheck.checkShippedNames` (`ShippedLabelsCheck.java:386-405`) keys its `owners` map by the short name and guards on `previous.descriptor().equals(descriptor)`, so a skill listed by two descriptors is a false `shipped_name_duplicate` (and a false `shipped_name_not_an_id` per listing descriptor) while two same-short-name skills of different domains inside ONE descriptor are not reported. Latent until the assembly's build test enforces an empty result (owed outside). The fix compares the skill id and drops the descriptor guard, with a shared-skill control and a same-descriptor collision control; carried by PLAN-KIT-10 deliverable 6 (operator, 2026-12-25). `landings/PLAN-KIT-06.md`.
  [keep: open_item — the carrying plan is staged; open until PLAN-KIT-10 has landed]
- 2026-12-24, PLAN-KIT-11 layer-3 majors L3-1 to L3-3 (`landings/PLAN-KIT-11.md`, all re-read at `dd9efa3e6`). L3-1: `KitIntake.java:276-279` refuses with `pin_unchanged` every `add` or `update` whose content is the same, and a `remote` pin is the tool-list digest, so a registered server cannot get a new credential or a new address unless its tool list also changes (`kits/02-intake.adoc:29` says a re-add at another destination is recorded as not authenticated); the same holds for a skill whose release URL, location or licence is corrected. L3-2: when the credential write fails and the take-back's own credential call fails too, `KitIntakeRecorder.java:284-287` reports "the entry could not be taken back; remove the item" although `undone()` (`:326-327`) has already reverted or removed the entry, and `staged.restore()` is skipped, so a skill's files stay. L3-3: the take-back restores `intake.recorded()` (`:223`, `:327`), the entry as it was when the intake STARTED, so a change another writer made to the same item before the confirmation (a `refused` status, another update's pin) is undone. Minors on the same method are edges of the fix: L3-4 (the entry is reverted before the shipped override, so the store refuses), L3-5 (a fault before the credential write leaves the old destination's secret under an entry that names the new one), L2-1 (the "invalid verdict" test never reaches the closed-list check). Reported to the operator 2026-12-24; carried by PLAN-KIT-12 deliverables 5 and 6 (operator, 2026-12-25). A question beside it, L1-1: the verdict cache is keyed by the text digest alone although the verdict is judged against the item's declared purpose (`model-work/07-untrusted-text-screening.adoc:95`), a correction of the specification.
  [keep: open_item — the carrying plan is staged; open until PLAN-KIT-12 has landed]
- 2026-12-25, PLAN-KIT-08 layer-3 majors L3-1, L3-3, L3-5 (`landings/PLAN-KIT-08.md`, all re-read at `b862ef79d`). L3-1: `oci` and every operator rule with `file_exists` never hold on a crawled project, because the crawl puts only descriptors, source and test directories, plugin names and link targets into a module's `files` (`DiscoveryParsers.java:210,248,269,280,298`) and `DiscoveredModuleFacts.fileExists` asks that set; ADR `core-discovery/013` and `core-discovery.adoc` say that a `Dockerfile` changes a fresh crawl. L3-5 (seed of PLAN-KIT-06): the rule of `sveltekit` asks for a coordinate that contains `sveltekit`, the package is `@sveltejs/kit` (`KitVocabulary.java:506`), against the first row of the specification's match table. L3-3: `DetectedKit` takes a project's ecosystems from the build systems alone, the specification says build systems and files (`kits/03-labels-and-match.adoc:97`), so a project of `pom.xml` and `README.md` has no `docs` and a default whitelist would leave the `docs` items out. Edges: L2-1 (no test runs a file rule through the crawl), L3-6 (`requirements` and `plantuml` detected on every `doc/` tree), L3-7 (substring rules: `circuit-breaker` is `javascript-cui`). Reported to the operator 2026-12-25; carried by PLAN-KIT-10 deliverables 7 and 8 (operator, 2026-12-25).
  [keep: open_item — the carrying plan is staged; open until PLAN-KIT-10 has landed]
- 2026-12-25, PLAN-KIT-13 layer-3 major F1 (`landings/PLAN-KIT-13.md`, re-read at `71bbc472e`): `DeliverableLabeller.introductions` (`DeliverableLabeller.java:153-167`) asks the labels left after the narrowing by files, not the module record. A module that detects `sveltekit`, a deliverable that changes only `*.ts` files and an outline that adds `sveltekit` give the finding `introduced_technology_without_file`, which holds the outline gate, although nothing is introduced; ADR `core-kit/009:44` names that addition as the way to the `sveltekit` items and ADR `core-kit/010:26` makes it a finding. Latent: no caller yet. Carried by PLAN-KIT-12 deliverable 7 (operator 2026-12-25), with the sentences of F7 and the edges F2 and F3. Beside it a gap (F6): the labels with their sources in the outline record and the explanation in the task record are booked as owed to `plan-marshall-mcp`, although the records are in this repository; carried by PLAN-KIT-16 deliverable 5 (operator 2026-12-25).
  [keep: open_item — the carrying plans are staged; open until PLAN-KIT-12 and PLAN-KIT-16 have landed]

## Watches

- Minors of the shipped plans are carried by the plans below and stay in their landing records; each item is a deliverable or a stated edge of one, so none is chased here.
  [keep: open_item — PLAN-KIT-10, 14, 15 and 16 are staged; the entry stays until each has landed]
  KIT-01 (`history.md:128-133`) by PLAN-KIT-10 (the verdict for an absent template, `patch` against replace, the required-member order, duplicate-key tests, the pin form). KIT-02 (`history.md:134-141`) by PLAN-KIT-14 (L3-3, an owner ended before a start) and PLAN-KIT-15 (the rest, and whether concurrent callers of a `shared` handle are serialised). KIT-03 (`history.md:142-150`) by PLAN-KIT-07 (shipped 2026-12-23, #1192: credential, proxy, digest and `Duration`, archive name, scan and span unit, the test that cannot fail) and PLAN-KIT-11 (shipped 2026-12-23, #1206: `releaseUrl`, the lookup comparison, the `Duration` calls of `ReleaseLookup`). KIT-04 (`history.md:151-160`) by PLAN-KIT-17 (shipped 2026-12-25, #1255: `kit-item` topic rule, machine qualification checks, the weak tests, the generator) and PLAN-KIT-16 (the `tools[]` source). KIT-05 (`history.md:161-170`) by PLAN-KIT-10 (the `ecosystems` and `ProjectKit` leftovers, the schema id, the cross-module path) and PLAN-KIT-06 (the spec wording).
- 2026-12-22, minors of the shipped PLAN-KIT-06 (`landings/PLAN-KIT-06.md`: L1-2 to L1-5, L2-1 to L2-5, L3-2 to L3-8): the schema carries the item-id grammar five times and not three; a shipped plain name is not guarded against a server id; `ShippedLabelsCheck.check` only returns violations, so the build failure exists once the assembly calls it; test gaps (no exactly-48-character control, no `KitOrderTest`, three `KitVocabulary` refusals untested, `ProvidesCheckTest` uses literal ids); `KitVocabulary` seed order comes from `Set.of`; `addLabel` extends the closed concern vocabulary; a refiner in a lower layer than its target throws a misleading "form a cycle"; a replacement cycle drops both items. The ordering and replacement edges (L3-4, L3-5) are inputs of PLAN-KIT-12, which validates replacement maps; PLAN-KIT-13 shipped 2026-12-25 and orders a selection without a check of the layer (its F5).
  [keep: open_item — PLAN-KIT-12 is staged and builds on the edges named; the entry stays until it has landed]
> ↪ Archived to history.md § "Watch: minors of the shipped PLAN-KIT-09 (relocated 2026-12-24)" — PLAN-KIT-09 minors: PLAN-KIT-11, the plan the entry waited for, shipped 2026-12-23 (#1206); the minors stay in `landings/PLAN-KIT-09.md`
> ↪ Archived to history.md § "Watch: minors of the shipped PLAN-KIT-19 (relocated 2026-12-25)" — PLAN-KIT-19 minors: PLAN-KIT-17, the plan the entry waited for, shipped 2026-12-25 (#1255); the minors stay in `landings/PLAN-KIT-19.md`
> ↪ Archived to history.md § "Watch: minors of the shipped PLAN-KIT-07 (relocated 2026-12-24)" — PLAN-KIT-07 minors: PLAN-KIT-11, the plan the entry waited for, shipped 2026-12-23 (#1206); the minors stay in `landings/PLAN-KIT-07.md`, the proxy selector is owed outside (row in `doc/plans/owed-outside.adoc`)
- The two dropped gate rewrites (288 files of KIT-04, 291 of KIT-05): PLAN-KIT-18, run alone; the closure branch's rewrite landed as #1144 (one file), so the plan starts with the gate run and closes without a commit if nothing is left.
- GAP and technology evidence (`history.md:171-180`), decided 2026-12-16: the registry stores are PLAN-KIT-09, the labels and match rule PLAN-KIT-06, the intake driver PLAN-KIT-11, the levels engine PLAN-KIT-12, the selection per task PLAN-KIT-13 and PLAN-KIT-16, the technology detection and its evidence PLAN-KIT-08 (the display of the evidence in PLAN-KIT-13). Done when those plans have landed.
  [keep: open_item — the entry stays until KIT-12 and 16 have landed; KIT-06 and KIT-09 landed 2026-12-22, KIT-11 on 2026-12-23, KIT-08 on 2026-12-24, KIT-13 on 2026-12-25]
- 2026-12-24, minors of the shipped PLAN-KIT-11 (`landings/PLAN-KIT-11.md`: L1-2, L2-2 to L2-4, L3-6 to L3-15): a template version update or an address change without a restated credential deletes the stored one without saying so; a rejected server intake can still be confirmed; a reinstall at the same pin resets `recordedAt`; every `UncheckedIOException` of the digest step reads `source_unreachable`; oversize files do not count toward the 16-file limit; eight reason codes of the driver are in no specification file; `KitIntakeRecorder.server` returns `@Nullable`; test gaps beyond the landing's own list. The adoption of PLAN-KIT-12 deliverable 3 builds on this driver.
  [keep: open_item — PLAN-KIT-12 is staged and builds on this package; the entry stays until it has landed]
> ↪ Archived to history.md § "Watch: cleanup of 2026-12-24 (relocated 2026-12-25)" — superseded by the cleanup of 2026-12-25 (see `## Watches`)
> ↪ Archived to history.md § "Watch: cross-check of 2026-12-21 over the 14 staged specs (relocated 2026-12-24)" — the cross-check of 2026-12-21 is superseded by the one of 2026-12-24 (see `## Watches`)
> ↪ Archived to history.md § "Watch: collisions with other epics (relocated 2026-12-25)" — PLAN-KIT-08, the plan the entry waited for, landed 2026-12-24 (#1221) with no conflict of the record shape
- 2026-12-25, minors of the shipped PLAN-KIT-08 (`landings/PLAN-KIT-08.md`: L1-2, L2-2 to L2-4, L3-2, L3-6 to L3-10): a path claim `doc` ties with `*.md` on a file and a module's claim brings no ecosystem (L3-2, an input of PLAN-KIT-13 and in its spec); two of the three specification examples pass a value the code does not compute; an old record without kit facts reads as "none"; the attributor takes raw claims the merge would drop.
  [keep: open_item — PLAN-KIT-13 landed 2026-12-25 and has fixtures for L3-2 (a tie outside a `docs` module is still open, its F2); PLAN-KIT-10 is staged and carries L3-6 and L3-7; the entry stays until it has landed]
- 2026-12-25, minors of the shipped PLAN-KIT-13 (`landings/PLAN-KIT-13.md`: F4, F5, I2, I3; F2, F3 and F7 are in PLAN-KIT-12 deliverable 7): the explanation of a narrowed tool omits the server's label; a `refines` against the layer order makes the resolver throw (a claim of PLAN-KIT-12). I1 (a project root inside an ignored directory has no secret file listed) is older and was sent to `pm-mcp-core-closure`.
  [keep: open_item — PLAN-KIT-12 is staged and works on the same package; the entry stays until it has landed]
- 2026-12-25, F1 of the shipped PLAN-KIT-17 (`landings/PLAN-KIT-17.md`): `MachineQualification` (Javadoc), `workflow-model.adoc` and ADR `workflow-model/006` say an undeclared member of `machine-config.json` is tolerated because the codec keeps it; the specification calls such a file invalid, and the running PLAN-CL-109 makes the codec refuse it. Sent to that plan through the inbox of `pm-mcp-core-closure`. Check when PLAN-CL-109 has landed: if the three places still give the old reason, their correction goes to a staged plan here.
  [keep: open_item — PLAN-CL-109 of `pm-mcp-core-closure` is running; the entry stays until it has landed and the three places are checked]
- 2026-12-25, cleanup: the eight staged specs re-grounded at `93e3ee58e` by one read-only leaf (53 verdicts persisted: 37 corroborated, 1 contradicted and re-scoped in place, 15 unverifiable). Re-scoped: KIT-13 claim 1 (PLAN-KIT-08 now produces the record's ecosystems and technologies and the file attribution). Deliverable texts corrected: KIT-12 deliverable 1 (no empty default, `general` items), KIT-13 deliverable 1, KIT-14 deliverables 2 and 4, KIT-18 deliverable 1 (the closure branch is gone). Claims added: KIT-12 (what `DetectedKit` gives and lacks), KIT-13 (four edges). Moved line numbers corrected in KIT-10, 12, 14, 16, 17. Surfaces: `ConfigFileKindPinTest` of `pm-runtime` in KIT-12, ADR 035 in KIT-14. Told and not changed, because it is no file of this ledger: `.claude/skills/land-spec/SKILL.md:68-69` says the kit epic has no First Instruction, but every staged spec has one.
  [keep: open_item — the record of this cleanup, until the next one replaces it]
> ↪ Archived to history.md § "Watch: the eight open questions, all decided 2026-12-21 (relocated 2026-12-24)" — all eight questions are decided and each decision stands in `## Decisions`

<!-- condensed: history.md -->
