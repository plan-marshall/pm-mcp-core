# Landing Analysis: PLAN-PV-03 — The merge and the enqueue bound to the head, the queue membership and the closed refusal class

epic: pm-mcp-core-providers
workstream: WS-02
pr: #871 (https://github.com/plan-marshall/pm-mcp-core/pull/871), merged at `bcccd6de336665500db27b357ee3fc727997724d`

> Landing record for one shipped plan. Written by `analyze` (inbox scan) from the message
> `rb-pv-03-ci-merge-enqueue-and-refusals-001.md`, after verifying its claims against git, the PR, the lane's own
> progress file and the merged tree. The message is a lead, not a fact.

## Deliverable Fidelity vs Spec

Corroborated: PR #871 reads `merged` through `ci pr view` with the merge commit above; the squash commit has ONE
parent and 25 files (+2603/-104). The lane is `runbook`; its evidence set was read: the progress file
`.plan/temp/rb-pv-03-ci-merge-enqueue-and-refusals/progress.md` (46 lines) corroborates the lane's own account of
gates, Sonar and review. `.plan/temp/guard.log` does not exist (the harness reports `guard: none`).

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 `ci.merge` bound to the expected head | shipped, with caveats (L2-3 blank head untested; L3-9 null head; L3-10 non-idempotent 200 answer) | `CiProvider.merge`, `MergeMethod`, `MergeOutcome`, `GitHubClient.merge` (`:389`), `GitLabClient.merge` (`:249`), `GitHubOperation.MERGE`, adapters and their tests |
| D2 `ci.enqueue` and `ci.queue-membership` | shipped, with caveats (L3-7 head-moved texts of the GitHub GraphQL enqueue are guessed; L3-6 and L3-11 error mapping) | `node_id` read, `GitHubClient.mergeQueueEntries`, `merge-queue-entries.graphql`, `QueueMembership`, `GitLabClient.mergeTrainAdd`, adapters and tests |
| D3 the closed refusal class | shipped, with defects (L3-4, L3-5) and an overstated evidence claim (L2-2) | `MergeRefusal` (12 members, per-forge rows), the follow-up reads in both adapters, `MergeRefusalTest`, table-walk tests, ADRs `provider-ci/016` and `017`, PM-WF-13 lines in `doc/Traceability.adoc` |

The lane put all three deliverables in ONE commit (`cabbd762`, then fixes); the spec asked for one commit per concern.
The lane's own self-review records this ("the three deliverables share one file set"); it is a process deviation
that the squash merge hides, recorded here, not a defect of the code.

## Three-Layer Analysis

- **Dispatch:** one read-only leaf (`execution-context-level-3`, `orchestrator.analyze` surface, `[DISPATCH]` record from
  `effort resolve-target`) — reason: every full-ship landing gets its own leaf. It read the merge commit with
  `git show bcccd6de:<path>`; no write, no build, no test run.
- **Verdict:** layer 1 findings (3: one major premise, one minor, one info); layer 2 findings (6: one major claim, three
  minor, two info); layer 3 findings (4 major, 11 minor, 4 not shown by reading). No blocker.
- **Re-read by the orchestrator at the cited lines of `bcccd6de`** (every point below marked *re-read* was opened
  at its `file:line`; the others are unverified leads of the leaf): `GitHubCiProvider.queueState` (`:447-454`),
  `GitLabCiProvider.queueState` (`:416-424`), `GitLabCiProvider.behindOf` (`:430-440`), `GitHubCiProvider` follow-up
  switch (`:425-437`), the blank-head refusal (`:306-309`), `HEAD_MOVED_MARKERS` (`:96-97`), the whole `MergeRefusal`
  row table (`:128-152`) and `Row` record (`:93`), ADR `017` lines 5-8, 37-43, 69-74 and 114-121,
  `GitHubClient.merge` (`:392-399`) and the GraphQL error-type switch (`:788-795`), `GitLabClient.REFUSAL_STATUSES`
  (`:70`) and the `squash` body field (`:250-253`), and the specification diff
  (`doc/specification/state-catalogue/07-plan-finalize-merge-post-run.adoc`, line lengths 1076→1308 and 2106→2322).
  ADR `016` is `016-the-merge-and-the-enqueue-carry-the-expected-head-to-the-forge.adoc` (the leaf cited a mistyped name).

### Layer 1 — Specified

