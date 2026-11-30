envelope_version=1
sender_type=plan
sender_id=rb-v2-224-work-package-owners-of-2026-11-28
epic=pm-mcp-core-m2-m4-v2
kind=landing
created=2026-11-30T08:31:55Z
revision=1
amended=2026-11-30T08:32:53Z

Revision 2 — one added residue item, the facts block and report otherwise unchanged.

```landing-facts
schema=landing-facts/1
plan_id=rb-v2-224-work-package-owners-of-2026-11-28
epic=pm-mcp-core-m2-m4-v2
pr=#676
merge_state=open
cleanup_owed=false
deliverables_total=5
deliverables_done=5
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2184
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:open
unresolved_review_threads=0
review_body_findings_total=2
review_body_findings_handled=2
sonar_open_new_issues=unknown
step.sonar-roundtrip.open_issue_rules=unknown
```

guard: none on this harness (unenforced)

# Landing report — PLAN-V2-224, the work-package owners of 2026-11-28

Standing rules: **r7**, rules R01, R05, R07, R08, R10, R19, R20 (R21 binds the orchestrator, not this plan).
Spec read: `spec_source: ledger_worktree`, no `spec_differ` marker. `executor-skew`: **match** (executor 0.1.2183, lane 0.1.2183 at start; executor 0.1.2184 at landing).
Pull request **#676** is open and unmerged at head `fb21c447`; **#674** was closed unmerged at the operator's word. `merge_state: open` — the Sonar condition is `undecidable` and cannot be cleared on a documents-only head (see § 9).

## 1. Deliverables

Every Done-when of this plan is a text condition, not a test, so its `order` is `none`; the base observation is the base tree `074a62a6`, read before the first edit, and every clause was re-read at the head. Five of five deliverables are met as written (self-review round 3, clean).

- **D1 — the findings write seam** (`remediation-units.adoc`, `phase-sub-workflows.adoc`, `README.adoc`). Met, `order: none`. `rule_id`, `evidence_ref` and `decision.blocks` matched nothing under `doc/plans` at the base and match `remediation-units.adoc:20` and `:35` after; task 7 of `phase-sub-workflows.adoc:21` and the `Left out` of `remediation-units.adoc:22` name the same owner pair. Commits `27d01ed3`, refined by `37dd3fa0`, `3223f8eb`, `e7684e78` (the last two completing the watch dispositions after the self-review found them short).
- **D2 — the finalize ownerships** (`finalize-pipeline-and-merge.adoc`, `README.adoc`). Met, `order: none`. `land-message` and `domain-detect` matched nothing at the base and match `finalize-pipeline-and-merge.adoc:17`, `:23`, `:24`, `:38` after, which carry the probe sentence and tasks 9 and 10. Commit `2ee44f6b`, refined by `3223f8eb`.
- **D3 — the CI contract at the act and the CI-wait record** (`ci-contract-finalize-operations.adoc`, `stall-clocks-and-overdue-waits.adoc`, `process-and-overview.adoc`, `plan-and-epic-control.adoc`, `finalize-pipeline-and-merge.adoc`, `README.adoc`). Met, `order: none`. The six CI-wait lines and the one `which package builds the CI operation` line are gone; tasks 4 and 5 exist; the four Depends cells and the Deliverable cell name the package. Commit `b5f7ee43`, refined by `37dd3fa0`.
- **D4 — the evidence class and the two owner-less watch items** (`initial-lane-router.adoc`, `lesson-lifecycle.adoc`, `start-from-clients.adoc`, `README.adoc`). Met, `order: none`. `PHASE-68` matched nothing at the base and matches `initial-lane-router.adoc:35` after; `named by no package` is gone from `start-from-clients.adoc:37`; the ask-at-refine answer is applied in both lesson files. Commit `50908761`, refined by `3223f8eb`, `adcd1d8c`.
- **D5 — the two specification statements** (`store-schemas/14-plan-instance-waivers-questions.adoc`, `store-schemas/02-workflow-state-store.adoc`). Met, `order: none`. `read from git` matched nothing at the base and matches `02-workflow-state-store.adoc:129` once after; `14:57` states the server channel is `server`; the schema block is byte-stable and the `handed_back` row unchanged. Commit `2c51c129`, refined by `3223f8eb`, `adcd1d8c`, `fb21c447`.

Every link and anchor the diff adds resolves (each verifier id read in its target file). No leftover tool-call markup in any changed file. `git diff --name-only origin/main` lists 13 `.adoc` files only.

