envelope_version=1
sender_type=plan
sender_id=rb-ar-24-documentation-verbs-fifth-leftovers
epic=pm-mcp-core-architecture
kind=landing
created=2026-12-21T13:06:38Z

```landing-facts
schema=landing-facts/1
plan_id=rb-ar-24-documentation-verbs-fifth-leftovers
epic=pm-mcp-core-architecture
pr=#1142
merge_state=merged
cleanup_owed=false
deliverables_total=3
deliverables_done=2
total_tokens=unknown
harness=antigravity
model=unknown
effort=unknown
plugin_version=0.1.0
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
Standing rules: s5 (2026-12-18), R01, R02, R05, R06, R07, R08, R10, R11, R14, R19, R20, R23, R24.
Merged PR `#1142` via the `main` merge queue in `e924100b24e093afafcfb49284272a47324a1144` (merge_group run `50805376102`). Full per-clause `order` evidence is also preserved in PR `#1142`'s **Test evidence** section.

## 1. Deliverables

- **Deliverable 1 (fully met — commits `7496b6590`, `b94d9fbba`):**
  - D1(a): `met`, `order: test-first`, `AsciidocFormatterTest$Rules#manySmallTablesShareDocumentWorkBudget`; failing run at `324888921` (`.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-21-101713.log`, >2000 ms timeout vs 383 ms single-table control; arithmetic ~100,001 units/table, ~4.99e9/pass, ~1.50e10 across 3 formatter passes).
  - D1(b): `met`, `order: test-first`, `AsciidocFormatterTest$Rules#manySmallTablesShareDocumentWorkBudget` (matched byte-size single-table control added in `b94d9fbba`) + `#trackerWorkBudgetIsSharedAcrossTables` (exact cap `<= TABLE_WORK_BUDGET`); failing run at `324888921` (`maven-2026-12-21-101713.log`); passed at `7496b6590` (`maven-2026-12-21-101839.log`), `b94d9fbba` (`maven-2026-12-21-103952.log`), and `7ec4a9424` (`maven-2026-12-21-123126.log`).
  - D1(c): `met`, `order: test-first`, `AsciidocFormatterTest$Rules#hostileBackslashSeparatorIsLinear` + `#backslashSeparatorEscapingTracksRunParity` (with `\x\y` non-backslash reset case); failing run at `324888921` (`maven-2026-12-21-101713.log`, >2000 ms timeout); passed at `7496b6590`, `b94d9fbba`, and `7ec4a9424`.
  - D1(d): `met`, `order: none`, ADR `core-domain/006`, `pm-core/doc/developer/core-domain.adoc`, `doc/specification/domain-extensions/01-four-axis-architecture.adoc`, and `BlockTracker.TableLayout` Javadoc updated to match `BlockTracker.spend()` (`100,000` units/tracker pass; formatter 3 passes = `300,000`; link checker 1 pass for `check` + 1 per unique uncached anchor target document via `extractAnchors` = `200,000` for self-referencing doc) and incremental linear escape tracking.
- **Deliverable 2 (fully met — commits `68c26fac5`, `9fbf34b2f`):**
  - D2(a): `met`, `order: test-first`, `AsciidocLinkCheckerTest#sectionIdAgreesWithRecordedAsciidoctorOutput` (15 new standalone Asciidoctor 2.0.26 rows in `section-ids.tsv`); failing run at `7496b6590` (`maven-2026-12-21-102009.log`, 6 entity rows failed); passed at `68c26fac5` (`maven-2026-12-21-102134.log`) and `7ec4a9424`.
  - D2(b): `met`, `order: none`, two `!!!` headings recorded from Asciidoctor 2.0.26 (`id=""`, `id="_2"`) in `pm-core/src/test/resources/asciidoc/asciidoctor-2.0.26-observations.txt`, referenced from ADR `006`.
  - D2(c): `met`, `order: none`, default table cell without/with blank line recorded from Asciidoctor 2.0.26 in `asciidoctor-2.0.26-observations.txt`, referenced from ADR `006`.
  - D2(d): `met`, `order: none`, `doc/specification/domain-extensions/01-four-axis-architecture.adoc` qualified ("for the recorded pure-title cases under Asciidoctor's default id settings").
  - D2(e): `met`, `order: test-first`, `AsciidocLinkCheckerTest$Hardening#pendingExplicitIdSurvivesAttributeEntry` + `#attributeEntryValueDoesNotCreatePendingExplicitId` (added in `9fbf34b2f` after CodeRabbit review); failing run at `7496b6590` (`maven-2026-12-21-102009.log`); passed at `68c26fac5`, `9fbf34b2f` (`maven-2026-12-21-122916.log`), and `7ec4a9424`.
  - D2(f): `met`, `order: none`, repository grep confirmed no `PathConfinement.Detailed` consumer outside `pm-core`; `doc/plans/owed-outside.adoc`, ADR `006`, and `core-domain.adoc` updated to record the 3→4 component source/binary break and mark the `plan-marshall-mcp` recompile owed (R24).
