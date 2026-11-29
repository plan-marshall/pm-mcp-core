# Landing Analysis: PLAN-V2-215 — the liveness package texts say what the specification says

epic: pm-mcp-core-m2-m4-v2
workstream: see the spec (documents only)
pr: #651 (https://github.com/plan-marshall/pm-mcp-core/pull/651), merge `0a47c6ca` (squash; documents only, 11 files under `doc/plans/`, +22/-22), analysed on the forty-seventh run, 2026-11-28

> Landing record. Source: the plan's inbox message `rb-v2-215-liveness-package-texts-corrections-001` (landing-facts present, `merge_state=merged`, `complete: true` for the required keys, `total_tokens` and `plugin_version` `unknown`, see Metrics), read against git (`git diff 0a47c6ca^ 0a47c6ca`) by one read-only leaf (`execution-context-level-3`, R21) that was given the spec and the message as data and ran no build. The orchestrator re-read, at the line, the five points the reading rests on: `awaiting-bounds.adoc:16` against `timeouts/01-job-budgets-and-waits.adoc:308-309,312`, the Depends cell `README.adoc:207`, `model-slot-release.adoc:17`, the recovery numbering `runtime-lifecycle/01-startup-recovery-drain.adoc:33-42` (item 7 is the worktree presence, item 8 the engine deadlines), and the open note at `stall-clocks-and-overdue-waits.adoc:15`.

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 the sleep span, the heartbeat and the first task of the stall clocks | shipped-as-specified | `stall-clocks-and-overdue-waits.adoc:15,16,18,32,33`, `runtime-metrics.adoc:16`; the attribution matches `timeouts/02:89`; only `call_path` and `instance_version` are new for task 1 (`StalledHold` already carries `state`, `StalledScopeDetector.java:145`); no heartbeat stamp exists (a case-insensitive search finds only `callHeartbeat`); the 60 s against 3600 s drift is stated (`PeriodicSweep.java:50`) |
| D2 the release of a slot whose job ended | shipped-as-specified | `model-slot-release.adoc:13,15,17,29`; the false "already released by `LeaseRecoveryStep`" sentence is gone; both readings carry their lines (`ModelSlotScheduler.java:339`, `store-schemas.adoc:611-614`) |
| D3 the awaiting bound and the CI-wait record | shipped, with one interpretation | `awaiting-bounds.adoc:16,31`; the open note stands in four consuming packages; `prerequisite_cycle` is a row of the documentation repository's closed list (`mcp-tools/04-errors-and-testing.adoc:214`); but `awaiting-bounds.adoc:16` chooses between two specification statements (see L3-1) |
| D4 the Done When watch lists | shipped-as-specified | eight Lesson Record items anchored where the message says; EXT-29 beside STORE-62; EXT-27/28/33 in `project-onboarding-unit`, EXT-34 and EXT-29 excluded by section |

## Three-Layer Analysis

### Layer 1 — Specified

All four deliverables hold at the head. Three minor inconsistencies in the spec itself: it counts "all four consuming packages" while naming three (the lane added `plan-and-epic-control`, and the diff agrees); it says "recovery step 7" for deadlines where `runtime-lifecycle/01:33-42` has the engine deadlines as item 8 (the landed text names no number); and it asks for "no row is unbounded" beside listed sources `operator` and `resident` that say "no bound" (`timeouts/01:308-309`), which the specification itself leaves ambiguous.

### Layer 2 — Implemented

11 files, all `doc/plans/*.adoc`; every touched file is explained by a deliverable (`README.adoc` by 3b, `re-planning.adoc` by 3d, `runtime-metrics.adoc` by 1a, `process-and-overview.adoc` by 3b). The Done-when searches hold (no "Open: under which wait reason", no "already released by", no tool-call markup). Fourteen cited anchors and three added anchors exist at the head. The lane's build and test results and its "origin/main moved only in `.plan` paths" claim are not shown by reading.

### Layer 3 — Correct

No sentence contradicts the specification or another package. Findings (all minor, none blocking):

