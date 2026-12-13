# Landing Analysis: PLAN-PV-11 — The queue state, the GitLab behind answer, two refusal rows and the evidence claims

epic: pm-mcp-core-providers
workstream: WS-02
pr: #887 (https://github.com/plan-marshall/pm-mcp-core/pull/887), merged at `0e603e39d21f192de2c8bc9081d5d3c008f78a62`

> Landing record for one shipped plan. Written by `analyze` (inbox scan) from the message
> `rb-pv-11-ci-queue-state-and-refusal-corrections-001.md`, after verifying its claims against git, the PR, the lane's
> own progress file and the merged tree. The message is a lead, not a fact.

## Deliverable Fidelity vs Spec

Corroborated: PR #887 reads `merged` through `ci pr view`, merge commit above, one parent (`17a50a60`, a squash), 17
files (+735/-112), all in `pm-providers/pm-provider-ci`, `-github`, `-gitlab` plus `doc/Traceability.adoc`; no `pm-core`
path and no `pom.xml`. `review-gate` for the PR: 0 unresolved threads, 0 body findings, `merge_allowed: true`
(`all_handled`). Every commit the message cites (`bcccd6de`, `b02abe78`, `4ae1afc4`, `66bbe496`, `5c805201`,
`dc1564e8`, `005c95ef`, `0cb99909`, `228ca1d8`) exists. The lane is `runbook` (harness `opencode`, model
`deepseek-v4.1-flash/high`); its progress file (58 lines) agrees with the message on the four deliverables, the
base-failure runs (named per deliverable with their log files), the two self-review rounds and the Sonar reads.
`.plan/temp/guard.log` does not exist (`guard: none`).

**The pull request that the lane first opened, #882, was closed unmerged** (2026-12-13T09:11Z) after CodeRabbit refused on
quota three times; #887 carries the same branch and merged. The message states this and the operator's instruction
("recreate pr and check coderabbit again. handle all findings and finalize"); the state of #882 (`CLOSED`, `mergedAt`
null) and of #887 (`MERGED`) was read from the provider, so the two agree.

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 queue state of a pull request that is no longer open, both forges | shipped, with caveats (L2-2, L3-1, L3-2, L3-3) | `GitHubCiProvider.queueState` (`:447-459`), `GitLabCiProvider.queueState` (`:403-428`), ADR `provider-ci/018`, `readsEveryStateEntryAndRuleAnswer`, `readsEveryStateSettingAndTrain`, `cutTrainWithCarIsQueued` |
| D2 GitLab `behind` answers only what the status proves | shipped, with a **departure from the spec's fallback** (L2-1) and an unshown overclaim (L3-4) | `STATUS_ANSWERS` and `behindOf` (`:440-486`), ADR `provider-ci/014`, `mapsBehindThreeValued`, `GitLabMergeStatusTest` |
| D3 two refusal rows | shipped, with caveats (L2-5, L2-8) | `MergeRefusal` rows (`:138-141`), the enqueue post-mapping (`GitLabCiProvider:348-358`), ADR `provider-ci/019`, `MergeRefusalTest`, the two table walks |
| D4 evidence statements, blank-head tests, `@Builder` on `Row` | shipped, with caveats (L2-3, L2-6, L2-7) | ADR 017 assumption list, `MergeRefusal.Row` (`:94`), the four blank-head tests |

Process deviations recorded, none a defect of the code: the lane's first three builds addressed the main checkout
instead of the worktree (voided and re-run, per the message); the coverage gate ran without an exclusion once `main`
had fixed the three environment-dependent classes.

## Three-Layer Analysis

- **Dispatch:** one read-only leaf (`execution-context-level-3`, `orchestrator.analyze` surface, `[DISPATCH]` record
  from `effort resolve-target`) — reason: every full-ship landing gets its own leaf. It read the merge commit with
  `git show` and `git diff 0e603e39 -- pm-providers` (empty); no write, no build, no test run.
- **Verdict:** layer 1: 6 findings (4 minor, 2 info, 1 of the minors not shown); layer 2: 1 major, 11 minor/info;
  layer 3: 0 major, 3 minor, 2 info, 1 not shown. No blocker. The one major (L2-1) and its unshown companion (L3-4)
  are reported to the operator.
