envelope_version=1
sender_type=plan
sender_id=rb-v2-253-closeout-of-217-206-and-226-test-and-worker-write-set-residue
epic=pm-mcp-core-m2-m4-v2
kind=landing
created=2026-12-04T13:20:40Z

```landing-facts
schema=landing-facts/1
plan_id=rb-v2-253-closeout-of-217-206-and-226-test-and-worker-write-set-residue
epic=pm-mcp-core-m2-m4-v2
pr=#735
merge_state=merged
cleanup_owed=false
deliverables_total=11
deliverables_done=10
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2235
steps=setup:done,implement:done,build-gate:done,self-review:budget-exhausted,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
```

guard: none on this harness (unenforced)

Standing rules: r7, read in full; applicable R02, R05, R06, R07, R08, R10, R11, R13, R14, R16, R18, R19, R20. Merge commit `89f6ef5723edd67ce062d1525cb8f76a3bb2973a`; branch `feature/v2-253-closeout-of-217-206-and-226-test-and-worker-write-set-residue` pruned, worktree removed, main checkout switched and pulled to the merge commit.

## Deliverables

Per Done-when. Every evidence row is `mutation-after` (the failing run came from mutating or reverting the committed fix) unless it says otherwise; the log id is the daemon job log under `/home/oliver/.plan-marshall/marshalld/job-logs/`.

