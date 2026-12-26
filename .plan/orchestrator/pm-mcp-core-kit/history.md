# History: the verbatim record of the narrative of epic pm-mcp-core-kit, append-only, cited as history.md:START-END
<!-- condense-generation: 1 -->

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

- PLAN-KIT-01 (WS-01, 2 deliverables): SHIPPED 2026-12-19 as #1105 (`559669a8c`), landing `landings/PLAN-KIT-01.md`. The records live in `pm-core`
  (ADR `core-catalogue/004`), the specification table moved `server-templates` there. PLAN-KIT-02 and PLAN-KIT-05 are unblocked by it.
- PLAN-KIT-02 (WS-01, 4 deliverables): SHIPPED 2026-12-20 as #1114 (`285b83d41`), landing `landings/PLAN-KIT-02.md`. The pool process lives in
  `pm-runtime` package `runtime.upstream` (ADRs `runtime-upstream/001` and `002`). Three majors reported to the operator at the analyze (see
  `## Open Defects`): the owner-end events reach the registry by direct call only, the upstream confinement is the enumerated read set, and
  the egress boundary is advisory until `pm-exec` enforces it. PLAN-KIT-03 and the intake units start from a handle that carries one
  `stdin`/`stdout` pair per shared instance.
- PLAN-KIT-03 (WS-02, 5 deliverables): SHIPPED 2026-12-20 as #1119 (`8ca532125`), landing `landings/PLAN-KIT-03.md`. The fetchers live in `pm-runtime`
  package `runtime.kit` (`ArchiveFetcher`, `ReleaseLookup`, `SourceCredential`, `AbsoluteAddressScan`, `IntakeVerdict`; ADR `runtime-guard/001`); the two
  fetchers joined `OutboundCallsArchTest.DESTINATION_CLASSES` by name. No major, no blocker. The git half of the Guard of `PM-WATCH-TOOL-30` is the
  providers epic's. The scan has no caller outside `IntakeVerdict` until the intake driver exists.
- PLAN-KIT-04 (WS-02, 4 deliverables): SHIPPED 2026-12-21 as #1128 (`14a8ae728`), landing `landings/PLAN-KIT-04.md`. `kit-labeller` is exempt from
  qualification (`RoleCatalog.KIT_LABELLER`); the machine scope is `QueueTaskRecord.ScopeType.MACHINE` carried by `ModelJob` and `ModelQueue`
  (a breaking record change the assembly must follow) and read by the new `MachineQualification` (ADR `workflow-model/004`); `Topic.KIT_ITEM`
  (ADR `core-role/012`); `EnvelopePacker` closes on a different `tools[]` and `EnvelopeAllocator` passes the empty set until a source exists
  (`PM-WATCH-DISP-90`). No major, no blocker. The lane dropped a 288-file pre-commit rewrite to get under the bots' file limits; it is still owed.
- PLAN-KIT-05 (WS-03, 3 deliverables): SHIPPED 2026-12-21 as #1137 (`407e64e83`), landing `landings/PLAN-KIT-05.md`. Deliverables 1 and 2 only:
  `ecosystems` in `machine-config.json` (always holding `general`; ADR `runtime-config/012`) and `kit` in `local-config.json` with the typed
  `ProjectKit` reader (ADR `core-config/016`). **Deliverable 3 (the default whitelist of a project without `kit`) is cut at the verify-first** and
  unbuilt: the shipped items have no data at the head and module discovery carries no detections. One major, reported to the operator at the
  analyze (see `## Open Defects`): the kit item id grammar cannot admit the shipped-skill form.
- Overlaps the cross-check reports for every KIT plan are the shared documents (`doc/Traceability.adoc`, `doc/plans/README.adoc`,
  `doc/plans/owed-outside.adoc`), each an append on the KIT side.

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

## Open Defects

- 2026-12-19, PLAN-KIT-01 landing incomplete: inbox message `rb-kit-01-server-template-catalogue-001` carries `total_tokens=unknown` and
  `plugin_version=unknown` (`inbox landing-check`: `complete: false`, `missing_keys` those two). The landing was reconciled as far as its facts go;
  a manual paste from that run may still surface what the inbox did not. Not a defect of the code.
