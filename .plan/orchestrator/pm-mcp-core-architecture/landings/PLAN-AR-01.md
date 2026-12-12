# Landing Analysis: PLAN-AR-01 — The Axis C and D contracts, the Axis D adapter and the two provenance-preserving merges

epic: pm-mcp-core-architecture
workstream: WS-01
pr: #861 (merge commit 138690b861e66455253c528c4283de4f8b4a3af5, on `main`)

> Landing record for one shipped plan. Written by `analyze` from the inbox message `rb-ar-01-axis-contracts-and-merges-001.md` (revision 1, amended once), corroborated against git, the PR and the merged code. Profile: `default`.

## Deliverable Fidelity vs Spec

Corroborated first: PR #861 is `merged` into `main` with merge commit `138690b8` (`ci pr view`), the commit is an ancestor of `origin/main`, and `runbook_lane review-gate --pr-number 861` re-reads `unresolved_review_threads: 0`, `review_body_findings_total: 0`, `review_body_findings_handled: 0` — equal to the landing's three numbers, so no difference to classify. `inbox landing-check` reports `complete: false`: `total_tokens` is `unknown` (the harness reports no token total; the lane did not guess). Recorded as an Open Defect.

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 contracts, result types, Axis D adapter | shipped-as-specified | twelve new `core.domain` types; `PathOwnershipAxis` sealed over `DeclarativeDomainAxisD`; `EdgeDerivationAxis` unsealed; `ResolverCall` / `AttributorCall` in `core.architecture`; `DeclarativeDomainAxisDTest`; `DomainArchitectureDirectionArchTest` with its fixture; ADR `core-domain/004`; guide `core-domain.adoc` |
| D2 `DerivationMerge` | shipped-as-specified | rules 1-7 traced clause by clause at `DerivationMerge.java:184-317`; `DerivationMergeTest` |
| D3 `PathAttributionMerge` and documentation | shipped-as-specified | rules 1-6 traced at `PathAttributionMerge.java:197-379`; `PathAttributionMergeTest`; ADR `core-architecture/002`; guides; specification condensed to guide pointers; `PM-WATCH-EXT-42` amended; PM-EXT-1/PM-EXT-2 rows appended |
| Added, unplanned | — | `MergeDiagnostics.java`, `DomainArchitectureImportFixture.java`, `package-info.java` (all named by the lane), Javadoc rewrites of `DomainDescriptor.java:33-36` and `PathClaim.java:18-20` (not named by the lane), nine `core.store` files rewritten by the pre-commit profile (imports, `assertNull`, a re-indent of `readDependency` in `DecisionPartReader`) |

## Three-Layer Analysis

The landing was read on three layers by one read-only leaf (`execution-context-level-3`, `orchestrator.analyze` surface), by reading only. The orchestrator re-read at `file:line` every point recorded below as `checked` and a layer-3 or layer-2 refutation; points it did not re-read are marked. Anything only a run could show is `not shown by reading`.

- **Dispatch:** one read-only leaf per landing — reason: reading merged code is the depth the dispatch rule exists for, and no other landing shares this context.
- **Verdict:** layer 1 findings (2 minor/info, spec sound); layer 2 findings (4 minor); layer 3 findings (6 minor). No blocker, no major.

### Layer 1 — Specified

All eight `## Claim Labels` claims (seven OBSERVED, one HYPOTHESIS) are corroborated against the base and persisted by `corpus set-verdict` (`checked_at 138690b8`, `by pm-mcp-core-architecture/analyze`). The HYPOTHESIS holds by the language rule; the lane's own build probes are not shown by reading.

