# PLAN-CL-03: The generated builder check carries what it replaced, and the doubles baselines are classified

epic: pm-mcp-core-closure
workstream: WS-01-closure-and-index-truth
lane: runbook
package: none (test-design residue of the generated builder check; the operator's staging of 2026-12-10)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-CL-03-generated-builder-check-and-doubles.md` and is queued as one row file in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R05, R07, R08, R10, R18, R19, R20, R22. (R10: every claim is proved by a test that fails first where a test is the proof, and by a scratch mutation of the check where the check is the proof; R12: no log record; R20: read `java-core`, `junit-core`, `cui-testing` and `ref-asciidoc` first and say so.)

## Objective

PLAN-V2-141 replaced 25 hand-written builder classes by one generated check per module and moved the test design to ADR 034. Its three-layer landing found that the check does not carry every assertion of five deleted classes (its container and boolean placeholders are all empty or all `true`), that nothing enforces that a deleted record ran the equality branch, and that the carried scope of the 141 spec was dropped without being named: stale figures in ADR 034, two documents that cite deleted tests, the sentence of `CLAUDE.md` that waits for PLAN-V2-125 and PLAN-V2-126 (which no plan of this epic runs), and baselines of hand-written doubles nobody classified. This plan closes those. Nothing here deletes a further test: where an assertion cannot be carried, the class is restored or the loss is named in the retention table.

## Provenance

- Old `PLAN-V2-297 D1` (the check carries the container and boolean assertions) — deliverable 1.
- Old `PLAN-V2-297 D2` (the equality branch is enforced, the check cannot pass empty) — deliverable 2.
- Old `PLAN-V2-297 D3` (the dropped documents and the stale figures) — deliverable 3. The `CLAUDE.md` sentence that D3 aligned moves to deliverable 4, where it becomes true (regr-G D20).
- Old `PLAN-V2-297 D4` (the baselines of the hand-written doubles are classified) — deliverable 4, with the conversion debt recorded as frozen debt (grilling pass 2, H8).
- Dropped: old D3's `java:S5778` wording of the 68 issues is kept only as a pull request body figure (a figure, not work).
- Owed outside: none. The six side items of PLAN-V2-297 are closed as accepted (Standing Constraints).

## Deliverables

1. **The generated check carries the container and boolean assertions (tests first, R10).** In the three copies of `GeneratedBuilderContractTest` (`pm-core`, `pm-runtime`, `pm-workflow`) the placeholder of a `List`, `Set`, `Map` or `Optional` component is populated and distinct per component (a value that records which component it was handed to), and a boolean component alternates, so a builder that crosses two setters fails. For each of the five deleted classes the landing names (`RuntimeDrainRecordsTest`, `UnitFrontmatterRecordsTest`, `WorkflowDefinitionRecordsTest`, `PlanInstanceComposerRecordsTest`, `InstancePrunerRecordsTest`) the retention row of ADR 034 either states that the check now carries the assertion, with the failing mutation, or the class is restored from `8e294265^1` and the row says why. The break-the-code evidence is one run per kind of placeholder, not "as above", and is cited by the commit or the test's display name, never by a path under the ignored `.plan/`.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: module-tester
2. **The equality branch is enforced and the check cannot pass empty (tests first, R10).** A record whose canonical constructor refuses the generated placeholders is a named exception in a set beside `WITHOUT_LOMBOK_BUILDER`, with the reason per record; an unnamed record on the refusal branch fails the run, so the `(refused)` suffix of the display name is no longer the guard. The check fails when it enumerates no record, when builder detection finds nothing among the records of four or more components, and when a null placeholder is generated for a component the owner would accept as null (a dropped setter then passes). `exclusionsAreNamed` reports the names it found in its message. The change is the same in the three copies; the records named in `WITHOUT_LOMBOK_BUILDER` at head (`verify.StageJobGroup`, `UnitGraph.CycleScope`, `plan.PlanFacts`) stay.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: module-tester
3. **The stale statements and figures of the 141 landing are corrected.** ADR 025 gets a pointer to ADR 034 and says which of its counts and leads the retention table closed; `doc/adr/README.adoc:34` and `doc/adr/007-specifications-of-the-engine-in-this-repository.adoc:6` are read against the head and changed only where they say something false; ADR 034's figures are corrected to the measured ones (the line count of the three test trees by `numstat`, the test count at the head it names, the per-module before and after counts); `doc/implementation-watch/filesystem-layout.adoc:43` (`ProjectResolverEnrolmentTest`) and `pm-core/doc/adr/core-store/040-a-question-set-is-asked-whole.adoc:68` (`QuestionLogMalformedTest`) name the classes that now hold those tests (ADR 034's table names them: `ProjectResolverTest.Enrolment`, `QuestionLogStoreTest.Malformed`). The pull request body carries the `java:S5778` count of the `*BuilderContractTest` classes before and after, and which of the 68 issues of the 2026-11-14 ordering decision are still open.
   - Skills: pm-documents:ref-asciidoc, pm-documents:ref-documentation
   - Persona: documenter
