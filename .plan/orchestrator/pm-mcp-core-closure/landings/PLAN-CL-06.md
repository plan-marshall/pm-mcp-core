# Landing Analysis: PLAN-CL-06 — The epic inbox, the plan mailbox and the findings and watches registers

epic: pm-mcp-core-closure
workstream: WS-02
pr: #870 (merge commit `eaee6d5d9`)

> Landing record, written by `analyze` on 2026-12-13 from the inbox message `rb-cl-06-epic-inbox-and-registers-001.md`
> (revision 0) after the claims were checked against git, the CI abstraction and the merged files. `landing-check`:
> `complete: false` — `total_tokens` and `plugin_version` are `unknown` in the lane's facts, so those two figures are not
> measured here.

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| Re-read at the head of `main` | shipped-as-specified | the lane re-read at `ccff09554` and names the two landed plans since `d9f4aa11` |
| D1 — the message record, its codec, parity, guide | shipped-as-specified | `MessageEvent`, `MessageEventCodec`, the two generators, `MessageEventSchemaParityTest` (members, required, enumerations, patterns, bounds, negative controls), builder-contract test; the schema file is untouched (15 kinds, 5 events) |
| D2 — the inbox, the mailbox, the fold, the identities, Wa26 | shipped-modified | `MessageLog`, `EpicInbox`, `PlanMailbox`, `EpicLedgerIds`; the four empty and unreadable states are distinct, unknown and terminal transitions write nothing, a torn tail is repaired. The Done-when clause on the lock held on the mailbox sidecar is met by a proxy (L2-1); the "an event for a terminal message is refused" clause contradicts the annotation carve-out the deliverable and ADR keep (L1-1) |
| D3 — the register item, its codec, the three schema gaps | shipped-as-specified | `EpicRegisterItem` and codec; the `rules` bound 400 → 512 in the schema, `drop_reason`, and the task-sentence correction at `08-epic-coordination.adoc:248` are in the diff |
| D4 — the register store and the closing statements | shipped-modified | `EpicRegisterStore`: last readable line is the record, `openFindings()`, a moved item reads as a watch, the identity change is refused. "A record with a state the register's rules forbid" names rules the specification never states (L1-2) |
| Build, Sonar | not shown by reading | lane figures: 7,331 tests at the final head, coverage and integration green, 0 open Sonar issues |

Surface delta (`landing-check`, declared 30 / realized 35, `expansion_detected`): four test classes were added —
`MessageEventTest`, `EpicLedgerIdsTest` and two builder-contract tests, all explained by D1 to D3 — and one declared path,
`message-event.schema.json`, was left untouched as the spec requires (the schema stays byte-stable). All 35 changed files
trace to a deliverable; three ADRs (101 to 103) sit inside the three-ADR cap.

## Three-Layer Analysis

Read by one read-only leaf (`execution-context-level-3`, target resolved from `orchestrator.analyze`), by reading only:
no build, no test run, no write. The orchestrator re-read at `eaee6d5d9`: `EpicLedgerIds.java:18-28`, `:76-123`,
`MessageLog.java:199-218` and `:268-282`, `EpicLedgerIdsTest.java:125-140`. Points not re-read are unverified leads. The
test counts, run ids, CI per head and the Sonar figure are the lane's, `not_shown_by_reading`.

- **Verdict:** layer 1 — 2 minor; layer 2 — 3 minor; layer 3 — **1 major** (graded by the orchestrator, the leaf said
  minor), 1 minor, 2 info. No blocker.

### Layer 1 — Specified

- **L1-1 (minor, checked):** D2's Done-when says an event for a terminal message is refused; the deliverable text and the
  ADR carve out an annotation on a processed message, and `processed` is terminal. The spec resolves it only in prose
  ("narrowest reading, tension recorded in the ADR").
- **L1-2 (minor, checked):** D4 requires the writer to refuse "a record with a state the register's rules forbid", but
  neither `store-schemas/04` nor `model-work/08` states a state or transition rule. The lane read it as the record's
  cross-member rules (trigger and finding, `promoted_to`, `drop_reason`).
- Premises held against `main`: the schema counts, the 400 → 512 bound, the task sentence, the 15-versus-16 kinds
  hypothesis (settled by the existing `RemovedSchemaMembersTest`).

### Layer 2 — Implemented

- **L2-1 (minor, checked by the leaf):** the Wa26 clause "an append and a repair on the mailbox do not release the lock
  held on its sidecar" is met by a proxy: under `RecordingLockManager` no OS lock is held, so
  `Files.notExists(sidecar)` shows only that the store did not create a `.lock` sibling; the "locks are distinct files"
  test is a static key comparison. The OS-lock survival rests on pm-runtime's `FileLockManagerTwoProcessIT`, outside this
  diff. The lane discloses it.
- **L2-2 (minor, checked):** `EpicLedgerIdsTest.nestedIdentityIsIgnored` gives the line a valid top-level `message_id`, so
  the codec decodes it and the nested id is never reached (`test:129-138`); it would pass even if the fallback took nested
  ids, and L3-1 shows it does.
- **L2-3 (minor, checked by the leaf):** `PM-WATCH-STORE-32` is narrowed on the claim that the new tests guard allocation;
  they cover a restart and the lock order, but none appends concurrently or merges two ledgers that allocated the same id,
  and the old guard sentence "a message event with an existing id is refused" was dropped with no read-side replacement
  (L3-2).
