# Landing Analysis: PLAN-CL-122 — the code follows the reviews of December

epic: pm-mcp-core-closure
workstream: WS-11
pr: #1379 (`91a5b36f1`), #1380 (`04f9c027c`), both merged on 2026-12-31

> Landing record for PLAN-CL-122, a runbook lane on opencode in two pull requests (message `-001` of `rb-cl-122-the-code-follows-the-reviews-of-december`). The message is a lead; what the orchestrator re-read is said below. Read at `f2918a3c4`.

## Corroborated against ground truth

- 60 and 71 files; +1050/−448 and +1111/−320. The check runs of both merge commits on `main` (Maven build, integration tests, Scorecard) are green. #1378, the one pull request of 120 files, is closed unmerged; the operator chose the split.
- `total_tokens` is unknown (not a defect). Test totals, coverage, the Sonar counts, the reviews and the failing runs are as the run states them.

## Deliverable Fidelity vs Spec

The run claims 6 of 6. Four are met, two have a gap. The acts, the ledger row step and the writer of a catalogue have no caller in this repository yet; the loader of a catalogue runs today.

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 the end of an epic | met | `PlanStructureCheck.java:86`, `EpicArchiveCheck`; `AdditionalRulesTest`, `EpicArchiveCheckTest` |
| D2 taking back a value of a catalogue | met, with a regression (finding 3) | `CatalogueChange`, `CatalogueLoader`; `CatalogueChangeTest`, `CatalogueLoaderTest` |
| D3 a judge check without a verdict | met | `RoleGrader`, `JudgeCheck`; `RoleGraderTest`, `JudgeCheckTest` |
| D4 three closed lists | partly (finding 2) | `WorkflowStatus`, `EnrolmentCodec`, `BuildLogParsers`; their tests |
| D5 a disabled act says why | partly (finding 1) | `EpicActGuard`, `PlanActRefusal`; the tests of its callers |
| D6 one form for a provider and a version | met | `FindingSourceKey.PROVIDER_ID`; all six schema digests agree with pin and ADR |

## Bookkeeping

- [x] row shipped, `pr`, `landing` and plan id stamped; message archived; pair archived
- [x] findings placed (Follow-Ups, `closing-register.md`)

## Follow-Ups

- Findings 1 to 3, false statement 2 and minors 1 to 3: **PLAN-CL-127 D6**.
- False statement 1: PLAN-SE-09 deliverable 5 of `pm-mcp-core-shared-engine` names it already.
- Other minors: `closing-register.md`.

## Three-Layer Analysis

- **Dispatch:** three read-only sub-agents: D1 with D5 and the dialect, D2 with D3, D4 with D6. The orchestrator re-read the lines of findings 1 to 3 and of the false statements; the minors are the sub-agents' reading.
- **Verdict:** layer 1: two false statements. Layer 2: two clauses of the "Done when" are not met. Layer 3: no blocker, three majors; finding 3 runs today, but the level is refused all the same.
- **Not read:** cancellation of a running probe, the units and routes in plan-marshall-mcp, the sealed members of the review-bot catalogue. No build and no test was run.

## Findings

1. **A plan that ended answers with an exception, not with `plan_ended` or `project_released`.** An end moves the plan into the archive, and `pause`, `start` and the preparation of an end read the live status first (`PlanActivityActs.java:182`, `:249`, `requireStatus`; `PlanEndActs.java:248`): `IllegalStateException`, "has no status document". Runtime Lifecycle 02 says `plan_ended`. The tests write an ended status into the live place, which exists only between the commit and the move. The end itself and the cancel behind a hold take no released fact at all: `EpicCancel.cancelForPort` builds its request without it (`EpicCancel.java:226-235`), and `PlanEndActs.end` and `cancelPlan` have no such argument.
2. **An `e2e` gate whose log shows no test still gets its row** where Maven or Gradle ran it. `ChangeLedgerRowStep.populationProblem` asks for measured tests at `module-tests` alone (`ChangeLedgerRowStep.java:463-465`); a compiled module is population enough. Done-when (4) says that such a gate leaves no evidence. `integration-tests` has the same gap from before.
3. **A tampered catalogue file is no longer reported as tampered when something occupies the path of its sidecar.** `CatalogueLoader.readLevel` (`:229-243`) returns before the sidecar is checked: the finding is `CATALOGUE_RECORD_INVALID`, and no `security` record is written. Store Schemas 12 asks for `catalogue_tampered` and the record where a sidecar fails its check. The level stays refused, so no foreign value comes into force.

## False statements

1. `workflow-dialect.adoc:127` and `:227`: the core refuses a reserved word as the name of an entry, the id of a link or its suffix. It reads them since the present snapshot, and `Mutations.agreed()` holds that.
2. ADR `core-analysis/003` says that the validator of the record followed `provider_id` already, ADR `core-store/184` that the records of findings and analysis did. Before this plan all of them had the old form.

## Minors

1. The conflict over an expected value names no revision although the file was read (`CatalogueChange.java:687`); its Javadoc, the register and Runtime Model 01 say it does.
2. Store Schemas 12 (_Integrity_) says that an occupied path is refused on the read in the place of the level file alone; the path of the sidecar is too now.
3. Five messages of `EpicSettingsActsTest` still say `act_not_available`; no test holds the kinds of a job in the status as a literal since they are read from the schema.
4. In a catalogue of the mode `replace` an unset can bring a deciding member of the level below into force without a question, and the value below is read from the release where the machine has none. No shipped catalogue has that mode.
5. A parse error of a level file can show a piece of its text in the finding (older than this plan); a file the daemon cannot read is called rewritable, and the rewrite then fails.
6. `DecompositionCommit.commit` checks its readiness before the guard, so an ended epic with an unready draft answers `decomposition_not_ready`; `EpicChatApply.apply` writes staged rows without the guard (older).
7. A probe in `active_jobs` can be stored, but no path of the engine can start or settle one, and the two readers of a wait name it differently.
8. An enrolment with a glyph that left the set makes every checkout that matches another project answer `EnrolmentRefused` (`ProjectResolver.java:157-172`), as every unreadable enrolment does. The refusal is decided; whether such a glyph was ever written is not known.
9. An enrolled template of the free name `test` is still accepted; no row follows from it.
10. ADR `workflow-dsl/018` was rewritten without an amendment note; a unit with a default of several values prints differently and gets a new digest (none in this repository).

## Claims of the message found wrong

- "D4 — met" and "D5 — met": see findings 1 and 2.
