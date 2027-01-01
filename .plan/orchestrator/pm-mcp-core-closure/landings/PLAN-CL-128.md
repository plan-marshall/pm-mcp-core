# Landing Analysis: PLAN-CL-128 — an act names the revision it was made on

epic: pm-mcp-core-closure
workstream: WS-11
pr: #1386 (`4a82cc25e`), merged on 2027-01-01

> Landing record for PLAN-CL-128, a runbook lane on opencode (message `-001` of `rb-cl-128-an-act-names-the-revision-it-was-made-on`). The message is a lead; what the orchestrator re-read is said below. Read at `4d3f4aab5`.

## Corroborated against ground truth

- 66 files, +2158/−301, merged by the queue from head `1501a522a`. Every check run of the merge commit on `main` that ran is green. No review thread is open. The four findings in review bodies count as handled by the run's own ledger.
- `total_tokens` and `plugin_version` are unknown (not a defect). The digests of both schemas agree with the pin and ADR `core-store/185`.

## Deliverable Fidelity vs Spec

The run claims 5 of 5. Nothing in this repository calls the two commits, the re-check for an epic or a client's edit of a draft yet, so no major runs today.

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 the draft of a decomposition has a revision | partly (M2) | `DecompositionDraftStore.java:113-140`; its test |
| D2 what is committed is the stored draft | partly (M1, minor 1) | `DecompositionCommit.java:207-246`; `DecompositionCommitTest` |
| D3 the draft of a review does the same | partly (M2, minor 2) | `ReviewDraftStore`, `ReviewCommit.java:452-471`; their tests |
| D4 a refused start offers a free name | met for a plan, not for an epic (M3) | `StartGate.java:411-600`; `StartGateTest` |
| D5 the documents answer the clients | partly (false statements) | Hypermedia Format 01, State Catalogue 09 and 19, Model Work 08 |

## Bookkeeping

- [x] row shipped, `pr`, `landing` and plan id stamped; message archived; pair archived
- [x] findings placed (Follow-Ups, `closing-register.md`)

## Follow-Ups

- M1, M2, minors 1 and 2, the tests that cannot fail and false statements 1 and 2: **PLAN-CL-129 D4**. M3 and false statements 3 and 4: **D5**. False statement 5 and minor 3: **D6**.
- Other minors: `closing-register.md`.

## Three-Layer Analysis

- **Dispatch:** two read-only sub-agents: D1 to D3, D4 with D5. The orchestrator re-read the lines of M1 to M3, of the store, of both commits and of false statements 2, 4 and 5; the rest is the sub-agents' reading.
- **Verdict:** layer 1: five false statements. Layer 2: "Done when" (2) is not met, (1) is met as worded and misses its purpose. Layer 3: no blocker, three majors, none of them called yet.
- **Not read:** how the assembly repeats a commit and how its adapter treats epics. No build and no test was run.

## Findings

- **M1. A commit of a decomposition that ended can be refused for ever.** When the process dies between the deletion of the draft and the answer, the repeat compares a digest over the whole header, the rows and `spec.md` with the one the commit left (`DecompositionCommit.java:219-222`, `ledgerWitness`). The automatic mode, a started row or a follow-up in `spec.md` in between, and it throws "No saved decomposition draft exists for the commit". The ledger holds everything, the draft is gone, and no later repeat can succeed. Before this plan it did.
- **M2. An act on a committed draft brings the draft back.** While no draft is stored, both stores compare with the last number issued, which is that of the deleted draft (`DecompositionDraftStore.java:119-132`, `ReviewDraftStore.java:112-125`). A client left open over it writes with that number and passes; the epic counts as undecided again. Clause 1 (d) was made against this. `aNewDraftAfterACommitNeverReusesARevision` holds the behaviour as right.
- **M3. The identifier of an epic is not checked.** `RecheckInput.planId` is `null` for an epic, and the gate then asks nothing (`StartGate.java:411`, `:637`); the adapter is described over `PlanLocation`, which reads the directories of plans alone. An epic can take the name of a live one, and a plan can be offered the name of an epic. The test for it gives the gate an answer the adapter cannot give.

## Tests that cannot fail for what they name

The ten tests of `DecompositionCommitTest` "… is not read as applied" change bytes, so the digest refuses first; without `allApplied` and its helpers all of them stay green.

## False statements

1. ADR `core-store/185`, the Javadoc of both stores: the first write names `0`. After a deletion `0` is refused; the last consequence of the same ADR says so.
2. ADRs `core-store/185` and `workflow-epic/016`: `conflict` took the place of the `IllegalStateException`; `ReviewCommit.java:464` still throws it. Filesystem Layout 03, Store Schemas 04 and 13 do not know the three new files.
3. Phase Workflows 01 says that a taken identifier gets a free alternative and counts a waiting row among the taken; that one is refused `epic_pointer_mismatch` and gets none.
4. The Identifier Registry and Hypermedia Format 02 say that an operator link has the scope-wide or the entity-addressed form; `yes:model_advice` has neither.
5. The register names `WorkflowStatus.onboardRun()`, which does not exist, and plan-marshall-mcp alone for members whose closed schemas are in `pm-api`.

## Minors

1. An agreement older than a draft that is already committed answers with an exception and not with `conflict`.
2. Two drafts of the same number and another content: `ReviewCommit` throws, `DecompositionCommit` says nothing and commits the stored one. Only a caller that hands in an unsaved draft gets there.
3. `SettingsConflict.currentValue()` became an `Optional`; the register does not say so.
4. An alternative whose place cannot be read and the exhausted search have no test; the checks for a UUID and an entry in `offerable` cannot match.
5. `RecipeStart.CreationRefused.alternative` is always empty.
6. Another entry that creates the same identifier between the re-check and the lock makes the creation fail with an exception (older; the Javadoc says it, MCP Tools 01 says otherwise).
7. State Catalogue 14 still describes every consent with the plain links.

## Claims of the message found wrong

- "5 of 5": see the table.
