# Landing Analysis: PLAN-V2-284 — the 275 closeout and the residue of 279 (shipped: D1 and D2 met, D3 not met as written because its premise was wrong; no layer-3 major, no blocker)

epic: pm-mcp-core-m2-m4-v2
workstream: WS-11
pr: #817 (merge commit `2269182b`, squash through the merge queue, 2026-12-09)

> Landing record, written by the `analyze` verb on 2026-12-09 (thirty-seventh pass) from the lane's landing message
> `rb-v2-284-closeout-of-275-and-the-residue-of-279-001` (`merge_state=merged`, `deliverables_done=2` of `3`; a lead, not a
> fact; `total_tokens` and `plugin_version` unknown, `self-review: not-run`, no operator question asked), the merged change
> `2269182b` and one read-only three-layer leaf (`execution-context-level-3`). PR #817 was read as merged through
> `git log origin/main`. The orchestrator re-read, at `2269182b`: `DecoyPlacement.java:581-640,672-702` (`close()`,
> `retried`, `reconcile`, `surviving`: the loops that keep this placement's own unremoved files and directories in the
> manifest are present as the leaf describes; whether a test asserts them was not re-read) and, from the earlier pass,
> the shape of `ChangeSize.java:44-49`. The mutation runs and their log ids, the 9,933-test count and the CodeRabbit
> threads were not re-read; no build, test or mutation was repeated. The harness is `opencode`
> (`deepseek-v4.1-flash/high`), `guard: none`, build server `down` (every build in process). The lane reports a rule bend:
> after the merge it added `@GeneratorSeed` to a test in the main checkout to replay the failing seed, ran it and
> reverted it (`git status --porcelain` clean).

## Deliverable Fidelity vs Spec

| D | Verdict | Evidence |
|---|---------|----------|
| 1 | met, with departures | (a) the exclusive lock beside the manifest (a same-JVM registry plus an OS `FileLock`) refuses a second `place` and an explicit `sweep`; (b) the manifest keeps only the paths this placement created; (c) the collision is a foreign file created through a seam; (d) the three refusals each have a matched control; (e) `anInterruptAfterTheSigtermWaitsForTheEnd` is reworked; (f) ADR 035 and 033 corrected, `deleteTree` in a `finally`; (g) the two catches sit in methods carrying `@SuppressWarnings("java:S112")` with a reason, `canaries()` draws 4 to 16 letters, the failing seed was replayed. Departures: the seed `BeforeCreate` is invented (the spec said none is invented), ADR 034 does not state the remaining limit (L1-2), the S112 key looks like the wrong rule (L2-7) |
| 2 | met | `01-startup-recovery-drain.adoc:64` and the watch `:128` say "stamp or touch" and "age since its last stamp or touch"; `Heartbeat.check()` and `late()` Javadoc say a stamp or touch ends the episode; `timeouts/02-runtime-leases-operator-web.adoc:83` was read and left alone (`Heartbeat.age()` counts from the last stamp or touch, `Heartbeat.java:195-198`: the hypothesis holds); ADR `runtime-start/020` relabelled |
| 3 | **not met as written** | `ChangeSize.java` was restored to `66f3c5bf` in `74b91b37`, then the first `verify -Ppre-commit` of `pm-workflow` re-applied the #811 shape through `OrderImports`, `AutoFormat` and `AnnotationNewlineFormat`; the gate's rewrite was committed apart (`6c0b0539`) and a second run is stable at that shape. The squash is a net no-op at `main` (`git diff 3be70470 2269182b -- pm-workflow` is empty). The spec's premise, that the #811 indentation was a regression, was **the orchestrator's error** (the 279 analysis read column-0 record components as a lost indentation; they are the gate's canonical output) |

## Three-Layer Analysis

Read by one read-only leaf; the orchestrator re-read the points named in the header, and every other `checked` point
stands as the leaf's own reading (an unverified lead where not re-read). The leaf read the diff `3be70470..2269182b`,
wrote nothing and ran no build.

