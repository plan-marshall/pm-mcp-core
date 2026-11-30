# Landing Analysis: PLAN-V2-227 — Closeout of PLAN-V2-202 (the consultation submit)

epic: pm-mcp-core-m2-m4-v2
workstream: WS-06
pr: #683 (merge commit `26217f31902176adfa8077f5e89e46f46dfd5821`, base `3fbf2389`, runbook lane, analysed on the fifty-sixth run, 2026-11-30)

> Landing record for one shipped plan. Lives at `landings/PLAN-V2-227.md`.

## Deliverable Fidelity vs Spec

Both deliverables are met as the lane reports. The corroboration read the PR (`state: merged`, merge commit equal to the lane's), the diff (14 files, +77/-52) and the review numbers (`runbook_lane review-gate --pr-number 683`: 0 unresolved threads, 1 review-body finding, matching the landing; the lane's `handled=1` could not be re-read because the run's `finding:` lines are gone: **not re-verified**, not a difference).

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1(a) sweep and the stale `ConsultationRefusal` clause | shipped-as-specified | re-run of the sweep at `1f1ae2dc` gives 29 lines = 19 `doc/` + 3 `pm-core` + 7 `pm-workflow`, the lane's split (1 stale, 25 not stale, 3 history ADRs) holds; `ConsultationRefusal.java:13-15` no longer names "validating a submit" |
| D1(b) the retired member refused for the four JSON directives | shipped-as-specified, one unplanned reorder | `ScenarioScriptTest` `retiredMemberLines` (:79-86) and `shouldRefuseRetiredMemberForEveryJsonDirective` (:516-534); `ScenarioScript.java:543-549` says "retired"; the reorder is below |
| D1(c) the undelivered consultation | finding, no production change (as specified) | confirmed by reading, see Layer 2 |
| D2(a)-(d) owner and sentences | shipped-as-specified | `model-work.adoc:138-147` (PM-WATCH-DISP-78 owner as a condition), `Traceability.adoc:3435-3437`, `workflow-task.adoc:40-43`, `workflow-scenario.adoc:100-102`; the phrase "no staged plan of this ledger owns it" appears nowhere in `doc/` |
| D2(e) read and left | shipped-as-specified | no `doc/specification` path in the diff |

## Three-Layer Analysis

Read by one read-only leaf (`execution-context-level-3`, `orchestrator.analyze`), one leaf per landing; the orchestrator re-read the points marked "re-read" at their `file:line` before recording them.

- **Dispatch:** one read-only leaf per landing — reason: reading the merged code and the four documents is the depth the dispatch rule exists for, and a second landing (147, 56 files) was read in parallel in its own context.
- **Verdict:** layer 1 findings (two minor); layer 2 findings (three minor, one info record); layer 3 clean (one minor unspecified behaviour, pinned by a test).

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence |
|---------|-------|---------|----------|----------|
| L1-1 | The spec's premise that the `ConsultationRefusal` enum is "the refusal names of following a consultation link, nothing more" is imprecise: `ConsultationService.answer` uses the same enum (`INVALID_LINK_ARGS`, `:238`), so the new Javadoc under-describes it. The lane declined the same request from sourcery with a reason that follows the spec's own wording. | checked | confirms | `ConsultationRefusal.java:13-15` (re-read), `ConsultationService.java:238` (leaf) |
| L1-2 | The owner of PM-WATCH-DISP-78 is a condition in a repository without an epic, not a trackable plan: the premise "a guard without an owner is the defect" is only partly met. The entry also states the submit-path test twice (redundant, not wrong). | checked | confirms | `model-work.adoc:138-147` (leaf) |

**Layer 1 verdict:** findings — 2 (minor). No spec claim is persisted: the leaf's claims name no staged spec of this corpus.

### Layer 2 — Implemented

| Deliverable | Code trace | Test that can fail | Unexplained file / unborne claim | Verdict |
|-------------|------------|--------------------|----------------------------------|---------|
| D1(a) | `ConsultationRefusal.java:13-15` | the sweep, by `git grep` | none | checked |
| D1(b) | `ScenarioScript.java:543-549` (re-read) | `ScenarioScriptTest#shouldRefuseRetiredMemberForEveryJsonDirective`; fails at `1f1ae2dc` because the message says "unknown" | the reorder (L2-1) | checked |
| D1(c) | `TaskProtocol.java:280-287` (select takes `QUEUED`), `:386-402` (submit reads no consultation), `:970-976` (endAttempt requeues, `consultations[]` untouched), `ConsultationService.java:200-212` (OPEN with `deliveredAt == null`, asker `CONSULTING`), `QueueTaskRecord.java:806-808` (only the pair invariant) — all re-read | none (a finding) | none | checked |
| D2 | the four documents above | link targets resolve (`model-work.adoc:125` anchor) | none | checked |

- **L2-1 (minor):** the retired-member check now runs BEFORE the scalar-shape check (`ScenarioScript.java:543-549`, re-read): the accepted script set is unchanged (both refuse), only the diagnostic for a structured retired value differs. No deliverable asked for it; it came from the coderabbit comment (fix `6718c980`) and is pinned by `shouldRefuseRetiredMemberBeforeValueShape` (`:536-548`).
- **L2-2 (minor):** `workflow-task.adoc:40-43` (re-read) now says the closed-schema check "lives" in the assembly's submit wire. Nothing in this repository shows that; the engine's own check of an operator act's free parameters (`WorkflowEngine.java:852-858`, re-read) is a different path. The statement is asserted, not shown by reading; the lane's own F1 is the same point.
- **L2-3 (minor):** `workflow-scenario.adoc:405-408` (the Test/Guards row) still says "a script naming the removed `consultation_ids` refused", not "every JSON-reading directive" and not "retired"; and no test pins that a misspelled `consultation_id` is ACCEPTED, so the new sentence at `:100-102` has no matched control.
- **L2-4 (info):** the finding D1(c) is TRUE: a requeued asker with an open, undelivered consultation can be re-offered (`select`), acknowledged (`:364-374`) and submitted (`:386-402`) before the answer arrives, so "exactly the consultations delivered" (DISP-78, `workflow-task.adoc`, `doc/specification/model-work/05-consultation.adoc:53-54`) does not cover that window. The lane changed nothing and wrote it in no document; the landing says "the orchestrator decides" (staged below).
- **L2-5 (info):** the only files no deliverable explains are the 7 formatter files the Done-when allows (`AuditEventTest`, `Routing`, `RoutingTest`, `HuggingFaceSourceRepositoryTest`, `LfsBatchClientTest` are import reorder, blank lines or re-indent; `Awaited.java:38-39` and `CorrelationIds.java` are production files of `pm-runtime`, whitespace only), committed apart in `63678808`. The Done-when scopes the "no production class" rule to `pm-workflow`, so it is met.

**Layer 2 verdict:** findings — 3 minor, 2 info.

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| none | | | | |

The retired check throws `IllegalArgumentException` through `refused(...)` (prefix `line N: `), which the surrounding `catch (IOException)` does not rewrap. **Layer 3 not shown by reading:** the formatter-rewritten line length of one test literal (~123 columns); the lane reports the pre-commit gate green. **Layer 3 verdict:** clean.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md Code Standards | every assertion carries a message of 20 to 60 characters | conforms | `ScenarioScriptTest.java:516-548`, six messages of 36-45 characters |
| CLAUDE.md Code Standards | no AAA comments; `@DisplayName`; `@ParameterizedTest` for 3+ variants | conforms | the two new methods |
| CLAUDE.md Code Standards | a literal stays only where it is the contract | conforms with a note | the file's own class-level comment declares every datum a contract; the job and role ids are not strictly one |
| spec Done-when | no production class of `pm-workflow` except the Javadoc; no specification/schema | conforms | `pm-workflow/src/main`: `ConsultationRefusal.java` only |
| CLAUDE.md | no ADR, dependency, plugin, log record, stored format | conforms | none in the diff |

## Metrics and Anomalies

- Tokens: unknown (the harness reports none). Duration: not reported.
- Anomalies: the base-sha worktree had no executor (`executor_in_worktree: absent`), so "fails at `1f1ae2dc`" is proved test-first at branch head `3fbf2389`, whose three files are byte-identical to `1f1ae2dc` (the lane's own account, §7 of its message; the diff stat the lane gives is consistent). `guard: none on this harness`.

## Routing and Merge Behavior

- Review: coderabbit (required) reviewed `63678808` with a marker-bearing summary; its one actionable comment fixed in `6718c980`. sourcery (optional) approved `78b8c90d`; two Javadoc requests declined with a stated reason. `review-gate` re-read: 0 unresolved threads, 1 body finding (matches); `handled` **not re-verified**.
- CI/merge: merged through the queue, merge commit as the lane reports. Sonar: the lane reports `0` (`java:S5778` ×2 fixed in `78b8c90d`); this analysis did not measure it (**not re-measured**).

## Reconciliation Actions

- [x] row `status` → `shipped`; `pr` `#683`; `landing` `landings/PLAN-V2-227.md`; `plan_marshall_plan_id` `rb-v2-227-closeout-of-202-consultation-submit`
- [x] leftovers (L1-1, L1-2, L2-1 to L2-4) staged as one plan (see `epic.md`, queue annotation)
- [x] owed outside: the assembly's `QuestionStub` still requires the removed `consultation_ids` (`pm-e2e/.../QuestionStub.java:1881`, `:2165-2167`; unchanged owed item)