- 2026-12-20, PLAN-KIT-02 landing incomplete: inbox message `rb-kit-02-upstream-server-pool-001` carries `total_tokens=unknown` and
  `plugin_version=unknown` (`inbox landing-check`: `complete: false`). Reconciled as far as its facts go. Not a defect of the code.
- 2026-12-20, PLAN-KIT-03 landing incomplete: inbox message `rb-kit-03-kit-fetches-001` carries `total_tokens=unknown` and
  `plugin_version=unknown` (`inbox landing-check`: `complete: false`). Reconciled as far as its facts go. Not a defect of the code.
- 2026-12-21, PLAN-KIT-04 landing incomplete: inbox message `rb-kit-04-kit-model-work-001` carries `total_tokens=unknown` and
  `plugin_version=unknown` (`inbox landing-check`: `complete: false`). Reconciled as far as its facts go. Not a defect of the code. The same two
  keys were missing for KIT-01 to KIT-04: a lane-side collector gap, not this epic's.
- 2026-12-21, PLAN-KIT-05 landing incomplete: inbox message `rb-kit-05-kit-selection-data-001` carries `total_tokens=unknown` and
  `plugin_version=unknown` (`inbox landing-check`: `complete: false`). Reconciled as far as its facts go. Same lane-side collector gap as
  KIT-01 to KIT-04.
- 2026-12-21, PLAN-KIT-05 layer-1/3 major (`landings/PLAN-KIT-05.md`, L1-1 / L3-1), reported to the operator at the analyze; DECIDED the same
  day (option (b), see `## Decisions`): a shipped skill's plain name is its id, so the merged code stands and only the spec wording needs
  correcting, in the second `decompose`; nothing staged yet. The original finding follows. `identifiers/02-registry-stores-to-web.adoc:195` fixes the kit item id as `^[a-z][a-z0-9-]{1,47}$` and names a
  shipped skill `shipped:<domain>/<name>` in the same cell, which cannot match. `ProjectKit.ITEM_ID_PATTERN` (`:52`) and the three `kit` schema
  patterns (`local-config.schema.json:61-94`) follow the pattern, so a project cannot hold, switch off or replace a shipped skill as the
  specification words it. Needs a specification decision before D3 is re-staged: widen the grammar to the `shipped:` form, or make the plain
  name the id. Also open: D3 itself is unbuilt, and `doc/plans/README.adoc` marks the `kit-selection-data` row `done`.
- 2026-12-20, PLAN-KIT-02 layer-3 majors (`landings/PLAN-KIT-02.md`, M-A to M-C), reported to the operator at the analyze; none staged without
  the operator's word. M-A: `UpstreamServerRegistry.workerEnded` and `worktreeRemoved` have no caller outside `runtime/upstream`, so a
  `per_worker` instance ends only on drain, stop or `stdin` close and a `shared` one on idle, drain or stop; `owed-outside.adoc` hands the call
  site to the assembly, which cannot see `WorkerEnding.exited` (`SupervisionPass.java:313`) without a hook in `runtime.worker`, and
  `runtime.workspace` has no removal path. M-B: `JobConfinementComposer.forUpstreamServer` (`:225`) gives the enumerated read set, not a build
  job's listed set, so home credentials are readable. M-C: the egress proxy is reached only through `HTTPS_PROXY` in the record's `env`
  allowlist (`JobEnvironmentComposer.java:170-199`); real enforcement is owed to `pm-exec` (`pm-mcp-clients`), and the integration tests prove
  the fixture launcher. M-B and M-C rest on what real `pm-exec` enforces, which no reading here covered.

## Watches

- PLAN-KIT-01 three-layer findings, kept in `landings/PLAN-KIT-01.md` (default profile: minors stay in the record). Read by PLAN-KIT-02 at its
  verify-first and by the second `decompose`: L3-1 `TemplateVerdict` answers `catalogue_unreadable` for an absent template when ANY finding is
  refused, a retired key or an unrelated key included (latent, shipped `retired` is empty); L1-2 / L3-3 the spec said "replaces as a whole" but
  the catalogue merges `patch`, and the matched-control test cannot tell the two apart; L3-2 required members are `Set.of`, so which absent
  member a finding names varies per run; L3-4 duplicate-key refusal is untested at release level and with the flag off. Open: whether the
  registry's pin is the form `CatalogueLoader.digest` writes (lowercase hex, no algorithm prefix) — the intake that writes it does not exist yet.
