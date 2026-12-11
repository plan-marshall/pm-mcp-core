# PLAN-V2-297: The generated builder check and the carried scope of PLAN-V2-141: container placeholders, the enforced equality branch, the dropped documents and the baselines

epic: pm-mcp-core-m2-m4-v2
workstream: WS-11
origin: the three layer-2 majors of the landing of PLAN-V2-141 (#835, `8e294265`; `landings/PLAN-V2-141.md`), staged as ONE cleanup plan on the operator's word of 2026-12-10 ("yes"). The minors of that landing stay in its record.
lane: runbook

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-V2-297-the-generated-builder-check-and-the-carried-scope-of-141.md` and is queued as one row file, `queue/PLAN-V2-297.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-m2-m4-v2/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R05, R06, R07, R08, R09, R10, R11, R12, R13, R14, R15, R16, R17, R19, R20. (R10: every claim is proved by a test that fails first, where a test is the proof and a scratch mutation of the check where the check is the proof; R12: no log record expected; R14 and R16 do not apply: test trees and documents only.)

Plan parameters:

- R06 developer documentation: none new; the ADRs below are amended in place, and the retention table of ADR 034 is the authoritative record of what each deleted class asserted. No new ADR unless a decision is taken (the operator's word is needed for the open items under Standing Constraints). Layout: workstream WS-11.
- **Read the skills first (R20).** `java-core`, `junit-core`, `cui-testing` and `ref-asciidoc` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui,pm-documents}/skills/`; say in the first progress note which you read.

## Objective

PLAN-V2-141 replaced 25 hand-written builder classes by one generated check per module and moved the test design to ADR 034. Its landing read three layer-2 majors, which this plan closes: (1) the generated check does not carry every assertion of five deleted classes, because its placeholders for containers and booleans are all empty or all `true`; (2) nothing enforces that a deleted record ran the equality branch, so a record whose constructor refuses the placeholders silently falls to refusal parity; (3) the carried scope of the 141 spec was dropped without being named: the amendments of ADR 025, `doc/adr/README.adoc` and ADR 007, the doubles baselines and the `CLAUDE.md` sentence, and the `java:S5778` count. The same landing found the stale names of the deleted tests in two documents and the ADR's wrong figures; both ride the document deliverable. Nothing here deletes a further test: where an assertion cannot be carried, the class is restored or the loss is named in the retention table.

## Deliverables

Four deliverables, one pull request, one commit per concern, in this order (test order inside D1 and D2: the failing mutation first, then the fix). A deliverable not built is said so in the landing message.

1. **The generated check carries the container and boolean assertions (L2-1).** The placeholder of a `List`, `Set`, `Map` or `Optional` component is populated and distinct per component (a value that records which component it was handed to), a boolean component alternates, in the three copies of `GeneratedBuilderContractTest` (`pm-core`, `pm-runtime`, `pm-workflow`; `GeneratedBuilderContractTest.java:225-227, 277-288` at `8e294265`). For each of the five deleted classes the landing names (`RuntimeDrainRecordsTest`, `UnitFrontmatterRecordsTest`, `WorkflowDefinitionRecordsTest`, `PlanInstanceComposerRecordsTest`, `InstancePrunerRecordsTest`) the retention row of ADR 034 either states that the check now carries the assertion, with the failing mutation, or the class is restored from `8e294265^1` and the row says why. The break-the-code evidence is one run per kind of placeholder, not "as above" for 24 rows, and its log is cited by a path that outlives the plan (the commit, or the test's own display name), not by a path under the ignored `.plan/`.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: module-tester
2. **The equality branch is enforced and the check cannot pass empty (L2-2, L3-1, L3-3).** A record whose canonical constructor refuses the generated placeholders is a named exception in a set beside `WITHOUT_LOMBOK_BUILDER` (with the reason per record); an unnamed record on the refusal branch fails the run, so the `(refused)` display-name suffix is no longer the guard. The check fails when it enumerates no record, when the builder detection finds nothing among the records of four or more components, and when a null placeholder is generated for a component the owner would accept as null (a dropped setter then passes). `exclusionsAreNamed` reports the names it found in its message. The same change in the three copies; the records named in `WITHOUT_LOMBOK_BUILDER` at `8e294265` (`verify.StageJobGroup`, `UnitGraph.CycleScope`, `plan.PlanFacts`) stay as they are.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: module-tester
3. **The dropped documents and the stale figures (L2-6, L2-7, L2-8).** ADR 025 is amended: its counts (79/55/18/2 at its writing) and its leads carry a pointer to ADR 034 and say which findings the retention table closed. `doc/adr/README.adoc:34` and `doc/adr/007-specifications-of-the-engine-in-this-repository.adoc:6` (item 98 of the 2026-11-23 carry) are brought to what is true at the head. The `CLAUDE.md` sentence "until PLAN-V2-125 and PLAN-V2-126 convert it" is aligned with what the scan test demands (a baseline line, not an ADR amendment) once the baselines are classified (D4). ADR 034's wrong figures are corrected: "about 985 lines of test code net" against the measured `numstat` of the three test trees, "15110 at the head" against 15111, the head at which the measurements were taken, per-module before and after test counts, and the coverage figures also in the pull request body. `doc/implementation-watch/filesystem-layout.adoc:43` (`ProjectResolverEnrolmentTest`) and `pm-core/doc/adr/core-store/040-a-question-set-is-asked-whole.adoc:68` (the path of `QuestionLogMalformedTest.java`) name the classes that now hold the tests. The pull request body carries the `java:S5778` before and after count of the `*BuilderContractTest` classes (71 of 77 in `pm-core` hold `assertThrows` at `8e294265`) and says which of the 68 issues of the 2026-11-14 ordering decision are still open and why.
   - Skills: pm-documents:ref-asciidoc, pm-documents:ref-documentation
   - Persona: documenter
4. **The baselines of the hand-written doubles are classified (carried items (a), (c), (e) of the 2026-11-14 carry).** The three `hand-written-doubles.txt` baselines (`pm-core` 88, `pm-runtime` 72, `pm-workflow` 94 entries at `2f503b08`) are split into the closed-list entries of ADR 026, the data types (stateless `*Outcome` and `*Reason` enums, excluded by a scan rule or listed as data) and the conversion debt, so that the `CLAUDE.md` sentence is true; each of the three `HandWrittenDoubleScanTest` classes finds the repository root as `NullMarkedPackagesTest` does instead of reading `src/test/java` relative to the working directory, if it still does. No scan widening (item (b)), no shared parser and no change to the test-jar includes of `pm-runtime` (items (c) share and (d)): those are the operator's, see Standing Constraints.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: module-tester

**Done when:**
- Re-read first at the head of `main` (the leaf read `8e294265`, and `2f503b08` for the baselines, on 2026-12-10); drop what a merge since settled and name the commit.
- D1: a scratch mutation that crosses two container setters of one of the five records fails the generated check in its module (failing log cited by commit or test name) and passes after the revert; every one of the five retention rows of ADR 034 names either the carrying check or the restored class; no row cites "as above" for its evidence.
- D2: a scratch record whose constructor refuses the placeholders and is not in the named set fails the run; an empty enumeration fails the run; a dropped setter on a component whose placeholder is null fails the run or the record is named; `exclusionsAreNamed` fails with the record's name in its message; the three copies agree except for the package, the imports and the named sets.
- D3: ADR 025, `README:34`, ADR 007:6 and the `CLAUDE.md` sentence say what the head says (each statement checked against the file it names); every figure ADR 034 states is reproducible from the commit it names; the two stale test names are replaced by the classes that hold the tests; every link resolves (R17); the pull request body carries the `java:S5778` count.
- D4: the three baselines carry the three classes of entry, each entry's class is checked by the scan test (an entry in no class fails it), and a deliberately added hand-written double outside the closed list still fails the scan.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone), `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-core,pm-runtime,pm-workflow -am` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

Plan-specific constraints (the epic-wide rules are in `standing-rules.md`):

- **Quality must not fall.** No assertion is weakened and no test is deleted to make the work fit; where the generated check cannot carry an assertion the class stays and the retention row says so.
- **Open items for the operator, not decided here:** widening the doubles scan (item (b)); one shared parser of the three scan tests in `pm-core:tests`, which is an ADR 012 question; the `pm-runtime:tests` includes (item (d)), which touches `pm-runtime/pom.xml`; whether the 7 `*IT` classes and `JobEnrolmentFixture` stay on `TestBases`; the Proxy of the generated check as a hand-written fake; the three copies of the check against the "published once in `pm-core:tests`" rule (ADR 034:85-86 chose copies). A deliverable that needs one of them stops and says so.
- **No new hand-written double.** Doubles are EasyMock; no dependency or plugin is added; no `pom.xml` is edited.
- **Shipped `.properties` and `.schema.json` files stay byte-stable.**
- **The pre-commit gate's canonical output is not undone** (see PLAN-V2-284 Deliverable 3).
- Where the project analyses its pull requests with Sonar (read it over plain HTTP: `pullRequest=N`, never `branch=<feature>`): an open Sonar issue is fixed in a pushed commit, or dismissed with a stated reason recorded as `{issue-key}: {reason}` and transmitted through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`. A dismissal the run cannot transmit is a blocker.

## Claim Labels

The points are the findings of the three-layer analysis of PLAN-V2-141 at `8e294265` (2026-12-10, a read-only leaf; the orchestrator re-read the decisive lines); the outline re-reads each.

- OBSERVED: every `List`, `Set`, `Map` and `Optional` placeholder is empty and every boolean `true` (`pm-core/src/test/java/de/planmarshall/core/testing/GeneratedBuilderContractTest.java:225-227, 277-288`); the deleted tests of the five records used distinct populated values; ADR 034 keeps `InstanceInputs` and `LinkSpec` for the same reason (`:550-554`).
- OBSERVED: a record whose constructor refuses the placeholders falls to refusal parity (`GeneratedBuilderContractTest.java:118-127`) and only the `(refused)` suffix of the display name shows it (`:74, 163-175`); `WITHOUT_LOMBOK_BUILDER` is empty in `pm-core` (`:131`); `exclusionsAreNamed` builds the list of names and omits it from the message (`:136-143`); the output directory is the cwd-relative `target/classes` (`:329`).
- OBSERVED: `doc/adr/025-test-design-layering-base-classes-and-fixtures.adoc` is not in the merge stat of `8e294265`; `doc/implementation-watch/filesystem-layout.adoc:43` cites `ProjectResolverEnrolmentTest`; 71 of 77 `*BuilderContractTest` classes of `pm-core` hold `assertThrows`.
- HYPOTHESIS: the baselines, the `CLAUDE.md` sentence at `CLAUDE.md:200` and the working-directory read of the scan tests have moved since the 2026-11-14 carry (the baselines hold 88, 72 and 94 entries at `2f503b08`, not 81, 81 and 91); the outline re-reads each.
- Verify-first clause: the outline re-reads each point at the head of `main` before it acts; a point settled by a merge since is dropped with the commit named.

## Expected Surface

Declared by file.

- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/testing/GeneratedBuilderContractTest.java`, `pm-runtime/src/test/java/de/planmarshall/runtime/testing/GeneratedBuilderContractTest.java`, `pm-workflow/src/test/java/de/planmarshall/workflow/testing/GeneratedBuilderContractTest.java`.
- OBSERVED: `doc/adr/034-the-test-design-rework-follows-the-retention-table.adoc`, `doc/adr/025-test-design-layering-base-classes-and-fixtures.adoc`, `doc/adr/README.adoc`, `doc/adr/007-specifications-of-the-engine-in-this-repository.adoc`, `CLAUDE.md`, `doc/implementation-watch/filesystem-layout.adoc`, `pm-core/doc/adr/core-store/040-a-question-set-is-asked-whole.adoc`.
- OBSERVED: `pm-core/src/test/resources/hand-written-doubles.txt`, `pm-runtime/src/test/resources/hand-written-doubles.txt`, `pm-workflow/src/test/resources/hand-written-doubles.txt` and the three `HandWrittenDoubleScanTest` classes.
- HYPOTHESIS: a restored builder class of the five records (path as in `8e294265^1`), only where the check cannot carry its assertion.

Not surface (R19): `doc/Traceability.adoc` unless a restored class needs its link back; `pm-runtime/pom.xml`.

## Dependencies and Sequencing

- Depends on: PLAN-V2-141
- PLAN-V2-141 is shipped (#835). No other plan owns the generated check or the baselines now; PLAN-V2-125 and PLAN-V2-126 are shipped. The unit hub guards PLAN-V2-289 shipped touch other files.
- Overlaps with: none staged; the three test trees are also read by every plan that adds a record of four or more components, which the generated check now covers.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-m2-m4-v2/plans/PLAN-V2-297-the-generated-builder-check-and-the-carried-scope-of-141.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
