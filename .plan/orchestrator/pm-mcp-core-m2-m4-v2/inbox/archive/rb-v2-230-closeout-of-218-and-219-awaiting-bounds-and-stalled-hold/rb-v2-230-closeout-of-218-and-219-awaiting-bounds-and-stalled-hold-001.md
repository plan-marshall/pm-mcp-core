envelope_version=1
sender_type=plan
sender_id=rb-v2-230-closeout-of-218-and-219-awaiting-bounds-and-stalled-hold
epic=pm-mcp-core-m2-m4-v2
kind=landing
created=2026-12-03T19:46:33Z

```landing-facts
schema=landing-facts/1
plan_id=rb-v2-230-closeout-of-218-and-219-awaiting-bounds-and-stalled-hold
epic=pm-mcp-core-m2-m4-v2
pr=#718
merge_state=merged
cleanup_owed=false
deliverables_total=3
deliverables_done=2
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2235
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

guard: none on this harness (unenforced)

# Landing - PLAN-V2-230 (runbook lane)

Merged as #718, merge commit `5a526202955d952a76fc9469bce33350089e34ef`. Branch removed, worktree removed,
`main` switched and pulled to the merge commit.

## 1. Deliverables

**D1 - the check inspects every row, and its tests can fail (`pm-core`, `core.spi`). Not fully met.**

- Done-when "The spare-row tests of 1(a) fail before the loop, pass after" - `test-first`, met at the head: written
  against the unfixed tree (`0212b36d`), four failures (the three spare-row tests plus the row-order test), log
  `c3571e324a704fe198f020779bea8afc`; green after the loop, log `736c2df7968b44e7941a84c0f6a890d3` (26 tests). Test:
  `AwaitingBoundsCheckTest` (spare rows, matched control, row order, shared row, mutant pins) and
  `AwaitingBoundsBuilderContractTest`. Commit `0c50eda9`.
- Done-when "The spare-row tests of 1(a) fail at `e58c761a` ..." - **not evidenced**, as the operator directed (see
  section 6). The detached base tree could not be bootstrapped: `worktree-create --detach --base e58c761a` answered
  `executor_in_worktree: absent` ("generation exited 0 but wrote nothing new") twice; the tree was removed with
  `git worktree remove` and no base run was made. Head-level test-first evidence exists (above), but the clause reads
  "fails at `e58c761a`" and is not shown.
- Done-when "The pins of 1(b) to 1(d) are each failed by their own scratch mutation, reported by log id" -
  `mutation-after`, met. Each mutant was applied to the committed tree, run, and reverted (status clean after each):
  `inspectedGroups` guard removed `aae7dcb8cfcd47238f45c3092977f1c2`; `stallWatched` anyMatch→allMatch
  `422770073cb040b8aa179924c7be50d2`; `unnamed` anyMatch→allMatch `257ba2467c90424c96c94e93d736e3ad`;
  `HOLDER_LEASE.requiresName()`→true `a9b669ff0d674acc992907c2f504ba83`; `.hold(...)` removed from the contract
  builder `cc832168333c4e84bfbe68bc41d723db`; `requireNonNull(awaitedEvents)` removed
  `715bde0e84804516bac7542a3046938e`; `requireNonNull(bounds)` removed `ff7b87bfd1d74de2a1b98e70400252e2`;
  `requireNonNull(atBound)` removed `3a7cc569889d4b7288b8a9371737927f`; check `requireNonNull(registry)` removed
  `7e361047c9ce4ea69c5e7a8bcb518e68`; `requireNonNull(table)` removed `263b47b0058d46ba9aeb2a3bc316dd9d`;
  `requireNonNull(groupByPrimitiveId)` removed `1fdd05a24a114c9cb4e0f7e823376a3d`.
- Done-when "No schema, stored format, dependency, POM or log message changes; production changes are the loop and
  Javadoc only; no stray markup" - `none`, met: the production diff is the loop in `AwaitingBoundsCheck` plus Javadoc
  in `AwaitingBoundsCheck`, `AwaitingBounds`, `package-info` and `CorrelationIds`; `git diff --check` clean.
- Commit `0c50eda9`, review fixes in `aedc6efd`, `02751301`, `04ba49ae`, `45e3b8be`, `0ae2f1cb`.

**D2 - the texts say one thing. Met.**

- Spare row and obligation: ADR `core-spi/019` and `pm-core/doc/developer/core-spi.adoc` say every row is checked and
  a well-formed spare row is no violation; the obligation is the assembly's registry test, and PM-WATCH-DSL-49 says the
  same; the guide's example is the test form with the "may also run at startup" sentence; `package-info.java:37` names
  `AwaitingBound`; the guide says the name is free text. The timeouts sentence was read and left untouched.
- `transaction_id`: quoted before the fix from `state-catalogue/01` (hold bullet), `store-schemas/12` (stall
  paragraph), `AuditEvent.planStalled`, `CorrelationIds`, `runtime-start.adoc` and `core-service.adoc`, and after it
  each says the hold's id is the scope's last transition, the record's is its own audit-log id, the hold's
  `job_id`/`queue_task_id`/`generation_id` are the record's details of the same names and its `transaction_id` is not
  written. ADR `runtime-start/018` decision 2, consequence on the ids, decision 4, alternative 4 and the stale package
  reference carry the stamp "(amended 2026-12-03 by PLAN-V2-230)".
- Greps: `awaiting-bounds` and "bound table is another plan" each one line at `e58c761a`, zero after; the stall
  package's task 1 and Tests bullet no longer say the hold `stalled` carries `awaited`.
- Commit `6e17bcaa`, review fixes in `aedc6efd`, `02751301`.

**D3 - the test evidence of PLAN-V2-219. Met.**

- The eleven `"plan.finalize"` / `"finalize.settle"` lines are gone from the three named test classes (drawn from
  `RuntimeGenerators.words()` and `Generators.letterStrings`; `execute.review` stays a commented fixture).
- `AuditEventTest.planStalled` is named "the record's own side only ... which no detector does until PLAN-V2-221";
  `shouldKeepOneRecordPerEpisodeAcrossCallPaths` says its first half guards a future episode key, names
  `WorkflowEngine#finish()`, and (after review) says the key moves only when the clock returns a new instant.
