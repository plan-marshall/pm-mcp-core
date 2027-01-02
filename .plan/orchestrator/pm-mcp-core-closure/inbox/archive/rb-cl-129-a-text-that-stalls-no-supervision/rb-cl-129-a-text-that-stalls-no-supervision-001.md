envelope_version=1
sender_type=plan
sender_id=rb-cl-129-a-text-that-stalls-no-supervision
epic=pm-mcp-core-closure
kind=landing
created=2027-01-02T08:09:05Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-129-a-text-that-stalls-no-supervision
epic=pm-mcp-core-closure
pr=#1394
merge_state=merged
cleanup_owed=false
deliverables_total=6
deliverables_done=6
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2371
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=7
review_body_findings_handled=7
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```
guard: none on this harness (unenforced)

## Deliverables

- Done-when 1: **met**. Tests: `SecretRedactorTest.multiLineSecretKeepsSurroundingText`, `literalMarkerBesideSecretKeepsSurroundingText`, `generatedTextsMatchRedactTextAndSplitSecretsStayMasked`, `thousandCredentialLinesAreMaskedInLinearTime`, `redactTextPartsMaskAcrossParts`, `keyBlockPartsFindMarkersAcrossParts`, `ActivityEventMapperTest.blocksApartKeepALabelAtTheBlockStart`, `WorkerActivityPumpTest.replyMaskOfBlocksApartMasksTheLabel`. `order` mutation-after; failing run at commit `5cae1420b` mutated in jobs `5a4fb5bd63d04fd0b4ade5b7f5e2f8b7` (log `.plan/temp/rb-cl-129-a-text-that-stalls-no-supervision/mutation-logs/5a4fb5bd63d04fd0b4ade5b7f5e2f8b7.log`; build log `.plan/local/plans/NO_PLAN/build-results/pm-core,pm-runtime,pm-workflow/maven-2027-01-01-205019.log`) and `4c57b99bc2d54424ac41954ca6cdff50` (log `.plan/temp/rb-cl-129-a-text-that-stalls-no-supervision/mutation-logs/4c57b99bc2d54424ac41954ca6cdff50.log`; build log `.../maven-2027-01-01-214047.log`); commit `782afe242`.
- Done-when 2: **met**. Tests: `ActivityEventMapperTest.toolResultMeasuresContent`, `recordedUserLineWithTwoResults`. `order` mutation-after; failing run at commit `5cae1420b` mutated in job `4c57b99bc2d54424ac41954ca6cdff50` (log `.plan/temp/rb-cl-129-a-text-that-stalls-no-supervision/mutation-logs/4c57b99bc2d54424ac41954ca6cdff50.log`); commit `ce3fe66c1`.
- Done-when 3: **met**. Tests: `RuntimeDrainTest.throwingRunningCountsAsUnreadable`, `blockingListenerLeavesDrainEndAndStateReadable`, `blockingListenerHoldsUpNeitherWithdrawalNorState`, `announcementIntervalUsesMonotonicClock`. `order` mutation-after; failing run at commit `5cae1420b` mutated in job `f88e715e48314d328b5e4988c56f2d1c` (log `.plan/temp/rb-cl-129-a-text-that-stalls-no-supervision/mutation-logs/f88e715e48314d328b5e4988c56f2d1c.log`; build log `.../maven-2027-01-01-224506.log`); commit `91080247a`.
- Done-when 4: **met**. Tests: `DecompositionDraftStoreTest.aNewDraftAfterACommitNeverReusesARevision`, `committedMatchesOnlyTheDeletedDraft`, `ReviewDraftStoreTest.aNewDraftAfterACommitNeverReusesARevision`, `DecompositionCommitTest.repeatedCommitOfDeletedDraftIsDone`, `endedDraftIsDoneWhateverChangedInTheLedger`, `ReviewCommitTest.sameRevisionAnotherContentIsRefusedAsConflict`. `order` mutation-after; failing runs at commit `5cae1420b` mutated in jobs `5a4fb5bd63d04fd0b4ade5b7f5e2f8b7` and `f88e715e48314d328b5e4988c56f2d1c` (logs above); commit `9381abb1f`.
- Done-when 5: **met**. Tests: `StartGateTest.epicIdentifierGetsAlternative`, `epicIdentifierEpicPlaceAndUnreadable`, `epicIdentifierWaitingRowGetsAlternative`. `order` mutation-after; failing run at commit `5cae1420b` mutated in job `4c57b99bc2d54424ac41954ca6cdff50` (log above); commit `b091d0dac`.
- Done-when 6: **met**. Tests: `ReviewDraftStoreTest.proposedChangeIsStoredAndRemovedByEachAnswer`, `AnswerBodyReaderTest.refusalRepeatsNoOperatorText`, `DecisionAnswerEndpointTest.everyQuestionTypeIsStoredThroughItsBody`. `order` mutation-after; failing runs at commit `5cae1420b` mutated in jobs `5a4fb5bd63d04fd0b4ade5b7f5e2f8b7` and `4c57b99bc2d54424ac41954ca6cdff50` (logs above); commit `5cae1420b`. The PR body's Test evidence section names the tests, order, failing run and commit per Done-when.
- Per-head test runs: full gates passed at `5cae1420b` (pre-commit `bf896869b0434846b4b4c36b44bbe097`, coverage `e6c983c4422b485db696daab1e14afde`), `e40ebb098` (pre-commit `bbec2e5625684b4a956b8f014f304c97`), `b04d876ae` (pre-commit `fd5f39cee97143a19ba6cd3c7928a820`, coverage `39f1066b1b444f76af063e6e39a0b8bf`), `28b85bd1b` (pre-commit `ab495710ae6b4f098737413ee9feaed1`, coverage `76eab3e5255c4ae0b434310d5b2804bc`) and final `17300c798` (pre-commit `36b04a3b37d1419ab110ed29dcdb312b`, coverage `5033ba65632a4723aa3c608a21a8de6c`); CI ran the module tests on each pushed head. The split `module-tests` / `test-compile` canonicals were not run separately; the full `verify -Ppre-commit` and `verify -Pcoverage` gates and the CI matrix served as the per-head test runs.

## Personas and skills

- Personas applied: `persona-implementer` for all six deliverables; `persona-code-reviewer` for PR-comment triage; `persona-module-tester` for test design and mutation evidence; `persona-documenter` for guides, specs, ADRs and Traceability.
- Skills named by the spec, read and applied for every deliverable: `pm-dev-java:java-core`, `pm-dev-java:java-lombok`, `pm-dev-java:java-null-safety`, `pm-dev-java:javadoc`, `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`, `pm-dev-java:java-security`, `pm-documents:ref-asciidoc`; skills added: none (no surface drift outside the named set).

## Hypotheses

- Confirmed: nothing in this repository but the re-check needs the location of an epic by its identifier; `ProjectLocation` (`pm-core/src/main/java/de/planmarshall/core/store/ProjectLocation.java:25`) over `PlanLocation` (`PlanLocation.java:121`, `PlanLocation.java:177`) is wired through `PlanLocationPort` to `StartGate`'s re-check (`pm-workflow/src/main/java/de/planmarshall/workflow/primitive/StartGate.java:419`); no other production caller locates an epic by identifier.

## Findings

- First CodeRabbit review (372b58da1): 16 inline findings (threads `PRRT_kwDOVBd2NM7LN4Y_`, `…4ZB`, `…4ZD`, `…4ZH`, `…4ZJ`, `…4ZO`, `…4ZQ`, `…4ZS`, `…4ZT`, `…4ZW`, `…4ZX`, `…4ZZ`, `…4Zb`, `…4Zd`, `…4Zh`, `…4Zl`) all fixed in `21aa2414c` (assertion message lengths `fea88ad41`, formatting `e40ebb098`), each answered and resolved.
- First review body: `additional-1`..`additional-4` fixed in `e43b2e694`, dispositions recorded.
- Second review (e43b2e694): `PRRT_kwDOVBd2NM7LPcge`, `…LPcgg`, `…LPcgi` fixed in `adb981e08`/`b04d876ae`, answered and resolved.
- Third review (0682d5507): `PRRT_kwDOVBd2NM7LQQdr`, `…LQQdv` and body `additional-5` fixed in `b22326996` (compile helper `b04d876ae`), answered and resolved.
- Fourth review (8fc5545ce): `PRRT_kwDOVBd2NM7LSBvg` fixed in `17300c798`; body `nitpick-1` fixed in `17300c798`; `nitpick-2` already fixed in `e0a50c8d1`; answered and resolved.
- Self-review / CI findings: targeted-test assertion and ADR-035 line fixes in `21aa2414c`; token test data in `0682d5507`; Sonar issues 4 -> 0 in `b22326996`; compile helper typo in `b04d876ae`; ADR collisions after main merge fixed by renumbering to `core-build/027` and `core-store/187` in `e0a50c8d1`. Final CI is green and the final Sonar read is 0 confirmed open issues.

## Reviewers

- `coderabbit` (required, quota-limited, `review_complete_after_handling=true`): reviewed. Trigger `@coderabbitai review` at 2027-01-01T21:14:34Z was rate-limited; after the 90-minute window it was re-triggered at 22:46:56Z and CodeRabbit answered that it had already reviewed the head. It produced qualifying reviews (summary marker `final_review_risk_coverage` with `coveredCommitId=372b58da18ca7236e127a1fdcba885f7c6021a11`, `kind=reviewed`) and later reviews on `0682d5507` and `8fc5545ce`; all findings on those heads were fixed and every thread answered and resolved. Current head at merge was `17300c798abdc148de12926c76b25d61af6e228d`; every finding was handled and the standing authorization applies.
- `sourcery` (optional): refused on line limit (`3296 > 2500`) at 2027-01-01T21:14:25Z; not required and not re-triggered.

## Operator questions

none asked. Free-text operator messages: `continue`.

## Rule check

- `guard: none on this harness (unenforced)`; no guard enforcement and no guard-log line for this run.
- `spec_source=ledger_worktree`; `spec_differ=true`.
- `executor-skew`: `match` (executor `.plan/execute-script.py` 0.1.2371, lane 0.1.2371).
- Every build routed through the build server with mechanism `daemon_longpoll`; no `in_process_fallback`, no degraded launch, no launch-fault retry. No dependency or plugin added; no test opens a specification/plans/implementation-watch/Traceability file; assertions carry 20–60-character messages; logs and ADR references updated.
- Deviations recorded: the merge commit `8fc5545ce` carries Git's `# Conflicts: doc/plans/owed-outside.adoc` comment lines after the `Co-Authored-By` trailer (the branch was already pushed and force-push is forbidden, so the commit was not rewritten); split `module-tests`/`test-compile` canonicals were not run separately per pushed head (full routed gates and CI ran the module tests instead).

