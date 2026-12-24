# Landing Analysis: PLAN-KIT-11 — The intake driver on ports

epic: pm-mcp-core-kit
workstream: WS-05
pr: #1206 (https://github.com/plan-marshall/pm-mcp-core/pull/1206), merge commit `dd9efa3e646919523582993f351d468ff96a7f69`

> Landing record for one shipped plan. Written by the `analyze` verb on 2026-12-24 after verifying the
> run's claims against ground truth (the merge commit, the PR state through the CI abstraction, the review gate,
> Sonar over HTTP). Source: inbox message `rb-kit-11-kit-intake-driver-001` (a `/land-spec` run,
> harness `claude`, model `claude-fable-5-2`, executor `0.1.2311`, lane `0.1.2313`).

## Deliverable Fidelity vs Spec

PR #1206 reads `merged` through `ci pr queue-state`; the merge-group run concluded `success`. The commit touches 44 files,
+5632 / -76, no `pom.xml`. `inbox landing-check` reported `surface_delta: unmeasured`; the figures are from `git show --stat`.
Paths: `K/` = `pm-runtime/src/main/java/de/planmarshall/runtime/kit/`, `T/` = `pm-runtime/src/test/java/de/planmarshall/runtime/kit/`.
Line numbers are lines at `dd9efa3e6`.

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 release source rule | shipped-as-specified | `K/ReleaseLookup.java:205` (published after the pin, the 24 h bound, `no_release_source`); `T/ReleaseLookupTest.java` (before the pin, at the pin, missing `published`, bound above 24 h); the rule in `doc/specification/kits/01-items-and-registry.adoc` and `02-intake.adoc` |
| D2 fetch, digest, level 1, unscreened storage | shipped-as-specified | `K/KitIntake.java:228-284`, `K/KitLevelOne.java`; `T/KitIntakeSourcesTest.java:123` (a scenario per source kind, `source_unreachable`, files only in the area), `T/KitIntakeCheckTest.java` |
| D3 level 2 | shipped, one clause without a test | `K/KitScreenings.java:66-92`, `K/KitVerdictCache.java`; `T/KitIntakeScreeningTest.java:106` (a `clean` stub still sends the four address shapes to the wait, also from the cache; two twins pass); the "invalid verdict" clause has no test that reaches its check (L2-1) |
| D4 labels and confirmation | shipped-as-specified, with defects in the take-back (L3-2, L3-3) | `K/KitIntakeRecorder.java:135-243`, `K/KitLabelling.java`; `T/KitIntakeConfirmationTest.java:171` (the three refusals, `recorded`, `rejected` writes nothing, no credential before the confirmation) |
| D5 server intake and update | shipped-as-specified, with a defect on the re-add at the same content (L3-1) | `K/KitIntake.java:264-284`, `K/KitIntakeRecorder.java:366-384`; `T/KitIntakeServerTest.java:418`, `T/KitIntakeUpdateTest.java` |
| Added, not a deliverable | added-unplanned (explained) | six ADRs `pm-runtime/doc/adr/runtime-kit/011` to `016` (R11); two rows in ADR `doc/adr/035` for the recorder's kept generic catches (`K/KitIntakeRecorder.java:237,284`); `doc/adr/README.adoc`, `pm-runtime/README.adoc`; `T/KitFetchIT.java` (the changed `Request` signature); the two `generated-builder-*.txt` resources (the builder rule) |

Declared surface against the diff: every file is on the declared surface or explained above. Outside the declaration:
`doc/adr/035-…adoc`, `doc/adr/README.adoc`, `pm-runtime/README.adoc`, `pm-runtime/doc/adr/runtime-kit/`,
`pm-runtime/src/test/resources/generated-builder-*.txt`.

## Three-Layer Analysis

Read by one read-only leaf (`execution-context-level-3`), by reading only: no build, no test run, no write. The
orchestrator re-read the points marked "re-read" at `dd9efa3e6` before recording them; the others are the leaf's.

- **Dispatch:** one read-only leaf for this landing — reason: reading merged code is the depth the Dispatch Decision Rule exists for.
- **Verdict:** no blocker. THREE MAJORS on layer 3 (L3-1, L3-2, L3-3), reported to the operator; minors on all three layers.

