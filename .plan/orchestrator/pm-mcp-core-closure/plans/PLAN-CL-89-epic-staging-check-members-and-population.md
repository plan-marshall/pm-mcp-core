# PLAN-CL-89: The staging check's members and its population

epic: pm-mcp-core-closure
workstream: WS-03-epic-engine
lane: runbook
package: epic-staging-check-members-and-population

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-CL-89-epic-staging-check-members-and-population.md` and is queued as one row file, `queue/PLAN-CL-89.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief. **Staged on the operator's word of 2026-12-12**, as the fix plan of the two majors the landing of PLAN-CL-07 reported (`landings/PLAN-CL-07.md`, L2-1 and L3-1; the archived spec is `plans/archive/PLAN-CL-07-epic-surface-and-ended-acts.md`).

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R01, R02, R05, R06, R07, R08, R10, R11, R15, R18, R19, R20. (R10: each behaviour is proved by a test that fails first; R07: the two operator decisions below are asked at the outline, never assumed.)

Plan parameters:

- R06 developer documentation: `pm-workflow/doc/developer/workflow-epic.adoc` (exists; the staging-check section is corrected) and the ADR directory `pm-workflow/doc/adr/workflow-epic/` (ADR `002` is corrected in place; a new ADR takes the next free number, R11).
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `junit-core` and `cui-testing` of the coding bundles; say in the first progress note which you read.

## Objective

`EpicStagingCheck` (`pm-workflow`'s `epic` package, merged with `PLAN-CL-07`, PR #868) refuses a candidate when ANY other live row's surface cannot be declared, so one broken row blocks every staging until it is repaired, and its test pins that behaviour. This plan makes the check fail closed without letting one unrelated member block every candidate (the hazard `PM-WATCH-DISP-16` records, which ADR `workflow-epic/002` says the check avoids), and settles the population contract: the `PLAN-CL-07` Done-when asked for a test in which the population holds another epic's row, which was not built because `EpicQueueRow` carries no epic id. `PLAN-CL-08` (admission), `PLAN-CL-10` (decompose) and `PLAN-CL-11` call this check; fixing it first spares each of them the defect.

## Provenance

- `landings/PLAN-CL-07.md` L3-1 (major): `EpicStagingCheck.java:84-86` returns `surface_undeclared` naming the first member whose surface is undeclarable; `EpicStagingCheckTest.java:266-280` enshrines it.
- `landings/PLAN-CL-07.md` L2-1 (major): the D2 Done-when clause "a candidate checked against a population that holds another epic's row" is not built (`EpicStagingCheckTest.java:218-244` hands in only terminal and transferred rows of the same epic); the landing reported D2 met without naming the gap.
- `landings/PLAN-CL-07.md` L2-3: ADR `workflow-epic/002` says `PM-WATCH-DISP-16` was "deleted when this guard landed" (`002:49`) while `doc/implementation-watch/model-work.adoc:701` keeps it.
- Out of this plan by the default profile: the minors of that landing (L3-2 to L3-10, L2-2, L2-4, L2-5), which stay in its record.

## Deliverables

Two deliverables, one commit per concern, tests first (R10). Each re-reads its points at the head of `main` first and says in its progress note what it found.

1. **One unrelated member no longer blocks every candidate (tests first).** Settle the rule against `doc/specification/model-work/08-epic-coordination.adoc` § Staging-Time Surface Disjointness and `PM-WATCH-DISP-16`, then change `EpicStagingCheck.checkAgainst` so that: (a) a member that is ordered with the candidate through `prerequisites[]` (either direction, transitively) needs no surface comparison and never refuses the candidate; (b) the scan does not return at the first member it cannot evaluate: every unordered member is evaluated and the refusal names ALL members it could not evaluate together with ALL overlaps it found, so one refusal carries the whole recovery; (c) an undeclarable member is never read as empty or disjoint (ADR-019) and its refusal names the member's row as the row to repair, separately from the candidate's own `surface_undeclared`, which keeps its code. **Operator decision owed (R07), asked at the outline with the options and a recommendation:** whether an unordered member that cannot be evaluated refuses the candidate (fail closed, now naming every such member and the repair) or admits it with the unevaluated members reported on the `Admitted` outcome. The orchestrator's recommendation is the first (the specification's fail-closed rule, ADR-019), at about 65% confidence. The tests: an ordered member with an undeclarable surface does not refuse; two undeclarable unordered members are both named in one refusal; an overlap and an undeclarable member in one population are both reported; a candidate whose own surface is undeclarable is refused as before; each fails at `900da1fc9` where it states new behaviour and the old `undeclarableMember` test is rewritten, not deleted. Documentation inside this deliverable: correct ADR `workflow-epic/002` (the contradiction between "must not block every candidate" and "an undeclarable member is refused", and its false line that `PM-WATCH-DISP-16` was deleted), the guide section, the `PM-WATCH-DISP-16` entry of `doc/implementation-watch/model-work.adoc` rewritten to its remainder, the `doc/Traceability.adoc` row of PM-WF-15.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:javadoc
   - Persona: implementer
