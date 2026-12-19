# PLAN-AR-21: The documentation verbs, fourth round: the list context a continuation keeps, a linear confinement classification, the section id's numeric references and the table metadata rules

epic: pm-mcp-core-architecture
workstream: WS-02-build-map-and-domain-verbs
lane: runbook
package: domain-extensions-and-architecture (task of the documentation verbs; the package row of `doc/plans/README.adoc` is not touched)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-AR-21-documentation-verbs-fourth-leftovers.md` and is queued as one row file in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-architecture/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states (s5), and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run. Code you add after the last bot review is read by the bot again: re-trigger the required reviewer after the last code commit and wait for its review of that head before you merge (PLAN-AR-20 merged a head the bot had not reviewed and the bot then found five defects in it).**

Rules that apply to this plan: R01, R02, R05, R06, R07, R08, R10, R11, R14, R19, R20, R23, R24. R12 only if a deliverable needs a log record (none expected).

Plan parameters:

- R06 developer documentation: `pm-core/doc/developer/core-domain.adoc` (exists, extended); ADR directory `pm-core/doc/adr/core-domain/` (next free number at outline time, R11; ADR 006 is extended where it holds the decision).
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `javadoc`, `junit-core`, `cui-testing` and `ref-asciidoc`; say in the first progress note which you read.
- **Verify first.** Every code claim below was read at the merge commit of PLAN-AR-20 (`5d640e97622dbe2a88a56289df80c9d4cb051ed2`, #1066); re-read each point at the head of `main` before you scope on it, and say in the progress note what you found. Where a claim is about what Asciidoctor does, **run Asciidoctor** (the operator's installed version, 2.0.26 at the analysis; run each title or input alone, because one document adds `_2` suffixes to repeated ids) and record the output as fixture data; a claim about Asciidoctor from memory is a hypothesis.

## Objective

Close what the three-layer reading of the landing of PLAN-AR-20 (`landings/PLAN-AR-20.md`) found in the documentation verbs and left unsaid: the formatter's new `+` rule ends the list context, so a list item with an attached paragraph gains a blank line before the next item and "a clean file is returned unchanged" is still false; the confinement classification walks the ancestors of a refused path with one filesystem call each (quadratic in the path's components) and normalises the path before testing the root, so a symlink followed by `..` is classified at the wrong place; the section id decodes numeric character references where Asciidoctor drops them, and the guide, the ADR and the specification state the wrong rule; the table metadata and attribute rules differ from Asciidoctor in four named cases; and the tests and Javadoc around them keep three hard-coded mirrors and one overclaim. Five CodeRabbit threads on the merge head of #1066 (posted four minutes after the merge) carry four of these points.

## Provenance

- `landings/PLAN-AR-20.md` of this epic (the drain of 2026-12-18, PR #1066), three-layer analysis by one read-only leaf which ran the operator's Asciidoctor 2.0.26 on every claim about Asciidoctor; the `+` regression, the ancestor walk and the numeric-reference decode were re-read by the orchestrator at the merge commit. The five unresolved review threads of #1066 (`PRRT_kwDOVBd2NM7GMd_x`, `_6`, `GMeAC`, `GMeAO`, `GMeAR`) were confirmed by the leaf, with one correction of effect (L3-5).
- Staged by the orchestrator under standing rule R22 point 3 (revision s3): no staged plan holds `core.domain.documentation` (PLAN-AR-20 has landed), so one specialised leftover plan; none asked. Four deliverables.

## Deliverables

Four deliverables, one commit per concern, in this order. Each re-reads its points at the head of `main` first, captures its failing run at the head where it claims a defect, and says in the progress note what it found.

1. **The formatter keeps the list context across a `+` line and the table metadata rules match Asciidoctor (tests first, R10; PLAN-AR-20 landing L3-1, L3-5, L3-6, L3-7, L3-8, L3-13, L3-14, L1-2).**
   - Done when: (a) re-read at the head first: `isParagraph` (`AsciidocFormatter.java:248-251`) says a line that is only `+` is never a paragraph, so `nextListContext` (`:228-235`) ends the list context after `+`, and `* item`, `+`, `attached paragraph`, `* next` gains a blank line before `* next` where Asciidoctor renders the file as written (run it and record both forms): a `+` line keeps the list context, for `*`, `.` and `1.` items, a multi-line attached paragraph, and an attached delimited block (which the plan's predecessor already exempts), each a test that fails at the head with a failing run id and a matched control that an unattached paragraph before the same next item still gains its blank line; (b) `BlockTracker`'s pending table metadata (`:147-156`, `:197-202`) survives a blank line and an attribute entry (`[separator=;]`, blank line or `:foo: bar`, `|===`), as Asciidoctor does (run it), and is cleared when a real paragraph consumes it: a test per case that fails at the head, the false blank line before `* item` named in the test; (c) a repeated attribute key in one list (`[format=csv,format=psv]`, `BlockTracker.java:320-331`) takes the last value as Asciidoctor does (run it), a test that fails at the head; (d) a table opened by `,===` or `:===` is a CSV or DSV table without a `format=` attribute (`:185-186`, `:213-219`, run it), rows such as `x,y` are not paragraphs, a test that fails at the head; (e) `formatIsIdempotent` and `cleanFileIsUnchanged` cover the new cases through `clean.adoc` (or a fixture beside it): the attached paragraph forms, a multi-line cell before the closing `|===` inside a nested table (the existing nested control cannot reach the closer protection, because its inner line is a cell line), a `,===` table; (f) the formatter's blank lines inside a default (non-`a`) table cell split one `<p class="tableblock">` into two in Asciidoctor (run it), where the test `explicitFormatOverridesCsv` and the formatter assert the insertion: the formatter inserts a blank line in a table cell only where the cell's content is AsciiDoc (`a` style), or the guide states the difference and the test no longer entrenches it, decided per case at the outline and stated in the progress note; (g) a multi-character table separator scans each line once (`indexOf(separator)` is naive, `BlockTracker.java:114,248`): a test with a hostile separator and a 1 MiB line under a sentinel, or a sentence in ADR 006 that the separator length is bounded; (h) the class Javadoc of `AsciidocFormatter` (`:28-30`, "A clean file is returned unchanged, including …") says what the tests cover, the same wording as `core-domain.adoc`. Each code claim fails at the head with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
2. **The confinement classification is linear, never normalises before the root test and names a real location (tests first, R10; PLAN-AR-20 landing L3-2, L3-3, L3-10, L3-12, D3(a) cost).**
   - Done when: (a) re-read at the head first: `canonicalAncestor` (`AsciidocLinkChecker.java:610-636`) calls `normalize()` on the refused path, which collapses `jump/..` textually where the operating system resolves it through the symlink, and `PathConfinement.refusedPath` returns the exception's path unnormalised; a refused path `.../repo/jump/../loop-a` (with `jump` a symlink to a directory outside the roots and `loop-a` a loop) is classified inside the roots, the ERROR instead of the outside-roots WARNING, a test over a real symlink (`@EnabledOnOs` for the platforms that have them, or the seam of PLAN-AR-20 fed the same path) that fails at the head; (b) the walk makes one `Files.exists` per ancestor with each call proportional to the path length, so a `link:` target of N components costs O(N·L) inside the 1 MiB read, against ADR 006's statement that every checker pattern is linear: `PathConfinement` reports the classification (the canonical deepest existing ancestor and whether it lies under the roots) from the probe it already makes, the checker's `canonicalAncestor` is deleted, and a test with a target of tens of thousands of components asserts a sentinel finding under a time bound with a matched control, failing at the head; the ADR's linearity statement is made true or narrowed to what holds; (c) a refused path is not existence-checked or resolved by the checker after the refusal, as the class Javadoc (`:59-60`) says, or the Javadoc names what is probed and why (L3-10); (d) `refusedAt == null` (`:594-597`) is not read as inside the roots: an unlocated refusal is a finding that says so, with the severity decided at the outline and stated, a test; (e) the real-filesystem chain from `EACCES` through the refused path to the classification has a test again beside the seam tests (the `@EnabledOnOs` tests were deleted in PLAN-AR-20), `assumeFalse(isExecutable)` or an equivalent skips it where the user is root, and the seam test still runs everywhere; the one remaining `assumeFalse(isReadable)` test (`AsciidocLinkCheckerTest.java:755-762`, an unreadable document) names why it cannot use the seam, or uses it; (f) the failure class derived from the JDK or operating system message (`PathConfinement.java:196-205`) is documented as best effort and falls back to a neutral phrase, which is already so: a test pins the fallback for a message that matches no known class. Each code claim fails at the head with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
3. **The section id drops numeric references as Asciidoctor does, and every remaining divergence is fixed or named (tests first, R10; verify first; PLAN-AR-20 landing L3-4, L3-9, L1-5).**
   - Done when: (a) re-read at the head first: `decodeEntity` (`AsciidocLinkChecker.java:928-948`) turns `&#66;` and `&#x42;` into the character, where Asciidoctor 2.0.26 removes a numeric reference from the id (`A &#66; C` and `A &#x42; C` → `_a_c`, `A&#32;B` → `_ab`, `A &#6; C` → `_a_6_c`: run each title alone and record the output in `section-ids.tsv`), so a cross-document xref to the real id gets a false `asciidoc.anchor` error: the rule is implemented as the recorded runs show (the one-digit case differs from the rest and the bot's "return empty for every `#`" would get it wrong), a test per recorded title that fails at the head; (b) each divergence the analysis ran and PLAN-AR-20 did not take is fixed with a recorded run and a test, or named in ADR 006 and `PM-WATCH-EXT-50` as outside the verb's scope with its effect (a false `asciidoc.anchor` error, a missing id): `Use <b> tag` (`_use_b_tag`, code `_use_tag`), `Release (C) notes` (`_release_notes`, code `_release_c_notes`), `Use image:a.png[alt] here` (`_use_here`), `foo footnote:[note] bar` (`_foo_1_bar`), `A &abc123; B` (`_a_abc123_b`, code `_a_b`) and the second `!!!` heading in one document (`_2`, no id in the code): the choice is made per case at the outline and stated in the progress note; (c) the sentences "derives as Asciidoctor does" and "numeric entity references reduced to their character" in ADR 006, `core-domain.adoc` and `01-four-axis-architecture.adoc` say what holds after (a) and (b), and nothing stronger; the header comment of `section-ids.tsv` carries the dates of both runs. Each code claim fails at the head with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