### Layer 1 — Specified

Claim indices are the bullets of the spec's `## Claim Labels` (0 to 11; bullet 5 is the verify-first clause, no claim).

| Finding | Claim | Verdict | Polarity | Evidence (file:line) |
|---------|-------|---------|----------|----------------------|
| — | claims 0, 1, 2, 3, 6, 7, 8, 9, 10, 11 (the premises at the base `0d00ff09c`) | checked | confirms | persisted `corroborated` |
| — | claim 4 (HYPOTHESIS: a verdict cache exists in `runtime/ingest/`) | checked | refutes | none there; the only one is `pm-workflow` `ScreeningVerdicts`; the plan added `K/KitVerdictCache.java` as the spec's else-arm says; persisted `contradicted` |
| L1-1 (minor, leaf) | the verdict is judged against the item's declared purpose but cached by the text digest alone | checked | refutes | `K/KitVerdictCache.java:61`; `doc/specification/model-work/07-untrusted-text-screening.adoc:95`: a `clean` verdict of one item is served to another item with another purpose; the code follows the specification, so this is a weakness of the specification |
| L1-2 (info) | deliverable 1 says `release_url` "is added in place" while claim 6 says the schema needs no new member | checked | refutes | the spec contradicted itself; the run followed claim 6 |

**Layer 1 verdict:** sound, with gaps — claims persisted — 11 (10 `corroborated`, 1 `contradicted`)

### Layer 2 — Implemented

Every deliverable has a trace and a test that can fail (table above); no file of the diff is unexplained.

