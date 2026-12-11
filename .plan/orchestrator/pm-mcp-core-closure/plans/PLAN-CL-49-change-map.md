# PLAN-CL-49: The change map: two trees, the delta with its reach, the rendering and the result

epic: pm-mcp-core-closure
workstream: WS-08-task-path-own-calls-change-map
lane: runbook
package: change-map (tasks 1 to 3 and 6; the section and facts tasks 4 and 5 are PLAN-CL-50's)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R13, R15, R19, R20. (R10: every claim is proved by a test that fails first; R13: format versions stay 1; R15: `pm-workflow` code.)

Plan parameters:

- R06 developer documentation: `pm-workflow/doc/developer/workflow-finalize.adoc` and `workflow-diagram.adoc`, `pm-core/doc/developer/core-discovery.adoc` (exists since `PLAN-V2-14`, #849); ADR directories `pm-workflow/doc/adr/workflow-finalize/` (last `005`), `workflow-diagram/` and `pm-core/doc/adr/core-discovery/` (next free number of each at outline time, R11).
- R12 log message holder: `WorkflowLogMessages` or `CoreLogMessages`, next free identifier of its level, and `doc/LogMessages.adoc` [append].
- **Read the skills first (R20).** `java-core`, `java-lombok`, `java-null-safety`, `javadoc`, `junit-core` and `cui-testing` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read.

## Objective

The operator of a large change reads its structure before its lines: the modules it adds or removes, the dependencies between modules and the third-party dependencies it adds, removes or replaces, how far it reaches and what in it would be hard to undo. The specification has the server compute this change map without a model, at Phase 6 entry and after every `finalize.settle-commit`; nothing computes it at `820d9a5c`, and the module discovery it reads (`PLAN-V2-14`, #849) yields modules only, no edges. This plan builds the computation over two trees (the base from git objects, never checked out, and the worktree), the delta with its reach, the fixed-width rendering with the hard-to-undo decisions, and the `change_map` result in the finalize facts. The realized (measured) footprint it reads comes through `PLAN-CL-87` D5's footprint resolver over its references record, re-captured by `PLAN-CL-87` D5 at Phase 6 entry and after each settle commit. The sections of the pull-request body, the landing record and the completion report, and the self-review's facts, are `PLAN-CL-50`.

## Provenance

- `PLAN-V2-78 D1` ("Implements" the package): dropped, no deliverable of its own.
- `PLAN-V2-78 D2` (the two trees, `edges_partial`): deliverable 1.
- `PLAN-V2-78 D3` (the delta with `replaced[]`, the partial map; with the reach of item 3): deliverable 2.
- `PLAN-V2-78 D4` (the rendering and the resource): the rendering and the hard-to-undo list are deliverable 3; its placement half (the sections `## Own Calls` and `## Change Map` in the body, the record and the report) is `PLAN-CL-50` deliverable 1.
- `PLAN-V2-78 D5` (the result `change_map` in the finalize facts): deliverable 4; the review facts (item 6) are `PLAN-CL-50` deliverable 3.
- Spec items 3 (reach) and 4 (hard to undo) are not in the old text of `PLAN-V2-78`; they are carried here (deliverables 2 and 3) because the result of item 7 names them.
- Owed outside: the resource route `pm://plan/{plan_id}/change-map`: `plan-marshall-mcp`; the positioned layout for the web app (`workflow-dsl/07-loop-back-diagrams-verification.adoc#diagram-layout`): `PLAN-CL-25` and the clients; the crawl's descriptors per build system: `plan-architecture`.

## Deliverables

Four deliverables, one pull request, one commit per concern, in this order. Each re-reads its points at the head of `main` first and says in the progress note what it found. A deliverable not built is said so in the landing message.

1. **The two trees and the module crawl over git objects (tests first, R10).** (a) Verify first: read the specification (`phase-workflows/05-finalize-review-metrics-descriptor.adoc#change-map` item 1; `domain-extensions/03-module-discovery.adoc`, the server-owned crawl), `pm-core/.../core/discovery/` (`ModuleDiscovery` and the descriptor parsers of `PLAN-V2-14`, landed #849: modules only, no edges), `core.architecture`, `GitOperations` (`readFile` at `:163`; no tree listing and no merge base), `PLAN-PV-01` (the tree listing of the git contract) and `PLAN-AR-06` D1 (the npm and pyproject edge resolvers over `PLAN-AR-01`); the crawl is the module graph's and the git read is the git provider's, so the crawl reads trees through the one `pm-core` `core.spi` worktree-read port `PLAN-CL-87` D5 declares, to which this plan adds the read of the tree at a revision (Operator (2026-12-11, grilling pass 4, J4); its one adapter is owed to `plan-marshall-mcp`; `pm-core` and `pm-workflow` may depend on neither JGit nor `cui-http`). (b) The crawl (`ModuleDiscovery`) runs over the tree at `base_ref`, read from git objects and never checked out, and over the worktree at `HEAD`; enrolled discovery jobs are not run for the map, a module whose edges only such a job provides is drawn without them and marked `edges_partial`: by specification every Maven and Gradle module is always `edges_partial` in the map (their edges come only from the discovery job, `domain-extensions/01-four-axis-architecture.adoc:82`, `05-finalize-review-metrics-descriptor.adoc:320`), and npm and pyproject edges come through an edge port declared here, which `PLAN-AR-06` D1's resolvers feed once both have landed; a descriptor that fails to parse on either side is named with its diagnostic. The git status of the worktree is unchanged by the computation. (c) The tests over fixture directories (a Maven and an npm module graph) served through an EasyMock double of the port's tree-at-a-revision read (no repository fixture; grilling pass 4, E-26): the map of `base_ref` equal to the crawl of the same fixture directory read from disk; no call that writes the worktree made on the port; a descriptor unparsable at `base_ref` named; a Maven module marked `edges_partial` — each fails at `820d9a5c`. The npm edges and the git tree read are tested over EasyMock doubles of the two ports and reported as such.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The delta and the reach (tests first, R10).** (a) Verify first: read the specification (items 2 and 3; `phase-workflows/09-sanity-check.adoc#sanity-step-dependencies`), the sanity `dependencies` step that `PLAN-CL-57` builds (the offline read of the build's third-party coordinates; it runs again, without a question, whenever the map is recomputed, `finalize.settle-commit` included) and `ChangeSize` (`pm-workflow/.../finalize/`, read only). (b) `modules_added[]`, `modules_removed[]`, `edges_added[]` and `edges_removed[]` (`from`, `to`) from the two crawls, the third-party `added[]` and `removed[]` coordinates of the `dependencies` step at the current `HEAD`, and `replaced[]` as a removed and an added coordinate of the same module and scope; the reach as the modules with a path in the realized footprint (read through `PLAN-CL-87` D5's footprint resolver: the live worktree, then the persisted capture, else `unresolved`/`pending`; E-1) and the modules that depend on them directly (counts and names up to `20`), named as not computed, never as empty, for a `partial` or `indeterminate` map; a descriptor that failed to parse on either side makes the map `partial`, never complete. (c) The tests: an added module, a removed edge and a replaced coordinate in a fixture; the reach with its cap of twenty names; `partial` with the diagnostic; `indeterminate` with the reach not computed — each fails at `820d9a5c`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **The rendering and the hard-to-undo decisions (tests first, R10).** (a) Verify first: read the specification (items 4 and 5), `pm-workflow/.../diagram/` (the fixed-width diagram code, if any), the decision structure (`model-work/06-envelopes-questions-deadlines.adoc#decision-structure`) and the decision-record store of `PLAN-CL-32` and `PLAN-CL-33`; the positioned layout for the web app is `PLAN-CL-25`'s and is not built here. (b) A fixed-width text diagram of at most twenty boxes (the modules the delta names and those with a path in the realized footprint, each with its direct neighbours), an added edge drawn `+-->` and a removed edge `--x`, a removed or replaced third-party dependency named under its module, below it the reach and the hard-to-undo decisions; a larger map rendered as the lists alone. The hard-to-undo list holds every decision of the plan whose reversibility is `costly` or `irreversible`, `irreversible` first, each with its title, the option taken, the decider kind (the operator, a quorum or a server rule) and its `pm://` URI; the map never states that a change is safe to undo. (c) The tests: the golden diagram of a fixture delta; the twenty-first box rendering the lists alone; `irreversible` before `costly`; no sentence that a change is safe to undo — each fails at `820d9a5c`. If the decision records are not readable when the plan runs, the hard-to-undo list is built over a fixture store and reported partial.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **The result `change_map` in the finalize facts and the statements (tests first, R10).** (a) Verify first: read the specification (item 7; `phase-workflows/04-finalize-step-bands.adoc`), the finalize facts (`FinalizeFacts` or its equivalent), `PlanFacts`, the codec of the facts, `PLAN-CL-87`'s footprint resolver and re-capture (D5) and what it found of a seam at Phase 6 entry and at `finalize.settle-commit` (at `5e1cef34e` the settle commit is only a name and the engine has no hook at Phase 6 entry); say what the head holds. (b) The result `change_map: {state: complete | partial | indeterminate, modules_added[], modules_removed[], edges_added[], edges_removed[], replaced[], reach, hard_to_undo[], cause}` is recorded in the finalize facts at Phase 6 entry and recomputed after every `finalize.settle-commit`, each time over the realized footprint read through `PLAN-CL-87` D5's footprint resolver after its re-capture; `indeterminate` when the resolved footprint is not `measured`; the map blocks nothing. The triggers follow `PLAN-CL-87` D5's rule (grilling pass 4, E-25): where (a) finds a seam at Phase 6 entry or after the settle commit at the head, the recomputation is wired there; where it finds none, the computation is built as the callable step and the trigger is reported as owed to `plan-marshall-mcp` (the finalize unit text), never as met. (c) The tests: each state with its `cause`; the map recomputed after a settle commit at the found seam, or the callable step recomputing it with the trigger reported owed; a removed dependency reaching the map before the self-review; an unmeasured footprint giving `indeterminate`; no gate or step blocked by any state — each fails at `820d9a5c`. (d) The statements of the four deliverables, written with their code: the developer guides, one ADR per design decision (the crawl's port, the rendering's limits), `doc/Traceability.adoc` rows of `PM-WF-13`, `PM-WF-21` and `PM-EXT-3`, the watch item `PM-WATCH-PHASE-114` and the two `PM-WATCH-DSL` items the package names deleted where a named test covers their guard, and the removal of tasks 1 to 3 and 6 from `doc/plans/change-map.adoc` (tasks 4 and 5 stay for `PLAN-CL-50`).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:**
- Re-read first at the head of `main` (the drafting read `d9f4aa11`, which is `820d9a5c` plus #847; #847 touches only the epic-header files of `core.store`; drop what a merge since then settled and name the commit).
- D1 to D4: each behaviour named in the deliverable is shown by a test that fails at `820d9a5c` with a failing run id.
- **No claim that outruns the evidence:** a Done-when met by form is reported as met by form; a map computed over a stubbed module graph or a fixture decision store is reported as such, with the real graph, the real git read and the real stores listed as owed.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone), `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-core -am` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

- Out of scope: the sections of the pull-request body, the landing record and the completion report, the shortcut facts of the `simplify` review and the self-review facts (`PLAN-CL-50`), the module discovery itself and the enrolled jobs (`plan-architecture`), the sanity check's `dependencies` step (`PLAN-CL-57`), the finalize pipeline, the positioned layout (`PLAN-CL-25`), the resource route and the clients' rendering.
- Owed outside: see Provenance.
- Operator decisions still owed (R07): none.
- Orchestrator (2026-12-11, grilling pass): the V2-14 crawl yields modules only; Maven and Gradle modules stay `edges_partial` by specification; the npm and pyproject edges come from `PLAN-AR-06` D1.
- Orchestrator (2026-12-11, grilling pass 2, narrowed by grilling pass 4, J4): the tree read goes through a `pm-core` port (`PLAN-PV-01` says the consumers own their ports), now `PLAN-CL-87`'s one worktree-read port extended here; the npm and pyproject edges come through an edge port declared here and tested with EasyMock. Neither `PLAN-PV-01` nor `PLAN-AR-06` D1 holds the emit (H1).
- Operator (2026-12-11, grilling pass 4, J4): this plan adds the read of the tree at a revision to `PLAN-CL-87` D5's one `core.spi` worktree-read port and declares no git-read port of its own; the one adapter is owed to `plan-marshall-mcp`.
- Orchestrator (2026-12-11, grilling pass 4, E-1, ~80 %): deliverables 2 and 4 read the realized footprint through `PLAN-CL-87` D5's footprint resolver (live worktree, then persisted capture, else `unresolved`/`pending`), never the references record directly.
- Orchestrator (2026-12-11, grilling pass 4, E-25, ~80 %): deliverable 4's triggers (Phase 6 entry, after each settle commit) follow `PLAN-CL-87` D5's rule: wired at a seam the head holds, else built as the callable step with the trigger reported owed to `plan-marshall-mcp`.
- Orchestrator (2026-12-11, grilling pass 4, E-26, ~70 %): deliverable 1's tests serve fixture directories through an EasyMock double of the port's tree read; no fixture repository and no scratch checkout.
- Orchestrator (2026-12-11, grilling pass 4, E-27, ~75 %): `ChangeSize` is read only here; it leaves the Expected Surface and `PLAN-CL-87`'s overlap line names this plan as a reader.
- Operator (2026-12-11, grilling pass 2, H18): the dependency line names `PLAN-CL-47`, not `PLAN-CL-48`: the change map needs the measured footprint (the Task Diff Records and `change_attribution`), not the own calls.
- Operator (2026-12-11, grilling pass 3, I6): the measured footprint comes from `PLAN-CL-87`'s references record (D4, captured and re-captured by D5); this plan reads it, captures nothing and is ordered after `PLAN-CL-87`.
- Operator (2026-12-11, grilling pass 2, H1): a wait on a sibling epic's plan holds the emit only where this plan's own code calls the operation or compiles against a type that plan builds; here the inputs come through ports tested with EasyMock, so both waits are lifted from the emit.
- ADR rule: the next free number of each ADR directory at outline time (R11); `core-discovery` exists since `PLAN-V2-14` (#849), its next number is read at outline.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin; `pom.xml` is not edited. Shipped `.schema.json` and `.properties` files stay byte-stable. No `catch` of `Exception` or `RuntimeException` in production code.
- Sonar issues are fixed in a pushed commit or dismissed with a stated reason `{issue-key}: {reason}` through `plan-marshall:workflow-integration-sonar:sonar_rest transition`; a dismissal the run cannot transmit is a blocker.

## Claim Labels

Read at `d9f4aa11` (`820d9a5c` plus #847); every file cited is identical at `820d9a5c`.

- OBSERVED: no `ChangeMap`, `change_map` or `edges_partial` symbol exists in `pm-*/src/main`; `ChangeSize` (`pm-workflow/.../finalize/ChangeSize.java`) is the only change-size computation.
- OBSERVED (re-grounded 2026-12-11 at `5e1cef34e`): `pm-core/.../core/discovery/` holds `ModuleDiscovery`, `ModuleDiscoverySnapshot` and the descriptor parsers (`PomDescriptorParser`, `GradleDescriptorParser`, `PackageJsonParser`, `PyprojectParser`) of `PLAN-V2-14` (#849): modules only, no edges; `core/architecture/` holds `EnrichmentOffer` and little else; `GitOperations` offers `readFile` (`:163`) and no tree listing.
- OBSERVED: the specification fixes the seven items of the map (`05-finalize-review-metrics-descriptor.adoc:312-330`) and the `## Change Map` section (`:350-358`); `PM-WATCH-PHASE-114` is in `implementation-watch/phase-workflows.adoc`.
- OBSERVED: `doc/plans/change-map.adoc` lists six tasks; `PLAN-V2-78` has no deliverable for the reach and the hard-to-undo list, which the specification states as items 3 and 4.
- OBSERVED: no `references.json` record or codec and no realized-footprint capture exist in `pm-*/src/main` at `820d9a5c`; `PLAN-CL-87` builds them (D4, D5).
- HYPOTHESIS: the sanity check's `dependencies` step exists (`PLAN-CL-57`) when this plan runs; verify first (Deliverable 2(a)) and, if it does not, the third-party half of the delta takes a port and is listed as waiting.
- HYPOTHESIS: the decision-record store (`PLAN-CL-32`, `PLAN-CL-33`) offers a read by reversibility; verify first (Deliverable 3(a)).

## Expected Surface

- `pm-core/src/main/java/de/planmarshall/core/discovery/ModuleCrawl.java` (new, name at outline)
- `pm-core/src/main/java/de/planmarshall/core/discovery/ModuleDiscovery.java` (read; changed only if the crawl needs a tree-read entry point)
- `pm-core/src/main/java/de/planmarshall/core/spi/WorktreeGitRead.java` (`PLAN-CL-87` D5's one worktree-read port, name as its outline chose it; this plan adds the read of the tree at a revision, J4)
- `pm-core/src/main/java/de/planmarshall/core/discovery/ModuleEdgeSource.java` (new, the npm and pyproject edge port; name at outline)
- `pm-core/src/test/java/de/planmarshall/core/discovery/ModuleCrawlTest.java` (new)
- `pm-workflow/src/main/java/de/planmarshall/workflow/finalize/ChangeMap.java` (new)
- `pm-workflow/src/main/java/de/planmarshall/workflow/finalize/ChangeMapDelta.java` (new, name at outline)
- `pm-workflow/src/main/java/de/planmarshall/workflow/finalize/ChangeMapRenderer.java` (new, name at outline)
- `pm-workflow/src/main/java/de/planmarshall/workflow/finalize/HardToUndo.java` (new, name at outline)
- `pm-workflow/src/test/java/de/planmarshall/workflow/finalize/ChangeMapTest.java` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/finalize/ChangeMapRendererTest.java` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/finalize/HardToUndoTest.java` (new)
- `pm-workflow/doc/developer/workflow-finalize.adoc`
- `pm-workflow/doc/developer/workflow-diagram.adoc`
- `pm-core/doc/developer/core-discovery.adoc`
- `pm-workflow/doc/adr/workflow-finalize/NNN-the-change-map-reads-the-base-from-git-objects.adoc` (new; number at outline, R11)
- `pm-core/doc/adr/core-discovery/NNN-the-tree-read-is-a-port.adoc` (new; number at outline, R11)
- `doc/implementation-watch/phase-workflows.adoc`
- `doc/plans/change-map.adoc`
- `doc/plans/README.adoc` [append]
- `doc/Traceability.adoc` [append]
- `doc/LogMessages.adoc` [append]
- Read only: `doc/specification/phase-workflows/05-finalize-review-metrics-descriptor.adoc`, `doc/specification/domain-extensions/03-module-discovery.adoc`, `doc/specification/phase-workflows/09-sanity-check.adoc`, `doc/specification/model-work/06-envelopes-questions-deadlines.adoc`, `PLAN-CL-87`'s references record and codec (`pm-core` `core.store`, name at its outline) and its footprint resolver (D5), `pm-workflow/src/main/java/de/planmarshall/workflow/finalize/ChangeSize.java` (E-27: read, not changed).

## Dependencies and Sequencing

- Depends on: PLAN-CL-47, PLAN-CL-32, PLAN-CL-33, PLAN-CL-57, PLAN-CL-87
- Waits outside this epic: `PLAN-PV-01` (the git provider's operation behind the tree-at-a-revision read this plan adds to `PLAN-CL-87`'s port, J4) and `PLAN-AR-06` D1 (the npm and pyproject edge resolvers over `PLAN-AR-01`, behind the edge port); neither holds the emit (H1): both inputs come through ports declared here and tested with EasyMock, and the real implementations are wired once both sides have landed. Maven and Gradle modules are always `edges_partial` by specification and wait on nothing. `PLAN-V2-14` (`core.discovery`) landed (#849); re-read at the head of `main`.
- Gate for `PLAN-CL-50`.
- Overlaps: `pm-core/.../core/discovery/` with `PLAN-AR-06`; `PLAN-CL-87`'s worktree-read port with `PLAN-CL-47` (the content-digest read) and `PLAN-CL-83` (the status read), each adding its read (J4); `ChangeSize` is read only here (E-27); `doc/plans/change-map.adoc` with `PLAN-CL-50`, which removes tasks 4 and 5 (the later plan merges `main` first). The gate decides at emit.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-49-change-map.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
