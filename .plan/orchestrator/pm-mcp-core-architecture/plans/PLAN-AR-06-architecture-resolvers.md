# PLAN-AR-06: The eight Axis C edge resolvers, as pure functions over discovery output

epic: pm-mcp-core-architecture
workstream: WS-01-architecture-graph-and-queries
lane: runbook
package: domain-extensions-and-architecture (task 2, the resolvers the merges consume)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-AR-06-architecture-resolvers.md` and is queued as one row file in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-architecture/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R01, R02, R05, R06, R07, R08, R10, R11, R13, R19, R20. R12 only if a deliverable needs a log record (none expected).

Plan parameters:

- R06 developer documentation: `pm-core/doc/developer/core-architecture.adoc` and `pm-core/doc/developer/core-domain.adoc` (exist, extended); ADR directories `pm-core/doc/adr/core-architecture/` and `pm-core/doc/adr/core-domain/` (next free number at outline time, R11).
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `javadoc`, `junit-core` and `cui-testing`; say in the first progress note which you read.

## Objective

Implement the eight Axis C resolvers the specification permits: `maven`, `gradle`, `npm`, `pyproject`, `markdown`, `documentation`, `lsp` and `project-script`. Each derives directed module dependency edges as a pure function over what discovery produced (a build system's discovery job output, the descriptors' declared dependencies, the documents' cross-references) and stamps its resolver id. A resolver that cannot run reports `NOT_RUN` with its reason, never an empty list posing as a clean scan, and a module dependency the build files do not declare is no edge. Running a discovery job is not this plan's work.

## Provenance

- PLAN-V2-79 D1 (the build-system resolvers): deliverable 1, re-cut to the specification of `820d9a5c` (`01-four-axis-architecture.adoc:82`: `maven` and `gradle` take their edges from the discovery job output, `npm` and `pyproject` join the descriptors' declared dependencies, no Python import join; the operator dropped the import scan and the coordinates on 2026-12-10).
- PLAN-V2-79 D2 (`markdown` and `documentation` cross-reference resolvers): deliverable 2.
- PLAN-V2-79 D3 (`lsp` and `project-script`): deliverable 3.
- PLAN-V2-79 D4 (documentation) and the old "Python import resolver" deliverable: folded into deliverables 1 to 3 (R06) and dropped (void by the specification).
- The six minors of the PLAN-AR-01 merges (landing `landings/PLAN-AR-01.md`, handle-open 2026-12-14, operator's answer 1): deliverable 4 takes (a) to (e); (f) is PLAN-AR-08 deliverable 5.
- The Gradle described-root heading lead (PLAN-AR-13 layer 3; handle-open item 11, operator's answer 1, 2026-12-14): a clause of deliverable 1.
- PM-WATCH-EXT-3 and PM-WATCH-EXT-4 (both slug forms; a dropped reference carries its identity): deliverable 2. The script half of PM-WATCH-EXT-42 (a failing `edge_resolver` script is `ERROR` with zero edges from that script, an empty `facts.edges` is `RAN`): deliverable 3.
- regr-E carry, the maven/gradle discovery-job output: its parse into `DiscoveryJobOutput` and its write into `job_facts` are PLAN-AR-13 (grilling pass 6, 2026-12-11, operator, answer A); this plan reads the parsed value; running the job is owed outside.

## Deliverables

Four deliverables, one commit per concern, in this order (the fourth is the six minors of the PLAN-AR-01 merges, placed here by the operator on 2026-12-14; its item (f) is in PLAN-AR-08). Each re-reads its points at the head of `main` first and says in the progress note what it found.

1. **The build-system resolvers `maven`, `gradle`, `npm`, `pyproject` (tests first, R10).** `maven` and `gradle` take their inter-module edges from the build system's discovery job output, never from a parse of the build files: a pure function from the module's parsed `job_facts` value (`DiscoveryJobOutput` of PLAN-AR-13, its inter-module dependencies and its `outcome`) to the edges between discovered modules, never from the job's text (grilling pass 6, 2026-12-11, operator); an `outcome` other than `ran` is `NOT_RUN` with the matching `NonRunReason` (`failed_to_start` to `FAILED_TO_START`, `timeout` to `TIMEOUT`, `refused` to `FAILED_TO_START`), an absent entry `NOT_RUN`/`ABSENT`; the only input of a resolver is `deriveEdges(WorkspaceDiscoveryContext)` (`01-four-axis-architecture.adoc:59`), and PLAN-AR-01 builds that record with the repository root and the module facts alone, so this plan widens it with the per-module `job_facts` (template name to `DiscoveryJobOutput`) and the recorded outputs of the enrolled `edge_resolver` jobs, and states its body in the specification and the ADR (grilling pass 6, 2026-12-11, over 70 %); `npm` and `pyproject` join the dependencies the descriptors declare (`DiscoveredModuleFacts.declaredDependencies`) with the discovered workspace members. A module dependency that is not declared is no edge, and an import or a string that looks like one yields none (a fixture tree with both). A build system whose discovery output is absent reports `NOT_RUN` with its reason. Ported tests derive their expected values from the original resolvers at a recorded commit, committed as plain files; no test runs Python.
   - Done when: each resolver derives the expected edges for its fixture and stamps its id; an absent discovery output is `NOT_RUN`/`ABSENT`, never an empty list; an edge found by two resolvers carries both ids through `DerivationMerge` (PLAN-AR-01); the import-and-string fixture yields no edge from any of the four; a Gradle output whose root heading carries a description (`Root project 'x' - <description>`) is recorded from a real Gradle run as a fixture, and the parse of it gives the root report its own dependencies, not the last subproject's (`GradleDiscoveryOutputParser.projectPath` accepts a root heading only when the line ends with the closing quote, `:185-188`, and its tests feed only `Root project 'demo'`); where the fixture shows the heading is rejected, the check is fixed, where it shows it is already accepted, the fixture pins that (handle-open item 11, operator's answer 1, 2026-12-14). Each fails at `820d9a5c` (no resolver) with a failing run id, the fixture clause at the head of `main`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The `markdown` and `documentation` cross-reference resolvers (tests first, R10).** Edges from the cross-references of documents and of plugin bundles. The `markdown` resolver resolves both the exact GitHub slug (strip `[^\w\s-]`, space to `-`, hyphens never collapsed, so a spaced em dash becomes `--`) and the collapsed form (PM-WATCH-EXT-3); a dropped cross-reference note carries the source file, the locator and the target (PM-WATCH-EXT-4). `markdown` and `documentation` read overlapping file types over different module corpora, and an edge both find carries both ids.
   - Done when: a heading with a spaced em dash resolves through both slug forms; a dropped reference's note names file, locator and target; an edge found by both resolvers carries both ids; a reference to a module outside the discovered set is dropped by the merge with a note. Each fails at `820d9a5c` with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **The `lsp` and `project-script` resolvers, the `permits` clause and the documentation of the resolvers (tests first, R10).** `LspSymbolEdgeResolver` answers `NOT_RUN` with an explicit reason until the language-server milestone, never an empty list. `ProjectScriptEdgeResolver` folds the recorded outputs of the enrolled `project_script` jobs of `worker_kind: edge_resolver` (each returns `facts.edges`, a list of `{from, to, detail}`, `detail` at most 200 characters) into `RawEdge` values of the resolver `project-script`: a script that failed, or whose output violates the contract, is `ERROR` with zero edges from that script while the other scripts still count; a script that succeeded with an empty `facts.edges` is `RAN` with zero edges; a project without an enrolled script is `NOT_RUN`/`ABSENT`. The resolver does not start a job (the job runtime does, in the assembly). The `permits` clause of `EdgeDerivationAxis` is completed to the eight classes and the interface is sealed (PLAN-AR-01 leaves it unsealed; its merge tests drive the unsealed `ResolverCall`, so the sealing needs no change of `DerivationMergeTest`, grilling 2026-12-11, operator, Q1). Documentation inside this deliverable (R06, R05): the resolver sections of `core-architecture.adoc`, the ADR for the resolver inputs, the condense of the resolver text of `02-merge-algorithms.adoc` and `01-four-axis-architecture.adoc`, the amendment or deletion of PM-WATCH-EXT-3, -4 and -42 where covered, and the Traceability rows of PM-EXT-2.
   - Done when: `lsp` is `NOT_RUN` with its reason; a failing script, a script with a contract violation, an empty-edges script and a project without scripts each give their specified status; the interface permits exactly the eight classes. Each fails at `820d9a5c` with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
4. **The merges survive a resolver or attributor that fails in any way, and what they report is the call's own, single-line and bounded (leftovers of PLAN-AR-01, L3; tests first, R10)** A leftover placed here under R22 point 3 (operator 2026-12-14, handle-open item 1); the way an unchecked failure is caught is decided (handle-open, 2026-12-14).
   - Done when: (a) a resolver that throws an unchecked exception or returns `null`, and an attributor that does the same, becomes an `ERROR` result with a note and the merge still returns (today `DerivationMerge.invoke` catches only the checked `ResolverException`, `:187`, and `PathAttributionMerge` only `AttributorException`, `:298-299`, so the Javadoc 'the merge never aborts', `DerivationMerge.java:178`, is false); an unchecked failure is caught by the merge's named last-resort handler, a `catch (RuntimeException)` that never reaches `Throwable` and carries a `@SuppressWarnings` with its reason, as `JobSettlement.run` already does, and rules 5 and 3 of `02-merge-algorithms.adoc` (Failing Resolver Isolation, Failing Attributor Isolation, today naming only the checked exceptions) are amended in this deliverable to name the unchecked failure, so the handler is one the specification names; a `null` return is an `ERROR` result too (decided through handle-open, 2026-12-14, orchestrator confidence 78); (b) a result whose resolver id differs from `call.resolverId()` is refused as `ERROR` and named, not merged under the call's id; (c) a status and a non-run reason that do not cohere (a `RAN` result with a reason other than `NONE`, a `NOT_RUN` result with `NONE`) are refused at construction or by the merge, the coherence table stated in the guide; (d) the sanitiser removes every Unicode line terminator (`U+0085`, `U+2028`, `U+2029`) and every control character, not only `\r`, `\n` and `\t` (`MergeDiagnostics.java:43`), each pinned by a test; (e) drop notes and error notes that echo producer text (`DerivationMerge.java:280-281,295-296`, `PathAttributionMerge.java:324,329`) echo it single-line, sanitized and bounded, pinned by a test with a long and a control-character producer string; each new test fails at the head of `main` with a failing run id; the leftover (f), the `..` policy of `attributePath`, is deliverable 5 of PLAN-AR-08, not this one
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer


## Standing Constraints

- Out of scope: the contracts and merges (PLAN-AR-01); the build map and the resolver enablement binding (PLAN-AR-02); the graph and attribution queries (PLAN-AR-08); module discovery (PLAN-V2-14, landed #849; its hardening and the widening of `DiscoveredModuleFacts`, PLAN-AR-12) and the discovery jobs (the assembly).
- Owed outside: to `plan-marshall/plan-marshall-mcp`: the registration of the eight resolvers, the start of the discovery jobs of Maven and Gradle (their templates, parse and `job_facts` write are PLAN-AR-13), the job start and run of the enrolled `edge_resolver` scripts, and the compiled descriptor text of each resolver's domain.
- Fixtures, not the sibling checkout: expected values are derived from the original at a pinned commit of `../plan-marshall`, committed as plain files with the commit recorded; no test runs Python or reads the sibling checkout.
- Operator decisions owed (R07): none. Settled (grilling 2026-12-11, over 70 %): the specification names the Maven and Gradle discovery jobs (`03-module-discovery.adoc:27,32`), so the `maven` and `gradle` resolvers are built as pure functions over `DiscoveryJobOutput` values; PLAN-AR-13 fixes its shape (grilling pass 6, 2026-12-11, operator); until the assembly runs the jobs, both resolvers answer `NOT_RUN`/`ABSENT` at run time, never an empty list.
- ADR rule (R11): next free number at outline time, renumbered against `origin/main` before finalize; never assume a number.
- No dependency or plugin is added; `pom.xml` is not edited; format version 1 stays (R13); no new hand-written test double.
- Build: `verify -Ppre-commit` (rewrites reviewed and committed), targeted `-Dtest` and per-module `pm-core` runs, `verify -Pcoverage`, `verify -Pintegration-tests -pl pm-core -am` green.
- Sonar: where `runbook_lane resolve` reports `sonar: configured`, the open-finding read at the head is `0`, or each remaining finding's key is selected for dismissal by the operator and transmitted with `sonar_rest transition`; `unknown` for a failed read, never `0`.

- Sequencing note (2026-12-11): the coordinates and the parent this plan expects are parsed but dropped by the landed discovery (`ModuleDiscovery.java:167-219`), and the plugin `componentRefs` are dropped as well (`ModuleDiscovery.java:258-264`). Settled (grilling 2026-12-11, operator, Q2): PLAN-AR-12 widens `DiscoveredModuleFacts` with `coordinates`, `parent` and `componentRefs` and carries them into the fact; the resolvers read them from the `DiscoveredModuleFacts` of `WorkspaceDiscoveryContext`. The edge to PLAN-AR-12 is declared under Dependencies and Sequencing. Re-read at the outline. (predecessor landing analysis, 2026-12-11, `.plan/archived-orchestrators/pm-mcp-core-m2-m4-v2/landings/PLAN-V2-14.md`).

## Claim Labels

- OBSERVED: the specification permits eight resolvers (`doc/specification/domain-extensions/01-four-axis-architecture.adoc:45-49`), takes the `maven` and `gradle` edges from the discovery job output and the `npm` and `pyproject` edges from the descriptors' declared dependencies, and states no Python import join (`:82`; `03-module-discovery.adoc:56`). **Update 2026-12-14 (cleanup, re-grounded at `a6fe02b0`):** the eight resolver ids and the Axis C text are at `01-four-axis-architecture.adoc:54` and `03-module-discovery.adoc:50`; the content holds.
  - verdict: corroborated | checked_at: a6fe02b01cd5c025834af9541fcd2f20444dba99 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: eight resolvers and Axis C text at 01-four-axis-architecture.adoc:54 and 03-module-discovery.adoc:50; cited lines moved, content holds
- OBSERVED: none of the eight classes exists in `pm-*/src/main` at `820d9a5c`; `EdgeDerivationAxis` itself is built by PLAN-AR-01.
  - verdict: corroborated | checked_at: a6fe02b01cd5c025834af9541fcd2f20444dba99 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: no eight EdgeResolver classes in pm-*/src/main; EdgeDerivationAxis.java:21-27 says they are PLAN-AR-06's
- OBSERVED: the module discovery fact stores a discovery job's output as `job_facts` keyed by template name, each `{job_id, value}` with `value` an untyped object (`pm-core/src/main/resources/de/planmarshall/core/store/fact-module-discovery.schema.json`); `DiscoveredModuleFacts` carries `declaredDependencies` (`pm-core/src/main/java/de/planmarshall/core/domain/DiscoveredModuleFacts.java`) and has no field for a module's own coordinates. **Update 2026-12-13 (cleanup, re-grounded at `1a46e55e`):** the `module_discovery` fact now carries each module's own `coordinates` (a map per build system), `parent`, `componentRefs` and a per-module `descriptorHash` (PLAN-AR-12, #876); the `job_facts` half of this claim still holds, and the claim that `DiscoveredModuleFacts` has no field for the module's own coordinates no longer does.
  - verdict: corroborated | checked_at: a6fe02b01cd5c025834af9541fcd2f20444dba99 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: fact-module-discovery.schema.json:27-39 job_facts; DiscoveredModuleFacts.java:53-56 coordinates, parent, componentRefs, descriptorHash; update holds
- OBSERVED: the watch items EXT-3 (`doc/implementation-watch/domain-extensions.adoc:34`), EXT-4 (`:45`) and EXT-42 (`:393` at `5e1cef34`) state the guards of deliverables 2 and 3; `edge_resolver` output is `facts.edges` of `{from, to, detail}` (`05-recipes-and-extension-points.adoc:163-167`). **Update 2026-12-14 (cleanup, re-grounded at `a6fe02b0`):** EXT-3 is at `doc/implementation-watch/domain-extensions.adoc:33-34`, EXT-4 at `:44-45`, EXT-42 at `:397`; the `edge_resolver` output is at `05-recipes-and-extension-points.adoc:164-167`.
  - verdict: corroborated | checked_at: a6fe02b01cd5c025834af9541fcd2f20444dba99 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: EXT-3 :33-34, EXT-4 :44-45, EXT-42 :397; edge_resolver output 05-recipes-and-extension-points.adoc:164-167
- OBSERVED: `JobStarter` of `core.spi` is the engine port for the job states of a workflow and is no seam of a synchronous resolver; no class of `pm-core` starts a job.
  - verdict: corroborated | checked_at: a6fe02b01cd5c025834af9541fcd2f20444dba99 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: JobStarter.java:29 engine port; JobRunner.java:23-31 implemented by pm-runtime; no pm-core class starts a job
- OBSERVED (re-grounding 2026-12-11): `job_facts.*.value` is a bare object (`fact-module-discovery.schema.json:27-36`) and no main code reads or writes `job_facts`. Settled (grilling pass 6, 2026-12-11, operator): PLAN-AR-13 parses the job output into `DiscoveryJobOutput` and writes it; this plan reads it. **Update 2026-12-14 (analyze of PLAN-AR-13, #896):** `DiscoveryJobOutput` exists now (`core.domain`), the parsers and `DiscoveryJobFacts.write` are in `core.discovery`, and a job is recorded in a module's `job_facts` under `<build system>.<template>` (`maven.modules`, `gradle.modules`), not under the template name alone; a job that never started is recorded under the reserved id `b-0000000000000000`. The compiled Gradle template run once from the root reports the root project only (`landings/PLAN-AR-13.md`, L1-1), so a `gradle` resolver reads `reported: false` for a subproject until the per-project run is settled (PLAN-AR-02 deliverable 6).
  - verdict: corroborated | checked_at: a6fe02b01cd5c025834af9541fcd2f20444dba99 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: DiscoveryJobOutput.java:46; parsers and DiscoveryJobFacts.write :179; recordingKey :135; RESERVED_JOB_ID :74; update holds
- OBSERVED (re-grounding 2026-12-11): matching a Maven dependency coordinate to a reactor module needs the module's own coordinates, which `DiscoveredModuleFacts` does not carry at `5e1cef34` (`DiscoveredModuleFacts.java:41-43`); `PomDescriptorParser` parses them (`:67-68`). PLAN-AR-12 adds them; if they are still absent at the outline, the join stops and reports (R07). **Update 2026-12-13 (cleanup, re-grounded at `1a46e55e`):** PLAN-AR-12 landed (#876): `DiscoveredModuleFacts` carries the module's own coordinates (`coordinate(buildSystem)`), so the join does not stop at the outline; read `parent` as the module whose coordinate equals the child's declared `<parent>` (first match, a cycle is possible), as the landing record of PLAN-AR-12 states.
  - verdict: corroborated | checked_at: a6fe02b01cd5c025834af9541fcd2f20444dba99 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: DiscoveredModuleFacts.java:87 coordinate(buildSystem), :94 parentModule(); ModuleDiscovery.java:779-797 parent mapping; update holds
- Settled (grilling 2026-12-11, operator, Q2): the `markdown` and `documentation` resolvers read the `componentRefs` materialised at discovery time (`03-module-discovery.adoc:41,47`), carried in `DiscoveredModuleFacts` by PLAN-AR-12; they read no document below the workspace root themselves. **Update 2026-12-14 (cleanup, re-grounded at `a6fe02b0`):** the decision's substance holds in code (`DiscoveredModuleFacts.java:48,56` `componentRefs`, `core-discovery.adoc:106-107`), but `03-module-discovery.adoc:41,47` do not state it: that file has 119 lines and no text on materialised component references. The specification does not state it; the plan reads `componentRefs` from `DiscoveredModuleFacts`.
  - verdict: contradicted | checked_at: a6fe02b01cd5c025834af9541fcd2f20444dba99 | by: pm-mcp-core-architecture/cleanup | rescoped: yes | evidence: substance holds in DiscoveredModuleFacts.java:48,56 and core-discovery.adoc:106-107, but 03-module-discovery.adoc:41,47 do not state it (119-line file, no component text); spec claim updated

## Expected Surface

- `pm-core/src/main/java/de/planmarshall/core/domain/EdgeDerivationAxis.java`
- `pm-core/src/main/java/de/planmarshall/core/domain/MavenEdgeResolver.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/domain/GradleEdgeResolver.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/discovery/GradleDiscoveryOutputParser.java` (deliverable 1, the described-root heading only)
- `pm-core/src/test/java/de/planmarshall/core/discovery/GradleDiscoveryOutputParserTest.java` (deliverable 1, the described-root fixture only)
- `pm-core/src/main/java/de/planmarshall/core/domain/NpmEdgeResolver.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/domain/PyprojectEdgeResolver.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/domain/MarkdownCrossRefResolver.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/domain/DocumentationCrossRefResolver.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/domain/LspSymbolEdgeResolver.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/domain/ProjectScriptEdgeResolver.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/domain/WorkspaceDiscoveryContext.java` (widened with the job facts and the `edge_resolver` outputs; built by PLAN-AR-01)
- `pm-core/src/test/java/de/planmarshall/core/domain/BuildSystemEdgeResolversTest.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/domain/CrossRefResolversTest.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/domain/LspAndProjectScriptResolversTest.java` (new)
- `pm-core/src/test/resources/ported/architecture/PROVENANCE.txt` (new)
- `pm-core/doc/developer/core-architecture.adoc` [append]
- `pm-core/doc/adr/core-architecture/NNN-the-resolvers-are-pure-over-discovery-output.adoc` (new; number at outline, R11)
- `doc/specification/domain-extensions/02-merge-algorithms.adoc`
- `doc/specification/domain-extensions/01-four-axis-architecture.adoc`
- `doc/implementation-watch/domain-extensions.adoc`
- `doc/plans/domain-extensions-and-architecture.adoc`
- `doc/Traceability.adoc` [append]
- `pm-core/src/main/java/de/planmarshall/core/architecture/DerivationMerge.java`
- `pm-core/src/main/java/de/planmarshall/core/architecture/PathAttributionMerge.java`
- `pm-core/src/main/java/de/planmarshall/core/architecture/MergeDiagnostics.java`
- `pm-core/src/main/java/de/planmarshall/core/domain/ResolverExecutionResult.java`
- `pm-core/src/test/java/de/planmarshall/core/architecture/DerivationMergeTest.java`
- `pm-core/src/test/java/de/planmarshall/core/architecture/PathAttributionMergeTest.java`

Not surface (R19): `pm-core/src/main/java/de/planmarshall/core/architecture/` (the merges are PLAN-AR-01; deliverable 4 hardens `DerivationMerge`, `PathAttributionMerge` and `MergeDiagnostics`, nothing else there), `pm-core/src/main/java/de/planmarshall/core/discovery/` except the described-root heading of `GradleDiscoveryOutputParser.java` in deliverable 1 (PLAN-V2-14, PLAN-AR-02 and PLAN-AR-12), `pm-core/src/main/java/de/planmarshall/core/domain/DiscoveredModuleFacts.java` (PLAN-AR-12), `pm-core/src/test/java/de/planmarshall/core/architecture/DerivationMergeTest.java` outside deliverable 4 (PLAN-AR-01; it drives `ResolverCall`), `pm-core/src/main/java/de/planmarshall/core/spi/JobStarter.java`, `doc/plans/README.adoc`, `pom.xml`.

## Dependencies and Sequencing

- Depends on: PLAN-AR-01, PLAN-AR-12, PLAN-AR-13
- Waits outside this epic: none. PLAN-V2-14 has landed (#849); the coordinates, parent and component references it dropped arrive through PLAN-AR-12. The assembly (`plan-marshall-mcp`) owns the discovery jobs and the `edge_resolver` job runs (owed outside, R24).
- Sibling plans: PLAN-AR-01 builds `WorkspaceDiscoveryContext` and this plan widens it (it merges the base first); PLAN-AR-02 supplies the resolver enablement binding the dispatch reads; PLAN-AR-08 reads the merged graph the resolvers feed; PLAN-AR-01 and this plan both edit `EdgeDerivationAxis.java` and `02-merge-algorithms.adoc` (the second merges the base first).

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-architecture/plans/PLAN-AR-06-architecture-resolvers.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
