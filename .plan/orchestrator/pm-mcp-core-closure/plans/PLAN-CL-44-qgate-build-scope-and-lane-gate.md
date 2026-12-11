# PLAN-CL-44: The Q-Gate bypass, the realized footprint's scope, the build scope, the light gate and the tie rule

epic: pm-mcp-core-closure
workstream: WS-07-planning-phases-lanes-replanning
lane: runbook
package: phase-sub-workflows (Tasks 7 and 8), initial-lane-router (Tasks 5 and 6)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R13, R15, R19, R20. (R10: every claim is proved by a test that fails first; R13: format versions stay 1; R15: `pm-workflow` code.)

Plan parameters:

- R06 developer documentation: `pm-workflow/doc/developer/workflow-plan.adoc`, `workflow-engine.adoc`, `workflow-envelope.adoc` and `workflow-verify.adoc`, `pm-core/doc/developer/core-domain.adoc`; ADR directories `pm-workflow/doc/adr/workflow-plan/`, `workflow-engine/` and `pm-core/doc/adr/core-domain/` (next free number of each at outline time, R11).
- R12 log message holder: `WorkflowLogMessages` or `CoreLogMessages`, next free identifier of its level, and `doc/LogMessages.adoc` [append].
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `javadoc`, `junit-core` and `cui-testing` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read.

## Objective

Four decisions of the planning and execute phases are specified as pure functions over recorded values and built nowhere: whether the Q-Gate of the outline is bypassed, which modules the realized change makes the verification sweep and each deliverable's build cover (with the whole-tree widening), whether a light outline stays light or ratchets to deep, and how an ambiguous domain detection is narrowed. This plan builds them in `pm-workflow`. The realized footprint is read from `PLAN-CL-87`'s references record, and the envelope packing hooks into `PLAN-CL-87`'s logic of `plan.describe-tasks`. The build map, the module graph and the domain detector they read belong to the architecture epic's plans (`PLAN-AR-02`, `PLAN-AR-01`, `PLAN-AR-08`, `PLAN-AR-07`) and enter as values or through ports this plan declares, tested with EasyMock; the operator's `envelope_budget_tokens` enters as a value the caller resolves.

## Provenance

- `phase-sub-workflows` Task 7 (the Q-Gate and execute parts the phases own): deliverables 1 to 3. Its findings-write-seam calls need `PLAN-CL-51`. The opt-in mutation step of the same task (§ Mutation Step, Milestone 10) is `PLAN-CL-52`'s, not this plan's (Orchestrator (2026-12-11, grilling pass)).
- Task 8 (the second `derive-verification` call on a `target_files` submission): deliverable 3.
- The wiring of `EnvelopePacker` into the `plan.describe-tasks` submission (`doc/Traceability.adoc` `PM-WF-14`, `:661-664`, "Not implemented yet: the wiring into `plan.describe-tasks` and the supply of the threshold there ... the reading of `envelope_budget_tokens` from `local-config.json`"): deliverable 3 (Orchestrator (2026-12-11, grilling pass)), hooked into the pure logic of `plan.describe-tasks` that `PLAN-CL-87` D3 builds (grilling pass 3, E-1), with `envelope_budget_tokens` taken as a value the caller resolves; its reading from `local-config.json` is the caller's, through `PLAN-CL-86`'s resolver once landed (grilling pass 2).
- `initial-lane-router` Task 5 (the light gate `outline.light-gate`): deliverable 4. Task 6 (the tie rule of `init.classify`): deliverable 5.
- Owed outside: the build map and `derive-verification` (`PLAN-AR-02`), the module graph and the file neighbours resource (`PLAN-AR-01`, `PLAN-AR-08`), `domain-detect` (`PLAN-AR-07`), the unit text of the Q-Gate, the light gate and `init.classify`: `plan-marshall-mcp`.

## Deliverables

Five deliverables, one pull request, one commit per concern, in this order. Each re-reads its points at the head of `main` first and says in the progress note what it found. A deliverable not built is said so in the landing message.