- **Deliverable 3 (D3(b) & D3(c) met; D3(a) `not met as written`, so `deliverables_done=2` of 3 — commits `59a40343a`, `b94d9fbba`, `9fbf34b2f`):**
  - D3(a): **`not met as written`**, `order: mutation-after`, `PathConfinementTest$DeniedProbes#longTargetClassificationUsesLogarithmicProbes` (uses EasyMock `ProbeAccess` mock after `9fbf34b2f`); failing run at `59a40343a` with linear walk injected in `PathConfinement.classify` (`maven-2026-12-21-102414.log`, `short 18, long 20002` probes); passed at `59a40343a` (`maven-2026-12-21-102321.log`), `b94d9fbba`, `9fbf34b2f`, and `7ec4a9424`. Could not run against PLAN-AR-20 (`5d640e97622dbe2a88a56289df80c9d4cb051ed2`) because `PathConfinement.Detailed` had only three components and no `classification()`/`classify()` there (the ancestor walk lived in `AsciidocLinkChecker.canonicalAncestor`).
  - D3(b): `met`, `order: mutation-after`, `AsciidocLinkCheckerTest$Conformance#internalRecordsCarryNullableMembers` (exact 6-component `@Nullable` set + restored `Path.class`/`String.class` type pins); failing run at `59a40343a` with `@Nullable` removed from `Resolution.failure` (`maven-2026-12-21-102414.log`); passed at `59a40343a`, `b94d9fbba`, `9fbf34b2f`, and `7ec4a9424`.
  - D3(c): `met`, `order: mutation-after`, `AsciidocFormatterTest$Rules#kmpTableSeparatorBackoffMatchesAccurately` (parameterized in `9fbf34b2f`; `single-backoff` uses `[cols="a,d"]` so it fails on missed backoff alone); failing run at `59a40343a` with `matched = 0;` replacing `matched = failure[matched - 1];` (`maven-2026-12-21-102414.log`, 2 failures); passed at `59a40343a`, `b94d9fbba`, `9fbf34b2f`, and `7ec4a9424`.

Per-head build verification:
- `b94d9fbba`: `verify -Pcoverage -pl pm-core -am` (9,912 tests, `.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-21-104117.log`), `verify -Pintegration-tests -pl pm-core -am` (21 ITs, `.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-21-104603.log`), CI 20/20 green.
- `1ca30d1d6`: targeted `AsciidocFormatterTest,PathConfinementTest` (210 tests, `.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-21-110340.log`), CI 20/20 green, SonarCloud `0` open (`confirmed`, gate `OK`, 94.9% coverage).
- `9fbf34b2f`: targeted `AsciidocFormatterTest,AsciidocLinkCheckerTest,PathConfinementTest` (318 tests, `.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-21-122916.log`).
- `7ec4a9424` (merged `origin/main` `407e64e83`): `verify -Ppre-commit -pl pm-core -am` (9,942 tests, zero rewrites, `.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-21-123126.log`), CI 20/20 green, SonarCloud `0` open (`confirmed`, gate `OK`, 94.7% coverage).

## 2. Personas and skills

- Persona: `persona-implementer` for all three deliverables; `persona-code-reviewer` for Self-Review Rounds 1–2 and PR comment triage.
- Declared skills loaded: `pm-dev-java:java-core`, `pm-dev-java:java-null-safety`, `pm-dev-java:javadoc`, `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`, `pm-documents:ref-asciidoc`.
- Skills added for surface drift: none (`PathConfinementTest.java` is in the same `pm-core` Java module and uses the already-loaded Java/JUnit/CUI skills).
- Surface drift: `pm-core/src/test/java/de/planmarshall/core/store/PathConfinementTest.java` (not in Expected Surface; required because `PathConfinement.ProbeAccess` is package-private in `de.planmarshall.core.store`).

## 3. Hypotheses

- 49,900 tiny tables (`|===/1000000*|x/|===`, 1,047,900 bytes) spend ~100,001 units/table — **confirmed** (`BlockTracker.java:76,104-110,602`; timed out >2000 ms vs 383 ms control in `maven-2026-12-21-101713.log`).
- Backslash separator on 1 MiB backslash line hangs `isEscaped` (~5.5e11 steps) — **confirmed** (`BlockTracker.java:669-675`; timed out >2000 ms in `maven-2026-12-21-101713.log`).
- Asciidoctor 2.0.26 entity rule, `!!!` repeated heading (`_2`), default table cell blank-line split, and `[[id]]` surviving `:foo: bar` (while `:foo: [[custom]]` and `:foo: [#custom]` yield `_heading`) — **confirmed** by standalone Asciidoctor 2.0.26 runs (`section-ids.tsv`, `asciidoctor-2.0.26-observations.txt`).
- `PathConfinement.Detailed` consumers outside `pm-core` — **refuted** (none in this repository; grep matched only `PathConfinement`, `PathConfinementTest`, `AsciidocLinkChecker`, `AsciidocLinkCheckerTest`).

## 4. Findings

