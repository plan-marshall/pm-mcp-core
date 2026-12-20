envelope_version=1
sender_type=plan
sender_id=rb-kit-03-kit-fetches
epic=pm-mcp-core-kit
kind=landing
created=2026-12-20T15:17:00Z

```landing-facts
schema=landing-facts/1
plan_id=rb-kit-03-kit-fetches
epic=pm-mcp-core-kit
pr=#1119
merge_state=merged
cleanup_owed=false
deliverables_total=5
deliverables_done=5
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2304
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

guard: none on this harness (unenforced)

# PLAN-KIT-03 — the kit's fetches and absolute-address flag

Merged PR #1119 as `8ca532125a5201e2ac84d15cfeb26609d1890b9e`; branch `feature/kit-03-kit-fetches` and worktree
`.plan/local/worktrees/kit-03-kit-fetches` removed, client branch ref pruned, main switched and pulled.

## 1. Deliverables

Every Done-when below is met as written; the order is the progress file's recorded evidence order and the failing run
is the commit plus output identifier named there. The PR body's **Test evidence** section carries the same orders so a
later reader can check them after the branch is gone.

- **D1(a)** — met; order `test-first`; tests `ArchiveFetcherTest.matchingDigestDownloads`,
  `ArchiveFetcherTest.requestCarriesNothingAboutTheMachine`; failing run `6ba08951c` output
  `maven-2026-12-20-092615.log`; commit `237ad1723`.
- **D1(b)** — met; order `test-first`; tests `ArchiveFetcherTest.digestMismatchLeavesNothingBehind`,
  `tooLargeLeavesNothingBehind`, `timedOutLeavesNothingBehind`, `bodyTimedOutLeavesNothingBehind`,
  `redirectToCleartextRefused`, `connectionFailureLeavesNothingBehind`; failing run `6ba08951c` output
  `maven-2026-12-20-092615.log`; commit `237ad1723`.
- **D1(c)** — met; order `test-first`; tests `ArchiveFetcherTest.requestCarriesNothingAboutTheMachine`,
  `KitCallersArchTest.noMainCallerOutsideKit`, `KitCallersArchTest.matchedControls`; failing run `6ba08951c` output
  `maven-2026-12-20-092615.log`; commit `237ad1723`.
- **D2(a)** — met; order `test-first`; tests `ReleaseLookupTest.newerReleaseWithPinAge`,
  `ReleaseLookupTest.equalReleaseIsNoNewerRelease`, `KitFetchIT.releaseLookupMakesOnlyItsRequest`; failing run
  `237ad1723` output `maven-2026-12-20-093102.log`; commit `389ec94e4`. Verify-first: the lookup serves archive and
  release-asset sources only and leaves the git commit lookup to the providers epic.
- **D2(b)** — met; order `test-first`; tests `ReleaseLookupTest.unreachableIsFailed`,
  `ReleaseLookupTest.malformedResponseIsFailed`; failing run `237ad1723` output `maven-2026-12-20-093102.log`; commit
  `389ec94e4`.
- **D2(c)** — met; order `test-first`; tests `ReleaseLookupTest.credentialRuleAppliesUnchanged`,
  `ReleaseLookupTest.crossOriginRedirectIsRefused`; failing run `237ad1723` output `maven-2026-12-20-093102.log`;
  commit `389ec94e4`.
- **D3(a)** — met; order `test-first`; tests `SourceCredentialTest.entryOfOriginIsSentAndOthersGetNone`,
  `crossOriginRedirectStripsAuthorization`, `originRuleMatchesExactOrigin`; failing run `389ec94e4` output
  `maven-2026-12-20-093443.log`; commit `168e492f7`.
- **D3(b)** — met; order `test-first`; tests `OutboundCallsArchTest.allowListHasNoDeadEntryAndNoUnlistedUser`,
  `exemptionMapDidNotGrow`, `DestinationControls` matched control; failing run `389ec94e4` output
  `maven-2026-12-20-093443.log`; commit `168e492f7`.
- **D3(c)** — met; order `none`; documentation `runtime-guard.adoc`, `runtime-kit.adoc` and ADR
  `runtime-guard/001` verified by reading, no failing output captured for documentation; commit `168e492f7`.
- **D4** — met; order `none` (integration guard of the fetchers built in D1–D3; no failing output captured); test
  `KitFetchIT` (six scenarios including `noKitActMakesNoRequest`, which runs the real start-up steps, a project
  enrolment and a plan worker-ending request before asserting no fixture request); passed with
  `verify -Pintegration-tests -pl pm-runtime -am` (`maven-2026-12-20-113444.log`, 60 tests green); commit
  `d459e80be`.
- **D5(a)** — met; order `test-first`; tests `AbsoluteAddressScanTest.findsAddressInContext`,
  `findsEveryAddressInOrder`, `absoluteLinkDestinationIsASpan`; failing run `d459e80be` output
  `maven-2026-12-20-103438.log`; commit `c34a02b42`.
- **D5(b)** — met; order `test-first`; tests `IntakeVerdictTest.flagComputedOnEveryCallNotFromCachedVerdict`,
  `flagSpansStayBesideScreenerSpans`, `alreadySuspiciousStaysSuspicious`; failing run `d459e80be` output
  `maven-2026-12-20-103438.log`; commit `c34a02b42`.
- **D5(c)** — met; order `test-first`; tests `IntakeVerdictTest.cleanScreenerStillFlagsAddress`,
  `twinWithoutAddressStaysClean`; failing run `d459e80be` output `maven-2026-12-20-103438.log`; commit `c34a02b42`.
- **D5(d)** — met; order `none`; documentation `doc/implementation-watch/kits.adoc` (`PM-WATCH-TOOL-31`),
  `doc/plans/owed-outside.adoc`, `runtime-kit.adoc` and `doc/Traceability.adoc` verified by reading, no failing output
  captured; commit `c34a02b42`. Verify-first: the scan is a raw text scan, not the `commonmark` tree of
  `IngestionValidator`, because its parser is built without the autolink extension and `checkLink` checks only a
  `Link` node; bare addresses in prose, inline code, fenced blocks and supporting files are returned as spans. The
  scan has no caller outside `IntakeVerdict` until the intake driver exists; the landing says so.

Per-head test runs against pushed heads: at `2f489e7a6` module-tests `package -pl pm-runtime` green (4706 tests,
`maven-2026-12-20-112721.log`), test-compile `package -DskipTests -pl pm-runtime` green
(`maven-2026-12-20-113056.log`), coverage `verify -Pcoverage -pl pm-runtime` green (4706 tests,
`maven-2026-12-20-113106.log`), integration `verify -Pintegration-tests -pl pm-runtime -am` green (60 tests,
`maven-2026-12-20-113444.log`); at `c68bf8728` quality-gate `verify -Ppre-commit -pl pm-runtime` green (4705 tests,
`maven-2026-12-20-113850.log`), module-tests `package -pl pm-runtime` green (4705 tests,
`maven-2026-12-20-114347.log`) and test-compile green (`maven-2026-12-20-114730.log`); at final head `d33f6b36d`
CI Maven Build and Integration Tests green with SonarCloud Code Analysis success, and the local pm-runtime
quality-gate green (4780 tests, `maven-2026-12-20-144036.log`).

## 2. Personas and skills

- **Deliverable personas (resolve rows):** D1 `persona-implementer`, D2 `persona-implementer`, D3
  `persona-implementer`, D4 `persona-module-tester`, D5 `persona-implementer`. Self-review and PR-comment triage used
  `persona-code-reviewer`; the credential-origin work applied the security-expert standard for secrets and trust
  boundaries; documentation updates applied the documenter standard.
- **D1 skills:** `pm-dev-java:java-core`, `pm-dev-java:java-null-safety`, `pm-dev-java:java-lombok`,
  `pm-dev-java:javadoc`, `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-http`,
  `pm-dev-java-cui:cui-http-testing`, `pm-dev-java-cui:cui-testing`, `pm-documents:ref-asciidoc`.
- **D2 skills:** same as D1.
- **D3 skills:** `pm-dev-java:java-core`, `pm-dev-java:java-null-safety`, `pm-dev-java:javadoc`,
  `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-http`, `pm-dev-java-cui:cui-http-testing`,
  `pm-dev-java-cui:cui-testing`, `pm-documents:ref-asciidoc`.
- **D4 skills:** `pm-dev-java:java-core`, `pm-dev-java:java-null-safety`, `pm-dev-java:javadoc`,
  `pm-dev-java:junit-core`, `pm-dev-java:junit-integration`, `pm-dev-java-cui:cui-http-testing`,
  `pm-dev-java-cui:cui-testing`, `pm-documents:ref-asciidoc`.
- **D5 skills:** `pm-dev-java:java-core`, `pm-dev-java:java-null-safety`, `pm-dev-java:java-lombok`,
  `pm-dev-java:javadoc`, `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`, `pm-documents:ref-asciidoc`.
- No surface-drift skill addition was recorded; no global skill was declared.

## 3. Hypotheses

- **D1 hypothesis — refuted:** `HuggingFaceSourceRepository` / `LfsBatchClient` are the bounded-download pattern and
  share candidates; no such class exists in this tree at `6ba08951c` (the credentials package has `SecretStore` only,
  and `SpeechProviderClient` is the closest destination-class pattern).
- **D2 hypothesis — confirmed:** the specification names a release lookup for archive sources and no more —
  `kits/01-items-and-registry.adoc` § `kit-registry` (*Check*) names "a newer commit or release"; the commit lookup is
  git-kind and belongs to the providers epic, so `ReleaseLookup` serves archive / release-asset sources only.
- **D3 hypothesis — refuted:** the credential entry of a host is readable through a type of `runtime.credentials` by
  host name; `runtime.credentials` has only `SecretStore` by `CredentialAccount` (no origin lookup), so
  `SourceCredential` adds the origin rule over the existing store and takes entries from the operator-act path,
  adding no store.
- **D4 verify-first:** the integration layout is failsafe `*IT` under `pm-runtime/src/test/java` (no `src/it`
  directory; existing ITs follow this layout).
- **D5 verify-first:** raw text scan chosen over the `commonmark` tree because `IngestionValidator` builds
  `Parser.builder()` without the autolink extension (bare address stays plain text) and `checkLink` checks only
  `Link` nodes; the text scan gives spans in prose, inline code, fenced blocks and supporting files.
- **Archive pin form verify-first:** the source record is a URL plus an expected SHA-256, as read from
  `kits/02-intake.adoc#kit-intake` and `store-schemas/12-machine-stores.adoc#kit-registry`.

