envelope_version=1
sender_type=plan
sender_id=rb-cl-90-plan-archive-recovery-and-location-fail-closed
epic=pm-mcp-core-closure
kind=landing
created=2026-12-13T22:18:30Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-90-plan-archive-recovery-and-location-fail-closed
epic=pm-mcp-core-closure
pr=#903
merge_state=merged
cleanup_owed=false
deliverables_total=2
deliverables_done=2
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2268
steps=setup:done,implement:done,build-gate:done,self-review:budget-exhausted,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

guard: none on this harness (unenforced).

# PLAN-CL-90 landing — plan-archive recovery and plan location fail closed

Merged through the merge queue as `ba4b1ba94e92b71c8490be749af0e9dbf898a37c` (PR #903, head `63431b41a`).
Standing rules read at their revision **s2 (2026-12-11)**; rules applied: R01, R02, R05, R06, R07, R08, R10, R11, R15,
R18, R19, R20. The `executor-skew` verdict read at the start was `match` (executor 0.1.2266, lane 0.1.2266) — no skew,
so no question was owed for it. The spec was read from **`ledger_worktree`** (`spec_source`), with no `spec_differ`
marker.

## 1. Deliverables

**D1 — a retained journal of an ended plan is a signal, not silence.** Met.

- The operator's owed decision (R07) was asked before any work, with both options and the recommendation; the operator
  selected **(A) a retained journal is a fault**. Recorded in the progress file and in ADR core-store/109.
- Done-when "a plan with a retained journal is named in the recovery outcome on every pass, `journalOpenStays` holds
  the final rule, the matched control archives a healed plan, the new behaviour fails at the drafting head": **met**,
  order **test-first**. Tests `PlanArchiveRecoveryTest.journalOpenStays` (rewritten, not deleted: two passes, the second
  equal to the first, the plan still under `plans/`, nothing archived) and `PlanArchiveRecoveryTest.journalHealedIsArchived`
  (the matched control). Failing run at `08ffaca61`, log
  `.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-13-171257.log`
  (`journalOpenStays:112 … expected Faulted but was Done`); passing at `c8cd033f8`, log `…/maven-2026-12-13-171344.log`.
  Commit `c8cd033f8` (`PlanArchiveRecovery.java`, its test, the guide, ADR 109, `doc/Traceability.adoc`).
- ABR number: `pm-core/doc/adr/core-store/109-…` was the next free number at `origin/main` (highest committed 108),
  checked again before finalize (R11).
- Owed outside, unchanged: the assembly's wiring of `PlanArchiveRecoveryStep` is already the landed-PLAN-CL-15 row of
  `doc/plans/owed-outside.adoc`; under option (A) no `Outcome` arm is added and no `ProjectRecovery` factory method
  changes, so no new row was needed. A retained journal now reaches the step's `Outcome.Failed`, so once the assembly
  passes the step such a project reads "not recovered" and the sweep skips it (landing L3-7) — the accepted consequence
  of option (A), recorded in the PR body.

**D2 — `PlanLocation` answers `Unreadable` whenever it could not tell.** Met.

- Done-when "an undeterminable existence and an unreadable existing status each answer `Unreadable`; neither is `Absent`
  and neither throws; each new behaviour fails at the drafting head and passes after; no `Files.exists` decides absence
  in the class": **met**, order **test-first** for the four stated behaviours. Tests
  `PlanLocationTest.undeterminedLiveDirectoryIsUnreadable`, `.undeterminedArchiveEntryIsUnreadable`,
  `.unreadableLiveStatusFromTheFilesystem`, `.unreadableArchivedStatusFromTheFilesystem`; failing run at `08ffaca61`,
  log `…/maven-2026-12-13-171532.log` (two `UncheckedIOException`, one `Absent`, one `UncheckedIOException`); passing
  at `260722611`, log `…/maven-2026-12-13-171905.log`. The class no longer calls `Files.exists`/`Files.notExists` at
  all: only `readAttributes`, `isSymbolicLink` and `isDirectory` remain. Commit `260722611`.
- The dangling-link arm added during self-review is proved **`mutation-after`**: mutating the committed fix at
  `902b0884e` (the link guard removed from `determinedAbsent`) fails `.danglingLiveLinkIsUnreadable:235` and
  `.danglingArchiveLinkIsUnreadable:249`, log `…/maven-2026-12-13-174324.log`; the guard was restored, the worktree was
  clean and 18 tests passed (`…/maven-2026-12-13-174248.log`).
- Self-review round 1 found that the parent's own existence was still decided by a bare `Files.exists`; closed at
  `a36a279db` by putting the parent to the same probe.

**Done-when "the guide and the new ADR state the rule; `doc/Traceability.adoc` is current": met** (order `none`).
`core-store.adoc` recovery and location sections, ADR core-store/109, and the PM-ARCH-10 row now naming both guide
anchors and ADR 109.

**Done-when "build `verify -Ppre-commit`, `verify -Pcoverage` and `verify` of `pm-core` green": met** (order `none`).
Re-run at every head after its last change; the final head `63431b41a` is green in
`…/maven-2026-12-13-215236.log` (pre-commit, 7,588 tests), `…215446.log` (coverage), `…215602.log` (verify), with
per-head `module-tests` `…215716.log` and `test-compile` `…215826.log`. Every pre-commit run left no uncommitted
rewrite. `pm-runtime` compiles against the change (`…/pm-runtime/maven-2026-12-13-175001.log`).

**Done-when "Sonar: the open-finding read at the head is `0` … the quality gate is green": met.** Read at the merge
head `63431b41a`: `count_status: confirmed`, `open_issue_count: 0`, `analysis_revision` equal to the head; quality gate
`OK` (new coverage 84.2–86.2% across the reads, 0 hotspots, 0.0% duplication).

**Done-when "re-read first at the head of `main` … name the commit": met** (order `none`). The re-read was taken at
`08ffaca61`; `git log 5893ee879..08ffaca61` touches no file of this plan's surface. `origin/main` advanced four times
during the run (`5df115ae6`, `1dfeac05`, `320e89bb4`, `2112f9364`) and each move was merged in and re-gated.

## 2. Personas and skills

- Persona **`persona-implementer`** for both deliverables (the spec's `Persona:` line), `persona-code-reviewer` loaded
  by the self-review sub-agent for every round and for the triage of the PR findings.
- Domain skills read, per deliverable, exactly as the spec declared them: `pm-dev-java:java-core`,
  `pm-dev-java:java-null-safety`, `pm-dev-java:java-lombok`, `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`,
  `pm-dev-java:javadoc` (and `plan-marshall:build-maven` for the gate).
- **Surface delta, named (R19):** the change also touches `pm-runtime/src/main/java/.../PlanArchiveRecoveryStep.java`
  and `pm-runtime/doc/developer/runtime-start.adoc` (both enumerated two kinds of fault where D1 makes three), and
  `pm-core/src/main/java/.../MailboxDelivery.java` with its test (a caller the CodeRabbit finding showed the new
  `Unreadable` answer reached). No new domain skills were needed — all three are the same java domain — so
  `skills added: none, reason: the drift stayed inside the java domain already loaded`. `ProjectRecovery.java`, the
  one pm-runtime hypothesis the spec allowed, was not touched.

## 3. Hypotheses

The spec's one hypothesis — *the roll-forward that retains the journal is reachable in a driven test without a crash* —
is **confirmed**: `PlanArchive.java:150-152` refuses `JOURNAL_OPEN` on `Files.exists(scope.journalFile())`, and the test
reaches that branch by writing the journal file directly (`PlanArchiveRecoveryTest.java:106-107`), no crash needed.
All `OBSERVED` labels were re-verified at the head; the line numbers had drifted (classify is at `:152-159`, not
`:155-165`), the substance did not.

## 4. Findings

Self-review (3 rounds, `persona-code-reviewer` sub-agent):

1. major — `PlanLocation.java:191` still let a false `Files.exists` of the parent decide `Absent`; fixed in `a36a279db`
   by putting the parent to the same three-valued probe (the clause "no `Files.exists` decides absence" is now literal).
2. minor — two doc sentences asserted the opposite of that behaviour; fixed with 1.
3. minor — the `Unreadable` record Javadoc under-described its causes; fixed with 1.
4. minor — `PlanArchiveRecoveryStep`'s Javadoc and `runtime-start.adoc` named two faults where there are now three;
   fixed with 1.
5. minor — ADR 109 and the guide said "every start" without the assembly's wiring qualifier; fixed with 1.
6. round 2 major — "the gate is not re-evidenced at the interim head": **refuted** by the artifact (the reviewer had read
   the log while it was still being appended; `…173741.log:2348` is `BUILD SUCCESS`). The reviewer accepted the
   refutation in round 3.
7. round 2 minor — the dangling-link arm had no test; fixed in `902b0884e` with the mutation-after evidence.
8. round 3 minor — the two display names called the entry itself the link while the fixture links its parent; fixed in
   `48602a08a`.

PR review (CodeRabbit, `persona-code-reviewer` lenses applied to each):

9. **minor, real and load-bearing** — `MailboxDelivery` accepted the new `Unreadable` for a live path that is a dangling
   link (its `NOFOLLOW_LINKS` check only saw the link exist), so the mailbox lock then threw and `UncheckedIOException`
   escaped `send`. Fixed in `e37fab653`: the gate is now `Files.isDirectory(liveDirectory)` (follows links), so an
   existing directory with an unreadable status still delivers and a dangling or unjudgeable path is refused as
   `target_undeliverable`. Pinned by `MailboxDeliveryTest.danglingLiveLinkIsRefused`, test-first (red
   `…194301.log:288`, green `…194329.log`). Thread replied with the commit and resolved.
10. **minor, real** — the three symbolic-link fixtures called `Files.createSymbolicLink` directly and would error
    instead of skipping on a host that refuses links. Fixed in `e0a510c36` by adopting the package's existing
    `SymbolicLinks.createOrSkip`. Thread replied and resolved.
11. Sonar `java:S1130` (3 findings, introduced by 10 because the helper swallows the checked failure) — the three
    `throws Exception` clauses removed in `5abaaf232`; the re-read is 0.

No pre-existing assertion was removed or relaxed beyond the rewrite D1 orders; no changed file is unexplained by the
spec or by a PR finding; no doc claim the change made false was left standing.

## 5. Reviewers

| Reviewer | Kind | Result | History |
|---|---|---|---|
| coderabbit | required, `quota_limited: true`, `review_complete_after_handling: true` | reviewed | Triggered 18:02:42Z on `48602a08a` → **refused on quota** (its notice named 30 minutes; the lane's policy 90). Re-triggered at 19:34:03Z (90 min + after the base had moved) on `7b3842890` → reviewed (1 minor, merge risk Low, `kind=reviewed` marker covering that commit). Reviewed again automatically on `e3f30d5d4` (1 minor). The two findings were fixed and both threads resolved; the qualifying review is on record, so the done-exemption has applied to every later head and no further trigger was posted. |
| sourcery | optional, `quota_limited: true` | refused | 18:02:48Z — monthly review-line quota (resumes 21 December); optional, so no obligation and no waiting. |

Standing authorization: not needed — the required reviewer's finding was fixed in a pushed commit and the review-gate
read on the merge head reports `merge_allowed: true, reason: all_handled` (0 unresolved threads, 0 body findings).

## 6. Operator questions

1. "PLAN-CL-90 D1 leaves one design choice open (R07) … Which shape should the retained journal take?" — options
   **(A) a retained journal is a fault** / (B) a distinct `Pending` outcome; selected **"(A) A retained journal is a
   fault"**.
2. "At the round limit the skill forbids reporting `self-review: clear` while an item is open and asks you whether to
   continue. How should the run proceed?" — options "Proceed to the PR (Recommended)" / "Run a fourth self-review
   round"; selected **"Proceed to the PR"**.
3. "PR #903 left the merge queue without merging … How should the run proceed?" — options "Bring the base in and
   re-enqueue (Recommended)" / "Stop and leave the PR open"; selected **"Bring the base in and re-enqueue"**.

No free-text operator message was answered as if it were a selection.

## 7. Rule check

`guard: none` on this harness, so there is no pre-tool-use enforcement and no guard-log line to count; this section
counts the run's own actions.

- **Rule broken by the lane, and how it was put right:** the first D1 test edit was written to the **main checkout**
  instead of the worktree (the lane had not yet re-anchored after `resolve`). It was restored byte-for-byte with the
  file tools, `git status --porcelain` in the main checkout showed nothing, and the edit was redone in the worktree.
- **File operations issued through the shell** (not the file tools), both on scratch state: one `rm` to delete the
  temporary diagnostic test `PresenceDiagnosticsTest.java` from the worktree (never committed), and one `cp` to copy
  the prepared PR body between the `create` and `edit` slots under `.plan/local/plans/NO_PLAN/work/ci-bodies/`. No
  repository file was created, edited or deleted by a shell command.
- Everything else was kept: one command per call; the executor for every script; the resolved `build` map for every
  build; `ci` for every CI action; nothing outside the repository read; no `git stash`/`restore`/`checkout --`/`rebase`/
  forced push; no `.plan/` write outside `.plan/temp/` and the CI body slots.
- Builds: 26 in-process runs, all `status: success` except the two targeted red runs the evidence needs. No routed job
  was backgrounded; every build ran with the default routing.
- **Spec read:** `spec_source: ledger_worktree`, no `spec_differ`. **executor-skew:** `match` (0.1.2266/0.1.2266).
- Restarts/killed sub-agents: none; two sub-agent sessions (the self-review, continued across three rounds) and one
  spurious no-op dispatch that did nothing.

## 8. Build server

- Setup preflight: **`down`**, reason `unreachable` (the project is enrolled, the daemon was not reachable). The
  resolve result carries the same state for the project root.
- Mechanism: **every** build ran `in_process_fallback` (requested `auto`, resolved `in_process`, reason `unreachable`,
  serialization `directory-only`) — no build used `daemon_longpoll`.
- Fallbacks/retries: none degraded for another reason, no launch fault, no `killed` job. One CI run was re-run because
  `build / quarkus-alignment` could not fetch the Quarkus BOM (HTTP 429 from Maven Central — "an unresolvable check is
  not a pass"); the re-run went green. That is a CI-side retry, not a build-server fallback.
- `runtime_stamp_reason` was not carried; `plugin_version` is `unknown` as resolve reported it.

## 9. Residue

- The **"entry itself is a dangling link"** input (as opposed to the parent being one) is not tested on its own; it
  reaches the same `isSymbolicLink` guard without the recursion. Reported, not built.
- On a filesystem that maps `EACCES` to `ENOENT` for the parent itself, a permission-stripped **direct parent** still
  reads as a determined absence; only opening the parent could tell. Not reachable on Linux/POSIX, not introduced here.
- The merge queue **dequeued** the first attempt while `main` advanced; the operator chose to bring the base in and
  re-enqueue, which merged cleanly on the second attempt.
- The PR body's "Test evidence" section names the heads and logs; it is the durable copy once this branch is gone.
- No cleanup is owed: no base-evidence worktree was created (no Done-when needed a detached base tree — the red runs
  were test-first against the branch's own base), and the plan worktree was removed after the merge with
  `git worktree remove`, no force.
