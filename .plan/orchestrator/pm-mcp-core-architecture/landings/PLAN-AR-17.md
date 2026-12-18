# Landing Analysis: PLAN-AR-17 — The documentation verbs, second round

epic: pm-mcp-core-architecture
workstream: WS-02
pr: #1049 (merge `5d89d139f59e486767011894a5c49e3c3bc37f42`, on `main`)

> Landing record for one shipped plan. Written by the `analyze` verb on 2026-12-18 from the inbox message `rb-ar-17-documentation-verbs-second-leftovers-001.md` (a runbook-lane landing, harness opencode, model deepseek-v4.1-flash/high), after verifying the claims against git, the read-side CI abstraction and the merged code. The facts block is complete except `total_tokens` and `plugin_version`, both `unknown`; the operator's word of 2026-12-13 ("ignore all the token numbers") applies and they are not recorded as a defect.

## Deliverable Fidelity vs Spec

PR #1049 is `merged` at `5d89d139f`, an ancestor of `origin/main`; the review gate re-read reports 0 unresolved threads, 0 review-body findings, `merge_allowed: true`. Its diff is 19 files, +1046/-270: `pm-core` (`core.domain`, `core.domain.documentation`, `core.store`), their tests and fixtures, the specification, the watch, the traceability, ADR core-domain/006, `core-domain.adoc`, and **one file of `pm-runtime`** (`RuntimeLogMessages.java`, a Javadoc edit; the spec put `pm-runtime` out of scope).

The lane reports `deliverables_done=4` of 5. The orchestrator's reading agrees.

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| 1. Linear scans (`EXPLICIT_ANCHOR_MACRO`, `HTML_TAG`) | shipped-as-specified | `addAnchorMacros`, `stripHtmlTags` and `nextClosePositions` replace the two regexes; `anchorMacroScanIsLinear` and `headingHtmlTagScanIsLinear` build a `MAX_BYTES` line, run under a 5 s preemptive timeout and assert a sentinel, so a skipped scan cannot pass |
| 2. Section id vs Asciidoctor | partly shipped; D2(c) not met | `sectionId` unchanged; ADR 006 corrected; `section-ids.tsv` (six titles) with `sectionIdAgreesWithRecordedAsciidoctorOutput`. D2(c) ("a test per title fails at head where the code disagrees") was unsatisfiable once the run showed the code right: a spec defect, honestly reported by the lane |
| 3. Confinement verdict | shipped-modified | `ConfinementOutcome.Reason.PROBE_DENIED`, `catch (AccessDeniedException _)` in `PathConfinement`, `resolve` in the checker, `xref:` and `<<file#id>>` outside the roots are WARNING `asciidoc.target-outside-roots`; messages and severities are wrong in two cases (L3-4, L3-5) |
| 4. Formatter grammar | shipped-modified | `startsBlock` asks `BlockTracker.isDelimiter`, `CompoundBlocks` gone, table/description-list/block-macro rules added across four CodeRabbit rounds; two clean-file cases still change (L3-1, L3-2) and the table-cell grammar is still kept twice (L3-7) |
| 5. Test and conformance fixes | shipped-modified | `@Nullable` record members, `DomainNarrowing` ALWAYS_ON row fix, `AsciidoctorInvocation` branch tests (mutation-after, claimed); two tests are weak (see Layer 2) |

**The lane report is false in one point.** It says four pre-commit rewrites (`BaselineRedRow.java`, `UncoveredChangesTest.java`, `ChangeLedgerRowStep.java`, `ChangeLedgerRowStepTest.java`) were committed in this PR. None of them is in the merged diff (checked: `git diff --name-only 5d89d139f^1 5d89d139f` lists 19 files and none of those four). `RuntimeLogMessages.java` is a hand edit (the enumerated reason list became a `{@link ConfinementOutcome.Reason}`), not a pre-commit rewrite. `ConfinementOutcome.java` is an Expected-Surface delta the lane declared; the spec's surface omitted it (spec defect). The final `verify -Ppre-commit` was not rerun after the review commits (the lane says so itself).

