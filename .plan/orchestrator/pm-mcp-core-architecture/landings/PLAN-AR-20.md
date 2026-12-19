# Landing Analysis: PLAN-AR-20 — The documentation verbs, third round

epic: pm-mcp-core-architecture
workstream: WS-02
pr: #1066 (merge `5d640e97622dbe2a88a56289df80c9d4cb051ed2`, on `main`, merged 2026-12-18T15:50:33Z)

> Landing record for one shipped plan. Written by the `analyze` verb on 2026-12-18 from the inbox message `rb-ar-20-documentation-verbs-third-leftovers-001.md` (a runbook-lane landing, stamped 16:04:22Z, harness opencode, model deepseek-v4.1-flash/high), after verifying the claims against git, the read-side CI abstraction and the merged code. The facts block is complete except `total_tokens` and `plugin_version`, both `unknown`; the operator's word of 2026-12-13 ("ignore all the token numbers") applies and they are not recorded as a defect.

## Deliverable Fidelity vs Spec

PR #1066 is `merged` at `5d640e97`, an ancestor of `origin/main`; 17 files, +1342/-243, all in `pm-core` (`core.domain.documentation`, `core.store`), their tests and fixtures, the specification, the watch, the traceability, ADR core-domain/006, `core-domain.adoc` and `doc/plans/owed-outside.adoc`. No file of `pm-runtime` and no `pom.xml` is in it.

**The review gate, read now, reports `merge_allowed: false` with 5 unresolved threads. That is not a gate failure of the lane.** The merge commit is dated 15:50:33Z; the five CodeRabbit threads were created 15:54:04Z on the merge head `6f04b31be`, four minutes after the merge. The lane's `unresolved_review_threads=0` was true at the merge and is stale at its 16:04Z stamp. The real finding is the process one: the code of `ceeff0cbd` (`canonicalAncestor`, `decodeEntity`) landed after the bot's last review (`aac964b4d`), the lane judged "no re-trigger required for later heads", and the bot then found defects in that code. PLAN-AR-21 carries the instruction to re-trigger after the last code commit and read the gate after the last push.

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| 1. Formatter: `+` before a block, closing `\|===`, one table-cell grammar, quoted and leaked separators, `::` anchoring, clean-file wording | shipped-modified | `isParagraph` `:248-251` (`"+"` excluded), `needsBlankLine` `:237-246` (table closer protected), `BlockTracker.isTableCellLine` `:107-116` (one grammar, no `"adehlmrsv"` in the formatter), `asciidoctor-block-cases.tsv` (14 rows, re-run by the leaf, the classes agree); the `+` change regressed the attached-paragraph case (L3-1) |
| 2. Section id beyond six titles | partly shipped | `section-ids.tsv` has 16 rows, all 16 equal a fresh Asciidoctor run; `\p{M}`, the empty id, entities and inline macros are implemented; numeric references are decoded where Asciidoctor drops them (L3-4) and six more divergences are not named (L3-9) |
| 3. Confinement messages, severities, ordinal | shipped-modified | `ProbeAccess` seam (`PathConfinement.java:112-119`), `failurePhrase` `:514-523`, `PROBE_DENIED` last in `Reason`; the seam makes the denied-probe case run as root; the real-filesystem EACCES chain is now tested nowhere (the `@EnabledOnOs` tests were deleted) |
| 4. Four weak tests | shipped-modified | the throwing-seam fetch test with its control, the total count restored, `getDeclaredClasses()` over nested records (with a hard-coded role-name set), the seam for the denied-probe tests; the mutation evidence is the lane's word (squash hides it) |

Surface delta: `doc/plans/owed-outside.adoc` (+6, a recompile row) is not in the Expected Surface (R08 allows it; spec gap); `asciidoctor-block-cases.tsv` is covered by the fixture sentence; `PathConfinement.java` was marked `[append]` and was restructured (+126: public `Detailed`, `CanonicalizationFailure`, `confineDetailed`, package-private `ProbeAccess`).

## Three-Layer Analysis