- **Dispatch:** one read-only leaf per landing — reason: reading merged code is the depth the dispatch rule exists for.
- **Verdict:** layer 1 findings (minors); layer 2 findings (minors); layer 3 findings (minors and infos); no major.

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence |
|---------|-------|---------|----------|----------|
| L1-1 (minor) | D1(c) says to use a seam the class already has and to invent none; the lane invented the package-private `BeforeCreate` overload of `place`, which its message calls "new" but does not list as a departure | checked | confirms the message as a disclosed-in-passing departure | `DecoyPlacement.java:109-122,151-167` |
| L1-2 (minor) | D1(a) says ADR 034 states the limit if a case stays; a case does stay (a placement killed between recording an entry and creating it); the Javadoc (`DecoyPlacement.java:48-53`) and `runtime-worker.adoc` state it, ADR 034 (`:50-54`) states the lock and the race fix only | checked | refutes "ADR 034 holds the limit" | ADR 034:47-54 |
| L1-3 (minor, spec defect, mine) | D3's Done-when presupposes the pre-#811 text is gate-stable; it is not | not shown by reading (the gate was not run); plausible, the gate is deterministic and `3be70470` carries the #811 shape | confirms the lane | spec D3, `ChangeSize.java:44-49` |
| L1-4 (info) | `0ea98aa6..3be70470` (277) did not touch `ChangeSizeTest` or `ChangeSizeSchemaParityTest`, so the overlap the gate predicted did not materialise; the merge left both plans' intent intact | checked | neutral | the stat |

**Layer 1 verdict:** findings — three minors, one of them my own spec defect (the spec is archived with this landing)

### Layer 2 — Implemented

| Deliverable | Code trace | Test that can fail | Unexplained file / unborne claim | Verdict |
|-------------|------------|--------------------|---------------------------------|---------|
| 1(a) | the lock beside the manifest | `aSecondPlacementOverALiveManifestIsRefused`, `anExplicitSweepOverALiveManifestIsRefused` (`DecoyPlacementTest:255-300`) fail at the old head | none | checked |
| 1(b)-(d) | `existing()` at the old head kept entries whose path exists | the race tests (`:453-489`) assert the manifest does not exist and fail at the old head; controls at `:491-523`; the three refusals (`:386-451`) each fail with their guard deleted | none | checked |
| 1(e), (f) | `StageWorkerJobsTest:626-665`, `StageRunner.java:285` | the interrupt flag is recorded inside the settle wait and after `await`; ADR 035's sentence is right (dropping `!endRead` fails only `anUnobservedEndWithASettledCancelRemovesTheWorkspace`) | none | checked |
| 1(g) | `StageRunner.java:155,201,262,269` | — | none | checked |
| 2 | the lifecycle spec, the watch, `Heartbeat` Javadoc | text | none | checked |

Files no deliverable explains: none (`RuntimeGenerators.canaries()` is D1(g), `runtime-worker.adoc` is the R06 guide).

- L2-6 (minor): ADR 033 is corrected but the display name at `StageWorkerJobsTest:738` still says "observes the settlement before the workspace goes", the claim ADR 033 withdrew.
- L2-7 (minor): S112 is "do not throw a generic exception"; these are catch-and-rethrow, so the key is probably the wrong rule and the `cui-rewrite:disable` comments are the real gate (not shown by reading).
- L2-8 (minor, mutation survivor): no test asserts that a failed close or rollback keeps this placement's own unremoved file and directory entries in the manifest, the loops in `surviving()` (`DecoyPlacement.java:~682-696`, re-read: present); `aSecondCloseRetries…` (`:525`) never reads the manifest and `aRetryMerges…` (`:578`) overwrites it; deleting those loops reintroduces the 275 F5 defect unseen (not shown by reading: the absence of a test).
- L2-9 (minor): the Javadoc and ADR 034 say the lock is held "for as long as it is open", but `close()` releases it in `finally` even when `finish` throws (`:593-596`) while the placement still lists unremoved paths.
- L2-12 (minor): `changed = canaries().next()` (`DecoyPlacementTest:333`) can still equal `canary` with probability about 1/26^4; the flake is reduced, not removed.

