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
- Leftover of PLAN-AR-07 (analysis of 2026-12-15, `landings/PLAN-AR-07.md`): deliverable 4 (L3-1 the narrowing removes a domain with deliverable evidence below the top score, and the tests that cannot fail and the false statement of L2). Its design choice is asked through handle-open before this plan is emitted.
- Owed outside, stated in the guide and the landing message: see Standing Constraints.

## Deliverables

Four deliverables, one commit per concern, in this order; deliverable 4 is a leftover of PLAN-AR-07 placed here under R22 point 3 (operator 2026-12-13) because its files sit in the `core.domain` package and `core-domain.adoc` this plan extends, so a plan on the same location carries it. Each re-reads its points at the head of `main` first and says in the progress note what it found.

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
   - Done when: (a) a narrowing of an over-provisioned detection whose deliverable paths are mixed (ten files of domain A and two of domain B, both domains detected over-provisioned and neither recorded nor always-on) keeps both domains, or the Javadoc of `DomainNarrowing.narrow`, ADR core-domain/005 and `core-domain.adoc` state that a domain with evidence below the top score is removed and why that cannot drop a domain a deliverable needs; today `DomainNarrowing.java:52-56` keeps a domain only when the deliverables' own detection offers it and `DomainDetector.java:83` offers only the top score plus the floor, so B is removed although two deliverable paths are B files; the design choice (keep every domain with deliverable evidence, or keep the top-only rule and say so) is an open operator question carried in the resume anchor and put through handle-open before this plan is emitted; a test with that fixture shows the chosen rule and a matched control with one domain of evidence; (b) the clause `!detected.overProvisioned() && hasEvidence(detected, domainId)` (`DomainNarrowing.java:56`) is pinned by a test that starts from a detection that is not over-provisioned and holds a domain with evidence outside the deliverables, and deleting the clause fails it (every narrowing test today starts from a zero-match or tied detection); (c) a test of the bounded read fails when `readNBytes(DescriptorReader.MAX_BYTES + 1)` at `DomainOverridesReader.java:129` is replaced by `readAllBytes()`, by feeding a stream that fails the test when more than `MAX_BYTES + 1` bytes are requested of it, and not only the length check at `:130`, which the replacement keeps green; (d) the sentence of the Javadoc of `DomainOverrides` (`:34-36`), of ADR core-domain/005 (`:54-58`) and of `core-domain.adoc` that says `isDisabled` is the one member the detector acts on names what `DomainDetector.java:100,102` also applies, the replacement detection globs and the floor (`alwaysOn`), and the `Decisions` row of `core-domain.adoc` (`:15-18`) lists ADR 005. Each code claim fails at the head of main with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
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
