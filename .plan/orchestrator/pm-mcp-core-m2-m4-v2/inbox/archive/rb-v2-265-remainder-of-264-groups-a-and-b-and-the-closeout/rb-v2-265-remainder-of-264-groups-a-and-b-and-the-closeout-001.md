envelope_version=1
sender_type=plan
sender_id=rb-v2-265-remainder-of-264-groups-a-and-b-and-the-closeout
epic=pm-mcp-core-m2-m4-v2
kind=landing
created=2026-12-05T17:26:15Z

```landing-facts
schema=landing-facts/1
plan_id=rb-v2-265-remainder-of-264-groups-a-and-b-and-the-closeout
epic=pm-mcp-core-m2-m4-v2
pr=#755
merge_state=merged
cleanup_owed=false
deliverables_total=3
deliverables_done=3
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2241
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

guard: none on this harness (unenforced)

# Landing: PLAN-V2-265 — the remainder of PLAN-V2-264 (groups A and B) and the closeout

Standing rules: revision r8, rules R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R16, R18, R19, R20 read and applied; R21 and R22 bind the orchestrator, not this lane.

PR #755, merged through the merge queue as `a55b18b08daf829f1b071069c36fb67bd86ad97f` (merge-group run 47546910971, success). 60 files changed; the outline's valve count is 60 against the 90/100 caps, so no group was cut.

## 1. Deliverables

**Plan-level Done-when**

- *Every item of D1 and D2 delivered as its text says, or the landing names the part not delivered and why; 12(a) computed or recorded; 51(h), 53(d) and 40(h) named* — **met**: 12(a) recorded (ADR `workflow-verify/047`, watch `PM-WATCH-DSL-53`); 52(d) left with its reason; 51(h) and 40(h) are named as open in §9; 53(d) delivered as the setup-run rule, the value-removal contract and the `minItems: 1` statement.
- *Every new test fails on the scratch mutation of the code it guards (a log id each, R10)* — **met for every test that guards changed code**, `order: mutation-after` with the logs below; the five tests that guard no changed line (a JGit measurement, a positive control, a schema-constant parity, an existing-behaviour test) are declared `order: none` with their reason:
  - `order: mutation-after` — `ExplorerCodecTest.writesTheSchemaMembers`, `ExplorerStoreTest.writesUnderTheDocumentsLock`, `ProjectValueProposalTest.acceptingTheMachineRemovesTheOverride` (log `70dcb839f8aa4c289d08b272a99d7558`); `SetupRunDerivationTest.interruptedAspectKeepsTheNamedEntry`, `PlanInstanceComposerTest.nestedRaiseIsInTheHeader`, `HeaderSchemaCheckTest.policyUnitsFollowTheSchema`, `ScenarioReplayRunnerTest.shouldRefuseAnEndTurnOnAnOffer` (log `8d12bb0d4ea14326849939bbbb55af21`); `ScenarioReplayRunnerTest.shouldSurviveARuntimeRestartWithALeasedTask` (log `31211ae6f84d4270a3be15c16ddfd51b`); `shouldLoseAnOfferedWorkerAtTheAckDeadline`, `shouldRebuildTheRuntimeObjects`, `shouldRefuseAFaultOnAClosedTask` (log `6af5d772e6b448ce9c7558cb6ff231e8`); `CheckoutScriptsTest.refusesWhatIsNoRegularFile` (log `bd60b4d4f97a4db2a9d69e87813139aa`).
  - `order: none` — `JGitOperationsPathTest.addUpdateStagesTheLiteralDeletion` (measures JGit, guards no production line); `HeaderSchemaCheckTest.absentInUnitAccepted` (positive control); `HeaderSchemaCheckTest.callMembersFollowTheSchema` (pins schema constants; no changed production line); `MachineConfigurationStoreTest.requireRevision` (tests existing behaviour, item 3(c)); the `LandingStepCompositionTest` fixture change (no production line).
- *No sentence stronger than code/tests; no dead link or anchor; no tool-call markup; assertion messages 20–60 characters* — **met**: three self-review rounds and two review bots corrected every overstatement they found; the changed links resolve to files and anchors added or existing in this PR; every added assertion message is 20–60 characters.
- *No behaviour change outside the items* — **met**: the production changes are the setup-run continuation rule, the value-removal contract, the single secure-handle type check and the removal of the two convenience constructors.
- *Builds: `verify -Ppre-commit`, `verify`, `verify -Pcoverage` and the `-Pintegration-tests` runs of `pm-core` and `pm-runtime`* — **met**: pre-commit job `57dee1996413495f8a20249f6fd02932`, verify `651507d0b80c4d60999ba6827394e362` at the merge head `9e1095a87`, coverage `7ec60b155bb54b68827db3281b8d4d32`, pm-core integration `fc3ca20fec194668812890a3e37446d9`, pm-runtime integration `db06ad0154a249eba1c9473c428c83e1`; CI build green at `9e1095a87`.
- *Self-review round ran* — **met**: three rounds, recorded in §4.
- *Sonar: 0 open or each key operator-selected* — **met**: 0 open at `9e1095a87`, quality gate OK; no operator selection was needed.

**Deliverable 1 (group A)** — every item met or named:
- 12(a): **met** (cut recorded; see below).
- 34(c) default/added/reorder: **met at HEAD, not by this diff** — `CompiledInvariantsTest` holds `INTERFACE_INPUT_DEFAULT`, `INTERFACE_INPUT_ADDED` and `refusesReorderedInputs` already (the 264 landing's L2-1 under-reported it); the verify-first clause shrinks the deliverable to what was left.
- 52(c): **met** — classification comments in `EffectiveConfigKeys` (base_branch derived-not-compiled vs envelope_budget_tokens compiled last fallback) and the `../pm-runtime` path note on `MACHINE_CONFIG`; the Traceability block states both.
- 52(d): **left with its reason** — it needs 52(a), a DSL decision outside this deliverable.
- 79(g): **not shown by reading on this host** — the NTFS forms (`.git::$INDEX_ALLOCATION`, `GIT~1`) and the glob admission are confirmed by reading `PathRules.checkSegments`; the Windows binding cannot be shown on Linux, as the item allows.
- 79(h): **met** — the deletion-form measurement test and ADR `workflow-input/006`.
- 80(e): **met** as the allowed statement — ADR `workflow-verify/045` records the depth-first-step lead as standing and unmeasured.
- 1(f): **met** — the three 264 claims are written in §9.

**Deliverable 2 (group B)** — met, with the stated limits:
- 38(d), 38(e), 38(g), 38(h): **met** (scenario fault tests, restart facts, guide text; `LandingVariantValidationTest` untouched).
- 51(a): **met** via the display-name arm; the composed-file case is `prunedCallComposesNoFile`. 51(b), 51(c), 51(e), 51(g): **met**. 51(h): **named** in §9.
- 53(c): **met with a declared residual** — one secure-handle type check before the open and a re-read after it; Java has no non-blocking open, so a FIFO swapped in during the window can block (class Javadoc and `core-config.adoc` say so).
- 53(d): **met** (setup-run rule; value-removal contract; `minItems: 1` statement). 53(e): **met** — watch `PM-WATCH-STORE-64` plus the specification carve-out. 53(g): **met** — contract notes, the lock-at-write test, the schema-location parity test, parameterized cases; the swap-window branch is the declared residual above.
- 40(f): **met** (Javadoc limit; fixture targets the hub). 40(h): **named** in §9 (owed to the assembly).

**Deliverable 3 (closeout)** — (a) to (e) **met**: the Traceability blocks and watch rows/counts; the stale digest statements, the `PlanAxisLevels` Javadoc and ADR 021's 2026-12-01 bullet; ADR 008 linked with the unconditional refusal and the direct `requireRevision` test; the `input_fallback` sentence split by parsed vs directly constructed input; the lone-CR behaviour change.

## 2. Personas and skills

- Loaded as standards: `persona-implementer` (production code and tests), `persona-code-reviewer` (three self-review rounds and every review thread). `persona-documenter` and the `pm-dev-java:javadoc` skill were **not** loaded for the closeout documentation — recorded as a rule deviation in §7.
- Domain skills per deliverable: D1/D2 named `pm-dev-java:java-core`, `java-lombok`, `java-null-safety`, `junit-core`, `pm-documents:ref-asciidoc`; D2 also `pm-dev-java-cui:cui-testing`; D3 named `pm-documents:ref-asciidoc`, `pm-dev-java:javadoc`, `pm-dev-java:junit-core`. Loaded and read: `java-core` (with `java-core-patterns.md`), `java-lombok`, `java-null-safety`, `junit-core`, `cui-testing`, `ref-asciidoc`.
- `skills added: none` — the surface drift the reviewers found (the test-support files `RecordingLockManager`, `ScenarioFixtures`) is in the modules the spec's surface already names.

## 3. Hypotheses

- 12(a): **confirmed** — `CompiledInvariants.requireDominatorsOf` (`:924-952`) derives its dominators from `reference.startingStates()` (`:926`), and the default `plan.pmwf:29` routes `phases.init` `land -> phases.execute.land`, so no plan-phase state dominates every execute target and the clause checks nothing.
- 264's HYPOTHESIS that the assembly supplies facts pinned to the version in force at the five other events: **not shown by reading**; it is owed outside and the record does not rest on it.

## 4. Findings

**Self-review (persona-code-reviewer), three rounds:**
- Round 1 (major/minor): duplicate watch id `PM-WATCH-STORE-63`, a script-type claim stronger than the code, a stale `ScenarioFixtures` restart sentence, the watch index counts, the `INV-PLAN-1` row contradiction, the `ProjectValueProposal` removal promise, a broken watch anchor — fixed in `486fcb0cf`.
- Round 2: an absent-intermediate component had become `UncheckedIOException` instead of the documented `IllegalArgumentException`, the watch Anchor's quote was on the wrong link, a comment still claimed race-freeness — fixed in `e883caf73`; round 3 confirmed nothing open.
- A test written and removed during 51(a) (`composedFileOnlyAPrunedCallReaches`) is recorded; the display-name arm was taken instead.

**Sourcery (optional), two reviews, 14 threads:** fixed — the script-type claim on the opened channel, the setup-run documentation contradiction, the schema test's substring search and ordered comparisons, the unparameterized 3+ case tests, the scenario literals' contract note, the cache of lock-at-write; answered with reasons — the consent-bytes re-digest contract, the FIFO window (no non-blocking open), the setup-run caller being the assembly's, the recheck window (ADR 008).

**CodeRabbit (required), three reviews, 13 threads:** fixed — the invariant row and ADR claiming enforcement Rule 1 does not give, the budget comment, the deletion fixture, the `input_fallback`/restart/nullability qualifications, the activity-entry assertion, the Q-Gate specification's land exception, the spent re-offer; all threads resolved.

**Sonar:** one new issue on an intermediate head (`java:S108`, an empty `default` block) and one (`java:S5785`, a `Boolean` comparison) were fixed; 0 open at the merge head.

**One build anomaly:** the pre-commit run at `e883caf73` failed (job `61c264fbed1e406295316aafacb9bcf0`) with no error payload; the immediate re-run on the same tree passed (`33bff662`) and the full verify, coverage and integration runs were green. No failure was attributable to a changed module.

## 5. Reviewers

| Reviewer | Required? | Reviewed | Heads | Trigger/wait |
|---|---|---|---|---|
| coderabbit | yes | yes (COMMENTED, marker `coveredCommitId` at `40fbab286` and `43a4de18d`) | reviewed `cd003630e`, `40fbab286`, `43a4de18d`; quota-limited with `review_complete_after_handling`; re-triggered after each push (refusals recorded at 14:32 and 15:21, reviewed at 13:44, 15:06, 16:08) | standing authorization: qualifying review on record, every finding handled, 0 unresolved threads on the merge head `9e1095a87` |
| sourcery | no (optional) | yes (COMMENTED) | reviewed the first three heads; two threads handled on the last pass | optional, no gate |

## 6. Operator questions

None asked. The run needed no decision the spec did not carry; the standing authorization covered the quota-limited reviewer.

## 7. Rule check

- `guard: none on this harness (unenforced)` — no tool-call guard is installed, so the log is no evidence; the check below is the run's own.
- Shell file operations issued by the run: early orientation calls (`find` once, `ls` three times, `wc -l` once, two `grep`s over the skill text and build reports) and the review sub-agent's own `ls`/`sed`/`grep`/`stat` use — **deviations** from the Shell rule, recorded here.
- One shell mistake: a `git rev-parse` with a worktree-relative path was refused; no file changed.
- One rule deviation: the load step skipped `pm-dev-java:javadoc` and `persona-documenter` for Deliverable 3 (the skills table was applied for code and tests only) — the documentation was reviewed against the AsciiDoc standard that was loaded.
- `executor-skew`: `match` (executor 0.1.2241, lane 0.1.2241).
- Spec read: `spec_source: ledger_worktree`; no `spec_differ` marker (the two copies agreed).
- Restarts / re-dispatch: one self-review sub-agent per round (three), one of which was re-dispatched as a fresh round; no killed sub-agent.

## 8. Build server

- Setup preflight: `ready` (project enrolled, daemon reachable).
- Every routed build reported `mechanism: daemon_longpoll`; no `in_process_fallback` and no launch-fault retry. Builds: compile 1, pre-commit 3, verify 5, coverage 2, pm-core integration 2, pm-runtime integration 2, targeted module tests 12.
- Fallbacks: none. One pre-commit run failed with no error payload at `e883caf73` (job `61c264fb`) and passed on re-run (`33bff662`); no `killed` job.
- `runtime_stamp_reason` not present.

## 9. Residue and the 264 claims

- **52(d)** left: it needs 52(a), the `config_key` first-segment decision, which is a DSL change outside this deliverable.
- **79(g)**: the NTFS forms are admitted by `PathRules.checkSegments` by reading; the Windows/`PathConfinement` binding is not shown on this Linux host.
- **51(h)** (info): a sub-unit named `plan` would overwrite the plan unit's position set (guarded by the loaders only); `pruned[]` still dedups by bare id — recorded, not changed.
- **40(h)**: the `PlanDefaults.*_VARIANTS`/`PlanFacts.Axis.variants()` parity test belongs to the assembly or to a module that sees both — owed outside, not built.
- **53(c)**: the check-to-open window is narrowed, not removed; a FIFO swapped in during it can block (Java has no non-blocking file-channel open).
- **SetupRunDerivation's caller** is the project-setup unit of `plan-marshall-mcp`; the rule is pinned by tests here.
- **The operator-file audit seam** (`PM-WATCH-STORE-64`): no write of an operator file appends the channel-and-device audit record yet.
- **The three 264 claims (item 1(f)), recorded:**
  - *54(j)'s leads*: `PlanInstanceVersions.subUnit` filters on the text digest at read (264 delivered it); `PlanInstanceStore`'s `Verified` mark covers the version and the plan-unit text digest only; `PlanInstanceComposer` with `CompositionChecks.NONE` skips Rules 13 and 14 by signature (the test composer); `PlanInstanceResources.version(int)` throws on a malformed header where the Javadoc says empty; `WorkflowEngine`'s literal `precondition_unmet` became the constant (264); `WorkflowValidator`'s Rule 13/14 seams are the caller's ports.
  - *79(j)*: Rule 6 reports a pair unprotected in both directions twice (later/earlier swapped); `InputBindingTest` asserts reasons by `String.contains` over the serialized facts; the undeclared surfaces of #551 were more than the two the lane named (`HeaderJson`, `PlanInstanceHeaderTest`, `09-plan-instance.adoc`, `ReservedKeywords` and its parity test, `workflow-plan.adoc`, `04-ast-node-model.adoc`).
  - *40(d)*: the `MachineSettingsStates.State.WITHDRAW` and `REMOVE_CONSENT` constants were **recorded, not deleted**; they are referenced nowhere and stay for the settings states' design.
