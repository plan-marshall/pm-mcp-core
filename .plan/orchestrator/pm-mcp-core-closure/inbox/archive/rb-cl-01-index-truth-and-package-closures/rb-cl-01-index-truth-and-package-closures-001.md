envelope_version=1
sender_type=plan
sender_id=rb-cl-01-index-truth-and-package-closures
epic=pm-mcp-core-closure
kind=landing
created=2026-12-13T10:49:40Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-01-index-truth-and-package-closures
epic=pm-mcp-core-closure
pr=#888
merge_state=merged
cleanup_owed=false
deliverables_total=3
deliverables_done=3
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2268
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=unknown
step.sonar-roundtrip.open_issue_rules=unknown
```

# Landing — PLAN-CL-01 index truth and package closures

Standing rules: s2, R01, R05, R07, R08, R19, R22 (read in full at the start; the revision is s2 of 2026-12-11).

Merged through the merge queue as `d0e36957f29a7faaa9ae9ade906e82d389fe22a2` (#888), after the base branch moved by two commits, which were merged in (`89d2039e0`) and the gate re-run at that head. The worktree is removed, the branch pruned locally and remotely, and `main` fast-forwarded to the merge commit. `cleanup_owed=false`: the D1 evidence used no base worktree, so there is none to remove.

## Deliverables

Per Done-when: the verdict, the test, the order, the failing run the order names, and the commit. The plan writes no test and no Java (R10 and R20 do not apply), so `none` is the only order available to any clause — recorded here so the word is never read as a fail-first claim.

| Deliverable | Done-when | Verdict | Test | Order | Commit |
|---|---|---|---|---|---|
| The plan-level re-read clause | Re-read at the head of `main`, drop what a merge settled, name the commit | met | — | `none` | the re-read was at `origin/main` `5893ee879`; the staging read `d9f4aa11` is 38 commits back, and in that window `#879` deleted `self-review-submission-shape`'s file and `#868` flipped `epic-surface-and-ended-acts` — both already expected by the spec, so nothing was dropped |
| D1 | Both rows `done` without a link, both files gone, each task named with class and test, every owed line of the two files a register entry, the Traceability lines exist | met | — | `none` | `d0e2af5c8` (rows, deletions, per-task class and test, the two link repairs); register rows added across `d0e2af5c8`…`7101f4abd` |
| D2 | No `doc/plans/` document says the self-review results per constraint, non-goal and decision; both blocked-tail sections name a recipient; every changed `Relies on` cell carries its evidence in the PR body; every link resolves | met | — | `none` | `d0e2af5c8`; the six cells' evidence is the PR body's "Evidence for each changed `Depends on` cell" section; nothing was found missing in `doc/Traceability.adoc` |
| D3 | The register exists, every item has a recipient or `unowned`, the index links it, no owed-outside item of a staged spec of the three epics is missing, the grilling and routing items are present, no `not_in_plan` line, no `CL-70`…`74` tail, every line a prior landing named is present | met | — | `none` | `d0e2af5c8` (created), `869e2e67a`, `4abea3020`, `d1a294e11`, `7101f4abd` (the review rounds' completions); 187 rows in seven tables |
| Plan-level Build clause | `verify -Ppre-commit`, `verify -Pcoverage`, `verify -Pintegration-tests -pl pm-core -am` green | **not met as written** | — | `none` | the lane runs the canonicals the project resolves, not the project's profile invocations: `quality-gate` (`verify`) at `d0e2af5c8`, `4abea3020`, `eabca52a9`, `7101f4abd`, `89d2039e0`, each 11,877 passed / 3 failed / 28 skipped; the three are `pm-provider-git`'s JGit signing tests (`UnsupportedSigningFormatException`, host `gpg.format=ssh`), a module the diff does not touch, identical at every head, unchanged by an empty `GIT_CONFIG_GLOBAL`; CI's required checks pass on every head and `test-compile` is green at every head |
| Plan-level Sonar clause | Not applicable; the landing states `sonar: skipped (no code)` | met by the operator's decision | — | `none` | the read is `undecidable` / `analysis_revision_unavailable` at every head and retry, because `sonar-build` is skipped; `sonar-gate` answers `merge_allowed: false`; the operator selected "merge on the spec's not-applicable" on 2026-12-13 |

`deliverables_done=3` counts the three deliverables, whose every Done-when is met. The two plan-level clauses are reported separately: Build is **not met as written** and its cause is environmental and pre-existing.

The per-head test runs: `quality-gate` at `d0e2af5c8`, `4abea3020`, `eabca52a9`, `7101f4abd`, `89d2039e0`; `test-compile` at `d0e2af5c8`, `4abea3020`, `eabca52a9`, `7101f4abd`, `89d2039e0` (`maven-2026-12-13-090537`, `-093930`, `-094819` and the later logs).

## Personas and skills

- Persona `documenter` (`plan-marshall:persona-documenter`) applied to all three deliverables, as the spec's `Persona:` line names it.
- Domain skills per deliverable: `pm-documents:ref-asciidoc` and `pm-documents:ref-documentation`, as the spec's `Skills:` lines name them; both were loaded as standards.
- `skills: none named` does not apply — the spec names two per deliverable.
- No skill was added for surface drift.

## Hypotheses

- `question-continuation` → `client-profile-measured-values` — **stale, confirmed**. `doc/plans/question-continuation.adoc:28` leaves the measured values out and names that package as their owner; its open tasks 3 (line 21), 5 (line 23) and 6 (line 24) name no measured value. The edge is removed.
- `chat-narrative` → `re-planning` — **missing, confirmed**. `doc/plans/chat-narrative.adoc:19-20` names the re-planning record and the apply path of a chat revision, which are `re-planning`'s tasks 1 and 5 (`doc/plans/re-planning.adoc:15,19`). The edge is added.
- `epic-decomposition` / `epic-review` → `epic-surface-and-ended-acts` — **refuted as an edge to add**. Both consume the staging-time surface check (`epic-decomposition.adoc:16`, `epic-review.adoc:17`), but the package is `done` and the index names no done package in a `Depends on` cell (R01, R08); the cells are left with that reason, which the PR body also carries.

## Findings

Self-review (three rounds, `persona-code-reviewer`), then the PR's review bots:

- self-review round 1: F1 blocker (the register's harvest missed the staged specs that write `- Owed outside:` without bold — 27 rows added), F2 (D5 missing, waits backwards), F3 (the subreaper, PLAN-V2-23, PLAN-V2-52 and the `ask_user` drift absent), F4 (an intro promising a section that did not exist), F5 (the `change-map` cell re-asserting a stale edge), F6 (two tasks missing from a `Blocked outside`), F9 (an imprecise fixture pointer) — all fixed in `869e2e67a`; F7, F10, F11, F12, F13 dispositioned.
- self-review round 2: the `roadmap.adoc:615` documentation item missing (F1), the `PLAN-V2-52` row's waiting package and source, the `review-requirement` row's waiter, the intro claim, three repeated items, nested bold — fixed in `4abea3020`.
- self-review round 3: `self-review: clear`, with two conditions — the gate recorded as **not green** (done here and in the PR body) and the launch-prompt wiring added (`7101f4abd`).
- coderabbit: one major and six minor inline findings on `eabca52a9`, plus one follow-up on `7101f4abd`'s reliability row. All eight are `finding: coderabbit <section> <id> — d1a294e11` or `— 7101f4abd` in the progress file; every thread was answered with its commit and resolved. The major (closing `supervision-scenarios` against ADR `workflow-scenario/007`) was answered by recording the operator's 2026-12-11 decision in the ADR as a `Superseded in part` consequence.
- sourcery (optional): reviewed `eabca52a9`, then approved `d1a294e11`; "they look great", no findings.
- The one finding I did not take as stated: CodeRabbit's citation of `plans/archive/PLAN-V2-52-client-profile-renderer.md:45` — that archive is not in this checkout, so the row cites the landing `#851` instead, which I read.

## Reviewers

| Reviewer | Required | Reviewed | Head | History |
|---|---|---|---|---|
| coderabbit | yes (`quota_limited`, `review_complete_after_handling`) | yes | `eabca52a9`, marker-bearing summary (`final_review_risk_coverage`, `kind=reviewed`), all findings handled | triggered once at setup; reviewed 9 min later; then rate-limited ("review limit reached", next in 45 min), so it saw neither `7101f4abd` nor the merge head — covered by the `review_complete_after_handling` exemption, which `review-gate` enforces |
| sourcery | optional | yes (approved) | `d1a294e11` | triggered once at setup; reviewed `eabca52a9`, approved `d1a294e11` |

`review-gate` on the merge head: `merge_allowed: true`, 0 unresolved review threads, 0 review-body findings.

## Operator questions

1. "PR #888 … two gate conditions cannot be met by this run … How should the run proceed?" — options: "Obtain the analysis, then merge (Recommended)"; "Merge on the spec's not-applicable"; "Stop; leave the PR open". **Selected: "Merge on the spec's not-applicable".** No free-text message was received.

## Rule check

`guard: none on this harness (unenforced)` — the resolve result reports `guard: none`, so nothing was enforced by a hook and "all kept" is not claimed.

Counted by the run's own actions, not by a guard log:

- **Two shell-rule breaks of my own.** (1) One call carried a `;` separator: `python3 .plan/execute-scripts.py 2>/dev/null; python3 .plan/execute-script.py …` — the first command was a typo and printed nothing; the second was the intended `ci pr prepare-body`. (2) One `pr edit` call was made against the `pr-create` body slot, so it changed only the title; the body was then prepared `--for edit` and updated correctly. No repository file was written outside the worktree at any point.
- Every build ran through the resolved `build` commands from the main checkout against the worktree, with the default routing; the setup preflight and every build reported `in_process_fallback` (`build_server: down`, `reason: unreachable`). No build was backgrounded and no CI CLI was called directly; every CI action went through `plan-marshall:tools-integration-ci:ci`.
- Six `ci` calls used a flag in the wrong position and were refused with the verb's own guidance (`misplaced_router_flag`); each was re-issued in the right form. No workaround was attempted.
- The spec read: `spec_source=ledger_worktree`, and no `spec_differ` marker — the ledger worktree's copy was the one read, and the main checkout's copy was not reported as differing.
- `executor-skew`: `match`, executor 0.1.2266 and lane 0.1.2266 at the start; `resolve` later reported `executor_version: 0.1.2268`, which is the version of the worktree's own executor slot.
- No test assertion was removed or relaxed (no Java and no test is touched); the only test-shaped text removed is the *planned* Done-When clause of `phase-sub-workflows`, which the spec asks to remove.
- `.plan/` writes: the progress file, the landing, the `ci` body slots the `prepare-*` verbs returned, and one `.plan/temp/empty-gitconfig` used for one diagnostic build. No file under `.plan/orchestrator/` was written or edited.
- No session budget, step or gate was skipped for the reason "budget" or "context".

## Build server

- Setup preflight on the worktree: `down`, `reason: unreachable` (registered, but the daemon did not answer).
- Every build resolved `requested=auto, resolved=in_process, reason=unreachable, mechanism=in_process_fallback, serialization=directory-only`. Builds: seven (`quality-gate` five times, `test-compile` twice, plus one diagnostic `quality-gate` with an empty `GIT_CONFIG_GLOBAL`); mechanisms: seven `in_process_fallback`, zero `daemon_longpoll`. No fallback beyond the routing's own (`degraded` never occurred), no launch-fault retry, no `killed` job.
- `runtime_stamp_reason` was not reported; `plugin_version` is `unknown` in the facts because `resolve` reports it so.

## Residue

- `epic-surface-and-ended-acts` reads `done` yet keeps a live link and a package file — another package's closure (PLAN-CL-07), which R08 forbids this plan from removing.
- `PLAN-AR-14` is the one staged spec of the three epics with no owed-outside statement; a mechanical harvest cannot see it.
- The `depends_on_config` documentation issue #71 and the `roadmap.adoc:615` text stay owed in the documentation repository, in the register.
- The three `pm-provider-git` failures stay red on this host and green in CI; they are the host's `gpg.format=ssh` and are recorded, not carried.
