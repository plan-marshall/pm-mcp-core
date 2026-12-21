# Landing Analysis: PLAN-KIT-04 — Qualification at the kit's intake and the envelope that closes on `tools[]`

epic: pm-mcp-core-kit
workstream: WS-02
pr: #1128 (https://github.com/plan-marshall/pm-mcp-core/pull/1128), merge commit `14a8ae7283958361e22d6d0eb1bb6777cc368b1d`

> Landing record for one shipped plan. Written by the `analyze` verb on 2026-12-21 after verifying the
> lane's claims against ground truth (the merge commit, the PR state through the CI abstraction, the
> reviews read, the lane's progress file). Source: inbox message `rb-kit-04-kit-model-work-001` (runbook lane,
> harness `opencode`, model `deepseek-v4.1-flash/high`, effort `high`, executor `0.1.2304`).

## Deliverable Fidelity vs Spec

PR #1128 reads `merged` through `ci pr view`, merge commit `14a8ae728` (squash on `main`, first parent
`e3ce8f650`). The commit touches 34 files, +1832 / -159, and no `pom.xml`. The lane's own branch was 306 files at one
point (a pre-commit rewrite of 288 files outside the change); it dropped that rewrite in `0fd791d86` so the bots
would accept the size, and the merged diff holds none of it.

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 `kit-labeller` exempt from qualification | shipped-as-specified | `RoleCatalog.KIT_LABELLER` (`:41`), `ModelCaller.skipsQualification` (`:134-136`) built from three constants, `resolver(String)` (`:122-124`) still picks the steward's resolver for `steward` alone; `ModelCallerTest` (`kitLabellerIsQueued`, controls for `screener` and a custom role, `kitLabellerUsesThePlanResolver`), `RoleTopicsTest.kitLabellerOwnTopicUnchanged` |
| D2 machine-scope qualification | shipped-as-specified, with one weak test | `ModelCaller.lookup` (`:126-128`) decides on `QueueTaskRecord.ScopeType.MACHINE`, the task's own scope, no caller flag; new `MachineQualification` (295 lines) reads `machine-config.json`, per-key fallback, absent file gives both defaults, an unreadable file or JSON is a `StoreRefusal` (`:129-165`, `:283-289`) that is not mapped to `role_unqualified`; `MachineQualificationTest` (430 lines). `RecordedQualification` is unchanged, as the matched control wants |
| D3 corpus topic `kit-item` | shipped-as-specified, with one behaviour beyond the spec | `Topic.KIT_ITEM` (wire name `kit-item`), `RoleTopics.of` (`:85-95`) gives it to a `zero_tool` role beside `own` and never alone, schema `:86` carries it, `format_version` untouched, codec generic over `Topic`; tests for required, level, margin, baseline, unknown topic refused, schema parity. See L3-1 |
| D4 envelope closes on a different `tools[]` | shipped-as-specified | `EnvelopePacker.canShareEnvelope` (`:198-200`) compares the sets by `equals`, the merge target reuses it, `sealEnvelope` carries the head's set (`:280`); `EnvelopePackerTest.SharedTools`; the lane also adapted `EnvelopeAllocator` (`:260`, `:274`) to pass the empty set and carry the envelope's set on relabel |
| Added, not a deliverable | added-unplanned (explained) | `ModelJob.java`, `ModelQueue.java` (`Enqueue` and `Close` now carry `QueueTaskRecord.Scope` instead of a nullable `scopeId`; needed for D2), `EnvelopeAllocator.java` (needed to compile after D4), `ConfigFileKindPinTest.java` (schema pin updated for the in-place schema change, R13), `generated-builder-refusal-exceptions.txt` (+3 lines, L2-3), `workflow-model.adoc`, and the spec edits in `01-roles-and-configuration.adoc` and `06-envelopes-questions-deadlines.adoc` |

Touched outside the declared Expected Surface: the files in the last row, plus `MachineQualification` and its test (the
spec declared them as hypotheses, "new, or a form inside `RecordedQualification`"), and ADRs `core-role/012` and
`workflow-model/004` (declared as new). `RecordedQualification.java` was declared and not touched. The staged spec
KIT-05 declares none of the undeclared files, so no declaration needs correcting. `inbox landing-check` reported
`surface_delta: unmeasured`; the figures are measured from `git show --stat` at the merge commit.

## Three-Layer Analysis

