# PLAN-CL-103: The knowledge search over lessons, architecture decision records and decision logs

epic: pm-mcp-core-closure
workstream: WS-10-start-sources-units-lessons-grants
lane: runbook
runner: land-spec
package: knowledge-search (new; opened and closed by this plan: one row in `doc/plans/README.adoc`, no package file remains)

> Staged plan spec, one shippable unit of work, ready for the `/land-spec` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief. Staged on the operator's word of 2026-12-23 (handle-open question 6 of 6).

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file names, and repeat the revision and the rule ids in your landing message.

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R15, R19, R20, R24. (R10: every claim is proved by a test that fails first; R24: the search has no caller in this repository, so its wiring is a row of `owed-outside.adoc`.)

Plan parameters:

- R06 developer documentation: `pm-workflow/doc/developer/workflow-knowledge.adoc` (new); one ADR per decision below `pm-workflow/doc/adr/workflow-knowledge/`, at least on the ranking without a library and on what a source names as its modules.
- R12 log message holder: `WorkflowLogMessages`, only if a record is needed; a source that cannot be read is in the answer and needs none.
- **Read the skills first (R20).** Those the deliverables name; say in the first progress note which you read.

## Objective

A planning role asks what the project already knows and gets the lessons, architecture decision records (ADRs) and decision-log records that match, the ruling in force ahead of the one it replaced. `PM-TOOL-3` requires it and the row `pm://project/knowledge` of the MCP Tools Specification describes it completely; nothing of it is built. This plan builds the search as functions of `pm-workflow`. Serving the resource is the assembly's. The specification row is the single statement of the behaviour: this spec repeats it only as far as the order needs, and where the two differ, the row holds.

## Provenance

