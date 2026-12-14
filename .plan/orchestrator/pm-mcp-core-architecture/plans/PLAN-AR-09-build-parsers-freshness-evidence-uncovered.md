# PLAN-AR-09: The build-neutral freshness derivation, the failure evidence per class and the changed lines without coverage

epic: pm-mcp-core-architecture
workstream: WS-03-gate-honesty-and-build-chain
lane: runbook
package: build-parsers-and-gate-honesty (tasks 2, 4 and 5)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-AR-09-build-parsers-freshness-evidence-uncovered.md` and is queued as one row file in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-architecture/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R01, R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R19, R20. R12 applies because the failure evidence may log; R14 applies if a deliverable changes `pm-runtime`.

Plan parameters:

- R06 developer documentation: `pm-core/doc/developer/core-build.adoc` (exists, extended) and `pm-core/doc/developer/core-store.adoc` (exists, for the envelope record); ADR directories `pm-core/doc/adr/core-build/` and `pm-core/doc/adr/core-store/` (next free numbers at outline time, R11).
- R12 log message holder: `CoreLogMessages` (`PM_CORE`), only if a message becomes necessary.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `javadoc`, `junit-core` and `cui-testing`; say in the first progress note which you read.

## Objective

Build three further pure parts of the gate honesty of a build, on the model PLAN-AR-04 and PLAN-AR-10 establish. First, the build-neutral derivation of the Worktree Freshness Gate: from the latest succeeded build row and the changed paths classified by the build map, a gate is `fresh` on build-neutral changes alone and `stale` with named paths otherwise, plus the derivation of the build row's members. Second, the failure envelope of the evidence directory: its record, codec and the gathering of the `build` class and the generic tail parser. Third, the line records of the coverage parsers and their join with the plan's changed lines into `uncovered_changes` with its causes.

## Provenance

- Package task 2 of `build-parsers-and-gate-honesty` (the build-neutral derivation): deliverable 1. It builds the pure derivations; the row writer and the `baseline_red` acceptance are PLAN-AR-11. The members of `ChangeLedgerRecord` the task names already exist (`head`, `dirty_paths`, `test_files`, `failed_tests`; `ChangeLedgerRecord.java:62`); their consistency with schema and codec is PLAN-AR-11 (old PLAN-V2-290 folded there).
- Package task 4 (the failure evidence per class): deliverable 2, in-repo scope only (see Standing Constraints).
- Package task 5 (the changed lines without coverage): deliverable 3.
- PM-WATCH-JOB-26 (evidence gathering) and PM-WATCH-JOB-49 (the changed lines): covered here where their guards are tested.
- The removal of the reconcile stamp is left to the change-ledger reconcile, which no package of the index builds (the package states it); it is not carried.
- Leftover of PLAN-AR-14 (landing 2026-12-13, `landings/PLAN-AR-14.md`, B3): deliverable 4; it shares the failure envelope and the `build` gathering with deliverable 2.
- Leftover of PLAN-AR-10 (landing 2026-12-14, `landings/PLAN-AR-10.md`, L3 parsers and L2 label claim): deliverables 5 and 6; they edit the four output parsers and `PopulationCheck` that PLAN-AR-10 landed, which this plan builds on.

## Deliverables

Six deliverables, one commit per concern, in this order (the fifth and the sixth are leftovers of PLAN-AR-10, appended under R22 point 3). Each re-reads its points at the head of `main` first and says in the progress note what it found.

1. **The build-neutral freshness derivation (tests first, R10).** A pure rule over the latest succeeded build row of a notation: the changed paths are `git diff --name-only <head>..HEAD`, the paths the status reports as changed now and, when the build ran on a dirty tree, every path dirty then; the build map (`BuildMap` and `RoutePrecedence`, PLAN-AR-02) classifies each; when every path is routed build-neutral the notation is `fresh` with the basis `build_neutral_since_build`, otherwise `stale` with the reason `tree_modified_since_build` naming the paths; the other stale reasons (`last_build_failed`, `no_successful_build`, `missing_module_build`, `unrecognized_build_notation`, `ledger_unreadable`) keep their own causes and are never reported as `tree_modified_since_build`. The derivation of the build row's members from its inputs is pure here too: the `HEAD`, the paths dirty at build time, the test files the plan changed against `base_ref` with the digest of the plan's own diff of each, and the identities of the failed tests of the parsed result. The inputs (the three path lists, the diffs) arrive through seams; no `git` call is made.
   - Done when: a change of build-neutral paths alone keeps the notation `fresh` with `build_neutral_since_build`; any other change, including a dirty build's own dirty paths, makes it `stale` naming them; each stale reason has its fixture; a `last_build_failed` row is never reported as `tree_modified_since_build`; the derived members are the fixture's. Each fails at `820d9a5c` (no freshness rule) with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The failure envelope, its record and codec, and the `build` gathering (tests first, R10).** `FailureEnvelope` with a codec over the existing schema `failure-envelope.schema.json` (members `format_version`, `failure_id`, `gather_job_id`, `gather_state_id`, `class`, `kind`, `source`, `file`, `line`, `message`, `fingerprint`, `excerpt_uri`, `baseline`, `gate`, `waivable`, `recorded_at`), proven by a schema parity test; the plan's evidence directory writes `plans/<plan_id>/evidence/failures.jsonl` append-only and the excerpts as untrusted, redacted files. The `build` class gathering reads the failed build's ledger row and parsed diagnostics and yields `compile`, `test`, `quality_gate`, `arch_gate` envelopes, and one `unparsed` envelope with the log tail as excerpt for a `failed_unparsed` build; the generic tail parser yields `unknown`. The `fingerprint` is the value PLAN-AR-04 defines, never a second normalisation. A non-waivable failure is marked `waivable: false`.
   - Done when: an envelope round-trips through its codec and validates against the schema block (a parity test), a `failed_unparsed` build yields one `unparsed` envelope with its excerpt, each kind of the `build` class is produced from its fixture, the tail parser yields `unknown`, an excerpt passes the ingestion validator, through an excerpt-validator port declared in `pm-core` and implemented by `pm-runtime`'s `IngestionValidator` (`pm-core` may not depend on `pm-runtime`; settled, grilling 2026-12-11, over 70 %), before it is stored, and the `fingerprint` equals the verdict engine's for the same failure. Each fails at `820d9a5c` with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **The line records of the coverage parsers, `uncovered_changes` and the documentation of the three parts (tests first, R10).** The coverage parsers keep line records (JaCoCo `sourcefile` lines with no covered instruction, Cobertura and LCOV lines with zero hits) beside the percentages; a pure join maps the report's file names to repository paths through the module's source roots and intersects them with the changed-line set recorded at job start, yielding `uncovered_changes` per file, or `not_derived` with the cause `file_not_reported`, `no_line_data` (the Istanbul summary; the same run's LCOV report is read when it exists) or `stale_report` (a report older than the job); an empty list is recorded only when the report names every changed file and marks every executable changed line as run. `GateFacts` (PLAN-AR-04) and the `gate_facts` block of `job-record.schema.json` gain the member `uncovered_changes`, a required member (verify first that no writer persists `gate_facts` before PLAN-AR-11's step; grilling pass 6, 2026-12-11, over 70 %), in one commit with `JobRecordSchemaParityTest` (the block is closed, `additionalProperties: false`, and has eight required members at `820d9a5c`). Documentation inside this deliverable (R06, R05): the three sections of `core-build.adoc`, `core-store.adoc` for the envelope, ADRs (the freshness inputs, the evidence directory, the line-record model and the `gate_facts` extension), the condense of `job-runtime/03-parsers-and-gates.adoc` §§ Evidence Gathering and Changed Lines without Coverage and of the Worktree Freshness Gate text, the amendment or deletion of PM-WATCH-JOB-26 and -49 where covered, and the Traceability rows.
   - Done when: a changed file the report does not name, an Istanbul summary alone and a report older than the job are each `not_derived` with their cause; a covered change gives an empty list and one with two bare ranges gives its two ranges; a file or line the plan did not change never appears; the schema accepts the member and `JobRecordSchemaParityTest` fails when the member is changed in the schema alone. Each fails at `820d9a5c` with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
4. **The failure envelope carries the verdict engine's fingerprint and kind, proven against the real gathering (tests first, R10; leftover of PLAN-AR-14, layer 1).** PLAN-AR-14 fingerprints a diagnostic by a category-to-kind table (`FailureFingerprint.kindOf`, 15 categories) that it chose itself: nothing in this repository defines that table, the cut-then-normalise order or the unit of the 400 bound for the envelope producer, and `FailureFingerprintTest` compares two functions of the same class, so a producer that disagrees would pass. This plan builds the producer (deliverable 2), so it proves the agreement through its own gathering and states the table in the specification for the second producer. Re-read the points at the head of `main` first (landing record `landings/PLAN-AR-14.md`, B3).
   - Done when: for every Category the envelope that the build gathering of this plan writes for a diagnostic of that category carries the kind and the fingerprint input that FailureFingerprint.of(Diagnostic) computes, asserted through the real gathering and codec and not against the test's own copy of the table (FailureFingerprintTest compares the two functions of the same class only, so a producer that disagrees passes); the category-to-kind table (15 categories: 5 compile, 1 test, 7 quality_gate, 2 unparsed, none arch_gate at 6fa4bed5) and the order cut-then-normalise with its unit (code points) are stated in the specification where the closed kind set and the 400 bound are listed (03-parsers-and-gates.adoc:131 lists only the set), so that the other producer (plan-marshall-mcp) can follow them; the debatable entries (NPM_ERROR and IMPORT_ERROR as compile, TEST_COLLECTION_ERROR and OPENREWRITE_INFO as quality_gate) are confirmed or changed at the outline with the operator. Each fails at the head of main with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
5. **A module counts as examined only on evidence that it was compiled or tested, in each of the four parsers (leftover of PLAN-AR-10; tests first, R10).**
   - Done when: (a) Maven: a log of `clean`, `validate` or `package -DskipTests`, which prints a lifecycle line and a reactor row for every project and compiles and tests nothing, no longer gives a Measured population that PASSes a footprint (the population reads compiler or surefire evidence, or such a log is `UNKNOWN`), with a matched control over a `test` run; (b) Gradle: a `NO-SOURCE` or `SKIPPED` outcome on a compile or test task names no module, as the Maven `SKIPPED` row already does, a run with `-x test` that printed only compile tasks is stated in ADR 019 as compiled but not tested or refused, and two projects whose last path segment is equal (`:a:core`, `:b:core`) are not collapsed into one label that covers both; (c) pyproject: a log in which the tests of module b passed and those of module a failed no longer names b MISSING, and a fully passing run no longer reads `UNKNOWN` for a module it ran, or ADR 019 and `core-build.adoc` state in one sentence that pyproject can never pass the check and say why; a ruff or mypy finding alone is no evidence that a test ran; (d) Jest and pytest: a suite under `tests/unit/` for a footprint module `src`, and suites of `packages/a` and `packages/b` that share the label `packages`, are named in ADR 019 with the label each gives, and a `FAIL` header of a suite that did not execute a test is not an examined module; (e) each of these tests fails under the one-line mutation the reading named: removing the compile prefix in the Gradle task predicate, dropping the ruff modules from the pyproject population, and removing either the lifecycle source or the reactor-row source of the Maven population, each with its own test. Each fails at the head of main with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
6. **The module label has one stated contract with the footprint module, and the three places that say it aligns with TestScopeDivergence.moduleForPath say what the code does (leftover of PLAN-AR-10; tests first, R10).**
   - Done when: (a) the Javadoc of `SkippedTest.moduleOf`, the class Javadoc of `SkippedTestTest` and the amendment of ADR 018 no longer say that the label is the one `TestScopeDivergence.moduleForPath` uses: `moduleForPath` reads the segment after `marketplace/bundles/` or after a test root and answers none otherwise, `moduleOf` reads the first segment, so `test/foo/x.py` is `foo` for the one and `test` for the other, and the three texts say that, pinned by a test that feeds both functions the same path; (b) one contract states which label of each family (Maven project name, Gradle last project segment, Jest and pytest first path segment) the caller maps to a footprint module, where the mapping lives and how a label that no footprint module can match (`.`, `..`, an absolute path's first directory, a Windows path) fails, and a test shows a PASS reached through a mapped label and not through two identical literals; the design decision (who maps: the parser, `PopulationCheck`, or the settlement of PLAN-AR-11) is asked at the outline; (c) `PopulationCheck.evaluate` trims a footprint label as `Measured` trims its own, and an empty footprint with a Measured population states its verdict, each pinned by a test; (d) `ParsedBuild` refuses a null `examinedPopulation` as its Javadoc says, or its Javadoc says it coerces to `Unknown`, pinned either way. Each fails at the head of main with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

## Standing Constraints

- Out of scope: the examined population and the side state as PLAN-AR-10 landed them (the evidence each parser reads, the label contract and the guards of `PopulationCheck` are its leftovers, deliverables 5 and 6); the gate facts and the verdict engine (PLAN-AR-04); the settlement step, the row writer, the `baseline_red` acceptance and the consistency of the build-only members (PLAN-AR-11); the rendering of `uncovered_changes` to the model (only when the line verdict failed for a module of the footprint; routing is the closure epic); the removal of the reconcile stamp.
- In-repo scope of the evidence task: the `review`, `qgate`, `analysis`, `ci` and `merge_conflict` gatherings overlap the remediation units of the closure epic (PLAN-CL-41) and the provider contracts of the providers epic; this plan builds the envelope, the directory and the `build` class and the generic tail parser only. Settled (grilling pass 6, 2026-12-11): PLAN-CL-41 deliverable 2 builds the pure gathering of `ci`, `analysis`, `review`, `merge_conflict` and `qgate` and compiles against this plan's `FailureEnvelope`, codec and fingerprint; the landing message names those five as PLAN-CL-41's.
- Owed outside: PLAN-PV-01 (providers epic) supplies the status and merge-base the freshness derivation consumes; the diff of the changed lines is not PV-01's but PLAN-PV-09 deliverable 2 (`git.diff`, revision to revision), and the changed-line set is the worktree against the merge base, so the capture stays the seam `ChangedLineSet` declared here and its implementation is owed to the providers epic or the assembly (settled, grilling 2026-12-11, over 70 %); the excerpt-validator port is a functional interface of `core.build` shaped so that the assembly wires `pm-runtime`'s `IngestionValidator` to it by a lambda (`excerpt -> validator.validate(excerpt).refused()`), so no adapter class is owed in `pm-runtime` and the wiring is the assembly's (grilling pass 6, 2026-12-11, over 70 %). The assembly registers the settlement step that calls these derivations.
- Operator decisions owed (R07): none. The changed-line capture is the seam `ChangedLineSet`; the validator is a port (grilling 2026-12-11).
- ADR rule (R11): next free numbers of `core-build` and `core-store` at outline time, renumbered against `origin/main` before finalize; never assume a number. Format versions stay 1 (R13), except where the closed `gate_facts` block gains its member (a member of the same format version, stated in the ADR).
- No dependency or plugin is added; `pom.xml` is not edited; no new hand-written test double; fixtures are plain files derived at a recorded commit of the sibling checkout where an original exists, no test runs Python.
- Build: `verify -Ppre-commit` (rewrites reviewed and committed), targeted `-Dtest` and per-module `pm-core` runs, `verify -Pcoverage`, `verify -Pintegration-tests -pl pm-core -am` green.
- Sonar: where `runbook_lane resolve` reports `sonar: configured`, the open-finding read at the head is `0`, or each remaining finding's key is selected for dismissal by the operator and transmitted with `sonar_rest transition`; `unknown` for a failed read, never `0`.

## Claim Labels

- OBSERVED: no freshness rule exists: `ChangeLedger` only keeps ordered rows and no class of `pm-*/src/main` holds `tree_modified_since_build` or `build_neutral_since_build`; the ledger record carries `head`, `dirty_paths`, `test_files`, `failed_tests` (`pm-core/src/main/java/de/planmarshall/core/store/ChangeLedgerRecord.java:48-62`) and the kind `BASELINE_RED` (`:100`).
  - verdict: corroborated | checked_at: a6fe02b01cd5c025834af9541fcd2f20444dba99 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: no tree_modified_since_build or build_neutral_since_build in src/main; ChangeLedgerRecord.java:48-62, :100 BASELINE_RED
- OBSERVED: the decision that the freshness gate derives from the build row and that the reconcile stamp goes is ADR `pm-core/doc/adr/core-store/093-the-freshness-gate-derives-from-the-build-row-and-the-stamp-goes.adoc` (the last `core-store` ADR is 093 at `820d9a5c` and 097 at `5e1cef34`); deliverable 1 builds on it and cites it instead of re-deciding.
  - verdict: corroborated | checked_at: a6fe02b01cd5c025834af9541fcd2f20444dba99 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: core-store ADR 093 exists; the last-ADR parenthetical is historical, core-store is at 110
- OBSERVED: the freshness text is `doc/specification/phase-workflows/03-q-gate-and-execute.adoc:257-259`: statuses `fresh`, `exempt`, `stale`, `undecidable` and the stale reasons.
  - verdict: corroborated | checked_at: a6fe02b01cd5c025834af9541fcd2f20444dba99 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: 03-q-gate-and-execute.adoc:257-259 holds the statuses and stale reasons
- OBSERVED: `failure-envelope.schema.json` exists in `pm-core/src/main/resources/de/planmarshall/core/store/` with eleven required members, `format_version` among them, and no Java codec or evidence-directory class exists in `pm-*/src/main`; `UnparsedEvidence` exists in `core.build`.
  - verdict: corroborated | checked_at: a6fe02b01cd5c025834af9541fcd2f20444dba99 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: failure-envelope.schema.json:6 eleven required members; no codec or evidence-directory class; UnparsedEvidence.java:49
- OBSERVED: the coverage parsers (`JacocoReportParser`, `CoberturaReportParser`, `LcovReportParser` and `IstanbulSummaryParser` in `core.build`) return `CoverageItem`/`CoverageReport` with percentages only and no line records.
  - verdict: corroborated | checked_at: a6fe02b01cd5c025834af9541fcd2f20444dba99 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: CoverageItem.java:33-36 and CoverageReport.java:28 carry percentages and missed method names, no line records
- OBSERVED: the `gate_facts` object of `job-record.schema.json:124-` is closed with eight required members and has no `uncovered_changes`; `JobRecord.gateFacts` is raw text (`JobRecordCodec` writes it unchanged), so the member is a schema change plus a `GateFacts` member.
  - verdict: corroborated | checked_at: a6fe02b01cd5c025834af9541fcd2f20444dba99 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: job-record.schema.json:124 gate_facts closed, 8 required, no uncovered_changes; JobRecord.java:92,106 raw text; GateFacts.java:52
- OBSERVED: `GitOperations` offers no status, no merge-base and no diff operation (`GitOperations.java:35-163`); the specified working-tree hash is `worktree_sha` (`pm-provider-git`'s `WorktreeShaDigest`). **Update 2026-12-13 (cleanup, re-grounded at `1a46e55e`):** `GitOperations` now offers `status`, `mergeBase`, `diff` and `worktreeSha` (#856 and #872 of the providers epic; `worktreeSha` was there before), so the statement that it offers none no longer holds; `WorktreeShaDigest` of `pm-provider-git` is unchanged.
  - verdict: corroborated | checked_at: a6fe02b01cd5c025834af9541fcd2f20444dba99 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: GitOperations.java:48,61,147,217 offer worktreeSha, status, mergeBase, diff; WorktreeShaDigest exists; update holds
- OBSERVED: `GateFacts` and the `fingerprint` are defined by PLAN-AR-04, which this plan reuses and extends; the edge to PLAN-AR-04 is declared under Dependencies and Sequencing.
  - verdict: corroborated | checked_at: a6fe02b01cd5c025834af9541fcd2f20444dba99 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: GateFacts.java:52 and FailureFingerprint.java:24-48 exist, landed by PLAN-AR-04
- HYPOTHESIS: the generic tail parser and the failure excerpts reuse `UnparsedEvidence` — verify-first at its fields; a mismatch is recorded in the ADR.
  - verdict: unverifiable | checked_at: a6fe02b01cd5c025834af9541fcd2f20444dba99 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: hypothesis to settle at the outline: UnparsedEvidence.java:49 has excerpt and excerptUri, no mismatch visible
- OBSERVED (re-grounding 2026-12-11): `BuildMapRole` is `PRODUCTION`/`TEST`/`CONFIG` only; a build-neutral path is one whose winning route carries `BuildClass.NONE` (zero build jobs, `BuildClass.java:18-34`), classified through PLAN-AR-02's `RoutePrecedence`. Update 2026-12-14 (analyze, PLAN-AR-02 landed at `fd7a2947e`): `RoutePrecedence(BuildMap)` exists in `core.discovery` (`RoutePrecedence.java:32`), `classify(path)` answers `Optional<Claim(domain, entry)>` (`:48,66`) and `entry.buildClass()` carries `NONE`; the fail-closed `BuildMapReader` reads the map.
  - verdict: corroborated | checked_at: a6fe02b01cd5c025834af9541fcd2f20444dba99 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: BuildMapRole.java:26-30 three roles; BuildClass.java:18-34 NONE is zero build jobs; no RoutePrecedence yet (PLAN-AR-02 in flight)

## Expected Surface

- `pm-core/src/main/java/de/planmarshall/core/build/FreshnessGate.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/build/FreshnessVerdict.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/build/BuildRowMembers.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/build/ChangedLineSet.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/build/ExcerptValidator.java` (new; the validator port, the name fixed at the outline)
- `pm-core/src/main/java/de/planmarshall/core/build/UncoveredChanges.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/build/CoverageLineRecords.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/build/JacocoReportParser.java`
- `pm-core/src/main/java/de/planmarshall/core/build/CoberturaReportParser.java`
- `pm-core/src/main/java/de/planmarshall/core/build/LcovReportParser.java`
- `pm-core/src/main/java/de/planmarshall/core/build/CoverageReport.java`
- `pm-core/src/main/java/de/planmarshall/core/build/GateFacts.java`
- `pm-core/src/main/java/de/planmarshall/core/build/FailureGathering.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/build/TailParser.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/store/FailureEnvelope.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/store/FailureEnvelopeCodec.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/store/EvidenceDirectory.java` (new)
- `pm-core/src/main/resources/de/planmarshall/core/store/job-record.schema.json`
- `pm-core/src/test/java/de/planmarshall/core/build/FreshnessGateTest.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/build/UncoveredChangesTest.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/build/FailureGatheringTest.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/store/FailureEnvelopeSchemaParityTest.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/store/EvidenceDirectoryTest.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/store/JobRecordSchemaParityTest.java`
- `pm-core/doc/developer/core-build.adoc` [append]
- `pm-core/doc/developer/core-store.adoc` [append]
- `pm-core/doc/adr/core-build/NNN-the-freshness-gate-is-a-pure-rule-over-the-build-row.adoc` (new; number at outline, R11)
- `pm-core/doc/adr/core-build/NNN-the-coverage-parsers-keep-line-records.adoc` (new; number at outline, R11)
- `pm-core/doc/adr/core-store/NNN-the-evidence-directory-and-the-failure-envelope.adoc` (new; number at outline, R11)
- `doc/specification/job-runtime/03-parsers-and-gates.adoc`
- `doc/specification/phase-workflows/03-q-gate-and-execute.adoc`
- `doc/implementation-watch/job-runtime.adoc`
- `doc/plans/build-parsers-and-gate-honesty.adoc`
- `doc/Traceability.adoc` [append]

Not surface (R19): `pm-core/src/main/java/de/planmarshall/core/store/ChangeLedgerRecord.java`, `ChangeLedgerCodec.java` and `change-ledger-record.schema.json` (PLAN-AR-11), `pm-runtime/` (the validator port is implemented there, outside this plan's surface unless the outline adds the adapter), `pm-providers/`, `doc/plans/README.adoc`, `pom.xml`.

- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/build/FailureFingerprint.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/build/FailureFingerprintTest.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/build/MavenOutputParser.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/build/GradleOutputParser.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/build/PyprojectOutputParser.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/build/JestOutputParser.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/build/MavenOutputParserTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/build/GradleOutputParserTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/build/PyprojectOutputParserTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/build/JestOutputParserTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/build/PopulationCheckTest.java`
- OBSERVED: `pm-core/doc/adr/core-build/019-the-examined-population-and-the-artifact-pattern-table.adoc`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/build/SkippedTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/build/SkippedTestTest.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/build/PopulationCheck.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/build/ParsedBuild.java`
- OBSERVED: `pm-core/doc/adr/core-build/018-the-skipped-test-record-drops-an-unlabelled-line-and-the-parsers-derive-one-module.adoc`

## Dependencies and Sequencing

- Depends on: PLAN-AR-02, PLAN-AR-04, PLAN-AR-14, PLAN-AR-10
- Waits outside this epic: PLAN-PV-01 (providers epic) for the real git answers behind the seams; the landing does not wait on it, the seams are tested with values.
- Sibling plans: PLAN-AR-04 defines `GateFacts` and the fingerprint that deliverables 2 and 3 reuse (dependency above); PLAN-AR-10 and PLAN-AR-11 edit `core.build` and `core-build.adoc` as well; PLAN-AR-11 reads this plan's `FreshnessGate` and adds the `baseline_red` acceptance for the same `worktree_sha`. The plans touching `core.build`, `GateFacts.java` and `job-record.schema.json` run one after another, never in parallel.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-architecture/plans/PLAN-AR-09-build-parsers-freshness-evidence-uncovered.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
