# PLAN-CL-110: The configuration a guard needs, and later leftovers

epic: pm-mcp-core-closure
workstream: WS-08-task-path-own-calls-change-map
lane: runbook
runner: land-spec
package: phase-sub-workflows (deliverable 3 closes it); otherwise none (leftovers)

> Staged plan spec, one shippable unit of work, ready for the `/land-spec` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief. It is the shared leftover plan since PLAN-CL-109 is full (R22 item 3 b): a later leftover without a similar staged plan is added here while it is staged, up to eight deliverables.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file names, and repeat the revision and the rule ids in your landing message.

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R18, R19, R20, R24. (R10: every claim is proved by a test that fails first; R13: no schema changes; R14 and R15: engine code.)

Plan parameters:

- R06 developer documentation: `workflow-sanity.adoc` and `workflow-execute.adoc` (deliverables 2 and 3); `workflow-verify.adoc` of `pm-workflow/doc/developer/`, and `workflow-dsl.adoc` there if it describes the clause. The decision goes into a new ADR of `workflow-verify` that replaces ADR 006.
- R12 log message holder: `WorkflowLogMessages`, only if a record is needed.
- **Read the skills first (R20).** Those the deliverables name; say in the first progress note which you read.

## Objective

A guard of a workflow unit can say which keys of the configuration it reads (`depends_on_config`), but not which value it needs. So the verifier cannot tell under which configuration a link is active, and the check the specification asks for is missing: a state or a transition that no configuration reaches is refused, and one that some configurations miss is reported. The operator decided that the clause names the value beside the key.

## Provenance

- Operator decision of 2026-12-25 on issue #71 of plan-marshall-documentation, option 1 of 4, recommended at 80 %, recorded by the message `spec-code-deltas-003`. Rejected: evaluating the guard per value, dropping the clause until a unit needs it, leaving it open.
- This epic re-read the points at `402609c59` on 2026-12-25.
- Deliverables 2 and 3: the analysis of PLAN-CL-88 (`landings/PLAN-CL-88.md`, M1 to M3, minors 1, 8 and 9), re-read at `19bd9a945` on 2026-12-25.

## Deliverables

One pull request, one commit per deliverable. Each deliverable first re-reads its points at the head of `main` and says in the progress note what it found. A deliverable that is not built is reported as not built in the landing message and the pull request.

1. **A guard names the value of the configuration it needs, and the verifier checks reachability under it (tests first, R10, R14).** (a) Verify first: re-read `GuardSpec`, `WorkflowParser` (the clause), `GrammarClause`, `WorkflowPrinter`, `UnitGraph`, `VerificationRule`, the seams listed in `WorkflowValidatorTest`, Workflow DSL 01 (grammar, _Configuration-dependent guards_) and 04 (Rule 3), ADRs `workflow-verify/004`, `/006` and `/037`, and where the domain of a configuration key is declared; search the tests for the clause. (b) The clause is `depends_on_config [key=value, …]`, for example `[project.review.mode=strict]`. The form without a value is refused; no unit ships with it, so there is no transition. A value outside the key's domain and a key that is named twice are refused. A guard is active when every key it names has the named value. (c) Rule 3 enumerates the combinations of the values of the keys a unit declares (every value of an enum, `true` and `false` of a boolean) and compares; it evaluates no predicate. A state or an outcome transition that no combination reaches is refused at its line, and one that some combinations miss is reported with them. The number of combinations has a bound, and a unit above it is refused by name, never checked in part. (d) The grammar, Rule 3, the new ADR, the developer guide and the test list of seams state it; ADRs 004 and 006 name their successor; `PM-WATCH-DSL-5` is deleted where a named test covers it; the rows of `owed-outside.adoc` that wait for the issue are closed, and the line of `Traceability.adoc` follows.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
2. **An accepted credential line covers what the operator saw (tests first, R10).** (a) Verify first: re-read `AddedLinesStep` (`markCommits`, `distinguish`, `redactedDigest`), `SanityRun` (`GitInput.commits`, `filterDecided`), `MarkersStep`, `GitOperations.log` (it answers newest first), Phase Workflows 09 (the steps `markers` and _Credential-shaped values_, _Decided Once_, _Credential Barrier_) and ADR `workflow-finalize/013`. (b) The commits of `GitInput` are handed in oldest first. Its Javadoc, the guide `workflow-sanity.adoc` and the row _The sanity-check phase_ of `owed-outside.adoc` say so, with the reason: the first equal redacted line keeps its key and each later one is numbered, so a secret that a later commit puts in its place is asked and not passed by the older acceptance. (c) Phase Workflows 09 says what the code builds: the key of a marker and of a credential-shaped line holds the digest of the redacted line. It also says what an `accept` covers: this occurrence, and not another secret a later commit puts on the line; after a rewritten history in which the accepted line is gone, an equal redacted line keeps the acceptance. ADR 013 says the same.
   - Skills: pm-dev-java:java-core, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
