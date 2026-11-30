# Landing Analysis: PLAN-V2-218 — every awaiting primitive has a listed bound

epic: pm-mcp-core-m2-m4-v2
workstream: WS-10
pr: #675 (merge `e58c761a4432fe91da335950539e202a367922ea`), merged through the merge queue; 17 files, +969 -48; runbook lane (opencode, deepseek-v4.1-flash/high); it supersedes #669, closed unmerged under the reviewer quota policy

> Landing record of the fifty-third run (2026-11-30), from the inbox message `rb-v2-218-awaiting-bounds-table-001`. The three layers were read by one read-only level-3 leaf from git at `e58c761a` (no build, no test run); the orchestrator re-read the load-bearing points (findings 1, 5, 6, the `package-info` and the stale text of ADR `runtime-start/018`) at the head.

## Deliverable fidelity vs the spec

| Deliverable / Done-when | Verdict | Evidence at e58c761a |
|---|---|---|
| D1 failing tests first | met | `SpiVocabularyTest.boundSources` (list equality on the names: order and count), `AwaitingBoundsCheckTest` (12 cases: the registry of `StartJob` clean, `NONE` control, primitive without group, group without row, row without source, `operator`/`resident` accepted, blank hold and blank name as absent, two rows for one group refused), `AwaitingBoundsBuilderContractTest` (2 cases; see finding 5). Each reason has a producing test and a matched clean-table control (`boundedRegistryHasNoViolation`, `nonePrimitivesNeedNoRow`). |
| D1 "fails at 0a47c6ca with the types stubbed" | met as the Done-when words it | the red run is at `c99c4817` over the six stub types (9 files, +555); `git diff --stat 0a47c6ca 11b54ad2 -- core/spi main and test` is empty, `e3a62554` (the parent of `c99c4817`) lies inside that range: the clause is plausible from git alone. The red job itself is not in git. |
| D2 the closed list | met | `BoundSource.java`: `JOB_BUDGET, COUNTER, DEADLINE, HOLDER_LEASE, OPERATOR, RESIDENT, STALL_WATCHED`, the order of `doc/specification/timeouts/01-job-budgets-and-waits.adoc:304-310`; `requiresName()` true for `COUNTER` and `DEADLINE` only (the two `<name>/<key>` bullets). |
| D2 row, table, check | partly | `AwaitingBounds.java:25` (5 components, `@Builder`, `@Nullable hold`), `AwaitingBoundsTable.java:34-43` (a second row for a group refused), `AwaitingBoundsCheck.java:50-86` (violations as values, `BoundViolation.java:25-39` the closed reasons). The sentence "no row is unbounded" holds only for rows an awaiting primitive uses (finding 1). `package-info.java` names five of the six types, not `AwaitingBound`. |
| D2 `Primitive`, `PrimitiveRegistry` untouched | met | the check reads only `ids()`, `find()` and `awaitedEvent()`; `MISSING_AWAITED_EVENT` intact; PLAN-V2-161 not overlapped. |
| D3 ADR, guide, watch item | met, watch item incomplete | ADR `core-spi/019` (its fourteen-row table agrees row by row with the specification `:314-390`), the guide section `core-spi.adoc:203-269`, PM-WATCH-DSL-49 rewritten to the assembly's obligation but incomplete (finding 6). The work package `doc/plans/awaiting-bounds.adoc` and its index row are deleted; `git grep awaiting-bounds` finds no dead link (the remaining hits are the spec anchor and a pinned URL). |
| operator question 1 (type and check only) | honoured | consistent with the spec's recommendation, ADR 019 and the watch item; `pm-core` holds no rows class, resource or parity test. |
| build, coverage, Sonar | not readable from git | the lane's log ids; Sonar `0` open, gate OK; two flakes in `pm-runtime` (`LspClientTest`, `DiagnosticCollectorRedactionTest`) retried green. |

## Findings (ranked)