| Defect | File:line | Reading | Effect | Severity |
|--------|-----------|---------|--------|----------|
| L3-1 | `awaiting-bounds.adoc:16` | **re-read:** "every row names a bound source, so the `operator` and `resident` rows are rows with no bound by design" chooses between `timeouts/01:312` ("no row is unbounded") and `:308-309` ("no bound"); the plan files add no rule (project-setup), a rule found while planning goes into the specification first | an interpreting rule in a package text | minor |
| L3-2 | `stall-clocks-and-overdue-waits.adoc:32` | the anchor for "a deadline due within the gap" is Per-Project Recovery's engine-deadline step, which covers deadlines passed while no runtime ran; a sleep under a live runtime is the Job Runtime § Engine Deadlines case (`job-runtime/01:181-188`); inherited from the spec; the line also says its re-derivation is of "the sections the tasks link", but § CI Wait and § Stalled Plans are linked only from the Trace | mis-anchor | minor |
| L3-3 | `start-from-clients.adoc:37` | STORE-19 and CLI-4 are left "named by no package and open"; `lesson-lifecycle` task 1 builds the front-matter writer STORE-19 guards and task 2 the upstream release with its rendering (CLI-4); an owner is plausible and was not assigned | owner omitted | minor |
| L3-4 | `README.adoc:207` | **re-read:** the row gates only task 3, but `stall-clocks` task 1 carries `awaited` with the expected duration and last observed change, the fields whose store was open; the Depends cell names an open decision, not a package id (README:13) | the index understates a dependency | minor |
| L3-5 | `stall-clocks-and-overdue-waits.adoc:16` | the sleep-span open sentence omits the consequence for `deliberate`: Wait Attribution makes a pause deliberate (`job-runtime/01:164`), which a sleep is not (`metrics.schema.json:124`) | a consequence unstated | minor |
| L3-6 | conformance | `awaiting-bounds:16`, `model-slot-release:13` and `stall-clocks:18` carry long code and watch analysis inside task text (project-setup:97); the Depends cell names a decision | minor | minor |
| info | the operator's decisions of 2026-11-28 | L1, L2, L3, L5 (inferred), L6, L7 each make at least one package sentence out of date (list: `awaiting-bounds:15` ("Open: a method of Primitive or a table"), `stall-clocks:15,16,17,18,20` and `runtime-metrics:16`, `model-slot-release:13,15,17,29,30` and `README.adoc:216-217`, the open CI-wait note in `process-and-overview:18`, `plan-and-epic-control:19`, `finalize-pipeline-and-merge:17`) | carried by the follow-up plans named below | info |

**Layer 3 verdict:** findings — 6 points (all minor), plus the info list; not shown by reading — the build and test results, the history claim "moved only in `.plan` paths". No major finding, nothing reported at once.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md | documents only: no Java, specification or schema | conforms | 11 `doc/plans/*.adoc` |
| CLAUDE.md | commits end with the co-author line | conforms | squash message; the address matches |
| `doc/plans/README.adoc:13` | dependencies named by package id | deviates | `README.adoc:207` (L3-4) |
| project-setup:97 | plan files hold tasks only, add no rule | deviates | `awaiting-bounds:16` (L3-1) and long analysis in task text (L3-6), minor |
| the spec of 215 | where two statements disagree, name it open and do not choose | deviates | `awaiting-bounds:16` (L3-1) |

## Metrics and Anomalies

- Harness opencode, model `deepseek-v4.1-flash/high`, effort `high`, plugin `unknown`, executor `0.1.2184`; `total_tokens=unknown`; `plugin_version=unknown` (never 0); `review_body_findings_total=3` all handled, `unresolved_review_threads=0`.
- The merge head `1ad6c03b` listed 127 paths that came from `origin/main`'s merge: the lane asked the operator twice and the operator chose "merge with the Sonar condition undecidable" both times (the project's CI skips `sonar-build` on a documents-only pull request, so the read is `undecidable`; `sonar_open_new_issues=unknown`, as PLAN-V2-213).
- The lane's self-reported shell-rule breaches (one `ls`, two `cut -c` reads, one `cp`) are recorded, no remedy owed. No tool-call guard on this harness.

## Routing and Merge Behavior

- Merge: through the merge queue as `0a47c6ca`.
- No candidate lesson in the message; none forwarded.

## Reconciliation Actions

- [x] row `status` → `shipped`; `pr` `#651`; `landing` `landings/PLAN-V2-215.md`; `plan_marshall_plan_id` `rb-v2-215-liveness-package-texts-corrections`
- [x] the message archived
- [x] L3-1 to L3-6 and the out-of-date sentences are carried by the staged liveness code plans (the one that builds each task deletes its own package text and states the decision) and by the staged documents plan that carries the operator's owner decisions of 2026-11-28 into the packages
- [x] the Decisions entry and the Open Defects written; resume anchor updated; `queue-view.md` regenerated

## Follow-Ups

- **Owed outside this repository:** the specification text of `deliberate` and `paused` (`job-runtime/01:164,171`, `metrics.schema.json:123`) lives in this repository's `doc/specification` and is carried by the clock-gap plan; the documentation repository's three liveness specification contradictions stay owed.
- **Staged on the operator's word of 2026-11-28 ("do the proposed steps 3-5"):** the job-package closeout plan, the test-residue leftovers plan, and the liveness code plans A to F.
