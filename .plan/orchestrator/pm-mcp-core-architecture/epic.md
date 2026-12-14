# pm-mcp-core architecture, domains and build chain

epic: pm-mcp-core-architecture

> Hand-written narrative only. START HERE and the Ordered Queue are generated into `queue-view.md`; nothing generated is pasted here. The ledger files are the machine authority. This file is the forward-facing digest written by `condense` on 2026-12-13: the full narrative before it is `history.md` (generation 1, `history.md:1-91`), and every digest below cites the range it stands in for.

## Vision

This epic closes two packages: `domain-extensions-and-architecture` and `build-parsers-and-gate-honesty`. That covers:
- The axis contracts and merges, the resolvers and the architecture queries.
- The build map and derive-verification.
- The documentation-domain verbs and domain-detect.
- The pure gate facts, the adaptive timeout, freshness, failure evidence and uncovered changes, the examined population with the untracked side state, and the baseline separation.

Its code lives in `core.architecture`, `core.discovery`, `core.domain` and `core.build` of pm-core, and in the settlement steps of `runtime.job`. It runs in parallel with the closure epic `pm-mcp-core-closure` and the providers epic `pm-mcp-core-providers`. The analysis and the old → new register are in `../pm-mcp-core-closure/restructure/`. The epic is done when both packages are `done`, or `blocked` on a named outside dependency. (`history.md:8-16`)

## Queue annotations

