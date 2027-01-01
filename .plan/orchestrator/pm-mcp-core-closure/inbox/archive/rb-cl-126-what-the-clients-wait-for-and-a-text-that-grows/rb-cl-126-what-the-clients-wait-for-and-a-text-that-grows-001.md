envelope_version=1
sender_type=plan
sender_id=rb-cl-126-what-the-clients-wait-for-and-a-text-that-grows
epic=pm-mcp-core-closure
kind=landing
created=2027-01-01T02:58:17Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-126-what-the-clients-wait-for-and-a-text-that-grows
epic=pm-mcp-core-closure
pr=#1377
merge_state=merged
cleanup_owed=false
deliverables_total=5
deliverables_done=5
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2371
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=2
review_body_findings_handled=2
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

## Deliverables

The PR #1377 body's **Test evidence** section is where a later reader checks each order once this branch is gone. All five deliverables are met.

- **D1 — A growing text takes nothing back:** met, commit `9cbc72e03`, `order=test-first`, PR #1377 body Test evidence section.
  - (a) verify-first re-read and seeded probe: met; `growingTextOfAnyPartsIsStable` with `@GeneratorSeed(1911197469004562200L)` failed at invocation [3] on `afdc60c68` (job `91bc663dfacd42afb7abefa2c4c75d9b`, output `maven-2026-12-30-224934.log`), then passed with the fix (job `de0df3fe040a421fa1aa40102159fb2b`); `order=test-first`.
  - (b) cause named: met; `SecretRedactor.openSpans` and `withoutMaskedBefore` (`pm-core/src/main/java/de/planmarshall/core/queue/SecretRedactor.java:682` and `:722`) missed the open key block whose value was shown too early in the probe; `order=test-first` (same failing run).
  - (c) fixed cases: met; `fixedGrowingTextsGoOn` and `growingTextNeverShowsTheValueTheWholeTextMasks` failed on `afdc60c68` (job `4f0acce5996a418f9dd55f07982f97aa`, output `maven-2026-12-30-2250.log`) and passed with the fix in job `93eb606e901742cb9d7889c4e533f507`; `order=test-first`.
  - (d) landing says what was shown too early: met; yes, the probe text `--otp "otp='-----BEGIN PRIVATE KEY-----'\n\n-----END PRIVATE KEY-----"x hunter2secret ' ` announced characters of a secret value at prefix 84, and `growingTextNeverShowsTheValueTheWholeTextMasks` proves the fixed answers no longer do; `order=test-first`; failing run `4f0acce5996a418f9dd55f07982f97aa` on `afdc60c68`.
  - (e) holds more back and masks nothing less, one pass per kind: met; `SecretRedactorTest` (including the growing-text and fixed-text cases) passed with the fix in job `93eb606e901742cb9d7889c4e533f507`; `order=test-first`.
  - (f) bounds fixture: met; `colouredLogKeepsFiftyLinesForAThousandSeeds` passed with the fix in jobs `93eb606e901742cb9d7889c4e533f507` and `3a0d7de10ed545f4945a83aafc428275`; `order=test-first`.
- **D2 — One line gives several activities:** met, commit `9c0159467`, `order=test-first`, PR #1377 body Test evidence section.
  - (a) verify-first re-read: met; no HYPOTHESIS in the spec.
  - (b) `blocks` mapping member and line cases: met; `ActivityEventMappingTest`, `ProfileValidatorTest`, `ConfigFileKindPinTest`, `HarnessProfileSchemaParityTest`, `ActivityEventMapperTest.blocksArray`/`lineWithoutArrayIsReadAsToday`; `order=test-first`.
  - (c) shared kind value and missing required pointer: met; `ActivityEventMappingTest`, `ActivityEventMapperTest.sharedKindValue`; `order=test-first`.
  - (d) bounded list and joined `wholeText`: met; `ActivityEventMapperTest.lineBound`, `wholeTextJoinsBlocks`, `keyBlockMarkerSplitAcrossTextBlocks`, `credentialSplitAcrossTextBlocksIsMasked`; `order=test-first`.
  - (e) pump order, retry resume, reply once, observation once: met; `WorkerActivityPumpTest` (`aRetriedBatch...`, reply/observation/key-block/credential tests); `order=test-first`.
  - (f) unmapped only when nothing: met; `ActivityEventMapperTest.unmapped`, `WorkerActivityPumpTest.aPendingReportThatAlwaysThrowsDoesNotKeepThePumpFromReading`; `order=test-first`.
  - (g) specification and client profiles: met by spec/ADR/documentation changes in `9c0159467` and follow-ups; `order=test-first`.
  - Failing test-first run: `9cbc72e03` job `d7bb8171a2fd40da91f5be2d4442498f` (compile failure, new API absent); passing job `fd9c354fc68b4eb18b4c1663b0a80810` (220 tests).
