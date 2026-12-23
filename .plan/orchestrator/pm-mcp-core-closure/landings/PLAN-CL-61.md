# Landing Analysis: PLAN-CL-61 — Source intake, documents and ledger

epic: pm-mcp-core-closure
workstream: WS-10
pr: #1179 (merged by the merge queue as 4b16b169ac46a311fccb00796c221f9d80434126, 2026-12-23)

> Landing record for PLAN-CL-61, a `land-spec` run (sender `rb-cl-61-source-intake-documents-and-ledger`, message `-001`). The run's message is a lead; what the orchestrator re-read is said below.

## Corroborated against ground truth

- #1179 is merged at `4b16b169a` (56 files); review gate `all_handled`. `total_tokens` unknown (not a defect).
- `DocumentsIntake`, `DocumentsListing`, `PendingEntryIndex` and `CreateScopeSequence` have no caller in `src/main`. Nothing that runs can delete a file today; the wiring in `plan-marshall-mcp` must wait for the repairs below.

## Deliverable Fidelity vs Spec

The run claims 5 of 5 "met as written"; two are.

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 documents by copy and move | **partial** | check, store and trust built; M1, M2, M4 |
| D2 sources in the epic's ledger | met | the `epic.json` write is the assembly's |
| D3 entry index by `entry_id` | met | an ambiguous id is said to be ambiguous |
| D4 loopback-only acts | **partial** | `store` and `list` are guarded, `mode`, `answer` and `check` are not (M5) |
| D5 create-scope sequence (PLAN-CL-82 D3) | **partial** | order and three reconcilers built; `references.json` is outside the transaction (M6) |

## Three-Layer Analysis

- **Dispatch:** one read-only leaf (`execution-context-level-3`) at `4b16b169a`; the orchestrator re-read the code behind all six majors at `341eb5d7a`.
- **Verdict:** 0 blockers on `main`, 6 majors. M1 to M4 lose the operator's files once the unit is wired.
- **M1 (layer 3): a move deletes a repository's `.git`.** `DocumentsCheck.gatherDirectory` excludes nothing, git does not track those files, and `DocumentsIntake.originals` deletes every untracked one after the commit.
- **M2 (layer 3): a tracked document edited after the intake is lost.** `RemovalRequest` holds paths only, and `ShortLanding` (`:208`) removes them unseen. The run calls it owed with the wiring; both types are in this repository.
- **M3 (layer 1): an abandoned start deletes the only copy of a moved document.** Filesystem Layout 03 (`:193`) deletes the entry's directory; nothing warns or restores. Operator decision.
- **M4 (layer 3): the originals go before the new directories are safely on disk.** `PendingEntryStore.createSourceParent` forces nothing, `ScopeTransaction.apply` only the immediate parent of each store. A power loss is needed.
- **M5 (layers 2 and 3): the mode is decided without the origin.** `DocumentsIntake.java:126,146`: a device on the network can store `move` for the machine, and with `move` stored it can attach nothing.
- **M6 (layers 1 and 2): `references.json` is no target of the scope transaction.** `CreateScopeSequence.java:339-341` calls a port without a transaction before the commit, and the port's captured changes lack what the record requires. The test fixture writes the file itself, so no test shows it.

## Minors kept here (no deliverable)

- A document whose parent was exchanged for a link after the check can take an identical twin elsewhere with it.
- A name close to 255 bytes fails the commit instead of being refused; `link/..` is resolved by its letters.
- `EpicSources.read` and `content` have no caller and no owed row; a changed source is refused for good and its stale copy stays.
- A lesson released while its plan runs is claimed again at the next start.
- One unreadable `status.json` stops all three reconcilers (documented).
- 256 documents of 16 MiB are held twice in memory, about 8 GiB at the bound.
- `source-documents.store` in State Catalogue 09 still calls every entry trusted; the two built spec sections are not condensed (R05).
- On macOS a path in another case or Unicode form may count as untracked: not settled by reading.

## Metrics and Anomalies

- Harness `claude`, model `claude-fable-5-2`, plugin 0.1.2311.

## Reconciliation Actions

- [x] row shipped, `pr`, `landing` and plan id stamped; message archived; pair archived
- [x] `epic.md`, resume anchor and view

## Follow-Ups

- M1, M4, M5: **PLAN-CL-60 deliverable 7**; M6 with two minors: **deliverable 8** (now 8). M2: **PLAN-CL-66 deliverable 6** (now 6). M3: operator question, in PLAN-CL-60.
- Notes in PLAN-CL-69 (the entry's grant file) and PLAN-CL-76 (the end-first step).