- Self-Review Round 1: 0 blockers, 0 majors, 7 minors — all 7 fixed in `b94d9fbba` (`spend()` exact cap, byte-size `singleTable` control, `singleBackoff` `[cols="a,d"]`, `\x\y` reset test, restored `Path.class`/`String.class` pins, shortened timeout message, full relative log paths).
- Self-Review Round 2: clear (0 blockers, 0 majors, 0 minors).
- SonarCloud at `b94d9fbba`: 3 open (`java:S6126` x2, `java:S1130` x1) — all fixed in `1ca30d1d6`; re-reads at `1ca30d1d6` and `7ec4a9424` confirmed `0` open, gate `OK`.
- CodeRabbit review at `1ca30d1d6`:
  - `PRRT_kwDOVBd2NM7G-dY3` (inline, tracker-pass limit wording in `core-domain.adoc:573`) — fixed in `9fbf34b2f`, replied and resolved.
  - `PRRT_kwDOVBd2NM7G-dZC` (inline, attribute entry values in `AsciidocLinkChecker.java:711`) — fixed in `9fbf34b2f`, replied and resolved.
  - Additional comment (parameterize KMP cases in `AsciidocFormatterTest`) — fixed in `9fbf34b2f`.
  - Additional comment (EasyMock `ProbeAccess` in `PathConfinementTest`) — fixed in `9fbf34b2f`.
  - Architecture note (trivial, `budget-exhausted` outcome) — deferred outside PLAN-AR-24 (`DocumentVerbOutcome` is a closed 3-member sealed interface per ADR `006`).
- Mailbox reads (setup, pre-self-review, pre-enqueue): `mailbox_state: no_mailbox` (`never_delivered`, 0 messages).

## 5. Reviewers

- `coderabbit` (required, `quota_limited: true`, `review_complete_after_handling: true`):
  - Initial trigger at `2026-12-21T10:48:46Z` on `b94d9fbba` (`issuecomment-7909586033`) — refused (rate limit reached at `10:48:56Z`; notice said 52 min; waited 90 min per policy until `12:18:56Z`).
  - Re-triggered at `2026-12-21T12:19:40Z` on `1ca30d1d6` (`issuecomment-7911780100`) — **reviewed** (`COMMENTED` at `2026-12-21T12:27:24Z`, `final_review_risk_coverage` `kind=reviewed` covering `1ca30d1d6`). All findings handled in `9fbf34b2f`; `review-gate` returned `merge_allowed: true`, `reason: all_handled`. Under `review_complete_after_handling: true`, no further trigger was posted for `9fbf34b2f` or `7ec4a9424` (0 included reviews remained in that hour).
- `sourcery` (optional, `quota_limited: true`, `review_complete_after_handling: false`):
  - Triggered at `2026-12-21T10:48:56Z` on `b94d9fbba` (`issuecomment-7909589804`) — refused (monthly 10,000-line OSS allowance exhausted until 2027-01-01).

## 6. Operator questions

None asked.

## 7. Rule check

- `guard: none on this harness (unenforced)`.
- `spec_source: ledger_worktree` (no `spec_differ` reported).
- `executor-skew: match` (`executor_version: 0.1.2304`, `lane_version: 0.1.2304`).
- Deviations / notes:
  - D3(a) could not be run on a detached base tree of `5d640e97622dbe2a88a56289df80c9d4cb051ed2` because `PathConfinement.Detailed` lacked `classification()`/`classify()` there; verified via `mutation-after` and reported honestly as `not met as written` (`deliverables_done=2`).
  - One initial `verify -Ppre-commit` run (`maven-2026-12-21-102603.log`) rewrote 3 unrelated `pm-workflow` files (`MachineQualification.java`, `MachineQualificationTest.java`, `ModelCallerTest.java`) and hit 3 unrelated `UnitPlacementTest` failures; the 3 import-order rewrites were reverted via file edits so the diff stayed strictly on plan files, and the final `verify -Ppre-commit -pl pm-core -am` run at `7ec4a9424` was green with zero rewrites.
  - One initial `task-137` Maven call was cancelled immediately due to unescaped `$Rules` in zsh and re-run cleanly as `task-141`.

## 8. Build server

- Setup preflight: `disabled` (`project not registered — build server disabled (no daemon probe)`).
- Mechanism counts (from `[BUILD-SERVER] resolved build` lines): `in_process_fallback: 14` (completed), `daemon_longpoll: 0`. Fallbacks: none (`disabled` project).
- Runtime stamp reasons: none (`model` and `effort` returned `unknown` by `resolve`).

## 9. Residue

- `plan-marshall/plan-marshall-mcp`: recompile owed (R24) for `PathConfinement.Detailed` widening (3→4 components) alongside `ConfinementOutcome.Reason.PROBE_DENIED`.
- Trivial architecture observation from CodeRabbit: distinguishing budget exhaustion from a clean result in `AsciidocFormatter.check` (`DocumentVerbOutcome`) is deferred outside PLAN-AR-24.
- Pre-existing unrelated `pm-workflow` `UnitPlacementTest` failures (3 failures observed in local `verify -Ppre-commit` at `59a40343a`; CI passed on Linux).
