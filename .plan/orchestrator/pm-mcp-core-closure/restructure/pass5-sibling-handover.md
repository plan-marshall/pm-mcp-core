# Grilling pass 5: hand-over of the sibling-epic findings (2026-12-11)

**Status: applied 2026-12-11** (operator: "adapt the sibling specs now, if still open"). Every item below was still open and was applied in the sibling specs, each change marked `closure grilling pass 5, <id>`: PV-04 (C-1, H-13), PV-01 (H-14, G-12, G-17), PV-09 (H-14, B-13), AR-07 (F-13), AR-11 (H-6: `BaseResultSource` takes the commit to read; the repeat read is no longer owed), AR-05 (H-15). The three copies of `standing-rules.md` are identical at s2. Both peer orchestrator sessions were idle at the time.

Operator answer M8 (2026-12-11, grilling pass 5, option (a)): the findings of pass 5 that change a spec of the providers epic (`pm-mcp-core-providers`, PLAN-PV) or of the architecture epic (`pm-mcp-core-architecture`, PLAN-AR) are not applied by the closure epic. They are handed over to those epics' orchestrators through this list. The closure-side half of each finding is applied in the closure specs, and where a closure spec relies on the handed-over change it says "(handed over to the sibling epic, grilling pass 5)".

Line numbers are those of the sibling specs as read on 2026-12-11 (code at `5e1cef34e`). They may drift with the sibling epics' own edits, so re-read the quoted text before editing. Paths are relative to `.plan/orchestrator/`.

## For the providers epic (`pm-mcp-core-providers`)

### C-1: PV-04 names the wrong deliverable relations for CL-16 and CL-19 (FACT, 92 %)
- Sibling spec and lines: `pm-mcp-core-providers/plans/PLAN-PV-04-ci-checks-and-remaining-operations.md:75-76` and `:157`.
- Defect:
  - `:75` says PLAN-CL-19's line still claims that no provider plan names `cancel-run`. CL-19 now names `ci.cancel-run`.
  - `:76` says PLAN-CL-16 "already waits on this plan for `ci.pr-close`". Since H1 it does not.
  - `:157` says deliverable 4 "gates PLAN-CL-16 … an edge PLAN-CL-16 already carries" and "the orchestrator adds the missing edge" for CL-19. Both waits are non-holding (H1); neither plan's code calls the operations.
- Proposed fix:
  - Delete `:75-76`.
  - In `:157`, replace the CL-16 and CL-19 text with "PLAN-CL-16 (`ci.pr-close`) and PLAN-CL-19 (`ci.cancel-run`): non-holding waits (H1); the adapters are owed to the assembly".
- Closure specs that rely on it: PLAN-CL-16 (Owed outside, Waits) and PLAN-CL-19 (D4, Owed outside, Waits) now cite `ci.pr-close` and `ci.cancel-run` as PV-04 deliverable 4, not 5. `epic.md` lists the waits as "CL-16 (PV-04), CL-19 (PV-02, PV-04)".

### H-13: PV-04 still calls CL-56 gated and names three closure plans as editors of `PM-WATCH-LIFE-2` (FACT, 85 %)
- Sibling spec and lines: `pm-mcp-core-providers/plans/PLAN-PV-04-ci-checks-and-remaining-operations.md:157` (first sentence) and `:84`.
- Defect:
  - `:157`: "It gates PLAN-CL-56 (the barrier reads `ci.checks`)". CL-56, `epic.md` and H1 classify the PV-04 wait as non-holding; CL-56 reads the base result through AR-11's `BaseResultSource`.
  - `:84`: "PLAN-CL-54, PLAN-CL-55 and PLAN-CL-56 edit `PM-WATCH-LIFE-2`". After pass 4 (F-1, C-8), `PM-WATCH-LIFE-2` is PLAN-CL-19's alone (CL-55's Done-when: "`PM-WATCH-LIFE-2` is not this plan's to rewrite").
- Proposed fix:
  - `:157`: "PLAN-CL-56 consumes `ci.checks` through PLAN-AR-11's `BaseResultSource` (non-holding)".
  - `:84`: name PLAN-CL-19 as the editor of `PM-WATCH-LIFE-2`.
