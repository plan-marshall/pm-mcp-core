envelope_version=1
sender_type=plan
sender_id=rb-cl-68-lesson-lifecycle-maintenance-and-acts
epic=pm-mcp-core-closure
kind=landing
created=2026-12-21T06:42:00Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-68-lesson-lifecycle-maintenance-and-acts
epic=pm-mcp-core-closure
pr=#1132
merge_state=merged
cleanup_owed=false
deliverables_total=5
deliverables_done=4
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2304
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

# Landing report — PLAN-CL-68 (runbook lane)

PR #1132 merged through the merge queue at `498a7fee207d5fc121282e7a0e999150e02c1117`; final pushed head `1a1fbcc2b0bdc8850a3370afbe8c0825397ceb4a`.

## 1. Deliverables

The PR body's **Test evidence** section records each Done-when's order and the failing run; it is where a later reader checks the order once the branch is gone. Deliverables 1–4 are met; deliverable 5 is **not fully met as written** because its duplicate-release Done-when's "fails at `83d41e9e2`: both stay refused" clause was refuted by verify-first and not seen failing; the duplicate-release behavior itself is tested and the ADR records the base behavior honestly.

**Deliverable 1 — maintenance submits and routing campaign (commit `7a1f5fdf3`; later fixes `bdfa32b6e`, `1a1fbcc2b`)**
- Each submit changes exactly the stated files — met; `LessonMaintenanceTest.mergeChangesExactlyTheStatedFiles`, `supersede`, `retireVerdicts`; order `test-first`; failing run `820d9a5c`, log `pm-core/maven-2026-12-20-232429.log`.
- Claimed and non-found lessons refuse with their state and change nothing — met; `LessonMaintenanceTest.claimedLessonRefused`, `mergedLessonRefused`, `refusals`, `retiredLessonRefused`, `supersedeRefusesMissingSuccessor`; order `test-first`; failing run `820d9a5c`, same log.
- Re-run on unchanged input changes nothing — met; `LessonMaintenanceTest.CorpusRouting.recordsAndNoOpOnUnchangedInput`, `duplicateKeysKeepOneDispositionPerLesson`; order `test-first`; failing run `820d9a5c`, same log.
- A differing population reports added and removed ids without adopting them — met; `LessonMaintenanceTest.CorpusRouting.populationDeltaIsReportedWithoutAdopting`, `droppedRecordIsNotANoOp`; order `test-first`; failing run `820d9a5c`, same log.

**Deliverable 2 — retention sweep of retired lesson bodies (commit `3e5e1c8eb`; later fixes `bdfa32b6e`, `1a1fbcc2b`)**
- Older retired lesson loses its body, boundary/younger/active keep theirs, front matter and digest consistent — met; `RetiredLessonBodiesSweepTest.boundaryAndUntouchedLessons`; order `test-first`; failing run `820d9a5c`, log `pm-runtime/maven-2026-12-20-232631.log`.
- Body removed once is not removed again and the sweep reports done — met; `RetiredLessonBodiesSweepTest.bodyRemovedOnceIsNotRemovedAgain`; order `test-first`; failing run `820d9a5c`, same log.
- Every removal logged by its `LogRecord` and audit record written — met; `RetiredLessonBodiesSweepTest.boundaryAndUntouchedLessons`; order `test-first`; failing run `820d9a5c`, same log.
- Listing names exactly the bodies its run removes (list-apply equality) — met; `RetiredLessonBodiesSweepTest.listingNamesExactlyTheRemovedBodies`; order `test-first`; failing run `820d9a5c`, same log.

**Deliverable 3 — operator acts on a lesson (commit `11aaac50c`; later fixes `bdfa32b6e`)**
- Edited lesson is a breach until the act, reads fail with its state, and after the act it resolves found with an audit record — met; `LessonOperatorActsTest.editedLessonAccepted`; order `test-first`; failing run `820d9a5c`, log `pm-core/maven-2026-12-20-232513.log`.
- Retirement of an unreadable lesson keeps original bytes verbatim and a non-unreadable retirement refuses — met; `LessonOperatorActsTest.retirementKeepsTheOriginalBytesVerbatim`, `notUnreadableRefused`, `nonUtf8BytesAreRefused`; order `test-first`; failing run `820d9a5c`, same log.
- Release before repair is refused and after repair accepted — met; `LessonOperatorActsTest.releaseAfterRepair`; order `test-first`; failing run `820d9a5c`, same log.