## 4. Findings

- **Self-review round 1:** M-1 (`KitFetchIT` no-kit-act scenario vacuous — fixed by running `StartupSequence`,
  `Enrolments.enrol` and `PlanWorkerEnding.end` in `KitFetchIT`); M-2 (streamed body time bound — fixed with a
  deadline check and body-delay test); M-3 (D4 order `none` recorded); m-4 (`ReleaseLookup` cross-origin redirect
  test), m-5 (remove vacuous dir), m-6 (origin path/query/fragment), m-7 (`!` and link span test), m-8 (catch
  `IllegalArgumentException` / `IllegalStateException`), and docs updated. Commit `2f489e7a6`.
- **Self-review round 2:** all Done-when met; minor docs/wording/caller-guard tweaks closed; round 3 dispatched.
- **Self-review round 3:** clear — no open findings (HEAD `c68bf8728`); tweak commit `c68bf8728`.
- **CodeRabbit review:** 5 inline threads and review-body comments on `c68bf8728`; fixed in `c324bf041` (watchdog
  deadlines, bounded `ReleaseLookup` body, scan delimiters, `Optional` header helpers, shared caller list, fixture
  package-info/`@UtilityClass`, coverage tests); all 5 threads replied and resolved and the review-body disposition
  comment posted; final `review-gate` on the merge head reports 0 unresolved threads and 0 body findings.
