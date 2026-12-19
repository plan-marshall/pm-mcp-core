envelope_version=1
sender_type=plan
sender_id=rb-pv-03-ci-merge-enqueue-and-refusals
epic=pm-mcp-core-providers
kind=landing
created=2026-12-12T14:38:56Z

```landing-facts
schema=landing-facts/1
plan_id=rb-pv-03-ci-merge-enqueue-and-refusals
epic=pm-mcp-core-providers
pr=#871
merge_state=merged
cleanup_owed=false
deliverables_total=3
deliverables_done=3
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2266
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

Standing rules: **s2 (2026-12-11)**, R02, R03, R04, R05, R06, R07, R08, R10, R11, R12, R18, R19, R20. Guard: none on
this harness (unenforced). Spec read: `spec_source=ledger_worktree`, no `spec_differ`. Executor skew: `match`
(0.1.2266 / 0.1.2266).

# PLAN-PV-03 — the merge, the enqueue and the closed refusal class

## Deliverables

**D1 — `ci.merge`, bound to the expected head.** Met. `MergeMethod` (the `merge_method` value domain), `MergeOutcome`
(`accepted{mergeCommitSha?}`, `head_moved`, `not_mergeable{refusal}` as `OK` values; no `merged` member), `CiProvider.merge`
on both adapters, GitHub's `MERGE` row + `PUT .../pulls/{n}/merge`, GitLab's merge with optional `merge_commit_sha`,
explicit `squash` and the `merge_methods_allowed` pre-check (fail closed without the fact). Evidence: **order:
mutation-after**; base tree at `a88b9446` (the branch base = the fix reverted) with the plan's tests copied in → test
compile fails `Package MergeMethod ist nicht vorhanden`, `Package MergeOutcome ist nicht vorhanden` (log
`.plan/local/plans/NO_PLAN/build-results/pm-providers/pm-provider-ci,pm-provider-github,pm-provider-gitlab/maven-2026-12-12-130146.log`);
green at `62694a5a` (515 tests). Tests: `MergeOutcomeTest` (5), `GitHubCiProviderTest.merge*`, `GitHubClientTest.merges`/
`mergeRefusals`, `GitLabCiProviderTest.merge*` (incl. auto-merge, fail-closed), `GitLabClientTest.merges`/`rejects`,
`GitHubOperationTest`. Commit `cabbd762`, docs `37ebd9cf`, review fixes `4a42baf4`…`16efa0e5`.

**D2 — `ci.enqueue` and `ci.queue-membership`.** Met. GitHub's `node_id` read and `expectedHeadOid`, the paged
`mergeQueue` GraphQL document under `MERGE_QUEUE_READ`; GitLab's merge-train add and active cars; enqueued counted only
from the membership read (`enqueued` / `enqueued_indeterminate`). Evidence: same base run (order `mutation-after`);
green at `62694a5a`. Tests: `GitHubCiProviderTest.enqueue*`/`queueMembership*` (incl. the distinct node id + expected
head pinned), `GitHubClientTest.readsNodeId`/`readsMergeQueue`/`mergeQueuePageCap`, `GitLabCiProviderTest.enqueue*`/
`queueMembership*` (incl. the 404-incomplete case).

**D3 — the provider refusal in its closed class.** Met. `MergeRefusal` (12 members, wire names of the catalogue), the
status-and-text table per forge, one follow-up read on an ambiguous `405`/`422`, `unknown` for the rest, the member on
every not-mergeable outcome, the table-walk test. Evidence: same base run (order `mutation-after`); green at `62694a5a`.
Files: `MergeRefusal.java`, `MergeRefusalTest.java`, both adapters' `walksRefusalTable`/`refusalSetMatchesTheTable`, both
follow-up tests (`405` and `422`) and both not-mergeable enqueue tests.

**Re-read (the staging read `5e1cef34`).** Done: the branch base `a88b9446` re-read; `5e1cef34` predates PLAN-PV-02
(`08aaecb8`, the closed list and `ci.pr-observe`), which is dropped as settled and named here.

**Specification reduction (R05).** `state-catalogue/07-plan-finalize-merge-post-run.adoc` is **pointed, nothing removed**:
the `merge-dispatch` and `merge-refused` cells gain the link to the guide (the prose is the state's semantics, not the
contract's). No `ci.` operation name removed, every anchor kept; `CiOperationListTest` green. Readers listed in Standing
Constraints confirmed by a search of the test tree (that test is the only reader).

**No claim outruns the evidence.** The GitHub `405` texts and the GitLab `400`/`422` texts rest on the forges' published
pages; ADR `provider-ci/017` and this landing name them assumptions; no fixture pretends a live forge sent them.

**Build.** `verify -Ppre-commit` green on the three modules at `62694a5a` (515 tests, log
`…/maven-2026-12-12-141730.log`); `verify -Pcoverage` green at `16efa0e5` (515 tests, log `…/maven-2026-12-12-140244.log`);
per-module `module-tests` green at every pushed head (`37ebd9cf`, `4a42baf4`, `519454f1`, `e3920403`, `16efa0e5`,
`62694a5a`). The whole-reactor `verify` fails only on `pm-core`'s `DocumentationScanTest`/`MarshallPluginScanTest`, which
fail on the untouched base tree on this host (`@TempDir` discovery; base log `…/maven-2026-12-12-124742.log`).

**Sonar.** Read at the merge head `62694a5a`: 0 open new-code issues, 0 security hotspots; quality gate `OK`
(new reliability 1, security 1, maintainability 1, coverage 86.8 %, duplication 0.0 %). `sonar-gate`: `merge_allowed:
true` (`no_open_issues`).

## Personas and skills

Persona `implementer` for all three deliverables (the spec's `Persona:` line). Skills read before the work:
`pm-dev-java:java-core`, `java-null-safety`, `javadoc`, `java-lombok`, `junit-core`; `pm-dev-java-cui:cui-testing`,
`cui-http`, `cui-http-testing`; and `plan-marshall:persona-implementer`. `skills added`: none (no surface drift beyond the
declared modules).

## Hypotheses

- GitHub's merge `sha` + `merge_method`, `409` for a moved head, `405`/`422` refusals — **confirmed** against GitHub's
  documented merge API (no live response; ADR 016/017 record the assumption).
- GitHub's REST pull-request payload carries `node_id` — **confirmed** (`GitHubClient.java`, `readsNodeId`).
- GitLab's merge `409` for a moved `sha`, `405`/`406`/`422` for the other refusals, the train's cars as membership —
  **confirmed** against GitLab's documented API and the recorded tests.
- GitHub's `repository.mergeQueue(branch:).entries` — **confirmed** against GitHub's GraphQL schema; the credential read
  is an assumption of ADR 016.

## Findings and dispositions

- **Self-review round 1** (20): the major (a documented status-0 table mechanism the code never populated) fixed by
  removing it; plus the 2xx-anomaly guard, the 422 follow-up, the not-mergeable-enqueue tests and the doc precision —
  `4a42baf4`. Round 2 (7): GitLab's auto-merge answer (202, `state: opened`, no commit) accepted again — `519454f1`.
  Round 3 (3): the last stale guide sentence — `e3920403`. Open: none; Sonar owed at the merge head, taken.
- **Sonar at the first head** (`e3920403`): 7 issues (1 bug `S2583`, smells `S1192`/`S6878`/`S1130`) — fixed in
  `f4c9418e`; re-read 0, gate OK.
- **CodeRabbit** (`f4c9418e`, 6 inline + 1 nitpick): all handled in `16efa0e5` — GraphQL permission failures are
  `PERMISSION_DENIED` (not a refusal), membership completeness on a found page, `MERGE` `contents: write` only, the
  GitLab failing-closed fact, the explicit `squash`, the 404-incomplete train read, and the enqueue test's distinct node
  id; each thread replied to with `16efa0e5` and resolved.
- **Sourcery** (optional): refused on quota (10,000 lines/month; resumes 21 Dec 2026) — recorded, not gating.
- `review-gate` at `62694a5a`: `unresolved_review_threads=0`, `review_body_findings_total=0`, `merge_allowed=true`.

## Reviewers

| Reviewer | State | Head | History |
|---|---|---|---|
| CodeRabbit (required) | reviewed, `review_complete_after_handling` | `f4c9418e` (qualifying review, covered commit) | triggered at creation; 6 inline + 1 nitpick handled and resolved in `16efa0e5`; no re-trigger needed (the review is the review at any head once its findings are handled); NEUTRAL on later heads (hourly allowance) |
| Sourcery (optional) | refused | — | quota notice, resumes 21 Dec 2026; not re-triggered |

## Operator questions

None asked. No rule needed bending; no blocker arose.

## Rule check

- Guard: **none on this harness (unenforced)**; no guard log exists, and this section does not claim "all kept".
- **One rule break, reported**: the first edits were written into the **main checkout** by mistake. They were moved to the
  worktree (`git diff` → `git apply`), and the main checkout was restored to a clean status before any commit; nothing was
  staged or committed there, and every commit targets the worktree. Subsequent file operations stayed in the worktree.
- Shell file operations issued: the base-evidence owner marker written under `.plan/local/` and removed (`rm`); the
  base-test patch written under `.plan/temp/` (redirect) and applied/reverted (`git apply`); the PR body copied between
  two `ci`-allocated paths (`cp`). No shell `cat`/`ls`/`grep`/`find`/`head`/`sed` on repository files, no `python -c`,
  no direct Maven/javac/gh/glab calls.
- Restarts/killed sub-agents/re-dispatches: none; the self-review sub-agent ran three rounds in one session.
- Spec read facts: `spec_source=ledger_worktree`, no `spec_differ`. Executor skew: `match` (0.1.2266 / 0.1.2266), recorded
  in the landing.

## Build server

- Setup preflight: **disabled** (project not registered — no daemon probe).
- Every build ran `in_process_fallback` (`mechanism`), `reason=disabled` on each: compile 1, module-tests 6,
  test-compile 1, quality-gate/coverage 4. No launch-fault retry, no killed job, no daemon longpoll.
- `runtime_stamp_reason`: none carried.

## Residue

- **Owed outside** (`plan-marshall-mcp`): pass the derived fact `merge_methods_allowed` into `GitLabCiProvider`'s
  three-argument constructor; the two-argument form now fails closed on every merge write.
- **Pre-existing, not this plan**: `pm-core`'s `DocumentationScanTest`/`MarshallPluginScanTest` fail on this macOS host
  with `@TempDir` discovery (green on Linux CI).
- **Assumptions**: the GitHub `405` bodies and the GitLab `400`/`422` bodies (ADR 017); `409` means a moved head on both
  forges; the merge-queue GraphQL read's credential.
- `MergeOutcomeTest` is a new test file the spec's Expected Surface does not list (R19); declared in the PR body.
- "One commit per concern" was read as code-vs-docs because the three deliverables share one file set; the PR body names
  every commit.