2. **The population contract is settled and tested.** `EpicQueueRow` (owned by `PLAN-CL-05`, which shipped) carries no epic id, so `EpicStagingCheck` cannot recognise another epic's row in the population it is handed, and the `PLAN-CL-07` Done-when clause is unmet. **Operator decision owed (R07), asked at the outline with the options and a recommendation:** (A) the population is a value that names its epic, so the check refuses a population holding a row of another epic with a code naming the row (`EpicPopulation` carrying the epic id and the rows the caller read from that epic's store; no change to `EpicQueueRow`, the schema or the store); or (B) the contract stays with the caller, the Done-when clause is withdrawn, and the specification sentence, ADR `002` and the guide state that the caller owns the population, with a test of the caller-facing contract that the check ignores terminal, transferred and own-archive rows. The orchestrator's recommendation is (A) at about 60% confidence; a change to `EpicQueueRow` or a schema file is not an option here (`PLAN-CL-05` owns the row; a needed change stops this plan and is reported). Whichever is chosen, the clause is tested as it is finally worded: with (A) a population holding another epic's row is refused with a test and a matched admitted control; with (B) the withdrawn clause is struck from the landing record of `PLAN-CL-07` by this plan's landing, and the population test names the caller's contract. Documentation inside this deliverable: the guide section, a new ADR on the population (next free number, R11), `doc/Traceability.adoc`, the `doc/plans/README.adoc` package row.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:javadoc, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:**
- Re-read first at the head of `main` (the drafting read `7f966590a`, which holds `900da1fc9`); drop what a merge since settled and name the commit.
- D1: an ordered member with an undeclarable surface does not refuse the candidate; two undeclarable unordered members are both named in one refusal; an overlap and an undeclarable member are both reported; the candidate's own undeclarable surface keeps `surface_undeclared`. Each new behaviour fails at `900da1fc9` and passes after (a failing run id); the rewritten `undeclarableMember` test holds the final rule.
- D2: the chosen option is stated by the operator's selection (recorded in the progress note), and its test fails at `900da1fc9` (option A: no population value exists) or holds at `900da1fc9` (option B: the caller-facing contract is already the behaviour, so that test is a coverage clause and is labelled so).
- ADR `002` no longer contradicts itself or the watch file; `PM-WATCH-DISP-16` stands in `model-work.adoc` with its remainder.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit), `verify -Pcoverage` and `verify` of `pm-workflow` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

- **Out of scope:** the toggle, the limit and the admission against running plans (`PLAN-CL-08`); the decomposition's own checks (`PLAN-CL-10`); the minors of the `PLAN-CL-07` landing (glob semantics, backslash entries, the guard's flag, the ADR `003` title), which stay in its record; any change to `EpicQueueRow`, the queue schema, `EpicHeader` or a schema file; `DeclaredSurface` and `EpicActGuard`.
- **Owed outside:** the assembly's callers of the check pass the epic id with the rows they read, if option A is chosen (`plan-marshall-mcp`); reported as owed, not built here.
- **ADR rule:** the next free number in `pm-workflow/doc/adr/workflow-epic/` at outline time and again before finalize (R11); never assume one. ADR `002` is corrected in place, with the correction stated in its text.
- No new hand-written double; EasyMock only. No dependency or plugin is added; no `pom.xml` edit. Format versions stay 1. Pre-1.0: no shim.
- Where the project analyses its pull requests with Sonar (`resolve` reports `sonar: configured`): an open Sonar finding is fixed in a pushed commit, or DISMISSED ONLY ON THE OPERATOR'S SELECTION through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`; a dismissal the run cannot transmit is a blocker. The merge gate reads the open-finding count at the head.

## Claim Labels

At HEAD `7f966590a` (origin/main; the merge of `PLAN-CL-07` is `900da1fc9`). Labels: OBSERVED is VERIFIED by this drafting read (the orchestrator re-read each at `900da1fc9`).

