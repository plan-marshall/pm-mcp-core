envelope_version=1
sender_type=plan
sender_id=rb-pv-02-ci-operation-list-and-pr-observe
epic=pm-mcp-core-providers
kind=landing
created=2026-12-12T02:59:05Z

# Landing — PLAN-PV-02

```landing-facts
schema=landing-facts/1
plan_id=rb-pv-02-ci-operation-list-and-pr-observe
epic=pm-mcp-core-providers
pr=#858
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

guard: none on this harness (unenforced)

Standing rules: s2, read in full before the work; the rule ids that apply to this plan are R02, R03, R04, R05, R06,
R07, R08, R10, R11, R12, R18, R19, R20.

## Deliverables

1. **The closed list, with its guard — met as written.** Order `test-first`: `CiOperationListTest` fails at `5e1cef34`
   (base worktree `pv-02-ci-operation-list-and-pr-observe-base`, failing run `maven-2026-12-11-214052.log`: "expected
   `<[]>` but was `<[checks, code-search, enqueue, issue-comment, issue-view, labels, merge, org-repos, pr-create,
   pr-find, pr-observe, queue-membership, repo-file, watch-checks, whoami]>`"), green at `e2ce4f52`. The table has 18
   rows in three classes; the two prose-cited list-only rows (`ci.pr-close`, `ci.cancel-run`) and `ci.pr-view` carry their
   file-and-line citations; five negative controls pin the parser (a name in no class, an uncited list-only name, a cited
   one, a foreign class, the state-name suffix). Task 4, the trace matrix, the Done When and the index row say "the
   operations of the list". Every link was checked; the one that did not resolve (`#merge-path` in the wrong file) was
   fixed in `c2ff6fea`, and the `#primitives` anchor in `d54a0ab3`.
