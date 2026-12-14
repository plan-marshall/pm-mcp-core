# Landing Analysis: PLAN-CL-01 — Index truth and package closures

epic: pm-mcp-core-closure
workstream: WS-01
pr: #888 (merge commit `d0e36957f`)

> Landing record, written by `analyze` on 2026-12-13 from the inbox message `rb-cl-01-index-truth-and-package-closures-001.md`
> (revision 0) after the claims were checked against git, the CI abstraction and the merged files. `landing-check`:
> `complete: false` — `total_tokens`, `plugin_version` and `sonar_open_new_issues` are `unknown` in the lane's facts, so
> those figures are not measured here. The plan writes no Java and no test; the lane's "Order" column reads `none` for every
> clause and is not a fail-first claim.

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 — close `worker-activity` and `supervision-scenarios` (rows `done` without a link, files deleted, each task named with its class and test, every owed line a register entry) | shipped-as-specified | both rows read `done` without a link and both package files are `D` in the merge diff; the leaf found every class and test it names for tasks 1-7 in the tree; the owed lines D5, D6, D7, the live observation and `PM-WATCH-DISP-68` and the activity routes are register rows. One deviation the lane reports itself: ADR `workflow-scenario/007` had decided to keep the package open, and the lane recorded the operator's later word in it (see L3-4). |
| D2 — the index's `Depends on` cells, two `Blocked outside` sections, the self-review clause of `phase-sub-workflows` | shipped-as-specified | task 10 and its Done-when clause removed from `phase-sub-workflows`; both `Blocked outside` sections exist and name recipients; the three hypotheses are confirmed by the leaf against the package files (`question-continuation` edge removed, `chat-narrative` to `re-planning` added, the `epic-decomposition` and `epic-review` edge refused because no `Depends on` cell names a `done` package). The lane says six cells carry evidence; the diff changes nine (seven that are not closed rows) — the PR body, which was not read, holds the evidence. |
| D3 — the owed-outside register `doc/plans/owed-outside.adoc`, linked from the index | shipped, with a correctness defect | the register exists in seven tables and the index links it; the old register's items, the routing items and the grilling items are present (read by the leaf); no `not_in_plan` line is owed; the tails of PLAN-CL-70 to -74 appear as pointer rows. Its Unowned table is wrong in four rows (L3-1). The message says 187 rows; a recount of the merged file gives 186. |
| Plan-level Build clause | not met as written, disclosed by the lane | the lane ran `verify` at five heads: 11,877 passed, 3 failed, 28 skipped; the three failures are `pm-provider-git` signing tests on this host, in a module the diff does not touch. Not re-read. |
| Plan-level Sonar clause | not applicable, `skipped (no code)` | the lane records the operator's selection of 2026-12-13; the Sonar read is `undecidable` at every head. Not re-read. |

Surface delta (`landing-check`, declared 9 / realized 10, `expansion_detected`): three paths were added —
`doc/plans/operator-reports.adoc` and `doc/plans/process-and-overview.adoc` (link repairs after the two files were
deleted) and ADR `workflow-scenario/007` (the CodeRabbit major) — and two declared paths were not touched:
`doc/Traceability.adoc` (nothing was missing, the leaf counted each requirement's three links) and
`doc/plans/decision-log-renames.adoc`.

## Three-Layer Analysis

Read by one read-only leaf (`execution-context-level-3`, target resolved from `orchestrator.analyze`), by reading only:
no build, no test run, no write. The leaf deviated twice: it wrote scratch copies into the scratchpad, and ran
`git fetch` in the sibling documentation checkout (remote refs only, no checkout change). The orchestrator re-read at
`d0e36957f`: the four Unowned rows of `owed-outside.adoc` and the sources that contradict them, ADR `workflow-scenario/007`
at `:6`, `:14`, `:47-62`, `:70`, the five plain-text pointers to the deleted files, and the row count. Points not
re-read are the leaf's and are marked.

- **Verdict:** layer 1 — 3 minor, 1 info; layer 2 — 4 minor, 3 info; layer 3 — 1 major, 5 minor (L3-3 and L3-4 each roll
  up two points), 2 info. No blocker.

### Layer 1 — Specified

- **L1-1 (minor, checked by the leaf):** the spec's line anchors had drifted by the time of the base (for example the
  task of `phase-sub-workflows` sits at line 19, not 24). The content premises hold, and the spec's own re-read clause
  covers the drift.
