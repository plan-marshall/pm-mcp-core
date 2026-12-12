envelope_version=1
sender_type=plan
sender_id=rb-cl-15-plan-archive-writer-and-end-port
epic=pm-mcp-core-closure
kind=landing
created=2026-12-12T02:36:04Z
revision=2
amended=2026-12-12T02:37:21Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-15-plan-archive-writer-and-end-port
epic=pm-mcp-core-closure
pr=#860
merge_state=merged
cleanup_owed=false
deliverables_total=3
deliverables_done=3
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2268
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

Landing of PLAN-CL-15 (runbook lane). Standing rules: **s2 (2026-12-11)**, rules R02, R05, R06, R07, R08, R10, R11,
R12, R14, R16, R19, R20. Spec read from the ledger worktree (`spec_source: ledger_worktree`, no `spec_differ` marker).
Merged through the merge queue: PR #860, merge commit `2e42393aec464ed8681618c90f6e0f60367b06b9`.

## Deliverables

- **D1 — the plan archive writer and its recovery. Met**, order `test-first`. The tests: `PlanArchiveTest` (the move
  with every part, each refusal including the open journal, the crash window before and after the rename, the outcome's
  shape), `PlanArchiveRecoveryTest` (ended plan archived, double presence named, running plan left, matched control, the
  already-archived race, the open journal left), `PlanArchiveRecoveryStepTest` (the step archives and reports; the
  leave-out-able seam). Failing run at `d9f4aa11` (the class does not exist): commit `d9f4aa11`, output identifier
  `.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-11-213537.log`, `PlanArchiveTest.java:[64,24] Package
  PlanArchive ist nicht vorhanden`. Commits: `2a9fc7d83` (implementation and tests), `50adb1cd3` and `9e59c5ecb` (the
  review fixes), `d6c0d1872` (`journal_open`), `a759dddf1` (the outcome's shape). The step is a name `ProjectRecovery`
  may leave out (`PlanArchiveRecoveryStepTest.shouldDefaultToTheSeam`), so the assembly's factory stays
  source-compatible (R16); the follow-up is listed under Residue.
- **D2 — the plan's location by id. Met**, order `test-first`. Test `PlanLocationTest` (live, archived, deleted,
  absent, the double presence with and without a status, both unreadable statuses, a live directory without a status,
  the traversal id). Failing run at `d9f4aa11`: commit `d9f4aa11`, identifier
  `.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-11-213807.log`, `PlanLocationTest.java:[43,13] Symbol
  nicht gefunden … Klasse PlanLocation`. Commits: `8492988fd`, then `9e59c5ecb`, `d6c0d1872` and `a759dddf1` (probe
  order, snapshot read, re-probe, live-directory-without-status).
- **D3 — the end port and the statements. Met**, order `test-first`. Test `ScopeEndTest` (each invalid member of both
  requests, a blank reason per operator outcome and the matched abort control, the wire names). Failing run at
  `d9f4aa11`: commit `d9f4aa11`, identifier
  `.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-11-214241.log`, `ScopeEndTest.java:[24,41] Package
  de.planmarshall.core.spi.ScopeEnd ist nicht vorhanden`. Commit `e34354989` (the port, both guides, both ADRs, the
  Traceability lines of PM-WF-13, PM-WF-23 and PM-ARCH-10, the condensed Plan Archive paragraph, the package file).
  The guards are preserved, not new: `BuildGuardsIT` (pm-core integration-tests profile) and `OutboundCallsArchTest`
  green before and after; no class of `pm-core` or `pm-runtime` implements the port.
- **No claim that outruns the evidence. Met.** The owed-outside items and the epic half of the port are named under
  Residue; the re-read claim is corrected in the PR body (the merges since `d9f4aa11` do touch `core-store.adoc` and
  `Traceability.adoc`, outside the sections this plan adds).
- **Build. Met**: on head `9af61013d`, `verify -Ppre-commit` (15614 tests, log
  `.plan/local/plans/NO_PLAN/build-results/default/maven-2026-12-12-021015.log`), `verify -Pcoverage` (log
  `.../default/maven-2026-12-12-021715.log`), `verify -Pintegration-tests -pl pm-core -am` (21 tests, log
  `.../pm-core/maven-2026-12-12-022132.log`) and `verify -Pintegration-tests -pl pm-runtime -am` (44 tests, log
  `.../pm-runtime/maven-2026-12-12-022305.log`) green. Per-head test runs: pm-core 6776 (212654), pm-runtime 10752
  (212909), pre-commit 15544/15547/15549/15612/15614 and coverage 15544/15547/15549/15612/15614 as the head moved.
