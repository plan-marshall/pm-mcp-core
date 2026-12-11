envelope_version=1
sender_type=plan
sender_id=rb-v2-223-slot-release-on-end-fate-model-and-build
epic=pm-mcp-core-m2-m4-v2
kind=landing
created=2026-12-02T04:46:49Z

```landing-facts
schema=landing-facts/1
plan_id=rb-v2-223-slot-release-on-end-fate-model-and-build
epic=pm-mcp-core-m2-m4-v2
pr=#704
merge_state=merged
cleanup_owed=false
deliverables_total=5
deliverables_done=4
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2216
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

guard: none on this harness (unenforced)

# PLAN-V2-223 landed: the slot of an ended job is released on the evidence of its fate

Merge commit `d04c8ce93022b3e9f6b1b6cc458151bf6fc3f810` (PR #704, merged through the merge queue after the merge-group run
46809615251 succeeded). Standing rules: r7, R01 R02 R05 R06 R08 R10 R11 R13 R14 R16 R18 R19 R20.

## 1. Deliverables

Per Done-when. `order` is exactly one of `test-first`, `mutation-after`, `none`; the failing run's commit and output
identifier are named where the order is not `none`.

| Done-when | Verdict | order | Test | Failing run |
|---|---|---|---|---|
| D1 (a) a model slot whose job record carries an end fate (`ended`, `refused`) and whose holder is gone is gone after the step, one audit record names the job and the fate, and a waiting worker of a live runtime is admitted | met | none | `LeaseRecoveryStepTest$ModelSlot.releasedOnTheEndFate[1,2]`, `admitsTheWaitingWorker` | — |
| D1 (b) the same for a lease of the build-slot store whose key is the job id | met | none | `LeaseRecoveryStepTest$BuildSlot.releasedOnTheEndFate` | — |
| D1 (c) a job settled `killed` by the jobs step of the same recovery is released by the leases step of that recovery | met | none | `LeaseRecoveryStepTest$SameRecovery.killedByTheJobsStepIsReleasedByTheLeasesStep` | — |
| D1 (d) the controls: an unsettled job, an absent and an unreadable record, another project, a live holder, a key that is no job id | met | none | `ModelSlot.keptWhileTheJobRuns`, `keptWithoutAJobRecord`, `reportsAnUnreadableRecord`, `anotherProjectIsNotJudged`, `liveHolderIsNotJudged`; `BuildSlot.keptWhileTheJobRuns`, `keptWithoutAJobId`, `anotherProjectIsNotJudged`, `liveHolderIsNotJudged`, `reportsAnUnreadableRecord`, `countsEveryUnreadableRecord`, `readsTheRecordsOfTheRecoveredProject`; `EndFateRelease.keepsWithoutEvidence`, `judgesOneProjectOnly` | — |
| D1 (e) the crash windows, one test per cell | met | none | `CrashWindows.refusedRecordKeepsTheSlot`, `aStopBetweenRecordAndReleaseRepeatsTheId`, `refusedBuildRecordKeepsTheLease`, `aStopAfterTheBuildRecordRepeatsTheId`, `refusedStoreFailsTheStep` | — |
| D1 (f) at the scheduler the evidence is judged and the release is reported rather than reaped | met | none | `ModelSlotSchedulerTest$EndFateRelease.releasesOnTheEvidence`, `keepsWithoutEvidence` | — |
| "the tests of Deliverable 1 under (a), (b), (c), (e) and (f) **fail at `0a47c6ca`** and pass after Deliverables 2 and 3" | **not met as written / not evidenced** | mutation-after (not captured) | the tests pass on every head built (see §8) | **no failing run could be produced**: `worktree-create --detach --base 0a47c6ca` answered `executor_in_worktree: absent` twice ("generation exited 0 but wrote nothing new"), and the tree was removed both times per section 1. No clone, no raw `git worktree add`, no hand-run generator was used. |
| the record of an ended job's released slot names the job and the fate and validates against `audit-record.schema.json` without a new member | met | none | `$ModelSlot.releasedOnTheEndFate` (event, category, outcome, the five details), `$BuildSlot.releasedOnTheEndFate`; no `.json` in the diff, so `event` stays an open string and `details` an open object | — |
| the next waiting worker whose runtime is alive is admitted by the release, observed through the snapshot | met | none | `ModelSlot.admitsTheWaitingWorker`, `EndFateRelease.admitsTheWaitingWorkers` | — |
| no store `format_version` moved | met | none | no resource, schema or fixture `.json` in the diff; `FORMAT_VERSION` untouched | — |
| the specification names `slot_released` in `store-schemas/12-machine-stores.adoc` and `timeouts/02` points to it; STORE-63, DISP-31 and JOB-23 and the Javadoc agree with the code; the package file and its row are gone; the traceability sentence is corrected | met | none | `store-schemas/12-machine-stores.adoc`, `timeouts/02-runtime-leases-operator-web.adoc`, `implementation-watch/{store-schemas,model-work,job-runtime}.adoc`, `JobSettlement`/`LeaseRecoveryStep` Javadoc, `doc/plans/README.adoc`, `doc/Traceability.adoc` | — |
| the landing message names the assembly follow-up | met | none | §2 below: `plan-marshall-mcp` builds `new LeaseRecoveryStep(base, modelSlotScheduler, auditSink, stores, clock)`; no source-compatible overload exists | — |
| `verify -Ppre-commit` (rewrites reviewed, those of any file that is not this plan's not shipped), `verify -pl pm-runtime -am`, `verify -Pintegration-tests -pl pm-runtime -am`, `verify -Pcoverage` green | met | none | §8, per head | — |
| the open Sonar issues of the pull request are fixed or dismissed with a stated reason (R18) | met | none | 11 issues on `93bd9a17` fixed in `01778cbe`; the read of `cbdfa844` answered 0 confirmed, gate ok | — |

Deliverable 1 is therefore **not fully met** (`deliverables_done` counts 4): its Done-when names a failing run at
`0a47c6ca` that the lane could not produce. Every other Deliverable is fully met.

The `order` of every behaviour clause is `none`, not `test-first`: the tests were written in the same session as the
production change and were never seen failing against the unfixed code — a deviation from R10 and from the plan's
`## Standing Constraints` ("Tests first for every behaviour"), reported in §7.

