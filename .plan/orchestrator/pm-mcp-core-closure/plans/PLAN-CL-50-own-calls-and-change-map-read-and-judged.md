# PLAN-CL-50: Own calls and the change map read and judged: the sections, the simplify facts and the self-review

epic: pm-mcp-core-closure
workstream: WS-08-task-path-own-calls-change-map
lane: runbook
package: own-calls and change-map (reading side; change-map tasks 4 and 5)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R13, R15, R19, R20. (R10: every claim is proved by a test that fails first; R13: format versions stay 1; R15: `pm-workflow` code.)

Plan parameters:

- R06 developer documentation: `pm-workflow/doc/developer/workflow-finalize.adoc` and `workflow-verify.adoc`; ADR directory `pm-workflow/doc/adr/workflow-finalize/` (last `005`; next free number at outline time, R11).
- R12 log message holder: `WorkflowLogMessages`, next free identifier of its level, and `doc/LogMessages.adoc` [append].
- **Read the skills first (R20).** `java-core`, `java-lombok`, `java-null-safety`, `javadoc`, `junit-core` and `cui-testing` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read.

## Objective

The own calls of the writers and the change map are recorded by `PLAN-CL-48` and computed by `PLAN-CL-49`; this plan makes them read and judged. The pull-request body, the landing record and the completion report carry them in the server-owned sections `## Own Calls` and `## Change Map`, the `simplify` review receives the shortcuts as facts and proposes the removal of none whose ending condition has not occurred, and the self-review's facts carry the own calls and the map, so the review judges the change against the intent record and names an own call that works against it. No composer of the body, the record or the report exists at `820d9a5c`; the section renderers are built here and handed to the composers.

## Provenance

