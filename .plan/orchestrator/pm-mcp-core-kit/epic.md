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
parts owed outside this repository are delivered there. Decomposed 2026-12-16 into five staged plans in three
workstreams (see Decisions); the next step is `next`.

The sources are the message `doc-review-2026-12-15-001` (the adversarial document review of 2026-12-15, landed as
pm-mcp-core#968, merge `c60b9a1f3`), items 9 (the `ecosystems` half), 10, 11, 15, 16, 18 and 19, which the
orchestrator of `pm-mcp-core-closure` re-sends here as inbox message `pm-mcp-core-closure-001`. The decision ids are
the review's own (D3, D4, D5, D6, D7, R4-5, Z1). The "Built today" claims of those items were read at pm-mcp-core
`c7e7ec9b6`; every plan re-grounds them at its emit.

## Queue annotations

- PLAN-KIT-01 (WS-01, 2 deliverables): admitted. The first to emit; PLAN-KIT-02 and PLAN-KIT-05 wait for it.
- PLAN-KIT-02 (WS-01, 4): blocked on PLAN-KIT-01. Shares `RuntimeLogMessages.java` and the generated `doc/log-messages/pm-runtime.adoc` with
  closure plans that log in `pm-runtime` (PLAN-CL-72 and PLAN-CL-94 running); the cross-check weighs the shared documents up to 4.0, so the
  operator is asked at its emit.
- PLAN-KIT-03 (WS-02, 5 since 2026-12-16): admitted. Deliverable 5 (the `absolute_url` flag) added on the operator's word; the plan is at the cap
  of 5 and takes no further addition. Appends to `OutboundCallsArchTest.java`, as PLAN-CL-74 (staged) does; the git half of the Guard of
  `PM-WATCH-TOOL-30` is the providers epic's.
- PLAN-KIT-04 (WS-02, 4): admitted. Shares `EnvelopePacker.java` with PLAN-CL-46 (staged): one file, no prompt.
- PLAN-KIT-05 (WS-03, 3): blocked on PLAN-KIT-01. WAITS OUTSIDE THIS EPIC (R23): deliverable 3 reads the shipped skills of the domain records
  that PLAN-AR-15 (`pm-mcp-core-architecture`, staged) builds, and a plan id of another epic cannot be a machine-read dependency, so the
  orchestrator holds the emit until AR-15 has landed or the operator answers otherwise. Deliverables 1 and 2 stand alone. It shares five
  files with PLAN-CL-74 (`transcribe` half of STORE-68): emit it after CL-74 has landed, or the operator answers the overlap question.
- Overlaps the cross-check reports for every KIT plan are the shared documents (`doc/Traceability.adoc`, `doc/plans/README.adoc`,
  `doc/plans/owed-outside.adoc`), each an append on the KIT side.

## Decisions

- 2026-12-16 — The kit work is its own epic, not a workstream of `pm-mcp-core-closure` (operator, 2026-12-16).
  Alternative: a kit workstream in the closure epic; rejected because of the Vision of that epic and the
  deliverable caps of its leftover plans. `parallelization_scope` 1 and plan profile `default` (operator, at `init`).
- 2026-12-16 — Not in this epic: the kit's git fetch of a pin (the providers epic, `pm-mcp-core-providers`), the
  `pm-e2e` native catalogue test and the D5 corpus items (plan-marshall-mcp), the kit's client side
  (`PM-WATCH-CLIENT-24`, `PM-WATCH-CLI-33`, in pm-mcp-clients). The catalogue mechanism the kit's templates ride on
  (item 1 of the message) is `PLAN-CL-93` of `pm-mcp-core-closure`: the kit's item 10 depends on it.

- 2026-12-16 — Decomposed at `origin/main` `186abed6b`, after `PLAN-CL-93` landed (#991). The "Built today" claims of items 9, 10, 11, 15, 16
  and 19 were re-read at that head and hold. Cut: three workstreams, five plans, 17 deliverables — WS-01 local upstream servers (item 10 split
  into the records, PLAN-KIT-01, and the pool process, PLAN-KIT-02, because the two are a catalogue like `ReviewBotCatalogue` and a process
  lifecycle with confinement, which one review should not carry), WS-02 intake and model work (item 11 as PLAN-KIT-03; items 15 and 19 as
  PLAN-KIT-04, both `pm-workflow`/`pm-core` model-work rules), WS-03 selection data (items 9 `ecosystems` and 16 as PLAN-KIT-05).
  Queue order is staging order: 01, 02, 03, 04, 05; `parallelization_scope` stays 1. Lane `runbook` on every row (operator, 2026-11-27).
- 2026-12-16 — Item 19 (an envelope closes on a different `tools[]`) stays here as deliverable 4 of PLAN-KIT-04 and does not travel back to
  `PLAN-CL-46` (orchestrator, confidence 85, the operator can reverse). Reasons: the spec of CL-46 declares no `tools[]` on its task record and
  no plan of either epic builds the per-task source, so moving the rule buys it no caller; it is one rule on one file the packer owns; and
  moving it means editing another epic's staged spec, which this orchestrator does not do. The packer-level rule is built and says in its
  landing that its input stays empty until a `tools[]` source exists.
- 2026-12-16 — Item 18 (the unit text of D5, D6, D9: `kit-intake` terminals and the call states) is owed outside, as the message says: no
  engine work was found for it here, and the exhaustiveness rule it relies on (every call state routes all outcomes of the called unit) was
  not found as a validator in `pm-workflow/src/main` either (a search for `kit-intake` and for an outcome-routing check finds none), so it
  lives in `StateCatalogueDriftTest` of plan-marshall-mcp (R24). No plan here; recorded as a watch.
- 2026-12-16 (handle-open, orchestrator, confidence 92 > threshold 70) — Watch "PLAN-CL-93 prerequisite" retired on positive account:
  `PLAN-CL-93` is `42444d107` (#991) on `origin/main`, read with `git log` this run; the M2 constraint (catalogue digest and
  `EffectiveConfiguration.catalogues` without a production caller) is still open in the closure epic (`pm-mcp-core-closure/epic.md`, landing of
  PLAN-CL-93) and is carried here by PLAN-KIT-01's Standing Constraints. No plan follow-up.
- 2026-12-16 (handle-open, decided by the operator, proposal 1 of 3, recommended at confidence 60 against threshold 70) — The kit work no item
  of the message owns (the machine registry, `roadmap.adoc:902`; the intake driver, `:903`; the levels engine, `:906`; the selection per task,
  `:907`, or Milestone 9 for it) stays in THIS epic. Alternatives: leave it to another epic and tell the closure orchestrator; leave it open.
  Follow-up named, not staged: a second `decompose` of this epic after PLAN-KIT-01 has landed, because the registry's shape settles
  PLAN-KIT-05 deliverable 3 (shipped items and labels). Until then PLAN-KIT-05 keeps its licence to split deliverable 3 out.
- 2026-12-16 (operator) — The finding of `skill-poisoning-ingestion-2026-12-16-001` is built: the operator asked to stage a plan or add to an
  existing one, which reverses the orchestrator's earlier "carried by the second decompose" for the scan. Placed as deliverable 5 of
  PLAN-KIT-03 (orchestrator, confidence 85, reversible) rather than a new plan: that plan builds `pm-runtime/.../runtime/kit/` and the
  intake's pm-runtime side, the scan is a pure function over cleaned text in the same package, and a separate plan would be a one-deliverable
  plan beside a staged one at the same location; PLAN-KIT-04 is the `pm-workflow`/`pm-core` side. KIT-03 reaches the cap of 5. The deliverable
  states that the scan has no caller until the intake driver exists (the lesson of closure M2). Corpus after the append: 5 deliverables,
  0 Done-when findings, surface declarative with 19 entries, dependencies admitted, `spec-skills` allowed with no missing skill.
- 2026-12-16 — `PLAN-KIT-05` is a weak merge: deliverable 3 (the default whitelist) rests on inputs two other plans build, and is licensed to
  split back out of the plan at its verify-first if they have no typed source then (re-stage by the orchestrator).

## Open Defects

_None._

## Watches

- DECIDED 2026-12-16 (handle-open, orchestrator, confidence 92 over threshold 70; see `## Decisions`): retired on positive account — `PLAN-CL-93`
  landed as `42444d107` (#991, on `origin/main`), and the M2 constraint it leaves is carried by PLAN-KIT-01's Standing Constraints. `PLAN-CL-93` landed (#991, `42444d107`), so item 10 may start. Its shape: `core.catalogue` with `CatalogueDescriptor`,
  `CatalogueLoader`, `CatalogueValidator`, `EffectiveRecord`; `ReviewBotCatalogue` (pm-core) and `ProviderCatalogue` (pm-runtime) are the two
  patterns. Its Open Defect M2 stands and binds this epic: the catalogue digest in `config_hash` and `EffectiveConfiguration.catalogues` have
  no production caller, and the guards of `PM-WATCH-EXT-45` and `-47` were deleted without their tests. PLAN-KIT-01 registers its descriptor
  like the others and adds no caller; the watch stays open on the closure side.
- `PM-WATCH-JOB-52` is carried by PLAN-KIT-01 and PLAN-KIT-02, `PM-WATCH-TOOL-30` and `PM-WATCH-TOOL-31` by PLAN-KIT-03 (archive half of
  TOOL-30, the git half is the providers epic's; the `absolute_url` flag of TOOL-31), `PM-WATCH-TOOL-28` by PLAN-KIT-04 (engine half; the unit half is owed outside), `PM-WATCH-STORE-68` by PLAN-KIT-05 (`ecosystems`
  half; `transcribe` is PLAN-CL-74).
- DECIDED 2026-12-16 (handle-open, operator's answer, proposal 1; see `## Decisions`): this epic is the home of the registry, intake driver and
  levels engine; follow-up named: a second `decompose` of this epic once PLAN-KIT-01 has landed (staging stays the operator's word).
  GAP (unowned): no item of the message builds the machine's kit registry stores (`store-schemas/12-machine-stores.adoc#kit-registry`), the
  labels and the match rule (`kits/03-labels-and-match.adoc`), the intake driver (`kits/02-intake.adoc`) or the per-task selection
  (`PM-WATCH-TOOL-26`). CORRECTED 2026-12-16 (handle-open): items 12, 13, 14 and 17 of the review are unrelated (the self-check budget key,
  the onboarding recovery, the waiver wait, `axis_bound`), so nothing was lost in the hand-over. The gap is the review's own: its action 8
  says Milestone 13 pulls the kit's registry, intake, ecosystems, levels and corpus topics forward "but no package of the index and no plan
  of this epic holds them", and the operator's answer made this epic the home of items 10, 11, 15, 16, the `ecosystems` half of 9 and the
  engine side of 18 only. The roadmap's open Milestone 13 lines for the registry (`roadmap.adoc:902`), the intake driver (`:903`), the levels
  engine (`:906`) and the selection per task (`:907`) have no plan.
- OBSERVED 2026-12-16 (inbox `brief-ingestion-2026-12-16-001`, ingestion of `git-pkgs/brief`; operator-routed): per detected technology the
  module record keeps its evidence (the first predicate that held, in the rule's order, and what it matched) and `kit explain --task` shows it
  beside the technology label (`kits/03-labels-and-match.adoc#technology-evidence`, `kits/04-levels-and-selection.adoc#kit-task`;
  `PM-SKILL-6`). Verified 2026-12-16: the anchor `technology-evidence` is in the specification; `git grep -il technolog -- '*.java'` at
  `origin/main` finds no Java source, so nothing exists to extend; `PLAN-AR-15` deliverable 4 (architecture epic) only ties optional skills
  to a technology and builds no detection rule. No plan here builds the technology detection, the label vocabulary or `kit explain`, so this
  is carried by the second `decompose` of the GAP watch below, with two standing rules for it: record the evidence in the same deliverable that
  writes a module's `technologies`, and put the `kit explain` display into the deliverable that records a task's `skills[]` with their
  reasons. The detection rules run with the module discovery (`core.discovery`, architecture epic), so that decompose aligns the record's
  shape with that epic's plans first. Touches a staged spec of this epic only indirectly: PLAN-KIT-05 deliverable 3 reads detected
  technologies from a source that does not exist yet (its HYPOTHESIS at the verify-first), which this watch makes visible.
- DECIDED 2026-12-16 (operator's word after the drain: "stage a plan for the finding, or add to an existing one"; see `## Decisions`): the
  scan below is deliverable 5 of PLAN-KIT-03, which carries `PM-WATCH-TOOL-31`; the orchestrator's earlier reading in this entry (carried by
  the second `decompose`, not joined to KIT-04) is superseded for the scan itself. What stays for the second `decompose`: the intake driver
  that calls the scan, and the unit route `kit-intake.screen` (owed outside, R24). OBSERVED 2026-12-16 (inbox
  `skill-poisoning-ingestion-2026-12-16-001`, ingestion of the CVERC skill-poisoning report; operator-routed): at
  level 2 of the kit intake the server marks every absolute address (a scheme followed by `://`, bare in prose or inside code) that level 1
  leaves in a skill's cleaned text as a span with the reason `absolute_url`; a skill with such a span is `suspicious` whatever the screener's
  verdict, the flag is computed on every intake and never read from the verdict cache, and its spans are shown beside the screener's
  (`kits/02-intake.adoc#kit-intake`, `model-work/07-untrusted-text-screening.adoc#kit-screening`, `PM-WATCH-TOOL-31`). Verified 2026-12-16 at
  `origin/main`: no Java source mentions the kit intake or `absolute_url`; `IngestionValidator.java:73` builds its `commonmark` parser without
  the autolink extension and checks only a `Link` node (`checkLink`, `:117`), which is the gap the flag closes; `Topic.java` has no `kit-item`
  member yet (PLAN-KIT-04 deliverable 3). DECISION (orchestrator, confidence 80, reversible): it does not join PLAN-KIT-04. The scan is a pure
  function over cleaned text, but its only caller is `kit-intake.screen`, which does not exist, and the guard of `PM-WATCH-TOOL-31` needs the
  intake's screener stub and verdict cache; building the scan alone would add a rule with no caller (the lesson of closure M2), and PLAN-KIT-04
  works in `pm-workflow` and `pm-core` while the scan belongs to the `pm-runtime` ingest side. It goes to the plan that builds level 2 in the
  second `decompose` of the GAP watch, which carries `PM-WATCH-TOOL-31`. The `kit-intake.screen` route (a `clean` verdict with a flag span goes
  to `kit-intake.suspicious`) is unit text of plan-marshall-mcp, owed outside with item 18 (R24). The `kit-item` corpus items with the dropper
  shapes as matched pairs belong to plan-marshall-mcp `test/model/verification/` (no orchestrator epic there; they stay on the roadmap item).
- PLAN-KIT-04 deliverable 4 and PLAN-KIT-02 deliverable 2 add rules whose callers do not exist yet (a `tools[]` source; the worker and worktree
  end events may need a listener seam): each landing says so, so the gap is not read as shipped behaviour (the lesson of closure M2).
- PLAN-CL-74 (closure, staged) and PLAN-KIT-05 both edit `machine-config.schema.json` and `MachineConfigurationCodec.java`; whichever lands
  second re-reads the other's `properties` list at its verify-first.
