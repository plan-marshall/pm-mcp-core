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

<!-- condense-generation: 2 -->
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
- PLAN-KIT-10 (WS-07): SHIPPED 2026-12-26 as #1264 (`c0e897abe`), landing `landings/PLAN-KIT-10.md`; a refused catalogue entry blames only its own key, `ProjectKit` refuses overlap, self-replacement and circles, the codec repairs a broken `ecosystems` member, the crawl answers `file_exists` rules and lists the files a technology claims, `DetectedKit.of` takes them; ADRs `core-catalogue/006`, `core-config/017`, `core-discovery/014`, `core-kit/014` to `016`, `runtime-config/013`. It resolves the four majors of KIT-06 and KIT-08. No major; F1 and F2 are PLAN-KIT-12 deliverable 8.
- PLAN-KIT-11 (WS-05): SHIPPED 2026-12-23 as #1206 (`dd9efa3e6`), landing `landings/PLAN-KIT-11.md`; `pm-runtime` `runtime.kit` holds the intake driver over ports (`KitIntake`, `KitIntakeRecorder`, `KitIntakePorts`, level 1, the screening with `KitVerdictCache`, the labelling), `ReleaseLookup` follows the recorded release URL and "newer" is published after the pin; ADRs `runtime-kit/011` to `016`. THREE layer-3 majors (the unchanged-pin refusal, two defects of the recorder's take-back), see `## Open Defects`; carried by PLAN-KIT-12 deliverables 5 and 6.
- PLAN-KIT-12 (WS-04): SHIPPED 2026-12-27 as #1285 (`e623b5883`), landing `landings/PLAN-KIT-12.md`; `pm-core` `core.kit` holds `DefaultWhitelist`, `ProjectWhitelist`, `KitLevelOperations`, `KitLevel`, `KitOffer` and `RefinesCheck`, `core.store` the `ProjectKitStore`, `pm-runtime` `runtime.kit` the `CheckoutSkills` and the `EpicSelectionStore`; ADRs `core-kit/017` to `019`, `core-store/174`, `core-discovery/015`, `runtime-kit/017` to `019`, `runtime-config/014`. It resolves the three majors of PLAN-KIT-11, the major of PLAN-KIT-13 and two minors of PLAN-KIT-10. No major; F1 to F5 are PLAN-KIT-16 deliverable 7. WS-04 is complete.
- PLAN-KIT-13 (WS-04): SHIPPED 2026-12-25 as #1241 (`71bbc472e`), landing `landings/PLAN-KIT-13.md`; `pm-core` `core.kit` holds `DeliverableLabeller`, `TaskKitResolver` with `dryRun`, `TaskKitBound`, `PlanKit` and the explanation (`SourcedLabel`, `LabelMatch`); ADRs `core-kit/009` to `013`; no caller in the engine yet. ONE layer-3 major (F1, a detected technology reads as introduced), see `## Open Defects`. It also repaired `GitWithheldFiles` of `pm-provider-git` against a new `git-core` SNAPSHOT.
- PLAN-KIT-14 (WS-07, 5, no dependency): the three KIT-02 majors: owner-end hooks in `runtime.worker` and `runtime.workspace`, the upstream confinement (decided: a listed read set), the proxy's advisory nature. Since 2026-12-25 its spec names the removal port of #1223 and asks whether the withheld secret files of #1229 bind an upstream server too. Re-grounded 2026-12-27 at `eb6aad3ed`: the late-owner defect is shown by reading; the new ADR supersedes a part of `runtime-upstream/001`, which rejected the two events; the specification is not silent on the read set and is corrected; only `worker` owners are remembered.
- PLAN-KIT-15 (WS-07, 4, after KIT-14): the KIT-02 minors on the same package. Re-grounded 2026-12-27 at `eb6aad3ed`: deliverables 1 and 4 narrowed (a refused signal with a live leader keeps its streams; the own group is made by `pm-exec`, so its proof is owed there).
- PLAN-KIT-16 (WS-06, 7, after KIT-13): the task record's `tools[]` producer (`PM-WATCH-DISP-90`), the plan kit, `adopt`, and since 2026-12-25 (operator, deliverable 5) the stored labels of a deliverable and the `kit_reasons` of a task (F6 of PLAN-KIT-13). The gate decides when it starts: on the morning of 2026-12-24 it shared 17 files (weight 16.0) with the closure epic's PLAN-CL-79, which merged the same day (#1214); its dependency PLAN-KIT-13 shipped 2026-12-25, and a claim of its spec names the merged types and what `owed-outside.adoc` books wrongly (F6). On 2026-12-25 it shares 26, 23, 14 and 12 files with the running PLAN-CL-106, 88, 60 and 107; the waits of 2026-12-21 for PLAN-CL-38, 41, 87 and 99 are over (`history.md` § "Watch: cross-check of 2026-12-21 over the 14 staged specs (relocated 2026-12-24)"). Since 2026-12-26 (operator) deliverable 6 builds the read that sets a registered skill to `refused`; so it also touches `runtime/kit`, which PLAN-KIT-12 changes first. PLAN-KIT-12 has landed. Since 2026-12-27 (operator) deliverable 7 carries its F1 to F5. Re-grounded the same day at `eb6aad3ed`: deliverable 4 is pure functions, so `runtime.worker` stays PLAN-KIT-14's; deliverable 6 names the race with the intake and the way back of a refused item.
- PLAN-KIT-17 (WS-06): SHIPPED 2026-12-25 as #1255 (`4ad005890`), landing `landings/PLAN-KIT-17.md`; `CorpusValidator` refuses a `kit-item` item of a role outside `RoleCatalog.SHIPPED_ZERO_TOOL_ROLES` (`kit_item_role`), `MachineQualification` reads its block whole and `MachineQualificationSchemaParityTest` pins the bounds, `CoreGenerators.queueTaskScopes()` is new; ADRs `core-role/014`, `workflow-model/006`. No major; F1 (see `## Watches`) goes with PLAN-CL-109, F2 is a claim of PLAN-KIT-16.
- PLAN-KIT-18 (WS-07, 1, no dependency): the two dropped gate rewrites (288 and 291 files) in their own commit. Run it ALONE (the closure branch's rewrite landed as #1144; decided 2026-12-21), which the gate enforces: its surface is the main and test trees of three modules (corrected 2026-12-24: most files of both dropped rewrites are main sources), so it collides with every running plan and is admitted only into an empty running set. Re-grounded 2026-12-24: the carried rewrite is on `main` (#1133 and #1144), so the gate run is likely to rewrite little or nothing. 2026-12-27: its surface also names `pm-providers/` and `pm-corpus/`, because the gate runs over all modules.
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
- 2026-12-26 (operator) — The write of the status `refused` on the read that refuses a registered skill (decided for the specification by #1267, sent by `pm-mcp-core-closure` and by the document review) is PLAN-KIT-16 deliverable 6. Alternatives: PLAN-KIT-12, sooner but larger; an open defect without a plan. Two minors of PLAN-KIT-10 (F1, F2) become PLAN-KIT-12 deliverable 8 although minors normally stay in the record, because F2 feeds the default whitelist that plan builds.
- 2026-12-27 (operator) — A skill the project itself brought stays in effect in an epic that holds it when the project denies it, until the epic denies it too: the epic may adopt such a skill for itself alone, and the stored data cannot tell that from an inherited one. ADR `runtime-kit/019` stands; the sentence of `kits/04-levels-and-selection.adoc:51` and the Javadoc of `EpicSelectionStore` are corrected (PLAN-KIT-16 deliverable 7). Alternative not taken: the project's denial wins everywhere.
- 2026-12-27 (operator) — The leftovers F1 to F5 of PLAN-KIT-12 are PLAN-KIT-16 deliverable 7; the marker of the first condense was removed for a second snapshot. Alternatives: the leftovers in the landing record only; no second snapshot.

## Open Defects

- 2026-12-19 to 2026-12-21, the five "landing incomplete" defects of PLAN-KIT-01 to KIT-05: RETIRED, not this repository's (see `## Decisions`, 2026-12-21). `history.md:97-109`.
  [keep: open_item — the standing rule of 2026-12-21 (unknown `total_tokens` and `plugin_version` are ignored) applies to every later landing; the entry is its record]
- 2026-12-20, PLAN-KIT-02 layer-3 majors M-A (owner-end events), M-B (upstream confinement), M-C (egress advisory): carried by PLAN-KIT-14, deliverables 1 to 5; the assembly's registration of the listeners and the real `pm-exec` enforcement are owed outside. Open until KIT-14 lands; M-B is decided (a listed read set, see `## Decisions`). `history.md:117-124`.
> ↪ Archived to history.md § "Open Defect: PLAN-KIT-06 layer-3 major L3-1 (relocated 2026-12-26)" — resolved by PLAN-KIT-10 deliverable 6 (#1264)
- 2026-12-24, PLAN-KIT-11 layer-3 majors L3-1 to L3-3 (`landings/PLAN-KIT-11.md`, all re-read at `dd9efa3e6`). L3-1: `KitIntake.java:276-279` refuses with `pin_unchanged` every `add` or `update` whose content is the same, and a `remote` pin is the tool-list digest, so a registered server cannot get a new credential or a new address unless its tool list also changes (`kits/02-intake.adoc:29` says a re-add at another destination is recorded as not authenticated); the same holds for a skill whose release URL, location or licence is corrected. L3-2: when the credential write fails and the take-back's own credential call fails too, `KitIntakeRecorder.java:284-287` reports "the entry could not be taken back; remove the item" although `undone()` (`:326-327`) has already reverted or removed the entry, and `staged.restore()` is skipped, so a skill's files stay. L3-3: the take-back restores `intake.recorded()` (`:223`, `:327`), the entry as it was when the intake STARTED, so a change another writer made to the same item before the confirmation (a `refused` status, another update's pin) is undone. Minors on the same method are edges of the fix: L3-4 (the entry is reverted before the shipped override, so the store refuses), L3-5 (a fault before the credential write leaves the old destination's secret under an entry that names the new one), L2-1 (the "invalid verdict" test never reaches the closed-list check). Reported to the operator 2026-12-24; carried by PLAN-KIT-12 deliverables 5 and 6 (operator, 2026-12-25). A question beside it, L1-1: the verdict cache is keyed by the text digest alone although the verdict is judged against the item's declared purpose (`model-work/07-untrusted-text-screening.adoc:95`), a correction of the specification.
  RESOLVED 2026-12-27 by PLAN-KIT-12 deliverables 5 and 6 (#1285). L1-1, the key of the verdict cache, stays open.
> ↪ Archived to history.md § "Open Defect: PLAN-KIT-08 layer-3 majors L3-1, L3-3, L3-5 (relocated 2026-12-26)" — resolved by PLAN-KIT-10 deliverables 7 and 8 (#1264); the callers are owed outside
- 2026-12-25, PLAN-KIT-13 layer-3 major F1 (`landings/PLAN-KIT-13.md`, re-read at `71bbc472e`): `DeliverableLabeller.introductions` (`DeliverableLabeller.java:153-167`) asks the labels left after the narrowing by files, not the module record. A module that detects `sveltekit`, a deliverable that changes only `*.ts` files and an outline that adds `sveltekit` give the finding `introduced_technology_without_file`, which holds the outline gate, although nothing is introduced; ADR `core-kit/009:44` names that addition as the way to the `sveltekit` items and ADR `core-kit/010:26` makes it a finding. Latent: no caller yet. Carried by PLAN-KIT-12 deliverable 7 (operator 2026-12-25), with the sentences of F7 and the edges F2 and F3. Beside it a gap (F6): the labels with their sources in the outline record and the explanation in the task record are booked as owed to `plan-marshall-mcp`, although the records are in this repository; carried by PLAN-KIT-16 deliverable 5 (operator 2026-12-25).
  F1 RESOLVED 2026-12-27 by PLAN-KIT-12 deliverable 7 (#1285); F6 stays open with PLAN-KIT-16 deliverable 5.

## Watches

- Minors of the shipped plans are carried by the plans below and stay in their landing records; each item is a deliverable or a stated edge of one, so none is chased here.
  [keep: open_item — PLAN-KIT-14, 15 and 16 are staged; the entry stays until each has landed]
  KIT-01 (`history.md:128-133`) by PLAN-KIT-10 (shipped 2026-12-26, #1264: the verdict for an absent template, `patch` against replace, the required-member order, duplicate-key tests, the pin form). KIT-02 (`history.md:134-141`) by PLAN-KIT-14 (L3-3, an owner ended before a start) and PLAN-KIT-15 (the rest, and whether concurrent callers of a `shared` handle are serialised). KIT-03 (`history.md:142-150`) by PLAN-KIT-07 (shipped 2026-12-23, #1192: credential, proxy, digest and `Duration`, archive name, scan and span unit, the test that cannot fail) and PLAN-KIT-11 (shipped 2026-12-23, #1206: `releaseUrl`, the lookup comparison, the `Duration` calls of `ReleaseLookup`). KIT-04 (`history.md:151-160`) by PLAN-KIT-17 (shipped 2026-12-25, #1255: `kit-item` topic rule, machine qualification checks, the weak tests, the generator) and PLAN-KIT-16 (the `tools[]` source). KIT-05 (`history.md:161-170`) by PLAN-KIT-10 (shipped 2026-12-26, #1264: the `ecosystems` and `ProjectKit` leftovers, the schema id, the cross-module path) and PLAN-KIT-06 (the spec wording).
- 2026-12-22, minors of the shipped PLAN-KIT-06 (`landings/PLAN-KIT-06.md`: L1-2 to L1-5, L2-1 to L2-5, L3-2 to L3-8): the schema carries the item-id grammar five times and not three; a shipped plain name is not guarded against a server id; `ShippedLabelsCheck.check` only returns violations, so the build failure exists once the assembly calls it; test gaps (no exactly-48-character control, no `KitOrderTest`, three `KitVocabulary` refusals untested, `ProvidesCheckTest` uses literal ids); `KitVocabulary` seed order comes from `Set.of`; `addLabel` extends the closed concern vocabulary; a refiner in a lower layer than its target throws a misleading "form a cycle"; a replacement cycle drops both items. The ordering and replacement edges (L3-4, L3-5) are inputs of PLAN-KIT-12, which validates replacement maps; PLAN-KIT-13 shipped 2026-12-25 and orders a selection without a check of the layer (its F5).
  SETTLED 2026-12-27: PLAN-KIT-12, the plan the entry waited for, shipped (#1285); the minors stay in the landing record.
> ↪ Archived to history.md § "Watch: minors of the shipped PLAN-KIT-09 (relocated 2026-12-24)" — PLAN-KIT-09 minors: PLAN-KIT-11, the plan the entry waited for, shipped 2026-12-23 (#1206); the minors stay in `landings/PLAN-KIT-09.md`
> ↪ Archived to history.md § "Watch: minors of the shipped PLAN-KIT-19 (relocated 2026-12-25)" — PLAN-KIT-19 minors: PLAN-KIT-17, the plan the entry waited for, shipped 2026-12-25 (#1255); the minors stay in `landings/PLAN-KIT-19.md`
> ↪ Archived to history.md § "Watch: minors of the shipped PLAN-KIT-07 (relocated 2026-12-24)" — PLAN-KIT-07 minors: PLAN-KIT-11, the plan the entry waited for, shipped 2026-12-23 (#1206); the minors stay in `landings/PLAN-KIT-07.md`, the proxy selector is owed outside (row in `doc/plans/owed-outside.adoc`)
- The two dropped gate rewrites (288 files of KIT-04, 291 of KIT-05): PLAN-KIT-18, run alone; the closure branch's rewrite landed as #1144 (one file), so the plan starts with the gate run and closes without a commit if nothing is left.
- GAP and technology evidence (`history.md:171-180`), decided 2026-12-16: the registry stores are PLAN-KIT-09, the labels and match rule PLAN-KIT-06, the intake driver PLAN-KIT-11, the levels engine PLAN-KIT-12, the selection per task PLAN-KIT-13 and PLAN-KIT-16, the technology detection and its evidence PLAN-KIT-08 (the display of the evidence in PLAN-KIT-13). Done when those plans have landed.
  [keep: open_item — the entry stays until KIT-12 and 16 have landed; KIT-06 and KIT-09 landed 2026-12-22, KIT-11 on 2026-12-23, KIT-08 on 2026-12-24, KIT-13 on 2026-12-25]
- 2026-12-24, minors of the shipped PLAN-KIT-11 (`landings/PLAN-KIT-11.md`: L1-2, L2-2 to L2-4, L3-6 to L3-15): a template version update or an address change without a restated credential deletes the stored one without saying so; a rejected server intake can still be confirmed; a reinstall at the same pin resets `recordedAt`; every `UncheckedIOException` of the digest step reads `source_unreachable`; oversize files do not count toward the 16-file limit; eight reason codes of the driver are in no specification file; `KitIntakeRecorder.server` returns `@Nullable`; test gaps beyond the landing's own list. The adoption of PLAN-KIT-12 deliverable 3 builds on this driver.
  SETTLED 2026-12-27: PLAN-KIT-12, the plan the entry waited for, shipped (#1285); the minors stay in the landing record.
> ↪ Archived to history.md § "Watch: cleanup of 2026-12-24 (relocated 2026-12-25)" — superseded by the cleanup of 2026-12-25 (see `## Watches`)
> ↪ Archived to history.md § "Watch: cross-check of 2026-12-21 over the 14 staged specs (relocated 2026-12-24)" — the cross-check of 2026-12-21 is superseded by the one of 2026-12-24 (see `## Watches`)
> ↪ Archived to history.md § "Watch: collisions with other epics (relocated 2026-12-25)" — PLAN-KIT-08, the plan the entry waited for, landed 2026-12-24 (#1221) with no conflict of the record shape
> ↪ Archived to history.md § "Watch: minors of the shipped PLAN-KIT-08 (relocated 2026-12-26)" — PLAN-KIT-08 minors: PLAN-KIT-10, the plan the entry waited for, shipped 2026-12-26 (#1264); the minors stay in `landings/PLAN-KIT-08.md`
- 2026-12-25, minors of the shipped PLAN-KIT-13 (`landings/PLAN-KIT-13.md`: F4, F5, I2, I3; F2, F3 and F7 are in PLAN-KIT-12 deliverable 7): the explanation of a narrowed tool omits the server's label; a `refines` against the layer order makes the resolver throw (a claim of PLAN-KIT-12). I1 (a project root inside an ignored directory has no secret file listed) is older and was sent to `pm-mcp-core-closure`.
  SETTLED 2026-12-27: PLAN-KIT-12, the plan the entry waited for, shipped (#1285); the minors stay in the landing record.
> ↪ Archived to history.md § "Watch: F1 of the shipped PLAN-KIT-17 (relocated 2026-12-26)" — PLAN-CL-109 (#1262) corrected the three places, checked on `main` 2026-12-26
- 2026-12-26, minors of the shipped PLAN-KIT-10 (`landings/PLAN-KIT-10.md`: F3 to F8): an operator's `file_exists` rule in another spelling than the shortest relative one is stored and never holds; three validators have no test of the member order; `docs` is never named as an unlisted ecosystem while `kits/03:97` says nothing is decided silently; two slips in ADRs `core-config/016` and `017`; `plantuml` on every documentation tree reaches the default whitelist.
  SETTLED 2026-12-27: PLAN-KIT-12, the plan the entry waited for, shipped (#1285); the minors stay in the landing record.
- 2026-12-25, cleanup: the eight staged specs re-grounded at `93e3ee58e` by one read-only leaf (53 verdicts persisted: 37 corroborated, 1 contradicted and re-scoped in place, 15 unverifiable). Re-scoped: KIT-13 claim 1 (PLAN-KIT-08 now produces the record's ecosystems and technologies and the file attribution). Deliverable texts corrected: KIT-12 deliverable 1 (no empty default, `general` items), KIT-13 deliverable 1, KIT-14 deliverables 2 and 4, KIT-18 deliverable 1 (the closure branch is gone). Claims added: KIT-12 (what `DetectedKit` gives and lacks), KIT-13 (four edges). Moved line numbers corrected in KIT-10, 12, 14, 16, 17. Surfaces: `ConfigFileKindPinTest` of `pm-runtime` in KIT-12, ADR 035 in KIT-14. Told and not changed, because it is no file of this ledger: `.claude/skills/land-spec/SKILL.md:68-69` says the kit epic has no First Instruction, but every staged spec has one.
  SUPERSEDED by the cleanup of 2026-12-27.
> ↪ Archived to history.md § "Watch: the eight open questions, all decided 2026-12-21 (relocated 2026-12-24)" — all eight questions are decided and each decision stands in `## Decisions`
<!-- end-condense-generation: 2 -->

<!-- condense-generation: 3 -->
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

- Shipped, 16 plans, each with its landing record `landings/PLAN-KIT-NN.md`: PLAN-KIT-01 #1105, 02 #1114, 03 #1119, 04 #1128, 05 #1137 (`history.md:273-277`); 06 #1151, 07 #1192, 08 #1221, 09 #1163, 10 #1264, 11 #1206, 12 #1285, 13 #1241 (`history.md:279-286`); 17 #1255 (`history.md:290`); 19 #1171 (`history.md:292`); 14 #1306. WS-01 to WS-05 are complete.
- What they built is latent for the most part: the callers are the assembly's and the clients', one row each in `doc/plans/owed-outside.adoc`.
- Overlaps the cross-check reports for every KIT plan are the shared documents (`doc/Traceability.adoc`, `doc/plans/README.adoc`, `doc/plans/owed-outside.adoc`, `doc/implementation-watch/`), each an append on the KIT side. `history.md:278`.
- PLAN-KIT-14 (WS-07, 5): SHIPPED 2026-12-27, #1306 (`dbd753545`), `landings/PLAN-KIT-14.md`: the worker-end listener, the worktree-removal seam, the memory of the last 8192 ended worker generations, the listed read set of an upstream server, the refusal `proxy_not_allowlisted`. Three-layer analysis: no blocker, no major, three minors (F1 to F3), five infos. All of it is latent until the assembly wires it.
- PLAN-KIT-15 (WS-07, 5, KIT-14 has shipped): the KIT-02 minors, and since 2026-12-28 what KIT-14 left wrong in the documents (deliverable 5). Re-grounded 2026-12-28 at `f63fa4c92`: deliverable 1 also covers the loop of `ownerEnded` and the refusal nobody logs; the second clause of deliverable 3 holds today and is a regression guard; the descriptor test of deliverable 4 was asked for something `setsid()` cannot show and is re-worded.
- PLAN-KIT-16 (WS-06, 8, KIT-13 has shipped): `tools[]` on the task record, the bound set and the plan kit, `adopt`, the delivery rules as pure functions, the stored labels and `kit_reasons` (deliverable 5), the read that sets a skill to `refused` (deliverable 6, with the race against the intake and the way back of a refused item), the leftovers of PLAN-KIT-12 (deliverable 7), two gaps of the intake's screening (deliverable 8). At the leftover cap of 8, nothing more is added. It does not touch `runtime.worker`. Re-grounded 2026-12-28 at `f63fa4c92`: three citations, the surface extended (`core.kit`, the role's outline schema, three documents); PLAN-SE-06 of `pm-mcp-core-shared-engine` starts after it, or this plan starts after that one. It has shared many files with closure plans, so the gate decides when it starts. `history.md:289`.
- PLAN-KIT-18 (WS-07, 1, no dependency): the two dropped gate rewrites in their own commit. It runs ALONE: its surface is the source trees of all modules, so it is admitted only into an empty running set of all epics. The gate run is likely to rewrite little or nothing. `history.md:291`.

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
- 2026-12-28 (orchestrator, under the operator's leftovers rule of 2026-12-13; the operator can reverse) — F2 to F4 of PLAN-KIT-14, false or incomplete sentences in documents, are PLAN-KIT-15 deliverable 5, which brings it to the cap of 5. F1 changes behaviour and waits for the operator's word. Alternative not taken: a plan of its own.
- 2026-12-28 (operator: "analyze, cleanup, condense, land and emit") — The marker of the second condense was removed for a third snapshot.

## Open Defects

- CLOSED 2026-12-27 by PLAN-KIT-14 (#1306), 2026-12-20's PLAN-KIT-02 layer-3 majors M-A (owner-end events), M-B (upstream confinement), M-C (egress advisory): closed as far as this repository goes; the registration of the listeners, the reports of removed worktrees and the `WithheldFilesPort` are owed to `plan-marshall-mcp`, the enforcement to `pm-exec` (`pm-mcp-clients`). `history.md:391`.
- 2026-12-28, F1 of PLAN-KIT-14 (minor, false claim in ADR `runtime-upstream/004`): the control of `egress_hosts` accepts a template that names `HTTP_PROXY` alone, but the proxy serves `CONNECT` alone, so an HTTPS client of that server finds no proxy. Latent. Waits for the operator's word on a fix.
  [keep: open_item — open until the operator decides]
- 2026-12-25, gap F6 of PLAN-KIT-13: the labels of a deliverable with their sources and the explanation of a task's kit have no place in the records; carried by PLAN-KIT-16 deliverable 5. `history.md:396`.
  [keep: open_item — open until the carrying plans have landed]
- 2026-12-27, two gaps of the intake's screening, both decided by the operator the same day and carried by PLAN-KIT-16 deliverable 8: level 1 checks the schemas of an upstream tool for their length alone (`KitLevelOne.java:220-243`, finding `pm-mcp-core-closure-003`), and the verdict cache is keyed by the text without the item's purpose (`KitVerdictCache.java:62,77`, L1-1 of PLAN-KIT-11, `history.md:393`). Latent: `KitIntake` has no caller on `main`.
  [keep: open_item — open until PLAN-KIT-16 has landed]
- Closed since the first condense: the "landing incomplete" entries (the standing rule is in `## Decisions`), the majors of PLAN-KIT-06, 08, 11 and 13. `history.md:389-397`.
  [keep: open_item — the pointer to the closed entries, no open work]

## Watches

- Minors of the shipped plans stay in their landing records. Still carried by a staged plan: KIT-02 by PLAN-KIT-15 (among them whether concurrent callers of a `shared` handle are serialised); KIT-04 by PLAN-KIT-16 (the `tools[]` source). `history.md:401-403`.
  [keep: open_item — open until the carrying plans have landed]
- The two dropped gate rewrites (288 files of KIT-04, 291 of KIT-05): PLAN-KIT-18, run alone, closed without a commit if nothing is left. `history.md:409`.
- The gaps decided on 2026-12-16 are built but for the selection per task of PLAN-KIT-16; done when it has landed. `history.md:410`.
- Minors no plan carries, for the time before the close: those of PLAN-KIT-06, 10, 11 and 13 and F6 to F8 of PLAN-KIT-12, each in its landing record. `history.md:404`, `:412`, `:418`, `:421`.
  [keep: open_item — accept or carry them before the epic closes]
- 2026-12-28, for the wiring of PLAN-KIT-14 in `plan-marshall-mcp`: the listener runs inside the supervision pass and ends servers one after the other, up to 5 s each, so it should hand the work over; the new constructor of `WorkerGradingHarness` is the one that reports removals; a server can write `.git` of its project root (F6 to F8 of `landings/PLAN-KIT-14.md`).
  [keep: open_item — until the assembly wires the listeners]
- 2026-12-28, cleanup: the three staged specs re-grounded at `f63fa4c92` by one read-only leaf and re-read here (16 verdicts: 14 corroborated, 2 unverifiable, which are instructions). No claim was contradicted, no deliverable was done or obsolete; KIT-15 and KIT-16 were made exact, KIT-18 needed nothing. Told and not changed, because it is no file of this ledger: `.claude/skills/land-spec/SKILL.md` says the kit epic has no First Instruction, but every staged spec has one.
  [keep: open_item — the record of this cleanup, until the next one replaces it]
<!-- end-condense-generation: 3 -->

<!-- condense-generation: 4 -->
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

- Shipped, 17 plans, each with its landing record `landings/PLAN-KIT-NN.md`: PLAN-KIT-01 #1105, 02 #1114, 03 #1119, 04 #1128, 05 #1137 (`history.md:273-277`); 06 #1151, 07 #1192, 08 #1221, 09 #1163, 10 #1264, 11 #1206, 12 #1285, 13 #1241 (`history.md:279-286`); 17 #1255 (`history.md:290`); 19 #1171 (`history.md:292`); 14 #1306 (`history.md:470`); 15 #1323. WS-01 to WS-05 are complete.
- What they built is latent for the most part: the callers are the assembly's and the clients', one row each in `doc/plans/owed-outside.adoc`.
- Overlaps the cross-check reports for every KIT plan are the shared documents (`doc/Traceability.adoc`, `doc/plans/README.adoc`, `doc/plans/owed-outside.adoc`, `doc/implementation-watch/`), each an append on the KIT side. `history.md:278`.
- PLAN-KIT-15 (WS-07, 5): SHIPPED 2026-12-28, #1323 (`92e3b0558`), `landings/PLAN-KIT-15.md`: every pass over several servers goes on after a failed end, a group that outlives its leader gives up its streams and proxy and is named, a call in flight holds the idle clock and the idle end runs off the timers' thread, the spawn runs outside the registry monitor, `HTTPS_PROXY` is required, and the documents PLAN-KIT-14 left wrong are right. Three-layer analysis: no blocker, no major, seven minors (F1 to F7), four infos. All of it is latent until the assembly wires the pool. WS-07 has PLAN-KIT-18 left.
- PLAN-KIT-16 (WS-06, 8, KIT-13 has shipped): `tools[]` on the task record, the bound set and the plan kit, `adopt`, the delivery rules as pure functions, the stored labels and `kit_reasons` (deliverable 5), the read that sets a skill to `refused` (deliverable 6, with the race against the intake and the way back of a refused item), the leftovers of PLAN-KIT-12 (deliverable 7), two gaps of the intake's screening (deliverable 8). At the leftover cap of 8, nothing more is added. It does not touch `runtime.worker`. Re-grounded again 2026-12-28 at `92e3b0558`: two citations moved, no claim contradicted. It must not run beside PLAN-SE-02 or PLAN-SE-06 of `pm-mcp-core-shared-engine` nor beside PLAN-CL-117 of `pm-mcp-core-closure` (they rewrite `InstanceComposition.java` or `workflow.plan`), and it shares three files with PLAN-CL-118; none of them ran on 2026-12-28. The gate decides when it starts. `history.md:289`.
- PLAN-KIT-18 (WS-07, 1, no dependency): the two dropped gate rewrites in their own commit. It runs ALONE: its surface is the source trees of all modules, so it is admitted only into an empty running set of all epics. The gate run is likely to rewrite little or nothing. Re-grounded 2026-12-28 at `92e3b0558`, unchanged; that set was empty that evening. `history.md:291`.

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

## Open Defects

- CLOSED 2026-12-28 by PLAN-KIT-15 (#1323), F1 of PLAN-KIT-14 (minor, false claim in ADR `runtime-upstream/004`): the control of `egress_hosts` accepted `HTTP_PROXY` alone; it now requires `HTTPS_PROXY` (ADR `runtime-upstream/007`).
- 2026-12-28, F2 and F7 of PLAN-KIT-15 (minors, false statements): ADR `runtime-upstream/008` says the drain names nothing as terminated whose kill failed, but a leader that has not exited 5 s after `SIGKILL` is named so and logged nowhere (`UpstreamServerRegistry.java:667-673`, `UpstreamServerInstance.java:540-561`); `pm-runtime/README.adoc:182-183` still asks for "a proxy variable". Latent. They wait for the shared leftover plan, which needs the operator's word.
  [keep: open_item — open until a plan carries them]
- 2026-12-25, gap F6 of PLAN-KIT-13: the labels of a deliverable with their sources and the explanation of a task's kit have no place in the records; carried by PLAN-KIT-16 deliverable 5. `history.md:396`.
  [keep: open_item — open until the carrying plans have landed]
- 2026-12-27, two gaps of the intake's screening, both decided by the operator the same day and carried by PLAN-KIT-16 deliverable 8: level 1 checks the schemas of an upstream tool for their length alone (`KitLevelOne.java:220-243`, finding `pm-mcp-core-closure-003`), and the verdict cache is keyed by the text without the item's purpose (`KitVerdictCache.java:62,77`, L1-1 of PLAN-KIT-11, `history.md:393`). Latent: `KitIntake` has no caller on `main`.
  [keep: open_item — open until PLAN-KIT-16 has landed]
- Closed: the "landing incomplete" entries (the standing rule is in `## Decisions`), the majors of PLAN-KIT-06, 08, 11 and 13 (`history.md:389-397`), and the three of PLAN-KIT-02, by PLAN-KIT-14 (`history.md:573`; the wiring is owed to `plan-marshall-mcp`, the enforcement to `pm-mcp-clients`).
  [keep: open_item — the pointer to the closed entries, no open work]

## Watches

- Minors of the shipped plans stay in their landing records. Those of KIT-02 landed with PLAN-KIT-15. Still carried by a staged plan: KIT-04 by PLAN-KIT-16 (the `tools[]` source). `history.md:401-403`.
  [keep: open_item — open until PLAN-KIT-16 has landed]
- The two dropped gate rewrites (288 files of KIT-04, 291 of KIT-05): PLAN-KIT-18, run alone, closed without a commit if nothing is left. `history.md:409`.
- The gaps decided on 2026-12-16 are built but for the selection per task of PLAN-KIT-16; done when it has landed. `history.md:410`.
- Minors no plan carries, for the time before the close: those of PLAN-KIT-06, 10, 11 and 13 and F6 to F8 of PLAN-KIT-12, each in its landing record. `history.md:404`, `:412`, `:418`, `:421`.
  [keep: open_item — accept or carry them before the epic closes]
- 2026-12-28, for the wiring of PLAN-KIT-14 in `plan-marshall-mcp`: the listener runs inside the supervision pass and ends servers one after the other, up to 5 s each, so it should hand the work over; the new constructor of `WorkerGradingHarness` is the one that reports removals; a server can write `.git` of its project root (F6 to F8 of `landings/PLAN-KIT-14.md`).
  [keep: open_item — until the assembly wires the listeners]
- 2026-12-28, for the wiring of PLAN-KIT-15 in `plan-marshall-mcp`: the relay must bracket every call with `beginCall()`, or a silent call over 900 s is ended as before; an `IllegalStateException` of `start` or `beginCall()` means "start again", and in the short window after the idle timer expired a second start can return the same instance; an owner's end that an idle end swallows is not logged when the signal is refused; an `Error` in a pass can make a start of that owner wait without a bound (F3 to F5 and F8 to F11 of `landings/PLAN-KIT-15.md`).
  [keep: open_item — until the assembly wires the pool]
- 2026-12-28, second cleanup of the day, at `92e3b0558`: PLAN-KIT-16 and PLAN-KIT-18 re-grounded (12 verdicts: 10 corroborated, 2 unverifiable, which are instructions), no claim contradicted, two citations moved. Still true and not this ledger's: `.claude/skills/land-spec/SKILL.md` says the kit epic has no First Instruction, but every staged spec has one. `history.md:593`.
  [keep: open_item — the record of this cleanup, until the next one replaces it]
<!-- end-condense-generation: 4 -->

<!-- condense-generation: 5 -->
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

- Shipped, 18 plans, each with its landing record `landings/PLAN-KIT-NN.md`: PLAN-KIT-01 #1105, 02 #1114, 03 #1119, 04 #1128, 05 #1137 (`history.md:273-277`); 06 #1151, 07 #1192, 08 #1221, 09 #1163, 10 #1264, 11 #1206, 12 #1285, 13 #1241 (`history.md:279-286`); 17 #1255 (`history.md:290`); 19 #1171 (`history.md:292`); 14 #1306 (`history.md:470`); 15 #1323 (`history.md:639`); 20 #1374 (2027-01-01). WS-01 to WS-05 are complete.
- What they built is latent for the most part: the callers are the assembly's and the clients', one row each in `doc/plans/owed-outside.adoc`.
- Overlaps the cross-check reports for every KIT plan are the shared documents (`doc/Traceability.adoc`, `doc/plans/README.adoc`, `doc/plans/owed-outside.adoc`, `doc/implementation-watch/`), each an append on the KIT side. `history.md:278`.
- PLAN-KIT-16 (WS-06, 5, KIT-13 has shipped): `tools[]` on the task record, the bound set and the plan kit, `adopt`, the delivery rules as pure functions, the stored labels and `kit_reasons` (deliverable 5). Re-grounded 2027-01-01 at `4d3f4aab5`; its deliverable 3 now refuses through `KitRegistryStore.refuse`. It must not run beside PLAN-SE-06 to 08, 10 and 12 to 20 of `pm-mcp-core-shared-engine` (2026-12-31).
- PLAN-KIT-21 (WS-08, 5, its dependency PLAN-KIT-20 has landed): what an unattended update needs recorded: the consents, the pin of a release, what a licence was read from, what a remote call sends, and two places where the code is behind the specification (`scan_toolchains`, the length of a `server_id`). It creates the enum of `read_from` in `core.kit` that PLAN-KIT-22 uses. Re-grounded 2027-01-01. No question is open.
- PLAN-KIT-23 (WS-06, 5, no dependency): the texts inside a tool's schemas at level 1, the key of the verdict cache, the listing of a checkout's skills, the repair of the `kit` member, and F4 and F7 of PLAN-KIT-20. Works in `runtime.kit`, so never beside PLAN-KIT-21 or 24. Re-grounded 2027-01-01. No question is open.
- PLAN-KIT-24 (WS-08, 5, after PLAN-KIT-21 and 22): the daily lookup, the conditions of an unattended update, the licence comparison, the unattended update with F6 of PLAN-KIT-20, the report `kit.updated`. Re-grounded 2027-01-01. No question is open.
- PLAN-KIT-22 (WS-08, 6, after PLAN-KIT-21): fixed environment values of a server template: the rules moved to `pm-core`, the member with its refusals, the redaction values at the load, the launch environment, the licence a template states, and F1, F3, F8 and F12 of PLAN-KIT-20 at the launcher (deliverable 6). Re-grounded 2027-01-01. One question is open, F1, the operator's; no emit before its answer.
- PLAN-KIT-18 (WS-07, 1, no dependency): the two dropped gate rewrites in their own commit. It runs ALONE: its surface is the source trees of all modules, so it is admitted only into an empty running set of all epics. The gate run is likely to rewrite little or nothing. Re-grounded 2026-12-28 at `92e3b0558`, unchanged; that set was empty that evening. `history.md:291`.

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

## Open Defects

- 2027-01-01, F1 of PLAN-KIT-20 (major, in the specification): a relative argument of a local server's start command, such as `stdio`, that happens to name a file in the project or the worktree refuses the start and marks the item `refused` on the whole machine (`UpstreamServerLauncher.java:486-497`, `KitProgramRefusal.java:41-52`, `08-catalogue-records.adoc:206-209`); a repository or a worker can cause it. Latent: the launcher has no caller here or in `plan-marshall-mcp`. What the rule should say is the operator's question; carried by PLAN-KIT-22 deliverable 6.
  [keep: open_item — open until the operator has answered and PLAN-KIT-22 has landed]
- 2027-01-01, F3, F8 and F12 of PLAN-KIT-20 (minors): `UpstreamServerRegistry.killPending` still names a process as terminated that outlived `SIGKILL` (the rest of F2 of PLAN-KIT-15), the wiring of `KitProgramRefusal` has no row in `owed-outside.adoc`, and three test cases cannot fail. Carried by PLAN-KIT-22 deliverable 6.
  [keep: open_item — open until PLAN-KIT-22 has landed]
- 2027-01-01, F4 and F7 of PLAN-KIT-20 (minors): a skill directory replaced by a file or a dangling link leaves the item `active`, and no test fails without the second read of `KitRegistryStore.refuse`. Carried by PLAN-KIT-23 deliverable 5.
  [keep: open_item — open until PLAN-KIT-23 has landed]
- 2027-01-01, F6 of PLAN-KIT-20 (minor): a refusal of another item in the middle of a confirmation leaves the item recorded half done. Carried by PLAN-KIT-24 deliverable 4.
  [keep: open_item — open until PLAN-KIT-24 has landed]
- 2026-12-29, the specification names an unattended update under remembered consents (#1343) and nothing of it is built; `kits/01-items-and-registry.adoc:17` still says that nothing moves without the operator's act. Carried by PLAN-KIT-21 and PLAN-KIT-24.
  [keep: open_item — open until PLAN-KIT-24 has landed]
- 2026-12-30, the specification of #1355 is ahead of the code: a server template cannot fix an environment value (carried by PLAN-KIT-22), and a licence does not say what it was read from, nor the intake of a remote server what a call sends (carried by PLAN-KIT-21 deliverables 3 and 4). Latent: the release ships no template and the intake has no caller on `main`.
  [keep: open_item — open until PLAN-KIT-21 and PLAN-KIT-22 have landed]
- 2026-12-25, gap F6 of PLAN-KIT-13: the labels of a deliverable with their sources and the explanation of a task's kit have no place in the records; carried by PLAN-KIT-16 deliverable 5. `history.md:396`.
  [keep: open_item — open until the carrying plans have landed]
- 2026-12-27, two gaps of the intake's screening, both decided by the operator the same day and carried by PLAN-KIT-23 deliverables 1 and 2: level 1 checks the schemas of an upstream tool for their length alone (`KitLevelOne.java:222-245`, finding `pm-mcp-core-closure-003`), and the verdict cache is keyed by the text without the item's purpose (`KitVerdictCache.java:62,77`, L1-1 of PLAN-KIT-11, `history.md:393`). Latent: `KitIntake` has no caller on `main`.
  [keep: open_item — open until PLAN-KIT-23 has landed]
- Closed: the "landing incomplete" entries (the standing rule is in `## Decisions`), the majors of PLAN-KIT-06, 08, 11 and 13 (`history.md:389-397`), the three of PLAN-KIT-02, by PLAN-KIT-14, F1 of PLAN-KIT-14, by PLAN-KIT-15, F7 of PLAN-KIT-15 and the item that stays in use although it is no longer what was checked, by PLAN-KIT-20 (`history.md:573`, `:745`; the calls of the last are owed to `plan-marshall-mcp`; the wiring is owed to `plan-marshall-mcp`, the enforcement to `pm-mcp-clients`).
  [keep: open_item — the pointer to the closed entries, no open work]

## Watches

- Minors of the shipped plans stay in their landing records. Those of KIT-02 landed with PLAN-KIT-15. Still carried by a staged plan: KIT-04 by PLAN-KIT-16 (the `tools[]` source). `history.md:401-403`.
  [keep: open_item — open until PLAN-KIT-16 has landed]
- The two dropped gate rewrites (288 files of KIT-04, 291 of KIT-05): PLAN-KIT-18, run alone, closed without a commit if nothing is left. `history.md:409`.
- The gaps decided on 2026-12-16 are built but for the selection per task of PLAN-KIT-16; done when it has landed. `history.md:410`.
- Minors no plan carries, for the time before the close: those of PLAN-KIT-06, 10, 11 and 13 and F6 to F8 of PLAN-KIT-12, each in its landing record. `history.md:404`, `:412`, `:418`, `:421`.
  [keep: open_item — accept or carry them before the epic closes]
- 2026-12-28, for the wiring of PLAN-KIT-14 in `plan-marshall-mcp`: the listener runs inside the supervision pass and ends servers one after the other, up to 5 s each, so it should hand the work over; the new constructor of `WorkerGradingHarness` is the one that reports removals; a server can write `.git` of its project root (F6 to F8 of `landings/PLAN-KIT-14.md`).
  [keep: open_item — until the assembly wires the listeners]
- 2026-12-28, for the wiring of PLAN-KIT-15 in `plan-marshall-mcp`: the relay must bracket every call with `beginCall()`, or a silent call over 900 s is ended as before; an `IllegalStateException` of `start` or `beginCall()` means "start again", and in the short window after the idle timer expired a second start can return the same instance; an owner's end that an idle end swallows is not logged when the signal is refused; an `Error` in a pass can make a start of that owner wait without a bound (F3 to F5 and F8 to F11 of `landings/PLAN-KIT-15.md`).
  [keep: open_item — until the assembly wires the pool]
- 2027-01-01, for the wiring of PLAN-KIT-20 in `plan-marshall-mcp`: an argument that hides its file in an option (`--require=/x/hook.js`, `-javaagent:/x.jar`) or names a directory with code passes the check before a start, as specified; an audit record of a changed tool list that the sink refused is delivered only by the next comparison, so the assembly needs one at its start (F2 and F5 of `landings/PLAN-KIT-20.md`).
  [keep: open_item — until the assembly wires the calls]
- 2027-01-01, cleanup at `4d3f4aab5`: PLAN-KIT-16, 21, 22, 23 and 24 re-grounded (37 verdicts: 32 corroborated, 5 unverifiable, which are instructions, statements or the open question), no claim contradicted; premises corrected where #1374 changed the registry and the launcher. PLAN-KIT-18 was not read again; it re-grounds itself and runs alone. The sentence of `.claude/skills/land-spec/SKILL.md` about the First Instruction of this epic is gone.
  [keep: open_item — the record of this cleanup, until the next one replaces it]
<!-- end-condense-generation: 5 -->

<!-- condense-generation: 6 -->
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
- PLAN-KIT-16 (WS-06, 5): the kit on the task record and in the plan instance, `adopt`, the delivery rules, the stored labels. Re-grounded 2027-01-02 at `54d157c50`. It waits for PLAN-SE-10 (#1395; the package `workflow.plan`) and PLAN-CL-127 (`InstanceComposition.java`), and does not run beside PLAN-SE-06 to 08 and 12 to 20. Details: `history.md:813`.
- PLAN-KIT-23 (WS-06, 5, no dependency): the texts inside a tool's schemas at level 1, the key of the verdict cache, the listing of a checkout's skills, the repair of the `kit` member, F4 and F7 of PLAN-KIT-20. Re-grounded 2027-01-02. May run beside PLAN-KIT-22, never beside PLAN-KIT-24 (same package). One question is open, Q1, the operator's: whether a changed purpose makes an update screen every file again; no emit before its answer. Details: `history.md:815`.
- PLAN-KIT-24 (WS-08, 6, after PLAN-KIT-22): the daily lookup, the conditions of an unattended update, the licence comparison, the update itself, the report `kit.updated`, and the leftovers of PLAN-KIT-21 (deliverable 6, built first). It also waits for PLAN-CL-121 (#1400), which changes `report-event.schema.json`. Re-grounded 2027-01-02. No question is open. Details: `history.md:816`.
- PLAN-KIT-22 (WS-08, 6, its dependencies have landed): fixed environment values of a server template, the licence a template states, four leftovers of PLAN-KIT-20 at the launcher. Re-grounded 2027-01-02; it shares no production source with a plan that runs. 60 to 70 files. No question is open. Details: `history.md:817`.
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

## Open Defects

- F1 of PLAN-KIT-20 (major, in the specification): a relative argument that happens to name a file of the project marks a local server `refused` on the whole machine. Latent. Decided 2027-01-01: only that start is refused; carried by PLAN-KIT-22 deliverable 6. `history.md:939`.
  [keep: open_item — open until PLAN-KIT-22 has landed]
- F3, F8 and F12 of PLAN-KIT-20 (minors at the launcher and its registry): PLAN-KIT-22 deliverable 6. `history.md:941`.
  [keep: open_item — open until PLAN-KIT-22 has landed]
- F4 and F7 of PLAN-KIT-20 (minors in `runtime.kit`): PLAN-KIT-23 deliverable 5. `history.md:943`.
  [keep: open_item — open until PLAN-KIT-23 has landed]
- F6 of PLAN-KIT-20 and F10 of PLAN-KIT-21 (minors): another write of the registry, a refusal or since #1391 a check, in the middle of a confirmation leaves the item recorded half done. Carried by PLAN-KIT-24 deliverable 4. `history.md:945`.
  [keep: open_item — open until PLAN-KIT-24 has landed]
- 2027-01-02, F1 of PLAN-KIT-21 (major): an item that waits for an update never gets the pin of a later release (`KitIntake.java:238`), and a release published before the update is confirmed is reported as `current` afterwards (`ReleaseLookup.java:390`, `KitIntakeRecorder.java:580`), so it stays hidden until the next one. Latent: `KitIntake` has no caller on `main`. Carried by PLAN-KIT-24 deliverable 6.
  [keep: open_item — open until PLAN-KIT-24 has landed]
- 2027-01-02, F2, F3, F4, F6 to F9, F11 and F12 of PLAN-KIT-21 (minors): the rule of the parameter names sees the top level alone, refuses an added and a dropped tool and never passes a schema that is not closed; a test of it cannot fail; a failed write ends the whole check; four things called owed outside have no row; two sentences are behind the code. Carried by PLAN-KIT-24 deliverable 6.
  [keep: open_item — open until PLAN-KIT-24 has landed]
- The facts an unattended update needs are recorded since #1391; the update itself is not built: PLAN-KIT-24. `history.md:947`.
  [keep: open_item — open until PLAN-KIT-24 has landed]
- The specification of #1355 is ahead of the code in one point: fixed environment values of a server template (PLAN-KIT-22). The origin of a licence and what a remote call sends are built (#1391). Latent. `history.md:949`.
  [keep: open_item — open until PLAN-KIT-22 has landed]
- F6 of PLAN-KIT-13: the labels of a deliverable and the reasons of a task's kit are not stored: PLAN-KIT-16 deliverable 5. `history.md:951`.
  [keep: open_item — open until PLAN-KIT-16 has landed]
- Two gaps of the intake's screening (texts inside a tool's schemas, the key of the verdict cache): PLAN-KIT-23 deliverables 1 and 2. Found 2027-01-02: an update screens only the files whose text changed (`KitIntake.java:494-502`, `kits/02-intake.adoc:29`), so a changed description alone never asks the cache for the others, whatever its key is; Q1, the operator's. Latent. `history.md:953`.
  [keep: open_item — open until the operator has answered and PLAN-KIT-23 has landed]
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
- For the wiring of PLAN-KIT-21 in `plan-marshall-mcp` and `pm-mcp-clients`: an update to a new pin that states no licence keeps the recorded one with its `read_from`, and the intake's case shows the operator none (`KitIntakeCase.licence()`); the client shows the recorded one instead (F5 of `landings/PLAN-KIT-21.md`).
  [keep: open_item — until the assembly wires the intake]
- 2027-01-02, for every epic: `RuntimeLogMessages` has six free WARN identifiers left (104, 126, 127, 170, 198, 199), and PLAN-CL-121 (#1400) takes 198. When they are used up, the range of `AGENTS.md` (100 to 199) has to grow, which is the operator's word.
  [keep: open_item — until the range has grown or records were taken out]
- 2027-01-02, cleanup at `54d157c50`: PLAN-KIT-16, 18, 22, 23 and 24 re-grounded (33 verdicts: 28 corroborated, 5 unverifiable, which are instructions, statements or the open question; one claim of PLAN-KIT-24 was outdated by #1391 and is rewritten). One claim of PLAN-KIT-18, a comparison of two fixed commits, was not repeated.
  [keep: open_item — the record of this cleanup, until the next one replaces it]
<!-- end-condense-generation: 6 -->
