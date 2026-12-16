# PLAN-AR-16: The documentation verbs read bounded, derive the section id Asciidoctor derives, keep a clean file unchanged and say what they could not check

epic: pm-mcp-core-architecture
workstream: WS-02
lane: runbook
package: domain-extensions-and-architecture (task of the package PLAN-AR-08 closes; no new package row)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-AR-16-documentation-verbs-hardening.md` and is queued as one row file in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries nothing the spec does not hold.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-architecture/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and which rules you apply.

Rules that apply to this plan: R01, R02, R05, R06, R07, R08, R10, R11, R13, R14, R19, R20, R23, R24. R12 only if a deliverable needs a log record (none expected).

Plan parameters:

- R06 developer documentation: `pm-core/doc/developer/core-domain.adoc` (exists, extended); ADR directory `pm-core/doc/adr/core-domain/` (next free number at outline time, R11).
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `javadoc`, `junit-core`, `cui-testing` and `ref-asciidoc`; say in the first progress note which you read.
- Every Done-when claim below fails at the head of `main` (`012be969f`) with a failing run id before its fix (tests first, R10), except where a deliverable says it changes text only.

## Objective

PLAN-AR-03 (#985) shipped the three documentation verbs `asciidoc.verify-links`, `asciidoc.format` and `asciidoc.validate` and the leftovers of the PLAN-AR-06 landing. Its landing record (`landings/PLAN-AR-03.md`) found three majors and a set of minors in the new package that no plan owns: the link checker reads every document whole and does not confine the document it checks; it derives a section id that is not the one Asciidoctor derives; the formatter changes a clean file that has a block title or a compound block; and a target outside the roots, which this repository's own links to the sibling documentation repository are, is an error the verb cannot tell from a broken link. This plan closes them and the smaller defects beside them, so the three verbs can run over the real documentation.

## Provenance

- PLAN-AR-03 landing of 2026-12-16 (`landings/PLAN-AR-03.md`, PR #985, merge `012be969f`): L1-1 and L2-1 to L2-7 (deliverables 1 to 3), L3-1 to L3-6 (deliverable 4), L1-2 and the test and watch findings (deliverable 5). The eight review threads the bot left unresolved at the merged head (`AsciidocFormatter:173`, `AsciidocLinkChecker:65,87,407,426,461`, `AsciidoctorDiagnostics:110,121`) were judged from the code; each names a real defect or limit and each sits in a deliverable below.
- Staged by the orchestrator under R22 point 3: no staged plan holds the documentation package, so this is the one specialised leftover plan; five deliverables, the cap of a plan staged from scratch.
- Design decision taken by the orchestrator at confidence 75 (deliverable 1(f)); the operator may reverse it.

## Deliverables

Five deliverables, one commit per concern, in this order. Each re-reads its points at the head of `main` first and says in the progress note what it found.

1. **The link checker reads bounded, confines the document it checks, derives Asciidoctor's section id, keeps a target outside the roots apart from a broken one, and bounds what it says (tests first, R10; with its documentation).**
   - Done when: (a) `AsciidocLinkChecker.java:124` (the checked document) and `:385` (an anchor target) read through `BoundedDocumentRead` (1 MiB), an oversized document gives one `asciidoc.unreadable` finding that names the limit and an oversized anchor target says "oversized", not "unreadable" (the same note in `CrossRefDocuments.java:358-361`, which maps both outcomes to one text), and the checked document itself goes through `PathConfinement` so a symlinked document outside the roots is refused; a test with a document of `MAX_BYTES + 1` bytes and one with a symlink out of the root each fail under `Files.readString`; (b) `sectionId` (`:423-427`) derives the id as Asciidoctor does (lower case, every character outside letters, digits, `_` and `-` removed, then a space, `.` and `-` translated to the separator `_` and a run squeezed to one): `Pre-1.0 Notes` gives `_pre_1_0_notes` and `Three-Layer Analysis` gives `_three_layer_analysis`, and a test with those two headings and a reference to each shows today's false positive and false negative; the same function serves the thread at `:407`; (c) every finding message passes through `DiagnosticText` (the D5 sanitiser) and is bounded: a token of 10 000 characters, a control character and a bidirectional character in a target and the `IOException` message of a failed read (which can carry an absolute path) give a bounded single-line message without the path, and `data:` is an external prefix (`:89-90`) so `image::data:image/png;base64,...[]` is no missing target; (d) the macro patterns (`:62-66`) neither backtrack quadratically nor match mid-word: a line of 100 000 repetitions of `xref:a[` and one of `<<` finish within a stated bound, and `see image: foo[x]` and a word ending in `xref:` are no macro (`IMAGE` and `XREF` take the word-boundary guard `LINK` has at `:64`, and an escaped `\xref:` is not checked); (e) one block tracker serves the checker (`:430-477`) and the formatter (`AsciidocFormatter.LiteralBlocks`, `:286-329`, a verbatim copy today, so a fix needs two edits): a delimiter starts in column 0, an indented run of four or more `-`, `.`, `+` or `/` is a literal paragraph and flips nothing, and a Markdown-style fence of three backticks is a listing block whose `{attr}` and macros are not checked; the built-in attribute list (`:79-87`) carries the intrinsic attributes Asciidoctor documents (`blank`, `deg`, `pp`, `cxx` among them) and no name that is not one (`copy`, `reg`, `trade`, `mdash`, `ndash`, `ellipsis`, `cpp-version`), each checked against the Asciidoctor documentation and cited in the ADR; (f) a target outside the roots (a `link:`, `image::` or `include::` whose confined resolution is `Refused`) is reported with its own rule `asciidoc.target-outside-roots` at severity WARNING, naming the target as written, and is never opened or checked for existence (decided by the orchestrator at confidence 75: this repository's own documents hold `link:../../plan-marshall-documentation/...` sibling links in 228 files, the project instructions call such links the convention, and the verb answered ERROR for every one of them; a warning keeps the confinement, opens nothing outside and lets a caller that enrols the sibling checkout as a root get the full check); a missing target inside the roots stays `asciidoc.target` ERROR; a test shows each; the ADR core-domain/006 and `01-four-axis-architecture.adoc` § Documentation Domain Verbs state the rule.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
2. **The formatter leaves a clean file unchanged and reports every change it makes (tests first, R10).**
   - Done when: (a) `insertBlankLines` (`AsciidocFormatter.java:165-182`) does not class a block title (`.Steps`, `.Table title`) as a paragraph, and does not insert a blank line before the closing delimiter of a compound block (`====`, `****`, `____`, `--`) or between a wrapped list-item continuation line and the next item; a clean file with a titled listing block, a titled table, a titled list, a compound block and a wrapped list item is returned unchanged with no finding (`clean.adoc` and `blank-line.adoc` hold none of these today, so no test can fail on it); (b) a CRLF or lone CR line ending is a finding (`format.line-ending`, one per changed file, naming the first line) and `format` and `check` agree, so `check` no longer reports a CRLF file clean while the formatted text differs on every line (`:72`; `AsciidocFormatterTest.java:97-115` pins the normalisation and never that it is reported); (c) trailing whitespace inside a literal or listing block is left unchanged (`:130-143` strips it today, altering verbatim content such as diff context lines) and reported by no finding; the tracker is the one of deliverable 1(e); (d) a test per case fails under today's code and a matched control with the same text outside the block changes as before. Each claim fails at the head of main with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **The diagnostics parser and the invocation say what they could not parse and cannot be turned into an option (tests first, R10).**
   - Done when: (a) a line with a recognised `asciidoctor: WARNING|ERROR: ` prefix whose body has no `: ` separator (`AsciidoctorDiagnostics.java:108-110`) is not dropped when another line parsed: the outcome carries it as a finding of the rule `asciidoc.unparsed` and a test with one parsed and one unparsable line shows both, where today the unparsable one vanishes; (b) an exit code other than 0 and 1 (a kill, a timeout) with at least one parsed line is `failed_unparsed` with the exit code named, not `Findings` (`exitCode` is read only when no finding exists, `:87`); a test with exit 137 and one parsed line; (c) `AsciidoctorDiagnosticsTest` has the case it lacks: exit 1 with parsed findings gives `Findings` (changing `findings.isEmpty() && exitCode != 0` to `exitCode != 0` at `:87` keeps every test green today, and it must not), and a recognised line mixed with an unparsable one; (d) the public `parse(stderr, exitCode)` (`:73-75`) takes the file as a parameter and no longer builds a finding with file `""`, the first-segment-has-a-space heuristic no longer attributes `asciidoctor: ERROR: failed: details` to the file `failed`, and the message is bounded and sanitised (`DiagnosticText`); (e) the argument vector ends with `--` before the file (`AsciidoctorInvocation.java:60`), so a file whose name starts with `-` is never an option, pinned by a test with `-x.adoc`; `ready()` (`:100-102`) has no caller in main or test code and is removed or used; (f) the vector's interpreter is absolute: `AsciidoctorInvocation` refuses a relative `executablePath` (today it rests on the enrolment contract, `ProjectEnrolment.java:468` requires a non-empty path only), with a test. Each claim fails at the head of main with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **The narrowing's evidence row, the shim, the bounded read's pin and the oversized anchor name what they are (tests first, R10).**
   - Done when: (a) `DomainNarrowing.java:60,67-69` keeps a domain through `!overProvisioned && hasEvidence` and gives it a GLOB row with count 0, which is not matched, so with an always-on row of another domain `rows.noneMatch(matched)` holds at `:80-82` and `FLOOR_ONLY` is set although a non-floor domain was kept on detection evidence: the row of such a domain counts as matched evidence and `FLOOR_ONLY` is not set; `keepsDomainWithEvidenceOutsideDeliverables` (`DomainNarrowingTest.java`, about `:310`) asserts the rows and the flag, and deleting the second occurrence of the clause at `:68` fails it (it asserts the domains only today); `deliverableMatchCount` (`:97-118`) is a copy of `DomainDetector.globMatches` (`DomainDetector.java:149-160`) that ignores `isDisabled` and `chainOfferable`: one function serves both, a test with a disabled domain; (b) the two-argument constructor of `WorkspaceDiscoveryContext` (`:54-56`, compatibility shim of "PLAN-AR-01 shape", its one caller `DerivationMergeTest.java:63`) is removed against the pre-1.0 rule, ADR core-architecture/003 `:26-29` and `core-architecture.adoc` (about `:73`) no longer say it stays, the canonical constructor's Javadoc (`:59-60`) says what the code does for a null `jobFacts` and `edgeResolverJobs` (accepted, empty) and the components carry `@Nullable` under `@NullMarked`; (c) `DomainOverridesReaderTest.java:209-230` pins `readBounded(stream)` only: inlining `stream.readAllBytes()` plus a length check back into `read(Path)` (`DomainOverridesReader.java:127-130`) leaves it green, so a test through `read(Path)` with a strict stream double fails under that change; (d) `BoundedDocumentReadTest` has a case where `Files.size` reports a size within the limit and the stream is longer (the path at `BoundedDocumentRead.java:115-119` is reached only by a file that grows between the checks, so `readNBytes` replaced by `readAllBytes` stays green), and the result type's visibility is documented (`Result` is public with package-private members, so a caller outside `core.domain` cannot match it). Each claim fails at the head of main with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
5. **The specification, the watch and the tests say what the verbs do and are able to fail (text and tests; leftover of PLAN-AR-03 L2-3, L2-5 to L2-7).**
   - Done when: (a) the verb table of `01-four-axis-architecture.adoc` § Documentation Domain Verbs (condensed at `:111-131` into one paragraph) states again the rules a reader checks there: the closed formatter rule keys with the rule of each, the argument vector, the stderr forms the parser accepts, the "absolute path and SHA-256 digest" requirement of the enrolment and the anchor id forms; (b) a watch entry in `doc/implementation-watch/domain-extensions.adoc` states the runtime half of the deleted `PM-WATCH-EXT-37`: the confined job starts `argv[0]` only after it verified the enrolled interpreter and script digests and never through the shebang, owed to the assembly (R24); the vector test covers the data and not the start; (c) `AsciidocLinkCheckerTest` has a symlink inside the root that points outside it (the escape test at `:176-193` is lexical, so a plain `startsWith(root)` check would pass it too), an external-URL test that fails when a fetch happens silently (a counting `URIBuilder`-free seam or a source scan for the network classes), a heading with `-` and `.`, a `data:` image, an indented delimiter, a long line and an oversized document; (d) the test literals of `BoundedDocumentReadTest.java:46-48` and the `CrossRefResolversTest` additions come from `Generators` or name why the literal is the contract in the display name or a one-line comment; (e) ADR core-domain/006 states the five decisions of deliverables 1 to 3 (outside-roots warning, one block tracker, bounded and sanitised findings, Asciidoctor's section id with its source, the `--` marker), and `core-domain.adoc` (the developer guide of the package) is extended. Each test claim fails at the head of main with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: documenter

## Standing Constraints

- Owed outside (R24), to `plan-marshall/plan-marshall-mcp`: the primitive registration of the three verbs, the confined job that writes the plan worktree for `asciidoc.format`, the job run of `asciidoc.validate` and the start of `argv[0]` after the digest check (deliverable 5(b)); the documentation review role and vocabulary skills.
- Out of scope: the `asciidoc.validate` job runner and anything in `pm-runtime`; the Asciidoctor behaviour beyond the section id and the intrinsic attributes named above.
- Operator decisions owed (R07): none. Settled by the orchestrator: deliverable 1(f) at confidence 75; the operator may reverse it before the plan is emitted or through the mailbox once it runs.
- ADR rule (R11): next free number at outline time (core-domain/006 is extended where it holds the decision, a new record only for a new decision), renumbered against `origin/main` before finalize.
- No dependency or plugin is added; `pom.xml` is not edited; no new hand-written test double.
- Build: `verify -Ppre-commit` (rewrites reviewed and committed), targeted `-Dtest` and per-module `pm-core` runs, `verify -Pcoverage`, `verify -Pintegration-tests -pl pm-core -am` green.
- Sonar: where `runbook_lane resolve` reports `sonar: configured`, the open-finding read at the head is `0`, or each remaining finding's key is selected for dismissal by the operator and transmitted with `sonar_rest transition`; `unknown` for a failed read, never `0`.

## Claim Labels

- OBSERVED: `AsciidocLinkChecker.java:124` and `:385` read with `Files.readString(..., UTF_8)`; the target path alone goes through `PathConfinement.confine` (`:345`); `sectionId` (`:423-427`) strips `.` (`NON_SECTION_ID`, `:73`) and keeps `-`; `BlockTracker` is at `:430-477`; the macro patterns are at `:62-66`.
  - verdict: corroborated | checked_at: 012be969f8063ba2d257dba874d3d04d1db609f5 | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: the lines read at the merged head by the orchestrator
- OBSERVED: `AsciidocFormatter.insertBlankLines` (`:165-182`) inserts a blank line when `isParagraph(current) && startsBlock(next)`; `isParagraph` (`:184-188`) excludes `[`, `:`, `//`, `=` and `|` lines and no block title; `LiteralBlocks` (`:286-329`) is a copy of the link checker's tracker.
  - verdict: corroborated | checked_at: 012be969f8063ba2d257dba874d3d04d1db609f5 | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: `:165-192` read; the copy by the leaf reading, not re-compared line by line
- OBSERVED: the documentation of this repository holds `link:../` sibling links into `plan-marshall-documentation` in 228 files (`grep -rl plan-marshall-documentation --include='*.adoc' doc pm-core/doc` gives 228 at the merged head); the project instructions say "Links here are relative, also into the documentation (sibling paths)"; the roots of the checker are the enrolled root and its live worktrees (`AsciidocLinkChecker.java:118-129`).
  - verdict: corroborated | checked_at: 012be969f8063ba2d257dba874d3d04d1db609f5 | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: the count and `check` read by the orchestrator; the 332-hit figure of the leaf is not re-counted
- OBSERVED: the unresolved bot threads at the merged head are 8 (`review-gate` of #985: `unresolved_review_threads 8`), against `unresolved_review_threads=0` in the landing message; the diagnostics, formatter and link-checker lines the leaf judged are in deliverables 1 to 3.
  - verdict: corroborated | checked_at: 012be969f8063ba2d257dba874d3d04d1db609f5 | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: `runbook_lane review-gate --pr-number 985` read; the thread text was not read (third-party content)
- OBSERVED: `DomainNarrowing.java:60,67-69,80-82` and `DomainDetector.java:149-160`; `WorkspaceDiscoveryContext.java:54-56` and its one caller `DerivationMergeTest.java:63`; `DomainOverridesReader.java:127-130`; `BoundedDocumentRead.java:110-119`.
  - verdict: corroborated | checked_at: 012be969f8063ba2d257dba874d3d04d1db609f5 | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: read by the leaf at the merged head; the shim's caller by the landing of PLAN-AR-06
- Settled (orchestrator, 2026-12-16): a target outside the roots is a WARNING with its own rule (75).
  - verdict: corroborated | checked_at: 012be969f8063ba2d257dba874d3d04d1db609f5 | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: the count of sibling links and `AsciidocLinkChecker.java:344-346`

## Expected Surface

- `pm-core/src/main/java/de/planmarshall/core/domain/documentation/AsciidocLinkChecker.java`
- `pm-core/src/main/java/de/planmarshall/core/domain/documentation/AsciidocFormatter.java`
- `pm-core/src/main/java/de/planmarshall/core/domain/documentation/AsciidoctorDiagnostics.java`
- `pm-core/src/main/java/de/planmarshall/core/domain/documentation/AsciidoctorInvocation.java`
- `pm-core/src/main/java/de/planmarshall/core/domain/documentation/BlockTracker.java` (new; name at outline)
- `pm-core/src/main/java/de/planmarshall/core/domain/BoundedDocumentRead.java`
- `pm-core/src/main/java/de/planmarshall/core/domain/CrossRefDocuments.java`
- `pm-core/src/main/java/de/planmarshall/core/domain/DomainNarrowing.java`
- `pm-core/src/main/java/de/planmarshall/core/domain/DomainDetector.java`
- `pm-core/src/main/java/de/planmarshall/core/domain/DomainOverridesReader.java`
- `pm-core/src/main/java/de/planmarshall/core/domain/WorkspaceDiscoveryContext.java`
- `pm-core/src/test/java/de/planmarshall/core/domain/documentation/AsciidocLinkCheckerTest.java`
- `pm-core/src/test/java/de/planmarshall/core/domain/documentation/AsciidocFormatterTest.java`
- `pm-core/src/test/java/de/planmarshall/core/domain/documentation/AsciidoctorDiagnosticsTest.java`
- `pm-core/src/test/java/de/planmarshall/core/domain/documentation/AsciidoctorInvocationTest.java`
- `pm-core/src/test/java/de/planmarshall/core/domain/BoundedDocumentReadTest.java`
- `pm-core/src/test/java/de/planmarshall/core/domain/CrossRefResolversTest.java`
- `pm-core/src/test/java/de/planmarshall/core/domain/DomainNarrowingTest.java`
- `pm-core/src/test/java/de/planmarshall/core/domain/DomainOverridesReaderTest.java`
- `pm-core/src/test/java/de/planmarshall/core/architecture/DerivationMergeTest.java`
- `pm-core/doc/developer/core-domain.adoc` [append]
- `pm-core/doc/developer/core-architecture.adoc` [append]
- `pm-core/doc/adr/core-domain/006-the-documentation-verbs-and-their-finding-shape.adoc`
- `pm-core/doc/adr/core-architecture/003-axes-a-and-b-are-declarative-over-the-validated-descriptor.adoc`
- `doc/specification/domain-extensions/01-four-axis-architecture.adoc`
- `doc/implementation-watch/domain-extensions.adoc` [append]
- `doc/Traceability.adoc` [append]

Fixture documents live below `pm-core/src/test/resources/` and are written for the test (the outline lists each file when it creates it; R19 allows a new fixture file beside its test).

Not surface (R19): `pm-runtime/`, `pm-providers/`, `pom.xml`, `pm-core/src/main/java/de/planmarshall/core/domain/DomainDescriptorValidator.java` (PLAN-AR-15).

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic: none (R23).
- Sibling plans: PLAN-AR-15 changes `DomainDescriptorValidator` and detection in `core.domain` and appends to `core-domain.adoc`; deliverable 4 here changes `DomainNarrowing`, `DomainDetector` and `WorkspaceDiscoveryContext`, so the two are not parallel on `DomainDetector` if AR-15 touches it. PLAN-AR-08 reads `WorkspaceDiscoveryContext` and `DiscoveryJobOutput`; deliverable 4(b) removes a constructor with one test caller, so PLAN-AR-08 and this plan are sequenced when `cross-check` says so.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-architecture/plans/PLAN-AR-16-documentation-verbs-hardening.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