3. **The remediation of Phase 5 has no open end, and its package is closed (tests first, R10).** (a) Verify first: re-read `RemediationCommit` (`call`, `settle`), `ExitBarrier`, `EnvelopeReturn` and the next envelope, State Catalogue 03 (`execute.remediation-commit`, `execute.exit-barrier`) and 05 (`git.detect-artifacts`, `git.artifact-review`), Phase Workflows 03 § Exit Barrier and the guide § Committing the Fix. Say in the progress note who removes a leftover and when. (b) A dirty tree that holds only leftovers the review keeps ends the state in the phase's exit `hand_back`, with the paths named and no row written; it never returns through the sweep to the same barrier. A leftover the review deletes is no case of this: the tree is clean then. (c) The guide and the owed row _The Phase 5 remediation routing_ say that the mark of a remediation, the stored envelope id, moves to the next envelope together with the open fixes when the envelope ends early. (d) Both tasks of the package `phase-sub-workflows` are built: its file is deleted, its row of the index is `done`, it leaves the _Depends on_ column of the rows that name it, and the links to it in three ADRs and two package files are changed.
   - Skills: pm-dev-java:java-core, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:** every case below fails at the merge base, unless it is marked as a control. (1) A unit with a link that needs `strict` followed by one that needs `lenient` is refused at the transition no combination reaches; a transition only `strict` reaches is reported with the combinations that miss it; a key without a value, a value outside the domain and a key named twice are refused; a clause with two keys is parsed and printed back unchanged; a unit above the bound of combinations is refused by name; controls: a unit without the clause is verified as before, and the unit that uses every construct passes with its values; (2) A test accepts the key of a credential-shaped line of the first commit, adds a second commit with another secret on the same redacted line, and finds the item of the second commit still asked, its evidence naming that commit (a control: the code does this for this order); the order stands in the Javadoc, the guide and the owed row; Phase Workflows 09 names the redacted line for both keys and says what an `accept` covers, and ADR 013 agrees; (3) A test ends the state on a tree of kept leftovers alone in the phase's exit `hand_back` with the paths named and writes no row, and fails at the merge base; a control ends a tree with a real change as before; the catalogue, the guide and the owed row say where such a tree goes and that the mark of a remediation moves with its open tasks; `phase-sub-workflows.adoc` is gone, its row of the index is `done`, and `AdrLinkTargetsTest` is green.

## Standing Constraints

- **Runner (operator, 2026-12-22): the project skill `land-spec`** (`.claude/skills/land-spec/SKILL.md`), started by the operator on Fable; it replaces the runbook lane for this plan. "The lane" in this spec means that run, "the first progress note" its progress file, and "at outline" or "at refine" before the code that builds on the point is written. "One pull request" holds unless the 100-file limit of `land-spec` (Setup 1) forces a split. No deliverable is left out: where a "Done when" cannot be met as written, the run asks the operator before the merge; "reported as not built" applies only after the operator's answer.
- **The failing run (Orchestrator, 2026-12-23):** where this spec asks that a test fails at an older commit, the failing run is made at the merge base of the branch with `origin/main`. A behaviour that is already there is reported as held, with the test that shows it. No old commit is built.
- Out of scope: evaluating a guard's predicate, and the units of the product (`plan-marshall-mcp`). The open question `config-reachability` and issue #71 of plan-marshall-documentation are closed there once the specification has the rule; the landing message names that as owed.
- **Settled (Orchestrator, 2026-12-25):** several keys of one clause must all hold (~82 %); a key names one value, because no unit needs more and a list can be added later (~76 %); a value outside the domain is refused (~95 %).
- **Settled (Orchestrator, 2026-12-25), deliverables 2 and 3:** the key of a credential-shaped line gets no digest of the secret, because a digest of a weak secret can be guessed (~78 %); a tree of kept leftovers is handed back and not swept again, because the loop has no bound (~78 %). If the re-reading of 3 (a) shows that a bound exists, the run says so and only the texts change.
- **Operator decisions owed (R07):** none.
- ADR rule: the next free number of each ADR directory at outline time (R11); never assume a number.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin. No `catch` of `Exception` or `RuntimeException` in production code beyond the sites ADR 035 records. No test writes below the real home of the machine it runs on.
- Sonar issues are fixed in a pushed commit. The run dismisses none: a finding it holds to be wrong is put to the operator with its key and reason before the merge (`land-spec`, _Run on your own_; for this plan this replaces the dismissal clause of R18).
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit), `verify -Pcoverage` green. The builds of the gates run as `land-spec` says (Builds, Gates 1), the full `verify` at the head included and with no `--timeout`; targeted `-Dtest` and per-module runs serve the work between the gates and replace none. With the build server down a build runs in-process: one that outlasts the 600 s Bash bound is started in the background and its log read to the end.
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Claim Labels

