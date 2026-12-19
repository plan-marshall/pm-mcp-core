# Landing Analysis: PLAN-AR-21 — The documentation verbs, fourth round

epic: pm-mcp-core-architecture
workstream: WS-02
pr: #1090 (merge `391af3ae9ff52cffba04d88bfb1b14111d837453`, on `origin/main`, first parent `3521338fc`, the land #1097)

> Landing record for one shipped plan. Written by the `analyze` verb on 2026-12-19 from the inbox message `rb-ar-21-documentation-verbs-fourth-leftovers-001.md` (a runbook-lane landing, stamped 2026-12-19T15:02:24Z, harness `opencode`, model `deepseek-v4.1-flash/high`, effort `high`), after verifying each claim against git, the CI abstraction and the provider. A claim of the lane is a lead, never a fact.

## Deliverable Fidelity vs Spec

PR #1090 is `merged` at `391af3ae9` (`ci pr queue-state`: no queue entry, merge group run 50501004820 completed with success), an ancestor of `origin/main`; 24 files, +1748/-366: five production files of `core.domain.documentation` and `core.store`, their three test classes and two fixtures, the ADR, the guide, the specification, the watch, the traceability and the owed-outside register, and eight `pm-workflow` `finalize` files that no deliverable explains (formatting only, commit `a322056aa`). The lane reports `deliverables_done=4` of 4.

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 The formatter keeps the list context across `+` and the table metadata rules match Asciidoctor | shipped-as-specified, with one gap named under D3 of the follow-up plan | `AsciidocFormatter.java:231-254` keeps the list context across a lone `+`; `BlockTracker.java:520-536,819-835` keeps pending table metadata across a blank line and an attribute entry, takes the last repeated key, reads `,===` and `:===` as CSV and DSV; the KMP `Separator` (`BlockTracker.java:279-339`) replaces `indexOf`; tests `attachedParagraphAfterContinuationNeedsNoBlankLine`, `pendingSeparatorSurvivesBlankLine`, `repeatedFormatAttributeKeyTakesLastValue`, `commaAndColonDelimitedTablesAreCsvOrDsv`, `defaultTableCellGetsNoBlankLine`, `hostileTableSeparatorIsLinear`, `clean.adoc` |
| D2 The confinement classification is linear, never normalises before the root test and names a real location | shipped-as-specified; the linearity test cannot show its claim (L2-1) | `PathConfinement.java:172-271` classifies by binary search over name prefixes and returns the canonical deepest ancestor with the roots test from the probe it already makes; `canonicalAncestor` is gone from `AsciidocLinkChecker` (`git grep` at the merge commit finds it only in `PathConfinement`); an unlocated refusal is its own ERROR finding (`AsciidocLinkChecker.java:337-342,519-522`) |
| D3 The section id drops numeric references and every remaining divergence is fixed or named | shipped-as-specified for the recorded titles; the generalisation to unrecorded forms is not shown (L1-2, L1-3) | `AsciidocLinkChecker.java:96-97,797-825` and `section-ids.tsv` (header carries both run dates) |
| D4 Absence is not a `@Nullable` return; the tests and records are sound | shipped-modified: (a), (c), (d) met; (b) partly (L2-3); (e) overstated (L2-4) | `Optional` returns at `AsciidocLinkChecker.java:852,913` and `PathConfinement.java:261`; `probeDeniedIsTheLastReason` removed; `asciidoctorBlockCasesFileIsNotEmpty` |

## Three-Layer Analysis

The landing was read on three layers — the spec, the deliverable trace and the merged code — by one read-only leaf (`execution-context-level-3`, resolved on the `orchestrator.analyze` surface), and the orchestrator re-read every point recorded below as `checked` at its `file:line` at the merge commit (`git show 391af3ae9:path`). The reading is **by reading, no build, no test run, no write**: what only a run could show is tagged `not shown by reading`, never left as clean.