| Finding | Claim | Verdict | Polarity | Evidence (file:line) |
|---------|-------|---------|----------|----------------------|
| L1-1 | The Done-when "a two-module graph with zero edges is distinguishable from no resolver ran by `dispatchedResolverCount`" holds only against an absent or `NOT_DISPATCHED` resolver: `dispatched()` is `status != NOT_DISPATCHED`, so one `NOT_RUN` resolver gives count 1 with zero edges; spec rule 1 says "excluded from the count of resolvers that ran" | checked (re-read) | refutes | `DerivationMerge.java:139-141`, `:235` |
| L1-2 | "Each assertion fails at `820d9a5c` (no class)" is non-discriminating for a new class: a missing class fails every test by compilation (the lane's mutation reading is what shows failing power) | checked (not re-read; follows from the Done-when wording) | refutes | `doc/plans/domain-extensions-and-architecture.adoc:25` |

**Layer 1 verdict:** findings — 2 (minor, info).

### Layer 2 — Implemented

| Deliverable | Code trace | Test that can fail | Unexplained file / unborne claim | Verdict |
|-------------|------------|--------------------|---------------------------------|---------|
| D1 | `DeclarativeDomainAxisD.java:38-49` | `DeclarativeDomainAxisDTest`, `DomainArchitectureDirectionArchTest` (control fixture, selector non-vacuity control, non-empty import guard) | `DomainDescriptor.java:33-36` and `PathClaim.java:18-20` Javadoc rewrites missing from the lane's surface delta (L2-1) | checked |
| D2 | `DerivationMerge.java:184-317` | `DerivationMergeTest` | sanitiser bound weakly tested (L2-3) | checked |
| D3 | `PathAttributionMerge.java:197-379` | `PathAttributionMergeTest` | absolute-prefix branch untested (L2-2); only the first contender's collision note asserted (L2-4) | checked |

- **L2-1 (minor):** the lane's surface-delta list omits two Javadoc rewrites (`DomainDescriptor.java:33-36`, re-read: the text now names `DeclarativeDomainAxisD` and the path attribution merge; `PathClaim.java:18-20`, not re-read).
- **L2-2 (minor):** the "prefix outside the repository is dropped" test cannot fail on the leading-slash branch: its only absolute row is `'/'`, which normalises to blank, so `prefix.startsWith("/")` (`PathAttributionMerge.java:244`) is never decisive; no `/etc/x`, `..\x` or `C:\x` row. Re-read at `PathAttributionMergeTest.java:219-225` (rows `''`, `'.'`, `'..'`, `'/'`, `'C:/drive'`, `'../outside'`) — `C:/drive` is covered by the drive-letter branch, the leading-slash branch has only the blank-shadowed `'/'`.
- **L2-3 (minor):** the 200-character sanitiser bound is asserted as `endsWith("...")`, `length <= 29 + 200`, shorter than untruncated, one line (`DerivationMergeTest.java:446-453`, re-read); a bound of 100 passes; no 200/201-character input, no `\r`, no empty or null message.
- **L2-4 (minor):** the collision test asserts only the first contender's note (`PathAttributionMergeTest.java:171-173`, re-read) although every contender is told (`noteContenders`, `:403-407`, not re-read).
- **Narrative claim contradicted (minor):** the lane reports `DerivationMergeTest` 441 and `PathAttributionMergeTest` 455 lines; at the merge commit they are **475** and **517** lines (`git show 138690b8:… | wc -l`, re-read). Both exceed the 400-line `junit-core` budget.
- **Not borne out as "corrected in place":** the diff removes the specification's Java listings and replaces them with guide pointers (allowed by D3's "condensed to what the code does not already state").
- Immutability of returned collections is enforced by construction only; no test asserts mutation is rejected (info).
- **Not shown by reading:** the failing run ids, the 6818 green module tests, coverage 80 %, the 21 ITs, Sonar 0 and the full `verify -Ppre-commit` — claimed by the lane from build logs and PR state.

**Layer 2 verdict:** findings — 5 (4 minor, 1 narrative).

### Layer 3 — Correct

