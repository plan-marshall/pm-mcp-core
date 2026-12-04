# Landing Analysis: PLAN-V2-253 — The closeout of PLAN-V2-217, 206 and 226: the test and worker write-set residue

epic: pm-mcp-core-m2-m4-v2
workstream: WS-11
pr: #735 (merge commit `89f6ef5723edd67ce062d1525cb8f76a3bb2973a`, 2026-12-04)

> Landing record for one shipped plan. Written by the `analyze` verb (inbox scan, the sixty-fourth run, twelfth pass) after verifying the lane's claims against ground truth. The lane's message is `inbox/rb-v2-253-closeout-of-217-206-and-226-test-and-worker-write-set-residue-001.md`; the lane is the runbook lane (harness `opencode`, model `deepseek-v4.1-flash/high`, guard unenforced). The landing is incomplete (`total_tokens`, `plugin_version` unknown), folded into the standing recurrence. Under R22 (standing-rules r8) only a blocker, major, false claim or test that cannot fail leaves this record; the rest stays here.

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 — the refusals | shipped-as-modified | (a) `refusesMissingRecord` and the `requireNonNull` pre-exist, a declaration only; (b) `OutlineRecordTest.refusesUndeclaredDocumentMember` and `RoleAssignmentValueBuilderContractTest.refusesModelOutsideItsBound` assert the reason (the cap is tested at 128, 256 and empty, not at 129 to 255); (c) no new cell: the pin is the older `LockOrderTest.derivedFactsAfterScopeLocks` (`:161-175`), which asserts the violation but tests the pure check, not the store's acquisition order; (d) `LockHolderProcessTest` runs in the default verify, asserts the type only; the IT no longer holds the unknown-mode case |
| D2 — the doubles and the count | shipped-as-specified | Q1 = B recorded in ADR 026; `ProjectRecoveryTest` records every signal and asserts an empty record; no `releasePlan` caller in production or tests (re-read); the counts 69 / 88 hold (the "17 unmeasured" figure is not reproducible from the 18-entry allow-list) |
| D3 — the cells that passed for the wrong reason | shipped-as-modified | (a) partial: the CSV's reason column is read only through `ownerOf`; the other letters carried as specified; the revoke counter needs the non-final `JobTokenStore` the operator approved |
| D4 — the published surface and the premises | shipped-as-specified | `AuditSinkDoubles` unchanged, a declaration; the R16 declaration for the changed allow-list key format is not stated |
| D5 — the seam, the loader and the literals | shipped-as-modified | the Javadoc and `AlternateLimitsLoader` (derived names) hold; the failure message names the symptom, not the cause |
| D6 — the ADR and the counts | shipped-as-specified | ADR `runtime-lsp/002` matches `LspClient.close()` (`:240-262`); `StalledScopeDetectorTest` is 1299 lines at the merge, not "1305 here" |
| D7 — the private constructors and Q2 | shipped-as-specified | the 15 classes are `@UtilityClass`, 9 `pm-runtime` guard fixtures kept as named; Q2 = A in `CLAUDE.md:126-133` |
| D8 — the missed sentences | shipped-as-specified, one sentence wrong | `forJob` refuses a probe kind naming `forProbe` (`JobConfinementComposer.java:228-229`), pinned by `probeRefusedByForJob`; the corrected `state-catalogue/01:240` is wrongly permissive for two roles |
| D9 — the helpers and the cells | shipped-as-modified, **9(b) not shipped on a refuted premise** | (a), (c) and (d) shipped; 9(b): see L3-1 |
| D10 — the probe lists | shipped-as-modified (arm B) | the cell tests the composer, not the runner: L3-2 |
| D11 — the field draws and the control row | shipped-as-specified | the three controller-owned draws are in `@BeforeEach`; the rescan with `private` and without it finds only fixture fields, no controller class; the control row `requiredOmitsFormatVersion` is added |

Files outside the Expected Surface: none beyond the operator-approved `JobTokenStore` (`final` removed) and the Part B-247 production edits (`JobConfinementComposer`, a comment in `SubprocessJobRunner`, `StalledScopeDetector` Javadoc); no `AuditSinkDoubles` or `pm-provider-http` production change. The diff is 59 files, +570 -289.

## Three-Layer Analysis