Per-head test runs (whole tree, through the build seam): `37dd3fa0` quality-gate in-process 13 126 tests green (940 s) plus `module-tests` (1113 s) and `test-compile` (5 s); `adcd1d8c` quality-gate in-process 13 134 tests green (920 s) plus `module-tests` (896 s) and `test-compile` (37 s); `fb21c447` quality-gate in-process 13 134 tests green (896 s). GitHub created no check runs for `fb21c447` (the workflow's path filter skips a documentation-only push); the last CI run on the branch, at `adcd1d8c`, was green with 18 checks and 0 failing.

## 2. Personas and skills

Documenter persona (`plan-marshall:persona-documenter`) for every deliverable, as their `Persona:` lines declare. Domain skills loaded for all five: `pm-documents:ref-asciidoc` and (D5) `pm-documents:ref-documentation`; every package file was validated with `asciidoc validate` and every changed file checked for tool-call markup. `persona-code-reviewer` was loaded as a standard for the three self-review rounds and for triaging every PR comment. No skill added for surface drift: no module outside the spec's Expected Surface was touched.

## 3. Hypotheses

- **The CI-wait record lands in the workflow state store of `pm-core` — confirmed.** `store-schemas/02-workflow-state-store.adoc:16` names the store's "composite wait facts"; `pm-core/.../store/WorkflowStatus.java` carries no wait member yet, so the record is new work there.
- **The finalize states call further CI operations no package builds — confirmed.** `state-catalogue/05-git-commit-and-push.adoc:134` names `ci.pr-find`; `06-setup-epic-other.adoc:356` and `04-plan-finalize-terminal.adoc:180` name `ci.pr-create`; `08-remediation-units.adoc:207` names `ci.watch-checks`.
- **One sentence states the merged-by-someone-else record without changing the row of `:96-98` — confirmed.** The `handed_back` row is untouched; the new sentence sits under the table.

## 4. Findings

Self-review, three rounds. Round 1: PHASE-33 was to be deleted without a named test and two remainder descriptions dropped guard clauses; four surfacer-anchored watch items had no outcome; `start-from-clients` kept a stale enumeration; PHASE-116/126 had no outcome; one link was file-only; the `store-schemas/02` sentence was ambiguous. Fixed in `3223f8eb`. Round 2: `PM-WATCH-STORE-57` and `PM-WATCH-PHASE-12` had no outcome under the reading the correction adopted. Fixed in `e7684e78`. Round 3: **clean** — R1 closed, every Done-when and every (a)–(d) met as written. Informational, no action: the `Where` line states the CI-wait record's store where the spec kept a HYPOTHESIS (defensible by `02:16`); tasks 9/10 restate specification rows (the deliverables dictated it); STORE-19 states no test (the package derives one).

PR comments. On **#674**: four CodeRabbit inline findings, all Minor — the lesson test's return-to-`active` clause contradicted `upstream_pending`; the PHASE-33 deletion needed its inbound references; the merge commit's selection rule was missing; the `server` channel looked unsupported. All handled: the first three fixed in `adcd1d8c`, the fourth disposed by the merge of `origin/main` (PLAN-V2-209's `plan-overrides.schema.json` now lists `server` and `PlanOverrides.Channel` declares `SERVER`). Every thread replied to and resolved. On **#676**: two inline findings — the README Depends edge to the CI-wait record (Major) and the landing-commit rule's missing fallback (Minor). The first is answered as the operator's staged decision (D3(c) fixes that Depends cell word for word; re-scheduling belongs to the operator), the second fixed in `fb21c447`. Both threads replied to and resolved; `review-gate` reports `merge_allowed: true, all_handled`, unresolved threads 0, body findings 2/2 handled.

## 5. Reviewers

| Reviewer | Role | Result | Heads reviewed | History |
|---|---|---|---|---|
| coderabbit | required, `quota_limited: true`, `review_complete_after_handling: true` | reviewed | `e7684e78` (#674), `adcd1d8c` (#676) | triggered at 19:37Z on #674, refused on quota ("Review limit reached"); re-triggered at 22:23Z after the mandated 90-minute wait, review delivered at 22:29Z; re-triggered on #676, reviewed at 07:39Z. Its four findings on #674 and two on #676 are all handled; the reviewer's summary carries `kind=reviewed` naming the head it covered, so the done exemption holds for the later heads |
| sourcery | optional, `quota_limited: true` | refused (quota) | — | triggered at 19:37Z on #674 and on #676; refused both times ("review budget of 250,000 diff characters"); optional, never gated |

## 6. Operator questions

1. Owner question of deliverable 4(b): "is `lesson-lifecycle` the owner of PM-WATCH-STORE-19 and PM-WATCH-CLI-4?" — options "Yes, both (Recommended)", "Yes, STORE-19 only", "Yes, CLI-4 only", "No, neither"; **selected "Yes, both"** (applied in `50908761`).
2. "PR #674 … two merge-gate conditions cannot be met: coderabbit refused on quota (no review on record), Sonar undecidable" — options "Run the quota procedure first (Recommended)", "Stop now and hand the PR back open", "Arrange a Sonar analysis, then run the quota procedure"; **selected "Run the quota procedure first"**.
3. Asked again after the free text "try now" (applied as a retry of the read, which stayed `undecidable`): same three options plus "Close #674 and open a new PR from the branch" — **selected "Close #674 and open a new PR from the branch"** (#674 closed, #676 opened).
4. Asked again on #676 with three options ("Stop and hand #676 back open (Recommended)", "Arrange a Sonar analysis, then I resume", "Merge notwithstanding the undecidable Sonar read"); the tool recorded **"Arrange a Sonar analysis, then I resume"**, and the typed text **"1, but report sonar issue to the inbox: /home/oliver/git/plan-marshall/.plan/orchestrator/live-blockers/inbox"**. The digit names option 1, so this run stopped and handed the PR back open, and filed the finding to that inbox: `/home/oliver/git/plan-marshall/.plan/orchestrator/live-blockers/inbox/rb-v2-224-work-package-owners-of-2026-11-28-001.md`.

Free-text operator messages, listed separately: "try now"; "re-create pr"; the "1, but report …" line above. The first two were not treated as selections and changed nothing but the permitted retry of the Sonar read.

## 7. Rule check

`guard: none on this harness (unenforced)` — the resolve result reported no tool-call guard for this harness, so nothing was enforced and no guard-log line exists for the run. The run's own rule check, by its own actions:

- **Shell file reads (rule: read with the file tools).** Early in the run I read files with shell `sed`/`grep` several times (the specification and package files while confirming the hypotheses) before switching to the Read and Grep tools. Those breaks are mine and are reported, not hidden. Later shell reads: `ls` of the live-blockers inbox and `grep`/`find` over its archive, all made to follow the operator's directive to report the Sonar issue there — they read outside the repository root, which the Stay-inside rule forbids except by the operator's direction.
- **One mistyped executor call** (`python3 .plan/execute-wait-script.py …`) failed with a missing file; it was corrected to `.plan/execute-script.py` at once and changed nothing.
- Everything else: every script through the executor in the relative form, every build through the resolved `build` map with the default routing (one `--execution-mode in_process` after the daemon's bound expiry, recorded), every CI action through `ci`; no `gh`, no `git grep`, no `sleep`, no `python3 -c`; all edits inside the worktree; `.plan/temp/` used for the progress file, the link report and this landing.
- `spec_source`: `ledger_worktree`, no `spec_differ`. `executor-skew`: `match`.

## 8. Build server

Setup preflight `ready` (project enrolled). Mechanisms: `daemon_longpoll` for `module-tests` (`58eb0bd2…`, 1113 s; `6dda3d91…`, 896 s), `test-compile` (`78969bc6…`, 5 s; `e46011ac…`, 37 s); `in_process_fallback` for the three `quality-gate` runs, one of them a fallback after a bound expiry. One bound expiry: `verify` at head `37dd3fa0` returned `timeout` with `timeout_used_seconds: 1190`, `timeout_source: learned`; recorded and replaced by the in-process gate, never re-submitted at the same bound. No `killed` job. No `degraded` result reported by any build. No `runtime_stamp_reason` was carried at landing time.

## 9. Residue

- **The Sonar condition is a permanent blocker for this plan.** `read_open_issues` answers `undecidable` / `analysis_revision_unavailable` on every head, because CI never runs `sonar-build` for a documentation-only change and the plan may not change code. Four reads (three before #674's close, one after) gave the same answer. Filed to the live-blockers inbox as described in § 6.
- **#676 stays open, unmerged,** head `fb21c447`, with the review cycle complete, the build gate green and the branch pushed. No worktree cleanup was done: cleanup follows a merge, and the branch is the product of the stopped run.
- **#674 was closed unmerged** at the operator's word; its review record does not carry to #676.
- **The landing carries `sonar_open_new_issues=unknown`** — a failed read, never `0`. `deliverables_done` is 5 of 5; the plan is complete as written and blocked only at the gate.
- **`inbox landing-check` reports this landing `complete: false`, missing `total_tokens`, `plugin_version` and `sonar_open_new_issues`.** The first two are the documented contract collision of every runbook-lane landing (the lane writes an honest `unknown` at keys the check treats as required); the third follows from § 8's rule that an `undecidable` read writes `unknown` at both Sonar keys, which the check also rejects. Content is complete; the check's three keys are the residue to decide on the landing contract, not a producer gap.
- **A pending decision owes the epic's next move:** whether to re-run the lane once the Sonar blocker has an answer, or to merge #676 on the operator's explicit selection.
