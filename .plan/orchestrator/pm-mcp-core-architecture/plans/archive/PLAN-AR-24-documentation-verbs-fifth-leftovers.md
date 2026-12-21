# PLAN-AR-24: The documentation verbs, fifth round: a table work budget per document, a linear escape check, claims that hold and tests that can fail

epic: pm-mcp-core-architecture
workstream: WS-02-build-map-and-domain-verbs
lane: runbook
package: domain-extensions-and-architecture (task of the documentation verbs; the package row of `doc/plans/README.adoc` is not touched)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-AR-24-documentation-verbs-fifth-leftovers.md` and is queued as one row file in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-architecture/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states (s5), and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run. Code you add after the last bot review is read by the bot again: re-trigger the required reviewer after the last code commit and wait for its review of that head before you merge.**

Rules that apply to this plan: R01, R02, R05, R06, R07, R08, R10, R11, R14, R19, R20, R23, R24. R12 only if a deliverable needs a log record (none expected).

Plan parameters:

- R06 developer documentation: `pm-core/doc/developer/core-domain.adoc` (exists, extended); ADR directory `pm-core/doc/adr/core-domain/` (next free number at outline time, R11; ADR 006 is extended where it holds the decision).
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `javadoc`, `junit-core`, `cui-testing` and `ref-asciidoc`; say in the first progress note which you read.
- **Verify first.** Every code claim below was read at the merge commit of PLAN-AR-21 (`391af3ae9ff52cffba04d88bfb1b14111d837453`, #1090); re-read each point at the head of `main` before you scope on it, and say in the progress note what you found. Where a claim is about what Asciidoctor does, **run Asciidoctor** (the operator's installed version, 2.0.26 at the analysis; run each title or input alone, because one document adds `_2` suffixes to repeated ids) and record the output as fixture data; a claim about Asciidoctor from memory is a hypothesis. Where a claim is about running time, **measure it** at the head and record the figure; the analysis read the code and did not run it.

## Objective

Close what the three-layer reading of the landing of PLAN-AR-21 (`landings/PLAN-AR-21.md`) found in the documentation verbs and left unsaid: the table layout's work budget is a field of each table, so a document of many small tables spends the budget once per table and the statement "the work stays bounded by the document size" is false; the escape check rescans the backslash run before every separator hit, so a separator made of backslashes is quadratic against the ADR's statement that a multi-character separator is scanned in linear time; four statements of the guide, the ADR and the specification say more than the recorded runs and the code support (the lower-case hex rule, the unqualified "as Asciidoctor does", the "one definition" of the block metadata grammar, the table-cell paragraph premise); and three tests cannot fail for the claim they carry (the long-target classification, the nullable-role derivation and the hostile-separator control).

## Provenance

- `landings/PLAN-AR-21.md` of this epic (the drain of 2026-12-19, PR #1090, merge `391af3ae9`), three-layer analysis by one read-only leaf; the orchestrator re-read each point named here at the merge commit (the per-table `WORK_BUDGET`, `isEscaped`, the entity pattern, the `Detailed` record, the lane's cited failing-run commit).
- Staged by the orchestrator under standing rule R22 point 3 (revision s5): no staged plan holds `core.domain.documentation` (PLAN-AR-21 has landed), so one specialised leftover plan; none asked. Three deliverables. The minors of the landing stay in its record.

## Deliverables

Three deliverables, one commit per concern, in this order. Each re-reads its points at the head of `main` first, captures its failing run at the head where it claims a defect, and says in the progress note what it found.

1. **The table work budget is per document and the escape check is linear (tests first, R10; PLAN-AR-21 landing L3-1, L3-2, and the false claims about both).**
   - Done when: (a) re-read at the head first: `TableLayout.WORK_BUDGET` (`BlockTracker.java:76`) is a field of each `TableLayout`, created once per table (`:602`), and `spend()` (`:104-110`) degrades only that table; a document of about 50,000 tables of the form `|===`, `1000000*|x`, `|===` (about 21 bytes each, 1 MiB in all) therefore spends about 100,000 units per table, and the formatter runs three passes and the link checker's tracker repeats it; run it and record the wall-clock time and the unit count at the head; (b) the budget is shared by all tables of a document (a field of the tracker, reset per document), or the statement is narrowed to what holds and the cost bound per document is stated with its constant: a test over the many-tables document under a time bound with a matched control of one table of the same total size, failing at the head if (a) measured a slow run, otherwise the test is a pin and says so; (c) `isEscaped` (`BlockTracker.java:669-675`) rescans the whole backslash run before every separator hit: a separator that consists of backslashes (`[separator=\]`) on a 1 MiB line of backslashes costs about n squared over two steps (run it); the run length is tracked incrementally so the check is linear, a test with a hostile backslash separator under a sentinel with a matched control, failing at the head; (d) ADR 006 (`:102` "located in linear time", `:112` the per-scan budget), `01-four-axis-architecture.adoc` (the linear statement near `:182`), the guide (`core-domain.adoc` near `:544`) and the Javadoc of `TableLayout` (`BlockTracker.java:70-72`, "bounded by the document size") say what holds after (b) and (c), and nothing stronger. Each code claim fails at the head with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
2. **The statements of the guide, the ADR and the specification match the recorded runs and the code (verify first; PLAN-AR-21 landing L1-2, L1-3, L1-4, the false claims of Layer 2).**
   - Done when: (a) re-read at the head first: the entity pattern (`AsciidocLinkChecker.java:96-97`) accepts `#x` followed by hex digits of either case and unbounded counts, while ADR 006 (`:145`), the guide, the specification and the Javadoc say "lower-case hex digits" and the fixture records only `&#x42;`, `&#X42;`, `&#x6;`, `&#x123;`: run `&#x4A;`, `&#1234567;`, `&a;` and `&abc12;` alone in Asciidoctor 2.0.26, record the outputs in `section-ids.tsv` and make the code and the four statements agree with the runs, a test per recorded title that fails at the head where the code differs; (b) the second `!!!` heading in one document (`_2`, `AsciidocLinkCheckerTest.java` near `:873-893`) has no recorded run: record it, or name in ADR 006 that it is asserted without a run; (c) the premise of PLAN-AR-21 D1(f), that a blank line splits one `<p class="tableblock">` into two in a default cell, has no recorded output in the tree: run it and record the output as fixture data beside the formatter test, or state in the ADR that it rests on the run of 2026-12-19 recorded only in the progress note of #1090; (d) `01-four-axis-architecture.adoc` (`:137`) says the checker "derives [the id] as Asciidoctor does" without the qualifier the ADR, the guide and the Javadoc now carry: the same qualifier; (e) the guide says the block title and metadata grammar is one definition shared by the formatter, the tracker and the checker, while the checker's anchor scan clears a pending explicit id on an attribute entry line (`AsciidocLinkChecker.java:708-714`) and the tracker keeps pending state across it (`BlockTracker.java:533-536`): run `[[id]]`, an attribute entry and a heading in Asciidoctor, then align the two or name the difference in the guide; (f) `doc/plans/owed-outside.adoc` (`:780`) calls the assembly's recompile a courtesy and names only the `PROBE_DENIED` ordinal, while the same PR widened the public record `PathConfinement.Detailed` from three to four components (`PathConfinement.java:125-127`), a source and binary break for any code that constructs or deconstructs it: the row names the record change, with the grep over this repository that finds no consumer, and says that the assembly's recompile is owed (R24) for it. Each statement is checked against its recorded run or its code line, and the progress note lists the sentence, the file and the evidence.
   - Skills: pm-dev-java:java-core, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