- PLAN-KIT-02 minors, kept in `landings/PLAN-KIT-02.md` (default profile: minors stay in the record). Read by the wiring plans and the second
  `decompose`: L3-3 an owner that ended before a start began is not remembered (late `per_worker` start runs unowned); L3-4 idle expiry runs
  `end()` (up to 5 s) on the timer thread if the supervisor's `WorkerTimers` is passed in; L3-5 the idle clock is touched on write, flush and
  completed read only, so a call over 900 s is ended mid-flight; L3-6 and L3-7 the refused-signal and `forceKill` paths (no close of streams and
  proxy; no `leaderMayLive` guard); L3-8 `endIdle` and `close()` stop at the first exception; L3-9 a failed launch kills only the `pm-exec`
  leader; L3-10 the spawn runs under the registry monitor; L2-2 the own-group, no-socket and descriptor tests run against a fixture that does
  its own `setsid()`; L2-3 the "no new key" test is weak. Open: which id (worker or generation) the assembly passes to `workerEnded`; whether
  concurrent callers of one `shared` handle are serialised by the relay.
- PLAN-KIT-03 minors, kept in `landings/PLAN-KIT-03.md` (default profile: minors stay in the record). Read by the second `decompose` and the
  intake driver: L3-2 `SourceCredential.Entry` puts an origin with userinfo, password included, into an exception message (breaks the "never in an
  exception message" rule); L3-7 neither fetcher binds the operator's proxy setting (documented gap in `runtime-kit.adoc`); L1-5 / L2-3 the registry
  spec names no release URL, no release-asset source form and no release document format, so `ReleaseLookup`'s `latest_release` JSON is the plan's
  own and the driver must decide where `releaseUrl` comes from; L3-1 the lookup compares by string inequality (an older or reformatted latest reads
  as "newer"); L3-3 a failing secret store reads as "no entry"; L3-4 the scan regex is worst-case quadratic on a long scheme-character run; L3-5
  the digest is only checked for blank and a huge `Duration` throws `ArithmeticException`; L3-6 the archive name is the final redirect's last
  segment and `REPLACE_EXISTING` overwrites; L2-1 and L2-2 the "exemption map did not grow" test checks its own constant and `noKitActMakesNoRequest`
  cannot fail on its request counts. Open: the unit of the scan's span offsets (UTF-16 chars) against the file the operator sees.
- PLAN-KIT-04 minors, kept in `landings/PLAN-KIT-04.md` (default profile: minors stay in the record). Read by the second `decompose` and the
  assembly's wiring: L3-1 a `kit-item`-topic corpus item of a role that is not `zero_tool` is excluded from `own` and given to no topic, so it is
  graded nowhere and a role with only such items cannot qualify (`RoleTopics.java:66`, `:91`, `:151`; neither ADR says so); L3-2 `MachineQualification`
  accepts `skip_roles` and `skip_decisions` by name without a type check and ignores unknown top-level members, and its required-member bounds
  are hand-copied from `machine-config.schema.json` with no parity test; L1-12 nothing in this repository writes the artifact-set record a
  machine-scope task needs (owed to the assembly; until then a gated role in the machine scope closes `role_unqualified`); L2-1 the "artifact set
  alone" test cannot fail for the class and the guarantee is the assembly's wiring; L2-2 the "other order" set test uses `Set.of` and would pass an
  order-sensitive packer; L2-3 `generated-builder-refusal-exceptions.txt` grew by three records. Open: the assembly adapting to
  `ModelJob`/`ModelQueue` carrying `Scope`; a task's `tools[]` source (`PM-WATCH-DISP-90`). Owed and unplanned: the 288-file pre-commit rewrite the
  lane dropped (`0fd791d86`), which the next quality-gate run will redo; it belongs in its own cleanup commit.
- PLAN-KIT-05 minors, kept in `landings/PLAN-KIT-05.md` (default profile: minors stay in the record). Read by the second `decompose`: L1-2 the
  spec asked the closed schema to refuse cross-member rules JSON Schema cannot express (`ProjectKit.from` does; the spec needs the amendment);
  L1-3 the D1(b) matched control holds for the schema, not the codec (`undeclaredTopLevelMemberIsAClosedDeviation`); L2-1 to L2-3 an on-disk `[]`
  and the invalid-set path of `normalizedEcosystems` are unpinned, `assertFalse(containsKey("ecosystems_unlisted"))` cannot fail, `refusingFixture`
  checks no finding code; L2-4 `ProjectKitTest.java:54` registers the machine schema under `planmarshall-mcp` while the `$ref` says
  `plan-marshall-mcp`; L2-5 a `pm-core` test reads a `pm-runtime` source path; L3-2 `items`/`switched_off` overlap and self-replacement are
  accepted, untested; L3-3 grammar constants are not tied to the schema patterns; L3-4 an invalid `ecosystems` member in a file blocks the write
  that would repair it; L3-5 `IllegalArgumentException` for an invalid set versus `StoreRefusal` for a file; L3-6 a tolerant read leaves a
  schema-invalid file until a write. Owed and unplanned: the dropped 291-file pre-commit rewrite (with KIT-04's 288), its own cleanup commit.
  D3 reads shipped item data and detections that do not exist yet (see the GAP and Technology evidence Watches).
- GAP, decided 2026-12-16 (see `## Decisions`): no plan builds the machine's kit registry stores
  (`store-schemas/12-machine-stores.adoc#kit-registry`), the labels and the match rule (`kits/03-labels-and-match.adoc`), the intake driver
  (`kits/02-intake.adoc`), the levels engine or the per-task selection (`PM-WATCH-TOOL-26`): the open Milestone 13 lines `roadmap.adoc:902`,
  `:903`, `:906` and `:907`. They go to a second `decompose` once PLAN-KIT-01 has landed.
- Technology evidence (inbox `brief-ingestion-2026-12-16-001`, `PM-SKILL-6`): per detected technology the module record keeps the first
  predicate that held and what it matched, and `kit explain --task` shows it beside the label (`kits/03-labels-and-match.adoc#technology-evidence`,
  `kits/04-levels-and-selection.adoc#kit-task`). No Java source mentions technologies, so nothing exists to extend, and `PLAN-AR-15` builds no
  detection rule. Carried by the second `decompose`: record the evidence in the deliverable that writes a module's `technologies`, put the
  display into the deliverable that records a task's `skills[]`, and align the record's shape with the architecture epic's `core.discovery` plans
  first. PLAN-KIT-05 deliverable 3 reads detected technologies from a source that does not exist yet.
<!-- end-condense-generation: 1 -->

## Watch: minors of the shipped PLAN-KIT-09 (relocated 2026-12-24)

- 2026-12-22, minors of the shipped PLAN-KIT-09 (`landings/PLAN-KIT-09.md`: F2, F5 to F10): the vocabulary becomes unreadable through a parent cycle when a release drops a technology an operator entry was re-parented to; an index element without `url` is reported per entry in two cases where `kits/01` says the whole document is refused; the registry schema is looser than the codec; a query string in a source address is persisted. F1, F3 and F4 are inputs of PLAN-KIT-11 and stand in its spec.
  [keep: open_item — PLAN-KIT-11 is staged and builds on this package; the entry stays until it has landed]

## Watch: minors of the shipped PLAN-KIT-07 (relocated 2026-12-24)

- 2026-12-23, minors of the shipped PLAN-KIT-07 (`landings/PLAN-KIT-07.md`: L1-1, L1-3, L2-1 to L2-3, L3-1 to L3-6): the schema of the `proxy` setting admits an `https://` address that `OperatorProxySelector.of` refuses (the assembly must report it, owed outside); the zero counts of `KitFetchIT.noKitActMakesNoRequest` still cannot fail, only its matched control can; an address without a scheme shows its user part in the refusal message of `SourceCredential.Entry` and of the selector; no test asserts that the `CONNECT` to the proxy carries no `Authorization`; loopback is proxied unless listed; stale Javadoc in `ArchiveFetcher` and `ReleaseLookup`, the README's ADR summary lacks 006 to 010. L3-7 (the unguarded `Duration` calls of `ReleaseLookup`) is an input of PLAN-KIT-11 and stands in its spec. The selector is installed by `plan-marshall-mcp` (row in `doc/plans/owed-outside.adoc`); until then no destination class takes the operator's proxy.
  [keep: open_item — PLAN-KIT-11 is staged and builds on this package; the entry stays until it has landed]

## Watch: cross-check of 2026-12-21 over the 14 staged specs (relocated 2026-12-24)

- Cross-check of 2026-12-21 over the 14 staged specs (618 candidates scanned, 0 indeterminate in the gate population, 0 `source_origin` matches, so no duplication and nothing superseded): the only gate collisions on code or resources are KIT-16 and KIT-18 with the live closure branches CL-38, CL-41, CL-87 and CL-99, KIT-17 with CL-38 (one test), and KIT-08, KIT-16 and KIT-18 with the architecture epic's documentation-verbs plan on `core.domain.documentation` tests (merged as #1142, so a stale overlap in a ledger row). Every other overlap is an append to the shared documents. Surface declarations were corrected so that every entry resolves (10 bare names qualified, `unresolved_count` 0, `claimed_count` 149).

## Watch: the eight open questions, all decided 2026-12-21 (relocated 2026-12-24)

- Open questions put to the operator (recommendation, confidence), also in the resume anchor: (1) DECIDED 2026-12-21: the release URL is recorded at add time (see `## Decisions`); (2) DECIDED 2026-12-21: such an item is refused at corpus load (see `## Decisions`); (3) DECIDED 2026-12-21: the upstream read set is a listed one (see `## Decisions`); (4) DECIDED 2026-12-21: `workerEnded` takes the generation id (see `## Decisions`); (5) DECIDED 2026-12-21: the `kit-item` corpus items are in `pm-corpus` here (see `## Decisions`); (6) DECIDED 2026-12-21: the compiled default stays `general` alone (see `## Decisions`); (7) DECIDED 2026-12-21: the build check fails on a violation and the assembly renames (see `## Decisions`); (8) DECIDED 2026-12-21: KIT-18 stays with a verify-first (see `## Decisions`). All eight questions are decided.

## Watch: cleanup of 2026-12-24 (relocated 2026-12-25)

- 2026-12-24, cleanup: all nine staged specs re-grounded at `6cb93821a` by one read-only leaf (58 verdicts persisted: 33 corroborated, 6 contradicted and re-scoped in place, 19 unverifiable). Re-scoped: KIT-08 claim 1 (the vocabulary exists, no detector), KIT-10 claim 5 and deliverable 2 (specification and code both say `patch`), KIT-12 claim 4 (writers of `local-config.json` exist, none of `kit`), KIT-14 claim 2 (`AccessGrantCheck` beside `WorkspaceConfinement`), KIT-17 claim 3 and deliverable 4 (the exception records are in `pm-workflow`, the contract test must change), KIT-18 claim 0 (the closure branch is gone, its content is on `main`). Surfaces widened in eight specs (109 to 149 claimed paths, 0 indeterminate; KIT-13 unchanged). Cross-check of 2026-12-24: 631 candidates, 0 `source_origin` matches, every comparison determinate; at the first read the gate population was the closure epic's four running rows (PLAN-CL-50, 79, 104, 105); all four merged (#1213, #1214, #1207, #1212) and at the emit the gate population was empty, so every staged spec compared clean (0 overlaps).

## Watch: collisions with other epics (relocated 2026-12-25)

- Collisions with other epics, not blocking the staging: the architecture epic's `PLAN-AR-*` plans touch `core.discovery` (KIT-08 aligns first, its verify-first); PLAN-CL-38 (closure), which changed `EnvelopeAllocator`, `EnvelopePacker`, `ModelCaller` and `MachineQualification`, landed as #1141, so KIT-16 and KIT-17 no longer wait for it.

## Watch: minors of the shipped PLAN-KIT-19 (relocated 2026-12-25)

- 2026-12-23, minors of the shipped PLAN-KIT-19 (`landings/PLAN-KIT-19.md`: F1, F3 to F6): ADR 037 says the wrong history of the `owed-outside.adoc` rows; the guard reads `input` only, so an address in `target` or `notes` passes; the twin rule runs one way and does not pin the 10 to 10 balance; three enum checks have no control; four of six labelling items have no rubric item for `provides`. F2 and F7 are inputs of PLAN-KIT-17 and stand in its spec.
  [keep: open_item — PLAN-KIT-17 is staged and changes the same rule; the entry stays until it has landed]

## Open Defect: PLAN-KIT-06 layer-3 major L3-1 (relocated 2026-12-26)

- 2026-12-22, PLAN-KIT-06 layer-3 major L3-1: `ShippedLabelsCheck.checkShippedNames` (`ShippedLabelsCheck.java:386-405`) keys its `owners` map by the short name and guards on `previous.descriptor().equals(descriptor)`, so a skill listed by two descriptors is a false `shipped_name_duplicate` (and a false `shipped_name_not_an_id` per listing descriptor) while two same-short-name skills of different domains inside ONE descriptor are not reported. Latent until the assembly's build test enforces an empty result (owed outside). The fix compares the skill id and drops the descriptor guard, with a shared-skill control and a same-descriptor collision control; carried by PLAN-KIT-10 deliverable 6 (operator, 2026-12-25). `landings/PLAN-KIT-06.md`.
  [keep: open_item — the carrying plan is staged; open until PLAN-KIT-10 has landed]

## Open Defect: PLAN-KIT-08 layer-3 majors L3-1, L3-3, L3-5 (relocated 2026-12-26)

- 2026-12-25, PLAN-KIT-08 layer-3 majors L3-1, L3-3, L3-5 (`landings/PLAN-KIT-08.md`, all re-read at `b862ef79d`). L3-1: `oci` and every operator rule with `file_exists` never hold on a crawled project, because the crawl puts only descriptors, source and test directories, plugin names and link targets into a module's `files` (`DiscoveryParsers.java:210,248,269,280,298`) and `DiscoveredModuleFacts.fileExists` asks that set; ADR `core-discovery/013` and `core-discovery.adoc` say that a `Dockerfile` changes a fresh crawl. L3-5 (seed of PLAN-KIT-06): the rule of `sveltekit` asks for a coordinate that contains `sveltekit`, the package is `@sveltejs/kit` (`KitVocabulary.java:506`), against the first row of the specification's match table. L3-3: `DetectedKit` takes a project's ecosystems from the build systems alone, the specification says build systems and files (`kits/03-labels-and-match.adoc:97`), so a project of `pom.xml` and `README.md` has no `docs` and a default whitelist would leave the `docs` items out. Edges: L2-1 (no test runs a file rule through the crawl), L3-6 (`requirements` and `plantuml` detected on every `doc/` tree), L3-7 (substring rules: `circuit-breaker` is `javascript-cui`). Reported to the operator 2026-12-25; carried by PLAN-KIT-10 deliverables 7 and 8 (operator, 2026-12-25).
  [keep: open_item — the carrying plan is staged; open until PLAN-KIT-10 has landed]

## Watch: minors of the shipped PLAN-KIT-08 (relocated 2026-12-26)

- 2026-12-25, minors of the shipped PLAN-KIT-08 (`landings/PLAN-KIT-08.md`: L1-2, L2-2 to L2-4, L3-2, L3-6 to L3-10): a path claim `doc` ties with `*.md` on a file and a module's claim brings no ecosystem (L3-2, an input of PLAN-KIT-13 and in its spec); two of the three specification examples pass a value the code does not compute; an old record without kit facts reads as "none"; the attributor takes raw claims the merge would drop.
  [keep: open_item — PLAN-KIT-13 landed 2026-12-25 and has fixtures for L3-2 (a tie outside a `docs` module is still open, its F2); PLAN-KIT-10 is staged and carries L3-6 and L3-7; the entry stays until it has landed]

## Watch: F1 of the shipped PLAN-KIT-17 (relocated 2026-12-26)

- 2026-12-25, F1 of the shipped PLAN-KIT-17 (`landings/PLAN-KIT-17.md`): `MachineQualification` (Javadoc), `workflow-model.adoc` and ADR `workflow-model/006` say an undeclared member of `machine-config.json` is tolerated because the codec keeps it; the specification calls such a file invalid, and the running PLAN-CL-109 makes the codec refuse it. Sent to that plan through the inbox of `pm-mcp-core-closure`. Check when PLAN-CL-109 has landed: if the three places still give the old reason, their correction goes to a staged plan here.
  [keep: open_item — PLAN-CL-109 of `pm-mcp-core-closure` is running; the entry stays until it has landed and the three places are checked]
