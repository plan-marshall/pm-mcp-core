# Landing Analysis: PLAN-V2-204 — the HTTP tests: one routing shape, the static answers on the annotation, the Sonar boundaries pinned, the log records asserted and the hand-made handler gone

epic: pm-mcp-core-m2-m4-v2
workstream: WS-11
pr: #665 (merge `23d4b5e2`), merged through the merge queue; 28 files, no `src/main` file; runbook lane (opencode, deepseek-v4.1-flash/high), branch `rb-v2-204-http-tests-one-routing-shape-and-the-sonar-boundaries`

> Landing record of the fifty-first run (2026-11-29), from the inbox message `rb-v2-204-http-tests-one-routing-shape-and-the-sonar-boundaries-001`. The three layers were read by one read-only level-3 leaf from git at `23d4b5e2` (no build, no test run); the orchestrator re-read the load-bearing points (findings 1, 2, 3, 4 and the `pm-core/pom.xml` diff) at the head.

## Deliverable fidelity vs the spec

| Deliverable / Done-when | Verdict | Evidence at 23d4b5e2 |
|---|---|---|
| D1 helper and decisions | met | `Routing.java` (`on` `:59`, `:70`, `reset` `:86`), `RoutingTest.java` (7 tests), `package-info.java` (`@NullMarked`) in `pm-core/src/test/java/de/planmarshall/core/testing/routing/`; ADR 012 and ADR 017 amended; `doc/adr/README.adoc`, `pm-core/README.adoc`, `CLAUDE.md:85-91`, `:126`. The placement in `pm-core:tests` (not `pm-provider-http:tests`) is the Re-Ground Record of 2026-11-28 (operator answer "2"); the two sub-bullets that fall away (the `pm-provider-http/pom.xml` includes, the `pm-provider-sonar` test-jar) are in no Done-when. |
| the dependency | met | Only `pm-core/pom.xml` changes among the poms: `cui-test-mockwebserver-junit5`, scope test, no `<version>` (the parent POM manages it), and `<include>de/planmarshall/core/testing/routing/**</include>`. The published `pm-core:tests` is now generators, assertions, routing, `SchemaResource`: one package more, as `pm-core/README.adoc`, ADR 012 and CLAUDE.md say. The leaf read the 1.6 pom of the dependency: no `cui-http`, so the foundation guard (`pom.xml:226-244`) holds. Nothing else was added: the operator's word of 2026-11-28 is the one dependency. |
| D2 routing converted | met in code, evidence gap | `new ModuleDispatcherElement` in 3 files (`Routing`, `GitHubCiProviderTest`, `GitLabCiProviderTest`); `@MockResponseConfig` in 7 of the 12 classes, absent from five whose request path or query carries a generated value (the stated reasons hold). The mutation evidence the Standing Constraint asks ("a converted test is accepted when a scratch mutation of the thing it names fails it") covers D3 and D4 only. |
| D3 Sonar boundaries | met, generality lost | `SonarClientTest:214` (`refusesArguments`), `:262` (`completesAtOneFullPage`), `:277` (`completesAtTheCap`), `:293` (`stopsAtTheCap`); the arithmetic reads `SonarClient.PAGE_SIZE`/`MAX_PAGES` (`SonarClient.java:51,54`). The three mutations walk through `SonarClient.java:94,123` as the landing says (the leaf did not run them). Finding 3. |
| D4 records and handler | met | `EndpointHarnessTest` asserts `WORKER_LAUNCH_REFUSED` (both sites `EndpointHarness.java:79,87`), `ENDPOINT_ATTEMPT_ENDED`, `ENDPOINT_NOT_READY` by constant with `LogAsserts`; `extends Handler` and `LoggedWatch` are gone from the tree; `hand-written-doubles.txt` lost exactly one line (`SubprocessJobRunnerTest.java#LoggedWatch#1`); ADR 026 is consistent. |
| D5 documents | met, one overclaim and one stale copy | ADR 002 citations replaced by ADR 017 in the four developer guides; ADR 010, `CLAUDE.md`, the OpenCode rules read the supersession in the past tense. Findings 1 and 7. |
| "suites keep their test counts per class" | met, the lane's reading is fair | `SonarClientTest` 13 to 15 is what D3 demands; the other ten classes are unchanged; the clause should read "no test lost". |
| build, coverage, Sonar | not readable from git | the lane's log ids; Sonar `0` open, gate OK. |

## Findings (ranked)