4. **Absence is not a `@Nullable` return, and the tests and records the conformance review found are sound (tests first where a behaviour claim is made; PLAN-AR-20 landing L3-11, Layer 2).**
   - Done when: (a) `nextInlineMacro` (`AsciidocLinkChecker.java:854`), `prefixEndingAt` (`:904`) and `PathConfinement.refusedPath` (`:180`) return `Optional` where they return `@Nullable` today (the repository rule: absence is returned as `Optional`, never as a `@Nullable` return; `Optional` is a return type only); a hot-loop use is justified in a sentence in the Javadoc if the allocation matters, otherwise `Optional`; (b) `internalRecordsCarryNullableMembers` derives the role of each record component from the component's declared `@Nullable` annotation on the nested records of the checker, not from a hard-coded name set (`Set.of("path","failure","target","reason")`), so `MacroScan.macro` and any new nullable component are covered, and the two assertions that share the message "The checker declares nested records" carry distinct messages (20 to 60 characters each); (c) `probeDeniedIsTheLastReason` pins a position that no consumer relies on (no in-repository `.ordinal()` or `switch` over `Reason`, checked at the head): the test is replaced by a statement in `ConfinementOutcome`'s Javadoc that no ordinal is part of the contract, or kept with a reason in its display name; the owed-outside row of PLAN-AR-20 (a recompile) is tidied to say that nothing in the repository relies on the ordinal and that the assembly's recompile is a courtesy (R24); (d) `asciidoctor-block-cases.tsv` column 1 (the recorded Asciidoctor output) is either asserted by the test or removed from the file, and an empty file fails the test (a test of the loader, or the JUnit zero-invocation failure named); `isBlockMacroName` (`AsciidocFormatter.java:316-321`) states in its Javadoc that its list mirrors Asciidoctor 2.0.26's block macro names and where to regenerate it; (e) the three places that read block titles and metadata lines with different rules (`AsciidocFormatter.java:257`, `BlockTracker.java:197-202`, `AsciidocLinkChecker.java:733-737`) are one definition in `BlockTracker`, or the guide names why each differs. Each behaviour claim fails at the head with a failing run id; each structural item says how it was checked.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer

