# Landing Analysis: PLAN-V2-228 — The closeout of PLAN-V2-204: the routing helper's tests, the Sonar pull-request values and the documents agree

epic: pm-mcp-core-m2-m4-v2
workstream: WS-11
pr: #708 (merge commit `b5c964c330cf147f34b4a547d4954e3675719fda`, 2026-12-03)

> Landing record for one shipped plan. Written by the `analyze` verb (inbox scan, the sixty-fourth run) after verifying the lane's claims against ground truth. The lane's message is `inbox/rb-v2-228-closeout-of-204-http-test-routing-001.md`; the lane is the runbook lane (harness `opencode`, model `deepseek-v4.1-flash/high`, guard unenforced).

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 — the routing helper's tests and the Sonar pull-request values | shipped-as-specified | `RoutingTest.java:109-242` (`leavesAnotherTargetUnanswered`, `leavesTheSameTargetOfAnotherMethodUnanswered`, `resetsEveryPrimedAnswerAndTheRequestLog`, `answersTheBranchAfterTheQueue`, `replacesTheBranchOfTheSameKey`, `sendsNoBodyWhenTheBodyIsEmpty`, `servesTheFourMethods`), each can fail against `Routing.java`; `SonarClientTest.java:84,108,215-249` (general draws `integers(2, 100_000)`, `acceptsPullRequestOne`, `refusesArguments` with a negative draw, `MAXIMUM_PAGE_SIZE = 500` named once, paging from `SonarClient.PAGE_SIZE`); `Routing.java` changed by Javadoc only |
| D2 — the documents agree | shipped-as-specified | the OpenCode Generator Artifacts paragraph equals `CLAUDE.md:86-92` line for line; exactly six poms declare `cui-test-mockwebserver-junit5` (`pm-core/pom.xml:76`, `pm-runtime/pom.xml:96`, `pm-provider-http/pom.xml:46`, `-github/pom.xml:68`, `-gitlab/pom.xml:68`, `-sonar/pom.xml:62`) and `CLAUDE.md`, the OpenCode bullet and ADR 010 name them; ADR 010 no longer says "moving every static answer"; ADR 017 names `GitHubCiProviderTest` and `GitLabCiProviderTest` with CodeRabbit's correction (GitHub: exact repository path plus issue and pull-request prefixes, `GitHubCiProviderTest.java:139,142,145`); `provider-sonar.adoc:117-122` matches the tests; `pm-core/README.adoc:55-60` |

Files outside the spec: none. The three one-line changes to `GitHubClientTest`, `InstallationTokensTest` and `GitLabClientTest` (`:85`, `:113`, `:95`) are the Javadoc word "answered" → "saw" of deliverable 1(c); `SonarClientTest.java:98` is the fourth.

## Three-Layer Analysis

The landing was read on three layers by one read-only leaf (`execution-context-level-3`, `orchestrator.analyze`), and the orchestrator re-read the points recorded below at their lines (`RoutingTest.java:95-98`, `Routing.java:62-63,129-142`, `SonarClient.java:88`, the ancestry of `b12baf38`, `WorkflowValidator.java:1447-1448` at the parent, the OpenCode header). By reading: no build, no test run, no write.

- **Dispatch:** one read-only leaf per landing — reason: the helper's tests have to be read against its code, and the documents against six poms, which is the depth the dispatch rule exists for.
- **Verdict:** layer 1 clean (two premises imprecise, corrected by the landing); layer 2 findings (1 unborne claim); layer 3 findings (minor only).

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence (file:line) |
|---------|-------|---------|----------|----------------------|
| L1-1 | The Done-when set is satisfiable and consistent: "no production class changes" sits beside a `Routing.java` edit, but `Routing.java` is `pm-core` `src/test` and the edit is Javadoc only | checked | confirms | `Routing.java:62-83`; no `src/main` file in the 12-file merge |
| L1-2 | The premise "a prefix match in the GitHub class" is imprecise (exact repository path, prefix for issue and pull-request paths); the landed ADR 017 states it correctly | checked | confirms | `GitHubCiProviderTest.java:139,142,145` |
| L1-3 | The six-pom and five-consumer premises hold at the merge tree; `SonarClient` accepts 1 and refuses below 1 | checked | confirms | the six poms; `SonarClient.java:88` |
| L1-4 | The Done-when items that are runs (mutation log ids, the Sonar read) cannot be settled by reading | not_shown_by_reading | none | spec `:47` |

**Layer 1 verdict:** clean (one item not shown by reading)

### Layer 2 — Implemented