4. **The three baselines of hand-written doubles are classified as frozen debt, and the sentence of `CLAUDE.md` becomes true without loosening the rule (tests first, R10).** The baselines `pm-core` 88, `pm-runtime` 72 and `pm-workflow` 94 entries (`hand-written-doubles.txt`) are split into the closed-list entries of ADR 026, the data types (stateless `*Outcome` and `*Reason` enums, excluded by a scan rule or listed as data) and the frozen debt (the remaining population, accepted as it stands; no plan converts it); each `HandWrittenDoubleScanTest` checks that every entry is in one class and still fails for a deliberately added double outside the closed list, and a line added to a baseline is not a way to admit a new double: the frozen-debt set is pinned as the set at the plan's named commit, held by the scan test itself (the pinned set or its count, with the commit named), not only by the editable baseline, and the scan test fails when the frozen-debt entries are not a subset of the pinned set, so the count may only fall. A scan test reads the repository root as `NullMarkedPackagesTest` does, if it still reads `src/test/java` relative to the working directory. The rule stays as it is: a new hand-written double needs ADR 026 amended. Only the clause "until PLAN-V2-125 and PLAN-V2-126 convert it" in `CLAUDE.md:200` and the matching sentence of ADR 026 (`:130`) are rewritten, because no plan converts the population: they say that the population the baselines name is frozen debt, accepted, and that a new double still needs ADR 026 amended. No scan widening, no shared parser, no change of the `pm-runtime:tests` includes: the operator closed them as "keep as is" (Standing Constraints).
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: module-tester

**Done when:**
- Re-read first at the head of `main` (the staging read `d9f4aa11`); drop what a merge since settled and name the commit.
- D1: a scratch mutation that crosses two container setters of one of the five records fails the generated check in its module (cited by commit or test name) and passes after the revert; each of the five retention rows names the carrying check or the restored class; no row cites "as above".
- D2: a scratch record whose constructor refuses the placeholders and is not in the named set fails the run; an empty enumeration fails the run; a dropped setter on a component whose placeholder is null fails the run or the record is named; `exclusionsAreNamed` fails with the record's name in its message; the three copies agree except for the package, the imports and the named sets.
- D3: each corrected statement is checked against the file it names; every figure of ADR 034 is reproducible from the commit it names; the two stale test names are replaced; every link resolves.
- D4: the three baselines carry the three classes of entry (closed list, data, frozen debt), an entry in no class fails its scan test, a deliberately added double outside the closed list still fails, a planted double together with a new frozen-debt line for it in the baseline still fails (the pinned set refuses the line), removing a frozen-debt entry passes, `CLAUDE.md:200` and ADR 026 name the baseline population as frozen debt and still require an amendment of ADR 026 for a new double, and no sentence names a conversion plan.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone), `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-core,pm-runtime,pm-workflow -am` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

- **Out of scope:** the generators and every other test class; production code; `pm-runtime/pom.xml`; a further deleted test.
- **Owed outside:** none.
- **Operator decisions still owed (R07):** none.
- **No ADR is expected** (ADR 034 and ADR 026 are amended in place); if a decision is taken the number is the next free of `doc/adr/` at outline time, renumbered against `origin/main` (R11).
- **No new hand-written double**; no dependency or plugin; no `pom.xml` edit; shipped `.properties` and `.schema.json` stay byte-stable; the pre-commit gate's canonical output is not undone.
- Operator-delegated decision (2026-12-10, operator: "decide all where you are more than 70% confident"): (operator answer "yes") the plan runs its four deliverables; the six side items of PLAN-V2-297 are closed as "keep as is": the three copies stay (ADR 034), the Proxy of the generated check is part of the check and not a test double, the doubles scan is not widened, the scan tests keep their own parsers, the `pm-runtime:tests` includes and the `*IT` classes on `TestBases` stay. They go into `closing-register.md` as accepted. The outline does not ask again.
- Operator (2026-12-11, grilling pass 2, H8): deliverable 4 does not loosen the `CLAUDE.md` rule on hand-written doubles; a new hand-written double needs ADR 026 amended. The baseline population is frozen debt, accepted in `closing-register.md` (the orchestrator writes that entry); no conversion plan is staged. Deliverable 4 records and classifies the baseline as frozen debt and rewrites only the clause that waits for PLAN-V2-125 and PLAN-V2-126.
- Orchestrator (2026-12-11, grilling pass 4, A-4, ~80 %): deliverable 4 pins the frozen-debt set at a named commit (the count may only fall); a planted double with a new baseline line for it still fails the scan test.

