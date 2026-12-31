# PLAN-SE-07: The moved code is deleted

epic: pm-mcp-core-shared-engine
workstream: WS-04-the-switch
lane: runbook

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` completely (from the root of the `pm-mcp-core` checkout). This epic has no rules file of its own. The rules named here bind this plan as if they were written below; say in your first progress note that you read them, with the revision the file names, and repeat both in your landing message.

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R13, R15, R18, R19, R20, R24.

**Then read the design of the move** at `cuioss/cui-workflow`, commit `60b736b` or later: `doc/clients/pm-design.adoc`, `doc/clients/pm-requirements.adoc` (WFP-1 to WFP-14), and `workflow-core/doc/design.adoc`, `types.adoc`, `usage.adoc`, `extending.adoc`. Where a page and this spec disagree, this spec says so and holds; where the page is newer than `60b736b` and changes a point, report it before you build on it.

Plan parameters:

- R06 developer documentation: `workflow-dsl.adoc`, `workflow-verify.adoc`, `workflow-engine.adoc`, `workflow-dialect.adoc`; ADRs in the directory of the package that decides. R12: none.
- **Read the skills first (R20).** Those the deliverables name; say in the first progress note which you read.

## Objective

With every test green on the core, pm deletes what the core now holds, and its specification describes the plan dialect and points to the core for the rest. This ends the move of the engine.

## Deliverables

One pull request. A commit deletes the code together with the tests of that code. One commit per deliverable, unless one says otherwise. Each deliverable first re-reads its points at the head of `main` and says in the progress note what it found.

1. **The interpreter goes.** `StateWalk`, `EngineWalk` and their helpers in `engine`, and the way the tests chose between two interpreters.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The general checks and the projection go.** The general checks of `verify.check` and `WorkflowValidator`, the projection and what only they used; a refusal that `Projection` alone makes has its rule in the dialect by then (PLAN-SE-06).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **The model, lexer, parser and printer go.** A test is deleted only where the core has its case (the list in the landing of PLAN-SE-17); the landing counts the tests deleted and those that run against the dialect. Coverage stays above the limit. The types of `ast` and `dsl` that pm keeps stay where they are; PLAN-SE-18 moves them.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **The specification is split along the core's boundary.** `doc/specification/workflow-dsl/` keeps what is a plan's: words, clauses, state kinds, the rules of pm, the invariants, the instance. What the core defines (the format, its statements, the generic rules, how a unit runs) becomes one statement of what pm requires, with a link to the released page of `workflow-core`. Watch and `Traceability.adoc` follow. No test reads the specification since PLAN-AR-36 (#1358): a test that holds a list of it as a literal names the section in a comment, and that comment follows a section that moves.
   - Skills: pm-documents:ref-asciidoc, pm-documents:ref-documentation
   - Persona: documenter
5. **What is owed elsewhere is said.** The landing states for P1 to P4 the final result, so that `cui-workflow` can release 0.1.0; `owed-outside.adoc` names for `plan-marshall-mcp` the native build once it uses `pm-workflow` (WFP-8: nothing to register for the core) and the drift tests, which join the measure when they exist; the module structure in `plan-marshall-documentation` is read once more against the result.
   - Skills: pm-documents:ref-asciidoc, pm-documents:ref-documentation
   - Persona: documenter

**Done when:** (1) to (3) `pm-workflow` holds no lexer, no parser of a statement and no interpreter; the golden files of PLAN-SE-02 and PLAN-SE-04 are met without the old code; the landing names the lines deleted and added; (4) every rule and every production has one home, and no link is dead; (5) the rows and the statement exist.

## Standing Constraints

- **Runner (operator, 2026-12-30): the runbook lane** (`plan-marshall:runbook-lane`). "At outline" in this spec means before the code that builds on the point is written; "the progress note" is the lane's progress file. No deliverable is left out: where a "Done when" cannot be met as written, the lane asks the operator before the merge. The pages and the code of `cuioss/cui-workflow` are public and are read on the web at the commit this spec names, because the lane reads nothing outside this repository from the disk. The module structure in `plan-marshall-documentation` is read on the web too.
- **What must not change (WFP-1, -3, -4, -5):** every unit reads, verifies, prints and runs the same; `status.json` and the golden files are byte-identical; `pm-core`, `pm-runtime` and the providers do not see the core.
- **A dead end is reported and not built around.** If the core would have to know what a job, a role or a phase is, the plan stops and the decision "one core" goes back to the operator (cui-workflow ADR-0001). A missing piece of the core is asked for in `cuioss/cui-workflow` and named in the landing.
- **Settled (Orchestrator, 2026-12-27):** the deletion comes after the switch has landed, because until then the way back is one revert (WFP-12).
- **Operator decisions owed (R07):** none.
- Out of scope: the place of the types pm keeps (PLAN-SE-18); the file suffix; new behaviour of the core.
- Where this spec asks that a test fails without the change, the failing run is made at the merge base with `origin/main`; no old commit is built.
- ADR rule: the next free number of each ADR directory at outline time (R11); look at the open pull requests for one that takes it.
- **One pull request.** The 100 files a review covers are its limit: where the estimate passes them, the lane asks the operator before the first commit. About 90 files are expected. If they pass the limit, the specification (deliverable 4) is the part that is cut off, and the operator is asked with this proposal.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin beyond what a deliverable names. No `catch` of `Exception` or `RuntimeException` beyond the sites ADR 035 records.
- Build: `verify -Ppre-commit` (its rewrites reviewed; a rewrite of a file that is not this plan's goes in its own commit), `verify -Pcoverage` green, the full `verify` at the head included. The builds of the gate run as the lane says (its section _Build gate_): a full `verify` outlasts the shell's bound on this host, so its split form is used where the bound expires. Targeted `-Dtest` and per-module runs serve the work before the gate and replace none of it.
- **Sonar:** issues are fixed in a pushed commit. The open-finding read at the head (issues plus security hotspots to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator before the merge.

## Claim Labels

- OBSERVED: No test opens a file of the specification; `ReservedKeywordsTest` and others hold their lists as literals and name the section in a comment.
  - verdict: corroborated | checked_at: f6eb2576a | by: pm-mcp-core-shared-engine/cleanup | rescoped: n/a | evidence: DocumentReadScanTest in each module; GrammarProductionsHaveAPlaceTest holds its 78 names as a list

## Expected Surface

- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/ast/`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/dsl/`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/verify/WorkflowValidator.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/verify/check/`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/engine/StateWalk.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/engine/EngineWalk.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/engine/WorkflowEngine.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/engine/CallStack.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/engine/GuardEvaluator.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/dialect/`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/ast/`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/dsl/`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/verify/`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/engine/`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/dialect/`
- OBSERVED: `doc/specification/workflow-dsl/01-grammar.adoc`
- OBSERVED: `doc/specification/workflow-dsl/02-units-jobs-decisions.adoc`
- OBSERVED: `doc/specification/workflow-dsl/03-reference-excerpt.adoc`
- OBSERVED: `doc/specification/workflow-dsl/04-ast-node-model.adoc`
- OBSERVED: `doc/specification/workflow-dsl/06-reusable-sub-workflows.adoc`
- OBSERVED: `doc/specification/workflow-dsl/07-loop-back-diagrams-verification.adoc`
- OBSERVED: `doc/specification/workflow-dsl.adoc`
- OBSERVED: `doc/implementation-watch/workflow-dsl.adoc`
- OBSERVED: `pm-workflow/doc/developer/workflow-dsl.adoc`
- OBSERVED: `pm-workflow/doc/developer/workflow-verify.adoc`
- OBSERVED: `pm-workflow/doc/developer/workflow-engine.adoc`
- OBSERVED: `pm-workflow/doc/developer/workflow-dialect.adoc`
- `doc/Traceability.adoc` [append]
- `doc/plans/owed-outside.adoc` [append]

## Dependencies and Sequencing

- Depends on: PLAN-SE-17
- Overlaps: the specification of the workflow DSL with any plan that changes the grammar; for the rest broad: it is emitted when no other plan of any epic runs in `pm-workflow`.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-shared-engine/plans/PLAN-SE-07-the-moved-code-is-deleted.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests, and the pull request in another repository that a deliverable names. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
