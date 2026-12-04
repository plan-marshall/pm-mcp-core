# Landing Analysis: PLAN-V2-258 — The closeout of PLAN-V2-230, 232 and 233: the package and watch texts

epic: pm-mcp-core-m2-m4-v2
workstream: WS-10
pr: #737 (merge commit `6743a0fd9472a2a0fa60dcb0d308dcd9ab430c78`, 2026-12-04)

> Landing record for one shipped plan. Written by the `analyze` verb (inbox scan, the sixty-fourth run, thirteenth pass) after verifying the lane's claims against ground truth. The lane's message is `inbox/rb-v2-258-closeout-of-230-232-233-package-and-watch-texts-001.md`; the lane is the runbook lane (harness `opencode`, model `deepseek-v4.1-flash/high`, guard unenforced). The landing is incomplete (`total_tokens`, `plugin_version` unknown), folded into the standing recurrence. Under R22 (standing-rules r8) only a blocker, major, false claim or test that cannot fail leaves this record; the rest stays here.

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 — package texts | shipped-as-modified (alternative (1); Done-when partly met) | `finalize-pipeline-and-merge.adoc:24,25,39` and `remediation-units.adoc:36` give the PHASE-54 deletion to "the package that builds `emit-landing`", deleted when the test runs; no package builds `emit-landing` (`git grep -c emit-landing doc/plans` finds the finalize and remediation-units texts only), so the spec's own Done-when "no deletion waits on a producer nobody owns" is not met; the lane stated the narrowing and the operator chose it |
| D2 — share list and open sentence | shipped-as-specified | `stall-clocks:35` shares `PM-WATCH-LIFE-2` with the three packages (`ci-contract-finalize-operations.adoc:29,33` names it); `store-schemas/02:129` is the cut-back of Q1 (A) and agrees with the table's last row |
| D3 — statement of the lane | shipped (landing only) | stated in the landing; no file changed |
| D4 — four major losses | shipped-as-specified | `12:363`, DISP-51, DISP-45 and DISP-37 restored; the unit-budget / `met`-waiver clause the spec put under DISP-37 was DISP-35's at `382035ee^1` and the lane restored it in DISP-35 (`:604`) |
| D5 — minor losses | shipped-as-specified, one false pointer | the sampled clauses are present (DISP-51, 45, 37, 75, 28, 49, 44, 35, 60/16/3, 76, 42, CLI-1 sub-locator); 86,366 bytes by `git cat-file -s`, 70 anchors and 20 `Fixture::` lines equal to `382035ee^1` (anchor sets `diff`-identical); the DISP-85 Guard lost a clause and points at a home that does not hold it: L3-1 |
| D6 — two specification parts | shipped-as-specified, one over-claim | `12:311`, `12:13`, `16:65` hold (the keys `qualification.agreement_level` and `qualification.allowed_gap` exist at `EffectiveConfigKeys.java:163-164`); `12:309` over-enumerates: L3-2 |
| D7 — statements of the lane | shipped (landing only) | stated; DISP-49 restored where it lost a clause |
| D8 — the pin and the check's words | shipped-as-modified (arm B narrowing) | `AwaitingBoundsCheckTest.ViolationOrder`, two tests; by hand-trace both flip under a swap of the row call and the `EVENT_OUTSIDE_ROW` add in `violationsOf`; `ROW_WITHOUT_SOURCE` needs empty bounds and so cannot co-occur with the other two row kinds, so test 2 pins STALL before NAMED before EVENT: the narrowing is sound; the STALL/NAMED order is flipped only by a swap inside `addRowViolations`; the Javadoc and the package text match the code; the log ids are not shown by reading |
| D9 — texts vs code | shipped-as-specified, leftovers | `stall-clocks:15`, `12:359`, `12:297` and ADR 018 say "when the caller issues one"; `runtime-start.adoc:196` and `state-catalogue/01:274` still say unconditionally that the records carry their own id: L3-3 |
| D10 — literals and statements | shipped-as-specified | `"execute.review"` is a commented fixture constant in both classes (and was already in `StalledScopeDetectorTest:106`); `AuditEventTest` no longer names a future plan |
| D11 — the 404 | shipped-as-modified, unverified | `runtime-corpus.adoc:107` now says `418`, "never `404`"; the repository holds no source that shows the dispatcher's default: L3-3(3) |

