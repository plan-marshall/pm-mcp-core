envelope_version=1
sender_type=plan
sender_id=rb-v2-228-closeout-of-204-http-test-routing
epic=pm-mcp-core-m2-m4-v2
kind=landing
created=2026-12-03T03:25:20Z

guard: none on this harness (unenforced)

```landing-facts
schema=landing-facts/1
plan_id=rb-v2-228-closeout-of-204-http-test-routing
epic=pm-mcp-core-m2-m4-v2
pr=#708
merge_state=merged
cleanup_owed=false
deliverables_total=2
deliverables_done=2
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2216
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
```

## Deliverables

PR #708, merged in the merge queue as `b5c964c330cf147f34b4a547d4954e3675719fda`.

### D1 — the routing helper's tests and the Sonar pull-request values — met (commit `e398bf5c`, follow-ups `0b04d182`)

Every clause is met; the order for every new/changed test is **mutation-after** (the failing output came from a scratch mutation of the committed fix, each reverted; the tree was green at `0b04d182`).

- Split of `leavesAnUnprimedTargetUnanswered` into `leavesAnotherTargetUnanswered` and `leavesTheSameTargetOfAnotherMethodUnanswered` — the key-without-method mutation fails the latter (`a13896663f564a8984a613a634501e37`).
- `resetsEveryPrimedAnswerAndTheRequestLog` primes a branch and shows it gone — reset-leaves-branches fails it (`f09470c438b247ae826d3c9e5c0852cd`).
- Queue-then-branch fall-through — answer-skips-branch fails `answersTheBranchAfterTheQueue` (`fc540f856cbc4fe8b7c07ee969b76696`).
- Second branch replaces the first — branch-map-keeps-first fails `replacesTheBranchOfTheSameKey` (`fb813bb303fc4b689c76ddc4cdc5a2ba`).
- Empty body of `Routing.response` sends no body — response-adds-empty-body fails `sendsNoBodyWhenTheBodyIsEmpty` (`4fd3d13e90c247f49c2d520963073082`).
- PUT and DELETE served through the dispatcher — the four-method `@ParameterizedTest` fails `[PUT]/[DELETE]` when both handlers answer nothing (`24ad74b949ea43eda3bc37118ab6e30f`).
- Sonar: general tests draw ≥2, boundary pins 1, refusal keeps 0 and adds a negative draw — accept-0 fails `refusesArguments` (`1d54810583e54a8385dcdb2ce7b8e361`); refuse-1 fails `acceptsPullRequestOne` (`d211349677bc47c796800d82d90be657`); mishandle-drawn (query pins 1) fails 21 tests incl. `readsOpenIssues` (expected `pullRequest=86433`, was `1`) (`791d797717434d0da287c67977c39580`).
- Paging arithmetic reads `SonarClient.PAGE_SIZE`; the one page-size literal is the named `MAXIMUM_PAGE_SIZE = 500` in the request target; status-code `500` kept. `answered, in arrival order` is gone (0 hits over `*.java`; five `saw` sites). The class Javadoc contract list is consistent; `Routing.on` (branch) documents replacement; `reset()` names the branches.

### D2 — the documents agree — met (commit `75cd48a8`, follow-up `f802252e`)

- The OpenCode Generator Artifacts paragraph now equals `CLAUDE.md` line for line (adds `de.planmarshall.core.testing.routing`, ADR 017).
- `CLAUDE.md`, the OpenCode dependency bullet and ADR 010 name all six poms that declare `cui-test-mockwebserver-junit5` (`pm-core`, `pm-runtime`, `pm-provider-http`, `pm-provider-github`, `pm-provider-gitlab`, `pm-provider-sonar`), with R04 for the HTTP tests and the operator's 2026-11-28 word for `pm-core`.
- ADR 010 no longer says "moving every static answer"; it says the fixed-path static answers moved to `@MockResponseConfig` and the generated-path ones stay in `Routing`.
- ADR 017 names `GitHubCiProviderTest` and `GitLabCiProviderTest` and why; CodeRabbit's correction (GitHub exact repository path plus issue/PR prefixes) is folded in at `f802252e`.
- `provider-sonar.adoc` lists one full page, the exact 20-page window, one above it, PR 1 accepted and 0 refused. `pm-core/README.adoc` carries the one-sentence consumer rule.