One read-only leaf (`execution-context-level-3`, `orchestrator.analyze`) read the diff, the spec and the lane's message; the orchestrator re-read the decisive claims at their lines (`JobConfinementComposer.java:186-196,268-326`, `JobConfinementComposerTest.java:196-240`, `SubprocessJobRunner.java:764-770`, `runtime-job.adoc:372-373`, ADR `runtime-job/020:52-54`, `StalledScopeDetectorTest` line count, `hand-written-doubles.txt:71-72`) and re-read the review gate (`runbook_lane review-gate --pr-number 735`: 0 threads, 0 body findings, `all_handled`, merge allowed) and Sonar (`pullRequest=735`: 0 issues, gate OK). By reading: no build, no test run, no write.

### Layer 1 — Specified

- L1-1 (minor): Done-when 3 ("no production class changes") and Done-when 9 ("the production change is the Javadoc only") contradict deliverables 8(b), 9(a), 9(d) and 10(A) of the same spec; the lane's residue point is right. Confirms.
- L1-2 (minor): 3(e) names a cap of 24; the code has `MAX_SEGMENTS = 25` and 26 with a tab; the lane used 26 / 27. Confirms.
- L1-3 (minor): D11's single regex requires `private`; package-private fixture fields escape it. Confirms.

### Layer 3 — Correct (the carried findings, appended to PLAN-V2-146 deliverable 7)

- **L3-1 (major, REFUTES the lane): 9(b) is satisfiable.** The lane dropped the two-missing-segment case because "both orders resolve below the same existing ancestor and containment only asks `startsWith`". `contains` (`JobConfinementComposer.java:293-299`) resolves BOTH sides through `resolvedThroughExistingAncestor` (`:309-326`, `addFirst` at `:321`), so the premise holds only when the container exists. With an absent container `real/a` and a contained `link/a/b` (`a`, `b` absent): the correct order gives `real/a/b`, inside; the `addLast` mutant gives `real/b/a`, outside. Reachable: an absent `write_paths` entry against an absent project root. The ordering logic is therefore unpinned. Re-read by the orchestrator; not run.
- **L3-2 (test that cannot fail for its claim): `probeListsAreEmptyAsTheRunnerPassesThem`** (`JobConfinementComposerTest.java:200-224`) calls `forProbe` itself; `SubprocessJobRunner.startProbe` (`:765-770`) is never run and `SubprocessJobRunnerTest` is not in the diff. The runner comment "(the composer's empty lists are pinned)" (`SubprocessJobRunner.java:768`), `job-runtime/02:131` ("a cell pins ... the lists the runner passes today", with an implementation gap "owed to the caller" stated in the normative specification) and the guide carry the same overclaim.
- **L3-3 (false claims after D9(a)):** `runtime-job.adoc:372-373` and ADR `runtime-job/020:52-54` still say "a path that does not exist falls back to its normalized form"; the composer now resolves it through its longest existing ancestor (`:342-348`). `state-catalogue/01:240` says a worker cannot write the main checkout "apart from a `write_paths` entry inside the project root", but `workerProjectWrites` (`:268-282`) drops such an entry for `read_only` and `zero_tool` workers.
- **L3-4 (major, reachability not shown by reading): the project root** is checked against the runtime base only by `base.normalize().startsWith(projectRoot)` (`:191-195`), one direction and without links, while D9(d) made the `write_paths` comparison real-path; for a non-worker kind the root is in the write set. Whether enrolment canonicalises `projectRoot` upstream is not shown (no canonicalisation was found in `pm-runtime/.../enrolment`). A dangling link throws in `toRealPath` and is treated as missing, so its target is not followed.
- **L3-5 (minor, carried with L3-2):** `writePathLinkedToBase` and `LockHolderProcessTest` pass the assertion label where the refusal text is meant; they assert the type only, against the spec's own rule. The IT no longer holds an unknown-mode case and `LockHolderProcess.main` is unpinned.

### Minors kept here, no deliverable

