# PLAN-AR-42: A red run ends an older green

epic: pm-mcp-core-architecture
workstream: WS-06-recorded-red-leftovers
lane: runbook
runner: land-spec
package: none; before the adapter of `plan-marshall-mcp`, like PLAN-AR-38

> Staged plan spec, one shippable unit of work, ready for the `/land-spec` hand-off. Lives at `plans/PLAN-AR-42-a-red-run-ends-an-older-green.md` and is queued as one row file in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-architecture/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states (s8), and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run. Re-trigger the required reviewer after the last code commit and read the review gate again after the last push (`runbook_lane review-gate`) before you merge.**

Rules that apply to this plan: R01, R02, R05, R06, R07, R08, R10, R11, R13, R14, R18, R19, R20, R23, R24.

Plan parameters:

- R06 developer documentation: `core-build.adoc`, `runtime-job.adoc`, `workflow-execute.adoc`. ADRs: `core-build/026` (a gate of several jobs) amended; `core-build/023` and `runtime-job/033` corrected (deliverable 4).
- **Read the skills first (R20).** Those the deliverables name; say in the first progress note which you read.
- **Verify first.** Every claim below was read at `main` `2db5405a4` (2027-01-02), after PLAN-AR-38 (#1392). Re-read them at your start.

## Objective

Since PLAN-AR-38 a gate reads the rows of several jobs together. Two readers of these rows now overlook a later failure. Where the whole tree is required, a red run of one module no longer ends the older green of the whole tree, and the gate answers fresh. And the workflow passes over a later row that was recorded for another tree, so an older proof counts again. Nothing calls either reader in production yet; they have to be right before the adapter of `plan-marshall-mcp` does. This plan repairs both, closes two smaller gaps of the same landing, and corrects its documents.

## Provenance

- `landings/PLAN-AR-38.md`: L3-1, L3-2 (the two majors), L3-3, L3-4, L2-1 to L2-9.

## Deliverables

Four deliverables, one commit per concern, in this order. They do not build on one another.

1. **A later red ends an older green (tests first).** (a) `FreshnessGate`, whole tree required: a failed row of the same gate and build system that stands after the latest whole-tree row makes the gate stale with `last_build_failed`, whatever modules it names, unless a later green row or proof covers all of them. A later green row of one module changes nothing. (b) `GateRows` takes the latest row that covers first and compares its tree afterwards, as it did before #1392: where that row was recorded for another tree or for none, there is no proof. Rule (a) holds there too. `DeliverableBuildFate.owesRow` reads the same function and still writes the row a failed job owes. (c) The gate leaves out a row with `expect: red` and `GateRows` keeps it; find out whether a caller needs that. If none does, it goes, otherwise the Javadoc says why. (d) A `missing_module_build` verdict names every missing job with its gate, build system and modules. Today it names the first build system alone and mixes the modules of two gates.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
2. **A row of the whole tree needs a whole run (tests first).** A run whose build system has no module in the footprint gets a row of its whole tree, even when it was started with `-DskipTests` or a test filter: `ChangeLedgerRowStep.leftOutTests` asks for the footprint modules and finds none. For a gate that claims tests such a run gets no row. Check also whether a red run that stopped early can get such a row, and close it if so.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
3. **Only rows of ruff are read as ruff's (tests first).** PLAN-AR-38 reads a title that starts with a name. (a) The words of severity are no rule names: `error`, `warning`, `note`, `info`, `hint`, `help` and `fatal`. So `src/app.py:3:5: warning: deprecated call` of another tool files nothing. (b) A line of pytest's traceback (`E       src/app.py:3:5: …`) and the lines of ruff's `help:` block (`1 + …`, `2 - …`, `  - …`) are no rows either. (c) A rule name of one word still counts.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
4. **The documents and two tests say what holds.** (a) `FreshnessGate`, class Javadoc (lines 44 to 48): the latest row per module, not per notation. (b) _Gate Honesty Verification_ in `03-parsers-and-gates.adoc`: line 172 says that only a build system with standalone packages has a gate of several jobs, and line 169 is garbled. (c) ADR `core-build/023`: the Decision repeats itself, line 20 and the alternative state the rule ADR 026 replaced, and line 43 names a test that is gone. (d) ADR `runtime-job/033` (lines 39 and 69), the sentence of `runtime-job.adoc` that cites it, and the rows of `doc/Traceability.adoc` on this step still say "the latest row of the gate". (e) `DeliverableBuildFate.owesRow`: its Javadoc says "for no required module", the code asks for any. `VerifySweepVerdict`: "a build row after the proof ends it" is true again after deliverable 1. (f) A gate test mixes a green row with a proof and expects the basis `baseline_red`. (g) `JestOutputParserTest` gets a suite whose test failed and whose `afterAll` then threw, so that a test fails without the change of #1392 in `JestOutputParser` (line 256). (h) The unused parameter `ignoredReason` of `ChangeLedgerRowStepTest` goes.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:** (1) for a required whole tree, a green whole-tree row followed by a red row of one module at the same tree is stale with `last_build_failed`, in the gate and in `GateRows`; a later green row of that module makes it fresh again; a proof followed by a failed row of another or an unmeasured tree is no proof, and `VerifySweepVerdict` charges the step; one table of rows is given to both readers and their answers agree; a verdict over two gates and two build systems names each missing job with its gate; the first of these tests fails at the merge base; (2) a run of `maven:verify` with `-DskipTests` and one of `maven:module-tests` with `-Dtest=…` leave no row where the footprint holds npm modules alone, and the same run without them leaves its row; (3) the lines of clauses (a) and (b) file nothing and name no examined module, and the recorded logs of ruff give what they give today; (4) no sentence named in deliverable 4 is left, and each test it names fails when the code it covers is taken out (said in the pull request, per test).

## Standing Constraints

- **Runner (operator, 2027-01-02): the project skill `land-spec`** (`.claude/skills/land-spec/SKILL.md`). "The progress note" in this spec means its progress file. One pull request. No deliverable is left out: where a "Done when" cannot be met as written, the run asks the operator before the merge.
- **Settled (orchestrator, 2027-01-02):** a red row ends the green of the whole tree until a later row covers its modules, because the gate must not pass over a failure it can read (~80 %).
- **Settled (orchestrator, 2027-01-02):** the replaced test of PLAN-AR-38 stays replaced. Where modules are required, a later green row of another module changes nothing, and each row is checked against the live tree by itself (~85 %).
- Out of scope: the adapter that supplies the rows and the build systems (R24); rows of `ci_check:<name>`, which no code here writes; standalone npm packages (PLAN-AR-40).
- ADR rule: the next free number of each ADR directory at outline time (R11); look at the open pull requests for one that takes it.
- No dependency or plugin is added; no new hand-written test double. No test reads the specification (R10): the scan `DocumentReadScanTest` of each module fails for one, and a list this plan changes in the specification is changed in the test that holds it. Quality must not fall; no assertion is weakened.
- Build: `verify -Ppre-commit` (rewrites reviewed and committed; **run it again after the last review commit**), `verify -Pcoverage`, `verify -Pintegration-tests -pl pm-core -am` and `verify -Pintegration-tests -pl pm-runtime -am` green, run as `land-spec` says, the full `verify` at the head included. Where this line and `land-spec` differ on how a build is started, waited for or combined, `land-spec` holds. Every assertion carries a message of 20 to 60 characters.
- Known on `main`, not this plan's: on macOS `UnitPlacementTest` (three tests), `EpicWorktreeTest.deletedWorktreeRecreated` and `CreateScopeMovedDocumentsTest` (`completes`, `stoppedAndReconciled`) fail and pass on Linux; `land-spec` says how a full build is judged there.
- Review: `land-spec` says when a reviewer is triggered; this plan keeps the stricter form of its First Instruction. Every thread is replied to and resolved before the merge.
- Sonar: the open-finding read at the head is `0` and the quality gate is green before the merge; `unknown` for a failed read, never `0`. Issues are fixed in a pushed commit; the run dismisses none without the operator's word.

## Claim Labels

- OBSERVED: where the whole tree is required, `FreshnessGate` and `GateRows` accept only rows without modules, so a later failed row of one module is not seen — read at `coversModule` of both.
  - verdict: corroborated | checked_at: 2db5405a4 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: read at 2db5405a4 by the orchestrator
- OBSERVED: `GateRows.latestFor` leaves out rows of another tree before it takes the latest; before #1392 it took the latest and then compared the tree — read at both commits.
  - verdict: corroborated | checked_at: 2db5405a4 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: read at 2db5405a4 by the orchestrator
- OBSERVED: `leftOutTests` asks `TestScopeDivergence` with the footprint modules of the run's own build system, an empty set where there is none — read at `ChangeLedgerRowStep.java`.
  - verdict: corroborated | checked_at: 2db5405a4 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: read at 2db5405a4 by the orchestrator
- OBSERVED: only `error` and `note` are refused as names of a ruff rule — read at `isRuffTitleToken`.
  - verdict: corroborated | checked_at: 2db5405a4 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: read at 2db5405a4 by the orchestrator
- OBSERVED: no production code of this repository calls `FreshnessGate.evaluate` — by a search.
  - verdict: corroborated | checked_at: 2db5405a4 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: read at 2db5405a4 by the orchestrator

## Expected Surface

- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/build/FreshnessGate.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/build/FreshnessVerdict.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/build/PyprojectOutputParser.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/job/ChangeLedgerRowStep.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/execute/GateRows.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/execute/DeliverableBuildFate.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/execute/VerifySweepVerdict.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/build/FreshnessGateTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/build/JestOutputParserTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/build/PyprojectOutputParserTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/job/ChangeLedgerRowStepTest.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/execute/GateRowsTest.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/execute/VerifySweepVerdictTest.java`
- OBSERVED: `doc/specification/job-runtime/03-parsers-and-gates.adoc`

Guides, ADR directories, `doc/Traceability.adoc` and `owed-outside.adoc` are shared bookkeeping (R08, R19) and no surface.

## Dependencies and Sequencing

- Waits outside this epic (R23): none.
- Beside PLAN-AR-43 it may run: no class in common. PLAN-AR-40 comes after both.
- Overlaps with: PLAN-CL-124 (#1389, `03-parsers-and-gates.adoc` alone), PLAN-CL-127 (`ChangeLedgerRowStep` and its test), PLAN-KIT-23 (`03-parsers-and-gates.adoc`). The pairing is checked at the emit.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/pm-mcp-core-architecture/plans/PLAN-AR-42-a-red-run-ends-an-older-green.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