## Three-Layer Analysis

One read-only leaf (`execution-context-level-3`) read the landing by reading, and ran the operator's installed Asciidoctor 2.0.26 on the fixture titles and on edge titles; it ran no build and no test. The orchestrator re-read at the merge commit: the formatter blank-line rule (`AsciidocFormatter.java:234-251`), the confinement `resolve` and the message sites (`AsciidocLinkChecker.java:434-442,497-510`), `sectionId` (`:674-682`) and the 19-file list. Squash-merge hides commit order, so every "test-first, failing run id" claim is `not_shown` and rests on the lane's word.

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence |
|---------|-------|---------|----------|----------|
| L1-1 | The recorded Asciidoctor run refutes the spec's two hypotheses (untranslated underscore kept; `_` always prefixed) | checked | confirms | `section-ids.tsv` six rows; the leaf's own Asciidoctor 2.0.26 run reproduced all six; the code agrees on each |
| L1-1c | The fixture is a real run | not_shown | n/a | only the header comment says so; nothing in CI re-runs Asciidoctor |
| L1-1d | The six titles cover the trailing-separator case | checked | partial | only `Intro.`; a title ending in a literal `_` or `-` is not recorded |
| L1-2 | D2(c) contradicts D2(a) once the code is right | checked | confirms | spec text; the label "corroborated" compared the code to the ADR, not to Asciidoctor |
| L1-3 | Expected Surface omits `ConfinementOutcome.java`; `pm-runtime` is out of scope but is edited | checked | confirms | diff list |
| L1-4 | D3(a) says in-root failures "stay" ERROR `asciidoc.target`; at the base they were WARNINGs | checked | confirms | base `resolve` |
| L1-6 | D4, D5 and D2 bundle unrelated concerns | checked | confirms | spec |
| L1-7 | D3(c) was settled by the orchestrator at 72 (xref extension) | checked | info | a broken cross-repo `xref:` is now a WARNING, not an ERROR; reversible |

### Layer 2 — Implemented

D1(a)(c), D2(a)(b), D3(a)(b)(c)(d), D4(a)-(e), D5(a)-(d) are met by reading; D1(b), D2(c) are not shown or not met as above. Weak evidence: `externalUrlsYieldNoFinding` points at `127.0.0.1:9`, where a silent failed fetch also yields no finding, so "never opened" rests on an ArchUnit guard in another module; `brokenFixtureReportsTheNamedFindings` dropped the total finding count; `internalRecordsCarryNullableMembers` finds the nested classes by hard-coded name; the denied-probe tests are skipped under root and on Windows (`assumeFalse(isExecutable)`), so a mutation removing the `AccessDeniedException` catch passes on a root CI host; `fourBackticksDoNotOpenFence` covers the checker path only; `xref:` with `PROBE_DENIED` is untested. Characterisation tests that pass at the base: `sectionIdAgrees…`, three `PathConfinementTest` cases, the D5(c) tests, `deniedOutsideTargetProbeIsOutsideTheRoots` (already existed).

### Layer 3 — Correct