## 2. Personas and skills

* D1 (tests): persona-module-tester; declared skills `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`,
  `pm-dev-java:java-core` — loaded as skills.
* D2, D3 (production code): persona-implementer; declared skills `pm-dev-java:java-core`, `pm-dev-java:javadoc`,
  `pm-dev-java:java-null-safety` — `java-core` was loaded as a skill; `javadoc` and `java-null-safety` were **not** loaded
  as skills: their standards were applied from the repository's `CLAUDE.md` and from the surrounding Javadoc.
* D4, D5 (documentation): persona-documenter; declared skills `pm-documents:ref-asciidoc`,
  `pm-documents:ref-documentation`, `pm-dev-java:javadoc` — **not** loaded as skills; the AsciiDoc and guide conventions
  were taken from the documents they extend.
* No skill was added for surface drift.

## 3. Hypotheses

* **"A build lease's key is the id of its job"** — refuted as a fact of the repository and *decided* by this plan:
  before it, both fixtures keyed build leases arbitrarily (`RecoveryStepFixtures.claim(store, slot("a"), …)` and
  `RuntimeChildProcess`'s `"slot-" + Generators.longs(...)`), and no class of this repository claims a build slot
  (confirmed by content search for `build-slots`, `BuildSlot`, `buildSlots` over the main sources). The plan fixes the
  convention in the tests — `LeaseRecoveryStepTest$BuildSlot` and `RuntimeChildProcess.java:269-273` — and records in ADR
  `runtime-start/024` that the production claimant outside this repository must meet it. Finding about the spec: the
  mapping cannot be verified in this checkout.
* **"The periodic sweep shares the recovery's leases step, so the release also runs in each sweep pass"** — **refuted**.
  `SweepStep` (the sweep's seam) has one step, `PENDING_ENTRY_RECORDS`; `PeriodicSweep` runs `SweepStep`s, "not the
  `RecoveryStep` implementations of `ProjectRecovery`" (ADR `runtime-start/008:21`). ADR 008 shares the *population*, not
  the steps. The claim I wrote in ADR `runtime-start/024` and in `runtime-start.adoc` is false and is residue §9.1.
* **"The assembly builds the leases step with the default evidence and no audit sink, so a changed constructor needs the
  overload or a named follow-up"** — confirmed as far as it can be here: R16 (2) names the assembly, which is outside this
  checkout; the plan ships the new constructor, no overload, and this message names the follow-up.

## 4. Findings

Self-review round 1 (sub-agent, persona-code-reviewer): 16 findings — blocker `LeaseRecoveryStep` bound one project's
`JobRecordStore` while `run(projectId)` serves every project (fixed, `01ad356f`, with the regression test
`readsTheRecordsOfTheRecoveredProject`); the absolute "no slot goes without its record" (scoped to a release); the
crash-window table (rewritten per slot kind); the missed `adr/runtime-job/006` (fixed); the unreadable-record count; the
`AbandonmentEvidence` seam row; three files outside the declared surface (named below); the rest documentation and test
hygiene.
Self-review round 2: 8 findings — the ADR's Decision still named the job-record store (fixed); three surviving absolute
claims (scoped); the unreadable count counted codes (fixed, with `countsEveryUnreadableRecord`); the build-slot crash
window had no test (two tests added); the formatter gate (re-run and committed).
Self-review round 3: nits only (a lost newline, a weakened control, ADR wording, a circular sentence) — fixed in
`7568445c`; nothing open.
CodeRabbit (head `7568445c`): 8 inline findings — 7 fixed in `93bd9a17` (ADR in-transaction scope, the ADR's watch link,
the `EndFate`/`EndFateEvidence` wording, the event name as a contract literal, the fixture ids from `RuntimeGenerators`,
`@EnabledOnOs(OS.LINUX)` on the new integration test, the job-group cleanup), 1 declined with a stated reason (the
one-second `START_TOLERANCE` of the scheduler's probe is pre-existing and is the admission's dimension, not this plan's).
Sonar (head `93bd9a17`): 11 issues, all fixed in `01778cbe` (record patterns, the shared literal, the extracted ternary,
the `record` restricted identifier) — no dismissal was asked of the operator.
Post-merge: one false pair of sentences found at landing time — residue §9.1.

Surface delta (R19): `pm-runtime/src/main/java/de/planmarshall/runtime/start/package-info.java` (it carried the false
"finds none by default"), `pm-runtime/doc/adr/runtime-job/006-settlement-as-ordered-steps-with-named-seams.adoc` (the last
copy of "the release stays open"), `pm-runtime/src/test/java/de/planmarshall/runtime/start/RuntimeChildProcess.java` and
`JobRecoveryKilledRuntimeIT.java` (the new constructor and the fixture's job-id key).

## 5. Reviewers

* **coderabbit** (required, `quota_limited`, `review_complete_after_handling`): reviewed — COMMENTED at `7568445c`, the
  marker `final_review_risk_coverage` naming `coveredCommitId 7568445c`, with 8 inline findings; all handled (7 fixed,
  1 declined with a reason) and every thread replied to and resolved; `review-gate --required-reviewer coderabbit`
  answered `merge_allowed: true` at `01778cbe` and at `cbdfa844`. No re-trigger was posted after the later pushes: the
  resolve result marks the reviewer `review_complete_after_handling`, and its review is the review at any head of this PR.
  Trigger history: one `@coderabbitai review` at 2026-12-02T00:25Z; no quota refusal, no escalated trigger.
* **sourcery** (optional, `quota_limited`): refused — "you've used your own review budget of 250,000 diff characters for
  the last 7 days … request another review in 2 days and 17 hours". Optional, so it does not gate; recorded.

## 6. Operator questions

none asked.

## 7. Rule check

* `guard: none on this harness (unenforced)` — nothing was enforced, so nothing is claimed as kept.
* Spec read: `spec_source: ledger_worktree` (the shared ledger worktree's copy), no `spec_differ` marker.
* `executor-skew`: `match` (executor 0.1.2216, lane 0.1.2216).
* Rules not kept, counted from the run's own actions (the guard recorded nothing):
  * **Skills**: four declared skills were not loaded as skills (see §2).
  * **Test-first**: every behaviour clause is `order: none`; the tests were written in the same session as the code and
    never seen failing (R10, the plan's Standing Constraints).
  * **Shell file operations**: the run issued read-class shell calls the lane forbids — `ls` (1), `wc -l` (2), `grep`
    (about 12, including `grep -c`), besides `git` and `python3 .plan/execute-script.py` calls. Reads that the file tools
    served are not counted.
  * **Build commands**: `test -pl pm-runtime -am`, `test -pl pm-runtime`, `verify -Pintegration-tests -pl pm-runtime`
    and `verify -Pcoverage` were run through the executor with `--command-args`, as the spec's Done-when names them,
    although `resolve` publishes only `quality-gate`, `verify`, `module-tests` and `test-compile`.
* Restarts, killed sub-agents, re-dispatches: none.

## 8. Build server

* Setup preflight: `ready`, `registered: true`; the worktree reported `executor_in_worktree: present`.
* Every build was routed: `mechanism=daemon_longpoll` on each (`test-compile` 4, `module-tests`/`package` 5,
  `verify -Ppre-commit` 5, `verify` 1, integration tests 2, coverage 1). Fallbacks: **none** — no `degraded` result, no
  launch-fault retry, no `killed` job.
* Bound expiries: `verify` at `7568445c` (`timeout_used_seconds: 1322`, `timeout_source: learned`) and
  `verify -Ppre-commit` at the merge commit `cbdfa844` (`timeout_used_seconds: 1392`, `timeout_source: explicit`). Both
  were continued with the split form / a raised bound rather than re-submitted at the same bound; the runs that cleared
  them are `package` (992 s and 1048 s) and `verify -Ppre-commit` (1209 s).
* Green heads, each a full reactor run unless noted: `52753578` (pre-commit, verify, package), `01778cbe` (unit tests,
  pre-commit, CI, Sonar), `cbdfa844` (pre-commit, package, CI, Sonar). Integration tests green at `7568445c` (44) and
  `93bd9a17` (23); coverage green at `7568445c`.
* Per-head test evidence: `package` at `52753578`, `7568445c`, `cbdfa844`; `test -pl pm-runtime` at `01778cbe`; CI's
  `build` and `integration-tests` shards green at `7568445c`, `93bd9a17`, `01778cbe`, `cbdfa844` and the merge group.
* Runtime stamp: `harness=opencode`, `model=deepseek-v4.1-flash/high`, `effort=high`, `plugin_version=unknown` (the
  runtime-info seam returned none), `executor_version=0.1.2216`.

## 9. Residue

1. **A false pair of sentences, found after the merge.** ADR `runtime-start/024` (Consequences) and
   `pm-runtime/doc/developer/runtime-start.adoc` (§ The Release of a Slot on Its End Fate, "What stays outside") say "The
   periodic sweep shares the step (ADR 008), so the release also runs in each sweep pass of a recovered project". It does
   not: `PeriodicSweep` runs `SweepStep`s, and ADR 008 says so itself ("`SweepStep` implementations, not the
   `RecoveryStep` implementations of `ProjectRecovery`", line 21). The correction is to delete the clause and to state
   that the release runs in the per-project recovery alone. It is left for the operator: it is a documentation change
   after this plan's pull request merged, and an ad-hoc pull request is not opened without the operator's word.
2. The base-sha evidence of D1 could not be produced (§1): `worktree-create --detach` twice answered
   `executor_in_worktree: absent`. A repeated creation needs the executor generation of that commit fixed, or another
   sanctioned form of base evidence.
3. The assembly follow-up is owed and named (§2): `plan-marshall-mcp` adopts the new `LeaseRecoveryStep` constructor after
   the `SNAPSHOT` deploy.