The landing was read on three layers by one read-only leaf (`execution-context-level-3`, the `orchestrator.analyze`
surface), by reading only: no build, no test run, no write. The orchestrator re-read the points marked "re-read" at
their `file:line` at `14a8ae728` (or its parent for layer 1) before recording them.

- **Dispatch:** one read-only leaf for this landing — reason: reading merged code is the depth the Dispatch Decision Rule exists for, and the landing is a single full ship.
- **Verdict:** layer 1 findings (3 minor, 9 info, 1 of the info not shown by reading); layer 2 findings (3 minor, 11 info, 2 of the info not shown by reading); layer 3 findings (2 minor, 4 info, 2 of the info not shown by reading). No blocker, no major. The leaf's header said 34 findings and 6 minors; its rows count 32 and 8 minors. This record uses the rows.

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence (file:line) |
|---------|-------|---------|----------|----------------------|
| L1-1 | claim 0 OBSERVED: `skipsQualification` exempts `judge` and `steward` only | checked | confirms (info) | `ModelCaller.java:120-122` at `e3ce8f650`; the merged form is `:134-136` (re-read). Persisted `corroborated` |
| L1-2 | claim 1 OBSERVED: `RecordedQualification` reads project settings, project set first, no machine form | checked | confirms (info) | `RecordedQualification.java:81`, `:93`; the class is unchanged by the diff. Persisted `corroborated` |
| L1-3 | claim 2 OBSERVED: `Topic` has `own` and `generic` | checked | confirms (info) | `Topic.java:25`, `:28` at the parent. Persisted `corroborated` |
| L1-4 | claim 3 OBSERVED: `kit-labeller` and `kit-item` occur nowhere in `src/main` | checked | confirms (info) | `git grep` at the parent over the four module groups returns nothing. Persisted `corroborated` |
| L1-5 | claim 4 OBSERVED: the packer closes on module, role or budget; `PlannedTaskSummary` has no `tools` | checked | confirms (info) | `EnvelopePacker.java:24`, `:72`, `canShareEnvelope` at the parent. Persisted `corroborated` |
| L1-6 | claim 5 OBSERVED: `project_defaults` references the local-config `settings` | checked | confirms (minor) | re-read: the member sits at `machine-config.schema.json:228-232`, not the cited `:197-201`; content holds, the cited lines were wrong at the parent too. Persisted `corroborated` |
| L1-7 | claim 6 OBSERVED: PLAN-CL-46's staged surface lists `EnvelopePacker.java` and no `tools` | not_shown_by_reading | none (info) | a ledger fact of the closure epic, not in this repository's tree; nothing persisted. CL-46 landed as #1125 and the lane merged it (`0bb77305d`), then adapted `EnvelopeAllocator` to it |
| L1-8 | claim 7 HYPOTHESIS: a machine-scope task is a `ModelJob` whose scope carries no project id | checked | refutes (minor) | re-read: `ModelJob` carried a nullable `scopeId` where `null` means the workspace scope, which belongs to a project; the machine scope needed `QueueTaskRecord.Scope` carried by `ModelJob` and `ModelQueue`, and `ScopeType.MACHINE` decides (`ModelCaller.java:126-127`). The expected surface omitted that change. Persisted `contradicted`, `rescoped: yes` (the lane refuted it at its own verify-first and rescoped) |
| L1-9 | claim 8 HYPOTHESIS: a corpus item names its prompt in a field `RoleTopics` can read | checked | confirms (info) | re-read: `ImportedItem.topic()` is read at `RoleTopics.java:160-161`; it is the item's directory, not a separate prompt member, and the judge topic precedent is the same. Persisted `corroborated` |
| L1-10 | claim 9 HYPOTHESIS: the record schema enumerates the topic names | checked | confirms (info) | `qualification-record.schema.json:86`, a closed object; `kit-item` added there. Persisted `corroborated` |
| L1-11 | claim 10 HYPOTHESIS: `PackedEnvelope` has no consumer outside `pm-workflow/src/main` that breaks | checked | confirms (info) | `EnvelopeAllocator.java:260`, `:274` is the only main consumer in this repository; the assembly in another repository was not readable |
| L1-12 | spec gap, not a spec claim | checked | confirms (minor) | the documented grading writes only the project set (`01-roles-and-configuration.adoc` line 322) while a machine-scope task reads the artifact set alone; nothing in this repository writes the record a machine task needs. The lane recorded it as owed outside (`owed-outside.adoc`, ADR `workflow-model/004`). The Done-whens D2(a)-(d) are unaffected. Names no claim: nothing persisted |
| — | the verify-first clause on PLAN-CL-46 | — | — | honoured: the lane merged CL-46's `EnvelopeAllocator` and found no `tools` source; D4 supplies the empty set |

