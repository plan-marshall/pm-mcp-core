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

- Shipped: 19 of 24 plans (PLAN-KIT-01 to 15, 17, 19 to 21; the last is #1391 of 2027-01-02), each with its landing record `landings/PLAN-KIT-NN.md`; WS-01 to WS-05 are complete. `history.md:810`.
- What they built is latent for the most part: the callers are the assembly's and the clients', one row each in `doc/plans/owed-outside.adoc`.
- Overlaps the cross-check reports for every KIT plan are the shared documents (`doc/Traceability.adoc`, `doc/plans/README.adoc`, `doc/plans/owed-outside.adoc`, `doc/implementation-watch/`), each an append on the KIT side. `history.md:278`.
- PLAN-KIT-16 (WS-06, 5): the kit on the task record and in the plan instance, `adopt`, the delivery rules, the stored labels. Waits for PLAN-SE-10 and PLAN-CL-127; not beside PLAN-SE-06 to 08 and 12 to 20. `history.md:1018`.
- PLAN-KIT-23 (WS-06, 5): screening of an intake, the kit's levels, F4 and F7 of PLAN-KIT-20. May run beside PLAN-KIT-22, never beside PLAN-KIT-24. Q1 is answered (2027-01-02); no question is open. `history.md:1019`.
- PLAN-KIT-24 (WS-08, 6): the unattended update itself and the leftovers of PLAN-KIT-21; after PLAN-KIT-22 and PLAN-CL-121. `history.md:1020`.
- PLAN-KIT-22 (WS-08, 6): fixed environment values and the licence of a server template, four leftovers of PLAN-KIT-20. Runs since 2027-01-02. `history.md:1021`.
- PLAN-KIT-18 (WS-07, 1): the two dropped gate rewrites; runs ALONE, with an empty running set of all epics. `history.md:818`.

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
- 2026-12-26 (operator) — The write of the status `refused` on the read that refuses a registered skill (decided for the specification by #1267, sent by `pm-mcp-core-closure` and by the document review) is PLAN-KIT-16 deliverable 6. Alternatives: PLAN-KIT-12, sooner but larger; an open defect without a plan. Two minors of PLAN-KIT-10 (F1, F2) become PLAN-KIT-12 deliverable 8 although minors normally stay in the record, because F2 feeds the default whitelist that plan builds.
- 2026-12-27 (operator) — A skill the project itself brought stays in effect in an epic that holds it when the project denies it, until the epic denies it too: the epic may adopt such a skill for itself alone, and the stored data cannot tell that from an inherited one. ADR `runtime-kit/019` stands; the sentence of `kits/04-levels-and-selection.adoc:51` and the Javadoc of `EpicSelectionStore` are corrected (PLAN-KIT-16 deliverable 7). Alternative not taken: the project's denial wins everywhere.
- 2026-12-27 (operator) — The leftovers F1 to F5 of PLAN-KIT-12 are PLAN-KIT-16 deliverable 7; the marker of the first condense was removed for a second snapshot. Alternatives: the leftovers in the landing record only; no second snapshot.
- 2026-12-27 (operator) — Level 1 of the intake runs its strict check over the texts inside the schemas and annotations of an upstream tool, technical values exempt; the purpose of an item joins the key of the verdict cache. Both are PLAN-KIT-16 deliverable 8. Alternatives not taken: the bounds suffice and Job Runtime 03 is narrowed; the text alone decides a verdict; leaving either open.
- 2026-12-28 (orchestrator, under the operator's leftovers rule of 2026-12-13; the operator can reverse) — F2 to F4 of PLAN-KIT-14, false or incomplete sentences in documents, are PLAN-KIT-15 deliverable 5, which brings it to the cap of 5. F1 changes behaviour and was asked (next entry). Alternative not taken: a plan of its own.
- 2026-12-28 (operator: "analyze, cleanup, condense, land and emit") — The marker of the second condense was removed for a third snapshot.
- 2026-12-28 (operator, option 1 of 3, recommended at confidence 85) — A template with `egress_hosts` must name `HTTPS_PROXY`; `HTTP_PROXY` alone is refused. Part of PLAN-KIT-15 deliverable 5. Alternatives not taken: correct the ADR alone; leave it open.
- 2026-12-28 (operator, option 1 of 3, recommended at confidence 90) — PLAN-KIT-15 is emitted; the overlap with PLAN-CL-108 in `job-runtime/02` was on other lines, and that plan had merged (#1303) before the emit was written.
- 2026-12-28 (operator: "analyze, cleanup, condense, land") — The marker of the third condense was removed for a fourth snapshot.
- 2026-12-28 (orchestrator, confidence 92, under the operator's leftovers rule of 2026-12-13; the operator can reverse) — F2 and F7 of PLAN-KIT-15 are not staged: PLAN-KIT-16 is at its cap, PLAN-KIT-18 changes nothing by hand, and two sentences and one log record need no plan of their own. They wait for the one shared leftover plan, together with what PLAN-KIT-16 leaves. The leaf's one major (F1, the descriptor test) is graded a minor, because the case the spec names fails that test and another test of the class covers the rest.
- 2026-12-29 (operator, option 1 of 3, recommended at confidence 80) — The two messages `t3-code-ingestion-2026-12-28-001` (`tools_changed`) and `agent-supply-chain-ingestion-2026-12-29-001` (`program_unverified`, consents to updates) become two new plans in WS-08: PLAN-KIT-20 takes every way an item becomes `refused`, deliverable 6 of PLAN-KIT-16 included, and PLAN-KIT-21 the updates under a remembered consent. Alternatives not taken: keep deliverable 6 in PLAN-KIT-16 and add the changed tools to it; open defects without a plan. Decision 4 of the second message, the unattended upgrade of the runtime, needs nothing here: `closing-register.md` of `pm-mcp-core-closure` holds it as blocked outside.
- 2026-12-29 (orchestrator, confidence 92, under the operator's leftovers rule of 2026-12-13; the operator can reverse) — F2 and F7 of PLAN-KIT-15 are PLAN-KIT-20 deliverable 6, because that plan now works in `runtime.upstream`; the shared leftover plan is not needed for them.
- 2026-12-29 (operator, option 1 of 3, recommended at confidence 70) — A server package whose installation prefix is a shared directory (a system directory, the home or a directory above it, a shared directory of the home such as `~/.local`) is refused with `program_unverified`; it is installed in a directory of its own or pinned as an executable (PLAN-KIT-20 deliverable 4). Alternatives not taken: verify the program file alone; leave it open.
- 2026-12-29 (operator, option 1 of 4, recommended at confidence 65) — An argument of a local server's start command that names an existing file outside what the pin covers is refused with `program_unverified`; a directory is allowed (PLAN-KIT-20 deliverable 4). Accepted cost: a data file as an argument is refused too. Alternatives not taken: a list of interpreters refused as the program; a warning at the intake; leave it open.
- 2026-12-29 (operator, option 1 of 4, recommended at confidence 70) — An unattended update notices a changed licence by what the item contains: a licence file added, removed or changed, or another `license` member in the frontmatter of `SKILL.md`, waits for the operator (PLAN-KIT-21 deliverable 4). For a server the question was reopened and answered on 2026-12-30 (entry below): the statement that no server reaches an unattended update was wrong (`07-catalogues.adoc:465-469`). Alternatives not taken: drop the condition; the publisher states it in the release document; leave it open.
- 2026-12-30 (operator, option 1 of 3, recommended at confidence 75) — The message `tools-and-sandboxes-ingestion-2026-12-29-001`: fixed environment values of a server template (item 1) become a new plan, PLAN-KIT-22, after PLAN-KIT-20; what a licence was read from and what a call to a remote server sends (items 2 and 3) become deliverables 6 and 7 of PLAN-KIT-21, which then has 7. Item 4, no remote server in a release, needs no code: `ShippedItem` cannot express a server. Alternatives not taken: all three in the new plan; open defects without a plan.
- 2026-12-30 (orchestrator, confidence 92; the operator can reverse) — In PLAN-KIT-22: `env_values` is a list of entries, because a JSON object that names a member twice makes the whole document unreadable here; a name of the runtime is compared without regard to case, so `https_proxy` is refused too; the values of the redaction registry are handed to the load of the catalogue, because the specification refuses the record there and `SanityRun` already takes them that way. The last point settles a question announced to the operator as open. Fixed variables that load code from outside the pin (`NODE_OPTIONS` and its like) were left to the operator, who decided them the same day (below).
- 2026-12-30 (operator, option 1 of 4, recommended at confidence 65) — The template of a local server states its licence, and an unattended update waits where it differs from the recorded one or is not stated (PLAN-KIT-22 deliverable 5 the member, PLAN-KIT-21 deliverable 4 the comparison). This closes the question reopened the same day. PLAN-KIT-21 therefore waits for PLAN-KIT-22. Accepted cost: a licence forgotten when the version of a record is changed goes unnoticed. Alternatives not taken: server updates always wait; no licence condition for servers; leave it open.
- 2026-12-30 (operator, option 1 of 4, recommended at confidence 65) — A server template cannot fix a variable that makes a program load code from outside the pin: PLAN-KIT-22 deliverable 2 refuses a closed list of names (the system loader, Node, Python, Java, Ruby, Perl, the shells). Accepted cost: a harmless use of such a variable is refused too, and a variable missing from the list passes. The list itself is the orchestrator's; every name starting with `PYTHON` follows the rule `ProfileValidator` has for harness profiles. Alternatives not taken: refuse a value that names a file outside the pin; accept such variables; leave it open.
- 2026-12-30 (orchestrator, confidence 93; the operator can reverse) — The message `doc-review-2026-12-30-001`: the consent `scan_toolchains` folded into PLAN-KIT-21 deliverable 1, the length of a `server_id` into its deliverable 6, because that plan changes both files already. The message names the schema alone; `KitGrammar.SERVER_ID` admits one character as well. Its third item, the old words in `server-template-v1.schema.json:48`, is in PLAN-KIT-20 deliverable 4 since it was staged. #1363 moved the records of the catalogues to `08-catalogue-records.adoc`; PLAN-KIT-20 and 22 cite the new file.
- 2026-12-30 (orchestrator) — The message `pm-mcp-core-shared-engine-001`: PLAN-SE-02 has landed; the citations of PLAN-KIT-16 follow the moved classes. PLAN-KIT-18 names none of them.
- 2026-12-30 (operator: "from now on, emit runbook-lanes again") — Every emit is `/plan-marshall-runbook-lane plan=<spec>` again; this replaces the `/land-spec` form of 2026-12-22. The five staged specs carry the new command and state their build and Sonar rules themselves. The lane reads a spec from the ledger worktree first (`spec_source: ledger_worktree`), so an emit no longer waits for a landing of the ledger.
- 2026-12-30 (operator: "for the runbook, consider decomposing the plans again, saying at most 6 deliverables (soft cap). If necessary create additional plan") — A plan holds at most 6 deliverables, a soft cap; this replaces the cap of 5 from scratch and of 8 with additions. PLAN-KIT-16 (7) keeps its deliverables 1 to 5; its 7 and 6 became PLAN-KIT-23 (4: 7a, 7b, 6b, 6a with 6c). PLAN-KIT-21 (7) keeps the recorded facts as 5 (its 1, 2, 6, 7 and the two additions of the same day as a deliverable of their own); its 3, 4 and 5 became PLAN-KIT-24 (5: its 4 is cut into the conditions, the licence and the run). Entries dated before name the old numbers. PLAN-KIT-20 stays as emitted, at 6: its seam would be the program check with the leftovers of the pool (4 and 6). No deliverable and no "Done when" was dropped.
- 2026-12-31 (orchestrator) — The message `shared-engine-split-2026-12-30-001`: the six staged plans of `pm-mcp-core-shared-engine` became seventeen, with numbers up to PLAN-SE-20. Checked against their specs with the cross-check: PLAN-KIT-16 runs beside none of PLAN-SE-06 to 08, 10 and 12 to 20; the message leaves out 12 and 13, which change `PlanInstanceComposer` and a golden test of `workflow.plan`. PLAN-KIT-18 runs alone in any case. No scope changes.
- 2027-01-01 (operator: "analyze, cleanup, condense, handle-open, land and emit") — The marker of the fourth condense was removed for a fifth snapshot.
- 2027-01-01 (orchestrator, confidence 92, under the operator's leftovers rule of 2026-12-13 and the cap of 2026-12-30; the operator can reverse) — The leftovers of PLAN-KIT-20 go to the plans that work at the same place: F1, F3, F8 and F12 into PLAN-KIT-22 (deliverable 6, now at the cap), F4 and F7 into PLAN-KIT-23 (deliverable 5), F6 into PLAN-KIT-24 deliverable 4, F11 into its deliverable 5. F2, F5, F9 and F10 stay in the landing record. Alternative not taken: a plan of their own.
- 2027-01-01 (orchestrator, confidence 92; the operator can reverse) — PLAN-KIT-22 waits for PLAN-KIT-21, which it could precede before: both need the closed values of `read_from`, and one enum in `core.kit` serves both. PLAN-KIT-24 waits for both as before.
- 2027-01-01 (operator, option 1 of 4, recommended at confidence 70) — A relative argument of a local server's start command that names a file of the project refuses that start alone and never marks the item `refused`; an absolute one marks it as before (PLAN-KIT-22 deliverable 6). This narrows the decision of 2026-12-29. Accepted cost: the server does not start in that project while the file exists. Alternatives not taken: check only what looks like a path; forbid relative file arguments in the template; leave it open.
- 2027-01-02 (operator: "analyze, cleanup, condense, handle-open, land and emit. Use land-spec for the plans") — Every emit is `/land-spec <spec>` again, without an effort; this replaces the runbook lane of 2026-12-30. The five staged specs carry the new command and name the gates of that skill. `/land-spec` reads the spec in the main checkout first, so an adapted spec lands before its emit. The row `lane` stays `runbook`, because the vocabulary has no other word.
- 2027-01-02 (operator, the same words) — The marker of the fifth condense was removed for a sixth snapshot.
- 2027-01-02 (orchestrator, confidence 93, under the operator's leftovers rule of 2026-12-13 and the cap of 2026-12-30; the operator can reverse) — The leftovers of PLAN-KIT-21 are PLAN-KIT-24 deliverable 6 (now at the cap), because that plan builds on the same code; F10 goes into its deliverable 4, F5 is a watch. Alternative not taken: a plan of their own.
- 2027-01-02 (orchestrator, confidence 91; the operator can reverse) — F1 of PLAN-KIT-21: the pin of a later release takes the place of the one an item waits with, as the specification says; and an item updated from a release's pin is compared with the instant that release was published, not with the moment of its confirmation, so that a release published in between is not hidden. Alternative not taken: only the first half, which leaves that release hidden until the next one.
- 2027-01-02 (orchestrator, confidence 91; the operator can reverse) — F2 and F6 of PLAN-KIT-21: what a call to a remote server sends counts the fields inside a nested parameter as well, and a schema that did not change but for its descriptions is always unchanged. Alternatives not taken: the top level alone, which hides a new field inside an object; a closed schema as a condition, which shuts out servers that state none. No route makes a remote server `update_available` today, so the rule has no trigger yet.
- 2027-01-02 (orchestrator, confidence 92; the operator can reverse) — In PLAN-KIT-22: a credential variable is compared without regard to case for a fixed value; the lists of `ProfileValidator`, `EnrolmentPolicy` and `SecretRedactor` stay; the values of the redaction registry go into the descriptor of the catalogue, so that an operator's change is refused like a load.
- 2027-01-02 (operator, option 1 of 3, recommended at confidence 80) — An update of a skill whose description changed screens every file again and not the changed files alone (PLAN-KIT-23 deliverable 2). Accepted cost: more model calls for those updates. Alternatives not taken: keep the changed files alone and state the limit; leave it open.
- 2027-01-02 (orchestrator, confidence 91; the operator can reverse) — How that is seen: the recorded description is read from the installed `SKILL.md` at its recorded digest, and where that fails every file is screened. Alternative not taken: a new member of the registry, which changes its schema beside PLAN-KIT-24.

## Open Defects

- F1 of PLAN-KIT-20 (major, in the specification): a relative argument that happens to name a file of the project marks a local server `refused` on the whole machine. Latent. Decided 2027-01-01: only that start is refused; carried by PLAN-KIT-22 deliverable 6. `history.md:939`.
  [keep: open_item — open until PLAN-KIT-22 has landed]
- F3, F8 and F12 of PLAN-KIT-20 (minors at the launcher and its registry): PLAN-KIT-22 deliverable 6. `history.md:941`.
  [keep: open_item — open until PLAN-KIT-22 has landed]
- F4 and F7 of PLAN-KIT-20 (minors in `runtime.kit`): PLAN-KIT-23 deliverable 5. `history.md:943`.
  [keep: open_item — open until PLAN-KIT-23 has landed]
- F6 of PLAN-KIT-20 and F10 of PLAN-KIT-21 (minors, a confirmation recorded half done): PLAN-KIT-24 deliverable 4. `history.md:1156`.
  [keep: open_item — open until PLAN-KIT-24 has landed]
- F1 of PLAN-KIT-21 (major): a later release is missed while an item waits for an update, and stays hidden after it. Latent. PLAN-KIT-24 deliverable 6. `history.md:1158`.
  [keep: open_item — open until PLAN-KIT-24 has landed]
- F2 to F4, F6 to F9, F11 and F12 of PLAN-KIT-21 (minors): PLAN-KIT-24 deliverable 6. `history.md:1160`.
  [keep: open_item — open until PLAN-KIT-24 has landed]
- The facts an unattended update needs are recorded since #1391; the update itself is not built: PLAN-KIT-24. `history.md:947`.
  [keep: open_item — open until PLAN-KIT-24 has landed]
- The specification of #1355 is ahead of the code in one point: fixed environment values of a server template (PLAN-KIT-22). The origin of a licence and what a remote call sends are built (#1391). Latent. `history.md:949`.
  [keep: open_item — open until PLAN-KIT-22 has landed]
- F6 of PLAN-KIT-13: the labels of a deliverable and the reasons of a task's kit are not stored: PLAN-KIT-16 deliverable 5. `history.md:951`.
  [keep: open_item — open until PLAN-KIT-16 has landed]
- Two gaps of the intake's screening: PLAN-KIT-23 deliverables 1 and 2; a changed description screens every file again (Q1, answered 2027-01-02). Latent. `history.md:1168`.
  [keep: open_item — open until PLAN-KIT-23 has landed]
- The closed entries and where each was closed: `history.md:955`.
  [keep: open_item — the pointer to the closed entries, no open work]

## Watches

- Minors of the shipped plans stay in their landing records. Those of KIT-02 landed with PLAN-KIT-15. Still carried by a staged plan: KIT-04 by PLAN-KIT-16 (the `tools[]` source). `history.md:401-403`.
  [keep: open_item — open until PLAN-KIT-16 has landed]
- The two dropped gate rewrites (288 files of KIT-04, 291 of KIT-05): PLAN-KIT-18, run alone, closed without a commit if nothing is left. `history.md:409`.
- The gaps decided on 2026-12-16 are built but for the selection per task of PLAN-KIT-16; done when it has landed. `history.md:410`.
- Minors no plan carries, for the time before the close: those of PLAN-KIT-06, 10, 11 and 13 and F6 to F8 of PLAN-KIT-12, each in its landing record. `history.md:404`, `:412`, `:418`, `:421`.
  [keep: open_item — accept or carry them before the epic closes]
- For the wiring of PLAN-KIT-14 in `plan-marshall-mcp`: hand over the work of the listener, use the reporting constructor of `WorkerGradingHarness`, a server can write `.git` of its project root. `history.md:966`.
  [keep: open_item — until the assembly wires the listeners]
- For the wiring of PLAN-KIT-15 in `plan-marshall-mcp`: bracket every call with `beginCall()`; an `IllegalStateException` of `start` or `beginCall()` means "start again"; further cases at `history.md:968`.
  [keep: open_item — until the assembly wires the pool]
- For the wiring of PLAN-KIT-20 in `plan-marshall-mcp`: code named inside an option or by a directory passes the check before a start; a refused audit record waits for the next comparison. `history.md:970`.
  [keep: open_item — until the assembly wires the calls]
- For the wiring of PLAN-KIT-21: an update that states no licence shows the operator none; the client shows the recorded one. `history.md:1187`.
  [keep: open_item — until the assembly wires the intake]
- `RuntimeLogMessages` has six free WARN identifiers left, for all epics; a larger range is the operator's word. `history.md:1189`.
  [keep: open_item — until the range has grown or records were taken out]
- Last cleanup 2027-01-02 at `54d157c50`: five specs re-grounded, one outdated claim rewritten. `history.md:1191`.
  [keep: open_item — the record of this cleanup, until the next one replaces it]

<!-- condensed: history.md -->
