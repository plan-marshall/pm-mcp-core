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
  - PLAN-V2-14 (module discovery) has landed (#849); its residue is AR-12.
  - PV-01 (git status, merge-base and tree listing), PV-09 (`git.diff`) and PV-04 (`ci.checks`) supply the real answers behind the seams of AR-05, AR-08, AR-09, AR-10 and AR-11. No landing waits on them; each plan tests its seam with values and names the gap.
- **Startable at once:** AR-01, AR-03, AR-04, AR-05 and AR-12 (the five specs with no declared dependency).
- **Edges added by the grilling of 2026-12-11:** AR-06 and AR-08 depend on AR-12; AR-11 depends on AR-05 and closes `build-parsers-and-gate-honesty`.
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

## Open Defects

Found by the read-only audit of the 2026-12-11 grilling pass; none blocks a landing, each is for the next pass over the specs:
- **Closer without surface:** AR-11 is the named closer of `build-parsers-and-gate-honesty`, but `doc/plans/README.adoc` is in no spec's Expected Surface, AR-11's Not surface still lists it, and its Standing Constraints still end "Without that instruction this plan does not touch it".
- **No closer for `domain-extensions-and-architecture`:** no spec names one (AR-01 says the package stays open), though the Decisions entry says both closers were written.
- **Settlement bullets in Claim Labels:** the new `- Settled (...)` bullets of AR-02, AR-03, AR-06, AR-07 and AR-08 carry no verdict; the template wants a nested verdict stamped through `corpus set-verdict`. AR-07 says "~70 %" where this file says "over 70 %".
- **Q5 not carried to AR-08:** `which-module` there still defines attribution without AR-02's single longest-prefix lookup.
- **AR-09:** deliverable 2's validator port in `pm-core` is in no Expected Surface; its Not surface names `change-ledger.schema.json`, the file is `change-ledger-record.schema.json`.
- **AR-02:** `DeclarativeBuildSystemAxisB.java` is both Expected Surface and Not surface; deliverable 4 states the Failsafe routing twice.
- **Stale charter text:** WS-01 (unsealed-until-AR-06, the sealed-permits and discovery-job questions as open), WS-02 (Failsafe placement and AR-03 placement as open; no AR-12 row in the Plans table), WS-01 chain line omits AR-12.

## Watches

- **The Maven/Gradle discovery job's output** (`dependency:tree`) has no producer in this repository. AR-06 builds the resolvers as pure functions over that output, and running the job is owed to the runtime or the assembly (R24).
