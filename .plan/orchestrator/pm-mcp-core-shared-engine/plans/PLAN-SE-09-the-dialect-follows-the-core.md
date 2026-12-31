# PLAN-SE-09: The dialect follows the core

epic: pm-mcp-core-shared-engine
workstream: WS-02-the-engine
lane: runbook

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` completely (from the root of the `pm-mcp-core` checkout). This epic has no rules file of its own. The rules named here bind this plan as if they were written below; say in your first progress note that you read them, with the revision the file names, and repeat both in your landing message.

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R13, R14, R15, R18, R19, R20, R24.

**Then read the design of the move** at `cuioss/cui-workflow`, commit `60b736b` or later: `doc/clients/pm-design.adoc`, `doc/clients/pm-requirements.adoc` (WFP-1 to WFP-14), and `workflow-core/doc/design.adoc`, `types.adoc`, `usage.adoc`, `extending.adoc`. Where a page and this spec disagree, this spec says so and holds; where the page is newer than `60b736b` and changes a point, report it before you build on it.

Plan parameters:

- R06 developer documentation: `workflow-dialect.adoc`; ADR workflow-dialect/001. No log message is added.
- **Read the skills first (R20).** Those the deliverables name; say in the first progress note which you read.
- **#70, #73 and #74 of cuioss/cui-workflow are merged** (pull requests 76, 77, 79; `60b736b`), and the published snapshot `0.1.0-20261231.071036-35` holds them. This spec was compared with that code on 2026-12-31. PLAN-CL-122 of `pm-mcp-core-closure` (#1379) has already made the dialect compile and its tests pass on that snapshot; this plan starts from there and repeats nothing of it.

## Objective

The plan dialect of PLAN-SE-01 takes what `workflow-core` offers a dialect since cuioss/cui-workflow#73 and #74 for reading and verifying a unit, and its documents say what is true. No caller of the product uses the dialect yet; nothing the product admits changes.

## Deliverables

One pull request, small on purpose, because every other plan of this epic builds on it. One commit per deliverable, unless one says otherwise. Each deliverable first re-reads its points at the head of `main` and says in the progress note what it found.

1. **The words the core frees are free in the dialect (tests first).** The core holds the id of a link, its suffix and the name of an entry against no reserved word any more. So `PlanWords.RESERVED_OUTSIDE_LINK_IDS` goes, `consult` is handed to the core as reserved like the others, and `Projection` keeps refusing a reserved word where the product does and the core does not. The placeholder of a link id is admitted by the predicate of `Words.Builder`, for the identifiers `WorkflowParser` admits, so `detour:<other>` is read.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **An input of the type `text` (tests first).** `text` is registered as a type of an input; the core hands its bounds over unread, and they are those `UnitFrontmatterReader` checks.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **A unit of another format gets a finding of the dialect (tests first).** `Dialect.Builder.otherFormat` with one rule id for an older and one for a newer format, so that PLAN-SE-06 can keep the two answers `UnitValidation` gives. The core refuses such a unit in any case, while `WorkflowParser` reads it: this one difference stays, is pinned as such and is named in the guide.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **The dialect names the states the engine enters (tests first).** `Dialect.Builder.enteredByClient` answers yes for the abort terminals (`PlanVocabulary.ABORT_TERMINALS`, as `PlanExemptions.engineEntered` does), so the core no longer refuses `state plan.aborted terminal aborted failure`, which the specification of the plan unit declares and no route reaches. That no route may lead there stays a rule of pm.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
5. **What is closed is named nowhere, and a place the core has is not looked for in the text.** `Projection.entryBindings` takes the place of an entry from `EntryDeclaration.location` and no longer searches the lines. The two lines read since deliverables 1 and 2 leave `Mutations.GAPS` for the lines both parsers read. The guide (_Productions without a Place_ and the rows that point to it), ADR workflow-dialect/001, the comments of `PlanWords` and the row of the register of owed work say what is left. The guide says today that the core refuses a reserved word as the id of a link, its suffix and the name of an entry, and the comment that the core reads `consult` from the relations: both are wrong since #73.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: documenter

**Done when:** (1), (2) `detour:<other>` and `input_type: text[1..20]` give the same tree in both parsers, and `consult` stands in no exception; (3) the line with format 2 gives the finding of the dialect for a newer format and a line with format 0 that for an older one; (4) a plan unit that declares `plan.aborted` without a route to it has no finding of `verify.graph`, and another state that nothing reaches still has one; (5) the line and the column of every entry of the test resources are those of the parser, and no sentence in the code or the guide speaks of a gap that is closed; the full `verify` is green on the published snapshot.

## Standing Constraints

- **Runner (operator, 2026-12-30): the runbook lane** (`plan-marshall:runbook-lane`). "At outline" in this spec means before the code that builds on the point is written; "the progress note" is the lane's progress file. No deliverable is left out: where a "Done when" cannot be met as written, the lane asks the operator before the merge. The pages and the code of `cuioss/cui-workflow` are public and are read on the web at the commit this spec names, because the lane reads nothing outside this repository from the disk.
- **What must not change (WFP-1, -3, -4, -5):** every unit reads, verifies, prints and runs the same; `status.json` and the golden files are byte-identical; `pm-core`, `pm-runtime` and the providers do not see the core.
- **A dead end is reported and not built around.** If the core would have to know what a job, a role or a phase is, the plan stops and the decision "one core" goes back to the operator (cui-workflow ADR-0001). A missing piece of the core is asked for in `cuioss/cui-workflow` and named in the landing.
- **Settled (Orchestrator, 2026-12-31):** the wait is over and the plan is no emergency any more: `main` has been green on the new snapshot since #1379. A pull request that is red for `PlanUnitReaderTest`, or because `pm-workflow` does not compile, only lacks that commit.
- **Operator decisions owed (R07):** none.
- Out of scope: the blanks of the printed text, the refused characters, `text?` and the settled outcomes (PLAN-SE-10); `Spelling` (PLAN-SE-10); `InputResolver` and `GuardClause`, and running a primitive, an atom or a step (PLAN-SE-11); switching a loader (PLAN-SE-06); a change of the core.
- Where this spec asks that a test fails without the change, the failing run is made at the merge base with `origin/main`; no old commit is built.
- ADR rule: the next free number of each ADR directory at outline time (R11); look at the open pull requests for one that takes it.
- **One pull request.** The 100 files a review covers are its limit: where the estimate passes them, the lane asks the operator before the first commit.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin beyond what a deliverable names. No `catch` of `Exception` or `RuntimeException` beyond the sites ADR 035 records.
- Build: `verify -Ppre-commit` (its rewrites reviewed; a rewrite of a file that is not this plan's goes in its own commit), `verify -Pcoverage` green, the full `verify` at the head included. The builds of the gate run as the lane says (its section _Build gate_): a full `verify` outlasts the shell's bound on this host, so its split form is used where the bound expires. Targeted `-Dtest` and per-module runs serve the work before the gate and replace none of it.
- **Sonar:** issues are fixed in a pushed commit. The open-finding read at the head (issues plus security hotspots to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator before the merge.

## Claim Labels

- OBSERVED: `Mutations.GAPS` pins three lines (format 2, `detour:<other>`, `input_type: text[1..20]`), and `PlanUnitReaderTest.gapIsRefusedByTheCore` asserts for each that the core refuses it by the rule named.
  - verdict: corroborated | checked_at: 9799d9192 | by: pm-mcp-core-shared-engine/analyze | rescoped: n/a | evidence: Mutations.java GAPS; PlanUnitReaderTest.java:233-244
- OBSERVED: `PlanWords` still leaves `consult` out of the reserved words, and the guide says that the core refuses a reserved word as the id of a link and as the name of an entry.
  - verdict: corroborated | checked_at: 9799d9192 | by: pm-mcp-core-shared-engine/analyze | rescoped: n/a | evidence: PlanWords.java:57,95-97; workflow-dialect.adoc rows entry_name, link_id_pattern
- OBSERVED: `version.cui-workflow` is `0.1.0-SNAPSHOT`, which each build looks up anew, so the publication of a new snapshot changes the result of a build without a commit here.
  - verdict: corroborated | checked_at: dd738b959 | by: pm-mcp-core-shared-engine/handle-open | rescoped: n/a | evidence: pom.xml:71; .mvn/settings.xml updatePolicy always
- OBSERVED: The core has `otherFormat`, `enteredByClient`, a predicate for placeholders, `text` as a registered input type, and a location for each entry.
  - verdict: corroborated | checked_at: 9799d9192 | by: pm-mcp-core-shared-engine/analyze | rescoped: n/a | evidence: cui-workflow@60b736b spi/Dialect.java:482,504; spi/Words.java; GraphCheck.java roots; model/EntryDeclaration.java

## Expected Surface

- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/dialect/`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/dialect/`
- OBSERVED: `pm-workflow/doc/developer/workflow-dialect.adoc`
- OBSERVED: `pm-workflow/doc/adr/workflow-dialect/001-the-plan-dialect-reads-through-a-projection.adoc`
- OBSERVED: `doc/plans/owed-outside.adoc`
- `doc/Traceability.adoc` [append]

## Dependencies and Sequencing

- Depends on: PLAN-SE-01
- Waits outside this epic: none. cuioss/cui-workflow#70, #73 and #74 have landed and their snapshot is published; this plan is the first to start.
- Compared with the merged #70, #73 and #74 (`60b736b`) and with `main` at `9799d9192` on 2026-12-31: read, not run.
- Before every other plan of this epic, which all change or read the package `dialect`.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-shared-engine/plans/PLAN-SE-09-the-dialect-follows-the-core.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests, and the pull request in another repository that a deliverable names. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