| Deliverable | Code trace | Test that can fail | Unexplained file / unborne claim | Verdict |
|-------------|------------|--------------------|---------------------------------|---------|
| D1 | `Routing.java:129-142`; `SonarClient.java:88` | each routing test fails on its mutation by reading (key without method, reset without `branches.clear()`, answer without the branch, `putIfAbsent`, `body("")`); `servesTheFourMethods` calls the dispatcher's methods through the test's own switch (`RoutingTest.java:60-69,226-242`), so that the library maps PUT and DELETE to `handlePut`/`handleDelete` is assumed, not proved | the lane's "committed separately as `b12baf38`" for the `WorkflowValidator.java` split: `b12baf38` is not an ancestor of the merge, the 12-file diff does not contain the file, and `WorkflowValidator.java:1447-1448` is already split at the parent | checked (refutes the narrative) |
| D2 | the documents above | none (documents) | none | checked |

**Layer 2 verdict:** findings — 1

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `RoutingTest.java:95-98,116-118` | the two words (and the target and the other target) are drawn independently, though the spec asked for two distinct draws | a collision (about 1e-8 for 4-letter words) makes the first test fail | minor |
| L3-2 | `Routing.java:62-63` against `:129-142` | a key with both a queued answer and a branch | the Javadoc says the branch "answers every request of the method and target", `answer()` serves the queue first; `answersTheBranchAfterTheQueue` pins it and no sentence states it | minor |
| L3-3 | `.opencode/rules/plan-marshall-standing-rules.md:3-4,137,140` | the lane edited a generated file | the header (`source-sha256: ef205657…`, "edit the baseline, not this file") cannot match the body, which differs from `CLAUDE.md:130,134,205` in three bullets | minor |
| L3-4 | `doc/adr/README.adoc:44` | the ADR 017 index line | omits the 2026-12-02 amendment the ADR 012 line (`:48`) convention would list; the spec allowed it | minor |

**Layer 3 not shown by reading:** `MockResponse.getBody()` nullability and the library's PUT/DELETE mapping (library source not read); a `Routing` reset under concurrent load (sound for its use: `ConcurrentHashMap`, `ConcurrentLinkedDeque`, `CopyOnWriteArrayList`).

**Layer 3 verdict:** findings — 4 (all minor)

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md § Code Standards | HTTP tests use `@EnableMockWebServer` with `@MockResponseConfig` or `@ModuleDispatcher`; no hand-written `Dispatcher` | conforms | `SonarClientTest.java:105-113`; `RoutingTest` builds requests by hand |
| CLAUDE.md § Code Standards | assertion messages of 20 to 60 characters | conforms | 22 to 42 characters counted |
| CLAUDE.md § Code Standards | generators; literals only where they are the contract | conforms | `SonarClientTest.java:217,234` carry "contract" comments |
| CLAUDE.md § Code Standards | no new fakes; no AAA phase comments; `@DisplayName` | conforms | the `handle` helper is a dispatch helper |
| `.opencode` copy equals `CLAUDE.md` | the generated rules file | deviates | the Generator Artifacts paragraph and the mock-web-server bullet are equal; the rest is stale and the hash was not regenerated |

## Metrics and Anomalies

- Tokens: `unknown` (the harness measured none).
- Duration: the lane ran from 2026-12-02 evening to 2026-12-03 03:25Z, mostly quota waits.
- Anomalies: CodeRabbit refused on quota at 20:20Z, 21:55Z and 23:47Z, accepted at 01:39Z; `sourcery` hard-quota (optional); the lane records `build-classify` reporting the documents delta as buildable (CI ran the full build on every head).

## Routing and Merge Behavior

- Review: `coderabbit` (required) reviewed `0b04d182`, one minor finding fixed in `f802252e`, thread resolved. Re-read: `runbook_lane review-gate --pr-number 708` answers `merge_allowed: true`, `unresolved_review_threads: 0`, `review_body_findings_total: 0`, equal to the landing's numbers.
- CI/merge: merged through the merge queue as `b5c964c3` (`pr view` `state: merged`).
- Sonar: `sonar_open_new_issues=0` against the plain-HTTP read `pullRequest=708` (issues 0, hotspots 0): equal.

## Reconciliation Actions

- [x] row `status` → `shipped`; `pr` `708`; `landing` `landings/PLAN-V2-228.md`; `plan_marshall_plan_id` `v2-228-closeout-of-204-http-test-routing`
- [x] epic.md narrative reconciled
- [x] the minor findings and the lane's residue staged as PLAN-V2-248
- [x] resume anchor updated; `queue-view.md` regenerated

## Follow-Ups

- The distinct draws, the precedence sentence, the PUT/DELETE assumption, the generated rules file and the index line: PLAN-V2-248; the narrative correction rides its landing message.