3. **Three tests that cannot fail for their claim fail for it (tests first, R10; PLAN-AR-21 landing Layer 2).**
   - Done when: (a) `longTargetPathIsClassifiedLinearly` (`AsciidocLinkCheckerTest.java` near `:1005-1022`) uses a 100 KB target whose first `lstat` fails with `ENAMETOOLONG`, so the old per-ancestor walk and the binary search are both reached through an operating system error and the test shows "no longer slow", not the probe count: the test uses a target of tens of thousands of components below an existing directory (or the confinement seam counting its probes) and asserts that the probe count grows by logarithm, with a matched control of a short target; it fails against the walk of PLAN-AR-20 (`5d640e97622dbe2a88a56289df80c9d4cb051ed2`), recorded as a failing run id on a scratch branch; (b) `internalRecordsCarryNullableMembers` (`AsciidocLinkCheckerTest.java` near `:473-540`) derives its set from the declared annotation but five `componentNamed(...)` pins of hard-coded names remain, so removing `@Nullable` from a component outside that list, while another stays annotated, still passes: the pins are derived or the test names why each stays, and a control that removes the annotation from one component fails the test; (c) `hostileTableSeparatorIsLinear` (`AsciidocFormatterTest.java` near `:575-690`) feeds only a no-match input, so the failure-link backoff of the KMP `Separator` (`BlockTracker.java:279-339`) is never exercised by a positive match: a case where a match needs a backoff (`aab` in a line of `aaab`) and a case with several matches on one line, each asserting the cell split. Each test names the defect it would catch; the failing run is recorded where a defect is injected.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer

## Standing Constraints

- Not taken here, kept in `landings/PLAN-AR-21.md` as minors: the mixed-style repeated-cell warning on a line the formatter does not change (`AsciidocFormatter.java:202-205`); `document.toAbsolutePath().normalize()` before the bounded read of the checker's own document (`AsciidocLinkChecker.java:198-200`); `isBlockTitle` accepting an ellipsis line (not shown by reading); `positiveInt` falling back to one for a digit string longer than an int; the spurious default cell counted on a closing delimiter (`BlockTracker.java:463-466`); the two-second wall-clock bounds of the tests; the literals of the new tests; the lane's cited failing-run commit `c535334f9`, which is the unrelated ledger commit #1082 (the squash merge makes the test-first claims unverifiable by reading); eight `pm-workflow` formatting files outside the plan's surface.
- Owed outside (R24), to `plan-marshall/plan-marshall-mcp`: the recompile for the `PathConfinement.Detailed` change, carried by deliverable 2(f); the rest unchanged from PLAN-AR-21.
- Out of scope: `pm-runtime`, the `asciidoc.validate` job runner, the attribute scope of the section id (`idprefix`, `idseparator`, `sectids`, `PM-WATCH-EXT-50`), and Asciidoctor behaviour beyond the section id, the delimiter grammar and the table and list rules named above.
- Operator decisions owed (R07): none. Settled by the orchestrator: none beyond the placement.
- ADR rule (R11): ADR core-domain/006 is extended where it holds the decision; a new record only for a new decision, numbered at outline against `origin/main`.
- No dependency or plugin is added; `pom.xml` is not edited; no new hand-written test double (a lambda seam is not a hand-written double). A test that runs Asciidoctor is not added to the build (it records its output as fixture data).
- Build: `verify -Ppre-commit` (rewrites reviewed and committed; **run it again after the last review commit**), targeted `-Dtest` and per-module `pm-core` runs, `verify -Pcoverage -pl pm-core -am`, `verify -Pintegration-tests -pl pm-core -am` green.
- Review: re-trigger the required reviewer after the last code commit and wait for its review of that head; every thread is replied to and resolved before the merge, and the gate is read again after the last push (`runbook_lane review-gate`).
- Sonar: where `runbook_lane resolve` reports `sonar: configured`, the open-finding read at the head is `0`, or each remaining finding's key is selected for dismissal by the operator and transmitted with `sonar_rest transition`; `unknown` for a failed read, never `0`.

## Claim Labels