- **D3 — The body of an answer has names:** met, commit `26776eae3`, `order=test-first`, PR #1377 body Test evidence section.
  - (a) verify-first re-read: met; no HYPOTHESIS in the spec.
  - (b) Hypermedia Format 02 and schema members: met; `QuestionAnswerSchemaParityTest`, `AnswerBodyReaderTest`; `order=test-first`.
  - (c) schema and reader, prescribed parts, derived kind, own words interpretation: met; `AnswerBodyReaderTest` (parts of every type, derived `chosen`, own words and `NoneFitsAndLater` cases); `order=test-first`.
  - (d) refusals with pointer and no operator text: met; `AnswerBodyReaderTest` refusal cases (24) and pointer assertions; `order=test-first`.
  - Failing test-first run: `9c0159467` job `5a85260b0edb4a4abc2f08e83050d549` (compile failure, `AnswerBodyReader` absent); passing job `fb41e4b891674eb9a76b93bc4f789043` (48 tests).
- **D4 — What a drain waits for, and where a piece belongs:** met, commit `48e20b932`, `order=test-first`, PR #1377 body Test evidence section.
  - (a) verify-first re-read: met; no HYPOTHESIS in the spec.
  - (b) participant running items, sorted/cut list, full count, incomplete participant: met; `JobDrainParticipantTest`, `WorkerDrainParticipantTest`, `UpstreamServerRegistryTest`, `RuntimeDrainTest`, `RuntimeLifecycleTest`; `order=test-first`.
  - (c) listener throttle and repeated `runtime.draining`: met; `RuntimeDrainTest.failedAnnouncementIsLoggedAndRetried`, `RuntimeControlTest.changedRunningListAnnouncesDrainingAgain`, `RuntimeDrainTest` throttle/no-after-end tests; `order=test-first`.
  - (d) `Events.delta` UTF-16 offset: met; `ChatReplyTest.deltaCarriesOffset` and reply reconstruction tests; `order=test-first`.
  - Failing test-first run: `26776eae3` job `9ec5fb7fcdab4dee89f21ee1ebff513a` (compile failure, old `Events.delta` signature); passing jobs `5f3a33632dea45ee9effbe0b4c24a096` (162 tests) and `ed1147cc25e544ceaf220e41744ef897` (163 tests).
- **D5 — The registers name what the local API now asks:** met, commit `9468102e5`, `order=none`, PR #1377 body Test evidence section.
  - All document readings and rows: met; `owed-outside.adoc` rows for documentation #314 members, `finalize.land-main`, clients D2-D4; `ChatRecordStoreTest.openChatReadsTheOpenRecord` passed in job `be7b753389414cb8995e2d6cd07570fe`; missing engine parts named in the row for reference subject/device/submit_landing as required.

Per-head targeted test runs on pushed heads: D1/D2/D3/D4/D5 failing and passing runs above; review-round runs job `177ec8ce109f443fa895b04c417d0b16`/`385a4d2cf5284e239bb221b5fc94e750` on `9f6508a93`, `84d8d1c9b8394600ad9548e3c242ef63` on `c2e8a3ee9`, `ea72890260154a988e0e69ae133b63a4` on `2ebeff3cb`, `e3a373af27884612a4d8267c71ad6f37` on `56b754f85`, `133e17226bf547e888e8cd0c89dd2c43` on `17aeb2a06`, `6eea436d4a944564b0889740cde47db3` on `1e65dc831`, `e57ae264b93a446494f2d23d9cd804d3` on `2f987872f`, `17940021db6a4a4e8aa69fc76bdf8bef` on `df1fb3748`, `971335212d9a4396b2d5329487a93e20` on `7c6917cc4`, `6b537d33d4b3403bbd47515769a7e185` on `f71ef71d2`, `b97e30d2c0a04f6aa299d65495cbb5f9` on `1df66e06a`; full combined `verify -Ppre-commit,coverage -fae` on merge head `22ebf5e3d` job `65958c8dea2441ed8a313491a8477f48` passed 34,868 tests with no rewrite.

## Personas and skills

- Implement/build-gate: persona-implementer for D1-D5. Self-review: reviewer applied in two rounds; round 2 reported CLEAR.
- D1 skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:java-security, pm-documents:ref-asciidoc.
- D2 skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc.
- D3 skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:java-security, pm-documents:ref-asciidoc.
- D4 skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc.
- D5 skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc.
- Skills added for surface drift: none.

## Hypotheses

- D1 confirmed: `SecretRedactor.openSpans`/`withoutMaskedBefore` (`pm-core/src/main/java/de/planmarshall/core/queue/SecretRedactor.java:682`, `:722`) missed the open key block; the probe showed characters of the secret at prefix 84.
- D2-D4: no HYPOTHESIS declared in the spec.

## Findings