## Build server

Setup preflight: `ready`. Per-mechanism build count: `daemon_longpoll` for every build/test run (early targeted module tests, mutation runs, and all pre-commit/coverage gates); `in_process_fallback`: 0. Fallbacks/retries: none. Killed/cancelled jobs and dispositions: `9a36997b13594b4d869bd2ca103e8640`, `16fcf57fe83d4ee589791ef69bcb2dd7`, `bd058c30f15e42b39275b9725b5e32d4`, `e8fcf5256f384b9a8712c10b91636cc7`, `75884b92561847f685cad7d8b5d3a449`, `8bb5f674188e4bcfba1fef15ab3bbd2c`, `e71bbd8844164a94be01e87c19951862`, `93fd1971ca8f4efba4739486053317dd`, `9dff84331d0a4adea163680a61f0595a`, `51217290095d4b5c802c8218cc9942d0`, `355afbd5412742789d81a7bc00e6e786` — all cancelled after the worktree content was superseded; no final result was taken from them. No killed job changed a final gate verdict.

## Residue

None open. Base mutation worktree was returned to a clean state, owner marker removed and the tree removed with `git worktree remove` (never forced); local and remote branch refs pruned with `git-workflow prune-local-and-remote-ref`; main checkout updated with `git-workflow switch-and-pull` to `2db5405a4a8b28e7dfa14a82addbc47a794aea4e`. PR #1394 merged through the merge queue (merge group run `53268096735` success).
