# Landing Analysis: PLAN-V2-248 — The closeout of PLAN-V2-228: the routing-test residue

epic: pm-mcp-core-m2-m4-v2
workstream: WS-11
pr: #729 (merge commit `91a96730379c5905a486314da8af97a202152216`, 2026-12-04)

> Landing record for one shipped plan. Written by the `analyze` verb (inbox scan, the sixty-fourth run, ninth pass) after verifying the lane's claims against ground truth. The lane's message is `inbox/rb-v2-248-closeout-of-228-routing-test-residue-001.md`; the lane is the runbook lane (harness `opencode`, model `deepseek-v4.1-flash/high`, guard unenforced). The landing is incomplete (`total_tokens`, `plugin_version` unknown), folded into the standing recurrence. Under the practice of 2026-12-03 only the false statement below leaves this record; every minor stays here.

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 — the tests and the contract of `Routing` | shipped-as-specified | `RoutingTest.java:83-85` (refused body `accepted + "-refused"`), `:111-112` (`target + "-other"`, marker comment); `Routing.java` Javadoc `:34-36,43-47,52-55,65-73,86-90` against `answer()` `:137-148`; `servesTheFourMethods` `:215-229` through `CombinedDispatcher`, the private `handle()` switch gone, no assertion removed or relaxed; every changed line of `Routing.java` is in a comment block |
| D2 — the generated rules copy and the index | shipped-as-specified | `.opencode/rules/plan-marshall-standing-rules.md`: the `source-sha256` header equals the hash of `CLAUDE.md` at the merge and the body from line 8 is byte-identical (four hunks, the fourth the `pm-runtime:tests` paragraph PLAN-V2-206 added, fixed by the re-emit); `doc/adr/README.adoc:37` (ADR 010) and `:44` (ADR 017) match the ADRs' own Status sections |
| D3 — the statement of the lane | shipped-as-modified (the correction itself carries an inexact word) | see Layer 2 |

Files outside the Expected Surface: none; the squash is exactly the four files, no `src/main` path, no `AwaitingBounds*` file (those formatter changes landed inside #730).

## Three-Layer Analysis

One read-only leaf (`execution-context-level-3`, `orchestrator.analyze`) read the diff, the library's bytecode and the spec; the review gate and Sonar were re-read by the orchestrator (`review-gate --pr-number 729`: 0 threads, 0 body findings, merge allowed; Sonar `pullRequest=729`: 0 issues). By reading: no build, no test run, no write.

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence |
|---------|-------|---------|----------|----------|
| L1-1 | D1(a) says a scratch mutation making the two words equal "fails neither test afterwards", the Done-when says every changed test "fails on the scratch mutation it names": the lane resolved it by mutating the test's shape, which proves the old shape collision-sensitive and is not a mutation of guarded code | checked | confirms | spec D1(a), Done-when |
| L1-2 | D1(c) says "the dispatcher the `HttpMethodMapper` selects", but the mapper selects no dispatcher (`CombinedDispatcher.dispatch` calls `mapper.handleMethod`); the lane's `CombinedDispatcher` satisfies the intent | checked | confirms | the library's 1.6 bytecode |
| L1-3 | The spec counts three body differences between the rules copy and `CLAUDE.md`, the diff shows four | checked | confirms | the verify-at-head clause covers it |

### Layer 2 — Implemented

| Claim | Verdict | Evidence |
|-------|---------|----------|
| The two D1(a) tests can still fail on guarded code: a branch that ignores the body fails the 400 assertion, a prefix-keyed or method-only lookup answers `target + "-other"` | checked | `RoutingTest.java:80-114` |
| The lane's "red at `:111`" does not match the merged file (`:111` is the marker comment, the assertion is at `:112-113`): the comment was probably added after the mutation run | not_shown_by_reading | the logs are under `.plan` |
| PUT maps to `handlePut`, DELETE to `handleDelete` in the library | checked | the 1.6 bytecode of `HttpMethodMapper` |
| The correction of the PLAN-V2-228 landing: `b12baf38` is not an ancestor of `b5c964c3`, the merge's 12-file diff has no `WorkflowValidator.java`, the line is split at the parent `:1447-1448` (reached main with #707 `de590ba5`) | checked | but "was not committed as `b12baf38`" is false in the letter: `b12baf38` exists in the object store (parent `d04c8ce9`, "apply the pre-commit formatter to files outside this plan"), reachable from no branch; the exact wording is "a commit that never reached main" |

### Layer 3 — Correct (minor and info only; recorded here, no deliverable)

- `Routing.java:35,46`: "answers every request to its target", the key is method plus target (`:139`, `:76`); the `on(...)` Javadoc at `:66-69` names both. `:73` the `@param branch` sentence is loose. Not stronger than the code.
- `RoutingTest.java:215-217`: the display name "through the library's method mapping" is stronger than the test pins: all four handlers delegate to the same `answer()`, so a library mapping PUT to `handlePost` would pass.
- `RoutingTest.java:111`: "the suffix is the contract" overstates a construction that only guarantees distinctness.
- **A false statement the lane named and the analysis confirmed (the one carried forward):** `pm-runtime/doc/developer/runtime-corpus.adoc:107` says "anything else 404" while the library's `CombinedDispatcher` sets `endWithTeapot = true` in both constructors and answers 418; whether the live `@EnableMockWebServer` server wires it with the default flag was not read. Pre-existing, outside 248's surface, no staged plan owned it: appended to PLAN-V2-258 (below).

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md § Code Standards | assertion messages 20 to 60 characters; generators; no AAA comments; `@DisplayName`; no new fake | conforms | 29 to 42 characters counted; derived suffixes carry a marker |
| spec Done-when | `Routing.java` Javadoc only; no tool-call markup; generated copy equals the bridge output | conforms | the bridge re-run itself is the lane's report, not shown by reading |

## Metrics and Anomalies

- Tokens: `unknown`; `plugin_version` unknown; executor 0.1.2235 equal to the lane's.
- Duration: coderabbit refused on quota twice (90-minute waits) and reviewed on the escalated full review; build queue waits of 989 s and 893 s behind a second session.
- Anomaly: **a second agent session worked this plan in the same worktree**; the lane stopped and asked, the operator selected "take over the run", and its three commits are in the PR. Reported once here.

## Routing and Merge Behavior

- Review: `coderabbit` reviewed `0156d4a2` ("No actionable comments", merge risk minimal); `sourcery` refused on its own budget (optional). Re-read: 0 unresolved threads, 0 body findings, merge allowed, equal to the landing.
- CI/merge: merged through the merge queue as `91a96730` (the base was merged in as `601920e7`, covered by the review that stands).
- Sonar: `sonar_open_new_issues=0` against the plain-HTTP read `pullRequest=729` (issues 0): equal.

## Reconciliation Actions

- [x] row `status` → `shipped`; `pr` `729`; `landing` `landings/PLAN-V2-248.md`; `plan_marshall_plan_id` `v2-248-closeout-of-228-routing-test-residue`
- [x] epic.md narrative reconciled
- [x] the false statement of `runtime-corpus.adoc:107` appended to PLAN-V2-258 as deliverable 11 (no new plan); every minor stays in this record
- [x] resume anchor updated; `queue-view.md` regenerated

## Follow-Ups

- `runtime-corpus.adoc:107` (404 versus 418): PLAN-V2-258, deliverable 11.