**Deliverable 4 — `stalled_lessons` population (commit `a2782b6f8`; later fixes `bdfa32b6e`)**
- Store with one stale claim, one healthy claim and one unclaimed lesson lists exactly the first — met; `StalledLessonsTest.listsOnlyTheStaleClaim`; order `test-first`; failing run `820d9a5c`, log `pm-core/maven-2026-12-20-232530.log`.
- Empty result carries the discriminator — met; `StalledLessonsTest.emptyResolvedStoreCarriesTheDiscriminator`, `absentRootCarriesTheDiscriminator`, `unreadableRootCarriesTheDiscriminator`; order `test-first`; failing run `820d9a5c`, same log.
- Lesson the claim of an ended plan still names is listed with that plan — met; `StalledLessonsTest.endedPlanClaimIsListedWithItsPlan`, `emptyShellClaimOfEndedPlanIsListed`; order `test-first`; failing run `820d9a5c`, same log. The Done-when's rationale about `claims()` returning unreadable ids unseparated is inaccurate at base (`Claims` already separates them); the test itself fails at base because `StalledLessons` is absent.

**Deliverable 5 — recurrence and duplicate release (commit `96b54abaa`; ADR `core-store/136`)**
- Second add with same component and rule on a shipped component reinforces the `upstream_pending` lesson — met; `ArchConstraintRecurrenceTest.secondAddReinforcesUpstreamPending`; order `test-first`; failing run `83d41e9e2`, log `pm-core/maven-2026-12-20-232839.log` (`Created` instead of `Reinforced`).
- Same add against a retired lesson creates a new one (matched control) — met; `ArchConstraintRecurrenceTest.retiredUpstreamPendingIsNotReinforced`; order `none` (control passes at base and head).
- With two duplicate lessons live releasing either is refused with the other named, and after retiring one the other releases — **not met as written**; `UpstreamReleaseTest.duplicatePairStaysReleasable`; order `mutation-after`; the "fails at `83d41e9e2`: both stay refused" clause did not fail at `83d41e9e2` because `UpstreamRelease` already excluded `RETIRED` at base, as ADR `core-store/136` records; removing the `RETIRED` exclusion makes the test fail (mutation-after run at `96b54abaa`, log `pm-core/maven-2026-12-20-233019.log`).
- Tests use a catalogue classifying the component as shipped — met; `ArchConstraintRecurrenceTest.submission(shippedComponent)` used by both new tests; order `test-first`; failing run `83d41e9e2`, log `pm-core/maven-2026-12-20-232839.log`.
- ADR number unique in its directory — met; `pm-core/doc/adr/core-store/136-upstream-pending-recurrence-and-duplicate-release.adoc`; order `none`.

Per-head build/test runs: canonical `module-tests`/`test-compile` invocations were not issued separately; targeted `mvn test -pl pm-core/pm-runtime` runs were made on pre-commit working trees for the pushed fixes and CI's Maven Build ran them on every pushed head. Clean pushed-head local runs were `verify`/`verify -Pcoverage` at `96b54abaa` (9878 tests, 9850 passed, only the 2 environment-dependent `AsciidocLinkCheckerTest` cases failed), `verify -Ppre-commit` at `65845295c` (9887 tests, only those 2 failures, no rewrites), and `verify -Pcoverage` at `bdfa32b6e` (9891 tests, 9863 passed, 2 environment-dependent `AsciidocLinkCheckerTest` failures, 26 skipped). CI Maven Build, Integration Tests and SonarCloud Code Analysis were green on `6a0c35896`, `c2cd83fed`, `bdfa32b6e` and the final head `1a1fbcc2b`.

## 2. Personas and skills

- Persona per deliverable: `persona-implementer` for D1–D5. Self-review rounds used the code-reviewer lenses.
- Domain skills named by the spec and read: `pm-dev-java:java-core`, `pm-dev-java:java-null-safety`, `pm-dev-java:javadoc`, `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`, and `pm-dev-java-cui:cui-logging` (D2). Global skills: none declared.
- Skills added for surface drift: none.