- **Re-read by the orchestrator at the cited lines of `0e603e39`** (the working tree equals the merge for
  `pm-providers`; every point marked *re-read* was opened at its `file:line`): `GitLabCiProvider.queueState`
  (`:403-428`), `STATUS_ANSWERS`, `behindOf` and `statusAnswers()` (`:440-492`), `enqueueRefusalOutcome` (`:348-358`),
  `GitHubCiProvider.queueState` (`:447-459`), `MergeRefusal.Row` and the two rows (`:90-96`, `:136-141`),
  `PullRequestObservationRows` (`:46-56`), ADR `019` Decision (`:26-38`), `GitLabClient` state mapping (`:599`),
  `GitLabClientTest` (`:219-233`), `MergeRefusalTest` (`:75-90`), `GitLabCiProviderTest` test names (`:800`, `:817`),
  `Traceability.adoc` (`:657-706`), spec D2 and the fallback label (spec `:38`, `:92`). Not re-read, kept as leads of
  the leaf: GitHub `behindOf` (`GitHubCiProvider:485-486`), the 400 row's enqueue path in the tests, ADR `014` and
  `018` line citations, the spec's `07:129-130` routing, and the lane's failure-line citations (`:1594`, `:1565`).

### Layer 1 — Specified

| # | Severity | Finding |
|---|----------|---------|
| L1-1 | minor | The Done-whens of D1(d), D3(d), D4(d) and the Done-when list say "each fails at `bcccd6de`" but also demand retained answers (an OPEN pull request keeps its answer; the pending row stays; the blank-head guards already exist at the base). A retained answer cannot fail at the base, so the condition is unsatisfiable as written, and D4(d) contradicts itself (the tests "fail at `bcccd6de`" and the blank-head test is "new coverage shown by a matched control"). The lane had to qualify its evidence, which it did. |
| L1-2 | minor | D2's premise "GitHub's `behindOf` already returns `null` for `BLOCKED`, `DRAFT` and `UNKNOWN`; the two forges now agree on what `null` means" is overstated: GitHub maps `DIRTY` to `true` and `CLEAN`/`UNSTABLE`/`HAS_HOOKS` to `false` (`GitHubCiProvider:485-486`, *not re-read*), while GitLab answers `null` for `conflict` and `ci_must_pass`. A forge-neutral meaning of `null` is not what the code delivers. |
| L1-3 | minor | The Expected Surface omits three files the deliverables need and the diff touches: `PullRequestObservation.java` (the `QueueState` Javadoc), `PullRequestObservationRows.java` (D1 symmetry) and `GitLabMergeStatusTest.java` (D2 walk). They were derivable from the deliverables, and the `Not surface` list does not exclude them. The lane names two of the three (re-read against the merge stat). |
| L1-4 | minor | D3 premise: GitLab's "merge trains are not enabled" on the MERGE call means "the base requires the queue". The text says the queue is unavailable, so the premise contradicts the text it cites; it is carried into ADR `017` and ADR `019` and the row at `MergeRefusal:149`. The effect is a bounded two-step loop (merge refused as `QUEUE_REQUIRED`, enqueue refused as `BLOCKED`, then hand-back). What GitLab's merge endpoint says with trains disabled is only assumed, and the row is on the assumption list; the label is not marked `HYPOTHESIS` in the spec. *Not shown by reading.* |
| L1-5 | info | The enqueue-side member `BLOCKED` is sound against `main`: the specification routes `blocked` to `provider_refused` and then `finalize.hand-back` (not retried), while `queue_required` re-enters `ci.enqueue` (`07:129-130`, *not re-read*). The class of twelve is unchanged. The semantic stretch: `MergeRefusal.BLOCKED` is documented as a protection rule of the base, and an unavailable queue is not one. |
| L1-6 | info | The premises hold at the landing base: `git diff bcccd6de 0e603e39^` touches no path of the three provider modules, so the cited lines held; the three `HYPOTHESIS` labels each carry a verify-first clause and a fallback. |

### Layer 2 — Implemented