- **Dispatch:** one read-only leaf per landing — reason: reading the merged code of five production files against four deliverables is the depth the dispatch rule exists for, and the leaf's context stayed apart from the orchestrator's ledger work. The spec and the lane's narrative reached it as plain data copies outside `.plan/`.
- **Verdict:** layer 1 not shown by reading — 3 (no spec premise refuted); layer 2 findings — 9; layer 3 findings — 1 major, 4 minor, 3 not shown by reading.
- **Re-read by the orchestrator at the merge commit:** `BlockTracker.java:70-78,100-112,598-604,648-676` (per-table `WORK_BUDGET`, `spend`, `new TableLayout` per table, `applyCellStyle`, `isEscaped`); `PathConfinement.java:120-130` and the base record at `3521338fc:102-103`; `AsciidocLinkChecker.java:94-98,196-201`; ADR 006 lines 102, 112, 145; `AsciidocFormatter.java:22-34,198-208`; `owed-outside.adoc:780`; `git log -1 c535334f9`. The remaining `checked` rows of the leaf (the test line ranges, which the leaf itself gave as approximate) were not re-read and are recorded as the leaf's.

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence (file:line) |
|---------|-------|---------|----------|----------------------|
| L1-0 | the `+` premise of the spec holds at the base (`isParagraph` excludes a lone `+`, `nextListContext` ends the list context) | checked | confirms | `AsciidocFormatter.java:228-251` at `3521338fc` |
| L1-1 | D1(f): a blank line splits one `<p class="tableblock">` into two in a default cell; no recorded output for it exists in the tree | not_shown_by_reading | none | `006-…adoc:108`; no table-output fixture |
| L1-2 | D3(a): the rule is generalised from four titles to unbounded digit counts, upper-case `#X`/hex and `[a-zA-Z]+` names; `&#1234567;`, `&#x4A;`, `&a;`, `&abc12;` are not recorded | not_shown_by_reading | none | `section-ids.tsv:1-35`, `AsciidocLinkChecker.java:96-97` |
| L1-3 | D3(b): the second `!!!` heading (`_2`) has no recorded run | not_shown_by_reading | none | `AsciidocLinkCheckerTest.java:873-893` (leaf, approximate) |

**Layer 1 verdict:** not shown by reading — 3. The claim settled in layer 1 (L1-0) was already `corroborated` in the spec and persists nothing new; the three unrecorded points are carried by PLAN-AR-24 deliverable 2.

### Layer 2 — Implemented

| Deliverable | Code trace | Test that can fail | Unexplained file / unborne claim | Verdict |
|-------------|------------|--------------------|---------------------------------|---------|
| D1 | `AsciidocFormatter.java:231-254`, `BlockTracker.java:520-536` | the tests named above; `unattachedParagraphBeforeListStillGainsBlankLine` is the matched control | none | checked |
| D2 | `PathConfinement.java:172-271` | `longTargetPathIsClassifiedLinearly` cannot show its claim (L2-1) | the ADR's linearity statement (L2-9) | checked, with findings |
| D3 | `AsciidocLinkChecker.java:797-825` | `sectionIdAgreesWithRecordedAsciidoctorOutput` over every recorded row | the lower-case hex wording (L2-2) | checked |
| D4 | `AsciidocLinkChecker.java:852,913`, `PathConfinement.java:261` | `internalRecordsCarryNullableMembers` keeps five hard-coded pins (L2-3) | "one definition" (L2-4) | checked, with findings |

- **L2-1 (minor, re-read in part)** `longTargetPathIsClassifiedLinearly` (`AsciidocLinkCheckerTest.java:1005-1022`, leaf) uses a 100 KB target whose first `lstat` fails with `ENAMETOOLONG`, so the old per-ancestor walk and the binary search are both reached through an operating system error; the test shows "no longer slow", not the probe count, and has no matched small-target control. A test that cannot fail for its claim: PLAN-AR-24 deliverable 3(a).
- **L2-2 (false claim, re-read)** ADR 006 `:145`, the guide, the specification (`01-…:142`) and the Javadoc say "lower-case hex digits"; `ENTITY_REFERENCE` (`AsciidocLinkChecker.java:96-97`) accepts `[\da-fA-F]`. The specification (`01-…:137`) also says the checker "derives [the id] as Asciidoctor does" without the qualifier the other three carry. PLAN-AR-24 deliverable 2(a), (d).
- **L2-3 (minor)** `internalRecordsCarryNullableMembers` derives its set from the annotation but five `componentNamed(…)` pins stay, so removing `@Nullable` outside the list passes. PLAN-AR-24 deliverable 3(b).
- **L2-4 (false claim)** the guide says the block title and metadata grammar is one definition shared by the formatter, the tracker and the checker; the checker's anchor scan clears a pending explicit id on an attribute entry (`AsciidocLinkChecker.java:708-714`) where the tracker keeps pending state (`BlockTracker.java:533-536`). Whether Asciidoctor keeps `[[id]]` across an attribute entry was not run. PLAN-AR-24 deliverable 2(e).
- **L2-5 (false claim, re-read)** `owed-outside.adoc:780` names the `PROBE_DENIED` ordinal and calls the recompile a courtesy; the same PR widened the public record `PathConfinement.Detailed` from three to four components (`:125-127`; three at `3521338fc:102-103`), a source and binary break for outside code, and the row does not mention `Detailed` (re-read: no match). No consumer in this repository. PLAN-AR-24 deliverable 2(f); the recompile is owed to the assembly (R24).
- **L2-6 (record only)** the narrative says the structural checks ran through `HandWrittenDoubleScanTest`; that test is not in the 24-file diff.
- **L2-7 (record only, re-read)** test-first with a failing run id cannot be shown by reading: the cited failing-run commit `c535334f9` is the unrelated ledger land #1082, each implementation commit carries tests and code together, and the merge is one squash. The narrative itself says the SHAs belong to the pre-rebase history.
- **L2-8 (record only)** eight `pm-workflow` files (`CompositeWaitEvaluator`, `LandingMessage`, `StepCompletion`, `VerdictCurrencyEvaluator` and their tests, commit `a322056aa`) are outside the spec's Expected Surface; the diff is formatting only (import regrouping, continuation indentation, double blank lines, one `Locale` import). The narrative's "out-of-plan formatting" is borne out; the grouping differs from `pm-core`'s.
- **L2-9 (false claim, re-read)** ADR 006 `:102` says a multi-character separator is located in linear time and `:112` calls the budget "per-scan"; `BlockTracker.java:70-72` says the work "stays bounded by the document size". Neither holds (L3-1, L3-2). PLAN-AR-24 deliverable 1(d).