1. **The OpenCode copy contradicts CLAUDE.md (should-fix, re-read):** `.opencode/rules/plan-marshall-standing-rules.md:91-97` (Generator Artifacts) still says `pm-core:tests` carries `SchemaResource` and the assertion scanner; `CLAUDE.md:85-91`, edited by the same plan, adds the routing helper (ADR 017). The lane edited the OpenCode dependency and HTTP bullets (`:129-133`, `:210-212`) but not this paragraph.
2. **`RoutingTest` cannot fail for what it names (should-fix, re-read):** `RoutingTest.java:99-110` `leavesAnUnprimedTargetUnanswered` primes `GET /<word>` and asks `GET /<other word>` and `POST /<other word>`: every request differs in target, so a `Routing` whose key dropped the method (`Routing.java:60,71`) would pass. Also (leaf): `resetsEveryPrimedAnswerAndTheRequestLog` primes no branch (`branches.clear()` unpinned); untested: the queue-then-branch fall-through, the branch replace, the empty-body skip, `handlePut`/`handleDelete`; `RoutingTest:83,92` use the literals "yes"/"no" without a contract note.
3. **The Sonar tests lost the generated pull-request values (should-fix, re-read):** `SonarClientTest.java:104-105` sets `pullRequest = 1` in every test, `:217` `belowOne = 0` replaced the `-100..0` draw; the class Javadoc `:68-72` still says pull-request numbers are generated. The boundary is pinned; general and negative values are not asked. The spec text ("Pin pull request 0 and 1") allowed it: a coverage loss, not a spec miss.
4. **A poll with `Thread.sleep(10)` under a suppression (info, re-read):** `SubprocessJobRunnerTest.java:1105-1121` `awaitSupervisionFailure` (`@SuppressWarnings("java:S2925")` with its reason). junit-core asks for Awaitility; no pom carries it and a dependency needs the operator's word. The suppression stays; recorded, no work.
5. **A behaviour change of the conversion (info):** `EndpointClientTest` and `EndpointHarnessTest` used `routes.put` (an answer repeated for every request, last prime wins); `on(...)` now uses the single-use queue of `Routing.on`: the same request twice gets no second answer. It fails safe; the landing's "keeps the empty-body semantics" does not mention it.
6. **No mutation evidence for D2 (info):** see the table.
7. **"One routing shape" is not fully reached (info):** `GitHubCiProviderTest:~129` and `GitLabCiProviderTest` keep a path-prefix dispatcher `Routing` cannot express; ADR 017 does not name the exception. ADR 010 `:94-97` says PLAN-V2-204 "completed the migration, moving every static answer to `@MockResponseConfig`": static answers with a generated path stay in `Routing`.
8. **Documents that were already stale (info):** `CLAUDE.md:126` and ADR 010 `:56` name `cui-test-mockwebserver-junit5` only for `pm-provider-sonar` and `pm-core`, four more modules carry it (true before 204); ADR 025 (`:~195`, `:~418`) says `pm-core:tests` publishes only generators.
9. **Wording (info):** `Routing.java:75` and the one-line `requests()` Javadocs say "the requests the routing answered"; `answer()` records every request seen. `SonarClientTest` repeats the literal `500` beside the new constants. `provider-sonar.adoc:114-121` lists the 20-page cap but not the new cases.
10. **LEAD:** `RoutingTest` builds `RecordedRequest` with the 13-argument constructor of mockwebserver3: `pm-core:tests` now carries classes that need it on the classpath; consumers without it break only if they load `Routing`.

## Scope

Of the 28 files, 21 are in the Expected Surface; the 7 outside (`pm-core/pom.xml`, `pm-core/README.adoc`, the three routing files, `provider-sonar.adoc`, `hand-written-doubles.txt`) are plan scope (the Re-Ground Record, D1, D4), none a gate rewrite. `CLAUDE.md` and the OpenCode rules are in the surface and the spec names each edit; only the OpenCode paragraph drifted (finding 1). Nothing silently dropped.

## Unverified leads

Build, coverage, integration and Sonar job ids; the three Sonar mutations and the combined removal of the four `LOGGER.warn` calls were derived by reading, not run; whether `word()` in the `@MethodSource` of `Outcomes` is drawn under the generator controller's seed; whether the extension calls `getModuleDispatcher()` on the outer instance for the nested groups (CI green is the only evidence); the parent POM's managed version of the dependency.

## Reconciliation Actions

Row PLAN-V2-204 shipped, pr #665, landing `landings/PLAN-V2-204.md`. Findings 1 to 3, 5 (one sentence), 7 to 9 and 10 are carried by the staged plan PLAN-V2-228 (WS-11); finding 4 is recorded as no work. PLAN-V2-206 (staged) shares `CLAUDE.md`, `doc/adr/012-generator-artifacts.adoc` and the OpenCode rules with this landing's surface: its claims on those files are stale and are re-grounded before its emit. Message `rb-v2-204-http-tests-one-routing-shape-and-the-sonar-boundaries-001` consumed and archived.