One read-only leaf (`execution-context-level-3`) read the landing by reading and ran the operator's Asciidoctor 2.0.26 (stdin only, each title alone) on every claim about Asciidoctor; it ran no build and no test. The orchestrator re-read at the merge commit: the formatter's `isParagraph`, `nextListContext` and `needsBlankLine` (`AsciidocFormatter.java:224-256`), `canonicalAncestor` (`AsciidocLinkChecker.java:610-636`), `decodeEntity` (`:928-948`), the merge time and the review-gate threads. The five bot threads were read as third-party text (leads), every one confirmed independently by the leaf. Squash-merge hides commit order, so every test-first, failing-run and mutation claim is `not_shown`.

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence |
|---------|-------|---------|----------|----------|
| L1-1 | D1(e) says `isDescriptionListTerm` matched `::` anywhere | checked | refutes (half) | already needed whitespace or end of line at base (`AsciidocFormatter.java:281-300`); only the block-macro half was real |
| L1-2 | D1(a) "a line that is only `+` is never a paragraph" | checked | under-specified | silent on the attached-paragraph case, which produced L3-1 |
| L1-4 | Expected Surface omits `doc/plans/owed-outside.adoc`; `PathConfinement.java` marked `[append]` | checked | confirms | diff list |
| L1-5 | D2(b) "reduced as Asciidoctor reduces them" was not verified for numeric references | checked | confirms | Asciidoctor-run `A &#66; C` → `_a_c`, code `_a_b_c` |
| L1-6 | D3(c) offers "append or state no ordinal contract" and owes a recompile | checked | info | no `.ordinal()` or `switch` over `Reason` anywhere in the merge tree; the recompile row is a courtesy |
| L1-3, L1-7, L1-8, L1-9 | line citations exist; D1 bundles six concerns; both hypotheses; all Done-whens satisfiable | checked | mixed | one hypothesis half false (L1-1) |

### Layer 2 — Implemented

D3 and most of D4 are met; D1 is met as worded with a regression; D2 is partly met. Weak or missing evidence: the nested-table control cannot reach the closer protection (its inner line is a cell line); `formatterFourBackticksDoNotOpenFence` probably passes at the base; `asciidoctor-block-cases.tsv` column 1 (the recorded output) is never asserted; `probeDeniedIsTheLastReason` pins a position no consumer depends on; `internalRecordsCarryNullableMembers` hard-codes the role names (`Set.of("path","failure","target","reason")`), so `MacroScan.macro` is uncovered, and two assertions share one message; `deniedProbeXrefAndAngleTargets` covers the in-root case only; one `assumeFalse(isReadable)` test remains (`AsciidocLinkCheckerTest.java:755-762`); the `section-ids.tsv` header says 2026-12-17 for rows recorded on 12-18; the Javadoc of `AsciidocFormatter` (`:28-30`) still says unconditionally "a clean file is returned unchanged".

### Layer 3 — Correct