**Layer 1 verdict:** findings — 12 (3 minor, 9 info); not shown by reading — 1 (claim 6)

### Layer 2 — Implemented

| Deliverable | Code trace | Test that can fail | Unexplained file / unborne claim | Verdict |
|-------------|------------|--------------------|---------------------------------|---------|
| D1(a)-(c) | `RoleCatalog.KIT_LABELLER`, `ModelCaller.skipsQualification`, `resolver` | `ModelCallerTest` (queued, controls for `screener` and a custom role, plan resolver), `RoleTopicsTest.kitLabellerOwnTopicUnchanged`, `RoleCatalogTest.namedRoles` | none | checked |
| D2(a),(b) | `ModelCaller.lookup`, `MachineQualification`, `ModelJob`/`ModelQueue` scope | `ModelCallerTest.MachineScope`, `ModelJobRecordsTest`, `ModelQueueRecordsTest` | `ModelJob`, `ModelQueue` outside the declared surface, necessary (L2-4) | checked |
| D2(a) "artifact set alone" | `MachineQualification` takes any `QualificationRecords` | `MachineQualificationTest.projectRecordIsNotSeen` hands the class no project store, so it cannot fail for this class; the enforcement is the assembly's wiring (L2-1) | none | checked, weak |
| D2(c) | `MachineQualification.settings` (`:129-156`) | per-key fallback, absent file, unreadable file and JSON, refused record, levels re-read at every call, required-member bounds, a configuration over 64 KiB, an unknown big integer | none | checked |
| D2(d) | `ModelCaller` (`:88-92`) | `unqualifiedMachineTaskCloses` | none | checked |
| D3(a),(b) | `Topic.KIT_ITEM`, `RoleTopics.of`, schema, `QualificationCheck` (unchanged, requires every topic the role holds), codec (generic) | `RoleTopicsTest`, `QualificationCheckTest` (required, level, margin, baseline, `kit-item` alone), `QualificationRecordCodecTest`, `QualificationSchemaParityTest` | none | checked |
| D3(c) | `RoleTopics` reads `item.topic()`; no loader change | `RoleTopicsTest` | none | checked |
| D4(a),(b) | `EnvelopePacker.canShareEnvelope`, `mergeTarget`, `sealEnvelope`, `Set.copyOf` in both records | `EnvelopePackerTest.SharedTools` | `EnvelopeAllocator` adapted, warranted by the plan and the CL-46 merge | checked |
| D4(c) set equality | `Set.equals` | the "other order" test builds `Set.of(a, b)` against `Set.of(b, a)`; `Set.of` iteration order does not follow insertion order, so an order-sensitive packer could still pass; no test pins that `tools` is unmodifiable (L2-2) | none | checked, weak |
| Docs | `core-role.adoc`, `workflow-envelope.adoc`, `workflow-model.adoc`, ADR `core-role/012`, ADR `workflow-model/004`, watch, traceability | documentation | neither ADR notes the `kit-item` exclusion in L3-1 | checked |

