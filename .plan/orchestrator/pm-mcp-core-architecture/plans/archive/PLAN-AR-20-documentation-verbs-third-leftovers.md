# PLAN-AR-20: The documentation verbs, third round: the formatter's last false blank lines, the section id beyond six titles, the confinement messages and the tests that cannot detect

epic: pm-mcp-core-architecture
workstream: WS-02-build-map-and-domain-verbs
lane: runbook
package: domain-extensions-and-architecture (task of the documentation verbs; the package row of `doc/plans/README.adoc` is not touched)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-AR-20-documentation-verbs-third-leftovers.md` and is queued as one row file in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-architecture/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R01, R02, R05, R06, R07, R08, R10, R11, R14, R19, R20, R23, R24. R12 only if a deliverable needs a log record (none expected).

Plan parameters:

- R06 developer documentation: `pm-core/doc/developer/core-domain.adoc` (exists, extended); ADR directory `pm-core/doc/adr/core-domain/` (next free number at outline time, R11; ADR 006 is extended where it holds the decision).
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `javadoc`, `junit-core`, `cui-testing` and `ref-asciidoc`; say in the first progress note which you read.
- **Verify first.** Every code claim below was read at the merge commit of PLAN-AR-17 (`5d89d139f`, #1049); re-read each point at the head of `main` before you scope on it, and say in the progress note what you found. Where a claim is about what Asciidoctor does, **run Asciidoctor** (the operator's installed version, 2.0.26 at the analysis) and record the output as fixture data; a claim about Asciidoctor from memory of its sources is a hypothesis and PLAN-AR-17 showed that two such claims were wrong.

## Objective

Close what the three-layer reading of the landing of PLAN-AR-17 (`landings/PLAN-AR-17.md`) found in the documentation verbs: the formatter still inserts a blank line that detaches an attached block (a list continuation `+` before a delimited block) or splits a table (multi-line cell text before the closing `|===`), so "a clean file is returned unchanged" is still false; the section id is verified against six titles only and differs from Asciidoctor on entity references, inline macros, replacements, an empty title and combining marks; a denied probe inside the roots and an over-long name outside them are reported with a false message or severity; and four tests cannot detect what they are named for.

## Provenance

- `landings/PLAN-AR-17.md` of this epic (the drain of 2026-12-18, PR #1049, merge `5d89d139f`), three-layer analysis by one read-only leaf, which also ran the operator's Asciidoctor 2.0.26 on the fixture titles and on edge titles; the formatter point was re-read by the orchestrator at the merge commit. Points this plan does not take stay in that record.
- Staged by the orchestrator under standing rule R22 point 3 (revision s3): no staged plan holds `core.domain.documentation` (PLAN-AR-17, the leftover plan, has landed), so one specialised leftover plan; none asked. Four deliverables.

## Deliverables

Four deliverables, one commit per concern, in this order. Each re-reads its points at the head of `main` first, captures its failing run at the head where it claims a defect, and says in the progress note what it found.

1. **The formatter inserts no blank line that detaches a block or splits a table, and "a clean file is unchanged" is true for what the tests cover (tests first, R10; PLAN-AR-17 landing L3-1, L3-2, L3-7, L3-8, L3-9, L3-11).**
   - Done when: (a) re-read at the head first: `isParagraph` (`AsciidocFormatter.java:245-251`) classes a line `+` as a paragraph, and `needsBlankLine` (`:234-243`) lets a blank line follow it when the next line starts a block, so `* item`, `+`, `----`, code, `----` gains a blank line after `+` and the attached block detaches (the continuation exemption covers a list item only, `!(continuation && isListItem(nextText))`); a line that is only `+` is never a paragraph, and a test over a list item with a continuation before a listing, a literal, an example and a table block fails at the head, with a matched control that a real paragraph before the same block still gains its blank line; (b) a multi-line table cell (`|foo`, `continued text`, `|===`) gains no blank line before the closing `|===`: the closing delimiter of a table is protected the way the compound blocks' closers are (`closingCompound`), with a test that fails at the head, a matched control for a paragraph before an opening `|===` outside a table, and a control for a nested table; (c) the table-cell grammar is not kept twice: `AsciidocFormatter.isTableCellLine` (`:261-279`, with the literal `"adehlmrsv"` at `:272`) and `BlockTracker.cellStyle`/`isCellPunctuation` (`:158-190`, `:40`) are one definition in `BlockTracker`, the formatter asks it, and no set of cell-style letters is written twice; (d) `BlockTracker.tableSeparatorAttribute` (`:192-202`) reads a quoted separator (`[separator="¦"]`, a multi-character or non-ASCII one) correctly, and a `[...separator=...]` attribute line that is not followed by a table does not leak its separator to the next table (`pendingTableSeparator`), each a test that fails at the head; a CSV or DSV table (`a,b` lines) is not read as a `|` cell table, or the guide says why the effect is limited; (e) `isDescriptionListTerm` (`:281-295`) and `isBlockMacroOrConditional` (`:319-335`) match a `::` anywhere in the line, so a prose line `Note::see [x]` is read as a block macro (Asciidoctor needs whitespace after `::` for a description term and a block macro starts the line): the rule is anchored the way Asciidoctor reads it, verified by running Asciidoctor on the cases and recording the outputs as fixture data, with a test per case; (f) the claim "a clean file is returned unchanged" in `core-domain.adoc` and the specification is worded to what `cleanFileIsUnchanged` and the extended `clean.adoc` cover, and every case of (a), (b), (d) and (e) is added to `clean.adoc` (or a fixture beside it) so `formatIsIdempotent` covers it. Each code claim fails at the head with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
2. **The section id agrees with Asciidoctor beyond the six recorded titles, or names what it does not do (tests first, R10; verify first; PLAN-AR-17 landing L3-3, L1-1d).**
   - Done when: (a) the recorded fixture `pm-core/src/test/resources/asciidoc/section-ids.tsv` (six titles, `sectionIdAgreesWithRecordedAsciidoctorOutput`) is extended by a real Asciidoctor run (the operator's tool; the progress note names the version) over at least these titles, which the analysis found to differ: `A &amp; B` (Asciidoctor `_a_b`, `sectionId` `_a_amp_b`), `!!!` (Asciidoctor an empty id, `sectionId` `_`), `See link:a.html[docs] now` (`_see_docs_now`, `_see_linka_htmldocs_now`), `Foo -- bar` (`_foobar`, `_foo_bar`), a decomposed `e` plus U+0301 (kept by Asciidoctor, dropped by the `[^\p{L}\p{N}...]` class of `sectionId`, `AsciidocLinkChecker.java:674-682`), and a title ending in a literal `_` and one ending in `-` (the spec case PLAN-AR-17 recorded as `Intro.` only); (b) each difference is either fixed in `sectionId` (the class takes `\p{M}`, an entity reference and an inline macro are reduced as Asciidoctor reduces them, an empty id is not `_`) with a test that fails at the head, or named in ADR 006 and `PM-WATCH-EXT-50` as outside the verb's scope with its effect (a false `asciidoc.anchor` error for a valid anchor, or a spurious `_` anchor): the choice is made per case at the outline and stated in the progress note; the guide's phrase "as Asciidoctor does" is kept only where it holds; (c) the `anchor:` macro scan stops at `Character.isWhitespace`, which includes U+3000 and U+2028, where the old regex `\s` was ASCII only (`AsciidocLinkChecker.java:638-662`): the difference is a test or a sentence in the guide. Each code claim fails at the head with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
3. **The confinement messages and severities say what happened (tests first, R10; PLAN-AR-17 landing L3-4, L3-5, L3-12, L1-4).**
   - Done when: (a) a denied probe of a directory inside the roots (`PROBE_DENIED`, `AsciidocLinkChecker.java:504-506`) is reported as "is outside the project roots" and downgraded to the WARNING `asciidoc.target-outside-roots`, which is false for an unreadable in-root directory: the outcome carries where the probe was refused, and an in-root denied probe is the ERROR `asciidoc.target` with its own message (a path is never named, as today), a test that fails at the head (skipped under root or on Windows through an assumption, with the case run in a way that does not depend on the user: a `PathConfinement` seam or the typed outcome fed directly); (b) a symlink loop or an over-long name is reported as "does not exist inside the project root" (`:439-441`), including outside the roots where it was a WARNING at the base and is an ERROR now: the message names the reason (the name or the loop), the severity for a target outside the roots is stated and decided at the outline (WARNING, as every other outside-roots target), with a test per case; (c) `ConfinementOutcome.Reason.PROBE_DENIED` was inserted mid-enum (`ConfinementOutcome.java:74`), which shifts the ordinals: it is appended, or the record states that no ordinal is part of the contract, and the consumers outside this repository (`plan-marshall-mcp`) are named in the guide as owed (R24) a recompile; (d) the guide and ADR 006 state, in one table, every reason `PathConfinement` returns, what the checker answers for it and why. Each code claim fails at the head with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
4. **Four tests detect what they are named for (tests first, R10; PLAN-AR-17 landing L3-6, D3(c), D4(c), D5(a), D5(b)).**
   - Done when: (a) `externalUrlsYieldNoFinding` cannot detect a fetch: its URLs point at `127.0.0.1:9`, where a silent failed fetch also yields no finding; the test hands the checker a seam that fails the test when called, or asserts through a recording server that nothing connected, with a matched control that a fetch is detected; `brokenFixtureReportsTheNamedFindings` states the total finding count again (extra findings on lines 4 to 9 must fail it); (b) `internalRecordsCarryNullableMembers` finds the nested classes by hard-coded name through reflection: it reads the record components of the checker's nested types by their declared role (every nested record of the class), so a renamed or new record is covered or fails loudly; (c) `xref:` and `<<file#id>>` with a `PROBE_DENIED` outcome have a test (only `OUTSIDE_WORKSPACE` is tested), and the formatter path has a test for four backticks (`fourBackticksDoNotOpenFence` covers the checker path only); (d) the denied-probe tests of `PathConfinementTest.DeniedProbes` and `AsciidocLinkCheckerTest` do not pass silently where `assumeFalse(isExecutable)` skips them (root, Windows): the deliverable 3(a) seam makes the case run everywhere, and the mutation (removing `catch (AccessDeniedException)`) fails the suite on the CI host. Each claim fails at the head with a failing run id, or states the mutation that was run.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer

