# PLAN-AR-17: The documentation verbs, second round: the linear patterns, the section id, the confinement verdict and the formatter grammar

epic: pm-mcp-core-architecture
workstream: WS-02-build-map-and-domain-verbs
lane: runbook
package: domain-extensions-and-architecture (task of the documentation verbs; PLAN-AR-08 closes the package, so this plan does not touch the package row of `doc/plans/README.adoc`)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-AR-17-documentation-verbs-second-leftovers.md` and is queued as one row file in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-architecture/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R01, R02, R05, R06, R07, R08, R10, R11, R14, R19, R20, R23, R24. R12 only if a deliverable needs a log record (none expected).

Plan parameters:

- R06 developer documentation: `pm-core/doc/developer/core-domain.adoc` (exists, extended); ADR directory `pm-core/doc/adr/core-domain/` (next free number at outline time, R11; ADR 006 is extended where it holds the decision).
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `javadoc`, `junit-core`, `cui-testing` and `ref-asciidoc`; say in the first progress note which you read.
- **Verify first.** Every code claim below was read at the merge commit of PLAN-AR-16 (`02f83ff4f`, #993); re-read each point at the head of `main` before you scope on it, and say in the progress note what you found.

## Objective

Close the defects the three-layer reading of the landing of PLAN-AR-16 (`landings/PLAN-AR-16.md`) found in the documentation verbs of `core.domain.documentation` and `DomainNarrowing`, which that plan's own Done-whens say it fixed: two patterns of the link checker still backtrack quadratically on a line of the 1 MiB bound, the section id does not follow the algorithm its own ADR states, every canonicalisation failure is reported as a target outside the roots, and the formatter's blank-line rule uses a delimiter grammar of its own so that a clean file changes. The plan also settles the one spec inconsistency of AR-16 (an `xref` into the sibling checkout stays an error) and the tests and conformance deviations the reading named.

## Provenance

- `landings/PLAN-AR-16.md` of this epic (the drain of 2026-12-16, PR #993, merge `02f83ff4f`), three-layer analysis by one read-only leaf; every `checked` point below was re-read by the orchestrator at the merge commit. Majors and minors of the landing that this plan does not take stay in that record.
- Staged by the orchestrator under standing rule R22 point 3 (revision s3: no staged plan holds `core.domain.documentation`, so one specialised leftover plan; none asked). Five deliverables, the cap of a plan staged from scratch.

## Deliverables

Five deliverables, one commit per concern, in this order. Each re-reads its points at the head of `main` first and says in the progress note what it found.

1. **The anchor patterns are linear (tests first, R10).**
   - Done when: (a) `EXPLICIT_ANCHOR_MACRO` (`anchor:([^\[\s]+)\[`, `AsciidocLinkChecker.java:82`, used at `:567`) and `HTML_TAG` (`<[^>]+>`, `:84`, used by `sectionId` at `:639`) are replaced by scans that are linear in the line length, as the new macro scanner is (`nextOpenPositions`, `:352-363`); a test feeds each a line of the 1 MiB bound (a run of `anchor:` for the first, a heading `== ` followed by a run of `<` for the second) under `assertTimeoutPreemptively` and asserts a sentinel finding or anchor that must be produced, so a skipped scan cannot pass; (b) the same two tests fail at the head with the quadratic pattern (a failing run id, which names the line length and the elapsed time); (c) ADR core-domain/006 and `core-domain.adoc` say every pattern of the checker is linear, not only the macro scanner. Done-when (a) and (b) are NEW behaviour at the head: the quadratic patterns are read at `:82,:84,:567,:639`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The section id follows the algorithm the ADR states, and the attributes that change it are named (tests first, R10; verify first).**
   - Done when: (a) the id of a heading is decided against a recorded fixture, not from memory: the plan records the output of a real Asciidoctor run for the titles `_private fields`, `a__b`, `Foo_ Bar`, `Pre-1.0 Notes`, `Three-Layer Analysis` and one title with a trailing separator as fixture data (the run is the operator's tool, or the plan states in the progress note that no run was possible and pins the ADR to the code instead), and `sectionId` (`AsciidocLinkChecker.java:638-646`) is made to agree with it: today the prefix `_` is added only when absent (`:645`) where ADR core-domain/006 says "prefixed with `_`", every run of `_` is squeezed (`:641`) where Asciidoctor keeps an underscore it did not translate, and every trailing `_` is removed (`:642-644`) where the ADR says a trailing separator; where the code is right the ADR sentence is corrected instead, and the choice is stated per case; (b) the document attributes `idprefix`, `idseparator` and `sectids` are either read (`extractAnchors` reads no `:name:` line today, `:545-561`) or named in ADR 006 as outside the verb's scope with the effect (a false anchor error for a document that sets `:idseparator: -`); an id derived from a title with an attribute reference (`== The {product} guide`) is the same; (c) a new `AsciidocLinkCheckerTest` case per title above fails at the head where the code disagrees with the fixture. Each code claim fails at the head with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
3. **A target outside the roots is a refused probe, not any canonicalisation failure; an `xref` into the sibling checkout is a warning too (tests first, R10).**
   - Done when: (a) `resolve` (`AsciidocLinkChecker.java:488-501`) treats `Reason.CANONICALIZATION_FAILED` as outside the roots only where the failure is a refused probe (the denied or escaping spelling), and a name too long, a path through a regular file (`link:README.md/x[]`) and a symlink loop stay a missing target inside the roots, ERROR `asciidoc.target`, as the spec of AR-16 1(f) states; the reasons `PathConfinement` returns are read at the outline and, where it cannot tell a refused probe from another I/O failure, the confinement result is widened with a typed member (`pm-core` owns both classes), not guessed at here; (b) the test at `AsciidocLinkCheckerTest.java:432-452` asserts the rule key and the severity of each of the three cases above and of the refused probe; (c) a file target of `xref:` and of the `<<file.adoc#id>>` form that the confinement refuses is the WARNING `asciidoc.target-outside-roots` as well, never opened and its anchor not checked, because the premise of AR-16 1(f) (228 documents link into the sibling documentation) holds for them equally (`:264-268` answers ERROR `asciidoc.xref` for such a target today); a test pins both forms; (d) ADR 006, the verb table of `01-four-axis-architecture.adoc` and `core-domain.adoc` state the rule once. Done-when (c) is a decision of the orchestrator at confidence 72, a reversible extension of the rule the operator already accepted; the operator may reverse it before the plan is emitted or through the mailbox once it runs.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
4. **The formatter uses the one delimiter grammar and does not change a clean file (tests first, R10).**
   - Done when: (a) the blank-line rule of `AsciidocFormatter` (`startsBlock`, `isBlockDelimiter`, `:254-287`) takes its delimiter grammar from `BlockTracker`, so a paragraph line followed by an indented run of four or more `-`, `.`, `+` or `/` gets no blank line (the indented run is a literal paragraph, `BlockTracker.opens` `:86-91`), and the second tracker (`CompoundBlocks`, `:367-422`) and its duplicate `runLength` are folded into it where they can be; (b) `isParagraph` (`:243-252`) does not class a table cell line before the closing `|===`, a description-list term line (`Term::`) before a list, or a block macro or conditional line (`image::x.png[]`, `include::p.adoc[]`, `ifdef::x[]`) before a block or a list as a paragraph that needs a blank line; each case is a line of `clean.adoc` (or a new fixture beside it) that `format` leaves unchanged and `check` reports no `format.blank-line` for, and the test fails at the head for each; (c) the `BlockTracker` Javadoc names the blocks right (`----` is a listing block, `....` a literal block) and a line of four backticks does not open a fence (`:80-85`), pinned by a test; (d) `format` applied to the output of `format` of every fixture of the verb yields no change and no finding (idempotence, one parameterised test over the fixtures); (e) the trailing-whitespace test of the `////` and `++++` blocks (`trailingWhitespaceInCommentAndPassthroughBlocksIsStripped`) is re-read against the specification of the formatter: passthrough content is verbatim, so the strip is either removed or the specification and ADR 006 say the formatter changes passthrough content and why. Each code claim fails at the head with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
5. **The tests that cannot fail and the conformance deviations of the landing (tests first, R10).**
   - Done when: (a) the external-URL test (`AsciidocLinkCheckerTest.java:338-364`) no longer scans the source text of one class for fixed names: it asserts the behaviour (a document with external URLs yields no finding and the checker is handed no network seam), or it is replaced by a reference to the outbound-call guard that already covers `pm-core` (`OutboundCallsArchTest`'s set is read at the outline), and the hardcoded finding count `size() == 6` over the shared fixture is replaced by the findings the test names; (b) `Resolution` (`AsciidocLinkChecker.java:124`) carries `@Nullable Path` and not an `Optional` record component, and `AnchorLookup.failure` (`:135`) carries no empty string as "absent" (CLAUDE.md: `Optional` is a return type only); (c) the relative script path branch (`AsciidoctorInvocation.java:77-79`) and the `InvalidPathException` branch (`:86-87`) each have a test that fails when the branch is removed; (d) `DomainNarrowing.rowsFor` (`DomainNarrowing.java:96-109`) keeps the `ALWAYS_ON` row of a domain that is on the floor and kept on narrative or glob evidence (the third branch returns only the `matched()` rows, which drops it), and a recorded row with a count above 0 is not duplicated by `:67-68`; a test per case fails at the head. Each code claim fails at the head with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer

## Standing Constraints

- Not taken here, kept in `landings/PLAN-AR-16.md`: the `include::` matched anywhere in a line and the macro target not bounded by whitespace (the base regexes had the same limit), the header author and revision attributes missing from the built-in set (not shown by reading), the finding's `file` not sanitised, the second `StreamOpener` declaration, the documented TOCTOU of the bounded read, and the lane report's overstated claims.
- Owed outside (R24), to `plan-marshall/plan-marshall-mcp`: unchanged from PLAN-AR-16 (the primitive registration of the three verbs, the confined job that writes the plan worktree for `asciidoc.format`, the job run of `asciidoc.validate`, and the start of `argv[0]` after the digest check).
- Out of scope: `pm-runtime`, the `asciidoc.validate` job runner, and Asciidoctor behaviour beyond the section id, the intrinsic attributes and the delimiter grammar named above.
- Operator decisions owed (R07): none. Settled by the orchestrator: deliverable 3(c) at confidence 72 (reversible).
- ADR rule (R11): ADR core-domain/006 is extended where it holds the decision; a new record only for a new decision, numbered at outline against `origin/main`.
- No dependency or plugin is added; `pom.xml` is not edited; no new hand-written test double.
- Build: `verify -Ppre-commit` (rewrites reviewed and committed), targeted `-Dtest` and per-module `pm-core` runs, `verify -Pcoverage`, `verify -Pintegration-tests -pl pm-core -am` green.
- Sonar: where `runbook_lane resolve` reports `sonar: configured`, the open-finding read at the head is `0`, or each remaining finding's key is selected for dismissal by the operator and transmitted with `sonar_rest transition`; `unknown` for a failed read, never `0`.

## Claim Labels

- OBSERVED: `EXPLICIT_ANCHOR_MACRO` and `HTML_TAG` are unanchored scans of `anchor:([^\[\s]+)\[` and `<[^>]+>` applied to every non-block line of the checked document and of every anchor target (`AsciidocLinkChecker.java:82,84,567,639`), so a line of the 1 MiB bound made of repeated `anchor:` or of `<` costs a number of steps quadratic in its length.
  - verdict: corroborated | checked_at: 02f83ff4fea85f88dc3062393dd8752246b6a951 | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: patterns and uses read at AsciidocLinkChecker.java:82,84,567,639 at 02f83ff4f
- OBSERVED: `sectionId` prefixes `_` only when absent, squeezes every run of `_` and strips every trailing `_` (`AsciidocLinkChecker.java:638-646`), while ADR core-domain/006 states the prefix, the translation and a trailing separator.
  - verdict: corroborated | checked_at: 02f83ff4fea85f88dc3062393dd8752246b6a951 | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: sectionId read at AsciidocLinkChecker.java:638-646 at 02f83ff4f
- OBSERVED: `resolve` reports `OUTSIDE_WORKSPACE` and `CANONICALIZATION_FAILED` alike as outside the roots (`AsciidocLinkChecker.java:488-501`), and the formatter's `startsBlock` strips the line before `isBlockDelimiter` (`AsciidocFormatter.java:254-259`), which the `BlockTracker` grammar does not.
  - verdict: corroborated | checked_at: 02f83ff4fea85f88dc3062393dd8752246b6a951 | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: resolve read at :488-501 and startsBlock at AsciidocFormatter.java:254-259 at 02f83ff4f
- HYPOTHESIS: the JDK maps a name too long, a path through a regular file and a symlink loop to a plain `FileSystemException`, which `PathConfinement.canonicalize` reports as `CANONICALIZATION_FAILED` — confirm or refute by a test run in `PathConfinementTest` and at `PathConfinement` § `canonicalize` (verify-at-outline).
- HYPOTHESIS: Asciidoctor keeps an underscore it did not translate and prefixes `_` always (`Section#generate_id`) — confirm or refute by the recorded real run of deliverable 2(a) (verify-at-outline); the claim is from memory of the Ruby source, which is not in the tree.
- Settled (orchestrator, 2026-12-16, 72): an `xref` and a `<<file#id>>` into a target the confinement refuses is the same warning as `link:` (deliverable 3(c)).

## Expected Surface

- `pm-core/src/main/java/de/planmarshall/core/domain/documentation/AsciidocLinkChecker.java`
- `pm-core/src/main/java/de/planmarshall/core/domain/documentation/AsciidocFormatter.java`
- `pm-core/src/main/java/de/planmarshall/core/domain/documentation/BlockTracker.java`
- `pm-core/src/main/java/de/planmarshall/core/domain/DomainNarrowing.java`
- `pm-core/src/main/java/de/planmarshall/core/store/PathConfinement.java` [append]
- `pm-core/src/test/java/de/planmarshall/core/store/PathConfinementTest.java` [append]
- `pm-core/src/test/java/de/planmarshall/core/domain/documentation/AsciidocLinkCheckerTest.java`
- `pm-core/src/test/java/de/planmarshall/core/domain/documentation/AsciidocFormatterTest.java`
- `pm-core/src/test/java/de/planmarshall/core/domain/documentation/AsciidoctorInvocationTest.java` [append]
- `pm-core/src/test/java/de/planmarshall/core/domain/DomainNarrowingTest.java` [append]
- `pm-core/src/test/resources/asciidoc/format/clean.adoc`
- `pm-core/doc/adr/core-domain/006-the-documentation-verbs-and-their-finding-shape.adoc`
- `pm-core/doc/developer/core-domain.adoc` [append]
- `doc/specification/domain-extensions/01-four-axis-architecture.adoc` [append]
- `doc/implementation-watch/domain-extensions.adoc` [append]
- `doc/Traceability.adoc` [append]

Fixture documents and expected outputs live below `pm-core/src/test/resources/asciidoc/` and are written for the test (R19 allows a new fixture file beside its test). The two `PathConfinement` entries (`core.store`) are touched only where deliverable 3(a) widens the result.

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic: none (R23).
- Sibling plans: PLAN-AR-16 has landed (#993). PLAN-AR-08 (running) appends to `doc/Traceability.adoc` and `doc/implementation-watch/domain-extensions.adoc`, as does deliverable 5's documentation: appends on both sides. PLAN-AR-15 appends to `core-domain.adoc`: an append on both sides.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-architecture/plans/PLAN-AR-17-documentation-verbs-second-leftovers.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