- Order `none`: no failing run is claimed; green at log `92fa897745614955b1c6f31f0e3167b6` (108 tests).
- Commit `79bcfed0`, review fix in `04ba49ae`, `45e3b8be`.

Per-head test runs at pushed heads: `package` at `04ba49ae` (log `2dc8d8731ec74b189b8cfc3805120b37`, 13,570 tests,
`pm-core` [2/11] and `pm-runtime` [11/11]) and `02751301` (`4aa4329f60774c42bc76b21ac2544f93`); from `9947c506` on,
each head's whole-reactor suites ran inside the two verify-lifecycle builds recorded below.

## 2. Personas and skills

- `persona-implementer` for D1, `persona-documenter` for D2, `persona-module-tester` for D3; `persona-code-reviewer`
  for all three self-review rounds and for triaging the PR comments.
- Skills read before work (R20): `pm-dev-java:java-core` (+ `java-core-patterns`), `pm-dev-java:junit-core`
  (+ `testing-junit-core`), `pm-dev-java:javadoc` (+ `javadoc-core`), `pm-dev-java-cui:cui-testing`
  (+ `test-generator-framework`), `pm-documents:ref-asciidoc` (+ `asciidoc-formatting`).
- Standing rules read completely at revision **r7**; the rules that bind this plan are **R02, R05, R06, R08, R10,
  R13, R18, R19, R20** (R21 binds the orchestrator, not this plan).
- No skill was added for surface drift: every changed file is inside the spec's Expected Surface.

## 3. Hypotheses

- "No persisted write changes the call stack without moving `updatedAt`" - **confirmed**:
  `WorkflowEngine.java:2045-2048` (`finish()` writes `callStack(stack.toStore())` and `updatedAt(clock.now())` in one
  builder); the intermediate builders at `WorkflowEngine.java:1462-1469` (`enter`) and `:2018-2022`
  (`returnFromFrame`) are followed by `finish()`. The same-instant case is explicitly not excluded (CodeRabbit
  finding, fixed in the comment).
