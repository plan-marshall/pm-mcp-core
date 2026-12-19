# Landing Analysis: PLAN-PV-18 — GitHub corrections

epic: pm-mcp-core-providers
workstream: WS-02
pr: #1075 (https://github.com/plan-marshall/pm-mcp-core/pull/1075), merged at `c970a2b8115b1fcc2c625e91900faa59ca2042ac`

> Landing record for one shipped plan. Written by `analyze` (inbox scan) from the message
> `rb-pv-18-github-corrections-001.md` (the final report of the runbook lane, `merge_state=merged`), after verifying its
> claims against git and the merged tree. The message is a lead, not a fact. PLAN-PV-18 is the GitHub leftover plan the
> operator staged on 2026-12-18 (`handle-open` run 3, items 1, 3 and 5): six deliverables, one provider module.

## Deliverable Fidelity vs Spec

Corroborated: `c970a2b81 fix(github): github corrections for PLAN-PV-18 (#1075)` is on `main` (`git show`, *re-read*); 26 files
(+1,366/-270), `git diff --stat c970a2b81^1 c970a2b81`. The net diff touches no POM and no `pm-runtime` or `pm-workflow`
file; the one `pm-core` file is a test (`ProjectConfigurationSchemaParityTest`) and the one `pm-core` document change is the
ADR renumber. The lane is `runbook` (harness `opencode`, model `deepseek-v4.1-flash/high`); `guard: none on this harness
(unenforced)`. **`deliverables_done=5` of 6 is the lane's own reading of D5's coverage clause, not a code gap** (below).

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 code scanning: an empty CI read is `running`, the tool of an analysis is compared, an empty-instances alert flags the read incomplete, (f) positive evidence for the base-branch exclusion and the dismissal guard | shipped | `ciComplete` requires a non-empty check list (`GitHubCodeScanningProvider:275`); `inspectTool` compares `analysis.tool()` (`:201`); `readAlert` marks an empty or incomplete instances read incomplete and excludes an alert only when some instance of a complete read lies on `refs/heads/<base>` (`:367-369`); the dismissal guard refuses when ANY instance is off the pull request or the read is empty (`:505-506`); the base ref comes from `ci.prObserve` (`baseBranchReference`). |
| D2 GitHub close reads the newest 100 comments, `Link` guard, bound tests | shipped | `GitHubClient.issueComments` (`:801`): `per_page=100`, the `rel=last` page and the pages before it until 100 distinct ids, same-origin check, a guarded `URI.create`; a cut list is `complete=false`. |
| D3 observation document pin and permissions | shipped | the document is pinned by `ObservationReads#observationDocumentPinsReviewDecisionAndRollup` (a normalized comparison; mutation logs); ADR `provider-github/002` and the guide record the permissions. |
| D4 duplicate `core-config/014` | shipped | `ls pm-core/doc/adr/core-config` (*re-read*): one `014-the-transcription-…` and `015-the-github-code-scanning-key-…`; no stale `014-the-github-code-scanning` link remains (`grep`). |
| D5 dead close outcome | shipped, coverage clause not met as written | `commentPostedCloseFailedUnknown` has no user left (`git grep`, *re-read*); the lane's `verify -Pcoverage` failed the untouched `pm-runtime` module at 0.79 < 0.80 and PR CI and Sonar are green (new-code coverage 86.9%). |
| D6 required checks only | shipped | the observation selects `contexts(first: 100)` with `isRequired(pullRequestNumber: $number)`; `requiredChecksOf` yields a flag mask or nothing; `blockedRefusal` answers `blocked` unless a required check is pending or failed (`GitHubCiProvider:976`). |
| Done-when | met by form | the criteria that need a base run carry test-first logs in the message; not re-run here. |
| build, review, Sonar | reported met | CI Maven Build and Integration Tests green at the merge head, Sonar 11 -> 0 and gate OK, `review-gate` `merge_allowed: true`; the messages' numbers, not re-run. |

## Three-Layer Analysis

Layer 3 was read by the orchestrator itself (no leaf): the diffs of `GitHubCodeScanningProvider`, `GitHubCiProvider`, the
observation document and the comment read were re-read at `c970a2b81`.

### Layer 1 — Specified

| # | Severity | Finding |
|---|----------|---------|
| L1-1 | info | the spec said `pm-provider-github/README.adoc` states there are no module ADRs; the lane refuted it (the README already links the ADR directory) and changed nothing. The spec claim is stale, not the code. |
| L1-2 | minor, not shown by reading | `isRequired(pullRequestNumber:)` on `CheckRun` and `StatusContext` rests on GitHub's schema, not on a recorded live response. The lane says so; the live row is owed to the assembly. |

### Layer 2 — Implemented

