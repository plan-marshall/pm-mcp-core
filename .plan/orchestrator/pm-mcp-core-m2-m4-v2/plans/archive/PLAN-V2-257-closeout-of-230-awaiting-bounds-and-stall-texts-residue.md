# PLAN-V2-257: The closeout of PLAN-V2-230: the half of the call-path sentence that did not land, the row order no test pins, the sentences weaker or stronger than the code, and the two literals that stayed uncommented

epic: pm-mcp-core-m2-m4-v2
workstream: WS-10
origin: the three-layer analysis of the landing of PLAN-V2-230 (`landings/PLAN-V2-230.md`, #718 `5a526202`, the orchestrator's analysis of 2026-12-03, a read-only leaf whose decisive points the orchestrator re-read at their lines): the loop is correct, all eleven named mutations are falsified by reading, the surface is exact and the review gate and Sonar read clean; what is left is the first half of D2(e) (`state-catalogue/01:274`), an ordering sentence of the check no test pins, two sentences weaker than the code, an unconditional `transaction_id` wording while the detector writes none, an internal tension in `core-service.adoc`, a muddled display name, two classes whose `execute.review` literal is uncommented, and the lane's imprecise engine cite. No staged plan owns this surface, so the leftovers are staged as one regular closeout plan.
lane: runbook

> Staged plan spec — one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off.
> Lives at `plans/PLAN-V2-257-closeout-of-230-awaiting-bounds-and-stall-texts-residue.md` and is queued as one row file, `queue/PLAN-V2-257.json`,
> in the epic ledger (lane `runbook`). The orchestrator EMITS the command below; it never launches the plan inline.
> This spec is SELF-SUFFICIENT together with the standing rules its First Instruction names.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-m2-m4-v2/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with their revision (`r7`; R21 binds the orchestrator's analysis and not this plan), and repeat the revision and the rule ids in your landing message.

Rules that apply to this plan: R01, R02, R05, R06, R08, R10, R13, R18, R19, R20.

Plan parameters: R06 — developer documentation `pm-core/doc/developer/core-spi.adoc` and `core-service.adoc` where a sentence changes; ADR none (a changed sentence of ADR `core-spi/019` or `runtime-start/018` carries the stamp "(amended 2026-12-03 by PLAN-V2-257)"); layout WS-10. **Read the skills first (R20):** `java-core`, `junit-core`, `javadoc` and `cui-testing` of `/home/oliver/git/plan-marshall/marketplace/bundles/pm-dev-java*/skills/`, and `ref-asciidoc`, `ref-documentation` of `pm-documents`; say in the first progress note which you read. After the last edit, scan every changed file for leftover tool-call markup (`</content>`, `</invoke>`, `<parameter`, `antml:`).

## Objective

PLAN-V2-230 made the awaiting-bounds check inspect every row and made its texts agree. The analysis found no defect in the loop; the residue is a pin, a half sentence, and the words around them. No behaviour changes.

## Deliverables

All references are read at `5a526202` (`origin/main` after #718) and re-read at the head of `main` before editing; drop what a merge since then settled and name the commit.

1. **The pin and the check's own words (`pm-core`, `core.spi`).** (a) A test with a row that is both defective and outside the event set pins that the row's own violations come before the `EVENT_OUTSIDE_ROW` violation, and a second pins the order among the three row violation kinds, each failed by swapping the calls in `AwaitingBoundsCheck.violationsOf` (a scratch mutation, reported by log id, never committed). (b) The first sentence of the class Javadoc of `AwaitingBoundsCheck` and the package text of `core.spi` say what the code does: the check also inspects the rows no registered primitive uses. (c) The display name of the mixed-reference test (`AwaitingBoundsCheckTest:359-362`) says "a source that takes no name", not "an unnamed source".
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java:javadoc, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The texts that say more or less than the code.** (a) The call path: `state-catalogue/01-conventions-generic-conditions.adoc:274` says the hold's list is empty where the Call-Path Breadcrumb is absent and the audit record leaves the detail out (the half of PLAN-V2-230's 2(e) that did not land; read the neighbouring `runtime-start.adoc` sentence and the hypermedia format first, and say in the landing message whether the sentence was in fact already true). (b) The `transaction_id` of the stall record is stated as the specification and the code have it: the detector passes none today (ADR `runtime-start/018` `:90-94`), so `stall-clocks-and-overdue-waits.adoc:15`, `store-schemas/12-machine-stores.adoc:359` and ADR 018 decision 2 (`:43-44`) say "when the caller issues one", as the `planStalled` Javadoc does (`AuditEvent.java:383`); the audit reader's acceptance of a record without the member is read at `store-schemas/12:297` and the sentence is made consistent, or the landing message names the open case. (c) `core-service.adoc:160-165` and `AuditEvent.java:367-370`: the factory writes the correlation ids the scope's status names, and the record's own `transaction_id` is a separate sentence, not a tension inside one.
   - Skills: pm-documents:ref-asciidoc, pm-documents:ref-documentation, pm-dev-java:javadoc
   - Persona: documenter
3. **The literals and the statements of the lane.** (a) `"execute.review"` in `AuditEventTest` (three lines) and `StalledScopeDetectorRecordsTest` (three) is either drawn or carries the one-line comment the other class has ("a fixture state name, not a contract value"); the display name of `AuditEventTest:95-96` states what the test covers without naming a plan that will merge. (b) State once in this plan's landing message: the engine cite of PLAN-V2-230's hypothesis (`finish()` is a private method of the inner class `Run`, at `WorkflowEngine.java:2046`, and `Run.unwindAll()` at `:2042` is a third callStack-only builder reached by `unwindToFallback`), the spec's contradicting sentence about the Status line (`core-spi/002:33` is a Consequences bullet), and that D1's "fails at `e58c761a`" clause was reasoned and not run. Change no file for (b).
   - Skills: pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: module-tester

**Done when:**
- Deliverables 1 to 3 hold at the head of `main`.
- The two order tests of 1(a) fail under the swap of the two calls in `violationsOf` and pass without it (reported by log id), and no other test changes outcome; `git diff` of `pm-core/src/main` and `pm-runtime/src/main` shows Javadoc only.
- `git grep -n '"execute.review"' pm-core/src/test pm-runtime/src/test` shows each remaining literal under a comment that says why it stays or none.
- Every sentence named in 2 says no more and no less than the code and the specification beside it; every added link and anchor resolves; no leftover tool-call markup; no schema, dependency, POM, stored format or log message changes.
- Build: `verify -Ppre-commit`, the module tests of `pm-core` and `pm-runtime` green at the head; the Sonar condition is read by `pullRequest=N` over plain HTTP and stated as read (0 only if the analysis exists).

## Standing Constraints

- **Read every cited line at the head first** and drop what a merge settled.
- **No behaviour changes.** The check's result for any input stays exactly what it is; a mutation made to prove a pin is reverted and reported.
- **Not reopened:** the loop, the eleven pins, the spare-row decision of ADR `core-spi/019`, the D3 draws that held.
- **Not this plan's:** the assembly's registry test, rows and groups (the repository `plan-marshall-mcp`); the detector's issuing a `transaction_id` (PLAN-V2-221); the roadmap and the requirements of the documentation repository.
- **No dependency or plugin is added.** No more than 100 files per pull request.
- **Tests that can fail.** Each new test names the line whose change flips it.

## Claim Labels

All lines read at `origin/main` `5a526202` on 2026-12-03 (the leaf's reading; the orchestrator re-read each decisive point at its line).

- OBSERVED: the ordering sentence is in the `@return` of `check`; no test has a row both defective and outside the event set — `pm-core/src/main/java/de/planmarshall/core/spi/AwaitingBoundsCheck.java:46-52`, `AwaitingBoundsCheckTest`
- OBSERVED: the class's first sentence and the package text describe the rows of registered primitives only — `AwaitingBoundsCheck.java:22-23`, `pm-core/src/main/java/de/planmarshall/core/spi/package-info.java`
- OBSERVED: `state-catalogue/01:274` reads "an empty list at the root frame" before and after #718 — `git show 5a526202^1:… | sed -n 274p`
- OBSERVED: `"execute.review"` occurs 3 times in `AuditEventTest`, 3 in `StalledScopeDetectorRecordsTest`, once (commented) in `StalledScopeDetectorTest` — `grep -c` at `5a526202`
- OBSERVED: the detector passes no transaction id to `AuditEvent.planStalled` — `pm-runtime/src/main/java/de/planmarshall/runtime/start/StalledScopeDetector.java:425`; `stall-clocks-and-overdue-waits.adoc:15` says "the `plan_stalled` record still carries its own `transaction_id`"
- OBSERVED: the cited engine lines — `WorkflowEngine.java:1076` (class `Run`), `:2042`, `:2046`, `:879`
- HYPOTHESIS (the leaf's reading, not re-run): the audit reader accepts a `plan_stalled` record without `details.transaction_id` — confirm/refute at the head (verify-at-outline), the sentence `store-schemas/12:297` says every record a scope transaction owes carries one
- Verify-first clause: if a merge since `5a526202` settled a statement, the deliverable shrinks to what is left; say so in the landing message.

## Expected Surface

- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/spi/AwaitingBoundsCheck.java`, `pm-core/src/main/java/de/planmarshall/core/spi/package-info.java`, `pm-core/src/test/java/de/planmarshall/core/spi/AwaitingBoundsCheckTest.java`, `pm-core/src/test/java/de/planmarshall/core/service/AuditEventTest.java`, `pm-core/src/main/java/de/planmarshall/core/service/AuditEvent.java`, `pm-core/doc/developer/core-service.adoc`, `pm-runtime/src/test/java/de/planmarshall/runtime/start/StalledScopeDetectorRecordsTest.java`, `doc/specification/state-catalogue/01-conventions-generic-conditions.adoc`, `doc/specification/store-schemas/12-machine-stores.adoc`, `doc/plans/stall-clocks-and-overdue-waits.adoc`.
- HYPOTHESIS (edited only where the cell is found): `pm-runtime/doc/adr/runtime-start/018-the-hold-record-carries-position-awaited-and-correlation-ids.adoc`, `pm-core/doc/developer/core-spi.adoc`.

## Dependencies and Sequencing

- Depends on: none (PLAN-V2-230 is merged, #718).
- Overlaps with: the gate decides against the in-flight plans at emit; `store-schemas/12-machine-stores.adoc` is in the surfaces of PLAN-V2-243 and PLAN-V2-256, `AuditEventTest.java` in PLAN-V2-238's.
- Adjacent to: PLAN-V2-221 (the detector that will issue the `transaction_id`).

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-m2-m4-v2/plans/PLAN-V2-257-closeout-of-230-awaiting-bounds-and-stall-texts-residue.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source, tests and documents. It creates and edits NO file under `.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports its outcome through its PR and its inbox message. See `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
