# Landing Analysis: PLAN-PV-16 — the GitHub refusal reading

epic: pm-mcp-core-providers
workstream: WS-02
pr: #1003 (https://github.com/plan-marshall/pm-mcp-core/pull/1003), merged at `446ae469e56eb1311cf17fcb646150bf91c6b77f`

> Landing record for one shipped plan. Written by `analyze` (inbox scan) from the message
> `rb-pv-16-github-refusal-reading-001.md`, after verifying its claims against git, the PR and the merged tree. The message
> is a lead, not a fact. PLAN-PV-16 is the specialised leftover plan of the GitHub merge and enqueue refusal reading (R22
> point 3, s3): the GitHub half of watch PLAN-PV-03 L3-7, the watch PLAN-PV-03 L1-1 and the GitLab `422` row (L3-6).

## Deliverable Fidelity vs Spec

Corroborated: PR #1003 reads `merged` through `ci pr view` and `ci pr queue-state` (merge commit above, merge-group run
`49879527817` completed with `success`), 17 files (+521/-111) in `pm-provider-ci`, `pm-provider-github`, `pm-provider-gitlab`,
`doc/Traceability.adoc` and `pm-runtime`; no POM, `.properties` or `.schema.json` is touched. The lane is `runbook`
(harness `opencode`, model `deepseek-v4.1-flash/high`, effort `high`; `plugin_version` and `total_tokens` are `unknown`);
`guard: none on this harness (unenforced)`. The message counts `deliverables_done=3` of 3.

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 a moved head on a GitHub enqueue is read from the head | shipped as specified | `refusedOutcome` (`GitHubCiProvider:906-926`, *re-read*): a marker or a `409` first, then the table row, then the one follow-up read; a status-0 refusal whose observation `headSha` differs from the expected head is `headMoved`, a failed read with no marker is `UNKNOWN`. The REST `409` path returns before any read. Tests `enqueueObservationReportsAnotherHead`, `enqueueObservationReportsExpectedHead`, `enqueueHeadMoved`, `enqueueFailedFollowUpReadIsUnknown` and `merge409WithoutMarkerIsHeadMoved` assert the request counts. ADR `provider-ci/017` and the guide are amended. |
| D2 the ambiguous `405` from the forge's state | shipped; the document half is untested (L2-1) | The observation document selects `reviewDecision` and `commits(last: 1) { nodes { commit { statusCheckRollup { state } } } }` (`pull-request-observation.graphql`, *re-read*); `blockedRefusal` (`GitHubCiProvider:972-985`, *re-read*) maps `REVIEW_REQUIRED`, rollup `PENDING`/`EXPECTED`, `FAILURE`/`ERROR` and neither. `queue_required` stays the table row's only source (the outline's decision, ADR `provider-github/002`). Seven mapping rows, the absent members and the missing `mergeStateStatus` are tested. `PULL_REQUEST_READ` was widened (`GitHubOperation:42-50`, *re-read*), which the spec's out-of-scope list ("a changed credential model") did not allow for (L1-2). |
| D3 a GitLab `422` classified from the merge request | shipped as specified | The `GITLAB 422 "cannot be merged"` row is gone from `MergeRefusal`; `GitLabCiProvider` is untouched. `merge422CannotBeMergedFromDetailedMergeStatus` (`ci_must_pass`, `conflict`, `need_rebase`, request count) and `merge422FailedFollowUpReadIsUnknown`; `MergeRefusalTest.walksTheTable` and `refusalSetMatchesTheTable` drop the `422`. |
| Done-when | met for the one condition it names | It names only the GitLab `422` (L1-1); the per-deliverable test lists carry D1 and D2. |
| build, review, Sonar | reported met | `verify` 18,839 tests, CI green at `ec2a82a7`, Sonar 0 open issues and gate OK are the message's; not re-run. |

Surface: the 13 declared entries were all touched. **Four files changed that no declared entry names:** the new ADR
`provider-github/002` (D2(e) asks for it, so explained), `GitHubOperation.java` and `GitHubOperationTest.java` (the
operator-authorised permission widening, see Operator questions of the message), and `pm-runtime`'s
`OutboundCallsArchTest.java` (operator-authorised, no deliverable, L2-4). `GitLabCiProvider` is correctly untouched. The
message names all four and the operator's two answers; the spec was not amended for them. This is the realized-minus-declared
difference of the surface-delta read, computed by hand because the lane supplied no path lists (`landing-check`
`surface_delta: unmeasured`).

## Three-Layer Analysis

- **Dispatch:** one read-only leaf (`execution-context-level-3`, `orchestrator.analyze` surface, resolved by `effort
  resolve-target`) — reason: every full-ship landing gets its own leaf. It wrote nothing and ran no build or test. It did not
  read GitHub's schema, the assembly's token minting or any live forge.
- **Verdict:** layer 1: one **major** (the credential premise against the spec's own constraint), two minors, the hypotheses not
  shown by reading; layer 2: one **major** (the document has no test that can fail), minors; layer 3: **no blocker**, one
  **major** that only a live forge can settle (the rollup reads all checks), minors.
- **Re-read by the orchestrator at the cited lines of `446ae469e`:** `GitHubCiProvider:900-985` (the refusal path and the
  `blockedRefusal` mapping, head precedence over state at `:920-924`), `pull-request-observation.graphql` (the whole document),
  `GitHubOperation:40-55`, `GitHubClient:1672-1695` (`graphql`: any `errors` entry fails the result, `FORBIDDEN` and
  `INSUFFICIENT_SCOPES` as `PERMISSION_DENIED`), and `GitHubClientTest:600-640` (the only reference to the document is
  `assertEquals(Optional.of(GitHubClient.PULL_REQUEST_OBSERVATION), …)` at `:620`, which compares the resource with itself).
  Not re-read, kept as leads of the leaf: the `GitLab` test bodies, `GitHubCiProviderTest` row-by-row, the ADR bodies, the
  `OutboundCallsArchTest` hunk, and every build, coverage and mutation result.

### Layer 1 — Specified

| # | Severity | Finding |
|---|----------|---------|
| L1-1 | minor | The Done-when names only the GitLab `422` (D3). D1 and D2 have no Done-when condition, so the stated gate cannot fail for two of three deliverables; their (c) and (d) test lists stand in. |
| L1-2 | **major** | The HYPOTHESIS "`reviewDecision` and `statusCheckRollup` are readable with the credential the observation already uses" is refuted in effect: `PULL_REQUEST_READ` had to take `checks: read` and `statuses: read` (`GitHubOperation:42-50`). The spec lists "a changed credential model" as out of scope and never names a permission change, so the premise and its constraint contradict each other. Persisted: claim 6 is `contradicted`, `rescoped: no` (the lane absorbed it by the operator-selected widening, the spec text was not amended). |
| L1-3 | minor | The Objective says the queue requirement is read from observation fields; D2(b) left `queue_required` to the outline, which kept the table row (ADR `provider-github/002`). The Objective overclaims. |
| L1-4 | minor | D2(b) lists `CHANGES_REQUESTED` and gives no mapping; the code maps it to `blocked`, while GitLab maps `requested_changes` to `review_required` (`GitLabCiProvider` `STATUS_ANSWERS`). The cross-forge routing is neither specified nor tested. |
| L1-5 | info | The OBSERVED premises hold at the merge parent (the status-0 refusal, the expected head, the `422` row mapping to `CONFLICT`, `AMBIGUOUS_REFUSAL_STATUSES`). Not shown by reading: that a `BLOCKED` state with a pending required check carries rollup `PENDING`/`EXPECTED`, that a missing review carries `REVIEW_REQUIRED`, and that GitLab answers `422` for non-conflicts (claim 12, persisted `unverifiable`). |

### Layer 2 — Implemented

| # | Severity | Finding |
|---|----------|---------|
| L2-1 | **major** | No test can fail if `reviewDecision` and the `commits(last: 1) { … statusCheckRollup { state } }` selection are deleted from `pull-request-observation.graphql` (*re-read*): the mock answers whatever it is given and `GitHubClientTest` compares the sent query with the constant loaded from that same resource. Every test stays green and in production the members are always absent, so every `BLOCKED` refusal reads `blocked` and D2 silently reverts. D2(d)'s "a test that fails at `c49620c4c`" is met for the Java mapping only. |
| L2-2 | minor | The `BLOCKED` mapping test omits the precedence rows (`REVIEW_REQUIRED` with a `FAILURE` or `PENDING` rollup, and `CHANGES_REQUESTED`): swapping the review check after the rollup checks in `blockedRefusal` keeps the suite green. The spec does not pin the precedence either. |
| L2-3 | minor | No test covers a GitLab `422` carrying a moved-head marker; ADR `017` now states "unless the moved-head fast path decides". |
| L2-4 | minor | `OutboundCallsArchTest` (`pm-runtime`) gains `PENDING_CORPUS_REMOVAL` for `HuggingFaceSourceRepository` and `LfsBatchClient` and filters them out of the specification-sentence and specification-names checks: two guard checks are weakened for those classes, with no deliverable behind it. Operator-authorised in the lane, and `doc/plans/corpus-import-out-of-the-release.adoc` exists. |
| L2-5 | minor, with an effect | The narrative's "the observation contract of `ci.pr-observe` is unchanged" holds for the consumer-visible members (`prObserve` reads no new member). It does not hold for the read: `ObservationPayload` grew from 6 to 8 components, and `graphql()` (`GitHubClient:1682`, *re-read*) turns any `errors` entry, a `FORBIDDEN` or `INSUFFICIENT_SCOPES` on `statusCheckRollup` included, into a failed result. A token without the two new permissions then fails `ci.pr-observe` and every follow-up read, not only the refusal reading. App installations carry both (the specification's list); a fine-grained token may not. |
| L2-6 | info | D1 and D3 trace to code and to tests that fail at the base; the REST `409` path is unchanged and pinned (`merge409WithoutMarkerIsHeadMoved`, count 1). The named mutation proofs are run results, not shown by reading. |

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 (not shown by reading) | `GitHubCiProvider:972-985` | a `BLOCKED` pull request blocked for another reason (a ruleset review not reflected in `reviewDecision`, a merge-queue or code-owner rule) whose rollup, which covers all checks and not only the required ones, is `PENDING`/`EXPECTED`; or a non-required check in `FAILURE` | `checks_pending` routes to wait and retry, so the real block loops; a non-required failure reads `checks_failed`. A confident wrong class replaces the former `blocked`, against the spec's "never a guessed class". Whether GitHub reports such states is the spec's own hypothesis; only a live read settles it | major |
| L3-2 | `GitHubCiProvider:920-924` (*re-read*) | a status-0 refusal whose follow-up observation reports a `CLOSED` or `MERGED` pull request with a different head | `HEAD_MOVED` is returned and `refusalOf(payload)`'s `CLOSED`/`MERGED` arm is never reached; the caller may retry a merged pull request. The spec does not say which wins | minor |
| L3-3 | `GitHubCiProvider:923` (*re-read*) | an expected head in upper case, padded or abbreviated against GitHub's lower-case 40-hex `headRefOid` | strict `String.equals` reads it as a moved head (a retry signal); the only guard is `isBlank()`, which does not trim. Real callers pass the lower-case head of the REST read | minor |
| L3-4 (not shown by reading) | `GitHubClient:580` | a force-push or a lag between `headRefOid` and `commits(last: 1)`; an empty `commits` connection | a rollup paired with another head, or an absent rollup and so `blocked`; the follow-up read returns both and does not check the pairing | minor |

**Layer 3 not shown by reading:** whether the follow-up read is made with a token minted for `PULL_REQUEST_READ` (the minting is
in the assembly), whether GitHub answers `statusCheckRollup` with `null` or a GraphQL error for a token lacking the two reads,
and the real wording of an enqueue refusal. A run against a live forge or the assembly's minting is needed.

**Layer 3 verdict:** findings — 4 (one major not shown by reading, three minors); no blocker.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md § Code Standards | no generic `Exception`/`RuntimeException`/`Throwable` caught or thrown | conforms | the production diff adds none |
| CLAUDE.md § Code Standards | absence as `Optional` return, `@Nullable` for parameters, fields and record components | conforms | `ObservationPayload` gains `@Nullable reviewDecision` and `statusCheckRollupState`; no `@Nullable` return |
| CLAUDE.md § Code Standards | a record of four or more components carries `@Builder` | conforms | `ObservationPayload` (8 components) keeps it |
| CLAUDE.md § Dependencies | no dependency or plugin; shipped `.properties` and `.schema.json` byte-stable | conforms | the diff touches no `pom.xml`, `.properties` or `.schema.json`; the one resource change is the `.graphql` document |
| CLAUDE.md § Code Standards | every assertion carries a message of 20 to 60 characters | conforms | the added assertions carry 20-60 characters (the longest is exactly 60) |
| CLAUDE.md § Code Standards | JUnit 5, EasyMock, no new hand-written double, no AAA comments, generators, `@EnableMockWebServer` | conforms | the new tests reuse the class's queue helpers; heads come from `CiGenerators`; wire literals carry comments |
| CLAUDE.md § Code Standards | public types documented | deviates (cosmetic) | the private `blockedRefusal` Javadoc has `@param`/`@return` and no summary sentence (`GitHubCiProvider:966-971`) |
| CLAUDE.md § Dependency Rules | provider module dependencies | conforms | no import or dependency change |
| CLAUDE.md § Build Rules | `failOnWarning`, build and tests | not_shown_by_reading | no build or run is allowed here |

## Minors kept here (no deliverable)

The default profile keeps minors and infos in the record. The minors with an effect (L2-5) are placed in `epic.md` Open
Defects with the majors, because a token without the new permissions fails a read the spec says is unchanged.

| Finding | Severity | File:line |
|---------|----------|-----------|
| L1-1 | minor | spec Done-when |
| L1-3 | minor | spec Objective vs D2(b) |
| L1-4 | minor | spec D2(b); `GitHubCiProvider:972` |
| L2-2 | minor | `GitHubCiProviderTest:1841` |
| L2-3 | minor | `GitLabCiProviderTest:730` |
| L2-4 | minor | `OutboundCallsArchTest:162` |
| L3-2 | minor | `GitHubCiProvider:920-924` |
| L3-3 | minor | `GitHubCiProvider:923` |
| L3-4 | minor | `GitHubClient:580` |

## Metrics and Anomalies

- Tokens: `unknown` (the harness measured none; recorded as unobserved, not as a zero).
- Duration: not supplied by the message.
- Anomalies: CodeRabbit refused twice on its review limit and was waited for 90 minutes each time (13:31, 15:03; reviewed 16:49);
  Sourcery refused on its monthly quota (optional); a runner job hung for over 2,600 s and was retriggered by an empty commit
  (`719fa72`, tree identical); a first local `verify` hit the known flaky `pm-core` test `CoverageItemTest.freezesTheMissedMethods`
  and the retry was green; one whole-reactor `module-tests` hit the learned 906 s bound (17,461 passed, 0 failed) and the split
  form was green. Two operator questions were put and answered: the out-of-scope `OutboundCallsArchTest` fix and the
  `PULL_REQUEST_READ` widening. Build server `disabled` (27 in-process builds).
- The landing carries `complete: false` from `landing-check`: `total_tokens` and `plugin_version` are `unknown`. Recorded here
  as the positive account; the same gap as the earlier runbook landings.

## Routing and Merge Behavior

- Review: CodeRabbit (required) reviewed `7b7c77f8` (2 inline threads, fixed in `0ac3f32b`, replied and resolved) and `719fa72`
  (an outside-diff Major, `statusCheckRollup` needs `checks: read`, fixed in `ec2a82a7`; two architecture observations accepted as
  the classifications D2(b) and D3 require). **Re-read** (`runbook_lane review-gate --pr-number 1003`, at 2026-12-16T19:24Z, after
  the merge: the pull request reads `merged` and the message is dated 19:12:58Z): `unresolved_review_threads` 0 (the message says 0, agrees) and `review_body_findings_total` 1 (the
  message says 1, agrees). `review_body_findings_handled` is the one number the provider cannot reproduce: the gate reads
  `handled: 0` and `merge_allowed: false` (`body_findings_undisposed`) because it reads no dispositions; the run's progress file
  still carries the two `finding:` lines for `unclassified-1` (disposition, then the `ec2a82a7` fix), so the message's
  `review_body_findings_handled=1` is re-verified from them. No difference is a false claim.
- CI/merge: squash through the merge queue, merge-group run `49879527817` `success`; no rebase conflict; CI green at `ec2a82a7`
  (run `49874360217`).
- Sonar: the landing's `sonar_open_new_issues=0` and `quality_gate_status=ok`, `open_issue_rules=none`; not re-verified here
  (a merged pull request's analysis cannot be read as an open set — the same account the earlier landings record). Not an anomaly.

## Reconciliation Actions

- [x] row `status` → `shipped` — `orchestrator queue --transition PLAN-PV-16 --status shipped`
- [x] row `pr` stamped — `--field pr --value 1003`
- [x] row `landing` stamped — `--field landing --value landings/PLAN-PV-16.md`
- [x] row `plan_marshall_plan_id` stamped — `--field plan_marshall_plan_id --value rb-pv-16-github-refusal-reading`
- [x] layer-1 verdicts persisted on the spec: claim 6 `contradicted` (`rescoped: no`), claim 12 `unverifiable`
- [x] `epic.md` narrative reconciled: Queue annotations, the two armed watches (the GitHub half of L3-7, L1-1 and the GitLab `422` L3-6 retire), the new Open Defects
- [x] the watches of the PLAN-PV-03 landing: L3-7 GitHub half, L1-1 and L3-6 retired on a positive account (the merged code and tests above); the GitLab enqueue `409` and L3-17 stay armed
- [x] resume anchor updated, `queue-view.md` regenerated
- [ ] archive the pair — `archive-plan --plan-id PLAN-PV-16`, after the message is consumed

## Follow-Ups

Routing applied under the `default` plan profile (`standards/plan-profiles/default.md`, § Handling leftovers): a layer-3 defect is
reported to the operator at once and is never fixed inline; no follow-up becomes a spec without the operator's word.

- L2-1 (the document half of D2 untested) and L1-2 / L2-5 (the permission widening, a token without the two reads failing
  `ci.pr-observe`): recorded as one Open Defect with the proposal to fold both as a deliverable into the staged PLAN-PV-06, which
  rewrites `GitHubClient.java` and `GitHubClientTest.java` and `provider-github.adoc` (4 deliverables now). PLAN-PV-08 is at its cap of 8. **Not staged: it waits for the operator's word.**
- L3-1 (the rollup covers all checks, not only the required ones): recorded as a watch, because only a live forge settles it; the
  proposed form is a recorded `BLOCKED` response per class, owed to the assembly's live run. The assembly row of the epic's
  owed-outside list (a recorded `405` body per class) is the same item.
- Owed outside (R24): the assembly's token minting must carry `checks: read` and `statuses: read` for `PULL_REQUEST_READ`.
- L3-2 to L3-4 and the minors above stay in this record; nothing is placed.
- PLAN-PV-06 and PLAN-PV-08 read `GitHubClient.java`, `GitHubCiProvider.java` and the guide that this plan rewrote: both are
  re-grounded against `446ae469e` at their emit, and `corpus verdicts` reads their claims stale.