1. **A spare row is never checked (should-fix, re-read):** `AwaitingBoundsCheck.java:75-76`: `addRowViolations` runs only after a primitive resolved to the row. A row no registered awaiting primitive uses, with no bound source, a `stall-watched` source without its hold or a named source without a name, passes. ADR 019 Consequences says "a spare row is a declaration ahead of its primitive, not an unbounded wait"; the specification sentence at `01-job-budgets-and-waits.adoc:312` and the watch item (`workflow-dsl.adoc:440-441`) say "no row is unbounded". No test covers a spare defective row.
2. **The once-per-group guard is untested (should-fix):** deleting `inspectedGroups` keeps every test green; no test shares one row across two primitives, although the Javadoc and the guide say "checked once per group however many primitives share it".
3. **Surviving mutants (info):** `anyMatch` to `allMatch` (`:94-99`: every test row has one bound reference); `HOLDER_LEASE.requiresName()` (the source appears only in a table test that never runs the check).
4. **Untested guards (info):** `AwaitingBounds.java:34-38` (`awaitedEvents`, `bounds`, `atBound` `requireNonNull`) and the null arguments of `check` (`:51-53`); a blank `atBound` or `group` is accepted and unreported.
5. **The builder contract test cannot fail on `hold` (should-fix, re-read):** `AwaitingBoundsBuilderContractTest.java:46-55` builds the canonical row and the builder row with `hold = null`: a builder that drops `hold` passes. The four other components are populated.
6. **PM-WATCH-DSL-49 owes less than the other texts (should-fix, re-read):** `workflow-dsl.adoc:440-444` says "run `AwaitingBoundsCheck` over the registry" without saying where; the specification says "a registry test", ADR 019 "in its tests", the guide example (`core-spi.adoc:~262-268`) throws at startup. It does not say that the `stall-watched` row names its hold, and it repeats the spare-row wording.
7. **`package-info.java` omits `AwaitingBound` (info, re-read).**
8. **Text of another plan made stale (should-fix, re-read):** `pm-runtime/doc/adr/runtime-start/018-...adoc:55-59` (PLAN-V2-219) says the bound or expected duration of an `Awaited` comes from "the awaiting primitives' bound table (L1, the work package `awaiting-bounds`)" and Alternative 4 says the table is another plan's. The package is deleted and the table exists, but it holds sources, names and an `atBound` text, no duration, and the lookup needs the assembly's group map.
9. **Wording (info):** `AwaitingBound.name` is free text ("the key or the anchor"); ADR 019 chose "anchor" for rows 7, 8, 10, 11 where the specification says `deadline <key>` is named by its key; a typo'd name passes. `BoundViolation.subject` carries an id or a group in one string (documented).
10. **CLAUDE.md compliance (info):** clean (`@UtilityClass`, `@Builder` on five components, `Optional` return, `@Nullable` components, no generic catch, assertion messages of 27 to 49 characters, EasyMock for the fixture, no new hand-written double). The ADR, the `BoundViolation.Reason` enum and the guide table agree on all six reasons.

## Scope

Of the 17 files two are outside both the Expected Surface and the spec's "Not surface (R19)" line: `AwaitingBoundsTable.java` (the lane reported it; D2(c) implies it) and `doc/plans/stall-clocks-and-overdue-waits.adoc` (the repointed inbound link, which the spec did not name). The lane's spec defects: (a) refuted (the spec names EasyMock for the fixture); (b) the base tree has no stubs, so the "fails at ... with the types stubbed" clause reads as self-contradictory, but is executable; (c) the spec names no remedy for a pre-commit run that exceeds the daemon bound; (d) confirmed (deleting the package obliges an inbound-link sweep the spec does not name); (e) confirmed. Beyond the spec: `AwaitingBoundsTable.groups()`, the convenience constructor `AwaitingBound(BoundSource)`, `requiresName()`, the blank-as-absent rule (CodeRabbit). Nothing silently dropped.

## Other plans

PLAN-V2-221 (parked): `:117` names the deleted package `awaiting-bounds` as adjacent; the source of an `Awaited` duration is not the table. PLAN-V2-224 (running): its cites of `stall-clocks-and-overdue-waits.adoc` (`:20` is now `:23` for the "Open" sentence) moved. PLAN-V2-222: `:33` is now about `:36`. `doc/Traceability.adoc` cites after about line 460 moved by +13 (PLAN-V2-225, 192, 208, 214, 52, 227, 150): each lane reads at the head. PLAN-V2-161, 220, 78: unaffected.

## Unverified leads

The red and green job ids, the build, coverage and Sonar reads (CI facts); the coverage of the unreachable `IllegalStateException` branch (`AwaitingBoundsCheck.java:66`); PM-WATCH-GEN-63 of the documentation repository (`cross-cutting.adoc:441-453`) against the new check; whether `package-info.java` still carries `@NullMarked` (re-read: it does, line 61).

## Reconciliation Actions

Row PLAN-V2-218 shipped, pr #675, landing `landings/PLAN-V2-218.md`. Findings 1 to 9 are carried by the staged plan PLAN-V2-230 (WS-10, the closeout of 218 and 219); finding 10 is no work. The stale text of finding 8 is carried by 230 D2 and by the carried items of PLAN-V2-221. Message `rb-v2-218-awaiting-bounds-table-001` consumed and archived.