- **L1-2 (minor, checked by the leaf):** the spec contradicts itself on the PLAN-CL-72 and -73 tails: D3 names the tails
  of deliverable 2 as register sources while its Done-when forbids writing them. The lane resolved it with pointer rows.
- **L1-3 (minor, checked by the leaf):** the D3 Done-when "no owed-outside item is missing" has no decidable
  enumeration, and "Relies on" in the Objective names no column (the column is `Depends on`). The lane admits a
  mechanical harvest cannot see PLAN-AR-14, which carries no owed-outside statement.
- **L1-4 (info, checked by the leaf):** the spec omits that ADR `workflow-scenario/007` had rejected closing the package
  (`:49-50`) and lists neither the ADR nor the two link-repair files in its Expected Surface; the lane had to edit all
  three.

### Layer 2 — Implemented

- **L2-1 (minor, orchestrator recount):** the register holds 186 rows in seven tables (930 non-header cell lines over five
  columns), not 187 as the message says.
- **L2-2 (minor, lead):** the message says six `Depends` cells carry evidence; the diff changes nine. The evidence sits in
  the PR body, which was not read.
- **L2-3 (minor, checked by the leaf):** the register writes pointer rows for the PLAN-CL-72 and -73 tails and one content
  row (the acceptance of unenforced egress), while the register's own header and PLAN-CL-73's spec (which writes that tail
  itself, deliverable 5) say it does not: a double entry is likely.
- **L2-4 (minor, checked by the leaf):** "a task whose proof is a synthetic fixture says so" is met for task 7 only; the
  statement for tasks 3-5 survives only in a register row.
- **L2-5 to L2-7 (info):** three files outside the declared surface were edited (above); the former dependency of
  `worker-activity` on `task-envelope-execution` left no register row for the `yield` action (built or owed is not shown
  by reading); the Build clause is reported as not met, as the lane does.
- Verified built by the leaf: every D1 deletion and row, the per-task class names, both `Blocked outside` sections, the
  three hypothesis verdicts, the register's routing, grilling and old-register items, and that every `link:` target in the
  eight changed files resolves.

### Layer 3 — Correct

- **L3-1 (major, checked):** four rows of the register's Unowned table state a gap the tree or the staged specs refute.
  - `DeclarativeDomainAxisD` is "no owner and no package"; `DeclarativeDomainAxisD.java` and its test exist at
    `d0e36957f` under `pm-core/.../domain/`.
  - The commit-boundary families `PM-WATCH-PHASE-130` and `-131` are "owned by no package"; the staged
    `PLAN-CL-53` says they are its deliverables 1 and 2 (`PLAN-CL-53-…md:30`).
  - The `no_code_delta` prune is "built by no package"; `PLAN-CL-52` states it is built and tested
    (`CompositionRulesTest.java:186-196`, `PlanInstanceComposerTest.java:509-580`) and that the package file's statement is
    stale (`PLAN-CL-52-…md:89`).
  - The enrolment's egress members are "owned by no package"; `PLAN-CL-73` deliverable 1 is the enrolment naming the hosts,
    the open network and the credential files (`PLAN-CL-73-…md:37`).
  The rows came from the older `regr-E` and `regr-F` notes and were not re-read at the head; the register's own rule says a
  settled item is dropped. The effect is a register that asks the operator to name an owner that already exists, and the
  register is the document later routing reads. Graded major by the orchestrator; the leaf also rated it major.
- **L3-2 (minor, checked by the leaf):** the D5/D6/D7 row is in the Unowned table, but D5 has a package
  (`worker-integration-tests`) and the row's last cell says so; only D6 and D7 (`pm-conformance`) are unowned. Split the row.