No blocker or major. Determinism (`TreeMap` over total comparators), segment-boundary longest-prefix lookup (`.marshalls/x` cannot match `.marshall/`), repository-escape and drive-letter filters, failing-attributor and failing-resolver isolation for the checked exceptions, immutability by `List.copyOf` / unmodifiable maps, null fail-fast and statelessness all hold by reading.

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `DerivationMerge.java:189`, `PathAttributionMerge.java:299` (re-read) | a resolver or attributor that throws an unchecked exception, returns `null`, or builds a result with a null edge (`ResolverExecutionResult.java:49`, `List.copyOf` NPE) | only the checked `ResolverException` / `AttributorException` are folded into `ERROR`; any other failure aborts the whole merge and loses every sibling's edges — contradicting the guide's "no producer output ever aborts a merge"; consistent with the project's generic-catch ban | minor |
| L3-2 | `DerivationMerge.java:190`, `:220-225` (re-read) | a call returning a result whose `resolverId` differs from `call.resolverId()` | `invoke` never compares them; the report is filed under the result's id, so a second call returning the same inner id is dropped as a "duplicate" while its own id is missing from the reports | minor |
| L3-3 | `ResolverExecutionResult.java:45-51`, `DerivationMerge.java:269` (re-read) | `NOT_RUN` with reason `NONE`, `NOT_DISPATCHED` with `ABSENT`, or `RAN` with a non-`NONE` reason | status/reason coherence is unenforced; a `RAN` result's reason is silently rewritten to `NONE`; rule 4's "explicit reason" is a convention | minor |
| L3-4 | `MergeDiagnostics.java:43` (re-read) | message containing `U+2028`, `U+2029`, `U+0085`, VT, FF, ESC or NUL; text cut at 197 UTF-16 units splitting a surrogate pair; an anonymous exception class (`getSimpleName()` empty) | only `[\r\n\t]+` is collapsed, so the "single line" note can still contain line terminators and control characters | minor |
| L3-5 | `PathAttributionMerge.java:324-336`, `DerivationMerge.java:280-296` (not re-read) | a prefix `x\nmerge: forged` or a 100k-character module name | drop notes embed producer text raw and unbounded; a forged multi-line `merge: ` note or an unbounded report (`PathAttributionMergeTest.java:257-272` puts a newline in a prefix and asserts only the drop) | minor |
| L3-6 | `PathAttributionMerge.java:197` (not re-read) | looked-up path `docs/../secret/x` with claim `docs` | no repository-escape policy on the looked-up path while the claim side rejects `..` (`:245`, re-read); spec-faithful but asymmetric, matters if PLAN-AR-08 uses the owner for a decision | minor |