2. **`ci.pr-observe`: the contract and GitHub — met as written.** Order `test-first`: the tests fail at `5e1cef34`
   (failing run `maven-2026-12-11-214128.log`: test compile names `GitHubCiProviderTest.java` and "Symbol: Klasse
   `PullRequestObservation`"), green at `d742ae7e`. Three ADRs (`provider-ci/013`, `014`, `015`), the guide's observation
   section with the mapping table, the operator's login rule, and `PullRequest.author` with the `ghost` case.
3. **GitLab, with the shared table — met as written.** Order `test-first`: fails at `5e1cef34` (failing run
   `maven-2026-12-11-214148.log`: "Package `PullRequestObservationRows` ist nicht vorhanden", naming
   `GitLabCiProviderTest.java`), green at `2ff8fbfb`. ADR `provider-ci/005` is amended in place with the operator's word
   of 2026-12-11 and extends `provider-ci/012`; `PullRequestObservationRows` walks in both adapters; `doc/Traceability.adoc`
   has the PM-WF-13 section (it met another plan's PM-WF-13 part on `main` and the merge keeps both blocks).
4. **No claim outruns the evidence — met after the self-review.** The first draft over-claimed a recorded live-forge
   response in ADR 005/015; both now state what the data is (the expected values, from which each adapter builds its own
   documented wire shape) and that no live forge was consulted. The two HYPOTHESES are recorded below.
5. **Build — met.** `verify -Ppre-commit` (scoped to the three provider modules) green after its rewrites, committed as
   `3446d6fd` (the `pm-core` files, not this plan's, per the spec) and `add4459f` (the new classes), and re-run as a no-op
   at the merge head (`maven-2026-12-12-023912.log`); `verify -Pcoverage` green (`maven-2026-12-11-214523.log`); 497
   provider tests green at the merge head (`maven-2026-12-12-023840.log`); CI's full Maven build green on the head.
6. **Sonar — met.** 0 confirmed open new-code findings and 0 hotspots at `2d466c19`; the quality gate `ok`; `sonar-gate`
   `merge_allowed: true`.
7. **The merge — done.** Merged through the merge queue at `08aaecb8a1cbb96cbd6e1591a7f97068ae6f0a30`; worktree and the
   base worktree removed, branch pruned locally and remotely, main pulled to the merge commit.

## Personas and skills

Persona `implementer` for every deliverable (the spec's own `Persona:` line), and `persona-code-reviewer` for the three
self-review rounds and the comment triage. Skills per deliverable as the spec declares them: D1 `ref-asciidoc`,
`ref-documentation`, `java-core`, `junit-core`; D2 and D3 `java-core`, `java-null-safety`, `javadoc`, `java-lombok`,
`junit-core`, `cui-testing`, `cui-http`, `cui-http-testing` — all read before the work. Skills added for surface drift:
none.

## Hypotheses

* *GitHub's REST pull-request read carries neither `behind` nor the queue entry* — **confirmed**: the module's REST parse
  reads no such member, and the GraphQL `PullRequest` carries `mergeStateStatus` and `mergeQueueEntry`. No live-forge
  response was available to this run; recorded in ADR 015's Status.
* *The rulesets read answers without a new permission and is refused where it cannot be read* — **confirmed as a value**:
  `403`/`404` → `UNREADABLE` → `merge_queue_required` `null`, no permission added.
* *GitLab's `detailed_merge_status` and the merge-train endpoints give `behind` and `queue_state`* — **partly refuted and
  corrected**: the project list endpoint is not branch-filtered and unbounded cars can be historical, so the read is the
  branch-scoped `merge_trains/{branch}` with `scope=active`; `unchecked`, `checking` and `preparing` are not answers.

## Findings

Self-review, three rounds (all closed): unread-requirement `NOT_QUEUED`, GitLab's undecided `behind`, the shared rows'
evidence claim, a broken link, an untested cut train page, a control that did not bite, and two naming minors. Sonar, three
rounds: 8 → 2 → 1 → 0 issues, all `S1192`/`S1854`/`S1481` in the new code. CodeRabbit, one review: 8 inline threads and 2
body findings — 8 fixed in `798fdb98`/`a7aa5361`, 1 declined with its reason (the shared factories' GraphQL path for an
Enterprise API base, pre-existing since PLAN-V2), 1 body finding declined with its reason (GraphQL rate-limit mapping, a
shared `HttpClient` change). Sourcery refused twice on its 150,000-character limit (optional bot).

## Reviewers

* **coderabbit** (required): refused on quota at `22:16:20Z` and again at `00:17:52Z`; re-triggered after each 90-minute
  wait, with the escalated trigger posted once between them; reviewed at `02:03Z`, its coverage marker naming
  `b8563035` (`kind=reviewed`). Every finding handled; `review-gate` over all 8 threads answers `all_handled`.
* **sourcery** (optional): refused on its diff-size limit at `22:15:32Z`; no obligation, recorded.

## Operator questions

None asked: no blocker, no rule bend, and the reviewer quota policy ran its own steps without a question (its step 4
forbids one before the waits are spent).

## Rule check

`guard: none on this harness (unenforced)` — the resolve result reports no tool-call guard for `opencode`, so no guard log
exists for this run and "all kept" is not claimed. The run's own actions: one shell file operation beyond the build
(an accidental write into the main checkout of three documents and one new test, reverted with the exact reverse edits and
the new file deleted, then re-applied inside the worktree — recorded in the progress file); the base-evidence copies
(`cp` into and out of the detached tree, `rm` of the copied test), which are the recipe's own mechanism; no `git grep`, no
read of anything outside the repository, no dependency or plugin added, every build through the build seam, and the commit
trailer on every commit. `spec_source: ledger_worktree`, no `spec_differ` marker. `executor-skew`: `match`
(executor 0.1.2266, lane 0.1.2266).

## Build server

Setup preflight `disabled` (the project is not enrolled); every build was `requested=auto, resolved=in_process,
reason=disabled, mechanism=in_process_fallback`; no degradation, no launch fault, no retry, no killed job.

## Residue

* The two declined review findings above (the Enterprise GraphQL path; the GraphQL rate-limit mapping) are stated in their
  PR threads with their reasons and in the PR body's reply; the second is a candidate for a future plan if the shared
  HTTP base gains a header-exposing 2xx read.
* Surface delta (R19): `PullRequestTest` and `PullRequestFixtureGeneratorTest` were edited for the new required `author`
  component although the Expected Surface names neither; both are load-bearing and recorded here.
* The `pm-core` rewrite commit `3446d6fd` is the quality gate's own output on files of another plan, committed in its own
  commit as the spec directs.
