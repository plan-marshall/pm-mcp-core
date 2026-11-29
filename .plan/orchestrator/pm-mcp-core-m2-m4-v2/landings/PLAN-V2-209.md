# Landing Analysis: PLAN-V2-209 — the baseline-red cause, the pull-request causes and the server base writes in the schemas

epic: pm-mcp-core-m2-m4-v2
workstream: WS-12
pr: #664 (merge `fa361838ccbe6dc6e160630a8bffca3edfcf3267`), merged through the merge queue; 25 files, +348 -39, no new production class; runbook lane (opencode, deepseek-v4.1-flash/high), branch `feature/v2-209-baseline-red-cause-and-adopt-base-branch-in-the-schemas`; landing message revision 1

> Landing record of the fifty-second run (2026-11-29), from the inbox message `rb-v2-209-baseline-red-cause-and-adopt-base-branch-in-the-schemas-001`. The three layers were read by one read-only level-3 leaf from git at `fa361838` (no build, no test run); the orchestrator re-read the load-bearing points (findings 1 to 4 and the `PlanOverrides` and `store-schemas/14` texts of finding 5) at the head.

## Deliverable fidelity vs the spec

| Deliverable / Done-when | Verdict | Evidence at fa361838 |
|---|---|---|
| D1 failing tests first | partly | `GapRecordSchemaParityTest.java:50-90` (4 cases validating real gap documents through `SchemaValidation`) pin membership and prose only: no negative control, no whole-list equality, no order, cases 1 and 4 overlap; `PlanInstanceHeaderTest.java:751-769` `newMergePathFallbackCausesValidate` fails at the base (the wire name is refused) but validates no document. |
| D2 enumerations and descriptions | met, one outcome unpinned | gap `cause` (`gap-record.schema.json:9`: ... `deliverable_removed, baseline_red, pr_closed, pr_merged`), fallback cause (`composition-record.schema.json:19`, `CompositionCause.java:104-292` `BASELINE_RED`, `PR_CLOSED`, `PR_MERGED`), `plan-overrides.schema.json:35`: same values, same relative order. `deliverable_removed` stays a gap cause and no fallback cause, but the test the landing cites for that outcome does not exist (finding 1). |
| D3 barrier outcome, documents | met | `InvariantFixtures.java:709-710` still holds `PASS` and `PASS_HAND_BACK`; no failing barrier outcome in `pm-workflow/src`: the hypothesis is confirmed, no edit; `core-store.adoc:84-89, 292-297`, `workflow-plan.adoc:46`, ADR `core-store/006` amended. |
| D4 `change_type`, `decision_point`, `required_check`, refusals, ADRs | met except D4(e) | `outline-record-v1.schema.json:76`, `RemovedSchemaMembersTest.java:400-413`; `decision-record.schema.json:53` (`outline.change-type`); `finding-record.schema.json:40` with `Finding.java:237-238`; ADR `core-spi/002:33`, `core-store/049:55-60`. D4(e) not met as written (finding 2). `OutlineSchemaParityTest.java:86-110` pins the top-level required members in both directions. |
| D5 `pr_closed`/`pr_merged`, `merge_head_moved`, `base_branch`/`main_sha`, channel `server` | met, descriptions unpinned | `RetryCounters.java:55-57`, `status.schema.json:241`, `RetryCountersTest.java:45-48`; `status.schema.json:47`, `queue-row.schema.json:16`; the channel enum has `server` third (`plan-overrides.schema.json:52`, `PlanOverrides.java:259`), `PlanOverridesSchemaParityTest.serverChannelIsDeclared` (`:90-104`) written first: the operator's decision of 2026-11-28 is honoured. The description clauses have no pin (finding 3). |
| "fails at 939578b6 / 88680dd7" | plausible from git, never run | the lane's test-first run is at `2e0677b(d)`; `git diff --stat 939578b6 2e0677bd` is empty over the gap, composition and plan-overrides schemas, `CompositionCause`, `RetryCounters`, `PlanOverrides`, `RetryCountersTest` and the `retry_counters`/`main_sha` lines of `status.schema.json`; the `change_type` description string is identical between `88680dd7` and `2e0677bd`. The detached base tree had no executor (`executor_in_worktree: absent`), so the strong proof is owed, as the landing says. The counts (pm-core 9 failed of 24, pm-workflow 1 of 69) fit the diff. |
| build, Sonar | not readable from git | the lane's log ids; Sonar `0` open from `0cef3792` on. |

## Findings (ranked)