- **CI / Sonar:** first CI run failed only Sonar new-code coverage 73.6%; Sonar findings were cleared in
  `7969cd139` (complexity split, interrupts in watchdogs, repeated literals, redundant null checks, test throws and
  `assertThrows` lambdas, validation/refusal coverage tests), then the remaining `java:S3776` complexity in
  `8445a914d` and `java:S107` parameter count in `0707a0634`; final gate OK on `d33f6b36d` with new-code coverage
  83.0% and 0 confirmed open issues. A flaky marker test was fixed in `a473715ab`.
- **Pre-existing drift:** pm-core `WorkerParametersTest` expected the older `ack_deadline_seconds` than the shipped
  `pm-api` snapshot/spec; fixed in `7133f3d80` so CI could pass, and `03cb0ef0d` on main carried the same correction.
- **Pre-commit rewrites:** the build's pre-commit profile rewrote import/format lines in main-merged files
  (`NeedsOperator.java` committed in `d33f6b36d`; five files generated after the local gate in the merged worktree
  were restored to the merged commit before worktree removal).

## 5. Reviewers

| Reviewer | Kind | Trigger and history | Status | Head covered |
|---|---|---|---|---|
| CodeRabbit | required, quota-limited, `review_complete_after_handling: true` | triggered `@coderabbitai review` at 2026-12-20T11:48Z on `c68bf8728`; 5 inline threads + body comments, all replied/resolved; no re-trigger needed after later heads | reviewed | `c68bf8728` reviewed; current merge head `d33f6b36d` covered by the recorded complete review and `review-gate` `merge_allowed: true` |
| Sourcery | optional, quota-limited | triggered `@sourcery-ai review` at 2026-12-20T11:48Z on `c68bf8728`; refused due monthly quota, non-gating | refused | n/a |