- OBSERVED: `GuardSpec` carries keys only, and `WorkflowParser` refuses anything behind a key (`402609c59`).
  - verdict: corroborated | checked_at: 19bd9a945 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: GuardSpec; WorkflowParser:657; WorkflowParserRefusalTest:605
- OBSERVED: ADR `workflow-verify/006` calls the check a seam that waits for issue #71, and `WorkflowValidatorTest` lists it as one (`402609c59`).
  - verdict: corroborated | checked_at: 19bd9a945 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: ADR workflow-verify/006, Decision 1; WorkflowValidatorTest:337-340
- OBSERVED: the clause stands in two unit files, `session-unit.pmwf` and `every-construct.pmwf`, and in three test classes (`402609c59`).
  - verdict: corroborated | checked_at: 19bd9a945 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: session-unit.pmwf:27; every-construct.pmwf:53; git grep of the clause
- HYPOTHESIS: the domain of every key that may be named (an enum or a boolean, `derived.` keys included) can be read by the verifier; confirm at the configuration's key vocabulary, and report the keys for which it cannot.
  - verdict: unverifiable | checked_at: 19bd9a945 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: for the plan: the key vocabulary of the configuration
- OBSERVED: `SanityRun.GitInput` names no order of its commits, and `AddedLinesStep` gives the plain key to the first equal redacted line (`19bd9a945`).
  - verdict: corroborated | checked_at: 19bd9a945 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: SanityRun:237-241; AddedLinesStep:206-241
- OBSERVED: `RemediationCommit.call` answers an empty call for a tree of leftovers alone, and no text names the exit (`19bd9a945`).
  - verdict: corroborated | checked_at: 19bd9a945 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: RemediationCommit:139-147; workflow-execute.adoc:371-373

## Expected Surface

- `pm-workflow/src/main/java/de/planmarshall/workflow/ast/GuardSpec.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/dsl/WorkflowParser.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/dsl/GrammarClause.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/dsl/WorkflowPrinter.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/verify/UnitGraph.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/verify/VerificationRule.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/verify/WorkflowValidator.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/ast/AstNodeModelTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/dsl/WorkflowParserRefusalTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/dsl/WorkflowPrinterTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/unit/BuildingBlockCatalogueTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/verify/WorkflowValidatorTest.java`
- `pm-workflow/src/test/resources/dsl/valid/session-unit.pmwf`
- `pm-workflow/src/test/resources/verify/passing/every-construct.pmwf`
- `pm-workflow/doc/adr/workflow-verify/004-rule-3-configuration-reachability.adoc`
- `pm-workflow/doc/adr/workflow-verify/006-rule-3-value-activation-gap.adoc`
- `pm-workflow/doc/developer/workflow-verify.adoc`
- `doc/specification/workflow-dsl/01-grammar.adoc`
- `doc/specification/workflow-dsl/04-ast-node-model.adoc`
- `doc/implementation-watch/workflow-dsl.adoc`
- `doc/plans/owed-outside.adoc` [append]
- `doc/Traceability.adoc` [append]
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/sanity/SanityRun.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/sanity/AddedLinesStepTest.java`
- OBSERVED: `doc/specification/phase-workflows/09-sanity-check.adoc`
- OBSERVED: `pm-workflow/doc/adr/workflow-finalize/013-a-sanity-step-reads-only-values.adoc`
- OBSERVED: `pm-workflow/doc/developer/workflow-sanity.adoc`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/execute/RemediationCommit.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/execute/RemediationCommitTest.java`
- OBSERVED: `pm-workflow/doc/developer/workflow-execute.adoc`
- OBSERVED: `doc/specification/state-catalogue/03-plan-phases-4-5-land.adoc`
- OBSERVED: `doc/plans/phase-sub-workflows.adoc`
- OBSERVED: `doc/plans/re-planning.adoc`
- OBSERVED: `doc/plans/remediation-units.adoc`
- OBSERVED: `pm-workflow/doc/adr/workflow-ast/005-the-seventh-phase-is-sanity-check.adoc`
- OBSERVED: `pm-workflow/doc/adr/workflow-plan/030-a-lane-prunes-the-phases-it-does-not-call.adoc`
- OBSERVED: `pm-workflow/doc/adr/workflow-plan/031-the-plan-change-type-is-derived-from-the-deliverables.adoc`
- OBSERVED: `doc/plans/README.adoc` [append]

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic: none.
- Overlaps: Workflow DSL 04 and its watch with `PLAN-CL-109`; the guide `workflow-execute.adoc` and State Catalogue 03 with `PLAN-CL-107`; State Catalogue 03 and the owed register with other plans. The gate decides at emit; the later plan merges `main` first. It collects leftovers, with room for five more; it is emitted last of the staged plans.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-110-the-configuration-a-guard-needs.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