1. **A cited test does not exist (should-fix, re-read):** the landing's table names `PlanInstanceHeaderTest.deliverableRemovedIsNoFallbackCause` as the recorded outcome of `deliverable_removed`; `git grep` finds the name only in the comment at `GapRecordSchemaParityTest.java:85`. Nothing pins that `fallback_cause` and `FallbackCause` exclude `deliverable_removed`.
2. **A refusal test cannot fail for what it names (should-fix, re-read):** `OutlineRecordTest.java:279-292` `refusesNullMembers`: with the `requireNonNull` guards removed, `summary.length()` (`OutlineRecord.java:54`) and `deliverables.isEmpty()` (`:61`) throw a `NullPointerException` anyway, and the assertion checks no message. The landing's mutation replaced the guards by coercions, a different mutation. D4(e) asked for the removal to fail the test.
3. **The description pins the landing claims do not exist (should-fix):** the row for `base_branch` and `main_sha` cites "the description pins of D1"; no test reads `plan-overrides.schema.json:35`, `status.schema.json:47` or `queue-row.schema.json:16`.
4. **The four enumerations are never compared with each other (should-fix, re-read):** `GapRecordSchemaParityTest` uses `causes().contains(...)` only; no list equality against `composition-record.schema.json:19`, no order, no negative control (a schema with the `enum` dropped passes every case); the fallback side is pinned only against its own file (`fallbackCausesClosed`, `:724`).
5. **Texts cite a specification sentence that is not there (should-fix):** the value `server` of the channel is attributed to "the specification" in `PlanOverrides.java:28-30, :255`, `core-store.adoc:2889-2893` and ADR `core-store/069:59-62`; `store-schemas/14-plan-instance-waivers-questions.adoc:57` names the two exceptions and gives no channel value (re-read). The sentence is PLAN-V2-224's deliverable 5(a) (running); the three texts are true when it lands.
6. **Nested required lists unpinned (info):** `outline.schema.json` `$defs/revision`, `deliverables[].affected_files[]` and `deliverables[].verification[]` (the codec enforces them through `requireFields`); `OutlineSchemaParityTest` pins the top-level members only.
7. **Plan reference and counts in standing text (info):** `core-store.adoc:84-89` "this plan's three values of it" and the paragraph lists only the three new causes; ADR `core-store/006` "the same nine keys", `RemovedSchemaMembersTest.java:39` "Eight cases" break the count-free rule.
8. **Javadoc and description drift (info):** `OutlineSchemaParityTest.java:34-38` class Javadoc, `PlanOverrides.UpdatedBy` Javadoc (`:340-342`) incomplete for the server channel, ragged wraps at `PlanOverrides.java:30-31`; `queue-row.schema.json:16`: the `abandoned` clause does not name the merged-with-another-head case the `handed_back` clause now gives it.
9. **LEAD:** the `baseline_red` description's "the provider does not merge over" is not in the specification text the leaf read, and its "the gap lists the checks and the base commit" has no record member (`gate`, `evidence_uri` only).
10. **Lane-reported flake (info):** `CoverageParseResultTest.java:63-64` `namesTheFormatAndReason` draws `Generators.nonEmptyStrings().next()`, which may be whitespace-only and refused by the record; the lane's module-tests run failed once on it at the merge head and passed on re-run (not 209's file; the leaf did not verify the blank draw).

## Scope

Of the squash's files, two are outside the Expected Surface: `PlanOverridesSchemaParityTest.java` (the lane reported it, R19) and `pm-workflow/doc/developer/workflow-plan.adoc` (authorised by D3(b) prose, not reported). The two gate rewrites of `059760ba` (`GapRecordSchemaParityTest` imports, one line of `OutlineSchemaParityTest`) are inside the surface. Silently dropped: the `deliverable_removed` outcome (finding 1) and the standing constraint's check of the assembly for consumers of `FallbackCause` and the channel enum (owed outside). Beyond the spec: `main_sha` names the four rebases the specification lists, the `queue-row` description is rewritten, a 77-line removal helper in `OutlineSchemaParityTest`.

## Other plans

PLAN-V2-224 (running): files disjoint; three of its claim labels are stale (the schema "lists `cli` and `web`", `PlanOverrides.Channel` "has CLI and WEB at :243-249", 209 D5(e) "still calls the value open"): its lane re-reads at its outline. PLAN-V2-225 (staged): `RemovedSchemaMembersTest.triggerKindsAreGone` moved from `:433-447` to `:456`, content unchanged. PLAN-V2-216 (staged): its `core-store.adoc` edits are in sections 209 did not touch; no claim stale.

## Unverified leads

Whether any new test fails at any sha and the lane's run ids, builds and Sonar claims; any consumer of `FallbackCause` or the channel enum in the assembly; whether the "same order" claim includes the specification-text list `doc/implementation-watch/phase-workflows.adoc:1473` (it does match the gap enum order); the semantics of the `head_moved` outcome name beyond `phase-workflows/06` item 5; whether the unnamed variable `_` in `OutlineSchemaParityTest` compiles under `failOnWarning` (the landing reports green).

## Reconciliation Actions

Row PLAN-V2-209 shipped, pr #664, landing `landings/PLAN-V2-209.md`. Findings 1 to 4 and 6 to 10 are carried by the staged plan PLAN-V2-229 (WS-12); finding 5 is carried by 229 as a conditional soften after 224 lands. Message `rb-v2-209-baseline-red-cause-and-adopt-base-branch-in-the-schemas-001` consumed and archived.
