# Landing Analysis: PLAN-CL-79 — The chat's worker, its context and the act a reply names

epic: pm-mcp-core-closure
workstream: WS-12
pr: #1214 (deliverables 5 to 7, merged as 7bc7ed3ac) and #1215 (deliverables 1 to 4, merged as 6cb93821a), 2026-12-24

> Landing record for PLAN-CL-79, a `land-spec` run in two pull requests (sender `rb-cl-79-chat-context`, message `-001`). The run's message is a lead; what the orchestrator re-read is said below.

## Corroborated against ground truth

- Both pull requests are merged; their review gates are `all_handled`, no open thread. `total_tokens` unknown (not a defect). Gate builds, Sonar and failing runs are as the run states them, not re-read.

## Deliverable Fidelity vs Spec

The run claims 7 of 7.

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 the chat's worker | **partial** | binding, own slots and offer rules are there; token budget, idle end and a lost turn are not as specified (M1, M2, M4), and a new lock order can block (M3) |
| D2 the narrowed writer role | **partial** | class and PM-MCP tools are narrowed, the harness's writing tools are not (M5) |
| D3 the pushed core | met | core, budgets and summary; some table members are not rendered and are named in the guide |
| D4 the act a reply names | met | an act that was not offered is refused, nothing performs one |
| D5 the chat origin on seven records | met | codecs and schemas agree; the callers are owed with a row |
| D6 the review commit | met | a digest per item and the row before the register, which departs from the spec's "draft version" and is said in ADR `workflow-epic/016` |
| D7 the relay token | met | file delivery hands no relay to the inline document |

## Three-Layer Analysis

- **Dispatch:** two read-only leaves (`execution-context-level-3`), one per pull request; the orchestrator re-read the lines behind all six majors. None is reproduced by a run.
- **Verdict:** 0 blockers, 6 majors, all in D1 and D2.
- **M1 (layer 2):** `ChatWorkerBinding.cause` reads only `recycling.token_budget`. Model Work 03 recycles the chat of a role without `recycling` at `context_budget_tokens`. The default roles are `fresh`, so their chats grow without a bound.
- **M2 (layer 2):** `WorkerRecycling.waitAgain` has no exemption for a chat, so the role's idle wake-ups end its generation. Model Work 03 says they do not. ADR `runtime-worker/041` records the behaviour against the specification.
- **M3 (layer 3):** an offer takes the supervisor's monitor inside the queue transaction (`TaskProtocol.chatBound` to `ChatWorkerBinding.isChatGeneration` to `WorkerSupervisor.generation`). `startOne` holds the same monitor when the guard calls `closeUnavailable` at a role's third failed start, which needs the queue lock. Both threads then wait for ever. `closeUnavailable` has no implementation in this repository, so its half rests on the contract; it blocks once the assembly wires both.
- **M4 (layer 2):** a turn that was served but not yet taken does not protect its generation from the yield, and after a loss `generationOf` is empty, so `chatBound` offers the turn to nobody. The specification offers it again to a new generation. The owed row names only the retry of a declined turn.
- **M5 (layers 1 and 3, security):** `RoleValidation.readOnlyTools` drops only tools that begin with `pm_`. A chat routed to a writer role keeps `Write`, `Edit` and `Bash`; without confinement an `enforced` tool set allows exactly those. The run named the open point itself. Model Work 04 gives the class reading and search tools and names no list. With confinement the project stays protected.
- **M6 (layer 1):** State Catalogue § Routing says "three closed reasons"; the code has a fourth, `tool_set_advisory`.

## Minors kept here (no deliverable)

- A plan slug of 60 to 64 characters makes the decomposition throw, because the ordinal holds 64. It is wrong today, so it goes to PLAN-CL-76 D2 (d).
- ADR `workflow-epic/016:65` contradicts its own decision, ADR `workflow-epic/012` is not marked superseded, and ADR `core-store/148:57` still says the re-planning record has no chat members.
- A decision line with the old boolean `after_chat` blocks the later appends of its scope. The operator decided the strict codec (H29); pre-1.0, ADR 157 does not name the consequence.
- A row staged by a review commit whose register write failed can be started; the operator chose the row first.
- `owed-outside.adoc:1670` does not say that the review's caller passes the version the operator was shown.
- Nothing deletes the launch file that holds the relay token, and it is written before its permissions are set. Both are older than this plan.
- `ChatCore` does not mark the subject's text as data, indents after `\n` only, and does not hold its budget for text that is no list.
- A harness without `resource_tools` is not refused at the routing.

## Metrics and Anomalies

- Harness `claude`, model `claude-fable-5-2`, plugin 0.1.2311.

## Reconciliation Actions

- [x] row shipped, `pr`, `landing` and plan id stamped; message archived; pair archived
- [x] `epic.md`, resume anchor and view

## Follow-Ups

- M1, M2 and M4: **PLAN-CL-80 deliverable 8**. M3: **PLAN-CL-102 deliverable 7**. M5 and M6: **PLAN-CL-76 deliverable 8**.
- The chat's worker must not be wired in plan-marshall-mcp before these three have landed.