- The inbox message `atlas-ingestion-2026-12-22-001` (the successor of a replaced record is named and listed first; specification landed in plan-marshall-documentation #279) and the roadmap item of Milestone 12, "Implement the knowledge search".
- Operator decision (2026-12-23): planned in this epic, not left to the Milestone 12 planning.
- Read by the orchestrator at `f8fabe0de` on 2026-12-23 (Claim Labels). Specification: `../plan-marshall-documentation/doc/specification/mcp-tools/03-resource-uris.adoc#knowledge-resource`; requirement `../plan-marshall-documentation/doc/requirements/04-tools.adoc#PM-TOOL-3`.

## Deliverables

Five deliverables, one pull request, one commit per concern, tests first. Each re-reads its points at the head of `main` first and says in the progress note what it found. They build in this order.

1. **A project's ADRs are read into records (tests first, R10).** (a) Verify first: `AdrLandingNumbers` (the only reader of ADR file names and titles), `doc/adr/template.adoc`, `facts.adr_index` of Phase Workflows 01 § Settled Decisions, which no class builds, and how `pm-workflow` lists the tracked files of the main checkout through a `pm-core` port. (b) An ADR is a file `NNN-<slug>.adoc` directly or deeper below a directory named `adr`; the file-name pattern is the one of `AdrLandingNumbers`, shared and not copied. (c) The record holds the identifier (the directory below `adr` and the number, so that equal numbers of two packages differ), title, status text, date where given, path, text, and the ADR it was replaced by. Replaced is only a status that begins with "Superseded by" and names an ADR, by link or by number in the same directory; "in part" and "amended by" replace nothing, and a status that names no ADR of the project is carried as it stands. (d) A file that is no regular file inside the checkout, is too large, is not UTF-8 or has no title is reported as not read with its path and reason and never ends the read. (e) The index values of `facts.adr_index` (identifier, title, status, modules) come from the same record; handing them to the task's facts is the caller's.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:java-security, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

2. **The sources and the index in memory (tests first, R10).** (a) Verify first: `LessonStore.list`, `LessonResolution`, `DecisionLogs.project` with `ProjectDecisionLogs`, the archive layout, and the facts snapshots Store Schemas 18 describes. (b) Three sources: the lessons, active and retired; the ADRs of deliverable 1; the decision logs of the plans, epics and the workspace, archived plans included, through `DecisionLogs` and no second reader. (c) A `corrected` record is no hit of its own: the decision it corrects carries the status that it was corrected later. (d) The index is kept per project in memory, never on disk, and is brought up to date before a query from the sources that changed since; an unchanged source is not read again, a removed one leaves the index. Two queries at once see one consistent index each. (e) A source that cannot be read, a lesson whose digest does not verify, and a log that `DecisionLogs` reports incomplete are named in the answer as not searched or searched in part, with what was searched beside them.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:java-security, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

3. **The query, its bounds and its ranking (tests first, R10).** (a) `q` is 1 to 200 characters and required, `module` and `kind` (`lesson`, `adr`, `decision`) narrow; a value outside is refused before the index is touched. `q` is text and never a pattern: no regular expression is built from it. (b) The order is text relevance, then a match on the module, then recency, and last the identifier, so that equal input gives equal output. The relevance is a function of this package over words folded to lower case and NFKC, with the title weighing more than the text; its weights are compiled constants with their reason in the ADR. No search library is added. (c) What names a module: a lesson its component; an ADR and a decision the module ids the project's discovery knows, found as whole words or paths in their text. Verify first which `pm-core` value holds these ids. (d) At most 20 hits with the total count and the query echoed. Each hit has kind, identifier, title, status, modules, an excerpt of at most 300 characters around the match that splits no surrogate pair, and the `pm://` or path link that reads it whole. No match is an empty list that names what was searched.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:java-security, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

4. **The record in force stands ahead of the one it replaced (tests first, R10).** A hit on a superseded ADR, or on a lesson retired as merged or superseded, names the last record of its chain (identifier, title, link), read from the ADR's status and from `retired.into`. That record is listed directly ahead of the hit, also where it does not match the query or the filter on `module`, inside the bound of 20 and once only, also where several hits lead to it. A chain that ends in a circle, in a missing record or outside the project's own records leaves the hit with its status alone and names no successor.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:java-security, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

5. **Nothing secret and nothing untrusted passes unmarked; the documents and the register (tests first, R10, R24).** (a) Excerpts of decision-log records are redacted like their facts (`SecretRedactor`), before the cut to 300 characters, so that no half of a secret passes. (b) A hit is marked untrusted for a lesson with `derived_from_untrusted` and for a role's rationale whose facts snapshot held an item marked untrusted; where the snapshot is missing or cannot be read, the rationale counts as untrusted. The title and every other text of such a hit carry the mark too. The delimiters are set at delivery by `SpotlightStage` of `pm-runtime`, so the answer carries the mark and the assembly sets them. (c) `owed-outside.adoc` gets one row: the resource `pm://project/knowledge` with its TOON form, its offer to the roles `refine`, `outline`, `replan` and `decompose`, the delimiters, and `facts.adr_index`. (d) The developer guide, the ADRs, a watch item with the guards of deliverables 2, 4 and 5, Traceability of `PM-TOOL-3` (part built here, part owed) and the row of the package index.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:java-security, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:** every behaviour test below fails at the merge base, where the package does not exist. (1) An ADR directly below `doc/adr` and one below `<module>/doc/adr/<package>` are read with different identifiers for the same number; "Superseded by" with a link and with a number names the successor, "Superseded in part by" and "Accepted, Amended by" name none; a file without a title, one that is too large and a symbolic link out of the checkout are reported and the others are read; the ADRs of this repository read without a report (a test over the real files). (2) A lesson, an ADR and a decision of a live plan, an archived plan, an epic and the workspace are each found; a changed lesson is found by its new text and no longer by its old one; an unchanged source is not opened a second time; an unreadable lesson and a log with a torn tail are named in the answer while the rest is searched; a corrected decision shows its status. (3) A query of 0 and of 201 characters and an unknown kind are refused; a query with the signs of a regular expression is searched as text; of 25 matches 20 are returned with the total 25; a title match stands before a text match, at equal relevance the module match first, then the later record; two runs over the same records give the same order; an excerpt has at most 300 characters and holds the match. (4) A replaced ADR and a merged lesson are each preceded by the last record of a chain of three, also with the filter on a module the successor does not name; two hits with one successor list it once; a circle and a missing successor name none; the successor counts inside the 20. (5) A token in a rationale does not appear in the excerpt, also when it stands across the cut; an untrusted lesson and a rationale over an untrusted or missing snapshot carry the mark, and a trusted one does not; the register row, the watch item, Traceability and the index row are there.

## Standing Constraints

- **Runner (operator, 2026-12-22): the project skill `land-spec`** (`.claude/skills/land-spec/SKILL.md`), started by the operator on Fable; it replaces the runbook lane for this plan. "The lane" in this spec means that run, "the first progress note" its progress file, and "at outline" or "at refine" before the code that builds on the point is written. "One pull request" holds unless the 100-file limit of `land-spec` (Setup 1) forces a split. No deliverable is left out: where a "Done when" cannot be met as written, the run asks the operator before the merge; "reported as not built" applies only after the operator's answer.
- **The failing run (Orchestrator, 2026-12-23):** where this spec asks that a test fails at an older commit (`820d9a5c`, `5e1cef34e` or a landing's merge), the failing run is made at the merge base of the branch with `origin/main`. A behaviour that is already there is reported as held, with the test that shows it. No old commit is built.
- Out of scope: the MCP resource and its TOON (`plan-marshall-mcp`); the roles' instructions to ask the search; the measurement _Knowledge Search: Benefit and Tax_ (`evaluation.adoc#knowledge-benefit-tax`); an index on disk or built ahead of the questions, which that measurement has to justify first; embeddings and any model.
- Module placement: `pm-workflow`, new package `workflow.knowledge`, because `DecisionLogs` is there and `pm-core` holds the stores. `pm-workflow` uses `pm-core` alone among the product's modules (`CLAUDE.md` Dependency Rules).
- **Settled (Orchestrator, 2026-12-23):** no search library, because a project holds some thousand short records and a new dependency needs the operator's word (~85 %); ADRs are the AsciiDoc files of the form `AdrLandingNumbers` reads, a project with another form gets no ADR hits and the answer says how many ADR files were read (~75 %); an unreadable facts snapshot counts as untrusted (~90 %).
- **Operator decisions owed (R07):** none.
- The specification row lives in the documentation repository and is not edited by this plan. Where the code cannot meet it as written, the run asks the operator. After the merge the roadmap item of Milestone 12 stays open, because the resource is not served yet.
- ADR rule: the next free number of each ADR directory at outline time (R11); never assume a number. `PLAN-CL-13` deliverable 8 renumbers duplicate ADRs: the test over the real files compares no fixed number.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin; `pom.xml` is not edited. No `catch` of `Exception` or `RuntimeException` in production code.
- Sonar issues are fixed in a pushed commit. The run dismisses none: a finding it holds to be wrong is put to the operator with its key and reason before the merge (`land-spec`, _Run on your own_; for this plan this replaces the dismissal clause of R18).
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit), `verify -Pcoverage` green. The builds of the gates run as `land-spec` says (Builds, Gates 1), the full `verify` at the head included and with no `--timeout`; targeted `-Dtest` and per-module runs serve the work between the gates and replace none. With the build server down a build runs in-process: one that outlasts the 600 s Bash bound is started in the background and its log read to the end.
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Claim Labels

Read by the orchestrator at `f8fabe0de` (2026-12-23); the plan re-grounds each claim at its start.

- OBSERVED: no class in `pm-*/src/main` names `pm://project/knowledge` or builds `facts.adr_index`; `doc/plans/` has no package for the search.
- OBSERVED: `DecisionLogs.project(base, projectId)` reads the plan logs, live and archived, the epic logs and the workspace log, and marks a log `incomplete` (`pm-workflow/.../decision/DecisionLogs.java`, `ProjectDecisionLogs.java`).
- OBSERVED: `LessonStore.list()` answers every lesson with its resolution; `LessonFrontMatter` has `component`, `derived_from_untrusted` and `retired.into`.
- OBSERVED: `AdrLandingNumbers` holds the patterns of an ADR's file name and title and reads no status; `doc/adr/template.adoc` gives the status as one word or phrase, and this repository's ADRs use "Accepted", "Superseded by", "Superseded in part by" and "Amended by" with free text behind them.
- OBSERVED: `DecisionRecord` has no member for a module; a `corrected` line names the decision it corrects in `decision_id`.
- OBSERVED: `SpotlightStage` is in `pm-runtime`, which `pm-workflow` may not use; `SecretRedactor` is in `pm-core`.
- OBSERVED: `ModuleGraph.moduleIds()` (`pm-core/.../discovery/ModuleGraph.java:335`) gives the project's module ids.
- HYPOTHESIS: `FileInventorySource` (`core.discovery`, its component `tracked`) gives the tracked files of the main checkout as a value; confirm at outline that it serves here, and declare a narrow port if it does not.
- HYPOTHESIS: the evidence of a `decided` record leads to its facts snapshot in the store `DecisionFacts` (`core.store`), whose items carry the untrusted mark; confirm at outline. Where no reader exists, the mark comes through a port, and an absent answer counts as untrusted.

## Expected Surface

- `pm-workflow/src/main/java/de/planmarshall/workflow/knowledge/AdrRecord.java` (new, name at outline)
- `pm-workflow/src/main/java/de/planmarshall/workflow/knowledge/AdrFiles.java` (new, name at outline; the reader)
- `pm-workflow/src/main/java/de/planmarshall/workflow/knowledge/KnowledgeIndex.java` (new, name at outline)
- `pm-workflow/src/main/java/de/planmarshall/workflow/knowledge/KnowledgeQuery.java` (new, name at outline)
- `pm-workflow/src/main/java/de/planmarshall/workflow/knowledge/KnowledgeSearch.java` (new, name at outline)
- `pm-workflow/src/main/java/de/planmarshall/workflow/knowledge/KnowledgeAnswer.java` (new, name at outline; the hits, the total and what was not searched)
- `pm-workflow/src/main/java/de/planmarshall/workflow/knowledge/package-info.java` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/knowledge/AdrFilesTest.java` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/knowledge/KnowledgeIndexTest.java` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/knowledge/KnowledgeSearchTest.java` (new)
- `pm-workflow/src/main/java/de/planmarshall/workflow/finalize/AdrLandingNumbers.java` (the shared file-name pattern)
- `pm-workflow/src/test/java/de/planmarshall/workflow/finalize/AdrLandingNumbersTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/testing/generators/WorkflowGenerators.java` [append]
- `pm-workflow/doc/developer/workflow-knowledge.adoc` (new)
- `pm-workflow/doc/adr/workflow-knowledge/001-the-knowledge-search-ranks-without-a-library.adoc` (new; name at outline)
- `pm-workflow/README.adoc` [append]
- `doc/implementation-watch/store-schemas.adoc` [append]
- `doc/plans/owed-outside.adoc` [append]
- `doc/plans/README.adoc` [append]
- `doc/Traceability.adoc` [append]
- Read only: `pm-workflow/src/main/java/de/planmarshall/workflow/decision/DecisionLogs.java`, `pm-core/src/main/java/de/planmarshall/core/store/LessonStore.java`, `pm-core/src/main/java/de/planmarshall/core/store/DecisionRecord.java`, `pm-core/src/main/java/de/planmarshall/core/store/DecisionFacts.java`, `pm-core/src/main/java/de/planmarshall/core/discovery/ModuleGraph.java`, `pm-core/src/main/java/de/planmarshall/core/discovery/FileInventorySource.java`, `pm-core/src/main/java/de/planmarshall/core/queue/SecretRedactor.java`

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic: none that hold the emit; the served resource is owed to `plan-marshall-mcp`.
- Overlaps: the shared bookkeeping files with every plan; ADR files with `PLAN-CL-13` deliverable 8 (numbers only). The gate decides at emit; the later plan merges `main` first.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-103-knowledge-search.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