| # | Severity | Finding |
|---|----------|---------|
| L2-1 | minor | seven files are changed beyond the declared surface, all explained: `ProjectConfigurationSchemaParityTest` (D1(e) bound tests), `GitHubCiOperationsTest` (D2 close tests), `CodeScanningAlert` and `CiProvider` (Javadoc), `provider-gitlab.adoc` (cut wording), `doc/specification/phase-workflows/05-finalize-review-metrics-descriptor.adoc` (a required correction of the dismissal statement, R05), and the renamed ADR `015`. |
| L2-2 | minor | four declared files are untouched: `README.adoc` and `GitHubOperation.java` (already right), the ADR `014` path (renamed), and `GitLabCiProviderTest.java` (the GitLab bound test went into `GitLabClientTest`). The overlap this gave PLAN-PV-17 (`GitLabCiProviderTest`) is gone. |
| L2-3 | minor | D5's Done-when asks for `verify -Pcoverage` at 80% per module; the lane reports `pm-runtime` at 0.79 on a module it did not touch. Neither the failure nor "pre-existing on `main`" was re-run here, and the PR's CI is green. Whether the full `verify -Pcoverage` is red on `main` is not shown. |

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `GitHubCodeScanningProvider:319`, `:372` (`baseBranchReference`, *re-read*) | the issue read of a pull request with any configured-tool alert, when the base-rules read of `prObserve` fails (`5xx`, a rate limit; `GitHubCiProvider:339-342`) | `readIssues` takes the whole two-request `prObserve` (the pull request read and `branchRules`) only for `baseBranch`; a failure of the unrelated rules read fails the code scanning issue read (`IssueFailure`). Fail-closed, a retry recovers; the coupling is new with D1(f). | minor |
| L3-2 | `GitHubClient.requiredChecksOf` (`:651`), `blockedRefusal` (*re-read*) | a `BLOCKED` pull request whose required check has not been created yet (absent from `contexts`), or a head with more than 100 contexts | the mask is empty or has no pending flag, so the answer is `blocked` (a hand-back) where the old rollup read said `checks_pending` (a wait). Fail-closed by design (D6(b)); whether GitHub lists a not-yet-reported required check is not shown by reading. | minor, not shown by reading |
| L3-3 | `GitHubCodeScanningProvider:275` (*re-read*) | a head whose repository registers no check run, with a configured tool that uploaded no analysis | `running` for as long as the caller polls; the former `undecidable` was terminal. Decided in D1(a) (the PHASE-120 scenario); the bound is the caller's wait. | info |
| L3-4 | `GitHubCodeScanningProvider:367-369` | an alert whose instances read is incomplete and has an instance on the base ref | reported as a finding of the pull request, with the issue read flagged incomplete, so the status is never `passed`. Intended (D1(c)). | info |

Checked and found right: the first-instance rule is gone from both the exclusion and the dismissal guard (the guard now
refuses when any instance is off the pull request or the list is empty); the `ref` of the base is `refs/heads/<baseRefName>`;
the comment read cuts at 100 and flags it; the observation parser returns no mask for a truncated page, an unknown kind or a
node without `isRequired`; `core-config` has one `014`.

## Conformance

Rules R02-R08, R10-R12, R18-R20, R22, R24 reported kept; no deviation found in the diffs read. The new `ObservationPayload`
members are two nullable `Boolean` fields on a record that already carries `@Builder`. Test evidence per deliverable is in
the message and is not re-run.

## Metrics

26 files (+1,366/-270); 6 deliverables; Sonar 11 -> 0; five CodeRabbit threads, all handled. Local full `verify` runs timed out
under parallel-session load; the PR's CI is the full build.

## Routing

- L3-1, L3-2, L2-3: minors, kept in this record and in `epic.md` § Open Defects; L3-2 joins the live GitHub watches.
- The three review deferrals of the message (a Finalize currency check after a retarget, the `prObserve` two-read contract,
  the previous-page failure on close retry) are the lane's own: the first belongs to the plan lifecycle, the second is L3-1
  here, the third is by design.
- Owed outside (R24): the assembly's token permissions (`checks: read`, `statuses: read`, code scanning) and the recorded
  live responses of the instance order, the analyses `ref=<sha>`, the `405` body, the rollup states and `isRequired`.

## Reconciliation

- [x] Queue row `PLAN-PV-18` `running` -> `shipped`, `pr` 1075, `landing` `landings/PLAN-PV-18.md`, `plan_marshall_plan_id`
  `rb-pv-18-github-corrections`.
- [x] `epic.md`: the queue annotation, the Decisions entry, the Open Defects entry (L3-1, L3-2, L2-3) and the watch entries
  the plan carried (PLAN-PV-06 L3-3, PLAN-PV-16 L3-1) retired or narrowed.
- [x] Inbox message archived, then `archive-plan PLAN-PV-18` last.

## Follow-Ups

- PLAN-PV-17 (no longer overlapping on `GitLabCiProviderTest`) and PLAN-PV-19 (its dependency has shipped) are admitted; the
  line numbers PLAN-PV-19 cites in `GitHubCodeScanningProvider` moved with this plan and are re-read at its emit.
