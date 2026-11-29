# Landing Analysis: PLAN-V2-202 — the consultation ids of a submit are removed

epic: pm-mcp-core-m2-m4-v2
workstream: WS-06
pr: #663 (merge `1f1ae2dc715a3355ca4bee5a2e81e356e78fdef6`), merged through the merge queue; 17 files; runbook lane (opencode, deepseek-v4.1-flash/high), branch `chore/v2-202-submit-validates-the-consultation-ids`

> Landing record of the fiftieth run (2026-11-29), from the inbox message `rb-v2-202-submit-validates-the-consultation-ids-001`. The three layers were read by one read-only level-3 leaf from git at `1f1ae2dc` (no build, no test run); the orchestrator re-read the load-bearing points (findings 1, 3, 5, 7, 8, 9) at the head.

## Deliverable fidelity vs the spec

| Deliverable / Done-when | Verdict | Evidence at 1f1ae2dc |
|---|---|---|
| D1 three record tests | met | `TaskProtocolSubmitTest.java:302` (one delivered consultation, id and role kept), `:329` (none, empty list), `:351` (a consultation written between the acknowledge and the submit). None touches `ConsultationService`; the test commit `a9dae184` precedes the removal `f02ccaef`. `queue-task.schema.json` untouched: `QueueTaskRecord.consultations` is the record (the ask-at-refine needed no answer). |
| D2 the mechanism removed | met | `validateSubmit`, `SubmitValidation.java`, the class sentence, `consult/package-info.java:14`, the runner's validator call and the `consultationIds` helper are gone; `git grep` finds `validateSubmit` only in the two history ADRs (`workflow-consult/005:20,43`, `workflow-scenario/009:50`). `ConsultationRefusal.INVALID_LINK_ARGS` stays (`ConsultationService.java:159`, `:238`). |
| D2 a script naming `consultation_ids` is refused naming the member | met | `ScenarioScript.java:92-93` (`RETIRED_MEMBERS`), `:547-549` (the refusal in `Line.jsonMembers`, `:532-558`); pinned for `worker_do submit` only at `ScenarioScriptTest.java:273`. |
| D2 scenario 14 | met | `ScenarioReplayRunnerTest.java:1051-1068` submits with `{}`, `:1079-1098` asserts id, role, status, delivery and outcome of the closed asker; the replay-twice test is kept. |
| D3 documents | met, one stale line missed | `workflow-consult.adoc`, `workflow-scenario.adoc`, `workflow-task.adoc:63-70`, the PM-WORK-4 block of `doc/Traceability.adoc`, `doc/specification/workflow-dsl/02-units-jobs-decisions.adoc:92` corrected; ADRs 005 and 009 kept as history. Missed: `ConsultationRefusal.java:13` (finding 1). |
| PM-WATCH-DISP-78 | partly | narrowed to the argument half, which has no owner (finding 3). |
| "fails at 90505ad2" | met, provenance mislabelled | the lane calls `2e0677bd` the "branch head"; it is the ledger land commit #660 on main and the parent of the branch's first commit. The diff of the touched code and test paths between `90505ad2` and `2e0677bd` is empty (leaf), so the run is plausible; git shows no red commit (the refusal test first appears in `f02ccaef` with the removal). |
| mutation, build, Sonar | not readable from git | the lane's log ids; the mutation of 2 of 14 red fits tests 1 and 3 (test 2 is the matched control and cannot fail by a drop). |
| companion in plan-marshall-mcp | owed, named | finding 4. |

## Findings (ranked)

