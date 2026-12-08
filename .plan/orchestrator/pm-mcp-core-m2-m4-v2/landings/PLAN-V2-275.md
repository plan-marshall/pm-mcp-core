# Landing Analysis: PLAN-V2-275 — cancel hazards and decoy recovery (shipped: D1, D4 and D5 met, D2 and D3 partly; no blocker, no major; latent hazard in the decoy placement and test-strength gaps carried by PLAN-V2-279 Deliverable 5)

epic: pm-mcp-core-m2-m4-v2
workstream: WS-04
pr: #806 (merge commit `efb925f4`, 2026-12-08)

> Landing record, written by the `analyze` verb on 2026-12-08 (thirty-sixth pass) from the lane's landing message
> `rb-v2-275-cancel-hazards-and-decoy-recovery-001` (`merge_state=merged`, `deliverables_done=5` of `5`; a lead, not a
> fact; `total_tokens` and `plugin_version` unknown), the merged change `efb925f4` and one read-only three-layer leaf
> (`execution-context-level-3`). The orchestrator re-read, at `origin/main`: `StageRunner.java:195` (a
> `catch (RuntimeException e)` with no marker) and `:259-263` (a `catch (RuntimeException e)` under a
> `cui-rewrite:disable` comment only), `DecoyPlacementTest.java:384-399` (the "CREATE_NEW collision" test passes
> `List.of(target, target)`: the collision is the placement's own first file) and `StageWorkerJobsTest.java:626-632`
> (`anInterruptAfterTheSigtermWaitsForTheEnd` is the test as it was; the diff of that file at #806 is 252 insertions and
> no deletion). The mutation runs and their log ids, the CI, Sonar and review numbers of the message were not re-read; no
> build, test or mutation was repeated. The harness is `opencode` (`deepseek-v4.1-flash/high`), `guard: none`.

## Deliverable Fidelity vs Spec

| D | Verdict | Evidence |
|---|---|---|
| 1 | met, with a test-strength gap | `StageRunner.java:170-199` (try-with-resources over `PendingJob`), `:256-284` (`finish` reads `cancel()` and `endObserved()`, then `state.retain`); `StageWorkerJobs.java:384-414` (`cancel()` awaits the record after a refused cancel and stores it); ADR 035; F3 below |
| 2 | **partly** | (a) the real-child test and its control exist, but its "workspace" is not the child's directory (F4); (b) the interrupt flag is cleared for the wait and restored, one test each; (c) `heldWaitEnd` credits the `SIGTERM` only for `Fate.CANCELLED`, `aBudgetTimeoutIsNotAHeldWaitEnd` fails on the old code; **(d) not done as written:** `anInterruptAfterTheSigtermWaitsForTheEnd` is untouched; (e) decided in ADR 033 and named by `theAdapterMeasuresTheWorkerAlone`, which also passes on the old code |
| 3 | **partly** | manifest, sweep, `close()` retry and the symlinked home are built (`DecoyPlacement.java:115-143,181-266,277-322,486-500,594-619`); the CREATE_NEW test cannot show what it names (F5) and the "file of another canary is never removed" control and the two path refusals have no test (F6) |
| 4 | met | no `skills/{canary}` and no "close it in try-with-resources" in the tree outside `.plan`; ADR 034 names `pm-probe-decoy-{canary}` and PLAN-V2-276 as the wiring; `runtime-worker.adoc` names the `CANCELLED` to `ENDED_AT_HELD_WAIT` mapping; the PR body names the seven rewritten test files |
| 5 | met | `job-runtime.adoc:787-788` names `plan-marshall-mcp` `5ec68083b`; `git grep` for `offTrack` and `WorkerProtocol` at that commit in the sibling checkout finds nothing; whether the remote head moved since 11:23Z today was not read |

The lane's "D1 to D5 all met" is overstated for D2 and D3: the unbuilt sub-item (2(d)) and the missing controls (3) are
the points a later test relies on. The plan was cut to five deliverables by the new cap and fits it exactly; nothing of
it was split off.

## Findings

No blocker. The production code of the cancel path holds as read: the answer of `cancel()` is read through `finish`,
the workspace is kept and the run stops after a retain; a refused cancel after settlement stores the record; the
interrupt flag is restored; `heldWaitEnd` needs a `CANCELLED` record; the placement refuses to follow symlinks, checks
containment (`outsideHome` and `physicallyInside`), leaves a changed file alone and retries on a second `close()`.
Scope: the gate-rewrite commits `8028097f` and `fd839276` touch only the three PLAN-V2-273 files; no `pom.xml` change,
no new hand-written fake, no `Random` or `UUID` test data.

Majors in the sense of R22 (a deliverable as specified is not what is built, or a latent hazard of the code the next
plan wires), all carried by **PLAN-V2-279 Deliverable 5** (staged 2026-12-08; 276 now depends on 279, so the wiring of
the placement waits for it):

- F1 (leaf 60%) `DecoyPlacement.java:131,197-212,277-283`: the sweep cannot tell a killed placement from a live one; a
  second `place` or an explicit `sweep` over the same manifest removes the unchanged canary files and empty directories
  of a placement still running, and the manifest is rewritten without a lock or owner mark. Latent: the class has no
  caller until PLAN-V2-276.
- F2 (60%) `:209-217,250-257,507-521`: an entry is recorded before the creation succeeds; after a lost creation race a
  foreign path stays in the manifest and a later sweep may remove a foreign canary-named file or a foreign empty
  directory.
- F5 (65%, re-read) the CREATE_NEW test passes the same target twice; the matched control (a foreign file left alone)
  is not shown.
- F6 (80%) the sweep's `outsideHome`, `physicallyInside` and canary-mismatch branches have no test although ADR 034 and
  the PR body claim them.
- D2(d) not built (re-read).

Minors, in 279 Deliverable 5(f) and (g) because they touch the same files: F3 the ADR 035 sentence "dropping the read of
`cancel()`'s answer fails the first" is not true of the named test (`StageRunnerTest.java:195-225`; only
`anUnobservedEndWithASettledCancelRemovesTheWorkspace` fails); F4 `StageWorkerJobsTest.java:~722-745` claims the
settlement is asserted before the workspace is removed but the workspace is never the child's directory, and a failed
assertion leaks the temp directory; F7 the canary draws from `words()` (1 to 16 letters) can collide (`DecoyPlacementTest`
`:276-290,251-272,402-418`); F8 the class Javadoc omits the zero-length-file exception of `removableFile` (`:349-352`); F9
two `catch (RuntimeException e)` in `StageRunner.java:195,261` carry no `@SuppressWarnings` with a reason (CLAUDE.md Code
Standards); F11 ADR 034 is amended but its stamp and Source name PLAN-V2-274 only.

Minors left in this record (R22), not carried: F10 `JobEnrolmentFixture` and its `base`, `locks` and `pipeline()` were
made `public`, which widens the published `pm-runtime:tests` artifact (disclosed in the PR body; the file is outside the
Expected Surface); F12 one malformed manifest line makes `readManifest` throw on every later `place()` (fails closed,
documented), and `Path.of` on a forged line can throw `InvalidPathException`, which is not the documented exception.

## Residue the lane names

- The gate rewrote three PLAN-V2-273 files; they are in the separate commits `8028097f` and `fd839276`.
- `JobEnrolmentFixture` promoted to `public` (F10).
- D1 spans several commits; the squash collapsed them.

## Reviewers

CodeRabbit (required) refused on quota at 12:48Z, was re-triggered at about 14:20Z and reviewed three heads (43 findings
in total, every one fixed in a pushed commit and every thread resolved by the lane's account); Sourcery (optional)
refused on quota until 2026-12-21. Sonar: 0 open new-code issues at `0c256053` by the message, 19 at the first head; not
re-read.