**Layer 2 verdict:** findings — minors only

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `DecoyPlacement.java:581-597,605-620` | a failed close frees the lock while `files` and `directories` are still listed, and a second placement recreates the same path before the retry | the retry deletes that placement's live file; reachable only with a reused canary and layout | minor |
| L3-2 | `DecoyPlacement.java:~872-880` | closing the second `FileChannel` after `OverlappingFileLockException` | on Linux this drops the other channel's kernel lock in the same JVM; the `LIVE` registry prevents it for one class loader; the test at `:733-746` exercises the branch without asserting the holder's lock survives | minor (not shown by reading) |
| L3-3 | `DecoyPlacement.java:253-257` | a killed placement's pre-recorded, never-created entry names a foreign empty path | a later sweep may remove it; the Javadoc discloses it and the lock bounds it to dead placements | info |
| L3-4 | `DecoyPlacement.java:198` | the lock file is deleted while a placement is live, or a runtime exception other than `SecurityException` (a null seam) | cross-process exclusion is defeated, or rollback is skipped | info |
| L3-5 | `DecoyPlacement.java:631` | `reconcile`'s `readManifest` throws `IllegalStateException` on retry | `finish` is skipped and the aggregated problems are dropped | info |

No path reaches the manifest from outside the home and the sweep refusals hold; the lock is released on every exception path of `place`, `sweep` and `close`. No layer-3 major: nothing is reported to the operator as a defect.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict |
|-------------|------|---------|
| CLAUDE.md | absence is `Optional`, never a `@Nullable` return | deviates (minor): `private @Nullable ManifestLock retried(...)` (`DecoyPlacement.java:605`) |
| CLAUDE.md | a last-resort catch carries `@SuppressWarnings` with its reason | partly: the `cui-rewrite:disable` comment at `:614` sits inside the `catch (IllegalStateException _)` body, unlike the other catches, so it may not suppress the recipe |
| CLAUDE.md | assertion messages 20-60 characters | conforms in the tests read |
| CLAUDE.md | literals only where they are the contract | deviates (info): path literals in tests ("pkg", "alias", "keep", "blocker", "real") carry no contract note |
| lane rules | self-review before the PR; the main checkout stays untouched | deviates by the lane's own account (`self-review: not-run`; the failing-seed replay edited and reverted the main checkout's test after the merge); shell reads of logs with `tail`, `grep`, `cat` |

## Metrics and Anomalies

Sonar 0 open new-code issues, 0 unresolved review threads, quality gate `ok` (by the message, not re-read); CodeRabbit
reviewed four times; the optional `sourcery` is quota-blocked until 2026-12-21. No operator question was asked. Executor
skew `match`. The row's lane is `runbook`, the sender `rb-v2-284-…`.

## Routing and Reconciliation

- Row `PLAN-V2-284`: `running` to `shipped`; `pr` #817; `landing` `landings/PLAN-V2-284.md`; `plan_marshall_plan_id` `v2-284-closeout-of-275-and-the-residue-of-279` (the sender's lane name).
- **PLAN-V2-276 is unblocked** (its dependencies 275, 274, 149, 279 and 284 are shipped).
- **The orchestrator's error is recorded:** the 279 analysis called the column-0 record components of `ChangeSize.java:46-49` a gate-rewrite regression and staged their repair as D3 of this plan; the gate's canonical output is that shape, so the repair is undone by the next gate run and nothing is left to do. The 279 record keeps the finding with this correction pointing here.
- No major: **nothing is staged for this landing.** The minors stay in this record (R22). Two are worth carrying into the plan that next edits `DecoyPlacement`, PLAN-V2-276, which wires the placement: L2-8 (the manifest-survivor test) and L2-9 (the lock wording); they are named in the epic's cleanup list.
- Collision: none observed (277 did not touch the overlapping `ChangeSize` tests).