## 3. Hypotheses

- D1: `LessonStore` had no merge/supersede/retire maintenance submit and no routing campaign — confirmed at base (only single-lesson `revise`/`retire`); built `LessonMaintenance`.
- D2: `LessonCodec` reads a blank body as readable and the schema carries no `body` property, so no codec/schema correction was needed — confirmed; built `RetiredLessonBodiesSweep`, `SweepStep.Name.RETIRED_LESSON_BODIES`, `PM_RUNTIME-44`.
- D3: `LessonStore.retire` acts on `found` lessons only and no acceptance existed — confirmed; built `LessonOperatorActs`, `AuditEvent.lesson_rebaselined`, `PM_CORE-2..4`.
- D4: the stale-claim population is a read of `claims()` split by state — confirmed and refined: `StalledLessons` reads the listing and plan status for `present_unreadable`, ended-plan claims, `deleted_out_of_band`/`untracked`, and the `StoreResolution` discriminator.
- D5 verify-first: `ArchConstraintRecurrence.matches` accepted `ACTIVE` only at `83d41e9e2` (`ArchConstraintRecurrence.java:249-251`); `UpstreamRelease`'s duplicate comparison already excluded `RETIRED` (`UpstreamRelease.java:168-180`), so retiring one duplicate already released the other at base; built the `upstream_pending` reinforcement and pinned the duplicate-pair behavior, recording both in ADR `core-store/136`.

## 4. Findings

- Self-review round 1: F1 audit durability fixed by the owed-event rebaseline overload; F2 `StoreRefusal` caught in `RetiredLessonBodiesSweep`; F3 `ROOT_UNREADABLE` for a non-directory path; F4 recurrence/Javadoc updated to active or `upstream_pending`; F5 untrusted merge test and doc/watch/Traceability/ADR/link corrections; F6 validation/refusal tests; F7 test literals generated; F8 assembly step registration recorded as owed outside — fixed/recorded in `5975fd876`.
- Self-review round 2: F1–F5 resolved; F6/F7 residual branches and Javadoc contract declarations, F8 owed-outside/runtime-start assembly note and F9 `StalledLessons.planEnded` non-plan scope — fixed in `65845295c`.
- Self-review round 3: re-review over `c2cd83fed`/`65845295c` reported `open_findings: none`; Done-when grades met with ADR 136 honest about the duplicate half.
- CI failure on `6a0c35896`: external Maven Central 429 resolving `de.cuioss:cui-java-parent:1.8.0`; pm-core passed; rerun green — disposition: external transient, rerun.
- Sonar round 1 on `65845295c`: 27 open issues (10 S5778, 2 S5961, 2 S107, 2 S3776, 2 S6213, S1192, S4030, 2 S1130, 6 S1128) — fixed in `6a0c35896` (helpers, constants, renames, unused collection/imports removed, justified S5778/S107 suppressions matching the repository pattern).
- Sonar round 2 on `6a0c35896`: 1 open S1130 (`LessonOperatorActsTest` helper unneeded `throws Exception`) — fixed in `c2cd83fed`.
- Sonar round 3 on `bdfa32b6e`: 2 open (S1192 `recorded` literal in `LessonMaintenance`; S1130 `journalLeftByAuditFailureIsRecovered` `throws Exception`) and CodeRabbit non-blocking Javadoc note on `runRouting` — fixed in `1a1fbcc2b`; final Sonar read confirmed 0 open.
- CodeRabbit formal review on `c2cd83fed` (10 inline threads, 0 review-body findings): all fixed in `bdfa32b6e`, each thread replied with the commit and resolved: ADR 137 wording; `RoutingRun.droppedRecords`/`noOp`; population delta by lesson id; composite `(DuplicateKey, LessonId)` routing identity for duplicate keys; staged-snapshot audit digest bound to the confirmed current digest; non-UTF-8 refusal documented in specification and Traceability; `ROOT_ABSENT` vs `ROOT_UNREADABLE` via directory attributes; lesson journal recovery before candidate discovery; in-flight commit fault reporting; partial-fault test identity assertions.
- Architecture notes in the CodeRabbit summary were also addressed in `bdfa32b6e`: version-bound accept-edit confirmation plus staged-digest audit; unreadable plan status no longer treated as ended; supersede validates both departing lesson and successor; retention step reports owed audit records/journal failure instead of a misleading done pass, and recovers the journal before discovery.
- Review-surface read on merge head: `unresolved_review_threads=0`, `review_body_findings_total=0`, `review_body_findings_handled=0`, `merge_allowed=true reason all_handled`.