- `LockOrderTest.derivedFactsAfterScopeLocks` pins `LockOrder.check`, not the store's acquisition order; the unreachable half of `DerivedFactStoreLockTest.planLockAndConcurrentRefresh` still carries "without deadlock or violation" in its display name.
- `RoleAssignmentValueBuilderContractTest` has no case at 129 to 255; `ForgeUrlTest` pins only the tab ceiling (26 / 27), not the cap of 25.
- `WorkerTerminationTest`: the CSV's reason column does not feed the fate; a mutation of the reason-to-fate mapping would not fail (3(a) is shipped in part).
- `SupervisorTestFixture` revoke counter: an anonymous subclass of a production class, outside the interface-based double scan, with no note on why `JobTokenStore` is non-final; `assertEquals(List.of(gen), revokes)` also passes if only the retry revoked.
- ADR 026's amendment says it "adds the two `ManualTimers` to the scan's population" but they were in `hand-written-doubles.txt` (`:71-72`) already and the next sentence says "they stay"; the S2 reason ("a mock would restate the queue") is the argument the ADR retracted for `QueueTasks` on 2026-11-21 and is contestable.
- The changed `AssertionMessages` allow-list key format (`pm-core:tests`) is not declared under R16; whether anything outside this repository consumes it is not shown.
- Six package-private instance-field draws remain in `JobEnrolmentFixture` (`scriptId`, `module`) and `SupervisorTestFixture` (`project`, `plan`, `sha`, `generation`) without a reason line; every consumer builds them in `@BeforeEach`, so no seeding defect; the lane's "only the two accounted fixtures" is incomplete. `QualificationFixtures` marks `commit` but not `denominator`.
- `StalledScopeDetector.java:66-69` names a test method in production Javadoc; the loader's failure message names the symptom, not the cause; `JobConfinementComposer.java:164` carries a line of about 190 characters.
- `LockHolderProcessTest` literals ("base", "project", "plan") are called contract in a thin Javadoc.
- The lane's statement "StalledScopeDetectorTest 1305 here" is wrong (1299); the file is far above the 400-line budget. A `Response.resetAt` production read is not in the diff (the change is the test assertion `AbsenceContractsTest.java:88`).

**Layer 3 verdict:** two majors and one test that cannot fail, all on the confinement composer and its documents; no defect in the 15 `@UtilityClass` conversions, the field-draw moves or the refusals of D1(b). **Not shown by reading:** the mutation and log ids, every build and CI result, the operator's Q1 to Q3 selections, lsp4j's end-of-stream behaviour, whether the `stubborn` fixture reaches only the second and third wait, and whether any consumer outside this repository reads the changed test-JAR classes.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md § Code Standards | assertion messages 20 to 60 characters | conforms | every added message measured is within it |
| CLAUDE.md § Code Standards | generators; `@DisplayName`; no AAA comments; no generic catch; Optional only as return | conforms | contract literals are marked |
| CLAUDE.md § Code Standards | no new hand-written fake | deviates (minor) | the anonymous `JobTokenStore` recording subclass, on the operator's approval |
| spec | a refusal test asserts the reason | deviates (minor) | `writePathLinkedToBase`, `LockHolderProcessTest` |

## Metrics and Anomalies

- Tokens: `unknown`; `plugin_version` unknown; executor 0.1.2235 equal to the lane's.
- Duration: one pre-commit run failed on two over-long assertion messages and was re-run; four build bound expiries, none retried at the same bound; one `wc -l` and one `grep --include` by the lane, both reads.
- Anomalies: five operator questions answered by selection; the gate's own rewrite of `SubWorkflowExecutionTest.java` was kept in its own commit `c02e0a7a8` of the PR and is therefore in this merge; the later #734 pre-commit rewrite of the same file merged on the operator's word (`a62dd0e2`).

## Routing and Merge Behavior

- Review: `coderabbit` reviewed `c046e290f` (one minor finding fixed in `f5b93a9b4`, thread resolved); `sourcery` refused on its own budget (optional). Re-read: 0 unresolved threads, 0 body findings, merge allowed, equal to the landing.
- CI/merge: merged through the merge queue as `89f6ef57`.
- Sonar: `sonar_open_new_issues=0` against the plain-HTTP read `pullRequest=735` (issues 0, gate OK): equal.

## Reconciliation Actions

- [x] row `status` → `shipped`; `pr` `735`; `landing` `landings/PLAN-V2-253.md`; `plan_marshall_plan_id` `v2-253-closeout-of-217-206-and-226-test-and-worker-write-set-residue`
- [x] epic.md narrative reconciled
- [x] L3-1 to L3-5 appended to the staged PLAN-V2-146 as deliverable 7 (WS-06, the plan that already owns the probe residue and `JobConfinementComposer`); no new plan; every minor stays in this record (R22)
- [x] resume anchor updated; `queue-view.md` regenerated

## Follow-Ups

- PLAN-V2-146 deliverable 7 (staged, 7 deliverables now).
- Unchanged and carried elsewhere: the `static final` draw population is out of scope (operator, 2026-12-04).
