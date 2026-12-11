# WS-06: Decisions, roles and qualification

epic: pm-mcp-core-closure

> Charter document for one workstream — a coherent slice of the epic with its own goal
> and surface. Lives at `workstreams/WS-06-decisions-roles-qualification.md` and is tracked in the
> `workstreams[]` field of the epic header, `status.json`. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier contract.

## Charter

This workstream owns what happens to a decision after it is asked and what makes a role trusted to take one: the decision log and its one set of decider kinds, the decision unit's own-words, read-back, confirmation, none-fits, later and waiver logic, the decisions of a project's setup and a start's entry, the qualification digest that binds the harness profile, the decision calibration record, and the decision quorum with its adjudication, calibration and live corrections. It closes when these exist as tested engine code at the head of `main`, and the unit text, the role artifacts and skills, the shipped calibration, the routes and the clients' display are owed to `plan-marshall-mcp` and `pm-mcp-clients` in the landing messages. It closes the packages `decision-engine` (with `PLAN-V2-23`), `decision-log-renames` (with `PLAN-CL-01`) and `decision-quorum-and-calibration`.

## Scope

- In scope: `pm-core` `core.store` (the decision record, its codec, the log, the facts snapshot, the decider kinds shared with the intent record) and `core.role` (the qualification digest, `GradedConfiguration`, the decision calibration record, digest, store, reader, run and validity); `pm-workflow` `workflow.decision`, `workflow.question` and `workflow.verify` (the states of the unit `decision`, the scopes, the quorum declarations, adjudication, rule and live corrections); `pm-runtime` `runtime.question` for the setup and entry scopes' answer transaction; their developer guides, ADRs, watch items and Traceability rows.
- Out of scope: the decision record on the question side, the revisions, the answer transaction and `decision.blocks` (built by `PLAN-V2-23`, old epic, landed #850; `PLAN-CL-33` removes Task 1 from `decision-engine.adoc`); the chat states (WS-12); the corpus export that tags calibration items (owed to plan-marshall-mcp; `PLAN-CL-38` builds against a port); the remediation units (WS-07, `PLAN-CL-41`); the unit text (`decision.pmwf`, `adjudicate-decisions.pmwf`), the role artifacts and skills (`interpret`, `quorum-a`, `quorum-b`), the shipped calibration and the clients (`plan-marshall-mcp`, `pm-mcp-clients`); `core/profile/` (`PLAN-V2-52`, landed #851; read only here).

## Plans

| Plan | Status | Notes |
|------|--------|-------|
| PLAN-CL-32-decision-log-writer | staged | The decision record and codec, the log appended in the deciding transaction (plan, entry, setup and epic scopes; copied ids kept, the counter continues after the highest), the facts snapshot, the one set of decider kinds; `after_chat` written as the shipped boolean (G7); no dependency |
| PLAN-CL-33-decision-unit-read-back-and-waiver | staged | Own-words interpretation, read-back, confirmation, none fits, later, the waiver request, the open work left by PLAN-V2-23 (D5, without the support per option); depends on PLAN-CL-32 |
| PLAN-CL-34-decision-setup-and-entry-scopes | staged | The decision-log line of an operator's answer, the setup scope and the entry scope; depends on PLAN-CL-33 |
| PLAN-CL-35-qualification-digest-binds-harness-profile | staged | `profile_digest` in the qualification digest and the record (an old record without it reads as stale); guard of PM-WATCH-DISP-88; no dependency |
| PLAN-CL-36-decision-calibration-record | staged | The calibration record with its own codec, the declaration digest (RFC 8785 through `CanonicalJson.digest`), the store, schema parity; no dependency |
| PLAN-CL-37-quorum-adjudication | staged | Declarations, the adjudication unit, blind votes, the decision rule, the record and delivery with the support per option and the report kind `decision.closed_elsewhere`; depends on PLAN-CL-32 and PLAN-CL-33 |
| PLAN-CL-38-quorum-roles-calibration-and-corrections | staged | The shipped-set read, the calibration run, its validity at every check, live corrections; depends on PLAN-CL-37, PLAN-CL-36 and PLAN-CL-15 |

## Sequencing and Surface Notes

- Chain: `PLAN-CL-32`, `PLAN-CL-35` and `PLAN-CL-36` start without a dependency; `PLAN-CL-33` after `PLAN-CL-32`, `PLAN-CL-34` after `PLAN-CL-33`; `PLAN-CL-37` after `PLAN-CL-32` and `PLAN-CL-33`; `PLAN-CL-38` last, after `PLAN-CL-37`, `PLAN-CL-36` and `PLAN-CL-15` (WS-04, the archived plans' location).
- Predecessors: `PLAN-CL-32`, `-33`, `-34` and `-37` build on `PLAN-V2-23` (the question record's answer transaction, `DecisionAnswerEndpoint`, `OpenDecisions`, `QuestionScope`, `decision.blocks`), which has landed (#850); each plan re-reads it at the head of `main`. `PLAN-CL-35` reads `core/profile/`, which `PLAN-V2-52` touched and which has landed (#851). No plan of this workstream waits outside the epic.
- Consumers in other workstreams: `PLAN-CL-40`, `-41`, `-43` (WS-07), `-48`, `-49` (WS-08) and `-55` (WS-09) depend on `PLAN-CL-32`; `PLAN-CL-49` and `PLAN-CL-76` on `PLAN-CL-33`. `PLAN-CL-79` D5 changes `after_chat` to `chat_id`+`turn_id` after `PLAN-CL-32` (G7).
- Shared surface: `pm-core/doc/developer/core-store.adoc` and `doc/Traceability.adoc` with the landed `PLAN-V2-23`; `pm-workflow/.../workflow/decision/` and `workflow-decision.adoc` with `PLAN-CL-33`, `-34`, `-37`, `-38`; the package `core.role.qualification`, `QualificationFixtures` and `CoreGenerators` with `PLAN-CL-35`, `-36`, `-38` (the qualification digest changes in value under `PLAN-CL-35`, and `PLAN-CL-36` digests over it, so the later plan merges `main` first); `doc/plans/decision-quorum-and-calibration.adoc` with `PLAN-CL-36`, `-37`, `-38`, each deleting only its own tasks; `doc/plans/decision-engine.adoc` with `PLAN-CL-33`, `-34`; `doc/implementation-watch/model-work.adoc` with all of them.
- Overlap with another workstream: `PLAN-CL-32` takes the `DeciderKind` type and the amendment sources `operator`, `role`, `quorum`, `fact`; `PLAN-CL-01` (WS-01) takes the refusal test of an old stored amendment source (`user`, `model`, `refutation`) and the row flip of `decision-log-renames`. `IntentRecord` and `IntentCodec` are shared with `PLAN-CL-05` and `PLAN-CL-10`.
- Assignments this draft makes: the decision-log line of an operator's answer (decision point `question.answer`) had no owner and is `PLAN-CL-34`'s; the refusals `quorum_not_diverse`, `role_unqualified` and `quorum_invalid` are built with the declarations in `PLAN-CL-37` (the model identity and the compiled bounds partly exist at `d9f4aa11`: verify first).
- Settled questions (none open): the declaration digest's input is RFC 8785 JSON through `CanonicalJson.digest`, and the calibration record gets its own codec with the sentence corrected (operator, 2026-12-10, `PLAN-CL-36`); `PLAN-CL-32`'s writer covers the epic scope too (delegated, 2026-12-10); copied decision-log ids are kept and the scope counter continues after the highest (G12, `PLAN-CL-32`); an old qualification record without `profile_digest` reads as stale (delegated, 2026-12-10, `PLAN-CL-35`, ADR `core-role/002`); the support per option is `PLAN-CL-37`'s, not `PLAN-CL-33`'s (single owner).