## Standing Constraints

- Not taken here, kept in `landings/PLAN-AR-20.md`: the unverifiable test-first and mutation claims of a squashed merge; the undeclared `doc/plans/owed-outside.adoc` edit and the `[append]` mark on `PathConfinement.java` that was in fact a restructure (spec defects); the lane's `unresolved_review_threads=0`, which was true at the merge (15:50Z) and stale at the stamp (16:04Z, five threads open since 15:54Z); the `PROBE_DENIED` ordinal, with no in-repository consumer.
- Owed outside (R24), to `plan-marshall/plan-marshall-mcp`: unchanged from PLAN-AR-20; deliverable 4(c) turns the recompile row into a courtesy row.
- Out of scope: `pm-runtime`, the `asciidoc.validate` job runner, the attribute scope of the section id (`idprefix`, `idseparator`, `sectids`, `PM-WATCH-EXT-50`), and Asciidoctor behaviour beyond the section id, the delimiter grammar and the table and list rules named above.
- Operator decisions owed (R07): none. Settled by the orchestrator: none beyond the placement.
- ADR rule (R11): ADR core-domain/006 is extended where it holds the decision; a new record only for a new decision, numbered at outline against `origin/main`.
- No dependency or plugin is added; `pom.xml` is not edited; no new hand-written test double (a lambda seam is not a hand-written double, as PLAN-AR-20 settled). A test that runs Asciidoctor is not added to the build (it records its output as fixture data).
- Build: `verify -Ppre-commit` (rewrites reviewed and committed; **run it again after the last review commit**), targeted `-Dtest` and per-module `pm-core` runs, `verify -Pcoverage -pl pm-core -am`, `verify -Pintegration-tests -pl pm-core -am` green.
- Review: re-trigger the required reviewer after the last code commit and wait for its review of that head; every thread is replied to and resolved before the merge, and the gate is read again after the last push (`runbook_lane review-gate`).
- Sonar: where `runbook_lane resolve` reports `sonar: configured`, the open-finding read at the head is `0`, or each remaining finding's key is selected for dismissal by the operator and transmitted with `sonar_rest transition`; `unknown` for a failed read, never `0`.

