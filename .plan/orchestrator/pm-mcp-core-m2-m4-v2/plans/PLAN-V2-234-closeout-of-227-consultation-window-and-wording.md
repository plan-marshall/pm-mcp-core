# PLAN-V2-234: The closeout of PLAN-V2-227: the window of an asker submitted with an undelivered consultation, and the four sentences and one test the landing left unsaid

epic: pm-mcp-core-m2-m4-v2
workstream: WS-06
origin: the three-layer analysis of the landing of PLAN-V2-227 (`landings/PLAN-V2-227.md`, #683 `26217f31`, the orchestrator's analysis of 2026-11-30): the finding 1(c) the lane reported without deciding, and the layer-1 and layer-2 leftovers, staged by the orchestrator as one small plan. PLAN-V2-227 was delivered as specified; nothing here reopens it.
lane: runbook

> Staged plan spec — one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off.
> Lives at `plans/PLAN-V2-234-closeout-of-227-consultation-window-and-wording.md` and is queued as one row file, `queue/PLAN-V2-234.json`,
> in the epic ledger (lane `runbook`). The orchestrator EMITS the command below; it never launches the plan inline.
> This spec is SELF-SUFFICIENT together with the standing rules its First Instruction names.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-m2-m4-v2/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with their revision (`r7`; R21 binds the orchestrator's analysis and not this plan), and repeat the revision and the rule ids in your landing message.

Rules that apply to this plan: R05, R06, R07, R08, R10, R19, R20. (R02, R11, R12, R13, R14 and R18 do not apply unless the answer to the one question is "close it in code": then R10 binds the guard test-first and no log record, ADR or stored format is added; R19 names `doc/plans/README.adoc` as shared bookkeeping.)

Plan parameters: R06 — developer documentation `pm-workflow/doc/developer/workflow-task.adoc` and `workflow-scenario.adoc`; ADR none; layout WS-06. **Read the skills first (R20):** `ref-asciidoc` of `pm-documents`, and, for deliverable 2(c) and for the code branch of deliverable 1, `junit-core` and `javadoc` of `pm-dev-java` and `cui-testing` of `pm-dev-java-cui`. After the last edit, scan every changed file for leftover tool-call markup (`</content>`, `</invoke>`, `<parameter`, `antml:`).

## Objective

PLAN-V2-227 delivered both deliverables. Its one finding, which it recorded and did not decide, is true by reading: a task that was requeued with an open, undelivered consultation can be offered, acknowledged and submitted before the answer arrives, so the sentence "exactly the consultations delivered" (PM-WATCH-DISP-78, the task protocol's developer documentation, and the Model Work specification) does not cover that window. This plan settles the window, and says in four places what the landing's own wording left stronger or weaker than the code.

**Ask at refine (R07), ONE question, because the answer changes the file set:** is the window closed in code or only stated? (A) *Close it:* `TaskProtocol` refuses to offer a requeued task whose `consultations[]` holds an entry with `deliveredAt == null` until the entry is delivered or closed (test first, R10), and the three sentences say so. (B) *State it:* no production change; the three sentences say a submit records every consultation of the task, delivered or not, and that a requeued asker can reach `executing` before its answer is delivered. **Recommendation: (B), confidence 55.** The Model Work specification states no rule for a requeued asker with an open consultation (`model-work/05-consultation.adoc:53-54` speaks of the consultations it delivered), and a guard that the specification does not carry is a design the operator has not taken; the one question is whether the operator wants it taken now. Below the run threshold: it is put to the operator at the refine and nowhere else.

## Deliverables

All references are read at `26217f31` (`origin/main`) and re-read at the head of `main` before editing; drop what a merge since then settled and name the commit.

1. **The window of the undelivered consultation (`doc/implementation-watch/model-work.adoc`, `doc/specification/model-work/05-consultation.adoc`, `pm-workflow/doc/developer/workflow-task.adoc`; with the answer (A) also `pm-workflow/src/main/java/de/planmarshall/workflow/task/TaskProtocol.java` and its test).** (a) Under (B): PM-WATCH-DISP-78 and the two documents say what a submit records (every `consultations[]` entry of the task, delivered or not) and name the window in one sentence each, with the lines of the protocol that make it reachable. The Model Work sentence at `05-consultation.adoc:53-54` is edited by one clause only. (b) Under (A): `select` (`TaskProtocol.java:280-287`) does not offer a requeued task with an open undelivered consultation; a parameterized test over the reasons that requeue (`RESTART`, `DRAIN`, `START_FAILURE`, `WORKER_LOST`, `WAITED_AGAIN`, `BUDGET`) fails first on the old code and passes after, a log id each; the three sentences say the guard. (c) The duplicate statement of the submit-path test in the entry's "Remaining:" and after "has an owner:" (`model-work.adoc:138-147`) is stated once.
   - Skills: pm-documents:ref-asciidoc, pm-dev-java:junit-core
   - Persona: documenter
2. **The sentences and the test the landing left unsaid (documents, one test).** (a) `ConsultationRefusal` Javadoc (`ConsultationRefusal.java:13-15`) says "Why following a consultation link was refused", and `ConsultationService.answer` uses the same enum (`INVALID_LINK_ARGS`, `ConsultationService.java:238`): the Javadoc names both uses in one sentence. (b) `workflow-task.adoc:40-43` says the closed-schema check lives in the assembly's submit wire; nothing in this repository shows it. It says instead what this repository shows: the engine checks the free parameters of an operator act (`WorkflowEngine.java:852-858`), and a closed-schema check of a worker submit is not built here (the watch anchor). (c) `workflow-scenario.adoc:405-408` (the Test/Guards row) says "every JSON-reading directive" and "retired", and a test pins that a misspelled `consultation_id` is ACCEPTED silently (a matched control of the sentence at `workflow-scenario.adoc:100-102`), one case per directive, failing first on a grammar that refuses it. (d) Say in the landing message which of the four items were adopted, split off to a NAMED plan, or dropped with the reason.
   - Skills: pm-documents:ref-asciidoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:javadoc
   - Persona: module-tester

**Done when:**
- Deliverables 1 and 2.
- The answer to the one question is recorded in the landing message and the pull request; the three sentences agree with the code at the head (`git grep -n "exactly the consultations" -- doc pm-workflow` is read line by line in the landing message and each hit says the window or the guard).
- Under (A): the parameterized test fails at the head of `main` for each reason, a log id each, and passes after; `TaskProtocolSubmitTest` passes unchanged.
- The matched control of 2(c) passes at the head and is failed by a scratch grammar that refuses `consultation_id`, a log id.
- No specification file other than `05-consultation.adoc:53-54` changes, by one clause; no schema file, no POM, no log record.
- `git grep -n "no staged plan of this ledger owns it" -- doc` finds no line; no link or anchor the diff adds is dead; no leftover tool-call markup in any changed file.
- Build: `verify -Ppre-commit` (rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit), `test -pl pm-workflow -am`; per-module runs with log ids if a full run exceeds the host's bound.
- Sonar: the open-finding read at the head is `0` or each key is selected for dismissal by the operator (`unknown` for a failed read, never `0`).

## Standing Constraints

- **Read every cited line at the head first** and drop what a merge settled.
- **Work to the Done-when.** The one question is asked at refine and nowhere else.
- **Not reopened:** the owner of PM-WATCH-DISP-78 (a condition of the assembly's submit wire, PLAN-V2-227), the retired `consultation_ids`, the order of the retired-member check before the value-shape check (pinned by `shouldRefuseRetiredMemberBeforeValueShape`).
- **Not this plan's:** the assembly's `QuestionStub` that still requires `consultation_ids` (owed in `plan-marshall-mcp`, no epic there); the stale statement of `workflow-scenario.adoc:102` about `class_mismatch` (pre-existing, self-review F4).
- **Documents and one test, unless (A).** No dependency or plugin is added. No more than 100 files per pull request.

## Claim Labels

All lines read at `origin/main` `26217f31`, except where marked.

- OBSERVED: `select` offers a task with status `QUEUED` or resumable and filters only role, pause and writer — `TaskProtocol.java:280-287`; `submit` requires `EXECUTING` and a non-consultation kind and reads no consultation — `:386-402`; `endAttempt` requeues and leaves `consultations[]` untouched — `:970-976`
- OBSERVED: `ConsultationService` opens an entry with `deliveredAt` and `deliveredTo` null and sets the asker `CONSULTING` — `ConsultationService.java:200-212`; the record's only invariant is that the two are null together or set together — `pm-core/src/main/java/de/planmarshall/core/queue/QueueTaskRecord.java:806-808`
- OBSERVED: the retired check runs before the value-shape check — `pm-workflow/src/test/java/de/planmarshall/workflow/scenario/ScenarioScript.java:543-549`; the engine checks the free parameters of an operator act — `WorkflowEngine.java:852-858`
- OBSERVED: the sentence "it records with the result the consultations it delivered" — `doc/specification/model-work/05-consultation.adoc:53-54` (the leaf read it; re-read at the outline); PM-WATCH-DISP-78 — `doc/implementation-watch/model-work.adoc:125-147`
- HYPOTHESIS: `WAITED_AGAIN` reaches the window only through `report` (the `answerHeld` branch of the `CONSULTING` task never calls `endAttempt`) — confirm/refute at `TaskProtocol.java:250` and `:443-465` (verify-at-outline)
- HYPOTHESIS: no other document restates "exactly the consultations delivered" — confirm/refute by `git grep` over `doc` and `pm-workflow` (verify-at-outline)
- Verify-first clause: if a merge since `26217f31` settled a statement, the deliverable shrinks to what is left; say so in the landing message.

## Expected Surface

- OBSERVED: `doc/implementation-watch/model-work.adoc` (one entry)
- OBSERVED: `doc/specification/model-work/05-consultation.adoc` (one clause)
- OBSERVED: `pm-workflow/doc/developer/workflow-task.adoc`
- OBSERVED: `pm-workflow/doc/developer/workflow-scenario.adoc`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/consult/ConsultationRefusal.java` (Javadoc)
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/scenario/ScenarioScriptTest.java`
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/task/TaskProtocol.java` and its test (only under the answer (A))

Not surface (R19): `doc/plans/README.adoc`

## Dependencies and Sequencing

- Depends on: none (PLAN-V2-227 is merged, #683).
- Overlaps with (class level, one file): PLAN-V2-233 (staged; condenses `doc/implementation-watch/model-work.adoc`, the watch file of PM-WATCH-DISP-78: whichever merges second re-reads the entry), PLAN-V2-221, -222, -225 (the same watch file).
- Blocks: the code plan that gives `TaskCall` its arguments (in the assembly), which reads the window sentence.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-m2-m4-v2/plans/PLAN-V2-234-closeout-of-227-consultation-window-and-wording.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository documents and tests. It creates and edits NO file under `.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports its outcome through its PR and its inbox message. See `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
