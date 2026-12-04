envelope_version=1
sender_type=plan
sender_id=rb-v2-248-closeout-of-228-routing-test-residue
epic=pm-mcp-core-m2-m4-v2
kind=landing
created=2026-12-04T03:47:23Z

```landing-facts
schema=landing-facts/1
plan_id=rb-v2-248-closeout-of-228-routing-test-residue
epic=pm-mcp-core-m2-m4-v2
pr=#729
merge_state=merged
cleanup_owed=false
deliverables_total=3
deliverables_done=3
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2235
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

# PLAN-V2-248 — closeout of PLAN-V2-228: the routing-test residue

Standing rules: r7 (2026-11-10), read in full; rules applied: R05, R06, R08, R10, R13, R16, R19, R20. R21 binds the orchestrator, not this lane.

Spec read from the **ledger worktree** (`spec_source: ledger_worktree`); no `spec_differ` marker. Executor skew: `match` (executor and lane text both 0.1.2235). Harness: OpenCode; guard: **none on this harness (unenforced)** — nothing was enforced, so this section reports the run's own actions, not a guard log.

## Deliverables

### D1 — the tests and the contract of `Routing` — met

- **(a) distinct draws.** `RoutingTest.java:83-85` derives the refused body from the accepted one (`accepted + "-refused"`); `:111-112` uses `target + "-other"` with a one-line marker. Done-when "every changed test fails on the scratch mutation it names": **met, order `mutation-after`**.
  - `answersABranchFromTheRequest` — mutated to the pre-fix shape (constant generator + `var refused = word()`), red at `RoutingTest.java:94`; failing run on the fix of `a6ee7cc7`, output `maven-2026-12-03-211034.log`; green again at `0156d4a2`.
  - `leavesAnotherTargetUnanswered` — mutated to `"/" + word()` as the other target, red at `:111` ("expected true but was false"); failing run `a6ee7cc7`, output `maven-2026-12-03-211100.log`; green at `0156d4a2`.
  - Immunity control as deliverable 1(a) words it ("a scratch mutation that makes the two equal fails neither test afterwards"): constant generator with the committed code, both tests **green**; output `maven-2026-12-03-211010.log`. The two clauses pull in opposite directions — the control proves immunity, the pre-fix mutation proves the derivation is load-bearing — so both were run and both behave as each clause demands.
- **(b) the precedence stated.** `Routing.java:34-36` (class), `:43` (queue field), `:45-47` (branch field), `:52-55` (`on(…, MockResponse)`), `:65-73` (`on(…, Function)` and its `@param`) and `:86-90` (`reset()`) all state the per-request rule `answer()` implements (`:137-148`): the queue of the key is polled first, one answer per request, and the branch answers only requests for which no queued answer remains. **Met; order `none`.**
- **(c) the library's mapping.** `servesTheFourMethods` drives the four methods through `CombinedDispatcher(routing.dispatcher(...)).dispatch(...)`; the private `handle()` switch and its `default -> throw` are gone; the display name names the library's method mapping. Mutation `handlePut`/`handleDelete` return `Optional.empty()`: PUT (`[3]`) and DELETE (`[4]`) fail, GET and POST pass — failing run `a6ee7cc7`, output `maven-2026-12-03-210946.log`. **Met, order `mutation-after`.**
- **`Routing.java` Javadoc only; no `src/main` file.** Every changed line of `Routing.java` lies in a comment block; the changed set holds no `src/main` path. **Met; order `none`.**

### D2 — the generated rules copy and the index — met

- **Bridge re-emitted.** Command: `python3 .plan/execute-script.py plan-marshall:platform-runtime:platform_runtime project initial-setup --project-dir <worktree> --target opencode` — the OpenCode bridge writer (`plan-marshall/platform-runtime` `standing_rules_bridge.py`, reached through `project initial-setup`, the only verb that writes it). It answered `bridge_written: false`, `bridge_drift: false`, `bridge_reason: in_sync`: the body is byte-identical to the carried `CLAUDE.md` and `source-sha256` equals `sha256sum CLAUDE.md` (`48651e3f…`), so the three hand-edited bullets are healed. **Met; order `none`.**
- **ADR index.** `doc/adr/README.adoc:37` (ADR 010) names the 2026-12-02 (PLAN-V2-228) amendment; `:44` (ADR 017) lists it as the ADR 012 line lists its own. Both sentences are what the ADRs' own Status sections say. **Met; order `none`.**

### D3 — the statement of the lane — met (stated here, no file changed)

**Correction of the PLAN-V2-228 landing message.** That message said the pre-commit gate's split of one joined line in `pm-workflow/.../WorkflowValidator.java` was "committed separately as `b12baf38`". The merged history does not bear it out: `git merge-base --is-ancestor b12baf38 b5c964c3` exits 1, the merge's 12-file diff (`b5c964c3^1..b5c964c3`) does not contain `WorkflowValidator.java`, and the line is already split at the merge's parent (`b5c964c3^1`, `WorkflowValidator.java:1447-1448`). A squash merge hides whether such a commit existed on the branch, which is why the correction is stated once here and no file is changed for it.

## Personas and skills

- D1 — persona `module-tester` (loaded as `plan-marshall-persona-module-tester`); declared skills `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`, `pm-dev-java-cui:cui-http-testing`, `pm-dev-java:javadoc`. Loaded as standards: `junit-core`, `cui-http-testing`, `javadoc`, `persona-module-tester`. `cui-testing` and `java-core` were **not** loaded as separate skills in this session (their rules are summarised in `CLAUDE.md`/R20 and the test keeps the module's existing `Generators`/`@EnableGeneratorController` convention); that is a deviation from the spec's "read the skills first", reported rather than hidden.
- D2 — persona `documenter`; declared skill `pm-documents:ref-asciidoc`, loaded as a standard (its format/validate/link rules read, no script run: no AsciiDoc tooling was used and no `.adoc` formatting question arose). `persona-documenter` was not loaded separately.
- D3 — persona `module-tester`; declared skill `junit-core`.
- Surface drift: `pm-core/src/test/java/de/planmarshall/core/spi/AwaitingBoundsBuilderContractTest.java` and `AwaitingBoundsCheckTest.java` (formatter-only, own commit incl. the concurrent session's `cca762b1`) and, after the base merge, the sibling plans' test files that came in with `origin/main` (not authored here). No domain skill was added: the change to them is whitespace only.

## Hypotheses

- **`MockResponse.getBody()` is a nullable `MockResponseBody` and the library maps PUT/DELETE to `handlePut`/`handleDelete`** — **confirmed**. `getBody()` returns `null` for an empty body (`sendsNoBodyWhenTheBodyIsEmpty`, green at every head); the mapping is shown by the E4 mutation: with those two handlers returning empty, only the PUT and DELETE parameterised cases fail while GET and POST stay green (`maven-2026-12-03-210946.log`).
- **The bridge that generates the OpenCode rules file can be run from the lane** — **confirmed**: `project initial-setup` ran in the worktree and reported `in_sync`.
- **Verify-first clause** — re-read at the head of `main` (`84804825`, then `64fdc8da` at merge time). What a merge settled: PLAN-V2-206 (#719) had already edited `CLAUDE.md`, which is why the bridge was re-emitted from the current baseline rather than the spec's `b5c964c3`; no deliverable shrank, and no cited line had been settled by a later merge.

## Findings

- **Self-review round 1** (read-only reviewer, `persona-code-reviewer`): F1 the branch Javadoc over-claimed ("every later request"); F2 the `-other` literal carried no marker; F3 one display name attributed the dispatcher construction to the library. All three low/wording, fixed in `52e7a0e6`. Carried as informational: F4 the two `AwaitingBounds*` files are formatter-only and explained by the build Done-when; F5 mutation→commit pairing must reach the landing (it does, above); F6 the Sonar artifact was owed (now read, `0`); F7 the branch was four ledger-only commits behind `main` (merged as `601920e7`); F8 `pm-runtime/doc/developer/runtime-corpus.adoc:107` says 404 where the library answers 418 — pre-existing, outside this plan's surface, residue below.
- **Self-review round 2**: O1 the queued-answer Javadoc still said "before the branch … any request" (false for an answer primed after the branch has answered) and `@param branch` claimed every request — fixed in `0156d4a2`; O2 no `verify` at `52e7a0e6` — closed by the gate at `0156d4a2`. Nothing else open.
- **Self-review round 3**: `nothing open`. No assertion was removed or relaxed by the diff (the deleted `handle()` helper contained no assertion; `assertSame(primed, answer)` still asserts identity because `dispatch` returns the answer itself).
- **PR findings**: none. CodeRabbit generated no actionable comments; no review threads exist.

## Reviewers

| Reviewer | Required | Outcome | Head reviewed | History |
|---|---|---|---|---|
| coderabbit | yes | **reviewed** | `0156d4a2` (marker `final_review_risk_coverage{sourceCommitId=0156d4a2…, coveredCommitId=0156d4a2…, kind=reviewed}`, "No actionable comments were generated", merge risk Minimal) | trigger `@coderabbitai review` 23:12:36Z → refused (review limit); 90-min wait; re-trigger 00:45:40Z → refused; 90-min wait; escalated `@coderabbitai full review` 02:16:27Z → accepted, review finished 02:21:24Z |
| sourcery | no | **refused** (optional) | — | trigger `@sourcery-ai review` 23:12:49Z → "used your own review budget… request another review in 17 hours and 54 minutes"; not retried because the bot is optional |

The merge head `601920e7` is covered by the done exemption §7 grants a `review_complete_after_handling` reviewer that holds a qualifying review on record: `review-gate --required-reviewer coderabbit` answered `merge_allowed: true` (`all_handled`), and no re-trigger was posted for the later head, as §6 step 6 directs.

## Operator questions

1. "A second agent session is running PLAN-V2-248 in the same worktree … How should I proceed?" — options *Stand down (Recommended)* / *Take over the run* / *Continue in parallel*; the operator selected **"Take over the run"**. That decision is what let this session finish the run; the other session's commits (`a6ee7cc7`, `af7375d1`, `cca762b1`) are part of the PR, and its state after the takeover is unknown.

No other question was asked. The reviewer quota policy needed none: steps 1–3 of §6.7 were spent (two 90-minute waits, then the escalated trigger, which produced the review).

Free-text operator messages: none.

## Rule check

- **Guard: none on this harness (unenforced).** The following shell file operations are self-reported; all of them read build artifacts or timestamps, none read repository source through the shell: `sha256sum CLAUDE.md` (the bridge hash), `grep -o` / `grep -E` and `tail` / `cat` on the daemon's job logs and the Maven build logs, `ls -lt` on the daemon's job-log directory, `date -u`. Repository files were read and searched with the `read`/`grep` tools; the two `git` diffs were `git` commands, never `git grep`.
- The spec's `spec_source` was `ledger_worktree`, with no `spec_differ`; the executor-skew verdict was `match`.
- The Writes outside `.plan/temp/`: none, except the one inbox landing message. The merge brought main's own `.plan/orchestrator/` ledger content into the branch; the PR's diff against `main` contains none of it.
- One incident: a second agent session working the same plan in the same worktree (it produced `cca762b1` and two build jobs this session queued behind). Reported; the operator chose takeover; recorded here rather than hidden.
- No sub-agent broke its rules; no restart, no killed sub-agent, no re-dispatch.

## Build server

- Setup preflight: **ready** (registered, version 1). No fallback and no retry: every build ran `daemon_longpoll`.
- Builds: 10 — baseline `RoutingTest` 16 s, E4 5 s, E1 16 s, E2 16 s, E3 19 s, `verify -Ppre-commit` at `cca762b1` 1155 s, `verify -pl pm-core -am` 67 s, targeted `RoutingTest` at `52e7a0e6` content 14 s, `verify -Ppre-commit` at `0156d4a2` 1169 s, `verify -Ppre-commit` at `601920e7` 1188 s. Two submissions waited long in the queue (989 s and 893 s) behind the other session's `verify`; queue waits, not degradations. No killed job. `runtime_stamp_reason`: none.

## Residue

- `pm-runtime/doc/developer/runtime-corpus.adoc:107` says an unanswered request gets "anything else 404", while the routing library answers **418** (visible in `maven-2026-12-03-210946.log`: `expected: <HTTP/1.1 200 OK> but was: <HTTP/1.1 418 Client Error>`). Pre-existing, not made false by this change, outside this plan's surface — for whichever plan owns that guide.
- Sourcery (optional) is quota-blocked until roughly 17:06Z on 2026-12-04.
- The duplicate-session incident left no artefact to clean up: its commit is in the PR, its worktree processes are not this lane's to manage.
