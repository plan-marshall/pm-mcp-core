# PLAN-AR-03: The documentation domain verbs asciidoc.verify-links, asciidoc.format and the asciidoctor diagnostics

epic: pm-mcp-core-architecture
workstream: WS-02-build-map-and-domain-verbs
lane: runbook
package: domain-extensions-and-architecture (task 6)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-AR-03-documentation-domain-verbs.md` and is queued as one row file in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-architecture/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R01, R02, R05, R06, R07, R08, R10, R11, R13, R19, R20. R12 only if a deliverable needs a log record (none expected).

Plan parameters:

- R06 developer documentation: `pm-core/doc/developer/core-domain.adoc` (exists, extended); ADR directory `pm-core/doc/adr/core-domain/` (next free number at outline time, R11; at `5e1cef34` the next free is 004, which PLAN-AR-01 and PLAN-AR-07 also want, so never assume one).
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `javadoc`, `junit-core` and `cui-testing`; say in the first progress note which you read.

## Objective

Build the in-repository share of the three compiled verbs of the `documentation` domain: `asciidoc.verify-links` and `asciidoc.format` as compiled checkers, and the parts of `asciidoc.validate` (the argument vector of the enrolled `asciidoctor`, the parser of its diagnostics, the `failed_unparsed` and `capability_missing` outcomes). Findings carry `file`, `line`, `severity`, `rule`, `message`. A verb behind an unavailable host tool reports that and never a synthetic pass. The tone and content review is a role task and the registration of the verbs and the job execution belong to the assembly.

## Provenance

- PLAN-V2-61 D1 (`asciidoc.verify-links`): deliverable 1.
- PLAN-V2-61 D2 (`asciidoc.format`): deliverable 2.
- PLAN-V2-61 D3 (`asciidoc.validate`'s parts): deliverable 3.
- PLAN-V2-61 D4 (documentation): folded into deliverables 1 to 3 (R06); not a deliverable.
- Package task 6 of `domain-extensions-and-architecture`; PM-WATCH-EXT-37 (a missing or silent `asciidoctor` is never a clean document) is covered by deliverable 3.
- Leftover of PLAN-AR-07 (analysis of 2026-12-15, `landings/PLAN-AR-07.md`): deliverable 4 (L3-1 the narrowing removes a domain with deliverable evidence below the top score, and the tests that cannot fail and the false statement of L2). Its design choice is decided (handle-open, 2026-12-15).
- Leftover of PLAN-AR-06 (analysis of 2026-12-15, `landings/PLAN-AR-06.md`): deliverable 5 (L3 the unbounded document reads, the unsanitised script and document text, the underscore slug, the root-module edge, the `reported: false` carrier, and the read errors that pose as clean scans) and deliverable 6 (L1 and L2 the lost normative text of `02-merge-algorithms.adoc`, the claims the code does not make, the missing ADR of the merge decisions, and the tests that cannot fail). Its design choices are decided in the deliverables (orchestrator, 2026-12-15, confidence 75 to 85).
- Owed outside, stated in the guide and the landing message: see Standing Constraints.

## Deliverables

Six deliverables, one commit per concern, in this order; deliverable 4 is a leftover of PLAN-AR-07 and deliverables 5 and 6 are leftovers of PLAN-AR-06, placed here under R22 point 3 (operator 2026-12-13) because their files sit in the `core.domain` package and `core-domain.adoc` this plan extends, so a plan on the same location carries them. Each re-reads its points at the head of `main` first and says in the progress note what it found.

1. **`asciidoc.verify-links` (compiled, line-based, no job; tests first, R10).** Reports four defect classes with the finding shape of the verb: an `xref:` or `<<id>>` whose target document does not exist or whose anchor is not defined there (explicit `[#id]`, `[[id]]`, and the section ids `asciidoctor` derives with its default prefix and separator `_`); a `link:`, `image::` or `include::` target that does not exist inside the project root (the path check goes through the existing `PathConfinement`, never a second check); an attribute reference `{name}` the document neither defines (`:name:`) nor receives as a built-in attribute. External `http` and `https` targets are never fetched. The shape of the verb's finding (a small value of the five members, or a mapping to `ContentViolation` or `Finding`) and the package of the verbs are decided in an ADR written with this deliverable.
   - Done when: each of the four defect classes is reported with file, line, severity and rule against its fixture; a clean document gives no finding (matched control); an external URL is never opened (a test with a target that would fail if fetched). Each fails at `820d9a5c` (no checker) with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **`asciidoc.format` (compiled house rules; tests first, R10).** The closed list: no trailing whitespace; exactly one newline at the end of a file; a blank line between a paragraph and a following list, table or delimited block; no tab indentation outside literal blocks. A pure function from text to formatted text, and every changed line a finding with rule `format.<rule>`. With `check` it writes nothing and reports.
   - Done when: each of the four rules reports its changed lines with rule `format.<rule>` against a fixture and the formatted text of a clean file is unchanged; the `check` form returns findings and no formatted text is written. Each fails at `820d9a5c` with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **The parts of `asciidoc.validate`, and the documentation of the three verbs (tests first, R10).** The argument vector per file (`asciidoctor -v --failure-level=WARN -o /dev/null <file>`), started through the enrolled Ruby interpreter with its absolute path and SHA-256 digest and never through the shebang; the parser of the `stderr` forms `asciidoctor: WARNING|ERROR: <file>: line <n>: <message>` into findings with rule `asciidoctor`, and the same form without `line <n>` into a finding without a line; a non-zero exit without a parsable line is `failed_unparsed`, never a pass; with `asciidoctor` or its interpreter not enrolled the outcome is `capability_missing` with a `detail` naming the enrolment command of the specification (`pm-operator project add` with the host tool `asciidoctor` and its Ruby interpreter), while the two compiled verbs still run. Documentation inside this deliverable (R06, R05): the guide section for the three verbs, the ADR of deliverable 1 and the closed finding shape, the condense of `01-four-axis-architecture.adoc` § Documentation Domain Verbs, the amendment or deletion of PM-WATCH-EXT-37 where covered, and the Traceability rows of PM-EXT-1.
   - Done when: each diagnostic form (`WARNING` and `ERROR`, with and without `line <n>`) yields the finding with file, line and severity; a non-zero exit without a parsable line is `failed_unparsed`; without the enrolment the outcome is `capability_missing` naming the command while `verify-links` and `format` still report on the same file; the vector starts with the enrolled interpreter; a clean document under an enrolled tool ends without findings (matched control, fed an empty `stderr` and exit 0 as fixture output, never a real `asciidoctor` run, so no test depends on the host). Each fails at `820d9a5c` with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
4. **The narrowing keeps a domain a deliverable needs, and its clauses and its bounded read are pinned by tests that can fail (leftover of PLAN-AR-07, L3-1 and L2; tests first, R10)**
   - Done when: (a) a narrowing of an over-provisioned detection whose deliverable paths are mixed (ten files of domain A and two of domain B, both domains detected over-provisioned and neither recorded nor always-on) keeps both domains, because a domain with at least one deliverable path that matches it is a domain a deliverable needs (decided by the orchestrator through handle-open on 2026-12-15, confidence 78: the narrowing exists to remove a domain no deliverable needs, the over-provisioning of a zero-match or tied detection, and never one with evidence; the specification is silent on a domain below the top score, `01-planning-phases-1-2.adoc:413`, and the tie rule of the detector stays as it is); today `DomainNarrowing.java:52-56` keeps a domain only when the deliverables' own detection offers it and `DomainDetector.java:83` offers only the top score plus the floor, so B is removed although two deliverable paths are B files; the narrowing keeps a domain when the deliverable paths match it, whether or not the detector offers it, and the provenance rows of a retained domain are the deliverable evidence of that domain (L3-3 of the AR-07 landing); a test with that fixture shows the rule and a matched control with one domain of evidence, and the Javadoc of `DomainNarrowing.narrow`, ADR core-domain/005 and `core-domain.adoc` state it; (b) the clause `!detected.overProvisioned() && hasEvidence(detected, domainId)` (`DomainNarrowing.java:56`) is pinned by a test that starts from a detection that is not over-provisioned and holds a domain with evidence outside the deliverables, and deleting the clause fails it (every narrowing test today starts from a zero-match or tied detection); (c) a test of the bounded read fails when `readNBytes(DescriptorReader.MAX_BYTES + 1)` at `DomainOverridesReader.java:129` is replaced by `readAllBytes()`, by feeding a stream that fails the test when more than `MAX_BYTES + 1` bytes are requested of it, and not only the length check at `:130`, which the replacement keeps green; (d) the sentence of the Javadoc of `DomainOverrides` (`:34-36`), of ADR core-domain/005 (`:54-58`) and of `core-domain.adoc` that says `isDisabled` is the one member the detector acts on names what `DomainDetector.java:100,102` also applies, the replacement detection globs and the floor (`alwaysOn`), and the `Decisions` row of `core-domain.adoc` (`:15-18`) lists ADR 005. Each code claim fails at the head of main with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
5. **The cross-reference, script and build-system resolvers read bounded, say what they could not read and keep script and document text out of the notes (leftover of PLAN-AR-06, L1 and L3; tests first, R10)**
   - Done when: (a) the document reads of the cross-reference resolvers are bounded: `CrossRefDocuments.java:254` (every corpus document) and `:336` (an anchor target) call `Files.readString`, so a large markdown file is read whole and an `OutOfMemoryError` is an `Error` the merge's `RuntimeException` handler does not catch; both go through one confined, size-bounded read (`BoundedDocumentRead`, new in `core.domain`, which `core.discovery` already imports, because `ConfinedFiles.readBounded` is package-private to `core.discovery` and `core.domain` may not import it) with a limit of 1 MiB stated in the ADR (decided by the orchestrator, confidence 75); a document over the limit is skipped with one bounded note naming it and is never read whole; a test with a file one byte over the limit fails under `Files.readString`; (b) a read error is reported as one, not as a different fact: an unreadable or non-UTF-8 anchor target (`CrossRefDocuments.java:338`, `catch (IOException _)` returns an empty anchor set) is reported as unreadable and not as `anchor does not resolve`, and a repository root that is not a directory, and a documentation module directory that escapes the root or is missing (`:130`, `:155-158`), answer `NOT_RUN` with a reason and not `RAN` with zero edges, because a clean scan of a workspace nobody could read is the failure the resolver contract names; (c) every text a resolver takes from outside enters its notes and its `diagnosticMessage` only through one sanitiser: a script's `status` string, its undeclared member names and its `scriptId` (`ProjectScriptEdgeResolver.java:76,145,155,206`), a link token, an `IOException` message that can carry an absolute path, and the edge detail (`CrossRefDocuments.java:256,297-326`); the sanitiser (`DiagnosticText`, new in `core.domain`, because `core.domain` may not import `core.architecture`; `MergeDiagnostics` delegates to it and the merge keeps its own call, so the architecture package imports the domain package as the rule requires; decided, confidence 85) makes the text single-line, strips the `Cc` characters and the line separators `U+0085`, `U+2028`, `U+2029` and the format characters `Cf` (bidirectional overrides `U+202A` to `U+202E`, `U+2066` to `U+2069`), bounds it to 200 characters without cutting a surrogate pair, and a test with a script status `x\nmerge: dropped edge (a -> b)` yields one line that does not begin with `merge: `, a link token of ten thousand characters is bounded, and a `NUL` in a link target (`CrossRefDocuments.java:294`, `Path.resolve` throws `InvalidPathException`) drops that one reference with a note and keeps every other edge of the corpus; (d) the heading slug keeps the underscore: `CrossRefDocuments.java:569` strips `_` before the slug is built, whereas GitHub's slug keeps it (the deleted guard of `PM-WATCH-EXT-3` said strip `[^\w\s-]`, and `\w` includes `_`), so `## manage_status` is reached by `#manage_status` and still by `#managestatus`; a test with an underscore heading fails today (the link is dropped and the target joins `droppedAnchorTargets`); (e) `moduleOf` (`CrossRefDocuments.java:368`) with a root module whose path is `.` never returns empty, so a reference into an undiscovered plugin bundle becomes an edge to the root module and the merge never drops it, against the Javadoc at `:356`; a test whose context holds a root module shows the unknown-module drop (`unknownModuleIsDroppedByTheMerge` uses a context with no root module); (f) a module the job output did not report is read as unknown: `DiscoveryJobFacts.java:51-56,241` records it as `ran` with `reported: false` and no dependency, but `DiscoveryJobOutput` and the context type `Map<String, Map<String, DiscoveryJobOutput>>` (`WorkspaceDiscoveryContext.java:35`) carry no such flag and no class of `core.domain` reads one, so a Gradle subproject after a root-only run (`landings/PLAN-AR-13.md`, L1-1) is `RAN` with zero edges at `BuildSystemEdgeResolvers.java:53`; `DiscoveryJobOutput` carries `reported` (decided by the orchestrator, confidence 75: the resolver is the consumer the fact names, and a carrier in the value is honest where an assembly rule that omits the entry is documented nowhere), a module with `reported: false` is treated as an absent entry (`NOT_RUN`/`ABSENT`), a test of a Gradle root-only run shows it, and the bare `modules` fallback of `WorkspaceDiscoveryContext.discoveryOutput` (`:90`), which lets a Maven output be read as Gradle's although the stored fact always uses the qualified key, is removed, and a builder that omits `jobFacts` or `edgeResolverJobs` gives empty maps and not a `NullPointerException` (`:65`). Each claim fails at the head of main with a failing run id
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
6. **The specification, the ADRs and the tests of the resolvers and merges say what the code does, and the tests can fail (leftover of PLAN-AR-06, L1 and L2; tests first, R10)**
   - Done when: (a) `02-merge-algorithms.adoc` states again what its two merge sections lost when deliverable 3 of PLAN-AR-06 condensed them into one paragraph each (`:20`, `:31`; the condense named the resolver text, not the merge rules): the claim validity filters of the path attribution merge (a blank or root prefix, an absolute prefix with a leading `/` or a drive letter, and any normalized segment equal to `..` are dropped, a dot-relative prefix is normalized and not dropped, and the deliberate hardening against `plan-marshall`'s `_normalize_prefix`), the refusal of a duplicate attributor id at load and the registration in `attributorId` order, the rule that every map is a `TreeMap` and never `Map.copyOf`, and the type listing of rule 8, each as a rule a reader can check, with the sentence that the Developer Guide holds the signatures; a grep of the specification tree for `drive letter` and `Deliberate hardening` finds the path attribution rule in `02-merge-algorithms.adoc`, and the Developer Guide at `core-architecture.adoc:190` no longer holds the only statement; (b) the claims that the code does not make are corrected: ADR core-architecture/003 says a failed or contract-violating script beside a healthy one is `ERROR`, whereas `ProjectScriptEdgeResolver.java:84-93` answers `ERROR` only when no script succeeds and `RAN` with a note otherwise (pinned by `LspAndProjectScriptResolversTest.java:268`), so the ADR and the deleted `PM-WATCH-EXT-42` text state that rule; `05-recipes-and-extension-points.adoc:164` says the merge drops a malformed edge element, whereas the resolver rejects the whole script on one malformed edge (`ProjectScriptEdgeResolver.java:210-213`) and the null-endpoint path of `RawEdge` is unreachable from this producer; the plan-forward sentences that are now false (`core-domain.adoc:361` 'carries its permits clause from PLAN-AR-06 on', `ResolverCall.java:22`, `DiscoveredModuleFacts.java:35`, ADR core-domain/004 `:40-41,76-78` in its pre-seal wording) say what holds; `build-system-cases.txt:13-14` and `BuildSystemEdgeResolversTest.java:236` call the gradle expectations 'ported' although `PROVENANCE.txt` lists no original module for gradle and the values are derived by hand, so they are relabelled; `discovery-jobs/PROVENANCE.txt:56` states that the described-root fixture is a composite of three per-project recordings of Gradle 8.14.3, not retained, in the legacy heading form that Gradle 9.9.4 no longer prints; (c) the design decisions of deliverable 4 of PLAN-AR-06 have the ADR R06 asks for, one per decision (the named last-resort `RuntimeException` handler, a `null` result is `ERROR`, the status and reason coherence enforced at construction), and ADR core-architecture/002 names the unchecked failure it was silent on; (d) tests that cannot fail are made to fail: `invalidAnchorDropsComponentReferenceEdge` (`CrossRefResolversTest.java:560`) and `queryBeforeAnchorStillValidatesTheAnchor` (`:582`) give the documentation module documents, so the static `componentRefs` edge is never built (`DocumentationCrossRefResolver.java:56`) and `edges().isEmpty()` holds because the document link is dropped, and deleting the `droppedAnchorTargets` clause (`CrossRefDocuments.java:266`) leaves both green, so the fixture is a module with no documents; `refusesIncoherentPairs` (`DerivationMergeTest.java:505`) covers four of the rejected pairs of the coherence table (`ResolverExecutionResult.java:65-71`) and is parameterised over the whole table, so that dropping `&& reason != DISABLED` from the `NOT_RUN` arm fails it; the two `filter(...).allMatch(...)` assertions (`DerivationMergeTest.java:550,553`, and the echo test of `PathAttributionMergeTest`) pass over an empty stream and assert first that the stream is not empty. Each claim of (a) to (d) is a mutation or a grep that fails at the head of main with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

## Standing Constraints

- Out of scope: the primitive registry registration of the three verbs and the job that executes `asciidoc.validate` (the assembly); the tone and content review role; any change to `AsciiDocValidator` (it validates model-submitted AsciiDoc text and is not a link or format checker).
- Owed outside: to `plan-marshall/plan-marshall-mcp` (`pm-mcp-server`): the registration of the three verbs as primitives, the job that writes the plan worktree for `asciidoc.format` and runs `asciidoc.validate` under confinement, and the documentation review role with its documentation vocabulary skills.
- A verb behind an unavailable host tool reports that and never a synthetic pass (Core Architectural Invariant 2).
- Operator decisions owed (R07): none. If the package decision of deliverable 1 (a new sub-package or `core.domain`) changes the file set after the outline, ask at refine.
- ADR rule (R11): next free number at outline time, renumbered against `origin/main` before finalize; never assume a number.
- No dependency or plugin is added; `pom.xml` is not edited; format version 1 stays (R13); no new hand-written test double.
- Build: `verify -Ppre-commit` (rewrites reviewed and committed), targeted `-Dtest` and per-module `pm-core` runs, `verify -Pcoverage`, `verify -Pintegration-tests -pl pm-core -am` green.
- Sonar: where `runbook_lane resolve` reports `sonar: configured`, the open-finding read at the head is `0`, or each remaining finding's key is selected for dismissal by the operator and transmitted with `sonar_rest transition`; `unknown` for a failed read, never `0`.

## Claim Labels

- OBSERVED: the verb table is `doc/specification/domain-extensions/01-four-axis-architecture.adoc:101-128` (`asciidoc.validate` `:113-115`, `verify-links` `:117-119`, `format` `:121-123`); the enrolment command it names is `pm-operator project add` (`:115`). **Update 2026-12-14 (cleanup, re-grounded at `a6fe02b0`):** the verb table is now `01-four-axis-architecture.adoc:83-96` (`asciidoc.validate` `:85`, `verify-links` `:89`, `format` `:93`) and `pm-operator project add` is named in the `capability_missing` text at `:87`; the verbs are unchanged.
  - verdict: corroborated | checked_at: a6fe02b01cd5c025834af9541fcd2f20444dba99 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: verb table now 01-four-axis-architecture.adoc:83-96; table and verbs hold
- OBSERVED: `ProjectEnrolment` knows the host tool kind `ASCIIDOCTOR` (`pm-core/src/main/java/de/planmarshall/core/store/ProjectEnrolment.java:222`); `AsciiDocValidator` holds only blank, control character, unclosed block, title and section-level rules (`pm-core/src/main/java/de/planmarshall/core/spi/validation/AsciiDocValidator.java`, rule constants from `:34`).
  - verdict: corroborated | checked_at: a6fe02b01cd5c025834af9541fcd2f20444dba99 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: ProjectEnrolment.java:222 ASCIIDOCTOR; AsciiDocValidator.java:34-49 holds only the six listed rules
- OBSERVED: no link checker, no formatter and no `capability_missing` outcome exist in `pm-*/src/main` (search at `820d9a5c`); `PathConfinement.confine(WorkspaceRoots, String)` exists (`pm-core/src/main/java/de/planmarshall/core/store/PathConfinement.java:84`).
  - verdict: corroborated | checked_at: a6fe02b01cd5c025834af9541fcd2f20444dba99 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: no link checker, formatter or capability_missing outcome in pm-*/src/main; PathConfinement.java:84 confine exists
- OBSERVED: `core.domain` holds the descriptor, Axes A and B and no verb implementation; `ContentViolation(ruleKey, line, message)` (`core/spi/validation/ContentViolation.java:23`) and `Finding` (`core/findings/Finding.java:81`) are the existing shapes a verb finding may map to.
  - verdict: corroborated | checked_at: a6fe02b01cd5c025834af9541fcd2f20444dba99 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: core.domain has no documentation verb; ContentViolation.java:23 and Finding.java:81 exist
- Settled (grilling 2026-12-11, over 70 %): the verbs live in the new sub-package `de.planmarshall.core.domain.documentation` with its own `package-info.java`, recorded in the ADR of deliverable 1. `pm-core` starts no process: it builds the argument vector and parses the diagnostics; the confined job run is the assembly's (`SubprocessJobRunner` of `pm-runtime`). No dependency is added (AsciidoctorJ would need the operator's word).
  - verdict: corroborated | checked_at: a6fe02b01cd5c025834af9541fcd2f20444dba99 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: no core.domain.documentation package; SubprocessJobRunner in pm-runtime; no asciidoctorj in any pom
- OBSERVED (re-grounding 2026-12-11): no closed type holds `capability_missing` (`PrimitiveOutcome` and `OutcomeReason` of `core.spi` are interfaces each primitive implements with its own enum; `failed_unparsed` exists only as a job fate, `JobRecord.java:218`). Settled (grilling 2026-12-11, over 70 %): `DocumentVerbOutcome` is the verbs' own closed outcome with `capability_missing` and `failed_unparsed`; findings are the new five-member `DocumentFinding`, not `Finding`, which has no rule member (`Finding.java:101-103`).
  - verdict: corroborated | checked_at: a6fe02b01cd5c025834af9541fcd2f20444dba99 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: PrimitiveOutcome.java:21, OutcomeReason.java:29 interfaces; JobRecord.java:218 fate; Finding.java:81-120 no rule member; no DocumentVerbOutcome

## Expected Surface

- `pm-core/src/main/java/de/planmarshall/core/domain/documentation/package-info.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/domain/documentation/AsciidocLinkChecker.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/domain/documentation/AsciidocFormatter.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/domain/documentation/AsciidoctorInvocation.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/domain/documentation/AsciidoctorDiagnostics.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/domain/documentation/DocumentFinding.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/domain/documentation/DocumentVerbOutcome.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/domain/documentation/AsciidocLinkCheckerTest.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/domain/documentation/AsciidocFormatterTest.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/domain/documentation/AsciidoctorDiagnosticsTest.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/domain/documentation/AsciidoctorInvocationTest.java` (new)
- `pm-core/doc/developer/core-domain.adoc`
- `pm-core/doc/adr/core-domain/NNN-the-documentation-verbs-and-their-finding-shape.adoc` (new; number at outline, R11)
- `doc/specification/domain-extensions/01-four-axis-architecture.adoc`
- `doc/implementation-watch/domain-extensions.adoc`
- `doc/plans/domain-extensions-and-architecture.adoc`
- `doc/Traceability.adoc` [append]
- `pm-core/src/main/java/de/planmarshall/core/domain/DomainNarrowing.java`
- `pm-core/src/test/java/de/planmarshall/core/domain/DomainNarrowingTest.java`
- `pm-core/src/test/java/de/planmarshall/core/domain/DomainOverridesReaderTest.java`
- `pm-core/doc/adr/core-domain/005-the-detector-takes-narrative-matches-as-an-input.adoc`
- `pm-core/src/main/java/de/planmarshall/core/domain/CrossRefDocuments.java`
- `pm-core/src/main/java/de/planmarshall/core/domain/ProjectScriptEdgeResolver.java`
- `pm-core/src/main/java/de/planmarshall/core/domain/BuildSystemEdgeResolvers.java`
- `pm-core/src/main/java/de/planmarshall/core/domain/DiscoveryJobOutput.java`
- `pm-core/src/main/java/de/planmarshall/core/domain/WorkspaceDiscoveryContext.java`
- `pm-core/src/main/java/de/planmarshall/core/domain/DiagnosticText.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/domain/BoundedDocumentRead.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/architecture/MergeDiagnostics.java`
- `pm-core/src/test/java/de/planmarshall/core/domain/CrossRefResolversTest.java`
- `pm-core/src/test/java/de/planmarshall/core/domain/LspAndProjectScriptResolversTest.java`
- `pm-core/src/test/java/de/planmarshall/core/domain/BuildSystemEdgeResolversTest.java`
- `pm-core/src/test/java/de/planmarshall/core/domain/DiagnosticTextTest.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/domain/BoundedDocumentReadTest.java` (new)
- `doc/specification/domain-extensions/02-merge-algorithms.adoc`
- `doc/specification/domain-extensions/05-recipes-and-extension-points.adoc`
- `pm-core/doc/adr/core-architecture/003-the-resolvers-are-pure-over-discovery-output.adoc`
- `pm-core/doc/adr/core-architecture/NNN-the-merges-catch-an-unchecked-failure-and-treat-null-as-an-error.adoc` (new; number at outline, R11)
- `pm-core/doc/adr/core-domain/004-the-edge-derivation-contract-and-its-permits-clause.adoc`
- `pm-core/src/main/java/de/planmarshall/core/domain/ResolverCall.java`
- `pm-core/src/main/java/de/planmarshall/core/domain/DiscoveredModuleFacts.java`
- `pm-core/src/test/resources/ported/architecture/build-system-cases.txt`
- `pm-core/src/test/resources/discovery-jobs/PROVENANCE.txt`
- `pm-core/src/test/java/de/planmarshall/core/architecture/DerivationMergeTest.java`
- `pm-core/src/test/java/de/planmarshall/core/architecture/PathAttributionMergeTest.java`

Fixture documents live below `pm-core/src/test/resources/` and are written for the test (the outline lists each file when it creates it; R19 allows a new fixture file beside its test).

Not surface (R19): `pm-core/src/main/java/de/planmarshall/core/spi/validation/AsciiDocValidator.java`, `pm-workflow/src/main/java/de/planmarshall/workflow/primitive/` (no registration here), `doc/plans/README.adoc`, `pom.xml`.


## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic: none. The ADR directory `pm-core/doc/adr/core-domain/` is shared with PLAN-AR-01; whichever plan merges second renumbers (R11).
- Sibling plans: PLAN-AR-01 appends to `core-domain.adoc` and the `core-domain` ADR directory (different sections); no code file is shared with any sibling.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-architecture/plans/PLAN-AR-03-documentation-domain-verbs.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