Files outside the Expected Surface: none. The diff is 19 files, +162 -185. The Java changes are Javadoc, a package text and tests; no production behaviour changed.

## Three-Layer Analysis

One read-only leaf (`execution-context-level-3`, `orchestrator.analyze`) read the diff, the spec and the lane's message; the orchestrator re-read the decisive points at their lines (the DISP-85 Guard before and after, the three homes of the matched control, `12-machine-stores.adoc:309,311`, `runtime-start.adoc:196`, `state-catalogue/01:274`, the repository for `418`), the review gate (`runbook_lane review-gate --pr-number 737`: 0 threads, 0 body findings, `all_handled`, merge allowed) and Sonar (`pullRequest=737`: 0 issues, gate OK). By reading: no build, no test run, no write.

### Layer 1 — Specified

- L1-1 (minor): the spec's D1 Done-when ("no deletion waits on a producer nobody owns") contradicts its own alternative (1); the lane took (1) on the operator's word (Q selection) and the producer of `emit-landing` is still unowned (see Follow-Ups).
- L1-2 (info): "the fold conflict" (Part A/B ".adoc files only" against D8 to D11) is real and the lane stated it; the Java changes are Javadoc and tests.
- L1-3 (info): D4(d) put the unit-budget / `met`-waiver clause under DISP-37; it was DISP-35's. The lane acted correctly.

### Layer 3 — Correct (the carried findings)

- **L3-1 (major): a normative clause of a guard was cut and its pointer is false.** The `PM-WATCH-DISP-85` Guard at `17ef8c5d1` (`model-work.adoc:608-616`) said "Matched control: every template shape of the fixture profile and every profile `pm-api` ships still conforms". The merged Guard (`:580`) ends "the remaining shapes, the `argument_rejected` guard and the matched control are stated at the ADR and § Launch Contract"; `git grep -i "matched control|template shape"` over ADR `runtime-launch/014`, `04-worker-launch.adoc` and `01-profile-schema.adoc` finds none (ADR 014 says only "No template of the fixture profiles … has that shape" in its Consequences). The cut paid for headroom under Q2(A), which allows cutting narrative and never a clause; the ceiling was then raised to 100,000, so the cut was not needed. Two further clauses of the DISP-29 Guard ("a decision is announced on the event stream of its scope", "however long it waits") and the repository paths and evaluation link of the `Source::` lines (`model-work/01-roles-and-configuration.adoc § The Model Caller`, `requirements/02-workflow.adoc § PM-WF-15`) are gone with it. Carried by PLAN-V2-259 deliverable 12 (staged, 12 deliverables now).
- **L3-2 (false claim, minor in effect): `12-machine-stores.adoc:309` over-enumerates.** The new sentence says a machine-level record "(runtime start, a sweep, a machine-scope transition or audit-chain event)" is identified "by `details.os_principal`"; `:311` and `AuditEvent.pendingEntryRemoved` (`AuditEvent.java:357-366`) give the sweep's record the details `entry_id`, `store`, `removed_at`, `transaction_id` and none for `os_principal`; `plan_stalled` carries none. Where the runtime writes `os_principal` (`AuditLogSink.toRecord`) was not read. Carried by PLAN-V2-260 deliverable 12(d)(1).
- **L3-3 (false or inconsistent statements left by D9(b) and D11): ** `runtime-start.adoc:196` and `state-catalogue/01:274` still state unconditionally that the `plan_stalled` and `plan_overdue` records carry their own `transaction_id`, while four texts of the same plan and `AuditEvent.planStalled` (written only when non-null) say "when the caller issues one"; `runtime-corpus.adoc:107` says `418`, "never `404`" with no repository file that shows the dispatcher's default. Carried by PLAN-V2-260 deliverable 12(d)(2) and (3).

### Minors kept here, no deliverable