- Closure specs that rely on it: PLAN-CL-56 D5 (the barrier's base-red outcomes, non-holding PV-04 wait); PLAN-CL-19 (owner of `PM-WATCH-LIFE-2`).

### H-14: PV-01 and PV-09 say no closure plan edits `pm-provider-git` (FACT, 85 %)
- Sibling specs and lines: `pm-mcp-core-providers/plans/PLAN-PV-01-git-status-merge-base-and-tree-listing.md:140` and `pm-mcp-core-providers/plans/PLAN-PV-09-git-trial-merge-diff-hunks-and-path-log.md:144`.
- Defect: PV-01:140 says "No plan of the epics `pm-mcp-core-closure` or `pm-mcp-core-architecture` edits `pm-provider-git`; PLAN-CL-53 (commit-boundary) works at `CommitPaths` …". PV-09:144 says the same about CL-53 and `CommitPaths`. Both are false:
  - PLAN-CL-55 D2 adds `provider/git/primitive/GitBranchSyncStatePrimitive.java` and its test.
  - PLAN-CL-82 D1 adds the short-landing git primitive in `provider/git/primitive/`.
  - PLAN-CL-53's surface is `FootprintBoundary`, `CommitSite` and `GitStageAndCommitPrimitive` (`provider/git/primitive/`), not `CommitPaths`.
- Proposed fix: both overlap lines name CL-53's three files and the new primitives of CL-55 and CL-82 in `pm-provider-git/.../provider/git/primitive/`. None of them edits `GitOperations.java` or `JGitOperations.java`; the gate decides at emit.
- Closure specs that rely on it: PLAN-CL-53, PLAN-CL-55 (D2) and PLAN-CL-82 (D1), whose disjointness the gate checks against PV-01 and PV-09 (R23).

### G-12 (optional): PV-01's consumers do not name CL-51 (FACT, 85 %)
- Sibling spec and line: `pm-mcp-core-providers/plans/PLAN-PV-01-git-status-merge-base-and-tree-listing.md:28` (Consumers).
- Defect: PLAN-CL-51 relies on PV-01 D3. PV-01 D3 builds no new blob read; it documents and tests the existing `readFile` with `commonDir` from `open` once. CL-51 is not in PV-01's Consumers list.
- Proposed fix (optional): add "PLAN-CL-51 (deliverable 3's commit-file adapter, over the existing `readFile` with `commonDir`, which deliverable 3 documents and tests; non-holding)" to the Consumers line.
- Closure spec that relies on it: PLAN-CL-51 D3 (located finding grounding) and its Owed outside. The closure side rewords "the blob read at a revision of PLAN-PV-01 deliverable 3" to "the adapter over the existing `readFile` with `commonDir`, whose use on a project repository PLAN-PV-01 D3 documents and tests". The wait stays non-holding.

### G-17 (sibling bullet): PV-01's consumers name CL-83 for the status read (FACT, 85 %)
- Sibling spec and line: `pm-mcp-core-providers/plans/PLAN-PV-01-git-status-merge-base-and-tree-listing.md:28` (Consumers), also `:141`.
- Defect: the Consumers line names "PLAN-CL-83 (the status read of the Phase 5 exit barrier and the bisection)". Since pass 4 (J4), the one worktree-read port, which includes the status read, is declared by PLAN-CL-87 D5. The line also does not name PLAN-CL-47 (the content-digest read) or PLAN-CL-51 (G-12).
- Proposed fix: name PLAN-CL-87 (D5's worktree-read port, the status read; non-holding) in place of CL-83's status read, and add PLAN-CL-47 and PLAN-CL-51. Adjust `:141`'s "PLAN-CL-83 and PLAN-CL-84 read the status the same way" to match.
- Closure specs that rely on it: PLAN-CL-87 D5 (worktree-read port), PLAN-CL-47 (Waits: PV-01, non-holding), PLAN-CL-51 D3.

### B-13 (sibling half): PV-09's consumers do not name CL-84 deliverable 3 (FACT, 75 %)
- Sibling spec and lines: `pm-mcp-core-providers/plans/PLAN-PV-09-git-trial-merge-diff-hunks-and-path-log.md:28` and `:67` (Consumers), `:145` (Dependencies).
- Defect: since pass 4 (B-16), PLAN-CL-84 deliverable 3 takes the landing snapshot's changed paths (the epic branch against the default branch) as an input whose adapter is owed over PV-09 D2 (`git.diff`). PV-09 names CL-85 as the only consumer of D2, and CL-84 only for the path-limited log (D3, the guard).
- Proposed fix: add "PLAN-CL-84 deliverable 3 (the snapshot's changed paths through `git.diff`; non-holding)" to the Consumers lines and to `:145`'s list of unblocked consumers.
- Closure specs that rely on it: PLAN-CL-84 D3 and its Waits. `epic.md` now lists CL-84's non-holding waits as "PV-09 path-limited log; PV-09 D2 per-file diff (snapshot path list); PV-02–PV-04; PV-01 `git status`".

## For the architecture epic (`pm-mcp-core-architecture`)

### F-13: AR-07 names CL-42 as a caller of the detector (FACT, 85 %)
- Sibling spec and line: `pm-mcp-core-architecture/plans/PLAN-AR-07-domain-detect.md:91` (Dependencies).
- Defect: the line says "PLAN-CL-42 and PLAN-CL-57 (closure epic) call the detector and wait on this plan". PLAN-CL-42 does not call the detector and states no wait. The caller of the tie rule is PLAN-CL-44 D5, through its port `DomainDetectionPort`, and that wait does not hold the emit. AR-07's own `:29` already names CL-44 D5.
- Proposed fix: `:91` becomes "PLAN-CL-44 deliverable 5 (through its port `DomainDetectionPort`, non-holding) and PLAN-CL-57 call the detector; the closure epic states the waits on its side".
- Closure specs that rely on it: PLAN-CL-44 D5 (the tie rule of `init.classify`) and PLAN-CL-57 (Waits: AR-07, non-holding).

### H-6: AR-11's `BaseResultSource` does not take the commit to read (FACT, 70 %; a DECISION if AR-11 refuses)
- Sibling spec and lines: `pm-mcp-core-architecture/plans/PLAN-AR-11-baseline-separation.md:42` (deliverable 2) and `:60` (Owed outside).
- Defect: the barrier outcome `baseline_cleared` reads "the provider's result for each failing check at the current head of the base branch" (`phase-workflows/06-finalize-re-entry-and-merge.adoc:148`). AR-11 D2 defines `BaseResultSource` as answering "on the merge base (or on the latest base-branch commit that contains it and has a result)". AR-11:60 lists "the at-merge-barrier repeat read of the base head (`baseline_cleared`, owned by the finalize pipeline)" as owed to plan-marshall-mcp. PLAN-CL-56 D5 reads the base through `BaseResultSource` and declares no base-read port of its own (I5). As written, the interface may not answer for the current base head.
- Proposed fix:
  - AR-11 D2: `BaseResultSource` takes the commit to read as an argument: the merge base, or the base head for the barrier's repeat read.
  - AR-11:60: drop the repeat read from Owed outside. Only the adapter over PV-04's `ci.checks` stays owed.
- If AR-11 refuses, the closure epic decides whether PLAN-CL-56 declares its own base-head port, which would revise I5.
- Closure spec that relies on it: PLAN-CL-56 D5. It names the commit argument it passes, with "AR-11 to confirm per the hand-over" (M8). Its emit stays held by AR-11 D2 (I5).

### H-15: AR-05 names only CL-18 as the consumer of the seeded CI wait budget (FACT, 80 %)
- Sibling spec and lines: `pm-mcp-core-architecture/plans/PLAN-AR-05-adaptive-timeout.md:31`, `:58` and `:106` ("PLAN-CL-18 consumes deliverable 4").
- Defect: pass 4 (C-7) moved the opening write of the CI-wait record, which takes AR-05 D4's seeded figure, to PLAN-CL-55 D5. PLAN-CL-18 builds only the record type and has no writer.
- Proposed fix: name PLAN-CL-55 deliverable 5 as the consumer that passes the figure as a value when it opens the record (non-holding). PLAN-CL-18 keeps the record type.
- Closure specs that rely on it: PLAN-CL-55 D5 (Waits: AR-05 D4, non-holding) and PLAN-CL-18 D1 (the record, no writer).

## Standing rules copy (both sibling epics)

- `standing-rules.md` of the closure epic moved to revision **s2** on 2026-12-11 (grilling pass 5, A-3: R08's owed-outside note, R24 pointer, revision-log entry). The file's header requires the copies in `pm-mcp-core-providers` and `pm-mcp-core-architecture` to stay identical; both are still at s1. Copy the closure epic's file over both copies (byte-identical) when those epics are next edited.
