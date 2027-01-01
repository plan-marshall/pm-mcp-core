envelope_version=1
sender_type=plan
sender_id=rb-se-09-the-dialect-follows-the-core
epic=pm-mcp-core-shared-engine
kind=landing
created=2027-01-01T08:22:47Z

```landing-facts
schema=landing-facts/1
plan_id=rb-se-09-the-dialect-follows-the-core
epic=pm-mcp-core-shared-engine
pr=#1385
merge_state=merged
cleanup_owed=false
deliverables_total=5
deliverables_done=5
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2371
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=1
review_body_findings_handled=1
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

guard: none on this harness (unenforced)
Standing rules: s8, R02, R05, R06, R07, R08, R10, R11, R13, R14, R15, R18, R19, R20, R24 (read `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md`, revision s8 (2026-12-30)).
Spec read: `spec_source: ledger_worktree`, no `spec_differ` marker (both resolves read the shared ledger worktree copy).
Merge commit: `4d3f4aab5075593ca7e829cde7134350dfcec06c` (PR #1385).

## 1. Deliverables

All five deliverables are met; every Done-when line below names the PR body's **Test evidence** section as the place to check the order once the branch is gone.

- **Done-when (1) — `detour:<other>` and `consult`**: met. `order: test-first`. Tests: `PlanUnitReaderTest.readsAnotherPlaceholderLikeTheParser`, `PlanUnitReaderTest.Altered.agreesWithTheParser` (including `detour:<other>` and `consult` link-id cases), `PlanWordsTest.namesTheWordsOfTheLanguage`, `PlanWordsTest.reservesTheKeywordsOfTheProduct`. Failing run: commit `f2918a3c4`, job `f81d859fe3af4d7bbca135050f901391` (4 failures; log `.plan/local/marshalld/job-logs/f81d859fe3af4d7bbca135050f901391.log` in the worktree, maven log `.plan/local/plans/NO_PLAN/build-results/pm-workflow/maven-2026-12-31-160912.log`). Commit: `eced852bf`.
- **Done-when (2) — `input_type: text[1..20]`**: met. `order: test-first`. Tests: `PlanUnitReaderTest.readsTextInputTypeLikeTheParser`, `PlanUnitReaderTest.Altered.agreesWithTheParser`, `PlanWordsTest.namesTheWordsOfTheLanguage`. Failing run: commit `eced852bf`, job `ce23622278c34140beb7678c7ce50a68` (3 failures; `.plan/local/marshalld/job-logs/ce23622278c34140beb7678c7ce50a68.log`). Commit: `c4211edd5`.
- **Done-when (3) — format 2 newer and format 0 older findings**: met. `order: test-first`. Tests: `PlanDialectTest.otherFormatGetsTheDialectFinding`, `PlanUnitReaderTest.gapIsRefusedByTheCore` (plus malformed `bad-header` row `plan.format-outdated`). Failing run: commit `c4211edd5`, job `6472c85cc5ce412a9c7afd6e9289c092` (2 failures; `.plan/local/marshalld/job-logs/6472c85cc5ce412a9c7afd6e9289c092.log`). Commit: `14c01e8eb`.
- **Done-when (4) — `plan.aborted` without a route, another unreached state still has `verify.graph`**: met. `order: test-first`. Test: `PlanUnitVerifierTest.abortTerminalsAreEnteredByTheEngine`. Failing run: commit `14c01e8eb`, job `87340713a8bf416aa062d5389903e034` (expected 1 finding, got 3; `.plan/local/marshalld/job-logs/87340713a8bf416aa062d5389903e034.log`). Commit: `07b334f51`.
- **Done-when (5) — entry line/column as the parser, no closed-gap sentence, full `verify` green**: met. `order: none`. Tests: `PlanUnitReaderTest.Readable.projectsTheTreeOfTheParser` (all readable resources, places included), `GrammarProductionsHaveAPlaceTest.everyProductionHasARow`; full `verify` and `verify -Pcoverage` on the final merged head `a5274bf58` (jobs `ec49ae46d3a74b758d6811db21f2a1a5`, `883c0bebbf894b2c82cfa4d36dc3e87d`), with `quality-gate` (`275bed1645f14c22977c634a46e0fc9e`), `module-tests` (`36f2dbe623444ef19d641c33ad0e17dc`) and `test-compile` (`c15ffe3c271a4cfbb1e317c652b78673`) also green. Commits: `032c854c9` (projection and docs), `76c2ca65e` (self-review corrections), `5e43bee95` (Sourcery test-strengthening fixes); merge heads `ede1c5d25`, `a5274bf58`.

Per-head `module-tests` / `test-compile` runs against pushed heads:
- `76c2ca65e`: module-tests job `539d57b2a4724fc4babfb68a369332fe` (1036s, success), test-compile job `4b92ee2214dc47f6a9c150d0cb4d9528` (8s, success)
- `ede1c5d25`: module-tests job `a0a3ca262f9f46c199d2aa8479938c09` (973s, success), test-compile job `40de27587f4e4f3fad70a16f934acc2b` (8s, success)
- `5e43bee95`: module-tests job `3795637c437f4749882a9f4172b8686f` (1002s, success), test-compile job `7bf7511e9f204ae695fc495f9258112a` (9s, success)
- `a5274bf58`: module-tests job `36f2dbe623444ef19d641c33ad0e17dc` (1019s, success), test-compile job `c15ffe3c271a4cfbb1e317c652b78673` (9s, success)

## 2. Personas and skills

- Steps: production code D1–D4 applied `persona-implementer`; tests applied `persona-module-tester`; self-review and PR triage applied `persona-code-reviewer`; D5 documentation applied `persona-documenter`.
- Per deliverable domain skills: D1–D4 named `pm-dev-java:java-core`, `pm-dev-java:java-null-safety`, `pm-dev-java:java-lombok`, `pm-dev-java:javadoc`, `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`; D5 additionally named `pm-documents:ref-asciidoc`. All were loaded before work.
- Skills added for surface drift: none (`skills added: none`). The README wording and `doc/Traceability.adoc` link text were touched as documentation corrections; no additional domain skill was needed.

## 3. Hypotheses

The spec carries OBSERVED claims, no `HYPOTHESIS` labels. Every observed premise held at `main`:
- `Mutations.GAPS` pinned the three differences (`Mutations.java` at `f2918a3c4`, lines 52–55); the text and placeholder entries left the map in D1/D2, format 2 remains pinned at line 52.
- `PlanWords` left `consult` out of reserved and the guide claimed the core refused reserved link-id/suffix/entry-name words (`PlanWords.java` at `f2918a3c4` lines 52–57, 95–97; guide now rewritten).
- `version.cui-workflow` was `0.1.0-SNAPSHOT` in `pom.xml:71`; the published snapshot supplied the core APIs used (`Dialect.Builder.otherFormat`, `enteredByClient`, `Words.Builder.placeholders(Predicate)`, `text` input type, `EntryDeclaration.location`).
- The core exposes all five capabilities (verified against `cuioss/cui-workflow` at `60b736b`).

## 4. Findings

- Self-review round 1: 3 minor findings — README overstatement, stale `PlanWordsTest` display name, `PlanRules` Javadoc mapping claim — fixed in `76c2ca65e`. Round 2: nothing open.
- Coderabbit review on `76c2ca65e`: 1 body finding `coderabbit additional additional-1` (README compatibility wording) — fixed in `53038d948`; disposition `coderabbit additional additional-1 — 53038d948`.
- Sourcery auto-review on `ede1c5d25`: 3 inline threads — unreachable ordinary terminal not exercised (`PRRT_kwDOVBd2NM7LCUzR`), placeholder negative cases missing (`PRRT_kwDOVBd2NM7LCUzS`), new contract literals lacking display-name/comment context (`PRRT_kwDOVBd2NM7LCUzV`) — all fixed in `5e43bee95`, replied to and resolved.
- CI: green on final head `a5274bf58` (Maven build, integration tests, SonarCloud Code Analysis, Sourcery review all pass).
- Sonar: 0 open new-code issues, 0 hotpots, quality gate `OK` (`new_coverage` 100.0).

## 5. Reviewers

- **coderabbit (required, quota-limited, `review_complete_after_handling: true`)**: reviewed. Review `COMMENTED` on `76c2ca65e` at `2027-01-01T03:18:36Z`; marker covered commit `76c2ca65e`; current head `a5274bf58` is covered by `review_complete_after_handling` after its one finding was disposed. Trigger history: `22:23:44Z` @coderabbitai review refused (rate limit); `23:56:44Z` retrigger refused; `01:37:48Z` retrigger + `01:38:00Z` escalated @coderabbitai full review refused (rate limit, said 59 min; waited the 90-minute policy); `03:13:59Z` retrigger produced the review at `03:18:36Z`. Every finding handled (1/1).
- **sourcery (optional, quota-limited)**: refused quota `22:23:56Z` on first trigger; auto-reviewed `ede1c5d25` at `03:28:08Z` with 3 findings, all handled in `5e43bee95` and threads resolved; re-triggered on `a5274bf58` and its review check passed with no new findings.
- Standing review authorization: not needed as the sole path; `review_complete_after_handling` covers the later heads and every finding was handled.

## 6. Operator questions

None asked. Free-text operator messages: none.

## 7. Rule check

`guard: none on this harness (unenforced)` (resolve reported `guard: none`; `guard_log` `.plan/temp/guard.log`). No shell file read/list commands were used (files read/searched with file tools); shell was used for git, `date`, executor script calls and sanctioned worktree cleanup. Routed builds: 36 `daemon_longpoll`, 0 `in_process_fallback`; 1 cancelled queued own coverage job `41fb1385c4004b5fb6669ce3e65b4921` (disposition: corrected head moved to `76c2ca65e`). No session restarts; self-review sub-agent dispatched twice (rounds 1 and 2), no killed sub-agents. Spec read: `spec_source: ledger_worktree`, no `spec_differ` marker. `executor-skew`: `match` (executor `0.1.2371`, lane `0.1.2371`).

## 8. Build server

Setup preflight: `ready` (registered). All 36 builds resolved `routed` with mechanism `daemon_longpoll` (from each build's `[BUILD-SERVER] resolved build` stderr line); 0 `in_process_fallback`. No degraded fallback and no launch-fault retry. Notable retries: verify at `f051fbf23` first run job `bb8dbdf65e924e84b84c8a8d0f901600` failed only in untouched `pm-core` `DiagnosticCollectorRedactionTest.hostileUrlFloodThroughTheDiagnosticConstructor` (120s execution timeout under load); rerun job `365aa82e1d854557be7b67f09e80eca0` green (1091s). `verify -Pcoverage` at `ede1c5d25` hit the explicit 1317s bound (job `5611d4393dd54430a5ba097099f457b4`, `timeout_used_seconds: 1317`, `timeout_source: explicit`); continued with split form (`quality-gate`, `test-compile`, `module-tests` all green) and reran coverage with raised bound 2400 (job `c762fac659d5420895b360c3761fdbcc`, green 1180s). No `runtime_stamp_reason` was reported. Cancelled job `41fb1385c4004b5fb6669ce3e65b4921` was a queued own coverage build at `f051fbf23`, killed with reason `cancelled`; disposition: discarded in favour of the corrected head.

## 9. Residue

None open. The one pinned acceptance difference (core refuses a newer-format unit that `WorkflowParser` reads) remains by design and is named in the guide, ADR 001 and the owed-work register. Surface delta: `pm-workflow/README.adoc` was corrected for the self-review and the coderabbit finding (not listed in the declared Expected Surface); `doc/Traceability.adoc` had only its link text updated.