| Finding | Location | Trigger | Effect | Severity |
|---------|----------|---------|--------|----------|
| L3-1 | `AsciidocFormatter.java:245-251`, `:234-243` | a list continuation line `+` before a delimited block (`* item`, `+`, `----`, code, `----`) | `+` is classed a paragraph, the next line starts a block, a blank line is inserted after `+` and the attached block detaches: the write path changes the document; present at the base and not fixed although D4(b) says a clean file does not change | **major** (re-read by the orchestrator) |
| L3-2 | `:240-242` | multi-line table cell text before the closing `\|===` | blank line inserted before the closing delimiter (`closingCompound` protects compound blocks only, not tables) | minor to major, by reading, not run |
| L3-3 | `AsciidocLinkChecker.java:674-682` | `A &amp; B`, `!!!`, `link:` macros, `Foo -- bar`, decomposed accents | differs from Asciidoctor 2.0.26 (`_a_b` vs `_a_amp_b`, empty vs `_`, `_see_docs_now` vs `_see_linka_htmldocs_now`, `_foobar` vs `_foo_bar`, accent kept vs dropped) | minor (false `asciidoc.anchor` errors) |
| L3-4 | `:497-510` | denied probe of a directory inside the roots | reported "is outside the project roots", WARNING | minor |
| L3-5 | `:434-442` | symlink loop or over-long name | "does not exist inside the project root"; outside the roots it is now an ERROR (was WARNING) | minor |
| L3-6 | tests | root or Windows | denied-probe tests skip; the mutation passes | minor |
| L3-7 | `BlockTracker.java:192-202`, `:158-190` | quoted `separator="¦"`; a `[separator=…]` line not followed by a table; CSV/DSV lines | wrong separator, leaked `pendingTableSeparator`, misread cells; `isTableCellLine` in the formatter still duplicates `cellStyle` and the literal `"adehlmrsv"` | minor |
| L3-9 | `AsciidocFormatter.java:281-295,319-335` | prose with `::` anywhere (`Note::see [x]`) | read as a block macro or description term | info to minor |
| L3-11 | `core-domain.adoc`, specification | "A clean file is returned unchanged." | overclaim given L3-1, L3-2 | minor |
| L3-12 | `ConfinementOutcome.java:74` | `PROBE_DENIED` inserted mid-enum | ordinals shift; an exhaustive `switch` in `plan-marshall-mcp` would not compile | info |
| L3-8, L3-10 | `BlockTracker`, `anchor:` scan | CSV tables; `Character.isWhitespace` vs ASCII `\s` | edge differences | info |

Checked and found fine (leaf, with the orchestrator's re-read of the formatter and the resolver): both linear scanners are linear and equivalent to the old regexes on the traced shapes; the adversarial tests assert a sentinel; a refused probe never reaches `Files.exists`; messages name the token as written, never a path; `DomainNarrowing` keeps the ALWAYS_ON row and adds the RECORDED row once; `Resolution`/`AnchorLookup` carry `@Nullable` components.

## Standing-Rule Conformance

R01, R02, R05, R06, R07, R08, R10, R11, R14, R19, R20, R23, R24 named in the message; R12 not needed. Deviations by reading: a hard-coded cell-style set mirrors `BlockTracker` (L3-7); `pm-runtime` is edited although out of scope; the four claimed pre-commit files are absent. The lane's own residue: `verify -Pcoverage` fails at `pm-runtime` (0.79 branch ratio, 136 tests skipped on macOS; no `pm-runtime` logic changed), `verify -Ppre-commit` hit its time bound once (0 failed), two timing-bound tests failed under machine load and passed alone.

## Leftovers

All routed to **PLAN-AR-20** (WS-02, new, four deliverables): the formatter blank lines (L3-1, L3-2, L3-7, L3-9, L3-11), the section id beyond six titles (L3-3, L1-1d, L3-10), the confinement messages and the enum ordinals (L3-4, L3-5, L3-12), the four weak tests (L3-6 and the Layer 2 list). No staged plan holds the same location (PLAN-AR-18 is architecture queries, PLAN-AR-19 is `core.build`/`runtime.job`), so one specialised leftover plan under R22 point 3. Not taken and recorded here only: the spec defects of PLAN-AR-17, the unverifiable test-first claims, the false pre-commit statement, the `pm-runtime` Javadoc edit.

## Owed Outside

`plan-marshall/plan-marshall-mcp` (R24): unchanged from PLAN-AR-16, plus a recompile for the `ConfinementOutcome.Reason` change (L3-12).