1. **Stale Javadoc (should-fix, re-read):** `pm-workflow/src/main/java/de/planmarshall/workflow/consult/ConsultationRefusal.java:13` still says "or validating a submit that refers to a consultation"; no submit validation exists. Missed by three self-review rounds.
2. **The retired-member refusal is pinned for one directive (info, re-read):** it sits in the single chokepoint `Line.jsonMembers` and holds for `complete_job`, `answer_question`, `operator_do` and `worker_do`, but only `worker_do submit` has a test and the test asserts the type plus `contains("consultation_ids")` and `startsWith("line 4: ")`, not the reason (the spec said "by reason, not by type"). The message says "is unknown" while every other scalar member is accepted and ignored (`workflow-scenario.adoc:101`): a typo such as `consultation_id` passes silently, and "retired" is the true word.
3. **PM-WATCH-DISP-78 has no owner (should-fix, re-read):** `doc/implementation-watch/model-work.adoc:125-145` says the argument half is "adopted as this item's remaining guard" and "no staged plan of this ledger owns it"; `TaskCall` is `record TaskCall(String queueTaskId, String generationId)` and `TaskProtocol.submit` reads no argument, so nothing can be tested yet; the spec still requires the refusal (`model-work/02-task-protocol.adoc:72`). Narrowed, not closed, and an open guard without an owner.
4. **Companion owed outside (should-fix, re-read in the working tree of plan-marshall-mcp):** `pm-e2e/src/test/java/de/planmarshall/e2e/question/stub/QuestionStub.java:1881` (`consultation_ids:list<text[1..64]>` in the submit grammar), `:2165-2167` (reads the member and refuses a submit that does not "list exactly the delivered consultations"), `QuestionStubTest.java:576-590, 1263`, `QuestionDriver.java:2415`. The stub contradicts the engine until it is changed. Nothing in THIS repository names `consultation_ids` for the assembly (the hits are the two history ADRs and the unrelated refusal `consultation_ids_exhausted`).
5. **The tests catch less than they name (info):** `TaskProtocol` never records consultations; `close` and `settle` (`TaskProtocol.java:982-993`) keep what the `with*` calls carry. Tests 1 and 3 go red under the reported mutation; test 3 differs from test 1 only in when the consultation is written (`queue.updateAll`, `:359`), and the consultation is built by hand (`delivered(...)`, `:286`), not through `ConsultationService.answer`; the chain service answer, protocol submit, record is held only by `ScenarioReplayRunnerTest.java:1079`.
6. **LEAD, an undelivered consultation on the record (info):** the removed validator selected the delivered set (`deliveredAt != null`); `close` and `settle` keep the whole `consultations[]` unfiltered, and the record allows an undelivered entry (`QueueTaskRecord.java:806`: `deliveredAt` and `deliveredTo` are both null or both set). The asker is `consulting` while one is open, so probably it cannot submit, but no test says so; the watch text says "exactly the consultations delivered".
7. **Gate rewrites (info):** `JobConfinementComposerTest` (2 sites) and `WorkerJobTest` (1 site), `throws IOException` to `throws Exception`, are pure gate rewrites outside the surface that came with main's #653; on the branch they were their own commit (`3ebc0342`, the epic rule kept), the squash carries them with the plan's change. No work.
8. **Scope (info):** beyond the spec: the `02-units-jobs-decisions.adoc:92` correction (declared, R05), a `reviewer` role assertion at `ScenarioReplayRunnerTest.java:1090`, the Traceability documentation link, the `RETIRED_MEMBERS` map. Nothing of substance dropped.
9. **Nits:** `TaskProtocolSubmitTest.java:284-286` declares a constant and helper after the pre-existing tests; `ScenarioScript.java:39-40` puts `<p>` directly before `<pre>` (a test-tree class; the build was green).

## Unverified leads

Build logs, the Sonar read, the mutation run and the failing run (log ids) are not in git: the green and mutation statements come from the landing only. Whether a consultation with `deliveredAt == null` can be on a task's record at its submit (finding 6). The head of the plan-marshall-mcp checkout. `model-work/02-task-protocol.adoc:72` "A submit that misses a required reference leaves the task executing" cites `skills-loaded-at-submit`: it means a skill reference; true as it stands.

## Reconciliation Actions

Row PLAN-V2-202 shipped, pr #663, landing `landings/PLAN-V2-202.md`. Findings 1, 2, 3 and 6 and the optional test of finding 5 are carried by the staged plan PLAN-V2-227 (WS-06, the closeout of 202). Finding 4 is owed outside (plan-marshall-mcp). Message `rb-v2-202-submit-validates-the-consultation-ids-001` consumed and archived.