**Layer 2 verdict:** findings — 9 (L2-1 to L2-9; L2-6 to L2-8 record only).

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `BlockTracker.java:76,104-110,602` (re-read) | 1 MiB of about 50,000 tables of the form `\|===`, `1000000*\|x`, `\|===` | `WORK_BUDGET` is a field of each `TableLayout`, so every table spends up to 100,000 units; the formatter's three passes and the checker repeat it; minutes of CPU for one document, no timeout in the verb. Derived from the arithmetic, not run | major |
| L3-2 | `BlockTracker.java:669-675,628` (re-read) | `[separator=\]` and a 1 MiB table line of backslashes | `isEscaped` rescans the whole backslash run for every hit: about n squared over two steps, a hang; ordinary separators are linear | minor |
| L3-3 | `AsciidocLinkChecker.java:198-200` (re-read) | document path `repo/jump/../x.adoc` with `jump` a symlink outside | `toAbsolutePath().normalize()` reads `repo/x.adoc`, a different file than the operating system resolves: the defect class D2(a) fixed for targets, left for the document itself | minor |
| L3-4 | `AsciidocFormatter.java:202-205` (re-read) | a repeated cell mixing default and `a` styles | a `format.blank-line` warning on a line the formatter does not change, so `check` never goes clean for that table even after `format` | minor |
| L3-5 | `BlockTracker.java:422-424` (leaf) | a line `...` after a paragraph | `isBlockTitle` accepts a dot followed by any non-whitespace, an ellipsis included; the paragraph before a list then gets no blank line. By memory Asciidoctor excludes a second dot; not run | minor, not shown |
| L3-6 | `BlockTracker.java:700-706,765-767` (leaf) | `12345678901*\|` | `positiveInt` falls back to one for a digit string longer than an int where `2000000000*\|` clamps to a million; the layout arithmetic cannot overflow | info |
| L3-7 | `BlockTracker.java:463-466` (leaf) | any table closer | the closing `\|===` counts one spurious default cell on the layout popped next; harmless today, spends budget | info |
| L3-8 | `AsciidocFormatterTest.java:575-690` (leaf) | shared CI hardware | two-second `assertTimeoutPreemptively` bounds may flake or hide a regression; not run | info, not shown |

**Layer 3 not shown by reading:** L3-1 and L3-2 are derived from the code's arithmetic and were not measured (both are labelled HYPOTHESIS in PLAN-AR-24's claim labels and measured first there); L3-5 needs a run of Asciidoctor; L3-8 needs the CI hardware.

