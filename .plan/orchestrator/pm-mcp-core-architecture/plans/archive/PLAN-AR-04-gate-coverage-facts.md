# PLAN-AR-04: The gate coverage facts, the test-scope divergence with skipped tests and the pure baseline verdict engine

epic: pm-mcp-core-architecture
workstream: WS-03-gate-honesty-and-build-chain
lane: runbook
package: build-parsers-and-gate-honesty (task 1)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-AR-04-gate-coverage-facts.md` and is queued as one row file in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-architecture/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R01, R02, R05, R06, R07, R08, R10, R11, R13, R19, R20. R12 only if a deliverable needs a log record (none expected). R10 binds in particular: `JobRecordSchemaParityTest` reads `job-record.schema.json`; that file stays byte-stable here.

Plan parameters:

- R06 developer documentation: `pm-core/doc/developer/core-build.adoc` (exists, extended); ADR directory `pm-core/doc/adr/core-build/` (next free number at outline time, R11; at `5e1cef34` the next free is 014, and PLAN-AR-09, -10 and -11 take numbers there after this plan).
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `javadoc`, `junit-core` and `cui-testing`; say in the first progress note which you read.

## Objective

Build the pure, server-side facts a gate result carries before a gate may be marked `fresh`: the gate scope and the coverage facts persisted as `gate_facts`, the detection of a run whose test filter excluded the tests of a modified module together with the `skipped_tests` record, and the verdict engine that separates baseline failures from plan-caused ones. All three are pure functions of `core.build`; the settlement step that applies them and stamps the ledger is PLAN-AR-11, the population and side-state checks are PLAN-AR-10.

## Provenance

- PLAN-V2-37 D2 (gate coverage, `GateFacts`): deliverable 1.
- PLAN-V2-37 D3 (test-scope divergence with `skipped_tests`): deliverable 2.
- PLAN-V2-55 D1 (the pure verdict engine with the fingerprint and the fail-closed rule): deliverable 3.
- PLAN-V2-37 D5 and PLAN-V2-55 documentation (the documentation of the implemented bullets): folded into deliverables 1 to 3 (R06); not a deliverable.
- PLAN-V2-37 D1 (examined population) and D4 (untracked side state): owned by PLAN-AR-10. PLAN-V2-55 D2 to D4: PLAN-AR-11.
- Package task 1 of `build-parsers-and-gate-honesty` (items 2, 3 and the pure part of 4 of the Gate Honesty Verification); PM-WATCH-GEN-2 (a guard is non-vacuous) applies to every guard written here.

## Deliverables

Three deliverables, one commit per concern, in this order. Each re-reads its points at the head of `main` first and says in the progress note what it found.

1. **The gate scope and the coverage facts, `GateFacts` (tests first, R10).** The gate scope is computed from the `module` argument, never the verb: absent means the whole tree, present means that module only; a module-scoped run of any verb never satisfies a whole-tree gate, and a whole-tree gate (`quality-gate`, `verify`, `coverage`, `arch-gate`) is satisfied only by a whole-tree run of that verb. The server-derived facts: `gate_coverage` (`COMPLETE`, `PARTIAL` with the degraded dimensions and reasons, `UNKNOWN`), `empty_scope` (neither a pass nor a gap), `structural_limits` per checked analysis kind (an unregistered kind is `UNKNOWN`, never omitted), `uncovered` split into `not_at_this_scope` and `not_by_this_gate` (`undeclared` without a declared scope, never an empty list), and a non-empty `parity_population`. A typed `GateFacts` carries all eight members of the `gate_facts` object of `job-record.schema.json` (the two this plan does not produce, `skipped_tests` of deliverable 2 and `side_state` of PLAN-AR-10, are typed here) and writes JSON text that `JobRecord.gateFacts` keeps unchanged. The ported expected values come from the original `_gate_coverage.py` and its suites at a recorded commit of the sibling checkout and are committed as plain files; no test runs Python.
   - Done when: a module-scoped run never satisfies a whole-tree gate and a whole-tree run of the same verb does; each of `COMPLETE`, `PARTIAL` (with its degraded dimension) and `UNKNOWN` is derived from its fixture; an unregistered analysis kind is `UNKNOWN`, never absent; the written object validates against the `gate_facts` schema block through `SchemaResource` (a `GateFactsSchemaParityTest`), and a non-empty `parity_population` is asserted. Each fails at `820d9a5c` (no `GateFacts`) with a failing run id. The fixture directory records the `plan-marshall` commit it was derived from.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **Test-scope divergence and the `skipped_tests` record (tests first, R10).** Detect and reject a run whose test filter flags or skipped-test properties excluded tests of a modified module. A test that skips itself at run time (an assumption, a skip marker, a missing fixture) is not a divergence: it is recorded in `skipped_tests` per module of the realized footprint with the reason the parser reads (`null` where the log gives none), blocks nothing, changes no `gate_coverage` and is never rendered. `ParsedBuild` carries no skipped-test names or reasons at `820d9a5c` (only the skipped count of `TestCounts`), so the model is extended and the extension is recorded in an ADR; a parser whose log gives no skip name records none and says so.
   - Done when: a run that filtered out the tests of a modified module is detected and a run that did not is not (matched control); a self-skipping test appears in `skipped_tests` with its reason, with `null` where none, and changes no `gate_coverage`; the ported expected values are the fixtures'. Each fails at `820d9a5c` with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **The baseline verdict engine, and the documentation of the three parts (tests first, R10).** The failure fingerprint (SHA-256 over class, kind, file and the normalised message, the same value as the failure envelope's `fingerprint`, so the normalisation is stated once in an ADR and the specification); the comparison of the plan's diagnostics with the base's by fingerprint into `baseline` and plan-caused; `baseline_debt` for a coverage failure in a module whose main sources the plan did not change (one non-blocking `info` finding per module, never fanned out); and the fail-closed rule: a base run or result that cannot be obtained or parsed attributes every diagnostic to the plan and says so in the gate's facts. Documentation inside this deliverable (R06, R05): `core-build.adoc` sections for the three deliverables, ADRs (the shape of `GateFacts`, the model extension of deliverable 2, the fingerprint), the condense of `job-runtime/03-parsers-and-gates.adoc` § Gate Honesty Verification items 2 and 3 and the pure part of item 4, the amendment or deletion of the watch items the guards cover, and the Traceability rows of PM-EXEC-6.
   - Done when: all-baseline, mixed, none-baseline and unobtainable-base inputs each give their verdict, and a fingerprint that differs by one normalised character is plan-caused (matched controls); a coverage failure in an unchanged module is one `baseline_debt` finding per module. Each fails at `820d9a5c` with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

## Standing Constraints

- Out of scope: the examined population and the side state (PLAN-AR-10); the proof sources, the baseline worktree, the `baseline_red` row, the freshness gate and the settlement step (PLAN-AR-11); the build-neutral freshness derivation, failure evidence and `uncovered_changes` (PLAN-AR-09); any change of the shipped `job-record.schema.json`.
- Owed outside: none from this plan. The assembly's registration of a settlement step is PLAN-AR-11's follow-up.
- Fixtures, not the sibling checkout: expected values are derived from the original at a pinned commit (the specification pins `88fcfc9ef`; re-verify at the head of `../plan-marshall`), committed as plain files, with the commit recorded in the fixture directory; no test runs Python or reads the sibling checkout.
- The `gate_facts` object is never rendered beyond `gate_coverage`, the degraded dimensions and `uncovered` (Hypermedia Format, Model-Facing Minimality): this plan only produces the facts.
- Operator decisions owed (R07): none. The normalisation of the fingerprint message is undefined in every source (`03-parsers-and-gates.adoc:141`, `failure-envelope.schema.json`); this plan defines it in its ADR and the specification, and either reading touches the same files, so no refine question is asked (settled, grilling 2026-12-11, over 70 %).
- ADR rule (R11): next free number at outline time, renumbered against `origin/main` before finalize; never assume a number.
- Format versions stay 1 (R13); no dependency or plugin added; `pom.xml` and `*.schema.json` files are not edited; no new hand-written test double.
- Build: `verify -Ppre-commit` (rewrites reviewed and committed), targeted `-Dtest` and per-module `pm-core` runs, `verify -Pcoverage`, `verify -Pintegration-tests -pl pm-core -am` green.
- Sonar: where `runbook_lane resolve` reports `sonar: configured`, the open-finding read at the head is `0`, or each remaining finding's key is selected for dismissal by the operator and transmitted with `sonar_rest transition`; `unknown` for a failed read, never `0`.

## Claim Labels

- OBSERVED: `JobRecord.gateFacts` is raw JSON text (`pm-core/src/main/java/de/planmarshall/core/store/JobRecord.java:106`, validated by `requireRawObject` at `:622`) and `JobRecordCodec` writes it unchanged (`JobRecordCodec.java:101,174`); no `GateFacts` type and no producer of `gate_coverage`, `skipped_tests` or `side_state` exist in `pm-*/src/main`.
  - verdict: corroborated | checked_at: 6fa4bed59fa686e67fd80a6cd7b4eb0046670839 | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: JobRecord.java:106 gateFacts raw JSON text, requireRawObject at :622, JobRecordCodec writes it unchanged; the ten gate types are all new files in the merge
- OBSERVED: the schema `pm-core/src/main/resources/de/planmarshall/core/store/job-record.schema.json:124-` defines `gate_facts` with eight required members, closed (`additionalProperties: false`); `JobRecordSchemaParityTest` loads it with `SchemaResource` (`pm-core/src/test/java/de/planmarshall/core/store/JobRecordSchemaParityTest.java:55-63`).
  - verdict: corroborated | checked_at: 6fa4bed59fa686e67fd80a6cd7b4eb0046670839 | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: job-record.schema.json:124 gate_facts has eight required members and is closed; the merge diff touches no schema file
- OBSERVED: `ParsedBuild` carries diagnostics, status, success marker, test counts and `noTestsRan` only (`pm-core/src/main/java/de/planmarshall/core/build/ParsedBuild.java:44-49`); `TestCounts.Measured` has a skipped count and no names (`TestCounts.java:46`).
  - verdict: corroborated | checked_at: 6fa4bed59fa686e67fd80a6cd7b4eb0046670839 | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: ParsedBuild.java:44-49 at the parent carries diagnostics, status, success marker, test counts and noTestsRan only
- OBSERVED: `core.build` holds the JVM, npm, python and TAP parsers and the four coverage parsers and no gate, fingerprint or verdict class (listing of `pm-core/src/main/java/de/planmarshall/core/build/`).
  - verdict: corroborated | checked_at: 6fa4bed59fa686e67fd80a6cd7b4eb0046670839 | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: the parent build package held no gate, fingerprint or baseline-verdict class; the two verdict-named types CoverageVerdict and RewriteVerdict are coverage and rewrite types, not a baseline verdict
- OBSERVED: the originals exist in the sibling checkout: `script-shared/scripts/build/_gate_coverage.py`, `_test_scope_divergence.py`, `_test_scope_targets.py` and the suites `test/plan-marshall/build-pyproject/test_gate_coverage.py`, `test_gate_coverage_parity_substrate.py`, `test_test_scope_divergence.py`.
  - verdict: corroborated | checked_at: 6fa4bed59fa686e67fd80a6cd7b4eb0046670839 | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: all five originals exist in the sibling checkout: _gate_coverage.py, _test_scope_divergence.py, _test_scope_targets.py, test_gate_coverage.py, test_test_scope_divergence.py
- OBSERVED: the canonical verb set of the specification has fourteen verbs including `coverage` and `arch-gate` (`job-runtime/02-confinement-and-environment.adoc:343-356`), but the Axis B enum `CanonicalBuildVerb` holds eight of them; the whole-tree gate verbs are a closed set named in `core.build`, and `CanonicalBuildVerb` is not widened.
  - verdict: corroborated | checked_at: 6fa4bed59fa686e67fd80a6cd7b4eb0046670839 | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: 02-confinement-and-environment.adoc:343-356 lists fourteen verbs; CanonicalBuildVerb holds eight and is not widened (GateScope.WholeTreeGateVerb names the whole-tree set)
- HYPOTHESIS: the original `_test_scope_divergence.py` classifies a scoped-versus-whole-tree outcome pair, while the specification item 3 speaks of test filter flags and skipped-test properties — verify-first at both texts (`job-runtime/03-parsers-and-gates.adoc:97`) and port what the specification states; a difference is recorded in the ADR.
  - verdict: corroborated | checked_at: 6fa4bed59fa686e67fd80a6cd7b4eb0046670839 | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: the original exposes resolve_test_scope and classify_divergence only and has no filter detection; spec item 3 at 03-parsers-and-gates.adoc:97 names filter flags; the port carries both
- HYPOTHESIS: "normalized message" of the fingerprint has no definition in the specification (`03-parsers-and-gates.adoc:141`, `failure-envelope.schema.json`) — verify-first; this plan defines it in the ADR and the specification.
  - verdict: corroborated | checked_at: 6fa4bed59fa686e67fd80a6cd7b4eb0046670839 | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: the fingerprint's normalized message is defined nowhere in the spec or failure-envelope.schema.json:19; ADR core-build/016 defines it

## Expected Surface

- `pm-core/src/main/java/de/planmarshall/core/build/GateScope.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/build/GateCoverage.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/build/GateFacts.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/build/GateFactsWriter.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/build/StructuralLimits.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/build/TestScopeDivergence.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/build/SkippedTest.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/build/FailureFingerprint.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/build/BaselineVerdictEngine.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/build/BaselineVerdict.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/build/ParsedBuild.java`
- `pm-core/src/main/java/de/planmarshall/core/build/MavenOutputParser.java`
- `pm-core/src/main/java/de/planmarshall/core/build/GradleOutputParser.java`
- `pm-core/src/main/java/de/planmarshall/core/build/JestOutputParser.java`
- `pm-core/src/main/java/de/planmarshall/core/build/PyprojectOutputParser.java`
- `pm-core/src/test/java/de/planmarshall/core/build/GateCoverageTest.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/build/GateFactsSchemaParityTest.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/build/TestScopeDivergenceTest.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/build/BaselineVerdictEngineTest.java` (new)
- `pm-core/src/test/resources/ported/gate/PROVENANCE.txt` (new)
- `pm-core/src/test/resources/ported/gate/gate-coverage-cases.json` (new)
- `pm-core/src/test/resources/ported/gate/test-scope-divergence-cases.json` (new)
- `pm-core/src/test/resources/ported/gate/baseline-verdict-cases.json` (new)
- `pm-core/doc/developer/core-build.adoc` [append]
- `pm-core/doc/adr/core-build/NNN-the-gate-facts-are-typed-and-written-as-the-schema-states.adoc` (new; number at outline, R11)
- `pm-core/doc/adr/core-build/NNN-the-parsed-build-carries-the-skipped-tests.adoc` (new; number at outline, R11)
- `pm-core/doc/adr/core-build/NNN-the-failure-fingerprint-normalises-the-message-once.adoc` (new; number at outline, R11)
- `doc/specification/job-runtime/03-parsers-and-gates.adoc`
- `doc/implementation-watch/job-runtime.adoc`
- `doc/plans/build-parsers-and-gate-honesty.adoc`
- `doc/Traceability.adoc` [append]

Not surface (R19): `pm-core/src/main/java/de/planmarshall/core/store/JobRecord.java`, `JobRecordCodec.java` and `job-record.schema.json` (read only; byte-stable), `pm-runtime/` (no runtime change here), `doc/plans/README.adoc`, `pom.xml`.

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic: none.
- Sibling plans: this plan's `GateFacts` carries all eight required members of `gate_facts`, `side_state` and the population among them; PLAN-AR-10 (population and side state) fills them through the public constructor without editing `GateFacts`, and extends `ParsedBuild` with the module list; PLAN-AR-11 reads `GateFacts`, the verdict engine and the fingerprint; PLAN-AR-09 adds `uncovered_changes` to `GateFacts` and the failure envelope reuses the fingerprint. All four edit `core.build` and `core-build.adoc`; this plan lands first (the others must merge the base branch first). The `ParsedBuild` extension of deliverable 2 and the one of PLAN-AR-10 (module list) touch the same record: the second plan merges the base and extends, never replaces.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-architecture/plans/PLAN-AR-04-gate-coverage-facts.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
