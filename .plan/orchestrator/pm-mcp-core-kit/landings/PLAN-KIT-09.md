# Landing Analysis: PLAN-KIT-09 — Registry and vocabulary stores, kit check and update data, imports

epic: pm-mcp-core-kit
workstream: WS-05
pr: #1163 (https://github.com/plan-marshall/pm-mcp-core/pull/1163), merge commit `9d99a84c17b28e8a2ae68a8e870063f128c7f423`

> Landing record for one shipped plan. Written by the `analyze` verb on 2026-12-22 after verifying the
> lane's claims against ground truth (the merge commit, the PR state through the CI abstraction, the review gate,
> Sonar over HTTP). Source: inbox message `rb-kit-09-kit-registry-stores-001` (runbook lane, harness `claude`,
> executor `0.1.2311`; `resolve` measured neither model nor effort, the session itself reports `claude-opus-5-6`, high).

## Deliverable Fidelity vs Spec

PR #1163 reads `merged` through `ci pr view`. The commit touches 95 files, +7973 / -59, and no `pom.xml`.
`inbox landing-check` reported `surface_delta: unmeasured`; the figures are from `git show --stat`.
Paths: `K/` = `pm-runtime/src/main/java/de/planmarshall/runtime/kit/`.

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 item record, closed schema, codec, shipped overlay, `release_url` | shipped-as-specified | `K/KitItemRecord.java:63,116`, `K/KitSource.java:42`, `K/KitItemReader.java:72`, `K/KitRegistryCodec.java:112`, `K/KitRegistry.java:115,132`. Tests `KitRegistryCodecTest.refused`, `KitSourceTest` `pinMissing` and `releaseUrlStated`, `KitRegistryTest.shippedWithoutEntry` |
| D2 registry store under `locks/kit.lock` | shipped-as-specified | `K/KitRegistryStore.java:110-249`, `K/KitDocumentFile.java:109-121`, `LockKey.kit` in `pm-core`. Tests `KitRegistryStoreTest` `stale`, `race`, `inUse`, `credentialKey` |
| D3 vocabulary store | shipped-as-specified | `K/KitVocabularyStore.java:90-183`, `K/KitVocabularyView.java:54-90`, `K/KitVocabularyCodec.java:114`. Tests `KitVocabularyStoreTest` `roundTrip`, `mergeOrder`, `shadowing` |
| D4 check report and update diff | shipped-as-specified | `K/KitCheckReport.java:136`, `K/KitUpdate.java:50,58`, `K/KitUpdateDiff.java:47`. Tests `KitUpdateTest.everyClass`, `KitCheckReportTest` `newer`, `none`, `failed` |
| D5 import parsers | shipped-as-specified | `K/KitImport.java:93,106`, `K/SkillsLockReader.java`, `K/AgentSkillsIndexReader.java`, `kits/01` § Import Formats. Test `KitImportTest`. Both subsets confirmed by the operator in the run |
| Added, not a deliverable | added-unplanned (explained) | the `Process.waitFor(Duration)` rewrite of parent 0.1.4 in 17 files (8 main, 9 test), no bound or unit changed; `LockKey.kit` in `pm-core`, which the specification names and the plan's surface did not |

## Three-Layer Analysis

Read by one read-only leaf (`execution-context-level-3`), by reading only: no build, no test run, no write. The
orchestrator re-read the points marked "re-read" at `9d99a84c1` before recording them.

- **Dispatch:** one read-only leaf for this landing — reason: reading merged code is the depth the Dispatch Decision Rule exists for.
- **Verdict:** no blocker and no major. The leaf rated F1 major; the orchestrator lowered it to minor (reason in the row).

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence (file:line) |
|---------|-------|---------|----------|----------------------|
| F1 | the record carries what `kit check` needs | checked, minor (re-read) | refutes | `ReleaseLookup.Request` asks for a `recordedRelease` (`K/ReleaseLookup.java:116`) and compares by equality (`:331`); `KitSource` has a pin and a `releaseUrl`, no release identifier. Not a major: nothing calls it today, and PLAN-KIT-11 deliverable 1 replaces the equality by "published after the recorded pin" (operator decision 2026-12-21), for which the record holds `recordedAt`. The identifier then goes from `Request`; no schema change is needed |
| F11 | `npx skills` writes `skills-lock.json` version 2 with a `commit` | checked by the orchestrator | confirms | `vercel-labs/skills`, `main`, `src/lock/local.ts:14,16,24`: `CURRENT_VERSION = 2`, `commit?` is the installed commit. A version 1 file is refused as a whole, as `kits/01` says |
| — | claims 0, 1, 2, 3, 5 | checked | confirms | persisted `corroborated` |
| — | claim 4 (the credential store and the users are ports because the registry may not see them) | not shown by reading | none | persisted `unverifiable`: built as ports, but no rule read forbids the access; a design choice, ADR `runtime-kit/002` |

**Layer 1 verdict:** findings — 1 minor; claims persisted — 6 (5 `corroborated`, 1 `unverifiable`)

### Layer 2 — Implemented

Every deliverable has a code trace and a test that can fail (table above); the leaf found no Done-when with a test that cannot fail.

