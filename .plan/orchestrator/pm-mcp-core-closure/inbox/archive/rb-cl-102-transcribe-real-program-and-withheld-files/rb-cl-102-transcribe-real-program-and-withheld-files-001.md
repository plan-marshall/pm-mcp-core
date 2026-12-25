envelope_version=1
sender_type=plan
sender_id=rb-cl-102-transcribe-real-program-and-withheld-files
epic=pm-mcp-core-closure
kind=landing
created=2026-12-25T03:48:32Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-102-transcribe-real-program-and-withheld-files
epic=pm-mcp-core-closure
pr=#1231
merge_state=merged
cleanup_owed=false
deliverables_total=8
deliverables_done=8
total_tokens=unknown
harness=claude
model=claude-opus-5-6
effort=not-named
plugin_version=0.1.2311
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=10
review_body_findings_handled=10
sonar_open_new_issues=0
```

# PLAN-CL-102 — merged in two pull requests

- #1229 (deliverables 1 to 7), merge commit `2459646ab`, 89 files.
- #1231 (deliverable 8), merge commit `37d5984cb`, 26 files.

The split has one reason: the whole change is above the 100 files the required reviewer accepts. Worktree and both
branches are removed. Executor 0.1.2311, lane 0.1.2316 (last number only, distance 5). The spec names Fable; the run
was on claude-opus-5-6.

## Standing rules

Standing rules: s6, R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R18, R19, R20, R24.

## Deliverables

All eight "Done when" are met; the evidence per clause is in the bodies of #1229 (1 to 7) and #1231 (8).

- D1 to D4: program, model file, language, recorded sample, nothing heard. ADRs `runtime-job/038` and `039`.
- D5: ignored secret files are listed, composed and logged at every worker start, not yet withheld: the launcher does
  not parse the option (row in `owed-outside.adoc`). ADR `provider-git/025`.
- D6: rests built or registered. (f) was a defect in production, not a flaky test: an interrupt during file access
  made the transcription throw and left the transcript in the job log. Repaired.
- D7: the deadlock, with a second instance the review found (below). ADR `runtime-worker/042`.
- D8: `call_id`. ADR `core-queue/015`.

Owed outside, registered: the run on a real `whisper-cli` under the real launcher; the launcher's withhold option;
the wiring of the assembly; the pointer `call_id` in the shipped profiles.

## Hypotheses

- "A `core.spi` port of the worktree read can carry the ignored listing": not taken. `WorktreeGitRead` stays as it is;
  a port of its own, `WithheldFilesPort` (`core.spi`, line 27), is implemented by `GitWithheldFiles.java:45`, which walks
  names and computes no status. Measured on this repository with six checkouts: about 0.3 s, the first call 3.4 s.
- "The model file needs its own read grant in `forSpeech`": confirmed, `JobConfinementComposer.java:841-845`.
- False premise, D7(d): "never the other way". The job runner takes the queue lock (`JobRecordStore`) under the
  supervisor's monitor at every start. The order is therefore kept from the offer's side: an offer takes no monitor.
- False premise, D8(e): the shipped profiles are in `pm-mcp-clients` (`pm-api`, `src/main/resources/profiles`), not in
  `plan-marshall-mcp`. The row is addressed there.

## Findings

- R18: `sonar_open_issues` 0 on both final heads, quality gate OK, new coverage 92.7 % (#1229) and 100 % (#1231). The
  first reads had 7 and 1 code smells, all fixed, none dismissed.
- CodeRabbit, #1229: review 1 had 7 threads and 5 body findings, review 2 had 3 threads and 2 body findings. #1231: 2
  threads and 3 body findings. All fixed or answered. `review-gate` counts 0 body findings on both; the 10 are my count.
- The major one (review 1): the first form of D7 still deadlocked through the record write of a start, and ADR 042
  stated an order the code did not keep. Shown red by `ChatWorkerBindingTest.offerDuringTheRecordWriteOfAStart`, fixed.
- #1231: a masked `call_id` could make two calls look like one. An id that masking changes is now left out. This departs
  from the word "masked" in D8(b); the raw value never reaches the journal either way.
- Sourcery (optional) reviewed neither: #1229 by its size, #1231 by its monthly limit.

## Decisions taken without asking

- A changed model file has the reason `executable_digest_mismatch`. An unreadable stderr fails the check. A recording
  that cannot be measured is never treated as silent.
- `--withhold` is this repository's proposal of the option name.
- A runner without the listing port starts its workers and warns with `PM_RUNTIME-174`.
- Linked worktrees of a granted root are listed too. An unreadable directory, root or link target fails the listing.
- A `call_id` that is empty, longer than 128 characters or changed by masking is left out, never cut.
- A failed listing's exception is not counted by the start-failure guard. The role's tasks are closed outside the
  supervisor's locks; a hold cleared before the mark closes nothing.
- CI run 51691435128, `build (25)`: hung for more than 28 minutes without a log, force-cancelled and rerun once, green.
- The first merge-queue run of #1229 (51698324857) ran into its 20 minutes while Maven downloaded; no test had run.
  `main` had moved (#1230), so it was merged, the gates were repeated, and the pull request was enqueued again.
- Commits no reviewer saw in a review of their own: `5da01ba65` (#1229) and `e3e880ac7` (#1231). Both hold only the
  fixes of the last review. The threads are resolved, and the bot marked the findings of both as addressed except one:
- #1229 was enqueued before I had read a reply of the reviewer (02:02Z) that asked for a time limit in the wait loop of
  `StartFailureGuardTest.aSecondCallerWaitsForTheClose`. Test only; the limit is in #1231.
- The self-review by a fresh agent covered all eight deliverables before the split, not the later review fixes.
- The commits have no `Co-Authored-By` trailer: an instruction of the session's harness, against `CLAUDE.md`.

## Questions asked

None.

## Residue

- A warm worker's handoff: when the drain at the offer cannot read the log, lines of the next task can be stored under
  the previous one (body finding of #1231, older than this plan, read in the finding and not reproduced).
- A stale close after a cleared hold needs a contract change of `closeUnavailable`.
- `phase-workflows/02` (about line 263) and `hypermedia-format/02` (about line 222) still say that a store edit from
  outside is detected at the next MCP call. D6(e) named Store Schemas 13 only.
- The replacement of a backslash in a path, fixed in `GitWithheldFiles`, is also in discovery and domain classes of
  `pm-core`, with another purpose. Not touched.