**"No production class changes":** the plan's authored change set changes no production behaviour. The pre-commit gate split one joined line in `pm-workflow/.../WorkflowValidator.java` (whitespace only, no behaviour change), committed separately as `b12baf38` exactly as the spec's build clause directs. No `pom.xml` changed. No leftover tool-call markup in any changed file; no dead link added.

## Personas and skills

- D1: `persona-module-tester`; skills `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`, `pm-dev-java-cui:cui-http-testing`, `pm-dev-java:javadoc`.
- D2: `persona-documenter`; skill `pm-documents:ref-asciidoc`.
- Self-review rounds: `persona-code-reviewer`. No surface drift; no skill added.

## Hypotheses

- Six poms are the only mock-web-server modules — **confirmed**: the six `pom.xml` declarations, `EnableMockWebServer` in `pm-provider-http/-github/-gitlab/-sonar` and `pm-runtime`; `pm-core` declares it for `Routing`'s signatures.
- `HttpMethodMapper` serves PUT/DELETE through `handlePut`/`handleDelete` — **confirmed** by the passing four-method test.
- An empty-body `MockResponse` can be asked whether it carries a body — **confirmed**: `getBody()` is a nullable `MockResponseBody` (`null` when no body).

## Findings

- Self-review round 1: F2 over-long `SonarClientTest` line and F7 `reset()` Javadoc — fixed `0b04d182`. F1 production formatter rewrite — reporting only, named above. F3/F6/F8 info.
- Self-review round 2: clear (no open code findings).
- CodeRabbit (head `0b04d182`): one minor Functional-Correctness finding — ADR 017 described GitHub as prefix-only. Fixed in `f802252e`; thread `PRRT_kwDOVBd2NM6-7pCC` replied to and resolved. `review-gate` on the merge head: `all_handled`, 0 unresolved threads, 0 body findings.

## Reviewers

- **coderabbit** (required, quota-limited, `review_complete_after_handling`): refused on quota at 20:20Z, 21:55Z and 23:47Z (escalated `full review`); accepted at 01:39Z; reviewed `0b04d182` at 01:43Z with the qualifying `final_review_risk_coverage` marker (`kind=reviewed`, `sourceCommitId=coveredCommitId=0b04d182`). Its one finding handled, it is the review at any head of this PR; no re-trigger for the later heads.
- **sourcery** (optional, quota-limited): hard-quota refusal (~1 day 20 hours) at 21:23Z; not gating.

## Operator questions

None asked. Every gate condition was met without a rule bend; no question tool call was needed.

## Rule check

- `guard: none on this harness (unenforced)`. No guard log line exists to read; the run's own actions are the record.
- Spec read: `spec_source=ledger_worktree`; no `spec_differ`.
- `executor-skew`: `match` (`0.1.2216` / `0.1.2216`).
- All scripts ran through `.plan/execute-script.py`; all builds through the resolved build commands; all CI through `ci`. No `git grep`, no shell file reads, no `sleep` (the quota waits used `ci pr wait-for-comments`). No rule broken; no guard refusal.

## Build server

- Setup preflight: `ready`.
- Every local build ran `daemon_longpoll` (3 `verify -Ppre-commit` gate runs incl. the merged tree, 2 module-test runs, 9 mutation runs, 6 scoped runs); no `in_process_fallback`, no launch-fault retry, no `killed` job.
- CI on the head was green at each pushed head; the merged head `e8762fa2` ran the full Maven build and SonarCloud analysis green.

## Residue

- `.opencode/rules/plan-marshall-standing-rules.md:4` carries a stale `source-sha256` (pre-existing; a bridge re-emission refreshes it). The body edit is the required one.
- `doc/adr/README.adoc:44` still names only the 2026-11-29 amendment of ADR 017; the spec permits leaving it because the one-line summary did not change.
- `build-classify` reports the docs delta as `buildable` because this checkout delegates its footprint rule to a reusable workflow it does not hold; CI still ran the full build on every head.
- The `sonar-build` CI job is skipped by the workflow, but `SonarCloud Code Analysis` ran and passed; the plan-less read measured `0` on the merge head.
- Sourcery remains hard-quota for the account (optional, non-gating).