## 5. Reviewers

| Reviewer | Required | Outcome | Head reviewed | Trigger and wait history |
|---|---|---|---|---|
| coderabbit | yes | reviewed | `c2cd83fed` (formal `COMMENTED` 2026-12-21T05:42:25Z; final review coverage marker names `c2cd83fed`) | triggered `@coderabbitai review` at creation; quota refusals at 00:02:46, 00:51:24, 02:22:04, 03:56:34; waited 90 minutes each via `ci pr wait-for-comments` (10 waits per window), retried at 02:21:42, escalated `@coderabbitai full review` once at 03:56:29, retried at 05:27:47 and reviewed. `review_complete_after_handling=true`: its review remains the qualifying review at later heads once all findings are handled; all 10 findings fixed in `bdfa32b6e` and threads replied+resolved; no re-trigger was required after `bdfa32b6e`/`1a1fbcc2b`. |
| sourcery | no | refused | none | triggered `@sourcery-ai review` at creation; declined because the PR changes 3,246 lines, over the 2,500-line OSS limit; optional. |

## 6. Operator questions

none asked.

## 7. Rule check

- Standing rules read: revision **s5** (2026-12-17), applicable rules R01, R02, R05, R06, R07, R08, R10, R11, R12, R14, R15, R16, R19, R20, R22.
- `guard: none on this harness (unenforced)`; `.plan/temp/guard.log` was not a source of enforcement facts.
- No rules broken by this run's own actions other than one shell read-class file access in the pre-summary history (`grep -n -A 12` on a Maven build log via shell instead of the Grep tool); all other file reads/writes used the Read/Edit/Write/Grep tools. No guarded refusals; no operator messages or model switches.
- Spec read: `spec_source=ledger_worktree` (the ledger worktree's staged copy was read); no `spec_differ` marker was reported. `executor-skew` verdict `match` (executor 0.1.2304, lane 0.1.2304).
- Base-evidence worktrees `820d9a5c` and `83d41e9e2` were removed with `git worktree remove` (never forced) after cleaning; the plan worktree was clean when removed and the main checkout was moved only by `switch-and-pull` (`14a8ae7283958361e22d6d0eb1bb6777cc368b1d` → `498a7fee207d5fc121282e7a0e999150e02c1117`).
- Sub-agent use: self-review rounds 1–3 used the code-reviewer subagent; no sub-agent was killed or re-dispatched except continuation of the same review session for round 2 and round 3.

## 8. Build server

- Setup preflight: `build_server: down` (`reason: unreachable`).
- Per-mechanism local build count: `daemon_longpoll=0`; every local Maven invocation this run (base-sha evidence, targeted tests, quality gate, coverage and integration profiles) resolved `requested=auto, resolved=in_process, reason=unreachable, notation=plan-marshall:build-maven:maven, plan=NO_PLAN, mechanism=in_process_fallback, serialization=directory-only`. The progress file does not record a single consolidated local build count; all local builds used the same in-process fallback. No killed build job.
- CI builds ran remotely in GitHub Actions (Maven Build and Integration Tests green on `1a1fbcc2b`, `bdfa32b6e`, `c2cd83fed`, `6a0c35896`).
- `runtime_stamp_reason` was not reported; landing-time resolve returned harness `opencode`, model `deepseek-v4.1-flash/high`, effort `high`, plugin version `unknown`, executor version `0.1.2304`.

## 9. Residue

None open. The plan worktree and local/remote feature branch refs were removed; the main checkout is at the merge commit. Owed outside remains recorded in the PR body and `doc/plans/owed-outside.adoc`: `plan-marshall-mcp` recipe/units/`pm-operator` verbs/compiled-in shipped-component catalogue and the assembly's `List<SweepStep>` registration of `RetiredLessonBodiesSweep` (`RETIRED_LESSON_BODIES`); `pm-mcp-clients` act surface. `PM-WATCH-STORE-15` is kept with its reason.