| # | Severity | Finding |
|---|----------|---------|
| L1-1 | major | The D3 premise "one follow-up read repairs an ambiguous `405` or `422`" is unsound for GitHub: GitHub's `mergeStateStatus` has no pending-check, missing-review or queue-required value (`BLOCKED` lumps them), so the follow-up can never yield `queue_required`, `checks_pending` or `review_required`; only the text table can (`GitHubCiProvider.java:425-437`, *re-read*). The spec asked for a single mechanism the forge cannot support. |
| L1-2 | minor | "GitLab's project setting decides the merge method" ignores the `squash` field the code sends; the value domain of the derived fact `merge_methods_allowed` for GitLab against the contract's `{squash, merge, rebase}` is stated nowhere. |
| L1-3 | info | "A refusal added to a provider without a row fails the test" holds at STATUS granularity only; a reworded text at a covered status is not caught (ADR `017` states this, *re-read*). |
| L1-4 | info | The premises about `Result.failed` mapping `405/406/409/422` to `REJECTED` and about the GitLab merge answer without `merge_commit_sha` hold. |

### Layer 2 — Implemented

| # | Severity | Finding |
|---|----------|---------|
| L2-1 | info | All three deliverables trace to code and to tests that can fail (the lane's base run at `a88b9446` failed at test compile on the absent types, per its progress file). |
| L2-2 | major | **A claim outruns the evidence** (the spec's own Done-when clause). `MergeRefusal.java:143` says the GitLab rows are "recorded from GitLab's wire messages" and ADR `017` lines 5-8 say the table rests on "the wire messages the module already records". Only the GitLab `409` sha text and the `400` "merge trains are not enabled" were recorded before this plan; the `405`, `406` and `422` rows have no recorded response. ADR `017` lines 114-116 list "the GitHub `405` texts and the GitLab `400`/`422` texts" as the assumptions: it omits the GitLab `405` and `406` rows and includes the recorded `400`. ADR `016` states that no recorded response was available, which contradicts `017`. *Re-read.* |
| L2-3 | minor | The blank-expected-head refusal exists on all four write paths (`GitHubCiProvider.java:306-309` *re-read*) but no test drives a blank head; only the foreign-origin refusal is tested. |
| L2-4 | minor | The R05 "condense and point" reduction of `07-plan-finalize-merge-post-run.adoc` was not carried out: the two touched table lines GREW (1076→1308 and 2106→2322 characters) and only two words were removed. *Re-read.* |
| L2-5 | minor | `GitHubClient.graphql()` now maps `FORBIDDEN` / `INSUFFICIENT_SCOPES` / `UNAUTHORIZED` to `PERMISSION_DENIED` (formerly `REJECTED`) for every GraphQL caller (`:788-795`, *re-read*), and the public `MergeQueueEntry` record was removed; neither is named by a deliverable or the landing narrative. |
| L2-6 | info | "`closed` and `merged` are mapped" holds only through the follow-up read; `MergeRefusalTest.everyMemberHasARow` hard-codes the seven-member set it checks, so it mirrors the table rather than guards it. |

### Layer 3 — Correct

Carried over from PLAN-PV-02, all three **still present** and untouched by this plan (re-read at `bcccd6de`):

| # | Severity | Finding |
|---|----------|---------|
| L3-1 | major | (PV-02 L3-1, unchanged) `GitHubCiProvider.queueState(payload, queueRequired)` (`:447-454`, called at `:295`) never reads `pr_state`: a MERGED or CLOSED pull request with no queue entry on a base that requires the queue answers `UNOBSERVABLE` forever, where GitLab answers `NOT_QUEUED`. |
| L3-2 | major (as recorded for PV-02; the leaf reads it as minor) | (PV-02 L3-2, unchanged) `GitLabCiProvider.behindOf` (`:430-440`) answers `behind=false` for every status except `need_rebase` (true) and `unchecked`/`checking`/`preparing`/absent (null): `conflict`, `blocked_status`, `draft_status`, `not_open`, `ci_must_pass` and the rest yield `false` though they say nothing about ancestry. |
| L3-3 | minor | (PV-02, unchanged) `GitLabCiProvider.queueState` tests `!membership.complete()` before the value (`:420`), so a found car on a page-capped read is `UNOBSERVABLE`; the new `queueMembership` reports it as queued with `complete=false`, so the two reads disagree. |

New in this landing:

| # | Severity | Finding |
|---|----------|---------|
| L3-4 | major | GitHub `405` text containing "required status check" maps to `CHECKS_PENDING` unconditionally (`MergeRefusal.java:135`, *re-read*). A FAILING required check is worded the same, so it routes to evidence-wait instead of the `checks_failed` route; neither forge's table has a `CHECKS_FAILED` row. |
| L3-5 | major | GitLab "merge trains are not enabled" (rows `:144` and `:148`, *re-read*) maps to `QUEUE_REQUIRED`, but it can occur only on the merge-train add, where it means the queue is UNAVAILABLE, not required. The specification routes `queue_required` to re-enter and dispatch `ci.enqueue` again, so the same refusal repeats until the retry budget is spent; ADR `017` (`:69-74`, *re-read*) accepts the loop. A wrong reason, by design. |
| L3-6 | not shown | GitLab `406`/`422` "cannot be merged" map to `CONFLICT` with no follow-up read (rows `:146`, `:150`, *re-read*). Whether GitLab uses that text for a non-conflict unmergeable state (needs rebase, unresolved discussions, pipeline) is not shown by reading. |
| L3-7 | not shown (reported as a defect risk) | The GitHub enqueue head-moved detection rests on two guessed GraphQL texts, "head branch was modified" and "expected head oid" (`GitHubCiProvider.java:96-97`, *re-read*). The test `enqueueHeadMoved` reuses the REST `409` sentence as a GraphQL error, and ADRs `016`/`017` do not list it as an assumption. A miss returns `not_mergeable{unknown/blocked}` (hand back) instead of `head_moved` (re-enter). |
| L3-8 | minor | The follow-up read never compares the observed head sha with the expected head (GitHub `:399-411`, GitLab `:356-397`): a moved head arriving as `405`/`422` or a status-0 error with unmatched text is classified by merge state, not as `head_moved`. |
| L3-9 | minor | A null expected head or null method throws NPE at `isBlank()` / `wireName()` instead of `REJECTED`; the contract documents "never blank" but declares no `@Nullable` and has no null guard. |
| L3-10 | minor | A `200` merge answer with an empty or non-object body, or with neither sha nor `merged:true`, returns `FAILED` after the forge may already have merged (`GitHubClient.java:397`, *re-read*; GitLab likewise). The caller must observe before retrying; no note says so. |
| L3-11 | minor | The default GraphQL error type maps to `REJECTED` (`:793`, *re-read*), and the enqueue turns `REJECTED` into `Refused(0, text)`: a `RATE_LIMITED` or transient service error becomes `not_mergeable` and fires a follow-up read into a rate limit. |
| L3-12 | minor | `400` is in `REFUSAL_STATUSES` for GitLab (`:70`, *re-read*), so a generic `400` (a bad parameter) becomes `not_mergeable{unknown}`, not a failed Result. |
| L3-13 | minor | `mergeQueueEntries`: a data answer whose `repository` is null passes the `containsKey` test (`:437`, *re-read*) and falls to `connection == null`, answered as confirmed-absent (`complete=true`). The tail of that branch was not re-read: **unverified lead**. |
| L3-14 | minor | `merge_methods_allowed` is one `Set` fixed at provider construction but a per-project fact (`GitLabCiProvider.java:98,122,272`); the two-argument constructor refuses every merge as `method_not_allowed`, which misreports a missing wiring as a protection refusal. ADR `016` records the consequence. |
| L3-15 | minor | `UNSTABLE` maps to `CHECKS_FAILED` and `HAS_HOOKS` to `BLOCKED` (`:434-435`, *re-read*), both mergeable states, so a refusal carrying them gets an arbitrary class; ADR `017` documents it. |
| L3-16 | not shown | Any `409` is `head_moved` regardless of text on both forges; whether a forge uses `409` for another cause is not shown by reading. |
| L3-17 | not shown | GitLab sends `squash=true|false` on every merge (`GitLabClient.java:252`, *re-read*), overriding the merge request's own setting; the effect on a project with `squash_option` never/always is not shown by reading. |
| M-1 | info | The expected-head binding is present on all four write paths (GitHub `sha` and `expectedHeadOid`; GitLab `sha` on merge and merge-train add) and a blank head is refused before any call: **no defect** (the leaf's point (e)). |

### Conformance to the Project's Own Rules

| Rule (CLAUDE.md, Code Standards) | Verdict | Evidence |
|---|---|---|
| A record of four or more components carries `@Builder` | **deviates** | `MergeRefusal.Row` (`MergeRefusal.java:93`, *re-read*) is a public record of four components (forge, status, fragment, refusal) with no `@Builder`. `MergeOutcome` (3) and `QueueMembership` (2) are fine. |
| Absence is `Optional` on return, `@Nullable` elsewhere | conforms | `MergeOutcome` has `@Nullable` components and `Optional mergeCommit()`; minor oddity: `WriteAnswer.Refused` null-checks a non-`@Nullable` String. |
| No generic catch, no `@SuppressWarnings`, `failOnWarning` | conforms | the diff adds none (the leaf's diff grep is empty). |
| Logging holders and `CuiLogger` | conforms | nothing logged, so no record owed (R12 does not apply). |
| `@NullMarked`, documented public types | conforms | no new package; new public types carry Javadoc. |
| JUnit 5 only, EasyMock, no new hand-written fake | conforms | no Mockito/Hamcrest/`Random`/`UUID` in the added lines. |
| Test data from `cui-test-generator` | conforms | some bare forge-text literals lack the one-line "this is the contract" comment (minor). |
| Every assertion carries a 20-60 character message | not shown | a single-line scan found none out of range; multi-line calls were not scanned and the guard test was not run. |
| No dependency or plugin change | conforms | no `pom.xml` in the 25-file diff. |

## Minors kept here (no deliverable)

Under the `default` profile the minors stay in this record: L1-2, L1-3, L2-3, L2-4, L2-5, L2-6, L3-3, L3-8 to L3-15,
the `@Builder` deviation, the one-commit deviation and the assertion-message scan not run. L3-6, L3-7, L3-16 and L3-17
are leads not shown by reading and are kept as watches, not findings.

## Metrics and Anomalies

- Tokens: `unknown` (the harness measured none) — an unobserved fact, not a zero. `plugin_version: unknown` as well. Harness `opencode`, model `deepseek-v4.1-flash/high`, effort `high`, executor `0.1.2266`.
- Gates (the lane's progress file; not re-run): `verify -Ppre-commit` and module tests green on the three modules (509 tests), coverage green at `519454f1` (513 tests). The whole-reactor `verify` failed on `pm-core`'s `DocumentationScanTest` / `MarshallPluginScanTest` on the BASE tree; the lane calls this an environment-dependent `@TempDir` discovery failure, an **unverified lead**.
- Rule-break, the lane's own account: the first edits were written into the MAIN checkout by mistake and moved to the worktree with `git diff` / `git apply`; the main checkout was restored. Not corroborated.
- Sonar (the lane's account): the first head `e3920403` failed the quality gate on 7 issues (1 bug S2583, S1192 x3, S6878 x2, S1130), fixed in `f4c9418e`, then 0 at `16efa0e5` and `62694a5a`; none dismissed. The orchestrator's re-read is **not re-verified** (`undecidable` for a merged pull request, as for PV-02).
- Anomaly: the progress file records a CodeRabbit review with 6 inline findings and 1 nitpick, all handled, while the landing keys say `review_body_findings_total=0` and `review_body_findings_handled=0`; the same narrative-versus-key inconsistency as PLAN-PV-02, recorded as a lead, not a false claim. Sourcery (optional) refused on quota until 2026-12-21.

## Routing and Merge Behavior

- Review: `review-gate --pr-number 871`, re-read 2026-12-12: 0 unresolved threads, 0 body findings, `merge_allowed: true`, `all_handled`. The landing says 0 and 0, so there is no difference. `review_body_findings_handled` is not re-verified separately.
- CI/merge: merged through the merge queue at `bcccd6de`; `cleanup_owed=false`; the lane's progress file records the worktree removed and the branch pruned (its own account).
- Collisions: PLAN-PV-09 (running) is module-disjoint (git); `doc/Traceability.adoc` is the one shared file. No collision observed. The landing was based on `origin/main` `aa3e404c` after one merge of `main` into the branch.

## Reconciliation Actions

- [x] row `status` → `shipped` — `orchestrator queue --transition PLAN-PV-03 --status shipped`
- [x] row `pr` stamped (`871`)
- [x] row `landing` stamped (`landings/PLAN-PV-03.md`)
- [x] row `plan_marshall_plan_id` stamped (`pv-03-ci-merge-enqueue-and-refusals`, from the sender `rb-pv-03-ci-merge-enqueue-and-refusals`)
- [x] epic.md narrative reconciled: Open Defects (L3-4, L3-5, L2-2, the incomplete landing, the layer-3 minors), the two PV-02 defects re-confirmed, Watches (L3-7, L1-1), queue annotation
- [x] inbox message archived, then `archive-plan`
- [x] resume anchor updated, `queue-view.md` regenerated

## Follow-Ups

Routing applied: the `default` plan profile (`standards/plan-profiles/default.md`, Handling leftovers).

- **Layer-3 majors, reported to the operator in the same turn and NOT staged:** L3-1 and L3-2 (carried from PV-02, now in MERGED code and not fixed by PLAN-PV-03), L3-4 and L3-5 (the mis-mapped refusal rows) and the layer-2 major L2-2 (the overstated evidence claim). They all sit in `GitHubCiProvider`, `GitLabCiProvider`, `MergeRefusal`, ADRs `016`/`017` and their tests, which PLAN-PV-04 extends: a fix plan would be sequenced before PLAN-PV-04 and never paired with it. PLAN-PV-04 already holds five deliverables (the hard cap, R22), so the residue cannot be appended to it. Whether to stage a fix plan (or fold part of it into PLAN-PV-04 against R22), or leave it, is the operator's word.
- **L3-7** (guessed GraphQL texts) is a Watch for PLAN-PV-04 and for the closure plans that consume `head_moved`.
- **L1-1** (the single follow-up read cannot repair GitHub's ambiguous 405) is a Watch for PLAN-CL-55, which routes the classes.
- **Incomplete landing** (`total_tokens`, `plugin_version` unknown) — an Open Defect; the manual paste may still surface what the inbox did not.
