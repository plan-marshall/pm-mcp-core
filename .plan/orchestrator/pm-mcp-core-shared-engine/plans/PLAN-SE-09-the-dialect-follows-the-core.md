# PLAN-SE-09: The dialect follows the core

epic: pm-mcp-core-shared-engine
workstream: WS-02-the-engine
lane: runbook

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` completely (from the root of the `pm-mcp-core` checkout). This epic has no rules file of its own. The rules named here bind this plan as if they were written below; say in your first progress note that you read them, with the revision the file names, and repeat both in your landing message.

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R13, R14, R15, R18, R19, R20, R24.

**Then read the design of the move** at `cuioss/cui-workflow`, commit `7f4df28` or later: `doc/clients/pm-design.adoc`, `doc/clients/pm-requirements.adoc` (WFP-1 to WFP-14), and `workflow-core/doc/design.adoc`, `types.adoc`, `usage.adoc`, `extending.adoc`. Where a page and this spec disagree, this spec says so and holds; where the page is newer than `7f4df28` and changes a point, report it before you build on it.

Plan parameters:

- R06 developer documentation: `workflow-dialect.adoc`; ADR workflow-dialect/001. No log message is added.
- **Read the skills first (R20).** Those the deliverables name; say in the first progress note which you read.
- **Read the merged form of cuioss/cui-workflow#73 first**, code and pages, and say in the progress note where it differs from what this spec says of it: this plan was written from the outline, before a pull request existed. #70 is merged (pull request 76, `7f4df28`, ADR-0020 there) and this spec was compared with it on 2026-12-30.

## Objective

The plan dialect of PLAN-SE-01 takes what `workflow-core` admits since cuioss/cui-workflow#73, so that the builds of this repository are green on the published snapshot. No caller of the product uses the dialect yet; nothing the product admits changes.

## Deliverables

One pull request, small on purpose. It merges as soon as it is green, because every other pull request of this repository is red until then. One commit per deliverable, unless one says otherwise. Each deliverable first re-reads its points at the head of `main` and says in the progress note what it found.

1. **The words #73 frees are free in the dialect.** `Mutations.GAPS` pins nine altered lines the core refused; `PlanUnitReaderTest` fails for each the new snapshot reads. A reserved word as the id of a link, as its suffix and as the name of an entry is free in the core: `PlanWords.RESERVED_OUTSIDE_LINK_IDS` goes, `consult` is handed to the core as reserved like the others, and `Projection` keeps refusing a reserved word where the product does and the core does not. The placeholder of a link id is admitted by a predicate, for the identifiers `WorkflowParser` admits.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **An input of the type `text`.** `text` is registered as a type of an input; its bounds are those `UnitFrontmatterReader` checks. A bracketed list as `input_default` needs no code.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **A unit of another format gets a finding of the dialect.** `OtherFormat` in the outline of #73: one rule id for an older and one for a newer format, so that PLAN-SE-06 can keep the two answers `UnitValidation` gives. The core refuses such a unit in any case, while `WorkflowParser` reads it: this one difference stays, is pinned as such and is named in the guide.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **The gaps that are closed are named nowhere.** The other eight lines move to the lines both parsers read. The guide (_Productions without a Place_ and the rows that point to it), ADR workflow-dialect/001 and the row of the register of owed work say what is left.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: documenter

**Done when:** (1) to (4) the full `verify` is green on the published snapshot that has #70 and #73; eight of the nine lines give the same tree in both parsers; (3) the line with format 2 gives the finding of the dialect for a newer format and a line with format 0 that for an older one; (4) no name in the code or the guide speaks of a gap that is closed.

## Standing Constraints

- **Runner (operator, 2026-12-30): the runbook lane** (`plan-marshall:runbook-lane`). "At outline" in this spec means before the code that builds on the point is written; "the progress note" is the lane's progress file. No deliverable is left out: where a "Done when" cannot be met as written, the lane asks the operator before the merge. The pages and the code of `cuioss/cui-workflow` are public and are read on the web at the commit this spec names, because the lane reads nothing outside this repository from the disk.
- **What must not change (WFP-1, -3, -4, -5):** every unit reads, verifies, prints and runs the same; `status.json` and the golden files are byte-identical; `pm-core`, `pm-runtime` and the providers do not see the core.
- **A dead end is reported and not built around.** If the core would have to know what a job, a role or a phase is, the plan stops and the decision "one core" goes back to the operator (cui-workflow ADR-0001). A missing piece of the core is asked for in `cuioss/cui-workflow` and named in the landing.
- **Settled (Orchestrator, 2026-12-30):** this plan waits for nothing but the snapshot of #73. When it is published, every pull request of this repository is red and needs this plan (~85 %).
- **Operator decisions owed (R07):** none.
- Out of scope: the blanks of the printed text, the refused characters, `text?` and the settled outcomes (PLAN-SE-10); running a primitive, an atom or a step (PLAN-SE-11); switching a loader (PLAN-SE-06); a change of the core.
- Where this spec asks that a test fails without the change, the failing run is made at the merge base with `origin/main`; no old commit is built.
- ADR rule: the next free number of each ADR directory at outline time (R11); look at the open pull requests for one that takes it.
- **One pull request.** The 100 files a review covers are its limit: where the estimate passes them, the lane asks the operator before the first commit.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin beyond what a deliverable names. No `catch` of `Exception` or `RuntimeException` beyond the sites ADR 035 records.
- Build: `verify -Ppre-commit` (its rewrites reviewed; a rewrite of a file that is not this plan's goes in its own commit), `verify -Pcoverage` green, the full `verify` at the head included. The builds of the gate run as the lane says (its section _Build gate_): a full `verify` outlasts the shell's bound on this host, so its split form is used where the bound expires. Targeted `-Dtest` and per-module runs serve the work before the gate and replace none of it.
- **Sonar:** issues are fixed in a pushed commit. The open-finding read at the head (issues plus security hotspots to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator before the merge.

## Claim Labels

- OBSERVED: `Mutations.GAPS` pins nine lines, and `PlanUnitReaderTest.gapIsRefusedByTheCore` asserts for each that the core refuses it by the rule named.
  - verdict: corroborated | checked_at: dd738b959 | by: pm-mcp-core-shared-engine/handle-open | rescoped: n/a | evidence: Mutations.java:52-61; PlanUnitReaderTest.java:232-244
- OBSERVED: `version.cui-workflow` is `0.1.0-SNAPSHOT`, which each build looks up anew, so the publication of a new snapshot changes the result of a build without a commit here.
  - verdict: corroborated | checked_at: dd738b959 | by: pm-mcp-core-shared-engine/handle-open | rescoped: n/a | evidence: pom.xml:71; .mvn/settings.xml updatePolicy always
- HYPOTHESIS: The merged form of #73 has the shape of its outline of 2026-12-30: `Dialect.Builder.otherFormat`, a predicate for placeholders, `text` admitted by `Dialect.Builder.build`. Confirm at `cuioss/cui-workflow`, `workflow-core`, package `spi` (verify-at-outline).

## Expected Surface

- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/dialect/`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/dialect/`
- OBSERVED: `pm-workflow/doc/developer/workflow-dialect.adoc`
- OBSERVED: `pm-workflow/doc/adr/workflow-dialect/001-the-plan-dialect-reads-through-a-projection.adoc`
- OBSERVED: `doc/plans/owed-outside.adoc`
- `doc/Traceability.adoc` [append]

## Dependencies and Sequencing

- Depends on: PLAN-SE-01
- Waits outside this epic: **cuioss/cui-workflow#73 has landed and its snapshot is published** (operator, 2026-12-30: no plan before both issues). #70 has landed on 2026-12-30, its snapshot is `0.1.0-20261230.182457-33`, and by reading it turns no test of this repository red. When #73 has landed, this plan is the first to start.
- Not waited for: cuioss/cui-workflow#74.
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
