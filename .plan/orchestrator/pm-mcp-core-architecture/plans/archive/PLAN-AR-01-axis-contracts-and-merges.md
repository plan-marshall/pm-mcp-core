# PLAN-AR-01: The Axis C and D contracts, the Axis D adapter and the two provenance-preserving merges

epic: pm-mcp-core-architecture
workstream: WS-01-architecture-graph-and-queries
lane: runbook
package: domain-extensions-and-architecture (task 2)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-AR-01-axis-contracts-and-merges.md` and is queued as one row file in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-architecture/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R01, R02, R05, R06, R07, R08, R10, R11, R13, R19, R20. R12 only if a deliverable needs a log record (none expected: a failure is a report, not a log record).

Plan parameters:

- R06 developer documentation: `pm-core/doc/developer/core-architecture.adoc` and `pm-core/doc/developer/core-domain.adoc` (both exist, extended); ADR directories `pm-core/doc/adr/core-architecture/` and `pm-core/doc/adr/core-domain/` (next free number at outline time, R11; at `5e1cef34` the next free are 002 and 004, and PLAN-AR-03 and PLAN-AR-07 take `core-domain` numbers as well, so never assume one).
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `javadoc`, `junit-core` and `cui-testing`; say in the first progress note which you read.

## Objective

Build what task 2 of the package `domain-extensions-and-architecture` names: the two sealed contracts of the Axes C and D, the result types a resolver returns, the one Axis D implementation over the validated domain descriptor, and the two merges over them in `core.architecture` (`DerivationMerge` over edge-derivation results, `PathAttributionMerge` over path claims). A failing resolver or attributor is a reported `ERROR`, never an abort; every dropped candidate is a `merge: ` note on its producer's report; every output is ordered, so two runs serialise byte-identically. The concrete resolvers are PLAN-AR-06; the graph queries over the merges are PLAN-AR-08.

## Provenance

- PLAN-V2-30 D1 (contracts and result types): deliverable 1, re-cut against the specification of `820d9a5c` (the status is `RAN`, not `OK`; the resolver result and `RawEdge` live in `core.domain`).
- PLAN-V2-30 D2 (`DerivationMerge`): deliverable 2.
- PLAN-V2-30 D3 (`PathAttributionMerge`): deliverable 3.
- PLAN-V2-30 D4 (documentation): folded into deliverables 1 to 3 (R06); no separate document deliverable.
- regr-E carry, the Axis D adapter `DeclarativeDomainAxisD` (named by the specification at `01-four-axis-architecture.adoc:66`, built by no plan): deliverable 1.
- Package task 2 and the merge half of PM-WATCH-EXT-42 (a failing resolver is `ERROR` with zero edges, an unknown-module edge is dropped with a `merge: ` note): deliverable 2. The script half of EXT-42 is PLAN-AR-06 deliverable 3; the guard of PM-WATCH-EXT-5 (an empty graph is not clean) is PLAN-AR-08.

## Deliverables

Three deliverables, one commit per concern, in this order. Each re-reads its points at the head of `main` first and says in the progress note what it found.

1. **The contracts, the result types and the Axis D adapter (tests first, R10).** (a) Verify first: re-read `doc/specification/domain-extensions/01-four-axis-architecture.adoc:45-79` and `02-merge-algorithms.adoc:29` (rule 8: what a resolver returns lives in `core.domain`, the merge in `core.architecture`, and the domain package never imports the architecture package). (b) `core.domain` gains `EdgeDerivationAxis`, `PathOwnershipAxis`, `ResolverExecutionResult(resolverId, status, nonRunReason, diagnosticMessage, edges, notes)`, `RawEdge`, `ResolverStatus` (`RAN`, `NOT_RUN`, `NOT_DISPATCHED`, `ERROR`), `NonRunReason` (`NONE`, `ABSENT`, `FAILED_TO_START`, `TIMEOUT`, `UNSUPPORTED`, `DISABLED`), `ResolverException`, `AttributorException`, `PathClaimSet`, `PathOwnershipClaim` and `WorkspaceDiscoveryContext`: a record of the repository root and the list of `DiscoveredModuleFacts`, never the `core.discovery` snapshot (`ModuleDiscoverySnapshot` imports `core.domain`, so the reverse import would make a cycle). PLAN-AR-12 widens `DiscoveredModuleFacts` with the coordinates, the parent and the component references the resolvers read; this plan takes the record as it stands at the head. PLAN-AR-06 widens `WorkspaceDiscoveryContext` itself with the per-module discovery job facts and the `edge_resolver` outputs (grilling pass 6, 2026-12-11); this plan builds it with the root and the module facts only and no member it does not read. The specification names the type without a body, so the shape is recorded in the ADR and the specification (grilling 2026-12-11, operator, Q2). `PathOwnershipClaim` is distinct from the existing `PathClaim` of the descriptor. (c) `DeclarativeDomainAxisD`, the one permitted implementation of `PathOwnershipAxis`, reads `DomainDescriptor.claimPaths()` and answers `attributorId` = the descriptor's `domain_id`. (d) The `permits` clause of `EdgeDerivationAxis` names eight resolver classes that no plan has built (PLAN-AR-06 builds them), and `pm-core` has no `module-info.java`, so a permitted class must sit in the sealed interface's own package and a test class can implement neither sealed interface. The failing-resolver and failing-attributor fixtures of deliverables 2 and 3 therefore need a decision made here (verify first by a compile probe through the build): the interfaces stay unsealed until PLAN-AR-06 seals `EdgeDerivationAxis`, or the first stateless resolver lands in this plan. Settled (grilling 2026-12-11, operator, Q1): `EdgeDerivationAxis` stays unsealed here and PLAN-AR-06 seals it with its eight permitted classes; `PathOwnershipAxis` is sealed here, permitting `DeclarativeDomainAxisD`. So that no test ever implements a sealed axis, each merge is split into a pure merge over result values and an invoker that calls an unsealed functional interface in `core.architecture`: `ResolverCall` (a resolver id and a call that may throw `ResolverException`) and `AttributorCall` (an attributor id and a call that may throw `AttributorException`); the dispatch adapts an axis to its call, and the failing-resolver and failing-attributor fixtures are calls, never axis implementations, so they survive PLAN-AR-06's sealing unchanged. Correct the specification's code block where it differs and record the decision in an ADR. (e) The tests: the adapter turns the descriptor's claims into the claim set with its own id; an ArchUnit rule in `pm-core` (beside the existing `*ArchTest` classes) fails when `core.domain` imports `core.architecture`.
   - Done when: the contract types exist with their Javadoc and `package-info`; the adapter test fails at `820d9a5c` (no adapter) and passes after, with a failing run id; the architecture rule fails on a fixture import of `core.architecture` from `core.domain` and is silent on the real tree; the guide and the ADR state the permits decision.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **`DerivationMerge` (tests first, R10).** Rules 1 to 7 of `02-merge-algorithms.adoc:22-28`: activation by explicit resolver id only; the idempotent union of one directed edge into a `MergedDependencyEdge` with the sorted union of resolver ids and each resolver's count of distinct accepted pairs; reported drops (malformed candidate, self-edge, endpoint outside the discovered set) as `merge: ` notes on the producing report; `NOT_DISPATCHED`/`DISABLED` and `NOT_RUN` with their reason reported with zero edges and never an empty list posing as a clean scan; `invoke` folds a thrown `ResolverException` into `ERROR` with a sanitised note (simple class name and message, line breaks collapsed, 200 characters, no stack trace), counted as dispatched, never aborting; a duplicate resolver id keeps the first and names the drop on the survivor's report; every map a `TreeMap`, edges sorted by `(from, to)`, reports by resolver id. The nested result records follow the listing (`MergedDependencyEdge`, `ResolverStatusReport`, `DerivationMergeResult`); a difference between a listing and the final signature is corrected in the specification in the same pull request.
   - Done when: fixtures with two resolvers show a throwing resolver as `ERROR` with its sanitised note while its sibling contributes; reports ordered by id and edges by `(from, to)` whatever order the caller passes; a duplicate id keeps the first; an edge found by two resolvers carries both ids; a two-module graph with zero edges is distinguishable from "no resolver ran" by `dispatchedResolverCount`; two runs over one input serialise byte-identically. Each assertion fails at `820d9a5c` (no class) with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **`PathAttributionMerge` and the documentation of both merges (tests first, R10).** Rules 1 to 6 of `02-merge-algorithms.adoc:200-205`: the single `normalizeSpelling` for registration and lookup (trim, backslash to `/`, strip leading `./` runs and trailing slashes; no filesystem, no `..` collapse); the validity filters that drop and report (blank, root, `.`, `..`, absolute, drive-letter, repository-escaping prefix, unknown target module); failing-attributor isolation and registration in `attributorId` order; the collision-without-winner rule (two attributors, one prefix, different modules: no claim, a `PathClaimCollision`, a note naming every contender; identical claims merge with the sorted union of producers; `.marshall` and `.marshall/local` are no collision); one `AttributorReport` per attributor and zero attributors as a first-class outcome; the segment-boundary longest-prefix lookup (`.marshalls/x` never resolves through `.marshall`). Documentation inside this deliverable (R06, R05): `core-architecture.adoc` and `core-domain.adoc` gain the two merges and the Axis C/D contracts; `02-merge-algorithms.adoc` is condensed to what the code does not already state and points at the guide; the ADR records the collision rule and the permits decision of deliverable 1; the Traceability rows of PM-EXT-1 and PM-EXT-2 are appended.
   - Done when: a collision yields no claim and a diagnostic; a prefix outside the repository is dropped with a note; a prefix `.marshalls/x` does not resolve through `.marshall`; two runs serialise byte-identically; a failing attributor contributes nothing while its sibling does. Each fails at `820d9a5c` with a failing run id. `PM-WATCH-EXT-42` is amended to the part this plan covers (merge half), not deleted.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

## Standing Constraints

- Out of scope: the eight concrete resolvers (PLAN-AR-06); the graph and attribution queries (PLAN-AR-08); `domain-detect` (PLAN-AR-07); the build map (PLAN-AR-02); the setup state machine; module discovery (PLAN-V2-14, landed #849) and its hardening (PLAN-AR-12).
- Never throw generic `Exception` or `RuntimeException` in production code: `ResolverException` and `AttributorException` are the specification's checked types. No log record is expected.
- Owed outside: the assembly's registration of the resolvers and the dispatch that builds the `WorkspaceDiscoveryContext` at run time is owed to `plan-marshall/plan-marshall-mcp` (`pm-mcp-server`).
- Operator decisions owed (R07): none. The sealed-permits decision of deliverable 1 is settled (grilling 2026-12-11, operator, Q1): the merge invokers take the unsealed `ResolverCall` and `AttributorCall`, `EdgeDerivationAxis` is sealed by PLAN-AR-06, `PathOwnershipAxis` here.
- ADR rule (R11): take the next free number of each ADR directory at outline time and renumber against `origin/main` before finalize; never assume a number.
- Format versions stay 1 (R13); no new dependency, `pom.xml` is not edited; no new hand-written test double.
- Build: `verify -Ppre-commit` (rewrites reviewed and committed, a rewrite outside this plan's files in its own commit), then targeted `-Dtest` runs and the per-module `pm-core` run, `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-core -am` green (the full `verify` exceeds 1,500 s on this host).
- Sonar: where `runbook_lane resolve` reports `sonar: configured`, the open-finding read at the head (issues plus security hotspots still to review; `unknown` for a failed read, never `0`) is `0`, or each remaining finding's key is selected for dismissal by the operator through the question tool and transmitted with `sonar_rest transition`; the lane never records a dismissal of its own.
- Operator-delegated decision (2026-12-10, operator: "decide all where you are more than 70% confident"): the axis interfaces stay unsealed until PLAN-AR-06 seals `EdgeDerivationAxis` with its permitted classes (~75 %). Refined by the grilling 2026-12-11, operator (Q1): the merges call `ResolverCall`/`AttributorCall`, so the sealing breaks no test of this plan.

## Claim Labels

- OBSERVED: `core.domain` holds Axes A and B (`SkillLoadingAxis` permits `DeclarativeDomainAxisA`, `pm-core/src/main/java/de/planmarshall/core/domain/SkillLoadingAxis.java:29`; `BuildRoutingAxis` permits `DeclarativeBuildSystemAxisB`, `BuildRoutingAxis.java:25`) and no class named `EdgeDerivationAxis`, `PathOwnershipAxis`, `ResolverExecutionResult`, `RawEdge`, `WorkspaceDiscoveryContext`, `PathClaimSet` or `DeclarativeDomainAxisD` — directory listing of `pm-core/src/main/java/de/planmarshall/core/domain/` at `820d9a5c`.
  - verdict: corroborated | checked_at: 138690b861e66455253c528c4283de4f8b4a3af5 | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: core.domain held Axes A and B and none of the twelve Axis C/D types at the base; SkillLoadingAxis.java:29 and BuildRoutingAxis.java:25 carry the permits clauses
- OBSERVED: `core.architecture` holds only `EnrichmentOffer.java` and `package-info.java` (still at `5e1cef34`); `core.discovery` holds the module discovery of PLAN-V2-14 (#849, `106e1848`: `ModuleDiscovery`, `ModuleDiscoverySnapshot`, `ConfinedFiles`, the parsers and scans), which imports `core.domain`.
  - verdict: corroborated | checked_at: 138690b861e66455253c528c4283de4f8b4a3af5 | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: base core.architecture held exactly EnrichmentOffer.java and package-info.java (git ls-tree of 138690b8^1)
- OBSERVED: `PathClaim(pathPrefix, targetModule)` exists (`core/domain/PathClaim.java:26`) and `DomainDescriptor` carries `edgeResolvers` and `claimPaths` (`DomainDescriptor.java:59`), "carried for the Axis C, D and verb plans; this package validates them and applies none of them" (`:33-34`).
  - verdict: corroborated | checked_at: 138690b861e66455253c528c4283de4f8b4a3af5 | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: PathClaim.java:26 and DomainDescriptor.java:59 exist as stated; the carried-for-later-plans comment sat at DomainDescriptor.java:33-35
- OBSERVED: the specification states the eight permitted resolver classes (`01-four-axis-architecture.adoc:45-49`), the status set `RAN, NOT_RUN, NOT_DISPATCHED, ERROR` and the package direction (`02-merge-algorithms.adoc:29`), eight rules for the edge merge (`:22-29`) and six for the path merge (`:200-205`).
  - verdict: corroborated | checked_at: 138690b861e66455253c528c4283de4f8b4a3af5 | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: the specification anchors the eight resolver classes at 01:45-49 and the merge rules at 02:22-29 and 02:200-205 at the base
- OBSERVED: `pm-core/doc/developer/core-architecture.adoc` and `pm-core/doc/adr/core-architecture/001-the-enrichment-cost-is-a-compiled-token-estimate.adoc` exist; `core-domain` ADRs end at 003.
  - verdict: corroborated | checked_at: 138690b861e66455253c528c4283de4f8b4a3af5 | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: base tree had core-architecture/001 and core-domain/001-003 only; next free numbers 002 and 004 were right
- OBSERVED: `pm-core` has no `module-info.java` (search of the tree at `820d9a5c`), so the language rule for an unnamed module applies: a permitted subclass of a sealed interface must be in the same package, and the existing Axis A and B pairs follow it (`SkillLoadingAxis` and `DeclarativeDomainAxisA` are both in `core.domain`).
  - verdict: corroborated | checked_at: 138690b861e66455253c528c4283de4f8b4a3af5 | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: no module-info.java in the base pm-core tree, so the unnamed-module same-package rule for sealed permits applies
- HYPOTHESIS: a sealed interface whose `permits` names no existing class does not compile, and a test class cannot implement a sealed interface, so deliverable 1(d) needs a decision — verify-first: compile a probe through the build at the outline, and say the result in the progress note.
  - verdict: corroborated | checked_at: 138690b861e66455253c528c4283de4f8b4a3af5 | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: holds by the language rule at EdgeDerivationAxis.java:27 and the permits clauses of Axes A/B; the lane's two build probes are not shown by reading
- OBSERVED (re-grounding 2026-12-11): `WorkspaceDiscoveryContext` has no body in the specification (`01-four-axis-architecture.adoc:60`, `02-merge-algorithms.adoc:41,80`); the merge reads only `Set<String> knownModules` (`02-merge-algorithms.adoc:96-97`); `DiscoveredModuleFacts(moduleId, path, packaging, declaredDependencies, buildSystems, testDirectoryPresent, files)` carries no coordinates, parent or component references (`DiscoveredModuleFacts.java:41-43`) until PLAN-AR-12.
  - verdict: corroborated | checked_at: 138690b861e66455253c528c4283de4f8b4a3af5 | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: DiscoveredModuleFacts.java:41-43 carries exactly the seven components quoted; the specification names WorkspaceDiscoveryContext without a body

## Expected Surface

- `pm-core/src/main/java/de/planmarshall/core/domain/EdgeDerivationAxis.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/domain/PathOwnershipAxis.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/domain/DeclarativeDomainAxisD.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/domain/ResolverExecutionResult.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/domain/RawEdge.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/domain/ResolverStatus.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/domain/NonRunReason.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/domain/ResolverException.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/domain/AttributorException.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/domain/PathClaimSet.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/domain/PathOwnershipClaim.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/domain/WorkspaceDiscoveryContext.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/architecture/DerivationMerge.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/architecture/PathAttributionMerge.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/architecture/ResolverCall.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/architecture/AttributorCall.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/domain/DeclarativeDomainAxisDTest.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/architecture/DerivationMergeTest.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/architecture/PathAttributionMergeTest.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/guard/DomainArchitectureDirectionArchTest.java` (new)
- `pm-core/doc/developer/core-architecture.adoc` [append]
- `pm-core/doc/developer/core-domain.adoc` [append]
- `pm-core/doc/adr/core-architecture/NNN-the-merges-report-every-drop-and-never-abort.adoc` (new; number at outline, R11)
- `pm-core/doc/adr/core-domain/NNN-the-edge-derivation-contract-and-its-permits-clause.adoc` (new; number at outline, R11)
- `doc/specification/domain-extensions/02-merge-algorithms.adoc`
- `doc/specification/domain-extensions/01-four-axis-architecture.adoc`
- `doc/implementation-watch/domain-extensions.adoc`
- `doc/plans/domain-extensions-and-architecture.adoc`
- `doc/Traceability.adoc` [append]

Not surface (R19): `doc/plans/README.adoc` (the package stays open: tasks 3 to 7 belong to other plans), `pom.xml`.

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic: none. PLAN-V2-14 has landed (#849); this plan touches neither `core.discovery` nor `core-discovery.adoc`. PLAN-AR-12 widens `DiscoveredModuleFacts`, which this plan only reads (file-disjoint).
- Sibling plans: PLAN-AR-06, PLAN-AR-07 and PLAN-AR-08 add classes to `core.domain` and `core.architecture` beside this one; they follow it. PLAN-AR-07 also adds to `core.domain` and is file-disjoint from this plan.
- The two merges share `02-merge-algorithms.adoc` and the guides with PLAN-AR-06 (different sections; the plan that merges second merges the base branch first).

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-architecture/plans/PLAN-AR-01-axis-contracts-and-merges.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
