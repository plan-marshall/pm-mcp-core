# pm-mcp-core architecture, domains and build chain

epic: pm-mcp-core-architecture

> Hand-written narrative only. START HERE and the Ordered Queue are generated into `queue-view.md`; nothing generated is pasted here. The ledger files are the machine authority.

## Vision

This epic closes two packages: `domain-extensions-and-architecture` and `build-parsers-and-gate-honesty`. That covers:
- The axis contracts and merges, the resolvers and the architecture queries.
- The build map and derive-verification.
- The documentation-domain verbs and domain-detect.
- The pure gate facts, the adaptive timeout, freshness, failure evidence and uncovered changes, the examined population with the untracked side state, and the baseline separation.

Its code lives in `core.architecture`, `core.discovery`, `core.domain` and `core.build` of pm-core, and in the settlement steps of `runtime.job`. It runs in parallel with the closure epic `pm-mcp-core-closure` and the providers epic `pm-mcp-core-providers`. The analysis and the old → new register are in `../pm-mcp-core-closure/restructure/`. The epic is done when both packages are `done`, or `blocked` on a named outside dependency.

## Queue annotations

- **Lane and land:** every emit uses the runbook lane (`/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-architecture/plans/PLAN-AR-NN-<slug>.md`). The ledger is landed before an emit. `parallelization_scope` is 2.
- **Waits outside (R23):**
  - PLAN-V2-14 (module discovery) has landed (#849); its residue, AR-12, has landed too (#876, 2026-12-12).
  - PV-01 (git status, merge-base and tree listing), PV-09 (`git.diff`) and PV-04 (`ci.checks`) supply the real answers behind the seams of AR-05, AR-08, AR-09, AR-10 and AR-11. No landing waits on them; each plan tests its seam with values and names the gap.
- **Shipped:** AR-01 (#861), AR-04 (#863), AR-12 (#876) and AR-05 (#883); their rows and specs are in the archive. **Startable now:** AR-14 (no dependency; its overlap with AR-05 is gone), AR-13 (AR-12 landed), AR-03 and AR-07 and AR-02 (they overlap each other: one at a time).
- **Edges added by the grilling of 2026-12-11:** AR-06 and AR-08 depend on AR-12; AR-11 depends on AR-05 and closes `build-parsers-and-gate-honesty`. Pass 6: AR-13 is staged on AR-12, and AR-06 depends on it; AR-08 depends also on AR-03, AR-07 and AR-13 and closes `domain-extensions-and-architecture`; the edges AR-07 → AR-01 and AR-10 → AR-02 are dropped.
- **Gates the closure epic's planning and finalize plans:** AR-02, AR-07 and AR-11 (CL-44, CL-56, CL-57).

## Decisions

- 2026-12-10 — **Epic created** as the architecture part of the split of `pm-mcp-core-m2-m4-v2` (operator: "Main + providers + architecture"; scope 2, profile `default`).
  - It carries PLAN-V2-30, 35, 61, 79, 80, 37, 51, 55 and 290: 39 old deliverables, with 290's two minors folded into the baseline plan.
  - It adds new work: domain-detect (domain-extensions-and-architecture T7) and build-parsers T2, T4 and T5.
  - The standing rules are s1.

- 2026-12-11 — **Grilling of all twelve plans** (operator: "auto-decide if you are at least 70% confident"; the five questions under 70 % answered "all as proposed"):
  - Q1: the merges call unsealed `ResolverCall`/`AttributorCall`; AR-06 seals `EdgeDerivationAxis`, AR-01 seals `PathOwnershipAxis`.
  - Q2: AR-12 widens `DiscoveredModuleFacts` with coordinates, parent and component references; AR-06 reads them through `WorkspaceDiscoveryContext`.
  - Q3: the module set is the reactor plus independent roots (no ancestor descriptor of the same build system).
  - Q4: `input_digest` stays the descriptor-tree hash; the fact carries a per-module descriptor hash for AR-08's drift report.
  - Q5: the owning module is one longest-prefix lookup over module roots and claims, a module root winning a tie.
  - 24 further points decided over 70 % (stale claims, ADR numbers to `NNN`, Failsafe through the route's `build_class`, one precedence rule, validator port, feed-facts seam, re-parse in AR-11, refusal of build-only members, closers of both packages); each written into its spec's Standing Constraints or Claim Labels.

- 2026-12-11 — **Grilling pass 6 of all twelve plans** (operator: "auto-decide if you are at least 70% confident; do not commit"). Re-read against `47da1a99`; it works the Open Defects of pass 5. Decided over 70 %, written into the specs:
  - AR-08 is the named closer of `domain-extensions-and-architecture` (edges to AR-03 and AR-07, `doc/plans/README.adoc` in its surface); its package task is 5, not 6.
  - AR-11's close of `build-parsers-and-gate-honesty` gets `doc/plans/README.adoc` into its surface; the "or describe" branches of deliverable 1 are removed (fail-closed for (a) and (b)).
  - Q5 is carried into AR-08: the owning-module lookup is AR-02's public `OwningModule`, which `which-module`, the file neighbours and the caller of AR-10 use.
  - AR-06 widens `WorkspaceDiscoveryContext` with the per-module `job_facts` and the `edge_resolver` outputs (the context is a resolver's only input); AR-01 builds it minimal.
  - AR-12 names Gradle's `include` list among the reactors and the coordinates per build system.
  - AR-07: the narrative leg is the caller's input (no refine question); the edge to AR-01 is dropped (file-disjoint, like AR-03).
  - AR-10: the footprint-to-module mapping is an input value, so the edge to AR-02 is dropped.
  - AR-05: the stale R07 sentence is removed; an unanswered residue seam stores the run `poisoned`, an unanswered cold-start seam means no event; a review-bot wait gets no expected duration.
  - AR-09: `uncovered_changes` is a required member; the evidence split follows PLAN-CL-41 D2; the validator port `ExcerptValidator` is in the surface and is wired by the assembly with a lambda over `IngestionValidator`; the schema file name is corrected.
  - AR-02: the Failsafe routing is stated once; `DeclarativeBuildSystemAxisB` is surface only.
  - Charters WS-01, WS-02 and WS-03 are brought up to date.
  - Operator, answer A: package task 3 (the discovery jobs of Maven and Gradle) is the new PLAN-AR-13 (WS-01, three deliverables: templates and cache key, the parse into `DiscoveryJobOutput`, the `job_facts` write with the outcome of a job that could not run). It depends on AR-12; AR-06 and AR-08 depend on it, and AR-06 reads the parsed value instead of the text.
- **Operator, 2026-12-13, standing rule for leftovers (R22 point 3, revision s3 of `standing-rules.md`):** a leftover (a major, a false claim or a test that cannot fail without an owner) goes to an existing STAGED plan on a similar location, which may then hold eight deliverables; if none fits, to ONE specialised leftover plan that keeps filling; never one plan per finding. Reason: the review bot's limit is the number of plans per hour. Applied at every analyze and every gather of open issues, with `corpus append-deliverable` and a fresh `corpus cross-check`; only a staged plan is extended. First applied 2026-12-13: AR-12 L3-1 to PLAN-AR-02 deliverable 5, AR-05 L3-1 and L2-1 to PLAN-AR-11 deliverable 5. PLAN-CL-04 (closure, staged) also rewrites `JobSettlement.java`: sequence it with PLAN-AR-11 when either is emitted.

## Open Defects

- **Settlement bullets in Claim Labels** (pass 5): the `- Settled (...)` bullets of AR-02, AR-03, AR-06, AR-07 and AR-08 carry no verdict; the template wants a nested verdict stamped through `corpus set-verdict`. AR-07 says "~70 %" where this file says "over 70 %". Left for the orchestrator's corpus tooling.
- **Incomplete landing, PLAN-AR-01** (`rb-ar-01-axis-contracts-and-merges-001.md`): `landing-check` reports `complete: false`, missing key `total_tokens`. The harness (`opencode`) reports no token total and the lane wrote `unknown` rather than a guess; the landing was reconciled as far as it goes. A later landing from the same harness will carry the same gap; decide whether `unknown` token totals should count as complete for harnesses that measure none.
- **Merge hardening gaps in the PLAN-AR-01 code** (layer 3, six minors, `landings/PLAN-AR-01.md`): unchecked producer failures and null returns abort a merge (`DerivationMerge.java:189`, `PathAttributionMerge.java:299`); `invoke` does not check the result id against the call id; status and non-run reason coherence is unenforced; the sanitiser leaves Unicode line terminators and control characters; drop notes echo raw producer text; `attributePath` has no `..` policy. Reported to the operator; no fix plan staged. Open until the operator folds them into PLAN-AR-06 or stages a fix plan.
- **Incomplete landing, PLAN-AR-04** (`rb-ar-04-gate-coverage-facts-001.md`): `landing-check` reports `complete: false`, missing keys `total_tokens` and `plugin_version` (both `unknown`; the sibling AR-01 landing corrected its own `plugin_version` to `0.1.2266` in revision 2). Reconciled as far as it goes; folds with the AR-01 token-total defect above.
- **Incomplete landings, PLAN-AR-12 and PLAN-AR-05** (`rb-ar-12-module-discovery-hardening-and-fact-001.md`, `rb-ar-05-adaptive-timeout-001.md`): `landing-check` reports `complete: false` for both, missing `total_tokens` and `plugin_version` (both `unknown`), the same gap as the AR-01 and AR-04 entries above — now four landings from the `opencode` harness. Reconciled as far as they go. The open decision stays one decision: whether `unknown` token totals and plugin version should count as complete for a harness that measures neither.
- **PLAN-AR-12 major defect, placed under R22 s3 (2026-12-13)** (`landings/PLAN-AR-12.md`; re-read at the line):
  - L3-1 `ModuleDiscovery.java:316-318` (`mavenMembers`): a `pom.xml` with `<modules><module>/</module></modules>` (or `/..`) resolves to the filesystem root, `getFileName()` is `null`, and a `NullPointerException` leaves `discover()` — only `DescriptorParseException` is caught — so one hostile descriptor aborts the whole crawl instead of becoming a diagnostic. **Placed in PLAN-AR-02 deliverable 5** (staged, same package `core.discovery` and the same module-discovery specification; it grew from four to five). PLAN-AR-13 is the closer fit by file but is started (its lane worktree exists), so it cannot take it. Close when PLAN-AR-02 lands and its landing confirms the refusal test.
- **PLAN-AR-05 major findings, placed under R22 s3 (2026-12-13)** (`landings/PLAN-AR-05.md`; re-read at the line unless marked):
  - **Placed in PLAN-AR-11 deliverable 5** (staged, `runtime.job` settlement and `core.store`; it grew from four to five; the rule for a failed step before `SLOT_RELEASE` is the operator's design decision, asked at its outline). Close when PLAN-AR-11 lands and its landing confirms.
  - L3-1 (latent) `SettlementStep.java:62-72` with `JobSettlement.java:203-204`: `TIMING_OBSERVATION` sits before `SLOT_RELEASE` and the settlement breaks on the first `Failed`, so a corrupt `build-timings.json` or a throwing probe leaves the slot lease held until the next runtime start. Latent while the runner settles with no slot.
  - L2-1 `BuildTimingsStore.java:127-136`: a new public `clearEscalation` in a file the spec declares read-only, with no entry in the Store Schemas specification.
  - L2-4 `JGitOperations.java:452-652`: +193 lines in `pm-provider-git`, a tree the spec declares not-surface and the providers epic owns. **Withdrawn as a leftover 2026-12-13:** the merged PR body names it as an operator-directed gate fix (a listed path that is a symbolic link replacing a tracked directory is staged through the index, `bf49a5c8`), and the merge carries a path test for it (`JGitOperationsPathTest` +28); it is an undeclared surface of a landed plan, recorded in the landing, not a defect. Nothing is placed and nothing is sent to the providers epic.
  - The PR body also leaves two deliverables of the settlement documentation as "a follow-up for the orchestrator" (the `SettlementStep` and `JobSettlement` Javadoc lines); PLAN-AR-11 deliverable 5 carries the `SettlementStep` statement.
- **PLAN-AR-04 major defects, reported to the operator, nothing staged** (`landings/PLAN-AR-04.md`; re-read at the line unless marked):
  - L3-1 `BaselineVerdictEngine.java:109-118`: baseline membership is set containment on the fingerprint with no multiplicity, line or severity, so a plan-introduced repeat of a base failure is accepted as baseline (fail-open).
  - L3-2 `BaselineVerdictEngine.java:97-102`: the fail-closed branch still returns `baselineDebt(coverageFailures)`, so a shortfall the plan caused is reported as debt with no base evidence.
  - L3-3 `FailureFingerprint.java:58`: `of(Diagnostic)` fixes class `build` and kind = the category name, so it never equals an envelope fingerprint built with the envelope's closed kind; the ADR's "same value" does not hold.
  - L3-4 `JestOutputParser.java:141-144`, `PyprojectOutputParser.java:213-216`, `SkippedTest.java:45-47`: a leading-slash path gives module `""` and `SkippedTest.recorded` throws, losing the whole parse.
  - L1-1 / L2-1: the spec asked for a fingerprint "the same value as the envelope's" and `skipped_tests` "per module of the realized footprint"; neither is met (labels do not align with `TestScopeDivergence.moduleForPath`; the mapping is deferred to AR-11).
  - PLAN-AR-10 depends on AR-04 and AR-11 on AR-04, AR-10, AR-09 and AR-05, so these are their inputs. **Operator's word 2026-12-12: stage the fix plan.** Staged as PLAN-AR-14 (`plans/PLAN-AR-14-baseline-and-skipped-test-fixes.md`, WS-03, three deliverables: L3-1 with L3-2, L3-3, L3-4); PLAN-AR-09, -10 and -11 now declare it a dependency. The label-to-module mapping (L1-1, L2-1) stays PLAN-AR-11's. Close this defect when PLAN-AR-14 lands and its landing is reconciled. AR-14 overlapped the running PLAN-AR-05 at `03-parsers-and-gates.adoc` and `Traceability.adoc`; AR-05 has landed (#883, 2026-12-13), so the overlap no longer holds AR-14 back.

## Watches

- **Absolute paths in `Diagnostic.file` (unverified lead, PLAN-AR-04 layer 3):** if the real Maven or Gradle parsers print the worktree-absolute path, the plan worktree and the baseline worktree (`.marshall/local/worktrees/baseline-…`) give different files and every base failure becomes plan-caused. Not shown by reading; needs a run or a fixture of real logs. Retire it when AR-11 or a fix plan checks it.

- **PLAN-AR-06 and PLAN-AR-08 consume the AR-01 merges:** AR-06 builds the eight resolvers over `DerivationMerge` and AR-08 reads `PathAttributionMerge`'s owner for attribution queries. The layer-3 gaps above (unchecked failures abort the merge; the looked-up path has no escape policy) matter to both; re-read them when either plan lands. `dispatchedResolverCount` counts `NOT_RUN` and `ERROR` as dispatched, so AR-08's "empty graph is not clean" guard must not read it as "a resolver ran".
- **`module_discovery` as PLAN-AR-12 left it (PLAN-AR-13, -06, -08):** (a) `parent` is the module whose coordinate equals the child's declared `<parent>`, first-wins, and a cycle is possible — not the aggregating reactor parent the `DiscoveredModuleFacts` Javadoc and the schema describe; AR-06 and AR-08 read it as a graph edge and must guard against a loop (`ModuleDiscovery.java:793`, leaf reading). (b) `input_digest` is the descriptor tree hash with no derivation-version component, so after AR-13 adds `job_facts` and the job outcome a stored fact stays `current` until a descriptor byte changes (`ModuleDiscovery.java:863`, leaf reading); AR-13 should state how the fact is refreshed. (c) `03-module-discovery.adoc:61` still says the tree hash covers every file a job reads, while the digest covers the module-set descriptors and the two manifests; AR-02 and AR-13 edit that file and can correct it. (d) The kind is registered by `ModuleDiscoveryFact.kinds()`, not in `DerivedFactKinds` (an instance registry); the assembly owes the call of `write` and of `kinds()`.
- **PLAN-AR-05's feed and the neighbouring settlement steps (PLAN-AR-11, PLAN-CL-55):** `ignored()` clears a key's one-shot escalation for a killed or cancelled retry, which the spec does not name as a finished run (`TimingObservationStep.java:163-176` with `TimingFeedRule.java:79-81`); a throwing residue or cold-start probe fails the step rather than reading as `poisoned` or no event (`:191-203`). PLAN-AR-11 touches `JobSettlement` neighbours and may settle both; PLAN-CL-55 deliverable 5 passes the CI wait key to `SeededWaitBudget` and must pass a wait key, not an operation key (`ci:checks` is an operation key whose learned figure is seconds). Until a producer exists for the residue count and the cold-start fact, every run is stored `poisoned`.
- **The Maven/Gradle discovery jobs:** PLAN-AR-13 builds their templates, cache key, output parse and `job_facts` write; starting them under the job runtime is owed to the assembly (R24). Until it does, the `maven` and `gradle` resolvers answer `NOT_RUN` and `derive-verification` widens for their paths.
