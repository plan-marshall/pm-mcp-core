# Landing Analysis: PLAN-CL-113 — the code follows the corpus review

epic: pm-mcp-core-closure
workstream: WS-03
pr: #1304 (merged as 4cb2e1f19, 2026-12-27) and #1314 (520c43946, 2026-12-28)

> Landing record for PLAN-CL-113, a `land-spec` run in two pull requests (message `-001` of `rb-cl-113-the-code-follows-the-corpus-review`). The message is a lead; what the orchestrator re-read is said below. Read at `c433e025b`.

## Corroborated against ground truth

- #1304: 88 files, +5479/−487; #1314: 20 files, +21/−51, documentation. Every check green, no open review thread, the runs of #1314's merge commit on `main` green. `total_tokens` is unknown (not a defect). Sonar has no analysis of #1314, because a pull request that changes documentation alone skips the build; the operator let it merge on 2026-12-28. Coverage and the failing runs are as the run states them.

## Deliverable Fidelity vs Spec

The run claims 8 of 8. All eight are met in the code; D3, D6 and D7 with a gap each.

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 the review takes the role's proposals | met | `ReviewProposals`; `ReviewDraft.acceptRemaining` |
| D2 one source `review` | met; five texts still tell the old rule (minor 6) | `FindingSourceKind`; ADR `core-findings/014` |
| D3 the lane's signals, three sentences | met but for the sentence on the locks (minor 4) | `LaneRouter`; Store Schemas 13 |
| D4 the end of a refused landing | met; its reason is wrong (minor 2) | `ShortLandingWait`; ADR `workflow-land/003` |
| D5 the catalogue tells what a client shows | met; § The Published View does not say it | `CatalogueLoader`; `EffectiveRecord` |
| D6 the writer of a catalogue file | met but for M1 to M3 | `CatalogueChange`; `StagedPair`; ADR `core-catalogue/007` |
| D7 the missing tests, the closed package | met; the two seeds did not fail at the merge base | `AddedLinesStepTest`; `ArchiveFetcher` |
| D8 the figures of a fix | met | `FixBalance`; `FixAttribution` |

## Bookkeeping

- [x] row shipped, `pr`, `landing` and plan id stamped; message archived; pair archived
- [x] majors placed, minors dispositioned (Follow-Ups, `closing-register.md`)
- [x] `epic.md`, charter, resume anchor and view

## Follow-Ups

- M1 to M3 and minor 1: **PLAN-CL-118 D5**. Minors 2 to 7: **PLAN-CL-117 D5**.
- Minors 8 to 11: `closing-register.md`; the unowned work of minor 9 is an open item of `epic.md`. Module Structure 04 (lines 27 and 52) and the Runtime Model: the watch on documentation in `epic.md`.

## Three-Layer Analysis

- **Dispatch:** three read-only sub-agents: D5 and D6; D1, D3 and D4; D2, D7 and D8. The orchestrator re-read the code and the texts of the three majors and of minors 1, 2, 4, 5 and 9; the rest is the sub-agents' reading.
- **Verdict:** layer 1: the refusals of the catalogue act leave out one the Runtime Model has (M2). Layer 2: false reasons and old texts, no missing code. Layer 3: no blocker, three majors, all in the writer of D6, which nothing calls yet.
- **Not read:** the forge adapters' texts for a moved head, two processes at the catalogue lock, the native image. No build and no test was run; the assembly was searched for callers and not read.

## Majors

- **M1. One entry without a key blocks every change of the file, and no act can repair it** (`CatalogueChange.newFindings`). The loader refuses such an entry alone and reads the rest. The act takes each finding without a key as one on the whole file, so every change is refused as invalid; writing the file anew is refused too, because the file itself is not refused. Only an edit by hand helps.
- **M2. A record no level holds is refused as a wrong member** (`CatalogueChange.Refusal`). The Runtime Model and the clients' specification answer an unset, enable or disable of an unknown key with `404 target_not_found`. The act has no such value, and `owed-outside.adoc:62` tells the daemon to answer `invalid_arguments`. The current revision a conflict carries is only in its text.
- **M3. The reader of the machine configuration sees a write that is under way as tampering** (`MachineConfigurationCodec.java:1232`). It loads the provider catalogue without a lock manager and offers no way to pass one. Between the replaced file and its sidecar the file fails its check: the operator's provider is unknown, its default is missing, and a `security` record is written. After a stop this lasts until another load settles the file. The register gives this to the assembly, which cannot repair it.

## Minors

1. A directory in the place of a level file reads as absent; the change stages both files and fails at the move, and every later locked load fails too, until someone clears it by hand.
2. ADR `workflow-land/003` says that a retry on a moved head cannot succeed. It can, when the branch still carries the change alone. The end `refused` follows State Catalogue 18 and stays; the pull request remains open.
3. The register does not tell the wait loop that `MergeOutcome.Kind.HEAD_MOVED` is the refusal for another head, nor the act `accept_remaining` to compare the versions and to hold the lock.
4. Store Schemas 13 names three locks outside the lock manager; the one of the decoy manifest is the fourth. `evidenceFailures` is missing among the leaf locks, and git subprocesses run under the lock of the baseline.
5. An analysis provider may be registered with the id `review`; a waiver of `findings:review` would then lift both.
6. Old texts: `core-analysis.adoc:124`, `core-findings.adoc:341`, `BarrierPredicates.java:148`, ADR `core-findings/001:20`, `InFlightLandingStatePort`, and Module Structure 04 in the documentation.
7. Two tests prove less than they say: the hidden character in `ReviewProposalsTest`, the timeout in `ArchiveFetcherTest`.
8. In a catalogue with the mode `replace`, a change that names no host-deciding member can remove or restore one without a confirmation. No shipped catalogue has the mode.
9. The seventeen ADRs link the closed package at `dbd7535`, where the file has one task left; most cite a task it had until `402609c59`. The self-review step with its detectors and the report engine of the retrospective, both owed to this repository, are named in `owed-outside.adoc` alone (`unowned`), not in the index row.
10. A replaced first fix commit that git no longer resolves is passed over without a test (`FixBalance.java:326`).
11. A catalogue file at the revision `Long.MAX_VALUE` can never be changed again; the last write of a hand-edited revision can lead there.

## Claims of the message found wrong

- "All eight are met": the two seeds of D7 did not fail at the merge base, as the message says itself; the question was not put to the operator before the merge.
- "Readers without a lock manager are owed to the assembly" does not hold for `MachineConfigurationCodec` (M3).
- "A directory at the path of a level file reads as absent" leaves out what follows (minor 1).