Standing review authorization: CodeRabbit is the required reviewer; its review on record plus every finding handled
made the later merge and style commits admissible without re-triggering. The final `review-gate` (with
`--required-reviewer coderabbit`) reported `merge_allowed: true`, unresolved review threads 0, review-body findings
total 0, handled 0; the run's progress file records no `finding:` lines because no finding remained undisposed.
Sourcery's quota refusal is non-gating because the optional reviewer carries no merge condition.

## 6. Operator questions

None asked; no free-text operator messages and no model switches occurred in this run.

## 7. Rule check

- **Guard:** `guard: none on this harness (unenforced)` — no guard log was consulted as enforcement evidence.
- **Spec source:** `resolve` read the spec from the ledger worktree (`spec_source: ledger_worktree`); no
  `spec_differ` marker was reported.
- **Executor skew:** `match` — executor 0.1.2304 and lane 0.1.2304; no regeneration needed.
- **Rule deviations by this run's own actions:** shell calls were chained in a few inspection/cleanup commands
  (`&&`, `;` and a pipe) and shell `sed`/`wc`/`head` were used to inspect logs and tool output instead of only file
  tools; `git restore` was used once on five build-generated pre-commit rewrite files in the already-merged worktree
  so the clean-status check could remove it; an auxiliary `maven install -pl pm-core -DskipTests` refreshed the local
  `pm-core` SNAPSHOT after merging main's `ProviderUrl` change, and a `-Dtest=!AsciidocLinkCheckerTest` gate variant
  was attempted and failed on `BuildGuardsIT` before the module-scoped gate was run; no operator messages, commits
  outside trailers, dependency/POM changes, or direct CI CLIs were used. The pre-existing full-reactor
  `AsciidocLinkCheckerTest` German-locale failure in untouched `pm-core` is the same environment failure recorded in
  PLAN-KIT-02's landing; the module-scoped pm-runtime gate and CI full builds passed.
- **Restarts/sub-agents:** no restarts, killed sub-agents or re-dispatches are recorded in the progress file; self-review
  rounds 1–3 and their fixes are recorded there.
- **Commit trailer:** every commit on the branch ended with `Co-Authored-By: plan-marshall <noreply@cuioss.de>`; the
  PR body carries no attribution footer and the merge commit was produced by the queue.

## 8. Build server

- **Setup preflight:** `down` with reason `unreachable`; the resolve result also reported `build_server: down`,
  `build_server_reason: unreachable`.
- **Mechanisms:** `daemon_longpoll: 0`; `in_process_fallback: many` (all routed builds in the run fell back
  in-process). Every build entry reported `resolved=in_process, reason=unreachable, mechanism=in_process_fallback`;
  the fallback list is therefore one entry per build, `degraded` with reason `unreachable`, never a daemon submission.
- **Killed jobs:** none. **Runtime stamp:** resolve returned no `runtime_stamp_reason`; plugin version is deliberately
  `unknown`.

## 9. Residue

The scan `AbsoluteAddressScan` has no production caller outside `IntakeVerdict` until the intake driver exists; the
landing states this as the deliverable requires. Owed outside is recorded in `doc/plans/owed-outside.adoc`,
`PM-WATCH-TOOL-30`/`PM-WATCH-TOOL-31` and `doc/Traceability.adoc`: the git fetch of a pin and its destination class
and recording fixture git host are owed to the providers epic (`pm-mcp-core-providers`); the intake driver, the
`kit add`, `kit update` and `kit check` acts and screens, and registry stores are owed to `plan-marshall-mcp`; the
route of `kit-intake.screen` sending a `clean` verdict with a flag span to `kit-intake.suspicious` (item 18) and the
`kit-item` corpus items belong to `plan-marshall-mcp`. The `runtime.kit` archive/release/credential package and its
guards are in `pm-runtime`. Cleanup is complete: worktree removed without force, local and remote branch refs pruned,
main switched and pulled to `8ca532125a5201e2ac84d15cfeb26609d1890b9e`. No base worktree was created or left behind.