- **L3-3 (minor, checked by the leaf):** four items appear twice in the register (the `realized_state` head capture, the
  `judge_check` mirror, `ServedModelWatch`, the ICU message subset), although the lane's round 2 says it removed repeats;
  one row (the `git-core` SNAPSHOT as a release) sits in the `pm-mcp-clients` table with an upstream recipient.
- **L3-4 (minor, checked):** ADR `workflow-scenario/007` is now partly self-contradictory. The new bullet at `:57-61`
  says the row is `done` and the file deleted, "the alternative above stays its record", while Status still reads
  `Accepted` (`:6`), the rejected alternative 3 (`:49-50`) and the first consequence (`:54-56`) still say the package
  stays open, and `:14` and `:70` still point at the deleted package file.
- **L3-5 (minor, checked):** five ADRs carry the path of a deleted package file as plain text, not a link, so no `link:`
  target dangles: `core-queue/012:51`, `core-queue/013:47`, `runtime-worker/028:82` (`worker-activity.adoc`) and
  `workflow-scenario/009:89`, `010:125` (`supervision-scenarios.adoc`); more ADRs name the packages without a path.
- **L3-6 (info, checked by the leaf):** one register row carries a full sentence in its Item cell (`:500`).
- **L3-7 (info, checked by the leaf):** the CL-56 review-ingestion row names `automatic-review` as a `plan-marshall-mcp`
  package, which the (possibly lagging) local checkout of that repository does not list; by the register's own rule it
  would be `unowned`.

### Conformance to the Project's Own Rules

Documentation only: no code, test or dependency change. The standing rules the lane names (R01, R05, R07, R08, R19, R22)
were applied as far as the leaf could read them; the unchecked parts are the lane's self-review rounds and the review
bots' threads (the review gate re-read shows 0 unresolved threads and 0 body findings).

## Minors kept here (no deliverable)

L1-1 to L1-4, L2-1 to L2-7 and L3-2 to L3-7 stay in this record: the default plan profile keeps minors and infos here.
Two of them are the same repair as the major, so they travel with it if the operator names a fix: L3-2 (split the D5/D6/D7
row) and L3-3 (the repeated rows). L3-4 and L3-5 are documentation corrections of ADRs and are not owned by any plan.

## Metrics and Anomalies

- Lane harness `opencode`, model `deepseek-v4.1-flash/high`, effort `high`, executor `0.1.2268`; `total_tokens`,
  `plugin_version` and `sonar_open_new_issues` `unknown`.
- Review gate (`runbook_lane review-gate --pr-number 888`): 0 unresolved threads, 0 body findings, `merge_allowed: true`.
- The merge head moved by two commits after the last gate run (`#887`, `#885`); the lane merged them in (`89d2039e0`) and
  re-ran the gate at that head.

## Routing and Merge Behavior

PR #888 merged as `d0e36957f` through the merge queue. CodeRabbit raised one major and six minors, all answered and
resolved; Sourcery approved. The operator selected "merge on the spec's not-applicable" for the Sonar clause on 2026-12-13.

## Reconciliation Actions

- [x] queue row `PLAN-CL-01` → `shipped`; `pr` 888; `landing` `landings/PLAN-CL-01.md`;
  `plan_marshall_plan_id` `cl-01-index-truth-and-package-closures`.
- [x] inbox message archived; row and spec archived with `archive-plan`.
- [x] Open Defect recorded in `epic.md` (L3-1, with L3-4 and L3-5).
- [ ] no spec corrected: the layer-1 premises sit in a spec that has shipped.

## Follow-Ups

None staged. Open for the operator's word: a fix plan for L3-1 (rewrite the four Unowned rows against the staged specs and
the tree, with L3-2 and L3-3) and for the ADR corrections of L3-4 and L3-5, or a deliverable of an existing documentation
plan. PLAN-CL-72 and PLAN-CL-73 should read L2-3 before they write their own tails into the register.
