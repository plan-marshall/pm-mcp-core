# Landing Analysis: PLAN-V2-234 — The closeout of PLAN-V2-227: the window of an undelivered consultation and the wording the landing left unsaid

epic: pm-mcp-core-m2-m4-v2
workstream: WS-06
pr: #728 (merge commit `bd83f15af226bbeb663d6fe9b7d85034e0e5700e`, 2026-12-04)

> Landing record for one shipped plan. Written by the `analyze` verb (inbox scan, the sixty-fourth run, eleventh pass) after verifying the lane's claims against ground truth. The lane's message is `inbox/rb-v2-234-closeout-of-227-consultation-window-and-wording-001.md`; the lane is the runbook lane (harness `opencode`, model `deepseek-v4.1-flash/high`, guard unenforced). The landing is incomplete (`total_tokens`, `plugin_version` unknown), folded into the standing recurrence. Under R22 (standing-rules r8) only a blocker, major, false claim or test that cannot fail leaves this record; this landing has none, so nothing is staged.

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 — the window of the undelivered consultation, answer (A) close it in code | shipped-as-modified (a second specification file changes, by the operator's decision) | `TaskProtocol.java:280-298`: one reason-agnostic filter `!awaitsConsultationDelivery(task)` inside the `select` stream beside the pause and writer filters, so a barred task hides no later free task; `TaskProtocolOfferTest.openConsultationHoldsTheTaskBack` (`:271-295`) has seven cases (RESTART, DRAIN, START_FAILURE, WORKER_LOST, WAITED_AGAIN, BUDGET, EXITED_WITHOUT_SUBMIT: every reportable reason that requeues), each failing on the old code by reading, plus the control `deliveredConsultationKeepsTheTaskOfferable`; `TaskProtocolSubmitTest` is not in the diff; the three window sentences (`model-work.adoc:130-133`, `workflow-task.adoc:66,72-74`, `05-consultation.adoc:56`) and the § Offer bullet (`02-task-protocol.adoc:50`) say what the code does |
| D2 — the sentences and the test the landing left unsaid | shipped-as-specified | `ConsultationRefusal` Javadoc names the three uses; `workflow-task.adoc` `TaskCall` paragraph states the two `linkOf` refusals; `ScenarioScript.JSON_SHAPED_ARGUMENT` (`:289-290`) declares the population once, `shouldCoverEveryJsonReadingDirective` (`ScenarioScriptTest:565`) holds fixtures equal to it, the control `:573` can fail |

Files outside the Expected Surface: `02-task-protocol.adoc` (one bullet, on the operator's explicit decision; the spec's own (A) branch and its "no specification file other than `05-consultation.adoc`" Done-when contradict each other, L1-1). No schema file, POM or log record changed. The diff is 10 files.

## Three-Layer Analysis

One read-only leaf (`execution-context-level-3`, `orchestrator.analyze`) read the diff, the spec and the landing message; the orchestrator re-read the decisive claims at their lines (`TaskProtocol.java:280-298`, `workflow-consult.adoc:92-106`, `ConsultationService.reconcile`) and re-read the review gate (`review-gate --pr-number 728`: 0 threads, 0 body findings, merge allowed) and Sonar (`pullRequest=728`: 0 issues). By reading: no build, no test run, no write.

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity |
|---------|-------|---------|----------|
| L1-1 | Option (A) and the Done-when contradict each other: (A) adds a bar to the normative offer rule, the Done-when allows one clause in one specification file; the lane asked the operator (its question 3) and met the criterion as amended | checked | confirms |
| L1-2 | The reason list of the parameterized test omits EXITED_WITHOUT_SUBMIT, `pausePlan` and `offTrack`, which also requeue; the lane filled all three | checked | refutes |
| L1-3 | "exactly the consultations" occurs once at the head (`model-work.adoc:129`), not in three places; the duplicate of the submit-path statement was already gone at `54a39e26a`: the lane's "void at the head" holds | checked | confirms |

### Layer 2 — Implemented

Every deliverable traces to code and a test that can fail; see the table. Minors:
- `TaskProtocol.fence()` (`:850-873`, a separate requeue method, RESTART with the continuation kept) has no test of the window, and the release is proved only by the record's shape (`deliveredAt != null`), never end to end; the lane called the release half "covered obliquely" by `unavailableDeliveredToSuccessorAllowsReconsult`. The guard is reason-agnostic, so a coverage gap, not a defect.
- `pausePlanHoldsTheTaskBack` builds the protocol with no pause provider: it proves the guard on `pausePlan`'s requeue, not "a paused plan re-offers nothing".
- The scenario guard moved `requireNoJson` into one central gate: an unknown word carrying a JSON argument is now refused with "takes no JSON argument" instead of "is no directive"; no deliverable names it and no test pins the old message (not shown by reading).

### Layer 3 — Correct (minor and info only; recorded here, no deliverable)

- `doc/implementation-watch/model-work.adoc:172-182` (PM-WATCH-DISP-71) says the bar "is proved in `TaskProtocolOfferTest#openConsultationHoldsTheTaskBack`", but that test has one task in the queue and asserts only NO_TASK; the hazard's own subject (a barred task hides no later free one) holds by the filter's place in the stream, not by the cited test. Sentence stronger than the test.
- `TaskProtocol.java:290-298`: the Javadoc calls "an entry the record permits without a delivery place" fail-safe; the record couples only `deliveredAt` with `deliveredTo`, so a closed entry with both null is legal and would bar the task for good; the service never writes one (only `ConsultationService.java:201,449,585` construct entries) and `reconcile` does not repair it. Reachable only through stored data.
- **A liveness dependency this plan makes explicit** (`workflow-consult.adoc:96-104`): a requeued asker with an `open` entry is released only when `ConsultationService.answer`, `lost` or `reconcile` settles it; before this plan it was simply re-offered. The document says the server calls `reconcile` on its queue reconciliation tick, but the tick is now a liveness condition and the document does not say so. No production caller of `reconcile` or `lost` is in this repository (the assembly owns them): **owed outside**, to the assembly `plan-marshall-mcp`; not shown by reading.
- `workflow-task.adoc:38-46`: "what this repository does check is the free parameters of an operator act" is slightly stronger than `WorkflowEngine.linkOf` (`:937-949`), which checks presence versus absence only; the next sentence states the two refusals exactly.
- `workflow-scenario.adoc:405-411`: the Guards row ties only the accept half to the declaration; `retiredMemberLines` (`ScenarioScriptTest:80-86`) is a separate list of four; "misspelled" against "extra member" is cosmetic.
- The lane's residue, read: `store-schemas/16-task-queue.adoc:27` is not false (it points to § Offer for matching), only incomplete for a task with an undelivered consultation; `05-consultation.adoc:48` conflicts with `:50` and `:56` about delivery to a fenced asker's successor, a pre-existing conflict inside the section the plan edited (the guard is consistent with `:50`).

**Layer 3 verdict:** minor and info only; no defect a caller can reach by reading. **Not shown by reading:** the builds, the failing and mutation runs, whether the assembly calls `reconcile` and `lost` on every path, the `Traceability.adoc` lines.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md § Code Standards | assertion messages of 20 to 60 characters | conforms | 26 to 49 counted |
| CLAUDE.md § Code Standards | generators; literals only where the contract and said; `@DisplayName`; no AAA comments; no new fake; no generic catch; Optional only as a return type | conforms | `@EnableGeneratorController` added; queue ids and instants are fixture contract, said in a class comment |
| CLAUDE.md § Code Standards | no sentence stronger than the code | deviates (minor) | DISP-71 "proved"; "fail-safe" |
| spec Done-when | one specification file, one clause | deviates by decision | `02-task-protocol.adoc` (operator's answer 3) |

## Metrics and Anomalies

- Tokens: `unknown`; `plugin_version` unknown; executor 0.1.2235 (the lane started on 0.1.2228 skew, the operator regenerated it).
- Duration: coderabbit refused on quota at 22:52 UTC and reviewed after the 90-minute window; one daemon timeout (1097 s learned bound, re-run with `--timeout 1800`); one flake (`BuildLogBoundsTest`, untouched `pm-core`, passes alone); one SonarCloud 500 on the upload.
- Anomalies: the lane's rule breaks, stated by it: one `ls -la`, one `cp`, one executor call from the worktree (`asciidoc verify-links`); six operator questions; **a stray post-merge pre-commit rewrite of `SubWorkflowExecutionTest.java` (a file of PLAN-V2-243's #725) carried in the open pull request #734**, labelled `skip-bot-review`, on the operator's selection "3, but use skip-bot-review as pr label"; it waits for the operator's word, it is outside any plan (a whitespace-only rewrite of one test file; its checks read green on the PR).

## Routing and Merge Behavior

- Review: `coderabbit` reviewed `9dd4be70` (four findings, three fixed in `0e957e24`, the derived-population refactor implemented on the operator's word in `10b5ad79`, one nitpick declined with a reason) and `10b5ad79`; the merge head `51bff07a` is a merge of `main`, covered by the review that stands; `sourcery` refused on budget. Re-read: 0 unresolved threads, 0 body findings, merge allowed, equal to the landing.
- CI/merge: merged through the merge queue as `bd83f15a`.
- Sonar: `sonar_open_new_issues=0` against the plain-HTTP read `pullRequest=728` (issues 0): equal.

## Reconciliation Actions

- [x] row `status` → `shipped`; `pr` `728`; `landing` `landings/PLAN-V2-234.md`; `plan_marshall_plan_id` `v2-234-closeout-of-227-consultation-window-and-wording`
- [x] epic.md narrative reconciled
- [x] nothing staged: no blocker, major, false claim that misleads, or test that cannot fail (R22); every minor stays in this record
- [x] resume anchor updated; `queue-view.md` regenerated

## Follow-Ups

- Owed outside, to the assembly: `ConsultationService.reconcile` and `lost` must run on every path that can leave an asker's consultation `open`; the tick is a liveness condition since this plan (the document `workflow-consult.adoc:96-104` does not say so).
- PR #734 (the `SubWorkflowExecutionTest` rewrite) is the operator's to merge or close.