- **D1 — the refusals: met.** (a) `SubprocessJobRunnerTest.refusesMissingRecord` fails without the `requireNonNull` (`593a248c~1`, log `052aa60c037f45a7b29bf9d92fe5d478`); the lane's "does not exist" was a search of `pm-core` and `pm-workflow` only. (b) `OutlineRecordTest.refusesUndeclaredDocumentMember` and `RoleAssignmentValueBuilderContractTest.refusesModelOutsideItsBound` fail when each refusal is removed (`6ce10c6256d84058971b450e4b5fd7a2`, `ad03ba6d459c46e3a6ab79c458d2c461`, and the full `pm-core` suite `324e0321190c4cc2a00a142c6ca0fc96` fails only these two); both assert the reason, not only the type. (c) A broken lock order does not reach `DerivedFactStoreLockTest`'s negative assertion because `refresh` opens its own transaction (the test stayed green under the mutation, log `4e115afc65394321aa782751c2f74c85`); the violation is pinned by `pm-core` `LockOrderTest.derivedFactsAfterScopeLocks`, which fails at its assertion under the same mutation (`2f35d62498b64e408d1acdff8b9aaa9c`). (d) `LockHolderProcessTest.modeOfNamesTheModeAndRefusesAnUnknownOne` runs in the default `verify` and fails on the fallback mutation (`f11f70014e094cb49eda5e5f58801042`); the IT keeps the process-level case.
- **D2 — the doubles and the count: met.** (a) Q1 = B, recorded in ADR 026 and the PR. (b) `ProjectRecoveryTest.jobStepRunsThird` records every signal and asserts an empty record; the queued-job `kill()` mutation fails it (`0fec38638fb64277be074a1bed088f4e`). (c) No test path calls `releasePlan` on `SupervisorTestFixture`'s mock, and production worker code never calls `ModelSlots.releasePlan`, so no cell was added (recorded here and in the PR). (d) Counts corrected: 69 baseline entries (88 at the parent of #703), `pm-runtime` 17 unmeasured plus the ratchet's own `fail()`, `pm-provider-git` 3 and the other providers 2.
- **D3 — the cells that passed for the wrong reason: met.** (a) `11cab4a8bfdc44a2a0bbdb43e36cb8b2`; (b) the five Git cases drive production or state their record contract; (c) `054a4486fea341589e7cb046cd4e28f9` (the mapper reading `originalLine` fails); `threadWithoutComments` is driven through the client; (d) `Response.resetAt()` asserted absent on the production read; (e) 26 accepted / 27 refused, `94c66484863142289539de586860bc4d`; (f) shape-bearing key and allow-lists, `bf0bc9c59c544321a44cfb9b711b3e16`, `0b703e2e43134d529b94b4973fd538e6`, `c7b51b87c09444989f72d67547b4d790`; (g) revoke counter, `ced139e5b4124543a2f8cb4a1d33971f`; (h) `finally` join and the corrected comments.
- **D4 — the published surface and the premises: met.** (a) `AuditSinkDoubles.recording(Collection)` declared additive and source-/binary-compatible; the assembly does not use it. (b) The three PLAN-V2-217 premises are corrected as stated in the PR. (c) The D3 alternative arm's reason lives in ADR 026.
- **D5 — the seam, the loader and the literals: met.** The Javadoc names the direct caller and the loader test; `AlternateLimitsLoader.java` is its own file with names derived from `.class.getName()`; the 42/resource literals are marked; the loader test fails on the 600 constant (`b533599078bf43528fc4f2b9d5d9b4a2`).
- **D6 — the ADR and the counts: met.** ADR `runtime-lsp/002` states the three waits and which `stubborn` reaches, and the `die` half as lsp4j's end-of-stream failure not separable from a timeout. Counts: 24 accounted (15 `@UtilityClass`, 9 guard), 4 provider test-tree constructors, `StalledScopeDetectorTest` 1301 at the PLAN-V2-206 merge (1305 here), `close()` three waits, `THRESHOLD`'s seam.
- **D7 — the private constructors and Q2: met.** Converted to `@UtilityClass`: `RecoveryStepFixtures`, `ProviderLeaseStores`, `ColdStartComparison`, `ProcessCallDoubles`, `RuntimeChildProcess`, `EndpointFixtures`, `TestBases`, `VerificationResults`, `PngFixtures`, `QuestionFixtures`, `LaunchFixtures`, `FakePmExec`, `ConfinementFixture`, `FixtureHarness`, `LockHolderProcess`. Kept with their constructor (guard fixtures of the outbound-call test): `ClientSocketFixture`, `SocketFactoryFixture`, `DataTypesFixture`, `DatagramFixture`, `HttpClientFixture`, `CuiHttpFixture`, `ListeningOnlyFixture`, `UrlConnectionFixture`, `ChannelFixture`. Q2 = A applied to `CLAUDE.md`.
- **D8 — the missed sentences and the caller's Javadoc: met.** The three sentences carry the `write_paths` exception; `forJob` refuses a probe kind naming `forProbe`, and `probeRefusedByForJob` fails when the refusal is disabled (`9cf5cb60e5354e35aa69610fb0f7be7a`). The repeat sweep: `cannot write the main checkout` 1 hit (corrected), `refused by its write` 1 (corrected), `holds only its plan worktree` 0 in `doc/` (2 in plan records, not sentences), `write set` beside `main checkout` 2 (the corrected `05-primitives:81` and the historical `doc/plans/job-confinement-and-environment.adoc:70`, a shipped plan's package file, not this plan's to rewrite).
- **D9 — the helpers and the cells: NOT fully met (9(b) not met as written).** (a) `projectUnderSystemTemp` and `requireOutside` use the one helper; `absentRootBelowALinkIsUnderTheSystemTemp` fails on the old resolution (`ccd293ba94e2455db35b4ef16195d94b`) and asserts the write set and `workerTemp`; (c) the two link names are derived from one draw; (d) `writePathLinkedToBase` fails on the normalized refusal (`3be723426a50485aa2b19419ebc98cfd`). (b) the requested two-missing-segment case was added, the named `addFirst`→`addLast` mutation did **not** fail it (`6c0749d9f4fd47cfa36d314e4de47ca1`): both orders resolve below the same existing ancestor and containment only asks `startsWith`; per R10 the case was not kept. The spec's premise is a layer-1 finding for the next spec.
- **D10 — the probe lists: met under the operator's arm B.** `startProbe` receives no enrolment/profile/caches, so arm A needed a public-record change and an assembly caller update; the operator selected B. The specification and guide state the under-supply and `probeListsAreEmptyAsTheRunnerPassesThem` pins the composer's empty lists (no mutation is named by the spec).
- **D11 — the field draws and the control row: met.** The three controller-owned draws move to `@BeforeEach`; `QualificationFixtures.Item` and `JobEnrolmentFixture.drawn` carry their one-line reason. Rescan with `^\s+private final [A-Z][^;]*= .*Generators\.` and `^\s+private [A-Z][A-Za-z0-9_<>, ?\[\]]+ [a-z][A-Za-z0-9_]* = .*Generators\.` (plus the `=\s*$` multi-line twins) over `pm-core/src/test/java` and `pm-runtime/src/test/java`: the only single-line hits are the two accounted fixtures; the multi-line non-static pattern has 0 hits. `UnreadRuntimeSchemaFilesTest.matchedControlReportsBrokenDocuments` fails on the bare-`instanceof` mutation (`ef80c5ac5d5a40abb4bd2b93babaf058`).