- **Lane and land:** every emit uses the runbook lane (`/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-architecture/plans/PLAN-AR-NN-<slug>.md`). The ledger is landed before an emit. `parallelization_scope` is 2.
- **Waits outside (R23):** PLAN-V2-14 and AR-12 have landed (#849, #876). PV-01 (#856: git status, merge-base, tree listing) and PV-09 (#872: `git.diff`) have landed too; PV-04 (`ci.checks`) is the one still outstanding. No landing waits on it; each plan tests its seam with values and names the gap. (`history.md:21-23`, updated at the cleanup of 2026-12-13)
- **Shipped:** AR-01 (#861), AR-04 (#863), AR-12 (#876), AR-05 (#883), AR-14 (#893) and AR-13 (#896, 2026-12-14); their rows, specs and landing records are archived (`landings/`). **Running:** AR-10 (operator's word 2026-12-13). **Staged, startable when a slot is free:** AR-02 (no running plan collides now), AR-03 and AR-07 (one at a time: they overlap AR-02 and each other), AR-06 (its dependencies AR-01, -12 and -13 have landed). Leftovers placed under R22 s3: AR-02 d5 and d6 (d6 from the AR-13 landing), AR-11 d5, AR-09 d4, AR-10 d3. (`history.md:24`, updated 2026-12-14)
- **Edges (grilling of 2026-12-11, pass 6):** AR-06 and AR-08 depend on AR-12; AR-11 depends on AR-05 and closes `build-parsers-and-gate-honesty`. AR-13 is staged on AR-12, and AR-06 depends on it; AR-08 depends also on AR-03, AR-07 and AR-13 and closes `domain-extensions-and-architecture`; the edges AR-07 → AR-01 and AR-10 → AR-02 are dropped. (`history.md:25`)
- **Gates the closure epic's planning and finalize plans:** AR-02, AR-07 and AR-11 (CL-44, CL-56, CL-57). (`history.md:26`)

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
- **Operator, 2026-12-13, token numbers:** "ignore all the token numbers. no need to check them." `landing-check`'s missing `total_tokens` (and the `unknown` `plugin_version` the same harness reports) is no longer a defect, a finding or a reason to hold a landing; `analyze` does not record it. The four Open Defects that tracked it are closed.
- **Operator, 2026-12-13, standing rule for leftovers (R22 point 3, revision s3 of `standing-rules.md`):** a leftover (a major, a false claim or a test that cannot fail without an owner) goes to an existing STAGED plan on a similar location, which may then hold eight deliverables; if none fits, to ONE specialised leftover plan that keeps filling; never one plan per finding. Reason: the review bot's limit is the number of plans per hour. Applied at every analyze and every gather of open issues, with `corpus append-deliverable` and a fresh `corpus cross-check`; only a staged plan is extended. First applied 2026-12-13: AR-12 L3-1 to PLAN-AR-02 deliverable 5, AR-05 L3-1 and L2-1 to PLAN-AR-11 deliverable 5. PLAN-CL-04 (closure, staged) also rewrites `JobSettlement.java`: sequence it with PLAN-AR-11 when either is emitted.

(`## Decisions` is preserved verbatim from `history.md:28-57`.)

## Open Defects

- **Closed, digested** (`history.md:61-65` and `:74-80`): the `- Settled` bullets of Claim Labels carried no verdict (pass 5) — closed by the cleanup of 2026-12-13, which stamped a verdict on every claim of the seven staged specs; the incomplete-landing defects of AR-01, AR-04, AR-12, AR-05 and AR-14 (`total_tokens` and `plugin_version` `unknown`) — closed by the operator's word on token numbers; the four layer-3 majors of AR-04 (counted baseline match, fail-closed debt, fingerprint kind, leading-slash module) — fixed and evidenced by PLAN-AR-14 (#893, `landings/PLAN-AR-14.md`).
  > ↪ Archived to history.md § "Open Defects" — all closed on 2026-12-13: verdicts stamped, token numbers ignored by the operator, PLAN-AR-14 landed
- **Merge hardening gaps in the PLAN-AR-01 code** (layer 3, six minors, `landings/PLAN-AR-01.md`): unchecked producer failures and null returns abort a merge (`DerivationMerge.java:189`, `PathAttributionMerge.java:299`); `invoke` does not check the result id against the call id; status and non-run reason coherence is unenforced; the sanitiser leaves Unicode line terminators and control characters; drop notes echo raw producer text; `attributePath` has no `..` policy. Reported to the operator; no fix plan staged. Open until the operator folds them into PLAN-AR-06 or stages a fix plan. (`history.md:63`)
  [keep: open_item — six minors with no carrier; R22 point 7 wants each dispositioned before the epic closes]
- **PLAN-AR-12 major defect, placed under R22 s3 (2026-12-13)** (`landings/PLAN-AR-12.md`; re-read at the line):
  - L3-1 `ModuleDiscovery.java:316-318` (`mavenMembers`): a `pom.xml` with `<modules><module>/</module></modules>` (or `/..`) resolves to the filesystem root, `getFileName()` is `null`, and a `NullPointerException` leaves `discover()` — only `DescriptorParseException` is caught — so one hostile descriptor aborts the whole crawl instead of becoming a diagnostic. **Placed in PLAN-AR-02 deliverable 5** (staged, same package `core.discovery` and the same module-discovery specification). PLAN-AR-13 is the closer fit by file but is started, so it cannot take it. Close when PLAN-AR-02 lands and its landing confirms the refusal test. (`history.md:66-67`)
  [keep: open_item — placed in staged PLAN-AR-02 deliverable 5, closes when that plan lands]
- **PLAN-AR-05 major findings, placed under R22 s3 (2026-12-13)** (`landings/PLAN-AR-05.md`; re-read at the line unless marked): **placed in PLAN-AR-11 deliverable 5** (staged, `runtime.job` settlement and `core.store`; the rule for a failed step before `SLOT_RELEASE` is the operator's design decision, asked at its outline). Close when PLAN-AR-11 lands and its landing confirms. (`history.md:68-73`)
  - L3-1 (latent) `SettlementStep.java:62-72` with `JobSettlement.java:203-204`: `TIMING_OBSERVATION` sits before `SLOT_RELEASE` and the settlement breaks on the first `Failed`, so a corrupt `build-timings.json` or a throwing probe leaves the slot lease held until the next runtime start. Latent while the runner settles with no slot.
  - L2-1 `BuildTimingsStore.java:127-136`: a new public `clearEscalation` in a file the spec declares read-only, with no entry in the Store Schemas specification.
  - L2-4 (`JGitOperations`, +193 lines in `pm-provider-git`) was withdrawn on 2026-12-13: the merged PR body names it an operator-directed gate fix and the merge carries its path test; it is an undeclared surface, recorded in the landing, not a defect.
  - The two settlement-documentation Javadoc lines the PR body leaves "for the orchestrator": PLAN-AR-11 deliverable 5 carries the `SettlementStep` statement.
  [keep: open_item — placed in staged PLAN-AR-11 deliverable 5, closes when that plan lands]

## Watches

- **Absolute paths in `Diagnostic.file` (unverified lead, PLAN-AR-04 layer 3):** if the real Maven or Gradle parsers print the worktree-absolute path, the plan worktree and the baseline worktree (`.marshall/local/worktrees/baseline-…`) give different files and every base failure becomes plan-caused. Not shown by reading; needs a run or a fixture of real logs. Retire it when AR-11 or a fix plan checks it. (`history.md:84`)
  [keep: open_item — an unverified lead, still armed]
- **PLAN-AR-06 and PLAN-AR-08 consume the AR-01 merges:** AR-06 builds the eight resolvers over `DerivationMerge` and AR-08 reads `PathAttributionMerge`'s owner for attribution queries. The layer-3 gaps above (unchecked failures abort the merge; the looked-up path has no escape policy) matter to both; re-read them when either plan lands. `dispatchedResolverCount` counts `NOT_RUN` and `ERROR` as dispatched, so AR-08's "empty graph is not clean" guard must not read it as "a resolver ran". (`history.md:86`)
  [keep: open_item — armed for AR-06 and AR-08, neither has landed]
- **`module_discovery` as PLAN-AR-12 left it (PLAN-AR-06, -08):** (a) `parent` is the module whose coordinate equals the child's declared `<parent>`, first-wins, and a cycle is possible — not the aggregating reactor parent the `DiscoveredModuleFacts` Javadoc and the schema describe; AR-06 and AR-08 read it as a graph edge and must guard against a loop (`ModuleDiscovery.java:793`, leaf reading). (b) `input_digest` was the descriptor tree hash with no derivation-version component; AR-13 (#896) put the job outcome and cache key into the digest (`DiscoveryJobFacts.inputDigest`), so a changed outcome refreshes the fact, and an equal key with different parsed output is a no-op by design. (c) `03-module-discovery.adoc:61` still says the tree hash covers every file a job reads, while the digest covers the module-set descriptors and the two manifests; AR-13 condensed that file; (c) is closed by it. (d) The kind is registered by `ModuleDiscoveryFact.kinds()`, not in `DerivedFactKinds` (an instance registry); the assembly owes the call of `write` and of `kinds()`. (`history.md:87`)
  [keep: open_item — armed for AR-13, AR-06 and AR-08, none of which has landed]
- **PLAN-AR-05's feed and the neighbouring settlement steps (PLAN-AR-11, PLAN-CL-55):** `ignored()` clears a key's one-shot escalation for a killed or cancelled retry, which the spec does not name as a finished run (`TimingObservationStep.java:163-176` with `TimingFeedRule.java:79-81`); a throwing residue or cold-start probe fails the step rather than reading as `poisoned` or no event (`:191-203`). PLAN-AR-11 touches `JobSettlement` neighbours and may settle both; PLAN-CL-55 deliverable 5 passes the CI wait key to `SeededWaitBudget` and must pass a wait key, not an operation key (`ci:checks` is an operation key whose learned figure is seconds). Until a producer exists for the residue count and the cold-start fact, every run is stored `poisoned`. (`history.md:88`)
  [keep: open_item — armed for PLAN-AR-11 and the closure epic's PLAN-CL-55]
- **PLAN-AR-14 as it landed (PLAN-AR-09, -10, -11):** (a) the fingerprint kind table (15 categories, none `arch_gate`), cut-then-normalise and the code-point unit are the lane's choice with no source here; PLAN-AR-09 deliverable 4 proves them against its own gathering and states them in the specification, and the producer in `plan-marshall-mcp` follows them (owed outside, R24). (b) `SkippedTest.moduleOf` labels (first path segment, last Gradle project segment) do not align with `TestScopeDivergence.moduleForPath`; PLAN-AR-11 inherits the mapping. (c) PLAN-AR-14's D3 Gradle Done-when named an impossible trigger; the corrected criterion is in `landings/PLAN-AR-14.md` (L1-1). (d) PLAN-AR-09, -10 and -11 cite lines in files PLAN-AR-14 changed; their First Instruction re-reads at the head. (`history.md:89`)
  [keep: open_item — armed for PLAN-AR-09, -10 and -11]
- **The Maven/Gradle discovery jobs, as PLAN-AR-13 landed them (PLAN-AR-02 d6, PLAN-AR-06):** the templates, cache key, parsers and `DiscoveryJobFacts.write` exist; a job is recorded under `<build system>.<template>` (`maven.modules`), a job that never started under the reserved id `b-0000000000000000`; starting them under the job runtime and binding the key, the two digests and the confined listing is owed to the assembly (R24). Until it does, the `maven` and `gradle` resolvers answer `NOT_RUN` and `derive-verification` widens for their paths. The compiled Gradle template run once from the root reports the root project only (`landings/PLAN-AR-13.md` L1-1): PLAN-AR-02 deliverable 6 carries the documentation, and the per-project run is a design decision asked at its outline. (`history.md:90`, updated 2026-12-14)
  [keep: open_item — armed for PLAN-AR-02 d6 and PLAN-AR-06, neither has landed]
- **Gradle root heading with a project description (unverified lead, PLAN-AR-13 layer 3):** `GradleDiscoveryOutputParser.java:185-203` recognises `Root project 'x'` only when the line ends with the closing quote; Gradle prints `Root project 'x' - <description>` for a described project (to the reader's knowledge), so the root report's dependencies would land on the last subproject. Needs a run of Gradle or a recorded fixture of a described root; retire it when PLAN-AR-02 deliverable 6 or PLAN-AR-06 checks it.
  [keep: open_item — an unverified lead, still armed]
- **Re-grounding of 2026-12-13 (cleanup, `1a46e55e`):** 51 claims of the seven staged specs were checked and stamped; 7 were contradicted and absorbed into the specs as dated updates (AR-06 two, AR-08 three, AR-09 one, AR-11 one: AR-12's coordinates and descriptor hash, `GitOperations`' new `status`, `mergeBase`, `readTreeAt` and `diff`, and the wider `core.architecture`); 4 are unverifiable decisions or hypotheses (AR-02 5, AR-07 5, AR-09 8, AR-11 6).
  [keep: open_item — the specs still describe seams the landed code now answers; each plan re-reads at its outline]

<!-- condensed: history.md -->