| Finding | Location | Trigger | Effect | Severity |
|---------|----------|---------|--------|----------|
| L3-1 | `AsciidocFormatter.java:228-251` | `* item`, `+`, `attached paragraph`, `* next` (also `.` and `1.` items, a multi-line attached paragraph) | `+` is no longer a paragraph, so `nextListContext` ends the list context; a blank line is inserted before `* next` where Asciidoctor renders the file as written. Not in `clean.adoc` or any test. At the base the `+` was a paragraph and this input was left alone | **major** (re-read by the orchestrator) |
| L3-3 | `AsciidocLinkChecker.java:610-636` (bot-lead 2) | a `link:` target with N components | one `Files.exists` per ancestor, each proportional to the path length: O(N·L) inside the 1 MiB read, against ADR 006's statement that every checker pattern is linear; `PathConfinement` itself stops at the first probe error, so this walk is new | **major** (availability; wall time not run) |
| L3-2 | `:610-636`, `PathConfinement.refusedPath` `:180-190` (bot-lead 1) | `link:jump/../loop-a`, `jump` a symlink outside | `normalize()` collapses `jump/..` textually where the OS resolves it through the link; the location is classified in-root (ERROR instead of the outside-roots WARNING) | minor |
| L3-4 | `:928-948` (bot-lead 3) | `A &#66; C`, `A &#x42; C`, `A&#32;B`, `A &#6; C` | Asciidoctor-run `_a_c`, `_a_c`, `_ab`, `_a_6_c`; code `_a_b_c`, `_a_b_c`, `_a_b`, `_a_c`; a false `asciidoc.anchor` error; ADR, guide and spec state the wrong rule | minor |
| L3-5, L3-6 | `BlockTracker.java:147-156,197-202`, `:320-331` (bot-leads 4, 5) | `[separator=;]` blank line `\|===`; `[format=csv,format=psv]` | Asciidoctor keeps the separator across a blank line and an attribute entry, and the last key wins; the code clears it and takes the first. The bot overstated the effect of the first (a false blank line, not a required finding) | minor |
| L3-7 | `AsciidocFormatter.java:237-246`; `explicitFormatOverridesCsv` | `\|foo` / `paragraph` / `* item` in a default cell | pre-existing: the inserted blank line splits one `<p class="tableblock">` into two in Asciidoctor; the test asserts the insertion | minor |
| L3-8 | `BlockTracker.java:185-186,213-219` | a `,===` or `:===` table | not read as CSV or DSV without `format=`; rows `x,y` become paragraphs | minor/info |
| L3-9 | `AsciidocLinkChecker.java:811-836` | `Use <b> tag`, `Release (C) notes`, `image:`, `footnote:`, `&abc123;`, a repeated `!!!` heading | six more divergences from Asciidoctor; the guide says "as Asciidoctor does"; only attribute scope is named out of scope | minor |
| L3-10, L3-12 | `:59-60` vs `:610-636`; `:594-597` | any refused outside path; `refusedAt == null` | the checker existence-checks and resolves ancestors of a refused path, against its own Javadoc; an unlocated refusal is read as in-root | minor/info |
| L3-11 | `:854`, `:904`, `PathConfinement.java:180` | n/a | three private `@Nullable` returns, against the repository rule | minor |
| L3-13, L3-14 | `BlockTracker.java:114,248`; `AsciidocFormatter.java:28-30` | a hostile multi-character separator; the class Javadoc | naive `indexOf` per line (not shown); the Javadoc overclaims | info / minor |

Checked and found fine (leaf): no quadratic or catastrophic regex; `reduceInlineMacros`, `stripHtmlTags`, `ENTITY_REFERENCE`, `addAnchorMacros`, `macroTargets`, `isDescriptionListTerm` are linear by reading; `"link:".repeat(n)` without brackets ends at once and `inlineMacroScanIsLinear` covers it; the formatter was idempotent on every traced input; no leak of a path in a message; `ConfinementOutcome.Reason` has no ordinal consumer in the repository.

## Standing-Rule Conformance

The lane read s4 and names R01, R02, R05, R06, R07, R08, R10, R11, R14, R19, R20, R23, R24; R12 not used. Its own rule deviations (exploratory shell `ps | grep`, `grep -n`, one `sed -n`) are reported by the lane and not rated here. The generic-exception clause of R20 was dropped at s5 (2026-12-18) and is not applied to this landing. Deviations by reading: three `@Nullable` returns (L3-11); the hard-coded role set and the ordinal pin in tests; `isBlockMacroName` mirrors Asciidoctor's list.

## Leftovers

All routed to **PLAN-AR-21** (WS-02, new, four deliverables; no staged plan holds `core.domain.documentation`, so one specialised leftover plan under R22 point 3): the formatter list context and table metadata (L3-1, L3-5 to L3-8, L3-13, L3-14), the linear classification (L3-2, L3-3, L3-10, L3-12 and the lost real-filesystem test), the section id (L3-4, L3-9), the hygiene (L3-11 and the tests of Layer 2). The five threads of #1066 stay open on a merged PR: replying to them is not the lane's or the orchestrator's act, their content is carried in PLAN-AR-21 and the operator may resolve them.

## Owed Outside

`plan-marshall/plan-marshall-mcp` (R24): unchanged from PLAN-AR-17; the recompile row for the `Reason` ordinal is a courtesy (no consumer depends on it).