Per-head test runs: `810a3e81` (pm-core package 6008, log `32dd0fec…`; providers package 7291, `1ec53ee5…`; pm-runtime targeted 87, `99b20707…`); `c02e0a7a8` (`verify -pl pm-runtime -am`, 993 s, `9a06f7ab…`; `verify -pl pm-core`, 6008, `b69bca23…`; `verify -Pintegration-tests -pl pm-runtime -am`, 44, `e4cc29d3…`); `f5b93a9b4` and `acf5563a3` (pre-commit gate, `2fa43444…`, `310464fe…`); CI green on `acf5563a3`.

## Personas and skills

- Personas: `persona-module-tester` for D1–D5, D11; `persona-documenter` for D6 and D8; `persona-implementer` for D7, D9 and D10; `persona-code-reviewer` for both self-review rounds and the PR triage.
- Skills read and applied (R20): `pm-dev-java:junit-core`, `pm-dev-java:java-core`, `pm-dev-java:java-null-safety`, `pm-dev-java:javadoc`, `pm-dev-java:java-lombok`, `pm-dev-java-cui:cui-testing`, `pm-documents:ref-asciidoc` (each `SKILL.md` and the standards its workflow names for the work done).
- Skills added for surface drift: none; every changed file is on the spec's Expected Surface or a HYPOTHESIS entry it names.

## Hypotheses

- "The `OutlineCodec` document-level undeclared-member refusal and the `RoleAssignmentValue` model-length refusal are pinned by no test" — **confirmed** (the full `pm-core` suite with both refusals removed fails only the two new cells, `324e0321…`).
- "The broken-order run fails at the leaf's own lock acquisition, not at the `LOCK_ORDER_VIOLATION` assertion" — **confirmed** (`4e115afc…`): `refresh` opens its own transaction, so the assertion is unreachable; the order is pinned by `LockOrderTest.derivedFactsAfterScopeLocks` (`2f35d624…`).
- "No test path calls `releasePlan` on the `SupervisorTestFixture` mock" — **confirmed**: neither the tests nor the production worker code call `ModelSlots.releasePlan`.
- "The loader's `ISOLATED` string names and the 24/27 count" — **confirmed** at the head: 24 classes match `private X()`, 15 converted, 9 guard fixtures; the scan's strings are now derived.
- "The `die` half of `startFailures` fails because the process exits" — **confirmed as lsp4j's end-of-stream failure**, and stated as not separable from a timeout by the test (`LspClient.java:135-138`).
- "`requireOutside` compares normalized paths and a symlink to the runtime base passes it" — **confirmed**; the real-path refusal and its cell are in `3be72342…`.
- "A mutant that reverses `missing.addFirst` to `addLast` passes `nonWriterDropsMissingEntryBelowALink`" — **confirmed for the order itself, but the premise cannot be made observable**: any permutation of missing names resolves below the same existing ancestor, so containment is identical (`6c0749d9…`).

## Findings