- **Sonar. Met**: the read at the merge head `9af61013d` is `0` measured (confirmed, analysis revision `9af61013d`), no
  hotspot open, quality gate `ok`; the first read at `07f37c60f` had four `java:S5778` findings, fixed in `2608f26bf`.

## Personas and skills

- Personas: `persona-implementer` for production code and `persona-module-tester` for the tests (D1–D3), as the spec's
  `Persona: implementer` lines declare; `persona-code-reviewer` for the self-review round and for triaging the review
  comments.
- Skills per deliverable, read before its work: D1 and D2 `pm-dev-java:java-core`, `java-null-safety`, `javadoc`,
  `junit-core`, `pm-dev-java-cui:cui-testing`; D3 the same four Java skills and `pm-documents:ref-asciidoc`. Skills
  added for surface drift: none beyond the surface (the AsciiDoc work is the spec's own D3 line).

## Hypotheses

- D1's `HYPOTHESIS` (the rename plus the existing roll-forward is recoverable without a new journal kind) — **confirmed
  in the safe form and corrected**: no new journal kind, the rename is the window and the recovery re-checks both
  directories; CodeRabbit showed that a roll-forward that retains its journal is a *success*, so the writer now refuses
  `journal_open` (`PlanArchive.java`, `PlanArchive.isEnded`/`archive`; `PlanArchiveRecovery.classify`). Evidence:
  `PlanArchiveTest.journalOpen`, `PlanArchiveRecoveryTest.journalOpenStays`.
- D2's `HYPOTHESIS` (the tombstone has no schema at the head; its date is left to the caller) — **confirmed**:
  `docs` state the fields (`filesystem-layout/03-project-store.adoc:222`, `timeouts/03-retention-harness-config.adoc:76`),
  no code and no schema exist at HEAD; `PlanLocation.Deleted` answers by presence.

## Findings

Self-review round 1 (one sub-agent, `persona-code-reviewer`, on the diff at `50adb1cd3`), 15 findings; all fixed in
`9e59c5ecb` and `07f37c60f` except one that turned out to be the gate's own output (the import blank line, kept):

- blocker: the build evidence predated HEAD — re-run on the final head (see Build).
- major: the re-read claim named the wrong surface — corrected in the PR body.
- minors: `Absent` in the probe/read window; the archived status unparsed; the double presence keyed on the status; no
  test for the already-archived branch; the ADR's lock justification; the step numbering against the specification's
  list; R14(9) in the location test; the writer's call order; the R19 list; the fixture's part paths; the `not_live`
  Javadoc; the style-commit noise; the package wording — each fixed or corrected, with the reasons in the commits.

CodeRabbit (required reviewer), review at `2608f26bf` and an incremental review at `72d727d26`, 7 findings, each fixed,
answered and its thread resolved:

- minor: "state that recovery preserves both directories when it reports a conflict" — `d6c0d1872` (the specification
  item now says the fault is reported, never arbitrated).
- major: "do not move a plan while its journal remains open" — `d6c0d1872` (`journal_open` refusal, recovery leaves it,
  two tests).
- minor: "confirm double presence before returning Fault" — `d6c0d1872` (the archive is probed before the live
  directory).
- minor: "do not let existence probes hide unreadable status links" — `d6c0d1872` (the status is read through the
  snapshot).
- minor: "repeat the archive probe after a live-status miss" — `d6c0d1872` (the archive is re-probed).
- minor: "validate the retained outcome before it permits archiving" — `a759dddf1` (a JSON string with content; no
  second outcome list).
- minor: "do not report an existing live directory as absent" — `a759dddf1` (unreadable instead).

Sonar: 4 `java:S5778` at `07f37c60f`, fixed in `2608f26bf`; the first `build` run at `a759dddf1` failed on the
assertion-message scanner (62 characters), fixed in `9af61013d`; one CI run failed on a Maven Central HTTP 429 in
`quarkus-alignment` and was re-run green. Sourcery (optional) refused on quota (10,000 lines/month, resumes 2026-12-21).

**Rounds.** One self-review round was dispatched; its findings are all fixed, and two CodeRabbit review rounds on the
final code, with the gates and Sonar re-run after every fix, verified the result. A second self-review round was not
dispatched before the PR, so the lane's "fix what it finds, then dispatch it again" is reported as **not fully kept**:
the findings are closed, but the second round's own "nothing open" was not obtained. The `self-review:clear` step fact
rests on this, not on a clean second round.

## Reviewers

- `coderabbit` (required, quota-limited, `review_complete_after_handling`): triggered 2026-12-11T22:46Z on `07f37c60f`;
  refused on quota at 22:48:37Z ("next included review in 19 minutes"); re-triggered at 2026-12-12T00:19:48Z (no sooner
  than 90 minutes after the refusal) on `2608f26bf`; reviewed at 00:32:19Z with 5 findings; an incremental review of
  `72d727d26` at 01:39:40Z with 2 findings. All findings fixed and answered, all threads resolved. The standing
  authorization applies: a qualifying review is on record (`kind=reviewed`, `coveredCommitId=2608f26bf` and
  `72d727d26`), so the later heads raise no new obligation; `review-gate --required-reviewer coderabbit` answered
  `merge_allowed: true`, `unresolved_review_threads: 0`.
- `sourcery` (optional): triggered 22:46Z; refused on quota; never a gate.

## Operator questions

None asked. No free-text operator messages.

## Rule check

`guard: none on this harness (unenforced)`. The run's own actions:

- every script through `.plan/execute-script.py`; every build through the resolved `maven` canonical; every CI action
  through `ci`; no `gh`/`glab`, no build wrapper, no `python3 -c`, no `sleep` (the two quota waits used
  `ci pr wait-for-comments`), no `git grep`.
- shell file operations issued: the base-evidence copies and their removal inside the base tree (the §1 recipe's
  `cp`/`rm`, four files each time, the tree returned to a clean `status --porcelain` before its removal), and one copy
  of the prepared `pr-create` body file to the prepared `pr-edit` slot (a file copy between two prepared slots, not a
  read or a search). No repository file was created or edited outside the worktree.
- builds: every one routed in process (the build server was `down`); no routed build, no retry, no killed job.
- restarts: none; one sub-agent (the self-review), not killed, not re-dispatched.
- model/effort: `deepseek-v4.1-flash/high`, unchanged through the run.
- spec read: `spec_source` `ledger_worktree`, no `spec_differ` marker; `executor-skew` at the start: `match`, executor
  and lane `0.1.2266`.
- every commit ends with `Co-Authored-By: plan-marshall <noreply@cuioss.de>`; no PR body carries an attribution footer.
- **Not kept:** the self-review's second round (see Findings § Rounds). Everything else above was kept.

## Build server

Setup preflight: `down` (`reason: unreachable`). Every build result carried `requested=auto, resolved=in_process,
reason=unreachable, mechanism=in_process_fallback`: every build of the run ran in process and none was submitted to
the daemon (`daemon_longpoll` 0). No degradation beyond the unreachable server, no launch-fault retry, no killed job.

## Residue

- Owed outside (R24): `plan-marshall-mcp` — the primitive behind `finalize.archive-plan` that calls `PlanArchive`, the
  live-plan enumerator, the wiring of `ScopeEnd`, and the assembly's passing of `PlanArchiveRecoveryStep` into
  `ProjectRecovery` (R16 point 2; the factory stays source-compatible meanwhile).
- Plans that continue this work: `PLAN-CL-09` D3 (the epic half of the port), `PLAN-CL-16` (the plan's end acts and
  `plan.ended`), `PLAN-CL-31` (the tombstone's deletion and its schema), `PLAN-CL-59` (the id-availability re-check
  through the location).
- `doc/plans/owed-outside.adoc` does not exist yet (PLAN-CL-01 creates it); the lines above are also in the PR body.
- Specification corrections in this PR: `runtime-lifecycle/01` item 7 (plan directories do move when archived; the
  plan-archive step is item 11) and `filesystem-layout/03` (only the archive moves a plan directory; the Plan Archive
  paragraph points at the guide).
- Nothing else left open: both worktrees removed, the branch and its remote ref pruned, `main` switched and pulled to
  the merge commit, the base worktree removed after a clean check.