**Layer 3 verdict:** findings — 4 (L3-1 major, L3-2 to L3-4 minor); not shown by reading — 4 (L3-5, and the unmeasured wall-clock of L3-1 and L3-2 and L3-8). A "no defect found" read: `PathConfinement.classify` (`:217-250`) assumes monotonic prefix resolvability, which holds for every failure class read; the binary-search bounds are correct.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md Code Standards | absence is `Optional`, never a `@Nullable` return; `Optional` only a return type | conforms | `AsciidocLinkChecker.java:852,913`, `PathConfinement.java:217,261` |
| CLAUDE.md Code Standards | a record of four or more components carries `@Builder` | conforms | `BlockTracker.java:53`, `PathConfinement.java:125`, `AsciidocLinkChecker.java:131,151`; `Classification` (two) keeps its constructor |
| CLAUDE.md Code Standards | hand-written `equals`/`hashCode` has a contract test | conforms | `Separator` is a record; the exemption applies |
| CLAUDE.md Code Standards | `package-info` with `@NullMarked`; every public type documented | conforms | no new package; the new types carry Javadoc with `@since` |
| CLAUDE.md Code Standards | assertion messages of 20 to 60 characters | conforms | read by eye through the added assertions, not counted exhaustively |
| CLAUDE.md Code Standards | test data from `cui-test-generator`; a literal only where it is the contract and the test says so | deviates (minor) | the new tests use literal file names and AsciiDoc documents without saying so; only `realDeniedProbeIsClassifiedInside` uses `CoreGenerators` |
| CLAUDE.md Code Standards | no Mockito or Hamcrest, no new hand-written double, no AAA phase comments | conforms | seams are lambdas |
| CLAUDE.md Dependencies | no new dependency or plugin | conforms | no `pom.xml` in the diff |
| CLAUDE.md Dependencies | pre-1.0: no compatibility shims | conforms | `Detailed`'s constructor is widened with no retained three-argument form (consequence: L2-5) |
| Spec PLAN-AR-21 | Expected Surface and Standing Constraints | deviates | eight `pm-workflow` files outside the surface (L2-8); `asciidoctor-block-cases.tsv` listed but unchanged (its column is now asserted by the test) |
| Spec PLAN-AR-21 R10 and R11 | each code claim fails at the head with a failing run id; ADR 006 extended | not_shown_by_reading | ADR 006 is extended in place (conforms); the failing-run ids are not checkable by reading (L2-7) |

## Minors kept here (no deliverable)

Which severities stay in this record is the `default` profile's decision (**Handling leftovers**: "minors and infos stay in the landing record"); R22 point 1 agrees.

| Finding | Severity | File:line |
|---------|----------|-----------|
| L3-3 `normalize()` before the bounded read of the checker's own document | minor | `AsciidocLinkChecker.java:198-200` |
| L3-4 the mixed-style warning on a line the formatter does not change | minor | `AsciidocFormatter.java:202-205` |
| L3-5 `isBlockTitle` accepting an ellipsis line (not shown) | minor | `BlockTracker.java:422-424` |
| L3-6 `positiveInt` falling back to one for a long digit string | info | `BlockTracker.java:700-706` |
| L3-7 a spurious default cell counted on the closing delimiter | info | `BlockTracker.java:463-466` |
| L3-8 the two-second wall-clock bounds of the tests (not shown) | info | `AsciidocFormatterTest.java:575-690` |
| the literals of the new tests | minor | `AsciidocFormatterTest.java`, `AsciidocLinkCheckerTest.java` |
| L2-6 `HandWrittenDoubleScanTest` named by the narrative, not in the diff; L2-7 the cited failing-run commit is #1082; L2-8 the eight `pm-workflow` files | record only | (see Layer 2) |

## Metrics and Anomalies

- Tokens: `unknown` (the lane measured none; recorded as an unobserved fact, not a zero). `plugin_version` is `unknown` too.
- Duration: the first failing run is stamped 2026-12-18 22:35 and the landing message 2026-12-19T15:02:24Z, about 16.5 hours of wall time over four deliverables.
- Anomalies: twelve CodeRabbit triggers over the run with quota refusals waited out; the base was force-rebased during the run and the branch rebased onto it (`0631e56ed`); coverage first failed after the rebase on stale JaCoCo data (`clean verify -Pcoverage` green); a macOS `/var` symlink broke `EpicWorktreeTest.deletedWorktreeRecreated` locally and was handled with a temporary `argLine` that is not in the merged tree; a full-package run was killed at 2031 s. The completeness check reports the landing incomplete: `total_tokens` and `plugin_version` are `unknown`.

## Routing and Merge Behavior

