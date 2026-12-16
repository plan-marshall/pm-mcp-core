# PLAN-CL-51 landing — findings seam and security members

PR #981, merge commit `fea164a12` (2026-12-16). Lane plan id: `rb-cl-51-findings-seam-and-security-members`. Harness `opencode`, model
`deepseek-v4.1-flash/high`. Five deliverables, all reported met; self-review reached the round limit once and went on to round 4 (clear) on the
operator's word; Sonar 0 open; no other operator question. The lane lists owed adapters (the job-record resolver and the wait-slice adapter, the
assembly's) in its §1.

Analysis: one read-only level-3 leaf over the merged code (no build run, so no failing-at-base run id or gate was re-checked); the orchestrator
re-read the majors' code at the merge commit (`DispositionSeam.java:55-65, :225-262, :288-316`, the `executedAt` uses, `ReviewBotWindowStore.java:132-143`,
the specification's "Re-Disposition of a Transmitted Finding" and "Closed Suppression Reason"). The floor rule was checked: `CompiledDefaults.REVIEW_RATE_WINDOW_FLOOR_SECONDS`
(`CompiledDefaults.java:49`) is the only declaration, `ReviewBotWindows.compiledFloorSeconds()` reads it, and the four statements that named this plan
as its declarer are corrected.

## Verdict

D1 (the finding record gains `submittedSeverity`, `security`, `reading`, `ruleId`, `domain`; the parity test is re-enabled; ADR `core-findings/003`
keeps `evidence.class` at `none`), D2 (the strict codec and versioned ledger, the schema pinned to the codec in test scope) and D5 (the window store,
pure decisions, the wait-row port, the floor read from `CompiledDefaults`) are met. D3 (located grounding over a port) is met at port level, the
working-tree-deleted control a mock by form, which the landing says. D4 (`DispositionSeam`) is partly met. 0 blockers, 3 majors (confirmed), 9 minors.

## Majors, placed in staged plans (PLAN-CL-58 D5, PLAN-CL-94 D7)

- M1 (D4, a stated rule not implemented): the seam refuses any submitted disposition or suppress reason that differs from the stored one
  (`DispositionSeam.java:238-245`, pinned by `DispositionSeamTest:105-110` as "contradicting"), whatever the transmit outcome, while the specification
  lets a `sent` finding be re-dispositioned together with a new `reply_text`; the seam handles no transmit outcome. The contradiction rules for a
  refuted claim and for a record resolved `rejected` (`:246-255`) have no test, and rule 3 is the PM-WATCH-PHASE-33 hazard whose item was deleted
  without replaying its fixture. Placed: **CL-58 D5** (CL-58 already adds a rule to `DispositionSeam`).
- M2 (D4, a Done-when part not checked and a test that cannot fail): `claim_refuted` must be a job of the plan executed at or after `raised_at_head`
  whose result the record cites. `JobExecution.executedAt` is declared (`:58`) and read nowhere in `pm-core/src`; the only result check is that the
  result is not blank (`:312`); the ordering is left wholly to the owed adapter, which the landing reports (N7), but that the record's citation is not
  checked is not reported; the mock returns a job 30 seconds after creation, so no test can fail on either. ADR `core-findings/004` states the rule as
  if the seam applied it. Placed: **CL-58 D5**.
- M3 (D5, a false statement and a test that cannot fail): the landing says the `eta_unparsed` marker is "returned by `recordRefusal` but not
  persisted"; the store puts the decision with its marker into `processed_refusals` (`ReviewBotWindowStore.java:139-141`) and the codec writes it,
  and `unparsedEtaIsRecorded` asserts only the returned marker, so a store writing `marker: null` passes. Placed: **CL-94 D7**.

## Minors (kept here, not deliverables)

1. `FindingGenerator` always yields a `security_audit` finding with every optional member set; no record with null optionals or `security: null` is
   round-tripped or validated against the schema's `else` branches.
2. `FindingGrounding.countLines` counts LF only (disclosed as the "LF-line check"); the specification says the count follows the line-ending rule the
   finding was cited under.
3. `CompiledDefaultsOwnerPinTest.reviewBotWindowsReadTheCompiledFloor` cannot fail (the method returns the constant); the real guard is the source scan in
   `ReviewBotWindowsTest:208-236`, which walks the repository with depth 12.
4. The `duplicate` same-`rule_id` branch and the refusals for `claim_refuted` without a reference or without `raised_at_head` are untested.
5. `Accepted` carries only `resolution` and `replyTransmittable`; the specification says the server writes `evidence.claim_refuted == true` for a
   `rejected` resolution, and the seam does not produce that.
6. The wait-start instant is the first refused `requestTrigger`; if the bot reaches `Unproven` or `NeverTriggered` while a wait is open, the persisted
   wait is never closed or handed.
7. `finding-record.schema.json` was tightened beyond "gains members" (an `allOf` block, date-time patterns, integer maxima, a changed
   `ConfigFileKindPinTest` digest); `claim_refuted` may now resolve `suppressed`, which changes `Finding.java:183-187`.
8. In `phase-workflows.adoc:838-839` a paragraph follows the `Anchor::` list without a blank line.
9. ADR `core-findings/003` and `004` carry the filler "Rationale not recorded beyond the specification statements above".

## Residue the lane reported

None owed (`cleanup_owed=false`). The "exactly one wait row" holds only if the owed adapter is idempotent per `handoverId`: the hand-over is at least once
and the throwing-port test expects two `hand` calls; the landing reports it.