| # | Severity | Finding |
|---|----------|---------|
| L2-1 | **major** | **D2 departs from the spec's own fallback.** The spec says "If the documentation shows nothing, `FALSE` is dropped for every status and only `TRUE` for `need_rebase` remains" (`:92`, *re-read*) and allows `FALSE` only for a status "the documentation shows is reported after the rebase requirement was evaluated" (D2(b)). The lane's own report says the documentation publishes no order and the hypothesis is "not confirmed as an order" (Hypotheses 3), yet `mergeable` is still `FALSE` (`GitLabCiProvider:449`, *re-read*). The lane records the fallback as "considered, not taken" in ADR `014` and reports D2 as *met*, with no operator decision (the spec says none is owed). A spec-ordered fallback was overridden by the lane's own reading of one status definition. Companion: L3-4. |
| L2-2 | minor | The shared row "closed, unknown behind" in `PullRequestObservationRows` was changed from `UNOBSERVABLE` (requirement unset) to `NOT_QUEUED` with `mergeQueueRequired` `FALSE` (`:51-53`, *re-read*). `FALSE` gave `NOT_QUEUED` on both forges at `bcccd6de` too (the spec's own OBSERVED label), so the row passes at the base and does not exercise D1. The old shape (closed, unreadable or required base) is no longer in the shared table and is covered only by the two per-forge matrices. The message lists both `walksTheSharedObservationTable` among the D1 tests that fail at the base, and ADR `018` presents the row as the shared fixture of D1; neither holds. |
| L2-3 | minor | `@Builder` on the public record `MergeRefusal.Row` (`:94`, *re-read*) satisfies the project rule, but `Row.builder()` has no caller (grep of `pm-providers`; the rows are built with `new Row(...)`), and the annotation adds a public `builder()` and `RowBuilder` to a module whose API the spec says does not change. No test pins the presence the message cites. |
| L2-4 | minor | `PullRequestObservation.java` is in the diff and outside the declared surface (L1-3); the message names two such files, not three. Its Javadoc for `UNOBSERVABLE` omits the GitLab causes the code now returns it for (no train setting; a refused or cut train read, `GitLabCiProvider:425-427`). |
| L2-5 | minor | The enqueue post-mapping (`GitLabCiProvider:353-357`, *re-read*) is driven by `enqueueNotMergeable` (`:800`) for the `405` text only; the `400` row of the same text, which the ADRs call recorded, is not driven through `enqueue`, and `walksRefusalTable` drives only the merge call with each row's own fragment, so it cannot detect a text two rows both match. Deleting the post-mapping for status 400 would pass every test. Only the two test names were re-read; the absence is the leaf's reading. |
| L2-6 | minor | D4 says GitLab's `400` row is "a recorded response". `GitLabClientTest:221-233` (*re-read*) is an in-repo MockWebServer stub whose message literal was written by the PLAN-PV-03 lane, the same kind of fixture as every other row. ADR `017` (Status), ADR `019` (Status) and `MergeRefusal:147-148` still call it recorded, which outruns the spec's own rule "never met by a fixture written to fit". Whether the literal was ever captured from GitLab is *not shown by reading*. |
| L2-7 | minor | The `Traceability.adoc` edits sit under the PM-WF-13 observation block (`:659`, `:663`, `:672-673`, *re-read*), whose implementation list has no `MergeRefusal` entry; ADR `019` and `MergeRefusalTest` belong with the merge and refusal block (`:694-706`), which got no ADR `019` and no `GitLabMergeStatusTest`. `MergeRefusalTest` is now listed twice for the requirement. ADR `018` and `GitLabMergeStatusTest` are placed correctly. |
| L2-8 | minor | ADR `019` drifts from the code in two places (*re-read*, `:28-37`): it names the failing row as `405` / `is failing`, where the code fragment is `" is failing` (`MergeRefusal:138`; ADR `017` and the developer guide state it correctly); and its Decision opens "The table carries what a refusal means per call", while the decision taken is a post-mapping in the adapter (the table has no call column) and the Alternatives reject the column. |
| L2-9 | minor | The Javadoc of `statusAnswers()` calls the catalogue "in the documented order" (`:488-491`, *re-read*); the list is `need_rebase`, `mergeable`, then alphabetical, and ADR `014` says the documentation lists the values and no order. The field also sits after the methods that use it. |
| L2-10 | info | D1 (both forges), D2 and D3 trace to code and to tests that can fail. The leaf re-derived the base answers by reading: GitHub 4 of 12 cells fail at `bcccd6de`, GitLab 5 of 15 plus the capped-page car, `mapsBehindThreeValued` 21 of 26; all match the message. The message's failure lines `:1594` and `:1565` do not point at assertions in the merged file (they come from an earlier head; *not re-read*). |
| L2-11 | info | `walksTheCatalogueThroughTheAdapter` compares the adapter's `behind` with the observation derived from the same catalogue entry, so it guards plumbing, not the catalogue; the message discloses this and names the independent `CsvSource` and `GitLabMergeStatusTest` as the pins. |
| L2-12 | info | ADR `016` is untouched; it defers to ADR `017` for the assumption list, so the message's "ADRs 016 and 017 agree" holds. The four blank-head tests exist per forge and per call; that they bite rests on the lane's mutation runs. |

### Layer 3 — Correct

| # | Severity | Finding |
|---|----------|---------|
| L3-1 | minor | A GitLab merge request in state `locked` (merge in progress) is mapped to `CLOSED` (`GitLabClient:599`, *re-read*). On a project with trains disabled, or whose train read is cut or refused, `queueState` now answers `NOT_QUEUED` (`:425-427`, *re-read*) where it answered `UNOBSERVABLE`, with `prState` `CLOSED`. The Merge Outcome Mapping reads that as closed unmerged, so a plan whose merge request is about to merge can be declared declined. ADR `018` names the `locked`-as-closed premise and accepts it. |
| L3-2 | minor | A merged or closed merge request on a train-enabled project is still given a train read (`:410-416`, *re-read*); a 5xx or transport error there returns `asFailure()` for the whole observation although a non-open request with no car resolves to `NOT_QUEUED` anyway. The same request with trains disabled returns `NOT_QUEUED` without a read. D1's aim is that a non-open request is never the failed-read shape, and this path still reaches it. Not tested. |
| L3-3 | minor | An OPEN merge request on a train-enabled project with a complete read and no car is `NOT_QUEUED` on GitLab (`:419-420`, *re-read*); the same fixture on GitHub (open, rules require the queue, no entry) is `UNOBSERVABLE` (`GitHubCiProvider:457-458`, *re-read*). ADR `018` itself says an ejected car vanishes from GitLab's active read, which is the ejection ambiguity that made GitHub `UNOBSERVABLE`. The spec's "the two forges answer the same for the same fixture" holds for non-open fixtures only, and ADR `018` limits it to that. |
| L3-4 | not shown | `mergeable` gives `behind` `FALSE`, while the field is documented as "the head lacks commits of the base". GitLab reports `need_rebase` only when the project's merge method requires a rebase (fast-forward or semi-linear); under the merge-commit method a head behind the base is still `mergeable`, so `FALSE` would overclaim ancestry. This rests on GitLab's behaviour, not on anything the repository shows, and the ADR `014` assumption names the documentation's definition only. Needs GitLab-side verification; it is the layer-3 face of L2-1. |
| L3-5 | info | GitHub `queueState` reads correctly (`:447-459`, *re-read*): an entry wins for every state, a non-open request with no entry is `NOT_QUEUED`, the tri-state yields `NOT_QUEUED` only for OPEN with `FALSE`. The enqueue post-mapping cannot reclassify another refusal (the follow-up never returns `QUEUE_REQUIRED`). The failing row precedes the pending row, first-match-wins holds, and the quote prefix defeats a check named `is failing` (`MergeRefusal:138-139`, *re-read*). |

### Conformance

| Rule source | Rule | Verdict |
|-------------|------|---------|
| CLAUDE.md Code Standards | A record of four or more components carries `@Builder` | conforms (`Row` carries it; see L2-3 for its unused public builder) |
| CLAUDE.md Code Standards | Never catch or throw generic `Exception`/`RuntimeException`/`Throwable` | conforms (the diff adds no catch or throw) |
| CLAUDE.md Code Standards | Absence is returned as `Optional`, never as a `@Nullable` return | deviates (`behindOf` keeps `@Nullable Boolean`: private and ADR 014's three-valued contract; the deviation predates the diff, which rewrote the method; `statusAnswer` returns `Optional`) |
| CLAUDE.md Code Standards | Package-private over public where possible | deviates (L2-3: the public `Row.builder()` and `RowBuilder`) |
| CLAUDE.md Code Standards | Every package has `package-info` with `@NullMarked`; logging through the module's holder | conforms (no package, no logging added) |
| CLAUDE.md Code Standards (junit-core) | Every assertion carries a message of 20 to 60 characters | conforms (hand-counted 35 to 58; no scan run) |
| CLAUDE.md Code Standards | A literal only where it is the contract and the test says so | deviates (minor: `MergeRefusalTest:79`, `:88` pass GitHub wording literals with no comment or display name saying they are the contract; re-read) |
| CLAUDE.md Code Standards | JUnit 5 only, EasyMock only, no AAA comments, `@DisplayName` | conforms |
| CLAUDE.md Dependencies | No dependency, no plugin, no `pom.xml` edit | conforms (17 files, none a POM) |
| CLAUDE.md Module Documentation / Traceability | Developer guides, one ADR per decision, traceability in the plan's PR | deviates (L2-7, L2-8: Traceability rows in the wrong block, ADR `019` drift; guides match the code) |
| Spec R11 | ADR numbers renumbered against `origin/main`; an amended ADR keeps its number | conforms (new ADRs `018`, `019` after `017`; `014`, `017` amended in place) |
| CLAUDE.md Build Rules | `failOnWarning`, coverage, Sonar gate | not shown by reading (CI green per the PR; Sonar not re-read by the orchestrator) |
| Spec R10 | Each correction proved by a test that fails first | conforms in the main (the lane's base runs; see L2-2 for the shared row that does not fail at the base) |

## Metrics and Anomalies

`total_tokens` and `plugin_version` are `unknown` in the message: `landing-check` reports `complete: false` with those two
keys missing (the same incompleteness as every earlier landing of this epic). Wall-clock: the run spanned two days
because CodeRabbit refused on quota three times; the lane waited the policy's 90 minutes, posted the escalated trigger
once, then recreated the pull request on the operator's instruction. Sonar: 0 open new issues, quality gate OK per the
message (read at `0cb99909`); the orchestrator's `landing-check` could not reach the Sonar count of a merged pull
request, so it is not re-verified. CodeRabbit reviewed #887 at `228ca1d8`: three inline minors, all answered and
resolved in `dc1564e8`; the threads read 0 unresolved.

## Routing and Merge Behavior

Merged through the merge queue as a squash (`17a50a60` parent, one parent). No rebase conflict reported. PLAN-PV-11 ran
beside PLAN-PV-09 and then PLAN-PV-10 on disjoint surfaces (the git contract against the CI contract); only
`doc/Traceability.adoc` is shared with PLAN-PV-10. The squash left the lane's branch commits out of `main`; the shas the
message cites resolve in the local clone and on the remote branch.

## Reconciliation Actions

- Queue row `PLAN-PV-11` transitioned to `shipped`, stamped `pr=887`, `landing=landings/PLAN-PV-11.md`,
  `plan_marshall_plan_id=pv-11-ci-queue-state-and-refusal-corrections`; the inbox message archived.
- Resolved by the merge (re-read): PLAN-PV-02 L3-1 (queue state of a non-open pull request), PLAN-PV-02 L3-2 (GitLab
  `behind`, except `mergeable`, see L2-1), PLAN-PV-03 L3-4 (a failing check is `CHECKS_FAILED`), PLAN-PV-03 L3-5 (the
  enqueue refusal is `BLOCKED`), PLAN-PV-03 L2-2 (the evidence statements, except L2-6) and the `@Builder` deviation.
- Reported to the operator, not staged (plan profile `default`): L2-1 with its companion L3-4 (GitLab `mergeable`
  answers `behind=false` against the spec's fallback). The minors stay in this record.
- PLAN-PV-04 becomes admissible: its dependency is satisfied. It extends the classes and ADRs this plan corrected, so
  its spec carries the landed facts.