- Review: required reviewer `coderabbit` (quota-limited); `sourcery` refused for its monthly allowance. The lane reports 0 unresolved threads, 0 body findings, `merge_allowed`. Re-read by the orchestrator at 2026-12-19T17:51Z with `runbook_lane review-gate --pr-number 1090 --required-reviewer coderabbit`: `unresolved_review_threads=0`, `review_body_findings_total=0`, `review_body_findings_handled=0` (complete), `merge_allowed: true`, `all_handled` — equal to the landing's numbers, so no difference needs a time classification. `review_body_findings_handled` is **not re-verified** (0 of 0; the lane's progress file is not readable from here). Two CodeRabbit review-body notes the lane left unfixed (the per-table work budget and the backslash-separator escape parity) are the layer-3 findings L3-1 and L3-2: the gate read them as no finding, and they are now deliverable 1 of PLAN-AR-24.
- CI/merge: through the merge queue as `391af3ae9` after two rounds of Sonar fixes; PR head `0631e56ed`, rebased onto the rewritten base. The PR's own five unresolved threads on #1066 (created four minutes after that merge) carried the content of this plan's deliverables 1 and 2 and stay open on GitHub; their content is now shipped.
- Halt-answer provenance: none (the lane asked no operator question; the question tool was never invoked; the guard is `none on this harness (unenforced)`, so no "all kept" claim is made).
- Sonar: the landing says `sonar_open_new_issues=0`, gate `ok`. Re-read: `gate-status` for PR 1090 reports `OK` with six conditions green (new coverage 87.4, new duplication 0.0, ratings 1) at analysed revision `0631e56ed`, the lane's head. `read_open_issues` returns `undecidable` (`head_revision_unavailable`; a merged PR has no head to verify), so the open count is **not re-verified**, not a difference. `sonar_rest search` (no status filter) lists nine issues on the PR in `BlockTracker` and `AsciidocLinkChecker` (S3776, S6885 twice, S9435, S6878, S6397, S1192, S3776, S6218), which match the rounds the narrative says were fixed; their status is not shown by that verb.

## Reconciliation Actions

- [x] row `status` → `shipped` — `orchestrator queue --transition PLAN-AR-21 --status shipped`
- [x] row `pr` stamped — `orchestrator queue --set-row PLAN-AR-21 --field pr --value 1090`
- [x] row `landing` stamped — `orchestrator queue --set-row PLAN-AR-21 --field landing --value landings/PLAN-AR-21.md`
- [x] row `plan_marshall_plan_id` stamped — `rb-ar-21-documentation-verbs-fourth-leftovers`'s lane name `ar-21-documentation-verbs-fourth-leftovers` (the sender carries it)
- [x] epic.md narrative reconciled against the queue rows (Shipped line, the AR-20 defect entry retired, the AR-21 findings entry, the incomplete-landing defect; no watch, `cleanup_owed` is false)
- [x] PLAN-AR-24 staged (WS-02, three deliverables) and its four observed claims persisted as `corroborated` through `corpus set-verdict`
- [x] resume anchor updated in `resume_anchor.md`
- [x] `queue-view.md` regenerated

## Follow-Ups

The routing applied is R22 point 3 and the `default` plan profile (`standards/plan-profiles/default.md`, **Handling leftovers** and **Creating plans**): a layer-3 defect is reported to the operator in the same turn and never fixed inline; a major, a false claim and a test that cannot fail become a deliverable; minors stay in this record.

- **PLAN-AR-24** (new, WS-02, `documentation-verbs-fifth-leftovers`, staged, three deliverables): 1 the table work budget per document, the linear escape check and the claims about both (L3-1 major, L3-2, L2-9); 2 the statements of the guide, the ADR and the specification against the recorded runs and the code (L1-1, L1-2, L1-3, L2-2, L2-4, L2-5); 3 the three tests that cannot fail for their claim (L2-1, L2-3, the KMP positive-match control). No staged plan held the location (PLAN-AR-22 and PLAN-AR-23 hold other packages), so one specialised leftover plan, none asked, no design question owed. Its surface overlaps PLAN-AR-21's 9.5 (now shipped) and PLAN-AR-18's 1.0 (the watch and traceability appends, no prompt).
- Owed outside (R24), to `plan-marshall-mcp`: the recompile for the widened `PathConfinement.Detailed` record (L2-5), carried into the owed-outside register by PLAN-AR-24 deliverable 2(f).
- The local `main` of the primary checkout is diverged from the rewritten history (the lane's own residue note: `switch-and-pull` refused); a hard reset to `origin/main` is the operator's act and is already in the anchor.
- Landing completeness: `total_tokens` and `plugin_version` unknown, recorded as an Open Defect in `epic.md`.