- Self-review round 1 found six defects (listener call inside monitor, participant refusal handling, `withOpenChat` lock/id check, missing schema parity test, missing multi-call/multi-result and offset tests, documentation claims); all fixed in `d32f8852d`. Self-review round 2 reported CLEAR.
- CI findings fixed: assertion-message lengths in new tests (`85eaa9c1b`), ADR 035 drain row re-derived (`f44e63828`), 18 Sonar findings (`c34ceb120`), Sonar `S2147` catch merge (`22ebf5e3d`). A transient baseline `AsciidocFormatterTest.mixedExpiryRowspansAreBounded` timeout on `df1fb3748` (job `ee043eb8365d434a9f6faf7693d8edf6`) was rerun and cleared by the final full verify.
- CodeRabbit findings (all rounds and follow-ups): 15 inline + 1 nitpick (round 1), 8 inline + 1 outside-diff (round 2), 4 inline (round 3), 2 inline (round 4), 6 inline (round 5), 1 inline split-credential finding (round 6), and the repeated `PRRT_kwDOVBd2NM7K7LEV` supervision follow-ups. All were fixed or dispositioned in commits `9f6508a93`, `c2e8a3ee9`, `2ebeff3cb`, `1dbdcf191`, `56b754f85`, `983187273`, `17aeb2a06`, `1e65dc831`, `2f987872f`, `df1fb3748`, `7c6917cc4`, `f71ef71d2`, `1df66e06a`, `22ebf5e3d`; every thread was replied to and resolved; the progress file carries the per-finding `finding:` dispositions.
- Sourcery optional reviewer refused on its 2,500-line open-source quota (2,581 lines); no Sourcery review.

## Reviewers

- **coderabbit (required):** reviewed/acknowledged; reviews on `b421363c1` (04:33Z), `3c4ca983c` (05:38Z), `db87f198e` (07:07Z), `983187273` (08:23Z), `1edb7f186` (17:34Z), and `df1fb3748` (23:08Z); thread follow-ups continued through `1df66e06a` and `22ebf5e3d`; current merge head `22ebf5e3d`; all findings handled, all threads resolved, final review-gate `merge_allowed=true`. Quota/trigger history: rate-limit refusal 02:48Z, re-triggered at 04:19Z, refusal 04:55Z, triggered review 22:58Z to obtain the thread acknowledgement.
- **sourcery (optional):** refused, line quota 2,581 > 2,500; no review; no gate obligation.
- **Standing review authorization:** coderabbit is quota-limited and `review_complete_after_handling=true`; its qualifying review is on record, its own later thread checks covered `1df66e06a` and `22ebf5e3d`, and all findings/threads are handled.

## Operator questions

One `question` call asked about the external `workflow-core` SNAPSHOT build 35 blocker. The question text described head `17aeb2a06`, `origin/main a3253eb32`, remote SNAPSHOT build 35, local verify results on `983187273`, and the pending CI/Sonar state. Options: "Wait for shared-engine fix (Recommended)", "Stop now as blocked", "Adapt pm-workflow here". Selected answer: "main is fixed now, continue". No other operator messages; no other free-text operator input.

## Rule check

- `guard: none on this harness (unenforced)`.
- Spec read: `spec_source=ledger_worktree`; no `spec_differ` marker.
- `executor-skew`: `match` at setup (`executor_version 0.1.2360`, `lane_version 0.1.2360`); landing-time resolve returned `executor_version 0.1.2371` and `plugin_version unknown`.
- One recorded deviation from the review-trigger expectation for `review_complete_after_handling`: after repeated thread-concern refusals, `@coderabbitai review` was posted at 22:58Z to obtain the reviewer's acknowledgement; all other triggers followed the quota policy. No `in_process_fallback` was used; all builds went through `daemon_longpoll`. No shell operation edits `main`, no branch was merged outside the merge queue, every commit carried the resolved trailer, and PR #1377 carries no attribution footer.
- Killed jobs (all cancelled by this session on its own worktree because code or head changed before they completed; none supplied a gate result): `347519c20c94417bb9d92884ed95c349`, `59834697f28340cf96c3e7514bcbc9f9`, `5149624a6bac4cd3afb83c28ff980ea8`, `58aa13614a154f9bbc4e96916f69751f`, `b36e38b2ce1e4ade82b36b507b84dc82`, `31cf02abedf14ff993e8c9d0e200c733`, `275d40d011c84b62992c1252c1114506`.

## Build server

Setup preflight: `ready`. All routed builds in this run used `daemon_longpoll`; `in_process_fallback` count: 0; no build fell back, and no launch-fault retry occurred. The final combined gate job `65958c8dea2441ed8a313491a8477f48` on `22ebf5e3d` succeeded in 2,429s with 34,868 tests; CI on `22ebf5e3d` succeeded; Sonar read confirmed 0 open new issues with quality gate `ok`. Killed jobs and dispositions are listed above; the worktree and local/remote branch were removed, and `main` was fast-forwarded to merge commit `8651bbdae2e493456b6b451e0b863ed417f0cce5`.

## Residue

The `WorkerProtocol.offTrack` adapter in `plan-marshall-mcp` is outside this repository and was not edited or runtime-verified here; the contract now requires final refusals to return normally and only retryable failures to throw. No other open residue.