- L2-1 (minor, re-read; the leaf's "major", lowered): "an invalid verdict counts as `suspicious`" has no test that
  reaches the closed-list check. `T/KitIntakeScreeningTest.java:185-186` answers for `SKILL.md` only, while the skill
  under test has two files (`:80-85`), so `K/KitScreenings.java:76-79` discards the answer as incomplete and
  `isClosedVerdict` (`:84`) never sees `harmless`. Lowered because the code at `:84-89` is right by reading and the
  spec's Done-when for deliverable 3 names the address shapes only; the test's name claims more than it tests.
- L2-2 (minor, leaf): `doc/implementation-watch/kits.adoc:110` says eleven of sixteen tests fail with the flag off; the merged class has 18 invocations and, by reading, 12 would fail.
- L2-3 (minor, leaf): the driver's reasons `registry_unwritable`, `take_back_failed`, `content_changed`, `screening_unresolved`, `skill_directory_unwritable`, `intake_area_unwritable`, `level_one_refused`, `recorded_untrusted` appear in no file of `doc/specification`, against the PR's statement that the reasons are fixed in the specification.
- L2-4 (minor, leaf): the landing's "not covered by a test" list is incomplete: the symlink escape of a subpath (`K/KitIntake.java:374`), `intake_area_unwritable` (`:281`), a staging failure (`:407`), a credential store failure at a server add (`:351`) and the override restore for "replaced by another" (`K/KitIntakeRecorder.java:349`) have no test either.
- Borne out (leaf): H1 refuted, "newer" is published after the pin, the 24 h refusal, the component `recorded`, the two ADR rows.
- Not shown by reading: the green builds, the tests seen failing first, coverage.

**Layer 2 verdict:** findings — 4 minor

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `K/KitIntake.java:276-279` (with `:319-322`, `:462-469`) | `add` or `update` of a registered server with a new credential, or at a new address, whose tool list is the same; also a skill whose release URL, location or licence is corrected at the same content | `pin_unchanged`: a `remote` pin is the tool-list digest and `installed()` is `true` for a server, so the request is refused before anything else. A credential cannot be rotated or added and a moved server cannot be re-pointed; `02-intake.adoc:29` (written by this PR) says a server added again at another destination is recorded as not authenticated. Every re-add test also changes the tool list | MAJOR (re-read) |
| L3-2 | `K/KitIntakeRecorder.java:284-287` with `:321-336` | the credential write at `:259` throws, then the take-back's own credential call (`:332` or `:334`) throws for the same reason | `undone()` has already reverted or removed the registry entry (`:326-327`), yet the refusal says "the entry could not be taken back; remove the item"; `staged.restore()` (`:282`) is skipped, so for a skill `skills/<id>/` keeps files of an entry that is gone or at the old pin. The test's store fails on `put` only | MAJOR (re-read) |
| L3-3 | `K/KitIntakeRecorder.java:223` with `:327` | between the start of an update and its confirmation another writer changes the same item (a second confirmation, a `changeStatus`); the confirmation is given at the current revision and then the file move or the credential write fails | the take-back writes `intake.recorded()`, the snapshot from the START of the intake, not the entry as it stood at the commit: a `refused` status becomes usable again, or the registry names the old pin beside the other update's files. `decided()` (`:145-157`) holds no check of the snapshot against the registry | MAJOR (re-read) |
| L3-4 | `K/KitIntakeRecorder.java:326-330` | a server update that newly names `replaces`, then a failing credential write | the entry is reverted while the shipped override still points at it; `KitRegistryStore.withReplacing` refuses (`replacement_invalid`), so the result is `take_back_failed` and nothing is restored | minor (re-read the order) |
| L3-5 | `K/KitIntakeRecorder.java:228-235` | a re-add at another address with a new credential, then a crash or a failed take-back before `:259` | the entry says authenticated at the new address while the account still holds the old address's secret; ADR 016 documents the crash window for files only | minor (re-read), security-relevant |
| L3-6 | `K/KitIntakeRecorder.java:382-384` | a template version update (`template_id@version`) or an address change without a restated credential | counts as another destination, so the stored credential is deleted (`:250-261`) and the wait does not say so | minor (re-read) |
| L3-7 | `K/KitIntake.java:153-170` | `reject(intake)`, then `confirm` with the same case, for a server | a server has no files, so the entry and the credential are written after the rejection; a skill fails at staging | minor (re-read) |
| L3-8 | `K/KitIntakeRecorder.java:356` | a reinstall at the same pin | `recordedAt` is reset, so `kit check` no longer reports a release published in between | minor (re-read) |
| L3-9 | `K/KitIntake.java:232-233` | any `UncheckedIOException` inside `digest()` (screener, labeller, vocabulary, registry) | reported as `source_unreachable`; read failures inside `confirm` propagate as exceptions instead of a refusal | minor (re-read the catch) |
| L3-10 | `K/KitLevelOne.java:143-147` | a directory with thousands of files of 64 KiB + 1 | oversize files do not count toward the 16-file limit, so reads and findings are unbounded, against the method's Javadoc | minor (re-read) |
| L3-11 to L3-15 | `K/KitIntake.java:421`, `K/KitLevelOne.java:243`, `K/KitIntakeRecorder.java:284,81`, `K/KitIntakePorts.java:182` | — | `kit/` is created with default modes; a server's schema and annotation text skips the ingestion validator (length only); the cause of a failed take-back is neither logged nor returned; the unpacker port states no obligation on traversal, links or size; nothing sweeps the areas of intakes never answered | info (leaf) |

**No defect found, with evidence** (leaf): intake-id traversal, bounded `NOFOLLOW` reads, the staged digest recheck, a fail-closed verdict never cached, the concurrent cache map and the `Duration` bounds hold (`K/KitIntakeRecorder.java:91`, `K/KitVerdictCache.java:72`).

**Layer 3 not shown by reading:** the behaviour of the real filesystem and of concurrent confirmations (a failing second rename, a link swapped between listing and read).

**Layer 3 verdict:** findings — 3 major, 7 minor, 5 info

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md Code Standards | absence is `Optional`, never a `@Nullable` return | deviates | `K/KitIntakeRecorder.java:366` `private static @Nullable KitServer server(KitIntakeCase)` (re-read) |
| CLAUDE.md Code Standards | `@NullMarked`, `Optional` as return only, `@Builder` from four components, `@UtilityClass` | conforms | the package's `package-info.java`; the new records; `KitScreenings`, `KitLabelling` |
| CLAUDE.md Code Standards | logging through `CuiLogger` and `LogRecord` constants | conforms | no new logging at all (see L3-13) |
| CLAUDE.md Code Standards | ADR 035 cites each kept generic catch by file and line | conforms | `K/KitIntakeRecorder.java:237` and `:284` match the two rows |
| CLAUDE.md Code Standards | JUnit 5, EasyMock, no new hand-written fake, generator data, messages of 20 to 60 characters, `@EnableMockWebServer` | conforms | `T/KitIntakeFixture.java` uses EasyMock mocks and lambdas, no port is implemented by a class; a few literals such as `registryRevision(7L)` |
| CLAUDE.md Dependency Rules | no Quarkus, `pm-runtime` on `pm-core` and `pm-api` only, no new connection-opening class, no POM change | conforms | imports of the new files; no POM in the diff |
| CLAUDE.md Module Documentation | developer guide, one ADR per decision, Traceability | conforms | `runtime-kit.adoc`; ADRs 011 to 016; `doc/Traceability.adoc` |
| spec Standing Constraints | tests first; verify, coverage and Sonar gates | not shown by reading | needs a run |

## Metrics and Anomalies

- `inbox landing-check`: `complete: false`, missing `total_tokens` only (`unknown`); ignored by the standing rule of 2026-12-21. Effort: none named in the call, as the emit format says.
- Executor 0.1.2311 against lane 0.1.2313 (distance 2); the run continued and named it.
- `main` moved four times under the run's gates; three merges of `main` (`9073120c3`, `e256ad85d`, `496e00db1`).
- Commits no reviewer saw in a full review: everything after `ab64f062c` (`6ee24911e`, `03d302e84`, `caa4a8cc8`, `1a44d11a8`, `8dae0f958`, `c0bb256bc` and the merges); CodeRabbit read four of them in thread follow-ups. The three majors above lie in code of the reviewed head and of those later commits alike; no reviewer named them.
- `verify -Pcoverage` and the integration tests were not run again locally after the review fixes; CI and Sonar (new coverage 90.9 %, the run's figure) covered the later heads.
- One unrelated test (`GitConfigurationListingTest.shouldRemoveThePrivateCopyWhenGitRefuses`) failed once in a module run of the lane and passed afterwards; not this plan's file.

## Routing and Merge Behavior

- Review gate re-read on 2026-12-24 08:26 UTC: 0 unresolved threads, `review_body_findings_total: 0`, `merge_allowed: true`, reason `all_handled`. The landing says 5 body findings, all handled, and names the difference itself: the gate's parser counts none, the 5 are the run's own count of CodeRabbit's body. The handled count was not re-verified against the provider.
- Sonar re-read on 2026-12-24 over HTTP for pull request 1206: 0 open issues, quality gate `OK` — equal to the landing.
- Overlap at launch: the shared documents only. No collision reported by the run.

## Reconciliation Actions

- [x] row `status` → `shipped`; `pr`, `landing`, `plan_marshall_plan_id` stamped
- [x] eleven claim verdicts persisted on the spec
- [x] `epic.md`, resume anchor and `queue-view.md` updated
- [x] inbox message archived, then `archive-plan` for the pair

## Follow-Ups

Routing applied: the `default` plan profile, Handling leftovers. A layer-3 defect is reported to the operator and becomes
a spec only on the operator's word; nothing is staged by this run.

- L3-1, L3-2, L3-3 (majors): reported to the operator on 2026-12-24 and recorded as one Open Defect in `epic.md`. Proposed
  carrier: PLAN-KIT-12, the one staged plan on `runtime/kit/` (4 deliverables, room under the leftover cap of 8), as two
  deliverables: the unchanged-pin rule (L3-1) and the recorder's take-back (L3-2, L3-3, with L3-4 and L3-5 as edges of the
  same method and L2-1 as its missing test).
- L1-1: a correction of the specification (`model-work/07`, the cache key against the declared purpose), not of this code; in the same Open Defect as a question.
- L2-2 to L2-4, L3-6 to L3-15, the `@Nullable` return: stay in this record and in one Watch.
- Owed outside (the run's rows in `doc/plans/owed-outside.adoc`): the reconciliation of an interrupted confirmation at start (`plan-marshall-mcp`), the model-call adapters of the ports, the screens.
