# Landing Analysis: PLAN-CL-108 — leftovers of the chat subjects landing

epic: pm-mcp-core-closure
workstream: WS-12
pr: #1303 (merged as edfb3e734, 2026-12-27)

> Landing record for PLAN-CL-108, a `land-spec` run (message `-001` of `rb-cl-108-leftovers-of-the-chat-subjects-landing`). The message is a lead; what the orchestrator re-read is said below. Read at `0a4367daf`.

## Corroborated against ground truth

- #1303: 85 files, +2473/−245, every check green, no open review thread, the runs of the merge commit on `main` green. `total_tokens` is unknown (not a defect). Coverage, the open Sonar findings and the failing runs are as the run states them.

## Deliverable Fidelity vs Spec

The run claims 8 of 8. All eight are met in this repository; D4 and D7 with a gap each.

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 no chat without resource tools | met in code; M1 beside it | `ChatRouting.java:99-104` |
| D2 tests of the transcript's place | met; the red runs are the run's word | tests of the transcript store |
| D3 the chat record that moved | met for the record; its transcript is not reachable (minor 6) | `ChatRecordStore.movedWithEntry`; ADR `core-store/177` |
| D4 a refused start holds its row | partly: a start refused for good is not held (M2) | `RefusedStartHolds`; `EpicReconciliation` |
| D5 the lost envelope task | met | `EnvelopeReturn` |
| D6 the registers | met | the watches; ADR `runtime-security/001` |
| D7 unenforced egress accepted | the predicates are met; one caller is in no register (M3) | `UnenforcedEgressAcceptance`; `SelfCheckResult` |
| D8 four statuses leave | met | ADR `core-store/176`; the pin |

## Bookkeeping

- [x] row shipped, `pr`, `landing` and plan id stamped; message archived; pair archived
- [x] majors placed, minors dispositioned (Follow-Ups, `closing-register.md`)
- [x] `epic.md`, charters, resume anchor and view

## Follow-Ups

- M1 and M3: **PLAN-CL-118 D4**. M2 and minors 1 to 4: **PLAN-CL-117 D4**. Minors 5, 6 and 8: **PLAN-CL-118 D4**.
- Minors 7 and 9: `closing-register.md`.

## Three-Layer Analysis

- **Dispatch:** two read-only sub-agents: D1 to D3 and D8; D4 to D7. The orchestrator re-read the code or the text of all three majors and of minors 1, 5 and 8; the rest is the sub-agents' reading.
- **Verdict:** layer 1: the rule of D1 meets profiles nobody measured (M1), and the exception of D4 thinks of a release alone (M2). Layer 2: the register leaves out one caller (M3). Layer 3: no blocker. Nothing acts today, because the assembly calls none of it.
- **Not read:** `pm-exec`, the review threads. No build and no test was run; the assembly was searched for callers and not read.

## Majors

- **M1. The chat is switched off on three of the four shipped harnesses.** `claude.json`, `codex.json` and `antigravity.json` of `pm-mcp-clients` declare `resource_tools: []`; only `opencode.json` names two. As soon as the assembly answers `declaresResourceTools` from the profile, every chat with a role on one of the three is refused `role_unqualified`. The documentation counts the resource tools of headless workers as not exercised (`evaluation.adoc:1349`), so the empty list may mean "not measured". The code follows the State Catalogue; no document names the effect.
- **M2. A row of a project that admits no start is refused on every pass and nothing is written** (`RefusedStartHolds`, `LifecycleGate.decide`). `lifecycle_closed` is left out because a release can still be refused. The gate gives the same answer to every project without `pilot` while it is closed, and a project enrolled again without the flag keeps its live epics. The existing hold of a row is lifted by the same answer. This is the hazard of the deleted `PM-WATCH-STORE-55`.
- **M3. The wiring as registered admits a worker without enforced egress and without the operator's acceptance.** `ProfileWorkerEligibility.evaluate` answers eligible for every shipped profile before it looks at egress. The refusal for a worker is `SelfCheckResult.refusal(needs, supplier)`, and `owed-outside.adoc:2189` names only the gate and the build jobs.

## Minors

1. State Catalogue 09 (lines 32, 72, 112) says that every refusal holds the row; line 32 lacks `lifecycle_closed`.
2. `EpicRowSourceRead.Refused.holdReason` returns reasons no hold is written for (`prerequisite_not_shipped`, `lock_held`, `plan_exists`).
3. `lift` and `retry` do not ask whether the row is live, so a retired row can be written.
4. With automatic off, a row whose hold was lifted is not reported `epic.launchable` again; `row_unknown` can never be held.
5. The detail that names the harness reaches no offer (`ChatOpenPrimitive`, `StartChat`, `ChatOffer`).
6. `movedWithEntry` gives the record and no way to the transcript of a start chat, and answers an empty list for an archived plan.
7. A chat opened during the creation moves open and is hidden; before, it was refused. The caller is obliged to prevent it (`owed-outside.adoc:1744`).
8. Statements: "twelve statuses, each set by an act" (`transferred` is not), ADR 177 on the cause of an open record, `workflow-model.adoc` on `role_unqualified`, `ConfigFileKindPinTest`, two built tasks in `doc/plans/chat.adoc`.
9. `SelfCheckResult.egress(OPEN)` answers `unenforced` on an unenforced machine; Job Runtime 02 records `open`.

## Claims of the message found wrong

- "Owed outside, all with rows" does not hold for the worker's own refusal (M3).
- The effect of D1 on the shipped harnesses is not named (M1).