- `PLAN-V2-280 D1` (the sections `## Own Calls` and `## Change Map` in the pull-request body, the landing record and the completion report): deliverable 1; it carries the placement half of `PLAN-V2-78 D4`.
- `PLAN-V2-280 D2` (the `simplify` review receives the shortcuts as facts, and the self-review's facts carry the map and the calls): deliverables 2 and 3.
- Package `change-map` tasks 4 (the sections and the shortcut facts) and 5 (the self-review facts): deliverables 1 to 3.
- Package `own-calls` "Reading" (left out of that package): deliverables 1 to 3.
- The section `## Unplanned Changes` (left out of `task-diff-record` and of `PLAN-CL-47`; placed here by the orchestrator 2026-12-11, grilling pass): deliverable 1.
- Owed outside: the unit text of the `pr-author` task and of the self-review, the routes, and the clients' rendering: `plan-marshall-mcp`, `pm-mcp-clients`.

## Deliverables

Three deliverables, one pull request, one commit per concern, in this order. Each re-reads its points at the head of `main` first and says in the progress note what it found. A deliverable not built is said so in the landing message.

1. **The sections `## Own Calls`, `## Change Map` and `## Unplanned Changes` in the three outbound texts (tests first, R10).** (a) Verify first: read the specification (`phase-workflows/05-finalize-review-metrics-descriptor.adoc` `#pr-body-sections` rows `## Change Map`, `## Own Calls` and `## Unplanned Changes` (`:362-364`), `#change-map` item 5; `03-q-gate-and-execute.adoc#own-calls` Reading and `#unplanned-changes` Recording, `:151`), the unplanned changes `PLAN-CL-47` records (its Deliverable 5) in `PLAN-CL-87`'s references record (its unplanned member), `PLAN-CL-81`'s `HiddenCharacters` (`pm-core` `core/text/`), `landing-record.schema.json` and whatever composes a pull-request body, a landing record or a completion report in `pm-*/src/main` (nothing does at `820d9a5c`: `emit-landing` appears in tests only); say in the note which composer exists when the plan runs, and build the section renderers as pure functions the composers call where none exists. (b) The renderer of `## Own Calls` lists every own call of the plan from the decision-log records at `execute.own-call`, shortcuts first, each shortcut with its limit and ending condition; the renderer of `## Change Map` shows the rendered map of `PLAN-CL-49` with its reach and its hard-to-undo decisions; the renderer of `## Unplanned Changes` lists every unplanned change with its provenance (`task_id` and deliverable, or the loop-back round) from the unplanned member of `PLAN-CL-87`'s references record, as `PLAN-CL-47` writes it, read through `PLAN-CL-87` D5's footprint resolver (the live worktree, then the persisted capture, else `unresolved`/`pending`; grilling pass 4, E-1), as a pure renderer (Orchestrator (2026-12-11, grilling pass)); all three are server-composed from records without a model; each renderer applies only the hidden-character check of `HiddenCharacters` (`pm-core`) to the text it renders, and a section with nothing to list is omitted, never empty. The send-time three-check outbound text pipeline (hidden characters, the Markdown stage, the credential check, `05-finalize-review-metrics-descriptor.adoc#outbound-text-credential-check`) is not built here: it is owed to `plan-marshall-mcp` (listed in `PLAN-CL-01`'s owed-outside register). The landing record and the completion report carry the same content as data in the member their schema names, or the schema gap is reported (the schema is not changed here unless the specification says what to add: say which). (c) The tests: a fixture plan with three own calls (one shortcut) giving the section with the shortcut first, its limit and ending condition; a plan with none giving no section; a fixture map giving `## Change Map` with the diagram, reach and hard-to-undo list; two unplanned changes (one from a task, one from a loop-back round) giving `## Unplanned Changes` with each provenance, and none giving no section; an own call carrying a hidden character refused with `hidden_characters` naming the field (through `HiddenCharacters`) — each fails at `820d9a5c`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The `simplify` review receives the shortcuts as facts (tests first, R10).** (a) Verify first: read the specification (`#own-calls` Reading: "The `simplify` review receives the shortcuts as facts and proposes the removal of none whose `ends_when` has not occurred"), `SimplifyStep` (the facts of the review task at `:112-118`, `CLONE_CANDIDATES`, `PROPOSALS`), `SimplifyProposal` and `ProposalRecord`; the step is largely built and carries clone candidates only. (b) The review task's facts carry the plan's shortcuts (path with line, limit, `ends_when`); a proposal whose removal would remove or rewrite the `site` of a shortcut whose `ends_when` has not occurred is refused by the server with the shortcut named, never silently dropped; the occurrence of an ending condition is the operator's or the plan's recorded fact and never the model's claim. (c) The tests: the shortcuts present in the review's facts; a proposal over a shortcut's site refused and named; a proposal over a site whose ending condition is recorded as occurred accepted; a plan without shortcuts unchanged — each fails at `820d9a5c`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **The self-review facts carry the map and the calls, judged against the intent record (tests first, R10).** (a) Verify first: read the specification (`#self-review-submission`, `:259`; `#change-map` item 6), `PLAN-CL-39` (the submission shape `criteria` / `unclaimed` / `conflicts`) and `PLAN-CL-21`, `PLAN-CL-54` (the report and the finalize records this plan reads); the review's facts today carry none of the three. (b) The facts of the task `review-requirement` in `finalize.self-review` carry the intent record, the plan's own calls and the change map; the map is review context only (it blocks nothing and is never a criterion); the submission's `conflicts[]` may name an own call that works against the intent record, by the id of its decision-log record (`D-<n>` at `execute.own-call`, `PLAN-CL-48` D3); this plan hands the plan's own-call record ids to `PLAN-CL-39`'s validation, so an item naming a recorded own call is accepted and an item naming an id the plan does not record as an own call is refused `invalid_link_args` with `rejected.detail` naming the item (the own-call conflict items `PLAN-CL-39` refused as unknown are accepted from here). The plan writes the sentence "a conflict item names an own call by the id of its decision-log record" into `05-finalize-review-metrics-descriptor.adoc#self-review-submission` with the check. An added and a removed third-party coordinate of the map are each an item of the sanity check's `dependencies` step and not a conflict. (c) The tests: the facts carrying the three records; a conflict naming a recorded own call by its decision-log record id accepted; a conflict naming an unknown id, and one naming a decision-log record that is not an own call, refused with the item named; the map absent (an `indeterminate` map) leaving the review's facts complete without it and blocking nothing — each fails at `820d9a5c`. (d) The statements of the three deliverables, written with their code: the developer guides, one ADR per design decision (the pure section renderers as the composers' seam), `doc/Traceability.adoc` rows of `PM-WF-11`, `PM-WF-13`, `PM-WF-21` and `PM-WF-30`, the watch items the package files name deleted where a named test covers their guard, and the removal of change-map tasks 4 and 5 from `doc/plans/change-map.adoc` and of the reading left-out line of `doc/plans/own-calls.adoc`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:**
- Re-read first at the head of `main` (the drafting read `d9f4aa11`, which is `820d9a5c` plus #847; #847 touches only the epic-header files of `core.store`; drop what a merge since then settled and name the commit).
- D1 to D3: each behaviour named in the deliverable is shown by a test that fails at `820d9a5c` with a failing run id; what `SimplifyStep` already holds is reported as held, not as new.
- **No claim that outruns the evidence:** a Done-when met by form is reported as met by form; a section rendered into a fixture composer is reported as such, with the real composer's use (and a body, record or report that does not carry it) listed as owed; the send-time three-check outbound text pipeline is listed as owed to `plan-marshall-mcp`, not built.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone), `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-core -am` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

- Out of scope: the recording of own calls (`PLAN-CL-48`), the computation of the map (`PLAN-CL-49`), the recording of the unplanned changes (`PLAN-CL-47`), the other sections of the body (`## Builder Questions`, `## Operator Paths`, and the rest of the table: their own plans), the unit text of the self-review and of `pr-author`, the clients' rendering, the submission shape itself (`PLAN-CL-39`).
- Owed outside: see Provenance.
- Orchestrator (2026-12-11, grilling pass): `## Unplanned Changes` is this plan's, a pure renderer in Deliverable 1.
- Operator (2026-12-11, grilling pass 3, I6): the unplanned changes (and the measured footprint) are read from `PLAN-CL-87`'s references record; this plan is ordered after `PLAN-CL-87`.
- Orchestrator (2026-12-11, grilling pass 3, E-8, ~85 %): deliverable 3 accepts an own call in `conflicts[]` named by its decision-log record id (`PLAN-CL-48` D3) and writes that sentence into `05-finalize-review-metrics-descriptor.adoc#self-review-submission` with the check.
- Operator (2026-12-11, grilling pass 3, I8): deliverable 1 renders and applies only `HiddenCharacters` (`pm-core`, `PLAN-CL-81`'s); the send-time three-check outbound text pipeline (hidden characters, Markdown stage, credential check) is owed to `plan-marshall-mcp` and listed in `PLAN-CL-01`'s owed-outside register.
- Orchestrator (2026-12-11, grilling pass 4, E-1, ~80 %): deliverable 1 reads the references record (the unplanned member and the measured footprint) through `PLAN-CL-87` D5's footprint resolver, never the record directly.
- Operator decisions still owed (R07): none. If a composer of the body, the record or the report is absent, the renderers are built and the composer is reported as owed; that decision asks nothing that changes the file set.
- ADR rule: the next free number of the ADR directory at outline time (R11); never assume a number.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin; `pom.xml` is not edited. Shipped `.schema.json` and `.properties` files stay byte-stable unless the specification states the member to add (Deliverable 1(b)). No `catch` of `Exception` or `RuntimeException` in production code.
- Sonar issues are fixed in a pushed commit or dismissed with a stated reason `{issue-key}: {reason}` through `plan-marshall:workflow-integration-sonar:sonar_rest transition`; a dismissal the run cannot transmit is a blocker.

## Claim Labels

Read at `d9f4aa11` (`820d9a5c` plus #847); every file cited is identical at `820d9a5c`.

- OBSERVED: no composer of a pull-request body, landing record or completion report exists in `pm-*/src/main` (`git grep` of `PrBody`, `LandingRecord`, `CompletionReport` finds the schema `landing-record.schema.json` and tests only).
- OBSERVED: `SimplifyStep` builds the review task's facts from clone candidates (`SimplifyStep.java:112-118`) and carries no shortcut; the proposal types are `SimplifyProposal` and `ProposalRecord`.
- OBSERVED: the specification names the two sections in its table (`05-finalize-review-metrics-descriptor.adoc:350-360`), the self-review's facts (`:259`) and the map's item 6 (`:312-330`).
- OBSERVED: nothing in `pm-*/src/main` renders `## Own Calls` or `## Change Map`.
- SETTLED (grilling pass 3, E-8): the self-review's submission type of `PLAN-CL-39` takes `conflicts[]` items that name an own call by its decision-log record id, given the plan's own-call ids as an input value; verify at the head (Deliverable 3(a)).
- OBSERVED (`origin/main` `5e1cef34`): no `HiddenCharacters` and no `core/text/` package exist yet; `PLAN-CL-81` builds them.
- HYPOTHESIS: the landing record schema has a member that can carry the two sections as data; verify first (Deliverable 1(a)) and report the gap if not.

## Expected Surface

- `pm-workflow/src/main/java/de/planmarshall/workflow/finalize/OwnCallsSection.java` (new, name at outline)
- `pm-workflow/src/main/java/de/planmarshall/workflow/finalize/ChangeMapSection.java` (new, name at outline)
- `pm-workflow/src/main/java/de/planmarshall/workflow/finalize/UnplannedChangesSection.java` (new, name at outline)
- `pm-workflow/src/test/java/de/planmarshall/workflow/finalize/UnplannedChangesSectionTest.java` (new)
- `pm-workflow/src/main/java/de/planmarshall/workflow/finalize/SimplifyStep.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/finalize/SimplifyProposal.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/finalize/SelfReviewFacts.java` (new, name at outline)
- `pm-workflow/src/test/java/de/planmarshall/workflow/finalize/OwnCallsSectionTest.java` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/finalize/ChangeMapSectionTest.java` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/finalize/SimplifyStepTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/finalize/SelfReviewFactsTest.java` (new)
- `pm-workflow/doc/developer/workflow-finalize.adoc`
- `pm-workflow/doc/developer/workflow-verify.adoc`
- `pm-workflow/doc/adr/workflow-finalize/NNN-the-sections-are-pure-renderers-the-composers-call.adoc` (new; number at outline, R11)
- `doc/implementation-watch/phase-workflows.adoc`
- `doc/specification/phase-workflows/05-finalize-review-metrics-descriptor.adoc` (the `#self-review-submission` sentence: a conflict item names an own call by its decision-log record id; E-8)
- `doc/plans/change-map.adoc`
- `doc/plans/own-calls.adoc`
- `doc/plans/README.adoc` [append]
- `doc/Traceability.adoc` [append]
- `doc/LogMessages.adoc` [append]
- Read only: `doc/specification/phase-workflows/03-q-gate-and-execute.adoc`, `pm-core/src/main/resources/de/planmarshall/core/store/landing-record.schema.json`, `pm-core/src/main/java/de/planmarshall/core/text/HiddenCharacters.java` (`PLAN-CL-81`), `PLAN-CL-87`'s references record and codec (`pm-core` `core.store`, name at its outline) and its footprint resolver (D5, E-1).

## Dependencies and Sequencing

- Depends on: PLAN-CL-48, PLAN-CL-49, PLAN-CL-21, PLAN-CL-54, PLAN-CL-39, PLAN-CL-87
- Waits outside this epic: none to build. The unit text and the routes (`plan-marshall-mcp`) are needed for the sections to appear end to end; the send-time three-check outbound text pipeline is owed to `plan-marshall-mcp` (I8).
- `HiddenCharacters` is `PLAN-CL-81`'s (`pm-core` `core/text/`); it has landed before this plan runs, because this plan follows `PLAN-CL-49`, which follows `PLAN-CL-57`, which follows `PLAN-CL-81`.
- Last plan of the chain `CL-45`, then `CL-46` and `CL-47`, then `CL-48`, then `CL-49`, then this plan.
- Overlaps: `SimplifyStep` and the finalize records with `PLAN-CL-52` and `PLAN-CL-54`; the self-review's facts with `PLAN-CL-39`; `doc/plans/change-map.adoc` and `doc/plans/own-calls.adoc` with `PLAN-CL-48` and `PLAN-CL-49` (the later plan merges `main` first); the other sections of the body with the plans that build them. The gate decides at emit.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-50-own-calls-and-change-map-read-and-judged.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