- L2-1 (minor): "the set of the artifact alone" is a wiring convention. `MachineQualification`'s constructor takes any `QualificationRecords`, so passing `QualificationRecords.firstOf(project, artifact)` would compile; `projectRecordIsNotSeen` (`MachineQualificationTest`) cannot fail for this class. The Done-when is met by what the class does with what it is given.
- L2-2 (minor): `EnvelopePackerTest.java:280-296` builds the two sets from `Set.of` in two argument orders; the iteration order of `Set.of` depends on the elements, so the test would pass for an order-sensitive comparison too. Set equality is structurally guaranteed by `Set.copyOf` and `Set.equals`. No test pins unmodifiability, for `tools` or `skillUris`; the Done-when's edge list does not ask for it.
- L2-3 (minor): `generated-builder-refusal-exceptions.txt` grows by `ModelJob`, `ModelQueue$Close` and `ModelQueue$Enqueue` (reason `validated`; re-read at `:29-31`). That is the list of records whose generated-builder test proves only refusal parity, so builder-equality coverage drops for three records and the list grows. It follows from the new `Scope` component; a generator for `QueueTaskRecord.Scope` would have avoided it. It is not the ADR-026 hand-written-double list.
- L2-4 (info): the out-of-surface edits are warranted: `ModelJob`/`ModelQueue` (necessary for D2, and a breaking public-record change the assembly must follow), `EnvelopeAllocator` (needed to compile after D4), `ConfigFileKindPinTest` (pin updated for the in-place schema change), `workflow-model.adoc` and the two spec edits. `PM-WATCH-DISP-57` is edited and stays open.
- L2-5 (not shown by reading): whether the assembly in `plan-marshall-mcp` builds against the new `ModelJob`/`ModelQueue` records; the new pin hash of `ConfigFileKindPinTest` cannot be recomputed by reading.
- Test-first order ("failing run `0231fc817`", and the others in the lane's report) cannot be established from a squashed diff and no run is allowed here: **not shown by reading**. The PR body's Test evidence section carries it, and the lane's progress file lists a failing run per deliverable.

**Layer 2 verdict:** findings — 14 (3 minor, 11 info); not shown by reading — 2 (L2-5 and the pin hash), plus the test-first order as above

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `RoleTopics.java:66`, `:91`, `:151` | a corpus item with `role = R` and `topic = kit-item` where `R` is a `read_only` or `writer` role | `of` and `items(OWN)` exclude `kit-item`-topic items from `own` (`:66`, `:151`), but `KIT_ITEM` is added only for `ZERO_TOOL` (`:91`), so such an item is in no topic and is never graded; if those are the role's only items the role loses `own` and cannot qualify. The spec and both ADRs say only that such a role never gets the topic; `nonZeroToolRoleDoesNotGetKitItem` covers only the case with an ordinary own item beside it | minor (re-read) |
| L3-2 | `MachineQualification.java:73-74`, `:150-152` | `machine-config.json` with `project_defaults.qualification.skip_roles: "x"` or `skip_decisions: 5`; an undeclared top-level member | the two skip members are accepted by name but never checked for type or content (`levelOf` runs only for the two level keys), and top-level unknown members are ignored although the root schema is closed; the local-config schema would refuse the first. The required-member bounds (`:184-188`) are hand-copied from `machine-config.schema.json` with no parity test, because `pm-workflow` cannot see `pm-runtime` (ADR `workflow-model/004` states the choice). A malformed value passes where ADR-019 wants a refusal; the effect is contained because the machine scope ignores the skip lists (`new QualificationSettings(level, gap, List.of(), false)`, `:155`) | minor (re-read) |
| L3-3 | `MachineQualification.java:283-285` | a very large `machine-config.json` | read whole by `StoreSnapshot.read` with no size bound; deliberate and documented (ADR `workflow-model/004`, test `largeConfigurationIsAccepted`); the file is machine-owned, nesting is bounded by Jackson's default depth, there is no TOCTOU (one read per call), and messages carry the path and the parser's message, no secret | info (re-read) |
| L3-4 | `ModelCallerTest.java:41` | the pre-commit gate's import order | `CoreGenerators` sits between `RoleCatalog` and `RoleClass`, out of order; cosmetic, and consistent with the lane having dropped a gate rewrite (see Metrics and Anomalies) | info |
| L3-5 | `MachineQualificationTest` | root not an object, content after the document, a duplicate member, `qualification` or `project_defaults` not an object, a decimal level such as `80.0`, an empty file | not individually pinned; only the refusals in `unreadableConfiguration` are listed | not shown by reading |
| L3-6 | the build | CI, Sonar, coverage figures, test-first order, runtime behaviour, the 288-file revert, the baseline of the `QualificationCheckTest` below-level scenario | cannot be seen by reading | not shown by reading |

**Layer 3 not shown by reading:** Sonar, CI at the merge head, coverage, the assertion-message scanner (the visible new messages are in range), the native build of `pm-mcpd`, and whether the assembly compiles against the changed records.

**Layer 3 verdict:** findings — 6 (2 minor, 4 info); not shown by reading — 2 (L3-5, L3-6)

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md Code Standards | a record of four or more components carries `@Builder` | conforms | `PlannedTaskSummary`, `PackedEnvelope`, `ModelJob`, `ModelQueue.Enqueue` and `Close` carry it |
| CLAUDE.md Code Standards | a class of static methods is `@UtilityClass` | conforms | no new static-only class; `MachineQualification` is an instance class implementing `QualificationLookup` |
| CLAUDE.md Code Standards | `@NullMarked`, `Optional` as return type only, no `@Nullable` return | conforms | `ModelJob`/`ModelQueue` drop the nullable `scopeId` for a non-null `Scope`; `MachineQualification.stored` and `read` return `Optional` |
| CLAUDE.md Code Standards | logging through `LogRecord` constants, documented in `doc/LogMessages.adoc` | conforms | the diff adds no logger and no log call |
| CLAUDE.md Code Standards | JUnit 5, EasyMock, no new hand-written double | conforms | `ModelCallerTest` uses `createMock`; `MachineQualificationTest` uses real stores through `GraderFixtures` |
| CLAUDE.md Code Standards | assertion messages of 20 to 60 characters | not shown by reading | the visible new messages are in range; the scanner test was not run |
| CLAUDE.md Code Standards | test data from `cui-test-generator`, literals only where they are the contract | conforms | generators throughout; the `kit-labeller` and wire-name literals carry contract comments; one `screener` literal in `skipsQualificationIsFalseForScreener` has none (trivial) |
| CLAUDE.md Dependencies | no dependency or plugin added, `pom.xml` not edited | conforms | no `pom.xml` in the 34-file `git show --stat` (re-read) |
| CLAUDE.md Dependency Rules | `pm-workflow` depends on `pm-core` alone, never `pm-runtime` | conforms | ADR `workflow-model/004` records the hand-parse of the machine configuration instead of using `pm-runtime`'s store |
| CLAUDE.md Code Standards | every package has `package-info.java` | conforms | no new package |
| CLAUDE.md Module Documentation | developer guides and one ADR per design decision | conforms | ADRs `core-role/012` and `workflow-model/004` exist and match the code; neither mentions L3-1 |
| CLAUDE.md Dependencies | pre-1.0, no compatibility shims | conforms | `scopeId` replaced in place, no overload kept |
| CLAUDE.md Code Standards | exceptions never carry secrets; file reads bounded | deviates (the bound only) | no secret in any message; `machine-config.json` is read unbounded, documented as deliberate (L3-3) |
| Spec Done-when 1(b) | `kit-labeller` is not given the steward's resolver | conforms | `ModelCaller.java:122-124` unchanged in effect; `kitLabellerUsesThePlanResolver` |
| Spec Done-when 3(c) | no loader change beyond reading the item field | conforms | `ImportedItem` untouched |

## Minors kept here (no deliverable)

Per the `default` plan profile (Handling leftovers), every minor and info stays in this record and none is chased:
L1-6, L1-8, L1-12, L2-1 to L2-3, L3-1, L3-2, and the infos. There is no major and no blocker, so no layer-3 defect
is reported to the operator as an urgent matter and no spec is staged. They are recorded as one Watch in `epic.md`.

Three of them are worth the operator's eye when the kit's intake plans are cut:

- **L3-1:** a `kit-item`-topic item of a role that is not `zero_tool` is graded nowhere; the role can lose `own`. A one-line rule decision (give the item back to `own`, or refuse it at load) plus a test.
- **L1-12:** no path in this repository writes the artifact-set record a machine-scope task needs. Owed to the assembly and recorded; until that exists a machine-scope task of a gated role always closes `role_unqualified`.
- **L2-4:** `ModelJob` and `ModelQueue` changed their public shape (`Scope` replaces a nullable `scopeId`). The assembly in `plan-marshall-mcp` must follow before it can build against the new `SNAPSHOT`; that is outside this repository and the landing records it as owed.

## Metrics and Anomalies

- Tokens: `unknown` (the harness measured none; an unobserved fact, not a zero)
- Duration: not supplied; the landing message is stamped 2026-12-21T04:47:52Z and the lane's first red run is `pm-workflow/maven-2026-12-20-184009.log`
- Anomalies: the plugin version is `unknown` (executor `0.1.2304`, lane `0.1.2304`); the build server was `down` (`unreachable`), so every routed build ran in process; the lane's branch reached 306 files after a pre-commit rewrite of 288 files outside the change, both bots refused the PR as too large, and the lane dropped the rewrite (`0fd791d86`) instead of committing it separately, so **the rewrite is still owed on `main`** and the next quality-gate run rewrites those files again (the leftover import order at `ModelCallerTest.java:41` is a trace of it); CodeRabbit refused on quota three times and was re-triggered after the 90-minute wait, the qualifying review arrived at 02:15Z; `sourcery` refused for size and then for quota until 2027-01-01 (optional); four base merges (`#1125`, `#1130`, `#1129`, one earlier) with conflicts resolved in the docs and in three unrelated files; a failing generated fixture (`QualificationCheckTest`) and an allocator NPE found and fixed on the branch; the lane reports one quality-gate invocation that hit its 651 s timeout and was re-run

## Routing and Merge Behavior

- Review: required reviewer `coderabbit` has formal reviews at 02:15Z (on `a74ba323a`), 03:28Z and 03:47Z, read on 2026-12-21 with `ci pr reviews --pr-number 1128` (9 reviews, `sourcery-ai` and the lane's own account among them). The lane records 0 unresolved threads, 0 body findings, `merge_allowed: true` (`all_handled`) at the final head `0d98de1f5`. Re-read on 2026-12-21 with `runbook_lane review-gate --pr-number 1128 --required-reviewer coderabbit` (notation `plan-marshall:runbook-lane:runbook_lane`; the verb is not under `ci pr`): `unresolved_review_threads` 0, `review_body_findings_total` 0, handled 0, `merge_allowed: true`, `reason: all_handled` — equal to the landing.
- CI/merge: merged through the merge queue as `14a8ae728`; the lane reports CI green at `0d98de1f5` (verify 22117 tests). Not re-read by this analysis.
- Halt-answer provenance: none (the landing records no operator question and no halt answer).
- Sonar: the landing reports `sonar_open_new_issues=0` and quality gate `ok`, and the lane's PR figures are 86.5% new-code coverage and 0.0% duplication. **Not re-verified here**: this analysis did not run the Sonar read.
- Overlap at launch: the operator emitted this plan despite a weighted 2.0 overlap with running PLAN-CL-64 (`RoleCatalog.java` rewrite/rewrite, two documents). CL-64 landed as `#1121` before this plan; the lane's conflicts were in the documents and unrelated files, and the landing reports no collision in `RoleCatalog.java`.

## Reconciliation Actions

- [x] row `status` → `shipped` — `orchestrator queue --transition PLAN-KIT-04 --status shipped`
- [x] row `pr` stamped — `1128`
- [x] row `landing` stamped — `landings/PLAN-KIT-04.md`
- [x] row `plan_marshall_plan_id` stamped — `rb-kit-04-kit-model-work`
- [x] ten layer-1 verdicts persisted on the spec (`corpus set-verdict`, claims 0-5 and 8-10 `corroborated`; claim 7 `contradicted` rescoped yes; claim 6 not persisted, not shown by reading)
- [x] epic.md narrative reconciled (queue annotations, Open Defect for the incomplete landing, Watch for the minors)
- [x] resume anchor updated in `resume_anchor.md`
- [x] `queue-view.md` regenerated and committed with the row change
- [x] inbox message archived, then `archive-plan` for the pair (the WS-02 charter moved with it: no live row left)

## Follow-Ups

Routing applied: the `default` plan profile (`standards/plan-profiles/default.md`), Handling leftovers. No follow-up
became a spec; none is staged without the operator's word.

- L3-1, L3-2, L1-12: stay in this record and in one Watch; the second decompose or a leftover plan starts from them.
- The dropped 288-file pre-commit rewrite: owed as its own cleanup commit or plan (a gate rewrite outside a plan's scope goes in its own commit); named in the Watch.
- All other minors and infos: stay in this record.
- The landing is incomplete (`total_tokens`, `plugin_version` unknown): an Open Defect in `epic.md`, recurring from KIT-01 to KIT-03.
- Owed outside, as the spec says: the `kit-intake.screen` route of `role_unqualified`, the role artifact `kit-labeller`, the server-fixed prompt `kit-item` and its corpus items, the machine-scope requalification workflow, and the assembly's adaptation to `ModelJob` and `ModelQueue` (all in `doc/plans/owed-outside.adoc`, `PM-WATCH-TOOL-28`).
- `PM-WATCH-DISP-90`: no producer of a task's `tools[]` exists; `EnvelopeAllocator.summary` must pass the task's selected tools when per-task selection lands (KIT-05 or later).