- **L2-4 (info):** the lane reports `none` as the test order for D2, D4 and most of D3 under "tests first, R10"; it says
  so itself, and the spec demands a failing-at-base run only for D1 and the mutation runs.
- **L2-5 (info):** all 35 files trace; counts in the narrative match the diff.

### Layer 3 — Correct

- **L3-1 (minor, checked):** `EpicLedgerIds` falls back to a raw-text scan whenever `topLevelId` is empty (`:78-80`), and
  `topLevelId` is empty for an unparseable line **and** for a parseable line without a top-level string id (`:106-123`).
  Input: a complete line that parses, has no top-level `message_id` (hand edit, merge damage) and holds a nested payload
  `{"message_id":"msg-99999999999999999999"}`. Effect: `number()` throws `IllegalStateException` on every later append, so
  the log can allocate no more; a smaller nested id merely inflates the highest. This contradicts the Javadoc at `:20-27`,
  ADR 101 and the guide ("never from a value nested in another member"). `MessageLog.messageIdOf` (`:274-279`) shares it:
  a refused line with no top-level id and a nested id of an existing message adds that id to `refusedIds`, so the
  unrelated message folds to `UNKNOWN` and `appendTransition` refuses it.
- **L3-2 (major — the orchestrator's grade; the leaf said minor):** a second readable `message` event with an id already
  in `known` is not detected. `known` is a `HashSet` and `known.add` discards the duplicate (`MessageLog.java:199`,
  `:212`), so the fold merges both into one message with two `MESSAGE` events. Input: two ledger branches that each
  allocated `msg-0005` and were merged — the case the ADRs and the old `PM-WATCH-STORE-32` guard name. Effect: no
  `UNREADABLE` state, the second message's content is invisible to the state and one `processed` event closes both, so a
  message is lost silently. The grade rests on the effect (silent loss) and on the removed guard; it is a design gap the
  spec did not ask to close, not a deviation from written text.
- **L3-3 (info, checked by the leaf):** `appendMessage` checks neither the kind against the direction nor the sender
  against the caller (the inbox accepts the mailbox-only `ADVISORY`); the spec asks for neither — a gap for the consumer
  plans.
- **L3-4 (info, checked by the leaf):** `EpicRegisterStore.change()` holds only `item_id` and `opened_at`; a dropped or
  promoted item can be re-opened and `updated_at` can go backwards. The spec states no transition rule (L1-2).

### Conformance to the Project's Own Rules

The leaf reports 12 of 14 rules conforming and two deviations: `MessageLog.java:290` has a private `@Nullable String`
return where the rule says absence is `Optional` (the rule has no private exception), and test data uses fixed literals
(`plan-one`, `epic-one`, a fixed `Instant`) that are not wire contracts and are not marked. The assertion-message scan
(ADR 012) and the `rootLocaleFormatting` test, which sets the JVM default `Locale` and restores it, are
`not_shown_by_reading` (safe only if tests do not run in parallel).

## Minors kept here (no deliverable)

L1-1, L1-2, L2-1 to L2-5, L3-1, L3-3, L3-4 and the two rule deviations stay in this record under the default plan
profile. **L3-2 and L3-1 are layer-3 defects in merged code and are reported to the operator** (`epic.md` Open Defects);
no fix plan is staged without the operator's word. Consumers that build on this code: `PLAN-CL-11` (the review reads the
registers), and every plan that appends to the epic inbox or a mailbox.

## Metrics and Anomalies

- Lane harness `opencode`, model `deepseek-v4.1-flash/high`, effort `high`, executor `0.1.2268`; `total_tokens` and
  `plugin_version` `unknown`.
- Review gate (`runbook_lane review-gate --pr-number 870`): 0 unresolved threads, 0 body findings, `merge_allowed: true`.
  Sonar: 0 open new-code issues and quality gate `ok` per the lane (not re-read).
- The lane records one rule break of its own (an early `python3` heredoc edit, in commit `c42266d9f`) and says every later
  edit used the file tools.
- Build daemon unreachable: every build was `in_process_fallback`.

## Routing and Merge Behavior

PR #870 merged as `eaee6d5d9` through the merge queue. `coderabbit` refused four triggers on quota, then reviewed
`918f85038` and `7c268f5c8`; all 13 findings were handled, one declined with a stated reason on the PR. `sourcery` refused
(over its 150,000-character limit) and is optional. No operator question was asked.

## Reconciliation Actions

- [x] queue row `PLAN-CL-06` → `shipped`; `pr` 870; `landing` `landings/PLAN-CL-06.md`;
  `plan_marshall_plan_id` `cl-06-epic-inbox-and-registers`.
- [x] inbox message archived; row and spec archived with `archive-plan`.
- [x] `epic.md`: Open Defects entry for L3-1 and L3-2; `PM-WATCH-STORE-32` narrowing noted (its deletion is `PLAN-CL-81`'s).

## Follow-Ups

None staged. Open for the operator's word: a fix plan for L3-2 (a read-side refusal of a duplicate message id, with the
guard sentence restored) and L3-1 (a top-level-only fallback), or a deliverable in an existing staged plan.