- Self-review round 1: eight items (2 Javadoc/claim errors, a dangling link, an orphaned Javadoc, an over-claimed probe pin, an incomplete `@throws`, the gate's own `SubWorkflowExecutionTest` rewrite, and the Done-when wording vs the approved production changes); the code items are fixed in `c046e290f`, the gate rewrite kept in its own commit `c02e0a7a8`, the spec premise reported.
- Self-review round 2: one open, spec-level only — 9(b)'s named mutation is unsatisfiable; no code or documentation finding remained.
- CodeRabbit: one minor finding (separate the Lombok declaration list from the authorization scope in `CLAUDE.md`); fixed in `f5b93a9b4`, thread answered and resolved.
- Sonar: four findings on the first run (S131 switch default, two S5778, one S1130); fixed in `849d5d99` and `790ed88db`; the final read is 0 confirmed.

## Reviewers

- `coderabbit` (required, quota-limited, `review_complete_after_handling`): reviewed `c046e290f` with a qualifying `kind=reviewed` marker; one minor finding handled; a re-trigger was rate-limited at 11:56 and 11:59 (next included review in 20 minutes) — no further review was owed once the finding was handled, so no 90-minute wait applied. Its check is green on the merge head.
- `sourcery` (optional): refused on quota ("review budget of 250,000 diff characters… request another in 5 hours and 22 minutes"); optional, so it did not gate the merge; the check is skipped.

## Operator questions

- "Q1 the two `ManualTimers`" — options A convert / B name in ADR 026; selected **B**.
- "Q2 CLAUDE.md Lombok sentence" — options A state the fact / B leave; selected **A**.
- "Q3 probe caches and paths" — options A supply / B state under-supply; selected **A** first.
- "D3(g) counting revokes" — options A allow the one-word production seam / B keep it test-only and report not met; selected **A**.
- "D10 probe lists reachable?" — options A extend the probe pipeline / B state the under-supply; selected **B** after the premise was refuted.
- No free-text operator messages were received beyond these selections.

## Rule check

- `guard: none on this harness (unenforced)`; `guard_log` is empty because nothing was enforced.
- Own shell file operations that broke the lane's file-tool rule: one `grep -rn --include=*.java` for the private-constructor scan (the later rescan used the Grep tool) and one `wc -l` line count; both are reads, no write or redirect.
- Routed builds: all through the maven canonical with the default routing; every result is `daemon_longpoll`. Bound expiries: the full `package` of eight modules (job `05158d97…`, 300 s), `package -pl pm-runtime -am` twice (`55b26adf…` learned 635 s, `1acb41c8…` 300 s) — the split form (per-module and targeted runs) was used; no killed job was retried blind.
- Spec read: `spec_source: ledger_worktree`; no `spec_differ` marker was reported at resolve time, so the two copies agreed.
- `executor-skew`: `match` (0.1.2235 both), read before `resolve`.
- Restarts/compaction/killed sub-agents: none; two self-review dispatches, both completed.
- `productUnderSystemTemp`/`requireOutside`/`probe` production edits are the Part B-247 work the spec authorises; `JobTokenStore`'s `final` removal is the operator's answer of 2026-12-04, declared in the PR.

## Build server

Setup preflight `ready`; every build ran routed (`daemon_longpoll`, no `in_process_fallback`). Falls-backs and retries: one pre-commit run failed on two over-long assertion messages (`2b74c0ba…`, 1201 s) — fixed and re-run green; the four bound expiries above are recorded, not retried at the same bound. No `killed` job. `runtime_stamp_reason` absent; `plugin_version` is `unknown` (the runtime stamp could not measure it).

## Residue

- 9(b): the spec asks for a mutation that cannot fail the two-segment case; reword it to accept the 9(a) resolution mutation or drop the ordering arm.
- `doc/plans/job-confinement-and-environment.adoc:70` still states the writer/main-checkout refusal without the `write_paths` exception; it is a shipped plan's package file, outside this plan's write boundary.
- Done-when 3 ("no production class changes") and Done-when 9 ("the production change is the Javadoc only") do not name the operator-approved `JobTokenStore` and Part B-247 exceptions; the spec wording is the residue, the code is authorised.
- `plugin_version` is `unknown` (recurring owner-register E27).