## Claim Labels

- OBSERVED: `isParagraph` says a line that is only `+` is not a paragraph, so `nextListContext` ends the list context after `+` and an attached paragraph followed by a list item gains a blank line (`AsciidocFormatter.java:228-251` at the merge commit; found by reading, Asciidoctor renders both forms the same).
  - verdict: corroborated | checked_at: 5d640e97622dbe2a88a56289df80c9d4cb051ed2 | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: AsciidocFormatter.java:248-251 isParagraph excludes a line that is only +; :228-235 nextListContext then returns false after +, so the attached paragraph is not a continuation and needsBlankLine :237-246 inserts a blank line before the next item; read by the orchestrator at the merge commit
- OBSERVED: `canonicalAncestor` normalises a refused path before the root test and walks its ancestors with one `Files.exists` each (`AsciidocLinkChecker.java:610-636` at the merge commit).
  - verdict: corroborated | checked_at: 5d640e97622dbe2a88a56289df80c9d4cb051ed2 | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: AsciidocLinkChecker.java:610-636 canonicalAncestor: path.toAbsolutePath().normalize() before the loop, one Files.exists(NOFOLLOW_LINKS) per ancestor in a while loop; read by the orchestrator at the merge commit
- OBSERVED: `decodeEntity` decodes `&#66;` where Asciidoctor 2.0.26 drops it (`AsciidocLinkChecker.java:928-948`; the analysis ran `A &#66; C`, `A &#x42; C`, `A&#32;B` and `A &#6; C`).
  - verdict: corroborated | checked_at: 5d640e97622dbe2a88a56289df80c9d4cb051ed2 | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: AsciidocLinkChecker.java:928-948 decodeEntity maps #nn and #xnn to codePoint(...); the analysis leaf ran Asciidoctor 2.0.26 on A &#66; C, A &#x42; C, A&#32;B, A &#6; C and got _a_c, _a_c, _ab, _a_6_c