## Claim Labels

- OBSERVED: every `List`, `Set`, `Map`, `Optional` placeholder is empty (`pm-core/.../testing/GeneratedBuilderContractTest.java:277-288`) and every boolean `true` (`:225-227`) at `d9f4aa11`.
- OBSERVED: a record whose constructor refuses the placeholders falls to refusal parity (`:118-127`); only the `(refused)` display-name suffix shows it (`:74,163-175`); `WITHOUT_LOMBOK_BUILDER` is empty in `pm-core` (`:131`), non-empty in `pm-workflow` (`:134`) and `pm-runtime` (`:131`); `exclusionsAreNamed` builds the names and omits them from the message (`:136-143`); the output directory is the cwd-relative `target/classes` (`:329`).
- OBSERVED: `doc/adr/025-test-design-layering-base-classes-and-fixtures.adoc` does not mention ADR 034; ADR 034 states "15110 at the head" and "about 985 lines" (`:636-637,661`); `filesystem-layout.adoc:43` cites `ProjectResolverEnrolmentTest`; `core-store/040:68` cites `QuestionLogMalformedTest`.
- OBSERVED: the baselines hold 88, 72 and 94 lines; `CLAUDE.md:200` and `ADR 026:130` still wait for PLAN-V2-125 and PLAN-V2-126.
- HYPOTHESIS: `doc/adr/README.adoc:34` and ADR 007's status paragraph (`:6`) already say what is true (they name ADR 016, ADR 027 and the missing `links.yml`) — confirm at those lines; if so, D3 changes neither (verify-at-outline).
- OBSERVED: the `pm-core` `HandWrittenDoubleScanTest` reads `src/test/java`, the baseline and the output relative to the working directory (`:45,46,139-141`).
- HYPOTHESIS: the `pm-runtime` and `pm-workflow` copies of the scan test read the same relative paths — confirm at the two classes (verify-at-outline).
- Verify-first clause: the outline re-reads each point at the head of `main`; a point settled by a merge since is dropped with the commit named.

## Expected Surface

- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/testing/GeneratedBuilderContractTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/testing/GeneratedBuilderContractTest.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/testing/GeneratedBuilderContractTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/testing/HandWrittenDoubleScanTest.java`
- OBSERVED: `pm-core/src/test/resources/hand-written-doubles.txt`
- OBSERVED: `pm-runtime/src/test/resources/hand-written-doubles.txt`
- OBSERVED: `pm-workflow/src/test/resources/hand-written-doubles.txt`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/testing/HandWrittenDoubleScanTest.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/testing/HandWrittenDoubleScanTest.java`
- OBSERVED: `doc/adr/034-the-test-design-rework-follows-the-retention-table.adoc`
- OBSERVED: `doc/adr/025-test-design-layering-base-classes-and-fixtures.adoc`
- OBSERVED: `doc/adr/026-the-kept-hand-written-test-doubles-are-a-closed-list.adoc`
- OBSERVED: `doc/adr/README.adoc`
- OBSERVED: `doc/adr/007-specifications-of-the-engine-in-this-repository.adoc`
- OBSERVED: `doc/implementation-watch/filesystem-layout.adoc`
- OBSERVED: `pm-core/doc/adr/core-store/040-a-question-set-is-asked-whole.adoc`
- OBSERVED: `CLAUDE.md`
- HYPOTHESIS: a restored builder class of the five records (its path as in `8e294265^1`), only where the check cannot carry its assertion.

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic: none (the operator answered on 2026-12-10, see Standing Constraints).
- Overlap: the three `GeneratedBuilderContractTest` copies cover every record of four or more components, so each plan that adds one is checked by this plan's stricter check: a plan landing after this one may need a named exception. `CLAUDE.md` is also touched by nobody else in the epic; PLAN-PV-05 (providers) edits `CLAUDE.md` (the module lists), this plan edits only `:200`; never concurrently, the later one rebases. The three test trees are otherwise disjoint from the other plans of WS-01.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-03-generated-builder-check-and-doubles.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