1. **The Q-Gate bypass predicate and the Q-Gate's findings through the write seam (tests first, R10).** (a) Verify first: read the specification (`phase-workflows/03-q-gate-and-execute.adoc`, the Surgical Bypass Predicate row and the Q-Gate validation loop), `Finding` and the findings write seam that `PLAN-CL-51` builds, and `PlanInvariants` (`INV-PLAN-1`). (b) The Phase 3 Q-Gate is bypassed if and only if all three hold on the accepted outline: one deliverable, at most three affected files, and the plan's derived `change_type` (`PLAN-CL-40`) in `{bug_fix, tech_debt, verification}`; the bypass is logged `(phase-3-outline:qgate-bypass)` to the audit log; the Q-Gate's findings are filed through the seam of `PLAN-CL-51`. (c) The tests: the bypass at its three conditions and refused one condition short, each of the three; the matched control of a bypass-eligible outline with four files; a Q-Gate finding written through the seam with its phase — each fails at `820d9a5c` (no predicate exists).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The realized composition entering `execute.verify-sweep` and the whole-tree widening (tests first, R10).** (a) Verify first: read the specification's Whole-Tree Verification Gates and Footprint-Driven Scope (`#footprint-driven-scope`), `CompositionEvent.REALIZED`, `CompositionRequest`, `PlanFacts`, `PlanInstanceComposer`, `references.schema.json` (`realized_files`, `realized_state`), `PLAN-CL-87`'s references record and codec (`pm-core` `core.store`: its declared, realized and unplanned members) and `ChangeSize`; the event `realized` exists in the composer, and the gap is named in the note. (b) The measured (realized) footprint is read through `PLAN-CL-87` D5's footprint resolver (the live worktree first, then the persisted capture of the references record, else `unresolved` with cause `pending`; grilling pass 4, E-1), never from the record directly; this plan neither captures nor writes it. The transaction that enters `execute.verify-sweep` composes the version of the event `realized` over that realized footprint, and composes it again when a loop-back adds tasks; the scope function over the realized footprint and the build map returns the modules to build and verify, whole-tree when the realized footprint holds a deleted or renamed path that a module claims (a declared `delete` widens nothing), and `no_module` for a path the build map routes as build-neutral, which neither blocks nor widens; the decision lists such paths. (c) The tests: the `realized` composition entering the sweep over a realized footprint read through an EasyMock double of `PLAN-CL-87`'s footprint resolver, and recomposed after a loop-back adds tasks; whole-tree widening on a realized deleted or renamed path and none on a declared `delete`; a build-neutral path listed as `no_module`; an indeterminate footprint widening nothing silently — each fails at `820d9a5c` or is reported as held by the composer.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **The per-deliverable build scope, the second `derive-verification` call and the envelope packing on `plan.describe-tasks` (tests first, R10).** (a) Verify first: read the specification's Per-Deliverable Module Build (`03-q-gate-and-execute.adoc`, `#chain-tail` section), `core.domain` (`BuildMapRoute`, `BuildRoutingAxis`, `BuildClass`), the build-map contract of `domain-extensions/03-module-discovery.adoc#build-map` and the `derive-verification` section, and say in the note what of the build map exists at `820d9a5c` (Axis B routing exists, no map reader and no `derive-verification` do) and what `PLAN-AR-02` delivers; this deliverable takes the routes as a value (over the existing `core.domain` types `BuildMapRoute` and `BuildClass`) and calls `derive-verification` through a port it declares (`VerificationDerivation`, name at outline; EasyMock in the tests; the caller wires `PLAN-AR-02`'s), so it compiles against no type `PLAN-AR-02` builds. (b) A deliverable's build scope is derived from the `changed_paths` of its change entries in the change ledger (its chain-tail commit and its remediation commits) over the build map: a deliverable whose entries changed no path, or a read-only deliverable ending `clean`, builds nothing and the state ends `succeeded` with the empty scope recorded; the declared `deliverables[].module` plays no part. When `plan.describe-tasks` or `revise:TASK-NNN` (`plan.revise-tasks`) submits `target_files`, the derivation runs again, through that port, over the task's declared paths plus those `target_files`, so a task revised after planning re-derives its verification scope; the call hooks into `PLAN-CL-87` D3's pure logic of those two submissions. The same `plan.describe-tasks` submission packs the tasks into envelopes: `EnvelopePacker` is wired into `PLAN-CL-87` D3's pure logic of `plan.describe-tasks` (this plan builds no `plan.describe-tasks` logic of its own), with the per-envelope budget supplied in the precedence of `model-work/06-envelopes-questions-deadlines.adoc:42` (the operator's `envelope_budget_tokens`, else the role's `context_budget_tokens`, else the harness fallback, else the compiled `400K`); `envelope_budget_tokens` is a value the caller resolves and hands in (through `PLAN-CL-86`'s effective-configuration resolver once that has landed), absent when the operator set none, and `pm-workflow` reads no `local-config.json` and the long-context threshold of the role's model supplied beside it (`LongContextThresholds`); verify first what `EnvelopeBudget` already takes and report it as held. (c) The tests: a deliverable's scope derived from its change entries; a deliverable touching no mapped path building nothing; the declared module ignored; the second derivation on a `target_files` submission; the envelopes packed on `plan.describe-tasks` with a handed-in `envelope_budget_tokens` taking precedence and its absence falling to the next source; the threshold supplied there — each fails at `820d9a5c`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **The light gate `outline.light-gate` (tests first, R10).** (a) Verify first: read the specification (`phase-workflows/02-planning-lanes-phases-3-4.adoc#light-gate`, `state-catalogue/02-plan-phases-1-3.adoc#state-outline.light-gate`), `LaneEntryIds`, `InitInvariants` (the light-to-deep ratchet) and the module graph's neighbours contract (`domain-extensions/03-module-discovery.adoc`); the neighbours are read language-neutrally from the module graph, with no import scanner, through a port this plan declares (`FileNeighbourSource`, name at outline; EasyMock in the tests; the caller wires `PLAN-AR-08`'s `files/{+path}/neighbours` over `PLAN-AR-01`'s graph), so it compiles against no type of those plans. (b) The pure budget check `lane.budget-check` over the affected files `A` of the accepted light outline: the neighbourhood is `A` plus the one-hop neighbours, the plan escalates to `deep` when `|A| + |neighbours| > 25` (`cap`) or `|A| > 8` (`band`), with `escalation_trigger` `budget_cap` or `budget_band` and both counts; when the neighbours of any file cannot be resolved (inventory absent, file not attributed, a resource answering `indeterminate`) the plan goes `deep` with `neighbours_indeterminate`; the result carries `A`, the neighbours, both counts and the outcome in the form the `lane_budget` audit record and the `lane.budget` decision record take (the appends go through `PLAN-CL-32`'s writer and the audit sink). (c) The tests: the gate at its cap and at its band (each side of each threshold), a language-neutral neighbour, `neighbours_indeterminate`, the ratchet to `deep` on a failed gate, and the matched control of a passing light outline — each fails at `820d9a5c`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
5. **The tie rule of `init.classify` and the statements (tests first, R10).** (a) Verify first: read the specification (`phase-workflows/01-planning-phases-1-2.adoc#_deterministic_init_classifiers_workflow_settings`, `model-work/11-decision-records.adoc#decision-points`) and what `PLAN-AR-07` delivers of `domain-detect`; the tie rule and its one narrowing are built there, and `init.classify` calls them through a port this plan declares (`DomainDetectionPort`, name at outline; EasyMock in the tests; the caller wires `PLAN-AR-07`'s detector), so it compiles against no type of `PLAN-AR-07`. (b) The caller side only (the tie rule and the narrowing itself are `PLAN-AR-07`'s): `init.classify` calls the detection through the port and asks no operator question on a tie, taking the port's union of the tied top candidates as the plan's `metadata.domains`; the narrowing pass of Phase 3 (`02-planning-lanes-phases-3-4.adoc` § Single Domain Narrowing Pass) is called once, guarded by a persisted marker: the plan's `outline.domain-narrowing` decision-log record, whose presence refuses a second narrowing (read as a value or through the decision-log port, no edge to `PLAN-CL-32`). (c) The tests over an EasyMock double of the port: a tie asking no question and writing the handed-back union; the narrowing called once; a second narrowing refused while the `outline.domain-narrowing` record exists, with the matched control of a plan without it — each fails at `820d9a5c`. (d) The statements of the five deliverables, written with their code: the developer guides, one ADR per design decision, `doc/Traceability.adoc` rows of `PM-WF-10`, `PM-WF-11` and `PM-WF-16`, and of `PM-WF-14` for the `plan.describe-tasks` wiring and the supply of the threshold and of `envelope_budget_tokens` as a value (removed from its "Not implemented yet" text; its reading from `local-config.json` is named as the caller's, through `PLAN-CL-86`'s resolver), the watch items anchored to the sections the tasks name deleted where a named test covers their guard, and the removal of Task 8 and of Task 7's parts this plan builds from `doc/plans/phase-sub-workflows.adoc` (Task 7's opt-in mutation step stays in the file for `PLAN-CL-52`, which removes it) and Tasks 5 and 6 from `doc/plans/initial-lane-router.adoc`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:**
- Re-read first at the head of `main` (the drafting read `d9f4aa11`, which is `820d9a5c` plus #847; #847 touches only the epic-header files of `core.store`; drop what a merge since then settled and name the commit).
- D1 to D5: each behaviour named in the deliverable is shown by a test that fails at `820d9a5c` with a failing run id; what the composer already holds (the event `realized`) is reported as held, not as new.
- **No claim that outruns the evidence:** a Done-when met by form is reported as met by form; the build map, the module graph and `domain-detect` are read through values, and a deliverable built against a stub is reported as such with what only the real reader proves listed as owed.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone), `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-core -am` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

- Out of scope: the Q-Gate's own task and unit text, the opt-in mutation step (`PLAN-CL-52`), the build jobs that run the scoped verbs, the chain-tail commit, the findings write seam itself (`PLAN-CL-51`), the build map and `derive-verification` (`PLAN-AR-02`), the neighbours resource (`PLAN-AR-08`), `domain-detect` (`PLAN-AR-07`).
- Owed outside: see Provenance. The audit and decision-log appends of the gate: through the writer of `PLAN-CL-32`.
- Operator decisions still owed (R07): none.
- Orchestrator (2026-12-11, grilling pass 3, E-1, ~85 %): deliverable 3 wires `EnvelopePacker` (and the second `derive-verification` call) into `PLAN-CL-87` D3's pure logic of `plan.describe-tasks` (and `plan.revise-tasks`); this plan builds no logic of those submissions.
- Operator (2026-12-11, grilling pass 3, I6): deliverable 2's measured footprint is read from `PLAN-CL-87`'s references record (D4) as captured by `PLAN-CL-87` D5; this plan is ordered after `PLAN-CL-87`.
- Orchestrator (2026-12-11, grilling pass 2): deliverable 3 takes `envelope_budget_tokens` as a value the caller resolves (through `PLAN-CL-86`'s resolver once landed); `pm-workflow` does not read `local-config.json`.
- Operator (2026-12-11, grilling pass 2, H1): the build map, `derive-verification`, the file neighbours over the module graph and `domain-detect` enter as values or through ports this plan declares and tests with EasyMock; this plan compiles against no type that `PLAN-AR-01`, `PLAN-AR-02`, `PLAN-AR-07` or `PLAN-AR-08` builds, so none of them holds the emit. The wiring of the ports to those plans' code is the caller's (`plan-marshall-mcp`).
- Orchestrator (2026-12-11, grilling pass 4, E-1, ~80 %): deliverable 2 reads the realized footprint through `PLAN-CL-87` D5's footprint resolver (live worktree, then persisted capture, else `unresolved`/`pending`), never the references record directly.
- Orchestrator (2026-12-11, grilling pass 4, E-8, ~80 %): the stale overlap clause naming `PLAN-CL-47` as a reader of the build-scope helper is dropped; `PLAN-CL-47`'s boundary check reads `ProtectedPaths`, not the build scope.
- Orchestrator (2026-12-11, grilling pass 4, E-9, ~70 %): deliverable 5 builds the caller side only: no question on a tie, and the once-only guard of the Phase 3 narrowing keyed on the persisted `outline.domain-narrowing` decision-log record; the tie rule and the narrowing itself are `PLAN-AR-07`'s (its Provenance names this deliverable as the caller).
- ADR rule: the next free number of each ADR directory at outline time (R11); never assume a number.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin; `pom.xml` is not edited. Shipped `.schema.json` and `.properties` files stay byte-stable. No `catch` of `Exception` or `RuntimeException` in production code.
- Sonar issues are fixed in a pushed commit or dismissed with a stated reason `{issue-key}: {reason}` through `plan-marshall:workflow-integration-sonar:sonar_rest transition`; a dismissal the run cannot transmit is a blocker.

## Claim Labels

Read at `d9f4aa11` (`820d9a5c` plus #847); every file cited is identical at `820d9a5c`.

- OBSERVED: no bypass predicate exists: no `qgate-bypass` or `deliverable_count` in `pm-*/src/main`; `INV-PLAN-1` (`PlanInvariants`) checks the plan-phase dominance only.
- OBSERVED: `CompositionEvent.REALIZED` exists (`CompositionEvent.java:47`) and `CompositionRequest` carries the realized-footprint digest (`CompositionRequest.java:35-37`); nothing computes a scope from a realized footprint (`git grep` of `no_module` and `widen` in `pm-*/src/main` is empty); `references.schema.json` carries `realized_files` and `realized_state` (`:10-11`).
- OBSERVED: `pm-core/.../core/domain/` holds the build-system routing (`BuildRoutingAxis`, `BuildMapRoute`, `BuildClass`, `BuildMapRole`); no build-map reader, no `derive-verification` and no `neighbours` exist in `pm-*/src/main`. Since PLAN-V2-14 landed (#849), `pm-core/.../core/discovery/` holds `ModuleDiscovery` and the descriptor parsers (modules only, no edges); re-read at the head of `main`.
- OBSERVED: `EnvelopePacker` and `EnvelopeBudget` exist (`pm-workflow/.../workflow/envelope/`); `doc/Traceability.adoc:661-664` (`PM-WF-14`) states the wiring into `plan.describe-tasks`, the threshold supply there and the reading of `envelope_budget_tokens` from `local-config.json` as not implemented.
- OBSERVED: no `lane.budget-check`, `lane_budget`, `neighbours_indeterminate` or `domain-detect` symbol exists in `pm-*/src/main`.
- OBSERVED: the specification fixes the cap `25`, the band `8`, the bypass's three conditions and the footprint-driven scope (`02-planning-lanes-phases-3-4.adoc:32-41`, `03-q-gate-and-execute.adoc:94,243-245`).
- OBSERVED: no references-record codec and no `plan.describe-tasks` logic exists in `pm-*/src/main` at `820d9a5c`; `PLAN-CL-87` builds both (D3, D4) and captures the realized footprint (D5).
- HYPOTHESIS: the existing `core.domain` types (`BuildMapRoute`, `BuildClass`) carry what the scope function needs of a route (path to module and class), so the routes enter as a value without a type of `PLAN-AR-02`; verify first (Deliverable 3(a)).
- OBSERVED: `PLAN-AR-02`, `PLAN-AR-07` and `PLAN-AR-08` put their new types in `pm-core` (`core.discovery`, `core.domain`; their Expected Surface); this plan reaches them only through its own ports.

## Expected Surface

- `pm-workflow/src/main/java/de/planmarshall/workflow/classification/QgateBypass.java` (new, name at outline)
- `pm-workflow/src/main/java/de/planmarshall/workflow/classification/LightGate.java` (new, name at outline)
- `pm-workflow/src/main/java/de/planmarshall/workflow/classification/DomainTieRule.java` (new, name at outline)
- `pm-workflow/src/main/java/de/planmarshall/workflow/plan/VerificationScope.java` (new, name at outline)
- `pm-workflow/src/main/java/de/planmarshall/workflow/plan/DeliverableBuildScope.java` (new, name at outline)
- Read only: `pm-core/src/main/java/de/planmarshall/core/spi/VerificationDerivation.java` (the port of `derive-verification`, declared by `PLAN-CL-87`; reused here, grilling pass 3)
- `pm-workflow/src/main/java/de/planmarshall/workflow/classification/FileNeighbourSource.java` (new, HYPOTHESIS: the port of the file neighbours, name at outline)
- `pm-workflow/src/main/java/de/planmarshall/workflow/classification/DomainDetectionPort.java` (new, HYPOTHESIS: the port of `domain-detect`, name at outline)
- `pm-workflow/src/main/java/de/planmarshall/workflow/plan/PlanInstanceComposer.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/plan/PlanFacts.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/envelope/EnvelopePacker.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/envelope/EnvelopeBudget.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/envelope/EnvelopePackerTest.java`
- `pm-workflow/doc/developer/workflow-envelope.adoc`
- `pm-workflow/src/main/java/de/planmarshall/workflow/verify/PlanInvariants.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/verify/InitInvariants.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/classification/QgateBypassTest.java` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/classification/LightGateTest.java` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/classification/DomainTieRuleTest.java` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/plan/VerificationScopeTest.java` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/plan/DeliverableBuildScopeTest.java` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/plan/PlanInstanceComposerTest.java`
- `pm-core/src/main/java/de/planmarshall/core/domain/BuildRoutingAxis.java`
- `pm-core/src/test/java/de/planmarshall/core/domain/DeclarativeBuildSystemAxisBTest.java`
- `pm-workflow/doc/developer/workflow-plan.adoc`
- `pm-workflow/doc/developer/workflow-engine.adoc`
- `pm-workflow/doc/developer/workflow-verify.adoc`
- `pm-core/doc/developer/core-domain.adoc`
- `pm-workflow/doc/adr/workflow-plan/NNN-the-scope-of-a-verification-follows-the-realized-footprint.adoc` (new; number at outline, R11)
- `pm-workflow/doc/adr/workflow-plan/NNN-the-light-gate-reads-neighbours-from-the-module-graph.adoc` (new; number at outline, R11)
- `doc/implementation-watch/phase-workflows.adoc`
- `doc/plans/phase-sub-workflows.adoc`
- `doc/plans/initial-lane-router.adoc`
- `doc/plans/README.adoc` [append]
- `doc/Traceability.adoc` [append]
- `doc/LogMessages.adoc` [append]
- Read only: `doc/specification/phase-workflows/02-planning-lanes-phases-3-4.adoc`, `doc/specification/phase-workflows/03-q-gate-and-execute.adoc`, `doc/specification/domain-extensions/03-module-discovery.adoc`, `pm-core/src/main/resources/de/planmarshall/core/store/references.schema.json`, `PLAN-CL-87`'s references record and codec (`pm-core` `core.store`), its footprint resolver (D5, E-1) and its `plan.describe-tasks`/`plan.revise-tasks` logic (`pm-workflow`, names at its outline), into which deliverable 3 hooks.

## Dependencies and Sequencing

- Depends on: PLAN-CL-40, PLAN-CL-42, PLAN-CL-51, PLAN-CL-87
- Waits outside this epic: none that holds the emit (H1). `PLAN-AR-02` (build map, `derive-verification`; Deliverables 2 and 3), `PLAN-AR-01` and `PLAN-AR-08` (module graph, file neighbours; Deliverable 4) and `PLAN-AR-07` (`domain-detect`; Deliverable 5) are reached as values or through this plan's ports tested with EasyMock; their real behaviour behind the ports is shown only after the caller wires them. `PLAN-V2-14` (`core.discovery`) landed (#849); re-read at the head of `main`.
- `PLAN-CL-86` resolves `envelope_budget_tokens` for the caller once landed; no edge, the value is handed in.
- `PLAN-CL-87` builds the references record (the realized footprint deliverable 2 reads) and the pure logic of `plan.describe-tasks` and `plan.revise-tasks` that deliverable 3 hooks into; this plan is ordered after it (the line above).
- Run order inside the plan: 1, 2, 3 are independent of the architecture plans if the map's contract is stable; 4 and 5 are the ones that may be reported not built.
- Overlaps: `OutlineValidator` and `PlanInstanceComposer` with `PLAN-CL-40`; `Finding.java` is `PLAN-CL-51`'s, read only here; `doc/plans/phase-sub-workflows.adoc` with `PLAN-CL-40` and `doc/plans/initial-lane-router.adoc` with `PLAN-CL-42`; the build-scope helper is also read by `PLAN-AR-02`. The gate decides at emit.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-44-qgate-build-scope-and-lane-gate.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