- OBSERVED: `EpicStagingCheck.checkAgainst` iterates the other rows, resolves each member's surface and, on `DeclaredSurface.Undeclared`, returns `Outcome.Refused(refusal, List.of(row.planId()), entries)` at once — `pm-workflow/src/main/java/de/planmarshall/workflow/epic/EpicStagingCheck.java:84-86`.
- OBSERVED: the overlap loop skips a member only when it is the candidate or not `LIVE`; an ordered member is still resolved before the ordering is read, so an ordered member with an undeclarable surface also refuses — `EpicStagingCheck.java:78-96`.
- OBSERVED: the ordering test `ordered` terminates through `visited`; a pair ordered both ways counts as ordered — `EpicStagingCheck.java:123-136`.
- OBSERVED: `EpicStagingCheckTest.undeclarableMember` asserts that a member with a `.marshall/local/x.json` entry refuses the candidate, naming the member — `pm-workflow/src/test/java/de/planmarshall/workflow/epic/EpicStagingCheckTest.java:266-280`.
- OBSERVED: the `Population` tests hand in only rows of one epic, of statuses `MERGED`, `TRANSFERRED` and `STAGED`; none holds another epic's row — `EpicStagingCheckTest.java:215-244`.
- OBSERVED: ADR `workflow-epic/002` says `PM-WATCH-DISP-16` "deleted when this guard landed" (`:49`) and also that the check must not let one unrelated member block every candidate (`:17`) and that an undeclarable candidate or member is refused `surface_undeclared`, never skipped (`:28`; `:36` rejects reading it as disjoint), while `doc/implementation-watch/model-work.adoc:701` keeps the watch item.
- OBSERVED: `EpicQueueRow` is declared `record EpicQueueRow(int formatVersion, String planId, String ordinal, int position, …` and its first components name no epic id; the leaf of `PLAN-CL-07` read the whole component list so — `pm-core/src/main/java/de/planmarshall/core/store/EpicQueueRow.java:61` (re-read the remaining components at outline).
- HYPOTHESIS: the specification states no rule for an unordered member that cannot be evaluated; the two options of D1 differ in what it says — confirm/refute at `doc/specification/model-work/08-epic-coordination.adoc` § Staging-Time Surface Disjointness item 2 and `doc/implementation-watch/model-work.adoc` `PM-WATCH-DISP-16` (verify-at-outline).
- Verify-first clause: read `EpicStagingCheck`, its test and the specification section at the head of `main` before naming the rule; if `PLAN-CL-08` has landed since and calls the check, read its call and its test, because a change of the `Outcome` shape reaches it. A refutation loops back to re-scope.

## Expected Surface

Declared by file.

- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/epic/EpicStagingCheck.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/epic/EpicStagingCheckTest.java`
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/epic/EpicPopulation.java` (new; only if option A of D2 is chosen)
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/epic/EpicPopulationTest.java` (new; only if option A of D2 is chosen)
- OBSERVED: `pm-workflow/doc/developer/workflow-epic.adoc`
- OBSERVED: `pm-workflow/doc/adr/workflow-epic/002-a-surface-is-disjoint-or-ordered-through-prerequisites.adoc`
- HYPOTHESIS: `pm-workflow/doc/adr/workflow-epic/NNN-the-staging-population-is-one-epics-rows.adoc` (new; the number is the next free one at outline)
- OBSERVED: `doc/implementation-watch/model-work.adoc`
- OBSERVED: `doc/Traceability.adoc` [append]
- OBSERVED: `doc/plans/README.adoc` [append]
- HYPOTHESIS: `doc/specification/model-work/08-epic-coordination.adoc` (only if the specification must state the member rule or the population contract; verify-at-outline)

Not surface (R19): `EpicQueueRow`, the queue schema and the queue types (`PLAN-CL-05`), `DeclaredSurface.java`, `EpicActGuard.java`.

## Dependencies and Sequencing

- Depends on: none
- Overlaps with: every plan of WS-03 edits `pm-workflow/doc/developer/workflow-epic.adoc`, `doc/Traceability.adoc` and `doc/plans/README.adoc`; `PLAN-CL-08`, `PLAN-CL-10` and `PLAN-CL-11` call `EpicStagingCheck`. Run this plan before `PLAN-CL-10`, whose decomposition stages many rows through the check; `PLAN-CL-08` needs only the shared-file count, which this plan does not change.
- Adjacent to: `DeclaredSurface.java` (its minors stay in the landing record) and `EpicActGuard.java`, both untouched.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-89-epic-staging-check-members-and-population.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