- "A call-site id drawn from `RuntimeGenerators.words()` is accepted by `CallFrame` without a grammar" - **confirmed**:
  `WorkflowStatus.CallFrame` requires non-blank text only (`WorkflowStatus.java:232-243`).

## 4. Findings

Self-review (general sub-agent, `persona-code-reviewer` as a standard, section 1 rules handed over verbatim):

- Round 1: 13 findings. Fixed: ADR 019's throw clause did not name the table invariant; the store-schemas sentence
  contradicted itself on `transaction_id`; the package text said "a registry" only; a duplicated name sentence; the
  guide's test-class description; a test group named after the mutation study. Observations (no edit): the defensive
  `orElseThrow`, the generated draws' collision odds, the commit count, the stamp placement. Missing record: the three
  `AwaitingBounds` guard mutation log ids (they had been run) - added to the record.
- Round 2: 2 findings. Fixed: the pushed head had no gate canonical nor module-tests (both run at `04ba49ae`); the
  renamed group omitted the holder-lease pin.
- Round 3: **nothing open**.
- Fixes: `aedc6efd`, `04ba49ae`.

PR review (CodeRabbit, required):

- inline 1 (plan task 1 said the record populates no ids) - fixed `02751301`, answered and resolved.
- inline 2 (ADR 018 decision 2's status condition covered `transaction_id`) - fixed `02751301`, answered and resolved.
- nitpick 1 (the row-order test would pass on a reversed order) - fixed `02751301` (the used row now yields
  `EVENT_OUTSIDE_ROW`, asserted first).
- inline 3 (the episode-key comment claimed a guarantee the clock does not state) - fixed `45e3b8be`, answered and
  resolved.
- inline 4 (the class Javadoc described the assembly's registry test as current behaviour) - fixed `0ae2f1cb`,
  answered and resolved.
- `review-gate` at the merge head `bd04254e`: `merge_allowed: true`, `all_handled`, 0 unresolved threads, 0 body
  findings.

CI: one infrastructure failure (`build / quarkus-alignment`, HTTP 429 fetching the Quarkus BOM from Maven Central,
"could not determine alignment") on run `47114157508`; the run was re-run and came back green on the same head.

## 5. Reviewers

- **coderabbit** (required, quota-limited, `review_complete_after_handling`): refused on quota at
  `2026-12-03T13:17:47Z` on `e3d36b90` ("next included review in 38 minutes"); per the quota policy the trigger was
  re-posted no sooner than 90 minutes after the refusal, at `14:51Z`; the review landed at `14:57Z` on `e3d36b90`
  (COMMENTED, marker `kind=reviewed`, `sourceCommitId = coveredCommitId = e3d36b90`). It then reviewed `9947c506` and
  `5705625e` (both markers name the reviewed head) and auto-reviewed `45e3b8be`/`0ae2f1cb`. Every finding was fixed,
  answered and resolved; no re-trigger was needed for the later heads.
- **sourcery** (optional): refused at `2026-12-03T13:17:55Z` with its own budget ("250,000 diff characters for the
  last 7 days", next request in 1 day 4 hours). Optional, so silence does not gate; recorded here.

## 6. Operator questions

1. "PLAN-V2-230 cannot start: the project's generated executor (.plan/execute-script.py) carries MARSHALL_VERSION
   0.1.2216, while the runbook-lane text loaded for this run is 0.1.2228 ... How should I proceed?" - options:
   "Regenerate the executor now (Recommended)" / "Stop here, blocked". Answered with free text: **"is regenerated"**
   (not a listed option; read as the regeneration path). `generate_executor preflight` then reported
   `executor_version: 0.1.2228` and `executor-skew` answered `match`. Recorded as free text, not as a selection.
2. "PLAN-V2-230 D1's Done-when asks that the spare-row tests fail at `e58c761a`. The sanctioned detached base worktree
   cannot carry its own executor here ... How should the run proceed?" - options: "Continue, report the clause as not
   evidenced" / "Stop, blocked on the base tree" / "Authorise head-level mutation-after evidence". Selected:
   **"Continue, report the clause as not evidenced"**.

No other operator message was exchanged.

## 7. Rule check

- Guard: **none on this harness (unenforced)** - OpenCode exposes no pre-tool-use hook and `resolve` reported
  `guard: none`; `.plan/temp/guard.log` does not exist, so nothing is claimed from it.
- The run's own deviations:
  - Three shell `ls -la` calls (base-tree layout inspection, and `.plan/local` / main-checkout listing). The Shell rule
    says files are listed with the file tools; these were directory listings at diagnosis time. Counted, not defended.
  - Two `git ls-files` calls (checking whether `.plan/execute-script.py` and `.plan/marshal.json` are tracked). A git
    query, not a file read, but it is a listing-shaped call and is recorded.
  - The pre-enqueue repeat of section 7 was shortened once: the last base advance (#722) carried **only**
    `.plan/orchestrator` ledger paths, so the merge was made and one full `verify` was run at the merged head
    (`bd04254e`, log `8e0806a864624c9ca50313d2483db7f5`) instead of another quality-gate + module-tests + verify
    cycle. The gate at `0ae2f1cb` and the ledger-only merge diff are recorded; the merge queue re-tested the result.
- Kept: one command per shell call, no pipes/`&&`/loops/heredocs; no `gh`/`glab`; every script through the executor;
  every build through the resolved canonical; every CI action through `ci`; no `git grep`; no `sleep`; no
  `git stash`/`restore`/`checkout --`/`rebase`/force-push; edits only in the worktree; `.plan` writes only under
  `.plan/temp/` and the two `prepare-*` body slots; no file under `.plan/orchestrator/` edited by this run; nothing
  outside the repository read except the build logs and the installed skill/plugin text the lane itself names.
- Executor skew: `executor-skew` at session start answered **skew** (0.1.2216 vs 0.1.2228), was reported and the
  operator's answer acted on; after regeneration it answered **match**. Recorded here per §8.
- Spec read: `spec_source = ledger_worktree`, no `spec_differ` marker.
- Builds: all routed to the daemon (`mechanism = daemon_longpoll`), no fallback, no launch-fault retry, no `killed` job.
- No base worktree exists at the end (`cleanup_owed = false`); the base tree was removed before the evidence decision.

## 8. Build server

- Setup preflight for the worktree: **ready** (registered). `build-routing`: `executor_in_worktree: present`,
  `execution_mode: auto`.
- Every build ran `daemon_longpoll`; none fell back in-process, none was retried for a launch fault, none was killed.
  Machine-global queue waits (other plans' jobs ahead) are recorded in the progress file: 494 s, 1506 s, 300 s, 392 s,
  212 s, 10 s and the CI-side waits; the daemon's own bounds were never hit.
- Builds at the final line of heads: `0ae2f1cb` - quality gate `4ee22da53418491d8f40def35908e5d2` (1028 s, no file
  rewritten) and full `verify` `14bbc952cb144e50b866a6bcd0d0232d` (1013 s); `bd04254e` - full `verify`
  `8e0806a864624c9ca50313d2483db7f5` (1021 s). Earlier heads: `79bcfed0` three builds, `04ba49ae` three builds,
  `02751301` three builds, `9947c506` two, `5705625e` two, `45e3b8be` two.
- `runtime_stamp_reason` was not carried by `resolve`; `plugin_version` is `unknown`, which is the stamp's own answer.

## 9. Residue

- D1's `e58c761a` clause stays unevidenced by the operator's direction; the head-level test-first evidence and the
  eleven mutation logs stand beside it.
- `sourcery` (optional) could not review: its per-account weekly diff budget was spent; next request allowed in about
  one day four hours.
- `plugin_version` could not be measured on this harness (`unknown`); `executor_version` 0.1.2235 was.
- Not this plan's work, recorded: the assembly `plan-marshall-mcp` still owes the registry test, the rows and the
  groups (ADR `core-spi/019`, PM-WATCH-DSL-49).