## Standing Constraints

- Not taken here, kept in `landings/PLAN-AR-17.md`: the spec defects of PLAN-AR-17 (D2(c) was unsatisfiable once the run showed the code right, the Expected Surface omitted `ConfinementOutcome.java`, the bundling of D4 and D5), the characterisation tests that pass at the base, the unverifiable test-first claims of a squashed merge, and the lane report's false statement that four pre-commit files were committed in #1049 (they are not in its diff; the landing record corrects it).
- Owed outside (R24), to `plan-marshall/plan-marshall-mcp`: unchanged from PLAN-AR-16 and PLAN-AR-17, plus the recompile for the `ConfinementOutcome.Reason` change of deliverable 3(c).
- Out of scope: `pm-runtime` (PLAN-AR-17 edited `RuntimeLogMessages` Javadoc there; this plan does not), the `asciidoc.validate` job runner, the attribute scope of the section id (`idprefix`, `idseparator`, `sectids`, `PM-WATCH-EXT-50`), and Asciidoctor behaviour beyond the section id, the delimiter grammar and the table and list rules named above.
- Operator decisions owed (R07): none. Settled by the orchestrator: none beyond the placement.
- ADR rule (R11): ADR core-domain/006 is extended where it holds the decision; a new record only for a new decision, numbered at outline against `origin/main`.
- No dependency or plugin is added; `pom.xml` is not edited; no new hand-written test double. A test that runs Asciidoctor is not added to the build (it records its output as fixture data; the build does not depend on the operator's tool).
- Build: `verify -Ppre-commit` (rewrites reviewed and committed; **run it again after the last review commit**, PLAN-AR-17 did not), targeted `-Dtest` and per-module `pm-core` runs, `verify -Pcoverage -pl pm-core -am`, `verify -Pintegration-tests -pl pm-core -am` green.
- Sonar: where `runbook_lane resolve` reports `sonar: configured`, the open-finding read at the head is `0`, or each remaining finding's key is selected for dismissal by the operator and transmitted with `sonar_rest transition`; `unknown` for a failed read, never `0`.

## Claim Labels

- OBSERVED: `isParagraph` classes the line `+` as a paragraph and `needsBlankLine` exempts a following block only for a list item (`AsciidocFormatter.java:234-251`), so a list continuation before a delimited block gains a blank line (found by reading at the merge commit, not run).
  - verdict: corroborated | checked_at: 5d89d139f59e486767011894a5c49e3c3bc37f42 | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: AsciidocFormatter.java:245-251 isParagraph has no clause for a line that is only +; needsBlankLine :234-243 exempts a following block only for a list item (continuation && isListItem(nextText)); read at the merge commit
- OBSERVED: `sectionId` differs from Asciidoctor 2.0.26 on `A &amp; B`, `!!!`, `See link:a.html[docs] now`, `Foo -- bar` and a decomposed accent (the leaf ran Asciidoctor on these titles at the analysis).
  - verdict: corroborated | checked_at: 5d89d139f59e486767011894a5c49e3c3bc37f42 | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: AsciidocLinkChecker.java:674-682 sectionId: empty cleaned id yields _ (startsWith check), entity references and link: macros are not reduced; the analysis leaf ran Asciidoctor 2.0.26 and got _a_b, empty, _see_docs_now, _foobar for the named titles
- OBSERVED: `resolve` reports `PROBE_DENIED` as outside the roots for any denied probe, and a symlink loop or over-long name as "does not exist inside the project root" (`AsciidocLinkChecker.java:439-441,504-506`).
  - verdict: corroborated | checked_at: 5d89d139f59e486767011894a5c49e3c3bc37f42 | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: AsciidocLinkChecker.java:497-510 resolve maps PROBE_DENIED to outside=true for any denied probe; :436-441 CANONICALIZATION_FAILED yields unresolved(false) and the ERROR 'does not exist inside the project root', also outside the roots
- HYPOTHESIS: a table cell's continuation line reaches `needsBlankLine` with the closing `|===` as its next line and gets a blank line (`AsciidocFormatter.java:240-242`) — confirm or refute by a formatter run at the head before deliverable 1(b) scopes on it (verify-at-outline).
- HYPOTHESIS: Asciidoctor requires whitespace after `::` for a description term and a block macro starts the line — confirm or refute by running Asciidoctor on the cases of deliverable 1(e) (verify-at-outline).

## Expected Surface

- `pm-core/src/main/java/de/planmarshall/core/domain/documentation/AsciidocFormatter.java`
- `pm-core/src/main/java/de/planmarshall/core/domain/documentation/BlockTracker.java`
- `pm-core/src/main/java/de/planmarshall/core/domain/documentation/AsciidocLinkChecker.java`
- `pm-core/src/main/java/de/planmarshall/core/store/ConfinementOutcome.java`
- `pm-core/src/main/java/de/planmarshall/core/store/PathConfinement.java` [append]
- `pm-core/src/test/java/de/planmarshall/core/domain/documentation/AsciidocFormatterTest.java`
- `pm-core/src/test/java/de/planmarshall/core/domain/documentation/AsciidocLinkCheckerTest.java`
- `pm-core/src/test/java/de/planmarshall/core/store/PathConfinementTest.java`
- `pm-core/src/test/resources/asciidoc/format/clean.adoc`
- `pm-core/src/test/resources/asciidoc/section-ids.tsv`
- `pm-core/doc/adr/core-domain/006-the-documentation-verbs-and-their-finding-shape.adoc`
- `pm-core/doc/developer/core-domain.adoc` [append]
- `doc/specification/domain-extensions/01-four-axis-architecture.adoc` [append]
- `doc/implementation-watch/domain-extensions.adoc` [append]
- `doc/Traceability.adoc` [append]

Fixture documents and expected outputs live below `pm-core/src/test/resources/asciidoc/` and are written for the test (R19 allows a new fixture file beside its test).

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic: none (R23).
- Sibling plans: PLAN-AR-17 has landed (#1049). PLAN-AR-15 (running) appends to `core-domain.adoc` and the watch and traceability files: appends on both sides. PLAN-AR-18 (staged) and PLAN-AR-19 (staged) touch other packages.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-architecture/plans/PLAN-AR-20-documentation-verbs-third-leftovers.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