- F5 (minor, re-read): `kits/01:80` says an index element "with a `digest` but no `type` or `url`" refuses the whole document. `K/AgentSkillsIndexReader.java:61-73` reads `url` last, so an unsupported `type`, or a digest without `sha256:`, with no `url` is reported per entry (`type_unsupported`, `pin_invalid`). No test covers it.
- F6 (minor, leaf): `kit-registry.schema.json` is looser than the codec (pin length per kind, location form, `server_id` grammar, reason per status and more). The codec is the stricter one and nothing the schema refuses is accepted by it.
- F10 (info, re-read): the lane says 18 rewritten files and a formatter rewrite of `ProvidesCheckTest`; the merge holds 17 and no `ProvidesCheckTest` (that rewrite reached `main` with #1154).
- `KitRegistryStoreTest.race` finds a missing lock only by chance; `stale` is the certain one (info, leaf).
- Not shown by reading: test-first order, the failing runs at the base, the green runs, coverage, the integration profiles.

**Layer 2 verdict:** findings — 2 minor, 2 info

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| F2 | `K/KitVocabularyView.java:75-90`, `K/KitVocabularyStore.java:180` | operator technologies `u`, then `t` with parent `u`; a release compiles `t`; `u` gets the parent `t`; a later release, or a downgrade, no longer compiles `t` | both entries fit and form a parent cycle, so every read throws, and every change too, because it merges first | minor (re-read; needs a release that drops a technology) |
| F3 | `K/KitRegistryStore.java:161,271-279` | `changeStatus(id, refused)` on an item that replaces a shipped one | refused `replacement_invalid`; the replacement must be undone first. Documented and pinned by `replacingItemStaysValid` | minor (re-read) |
| F4 | `K/KitRegistryStore.java:110` | a technology is removed between the intake's label check and `add` | the item carries an unknown label; `add` knows only the registry's revision | minor (re-read) |
| F7 | `K/KitItemUsers.java` | a project switches the item on during its removal | the users check races; recorded in ADR `runtime-kit/002` | info (leaf) |
| F8 | `K/KitDocumentFile.java:121` | the directory sync fails after the rename | `remove` throws although the item is gone, so the credential key is not returned | info (leaf, not re-read below `storeFile.write`) |
| F9 | `K/KitGrammar.java` (`isHttpsUrl`) | an HTTPS address with a token in its query | it is persisted and shown; the lane's self-review left it, no specification forbids it | info (re-read) |

**No defect found, with evidence** (re-read in `K/KitDocumentFile.java:109-125`): the lock covers the whole read-modify-write, the revision is compared inside it, the new document is parsed back before it is written, and a corrupt document is never overwritten.

**Layer 3 not shown by reading:** behaviour under real concurrency or a failing file system, the native build of `pm-mcpd`.

**Layer 3 verdict:** findings — 3 minor, 3 info

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md Code Standards | `@NullMarked`, `Optional` as return only, `@Builder` from four components, `@UtilityClass` | conforms | `K/package-info.java:21` and the record and utility classes (leaf) |
| CLAUDE.md Code Standards | logging only through `RuntimeLogMessages` | conforms | the new classes log nothing |
| CLAUDE.md Code Standards | assertion messages 20-60 characters, generator data, no new hand-written double | conforms | 314 literal messages in the 12 new test classes, none out of range; EasyMock for `KitItemUsers` (leaf) |
| CLAUDE.md Dependency Rules | module dependencies, no connection | conforms | no POM change; only `LockKey` in `pm-core` |
| CLAUDE.md Git Workflow | commit trailer | deviates | omitted by a session instruction that forbids attribution lines; the lane says so |

## Metrics and Anomalies

- `total_tokens`, `model`, `effort`: `unknown` in the facts block, ignored by the standing rule of 2026-12-21 (the model stands in the message's text).
- First enqueue dropped: the queue's `quarkus-alignment` job got HTTP 429 from Maven Central; the second one merged.
- Two `AsciidocLinkCheckerTest` cases fail on this host under a German locale, in every build the daemon runs (it does not pass `LC_ALL` on). Also noted by PLAN-KIT-05 and PLAN-KIT-06.
- `.plan/temp/guard.log` does not exist, so nothing rests on the guard.
- The lane lists its own rule deviations (shell use, scratch files outside `.plan/temp/`, two pushes before the local gate ended; each enqueue came after gate and CI were green).

## Routing and Merge Behavior

- Review: CodeRabbit reviewed `a9c38d5d5`, three inline findings, all fixed; Sourcery refused on size (optional). Re-read on 2026-12-22 with `runbook_lane review-gate --pr-number 1163`: 0 threads, 0 body findings, `merge_allowed: true` — equal to the landing.
- Sonar re-read on 2026-12-22 over HTTP for the pull request: 0 open issues, quality gate `OK` — equal to the landing. (`sonar read_open_issues` answers `undecidable`, because the head branch is gone.)
- Halt-answer provenance: four operator questions in the landing's section 6, not re-verified here.
- Overlap at launch: none reported by the lane.

## Reconciliation Actions

- [x] row `status` → `shipped`; `pr`, `landing`, `plan_marshall_plan_id` stamped
- [x] six claim verdicts persisted on the spec
- [x] PLAN-KIT-11: three OBSERVED claims added (F1, F3, F4); no deliverable and no surface changed
- [x] `epic.md`, resume anchor and `queue-view.md` updated
- [x] inbox message archived, then `archive-plan` for the pair

## Follow-Ups

Routing applied: the `default` plan profile, Handling leftovers. No major, so nothing is staged.

- F1, F3, F4: inputs of PLAN-KIT-11, named in its spec.
- F2, F5, F6 to F10: stay in this record and in one Watch.
- Owed outside: the endpoints and the wiring of the stores (`plan-marshall-mcp`), the verbs and screens (`pm-mcp-clients`); both rows are in `doc/plans/owed-outside.adoc`.