Infos, kept here: drive-relative `C:foo` is admitted (`PathAttributionMerge.java:56`); `a/./b` and `a//b` are admitted and match only the identically spelled lookup; a collided prefix lets paths under it fall through to a shorter ancestor claim; `WorkspaceDiscoveryContext` Javadoc says "absolute root" but the constructor only null-checks (`:34-37`); `CandidateAdmission` / `ClaimAdmission` pass a `@Nullable` note into `List<String>.add` (a JSpecify checker's verdict is not shown by reading).

**Layer 3 not shown by reading:** whether the tests pass, whether the mutants named in layer 2 survive, whether the assertion-message scanner accepts every message (a spot check of ~40 messages is within 20-60), and the two macOS-only environment failures — all run-shown only.

**Layer 3 verdict:** findings — 6 (all minor).

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md § Code Standards | records of 4+ components carry `@Builder` | conforms | `ResolverExecutionResult`, `ResolverStatusReport`, `MergedDependencyEdge`, `AttributorReport` |
| CLAUDE.md § Code Standards | `@NullMarked` package-info; `Optional` only as a return type | conforms | `domain/package-info.java`, `architecture/package-info.java:21`; `normalizePrefix`, `attributePath` return `Optional` |
| CLAUDE.md § Code Standards | never catch or throw generic `Exception` / `RuntimeException` / `Throwable` | conforms | only `ResolverException` and `AttributorException` are caught (the consequence is L3-1) |
| CLAUDE.md § Code Standards | JUnit 5 only, no Mockito, generators, no AAA comments, no new hand-written double | conforms | all three test classes; `DomainArchitectureImportFixture` is a control fixture |
| CLAUDE.md § Code Standards | every assertion carries a 20-60 character message | not_shown_by_reading | spot check within range, scanner run not shown |
| CLAUDE.md § Build / Dependencies | no new dependency, `pom.xml` unedited, no log record | conforms | no `pom.xml` in the 43-file diff |
| java-core / javadoc | Javadoc on every public type and package | conforms | all twelve domain types and four architecture types carry Javadoc with `@since 0.1` |
| junit-core | test class within the 400-line budget | **deviates** | `DerivationMergeTest` 475 lines, `PathAttributionMergeTest` 517 lines (the lane reported 441 / 455) |
| CLAUDE.md § Project | specification, watch, Traceability, ADR and guides in the same PR | conforms | both ADRs, both guides, watch, Traceability rows; `pm-documents:ref-asciidoc` was not loaded (lane's own process miss) |

## Minors kept here (no deliverable)

Under the `default` profile minors and infos stay in the landing record and are not separately chased. The six layer-3 minors are, however, reported to the operator in the turn this record was written (see Follow-Ups); none becomes a plan without the operator's word.

| Finding | Severity | File:line |
|---------|----------|-----------|
| L1-1, L1-2 | minor, info | `DerivationMerge.java:139-141`; `doc/plans/domain-extensions-and-architecture.adoc:25` |
| L2-1 … L2-4, size deviation | minor | see Layer 2 |
| the infos listed under Layer 3 | info | see Layer 3 |

## Metrics and Anomalies

- Tokens: `unknown` — the harness (`opencode`, model `deepseek-v4.1-flash/high`, effort `high`) reports no token total; the lane wrote `unknown` rather than a guess. Recorded as an Open Defect (`landing-check` `complete: false`, `missing_keys: total_tokens`).
- Duration: not stated by the landing.
- Anomalies: the lane's report states two test-file sizes that the merge commit contradicts (441/455 vs 475/517); `pm-documents:ref-asciidoc` declared for D3 but not loaded; about thirty shell `ls`/`grep`/`cp`/`rm` operations against the lane's file-tool rule (recorded by the lane itself); the lane asked the operator one question (uncommitted `pm-provider-git` work in the main checkout — "proceed, leave them untouched"); no guard on this harness.

## Routing and Merge Behavior

- Review: `coderabbit` (required) reviewed `1d7d9362`, four findings, all fixed with tests and their threads resolved; `sourcery` (optional) refused on quota, not gating. Re-read of the review numbers at analysis time: `unresolved_review_threads 0`, `review_body_findings_total 0`, `review_body_findings_handled 0` per `review-gate` (`merge_allowed: true`, `all_handled`); `review_body_findings_handled` is a number the provider alone cannot reproduce and its `finding:` lines (progress file) were not re-read — **not re-verified**, not a difference.
- CI/merge: merged through the merge queue as `138690b8`; no rebase conflict reported.
- Sonar: the landing claims `sonar_open_new_issues: 0` (head read, 0 hotspots) after fixing 11 issues across two rounds; this analysis did not re-run the Sonar read — **not re-verified**.
- Parallelization: AR-01 and AR-04 ran together; no collision was reported by either lane (their only shared file is an append to `doc/Traceability.adoc`, declared). No overlap to record.

## Reconciliation Actions

- [x] row `status` → `shipped`
- [x] row `pr` stamped `861`
- [x] row `landing` stamped `landings/PLAN-AR-01.md`
- [x] row `plan_marshall_plan_id` stamped `ar-01-axis-contracts-and-merges` (from the sender `rb-ar-01-axis-contracts-and-merges`)
- [x] eight claim verdicts persisted (`corroborated`) on the spec
- [x] epic.md narrative reconciled: Open Defect for the incomplete landing; Watch for the layer-3 minors that PLAN-AR-06 and PLAN-AR-08 consume
- [x] resume anchor updated, `queue-view.md` regenerated and committed
- [x] inbox message archived, pair archived with `archive-plan`

## Follow-Ups

Routed per the `default` plan profile (`standards/plan-profiles/default.md`, § Handling leftovers): layer-3 defects are reported to the operator at once and never fixed inline; they become a staged fix-plan spec only on the operator's word. Nothing here was staged.

- L3-1 to L3-6 (the merge hardening gaps): reported to the operator; candidate for a staged fix plan or a fold into the open staged spec PLAN-AR-06 (which seals `EdgeDerivationAxis` and builds the resolvers over `DerivationMerge`) — **awaiting the operator's word**. L3-6 also matters to PLAN-AR-08, which reads the owner. Recorded as a Watch in `epic.md`.
- L2-2 to L2-4 (test gaps) and the over-budget test files: kept in this record.
- The lane process misses (`ref-asciidoc` not loaded, shell file operations) are the lane's own to correct; recorded here only.