- The ceiling "100,000" for the watch is the operator's word of 2026-12-04 and is recorded in no repository text, so the file's size limit is unenforced; the file was 100,479 bytes at `382035ee^1`, so the condensation's reduction is mostly spent. The header remark is part of PLAN-V2-259 deliverable 12(c).
- The tension in `finalize-pipeline-and-merge.adoc:24` ("owed to a package not cut yet" then "the removed-guard detector is `security-audit-and-code-scanning`'s task 3"); that task is the removed-security-guards calibration (`security-audit-and-code-scanning.adoc:14-18`), not shown to be the self-review detector, so the lane's hypothesis is only weakly confirmed.
- `domain-extensions-and-architecture.adoc:22` and `initial-lane-router.adoc:20` make `domain-detect` the builder of the tie rule and the narrowing; the specification places the narrowing in Phase 3 (`01-planning-phases-1-2.adoc:413`) and nothing read places it in `domain-detect`.
- `AwaitingBoundsCheckTest.ViolationOrder` uses the literal primitive ids `"test.start-job"` and `"test.ci-wait"` without a contract note (the same style as the pre-existing `"test.retry-wait"`); `StalledScopeDetectorRecordsTest:44-46` copies the comment "any state that awaits no event serves" from `StalledScopeDetectorTest:105` without showing it holds for this class.
- The DISP-29 Hazard now sits on one line of more than 200 columns while the file wraps near 120; `package-info.java` wraps a short line.
- DISP-86, 22, 84, 27, 19 and 46 "small clauses" of D5 could not be checked against PLAN-V2-233's landing (outside the leaf's reads); the changed lines for 25 and 27 are visible and plausible.

**Layer 3 verdict:** one major (the lost matched-control clause with its false pointer) and a set of false or inconsistent statements, all in documents; no defect in the two order tests, the Javadoc changes or the restored D4 clauses. **Not shown by reading:** the failing and passing log ids, the build and CI results, Sonar's analysis beyond the plain-HTTP read, CodeRabbit's quota behaviour, the dispatcher's default status, the audit reader's acceptance of a `plan_stalled` without `transaction_id`, `AuditLogSink.toRecord`, and the operator's Q1 to Q5 selections.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md § Code Standards | assertion messages 20 to 60 characters | conforms | the two new messages are 41 and 43 characters |
| CLAUDE.md § Code Standards | generators; `@DisplayName`; no AAA comments; no new fake; no generic catch | conforms (minor deviation) | the two literal primitive ids above |
| spec Q2(A) | a normative clause is never traded for headroom | deviates | L3-1 |

## Metrics and Anomalies

- Tokens: `unknown`; `plugin_version` unknown; executor 0.1.2235 equal to the lane's.
- Duration: ten daemon-longpoll builds, no fallback; one CI `quarkus-alignment` run failed on a transient `HTTP 429` and was re-run once.
- Anomalies: five operator questions answered by selection; three merges of `origin/main` into the branch (#728, #733); CodeRabbit refused on quota twice and reviewed only after the escalated `@coderabbitai full review` (a qualifying review on `dec8e4498`, later heads covered by the done exemption); the lane's statement "None open" is refuted by L3-1 to L3-3 and the unowned PHASE-54 deletion.

## Routing and Merge Behavior

- Review: `coderabbit` (required) reviewed `dec8e4498` after two refusals; two minor findings fixed in `caf701c09`, threads resolved; `sourcery` refused on a hard quota (optional). Re-read: 0 unresolved threads, 0 body findings, merge allowed, equal to the landing.
- CI/merge: merged through the merge queue as `6743a0fd9`.
- Sonar: `sonar_open_new_issues=0` against the plain-HTTP read `pullRequest=737` (issues 0, gate OK): equal.

## Reconciliation Actions

- [x] row `status` → `shipped`; `pr` `737`; `landing` `landings/PLAN-V2-258.md`; `plan_marshall_plan_id` `v2-258-closeout-of-230-232-233-package-and-watch-texts`
- [x] epic.md narrative reconciled
- [x] L3-1 appended to the staged PLAN-V2-259 as deliverable 12 (WS-11; the plan that already edits the composed-vector texts and `doc/implementation-watch/model-work.adoc`); L3-2 and L3-3 appended to the staged PLAN-V2-260 as deliverable 12(d) (WS-10, no new deliverable); every other item stays in this record (R22)
- [x] resume anchor updated; `queue-view.md` regenerated

## Follow-Ups

- PLAN-V2-259 deliverable 12 (staged, 12 deliverables); PLAN-V2-260 deliverable 12(d) (staged, 12 deliverables).
- Open and not a deliverable: the PHASE-54 deletion has no owning package (`emit-landing` is built by none); it waits on a producer nobody owns, which the operator's selection of alternative (1) accepted. Owed outside, if the operator wants an owner named: whichever package is to build `emit-landing`.