- OBSERVED: the table work budget is a field of each `TableLayout`, created once per table, so a document of many small tables spends it once per table (`BlockTracker.java:76,104-110,602` at the merge commit of PLAN-AR-21).
  - verdict: corroborated | checked_at: 6ba08951cc0aeeab5348b1c6147da156befd8445 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: declared code surface unchanged since the anchor 391af3ae9 (git diff 391af3ae9 HEAD over the 12 declared paths touches only pm-core/doc/developer/core-domain.adoc and doc/specification/domain-extensions/01-four-axis-architecture.adoc, both by landings #1108 and #1111); the cited code lines are unchanged
- OBSERVED: `isEscaped` counts the whole backslash run before an index for every separator hit (`BlockTracker.java:669-675` at the merge commit of PLAN-AR-21).
  - verdict: corroborated | checked_at: 6ba08951cc0aeeab5348b1c6147da156befd8445 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: declared code surface unchanged since the anchor 391af3ae9 (git diff 391af3ae9 HEAD over the 12 declared paths touches only pm-core/doc/developer/core-domain.adoc and doc/specification/domain-extensions/01-four-axis-architecture.adoc, both by landings #1108 and #1111); the cited code lines are unchanged
- OBSERVED: the entity pattern accepts upper-case hex digits and any digit count, while four documents say "lower-case hex digits" (`AsciidocLinkChecker.java:96-97`, ADR 006 `:145`, at the merge commit of PLAN-AR-21).
  - verdict: corroborated | checked_at: 6ba08951cc0aeeab5348b1c6147da156befd8445 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: declared code surface unchanged since the anchor 391af3ae9 (git diff 391af3ae9 HEAD over the 12 declared paths touches only pm-core/doc/developer/core-domain.adoc and doc/specification/domain-extensions/01-four-axis-architecture.adoc, both by landings #1108 and #1111); the cited code lines are unchanged
- OBSERVED: `PathConfinement.Detailed` has four components at the merge commit and three at its base (`PathConfinement.java:125-127`), and the owed-outside row names only the enum ordinal.
  - verdict: corroborated | checked_at: 6ba08951cc0aeeab5348b1c6147da156befd8445 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: declared code surface unchanged since the anchor 391af3ae9 (git diff 391af3ae9 HEAD over the 12 declared paths touches only pm-core/doc/developer/core-domain.adoc and doc/specification/domain-extensions/01-four-axis-architecture.adoc, both by landings #1108 and #1111); the cited code lines are unchanged
- HYPOTHESIS: a 1 MiB document of about 50,000 tiny tables takes minutes in the formatter and the checker (the analysis derived this from the code's arithmetic and did not run it): measure before deliverable 1(b) scopes on it.
- HYPOTHESIS: a separator of backslashes on a 1 MiB line of backslashes hangs `isEscaped` (about 5e11 steps by the arithmetic, not run): measure before deliverable 1(c) scopes on it.
- HYPOTHESIS: Asciidoctor 2.0.26 keeps `[[id]]` across an attribute entry line, and splits a default table cell on a blank line into two paragraphs: confirm or refute by a run before deliverable 2(c) and 2(e) merge or name the rule.

## Expected Surface

- `pm-core/src/main/java/de/planmarshall/core/domain/documentation/BlockTracker.java`
- `pm-core/src/main/java/de/planmarshall/core/domain/documentation/AsciidocLinkChecker.java`
- `pm-core/src/test/java/de/planmarshall/core/domain/documentation/AsciidocFormatterTest.java`
- `pm-core/src/test/java/de/planmarshall/core/domain/documentation/AsciidocLinkCheckerTest.java`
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
- Sibling plans: PLAN-AR-21 has landed (#1090). PLAN-AR-18 (running) touches `core.discovery` and appends to the watch and traceability files: appends on both sides. PLAN-AR-22 and PLAN-AR-23 (staged) touch other packages; both append to `doc/plans/owed-outside.adoc`.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-architecture/plans/PLAN-AR-24-documentation-verbs-fifth-leftovers.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