- OBSERVED: the table metadata is cleared across a blank line and an attribute entry, and the first of a repeated key wins (`BlockTracker.java:147-156,320-331`; the analysis ran both in Asciidoctor).
  - verdict: corroborated | checked_at: 5d640e97622dbe2a88a56289df80c9d4cb051ed2 | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: BlockTracker.java:147-156,197-202 clear pending metadata across a blank line and an attribute entry; :320-331 takes the first repeated key; the analysis leaf ran both inputs in Asciidoctor 2.0.26 (separator survives, last key wins); read by the leaf at the merge commit, not re-read by the orchestrator
- HYPOTHESIS: a multi-character table separator makes `indexOf` per line quadratic in the worst case (`BlockTracker.java:114,248`) — confirm or refute by a run with a hostile separator before deliverable 1(g) scopes on it (verify-at-outline).
- HYPOTHESIS: the block title and metadata line grammar differs between the three readers in a way that changes a result — confirm or refute with a case before deliverable 4(e) merges them (verify-at-outline).

## Expected Surface

- `pm-core/src/main/java/de/planmarshall/core/domain/documentation/AsciidocFormatter.java`
- `pm-core/src/main/java/de/planmarshall/core/domain/documentation/BlockTracker.java`
- `pm-core/src/main/java/de/planmarshall/core/domain/documentation/AsciidocLinkChecker.java`
- `pm-core/src/main/java/de/planmarshall/core/store/ConfinementOutcome.java`
- `pm-core/src/main/java/de/planmarshall/core/store/PathConfinement.java`
- `pm-core/src/test/java/de/planmarshall/core/domain/documentation/AsciidocFormatterTest.java`
- `pm-core/src/test/java/de/planmarshall/core/domain/documentation/AsciidocLinkCheckerTest.java`
- `pm-core/src/test/java/de/planmarshall/core/store/PathConfinementTest.java`
- `pm-core/src/test/resources/asciidoc/format/clean.adoc`
- `pm-core/src/test/resources/asciidoc/section-ids.tsv`
- `pm-core/src/test/resources/asciidoc/asciidoctor-block-cases.tsv`
- `pm-core/doc/adr/core-domain/006-the-documentation-verbs-and-their-finding-shape.adoc`
- `pm-core/doc/developer/core-domain.adoc` [append]
- `doc/specification/domain-extensions/01-four-axis-architecture.adoc` [append]
- `doc/implementation-watch/domain-extensions.adoc` [append]
- `doc/Traceability.adoc` [append]
- `doc/plans/owed-outside.adoc` [append]

Fixture documents and expected outputs live below `pm-core/src/test/resources/asciidoc/` and are written for the test (R19 allows a new fixture file beside its test).

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic: none (R23).
- Sibling plans: PLAN-AR-20 has landed (#1066). PLAN-AR-15 (running) appends to `core-domain.adoc` and the watch and traceability files: appends on both sides. PLAN-AR-18 and PLAN-AR-19 (staged) touch other packages; PLAN-AR-19 also appends to `doc/plans/owed-outside.adoc`.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-architecture/plans/PLAN-AR-21-documentation-verbs-fourth-leftovers.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
