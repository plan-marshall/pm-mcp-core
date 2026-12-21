# Landing Analysis: PLAN-KIT-05 — The data of the kit's selection: `ecosystems`, the project `kit` and its default

epic: pm-mcp-core-kit
workstream: WS-03
pr: #1137 (https://github.com/plan-marshall/pm-mcp-core/pull/1137), merge commit `407e64e83c7357ed2694ae590566c68eb3d1fb71`

> Landing record for one shipped plan. Written by the `analyze` verb on 2026-12-21 after verifying the
> lane's claims against ground truth (the merge commit, the PR state through the CI abstraction, the review gate).
> Source: inbox message `rb-kit-05-kit-selection-data-001` (runbook lane, harness `opencode`, model
> `deepseek-v4.1-flash/high`, effort `high`, executor `0.1.2304`).

## Deliverable Fidelity vs Spec

PR #1137 reads `merged` through `ci pr view`, merge commit `407e64e83` (squash on `main`). The commit touches 29 files,
+1216 / -42, and no `pom.xml`. The lane's 291-file pre-commit rewrite was reverted before the merge and is in no file of
the diff.

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 `ecosystems` in the machine configuration | shipped-as-specified, with two weak tests and one unmet clause | schema member (`machine-config.schema.json`, `minItems: 1`, contains `general`), `MachineConfigurationCodec` (`Document` compact constructor adds `general` first, `normalizedEcosystems` validates grammar and duplicates before inserting it, `copyEcosystems` `:1279-1300` normalises on read and write); seven codec tests that can fail. The matched control of D1(b) ("a key the section does not name is still refused") is true of the schema only: the codec accepts and keeps an undeclared member, pinned by `MachineConfigurationSchemaParityTest.undeclaredTopLevelMemberIsAClosedDeviation` (`:265`). See L1-3, L2-2 |
| D2 `kit` in the local configuration | shipped-as-specified, one deviation recorded, one major gap | `local-config.schema.json` `kit` (`:61-94`), `ProjectKit` (232 lines, record with `@Builder`, immutable copies), `ConfigFileReader.projectKit` (`:244-251`, `Optional`, empty only when the file records no `kit`), `admits` delegating to the typed reader, eight refusing fixtures. D2(b) asks the *closed schema* to refuse the cross-member rules; JSON Schema cannot, so `ProjectKit.from` refuses them (ADR `core-config/016`). **The item-id grammar rejects the spec's own shipped-skill form: see L1-1 and L3-1** |
| D2(c) `kit` is no `project_defaults` member | shipped-as-specified | `kit` sits in the root properties of `local-config.schema.json`; `project_defaults` is a `$ref` to `$defs/settings` (`machine-config.schema.json:237-241`), which has no `kit`. The lane cited `:228-232`; the lines are `:237-241` |
| D3 default whitelist of a project without `kit` | **not built, cut at the verify-first** | the verify-first clause licensed the cut. `server-templates.json` holds `"records": []`; `DiscoveredModuleFacts` carries `buildSystems` and `facts`, no ecosystems or technologies. The Objective's third clause stays unmet; no deliverable of this epic builds it yet |
| Added, not a deliverable | added-unplanned (explained) | `ConfigFileReaderTest` (regression for the epic-scope domain check CodeRabbit found), fixtures `replacement-not-id.json` and `switched-off-and-replaced.json`, ADRs `core-config/016` and `runtime-config/012`, `core-config/015` count update (102 to 109), `EffectiveConfigKeys` +7 rows, both `ConfigFileKindPinTest` pins, `doc/plans/owed-outside.adoc`, `Traceability`, watch text |

`inbox landing-check` reported `surface_delta: unmeasured`; the figures above are measured from `git show --stat`. No file
of the diff lacks a deliverable or a stated reason.

## Three-Layer Analysis

The landing was read on three layers by one read-only leaf (`execution-context-level-3`, the `orchestrator.analyze`
surface), by reading only: no build, no test run, no write. The orchestrator re-read the points marked "re-read" at their
`file:line` at `407e64e83` (or its parent) before recording them.

- **Dispatch:** one read-only leaf for this landing — reason: reading merged code is the depth the Dispatch Decision Rule exists for, and the landing is a single full ship.
- **Verdict:** the leaf returned 27 findings: **2 major** (one spec defect seen from two layers), 10 minor, the rest info or not shown by reading. No blocker. The two majors are one issue, recorded once below as L1-1 / L3-1.

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence (file:line) |
|---------|-------|---------|----------|----------------------|
| L1-1 | the spec's id grammar for the kit whitelist | checked | refutes (**major**) | re-read: `identifiers/02-registry-stores-to-web.adoc:195` fixes the kit item id as `^[a-z][a-z0-9-]{1,47}$` and, in the same cell, names a shipped skill `shipped:<domain>/<name>`, which contains `:` and `/` and cannot match. `kits/04-levels-and-selection.adoc` and `store-schemas/08` `project-kit` put shipped ids exactly in `items`, `switched_off` and the `replacements` keys. No premise or Done-when of the spec caught it |
| L1-2 | D2(b) wording | checked | refutes (minor) | re-read: the Done-when asks the closed schema to refuse a replacement that names no item and a server entry for an item not switched on; JSON Schema 2020-12 cannot compare a name against another member's array, and this was foreseeable at spec time. ADR `core-config/016` records the deviation; the spec needs an amendment (schema refuses grammar, uniqueness, closedness; the typed reader refuses cross-member rules) |
| L1-3 | D1(b) matched control | checked | refutes (minor) | re-read: `MachineConfigurationSchemaParityTest.java:262-268` pins that the strict reader accepts and keeps an undeclared top-level member. The control is true of the schema, false of the codec, and meeting it would need a codec change PLAN-CL-74 also touches |
| L1-4 | D3 verify-first | checked | confirms (minor) | the cut is within the spec. A pure function over passed-in label sets was buildable (shipped labels are typed: `KitDeclaration`, `ShippedLabelsCheck`), so the cut rests on the weak dependency the spec itself named. Nothing tracks the re-stage in this repository: `doc/plans/README.adoc` marks the row `done` |
| — | claims 0-5, 8, 9 | checked | confirms | persisted `corroborated` (claim 4's cited lines `:910-922` had drifted to `:866`; claim 5's grammar holds for labels, not for the shipped item form) |
| — | claims 6, 7 | checked | refutes | persisted `contradicted`, `rescoped: yes`: the shipped items have no data at the head and module discovery carries no detections; the lane cut D3 |

**Layer 1 verdict:** findings — 4 (1 major, 3 minor); claims persisted — 10

### Layer 2 — Implemented

| Deliverable | Code trace | Test that can fail | Unexplained file / unborne claim | Verdict |
|-------------|------------|--------------------|---------------------------------|---------|
| D1(a)-(c) | schema member, codec `Document`, `normalizedEcosystems`, `copyEcosystems` | `ecosystemsRoundTrip`, `ecosystemsWriteAndAbsent`, `ecosystemsGeneralAlwaysStored`, `ecosystemsMissingGeneralReadAddsIt`, `ecosystemsNonArrayRefused`, `ecosystemsEntryNotIdRefused`, `ecosystemsDuplicateRefused` | none | checked, with gaps (L2-1, L2-2) |
| D2(a),(d) | `ProjectKit`, `ConfigFileReader.projectKit`, schema | `readsTypedKit`, `absentKitIsEmptyOptional`, `emptyWhitelistIsPresent`, `typedReaderRefusesUnknownMember`, `unknownKitMemberReportedAtPointer` | none | checked |
| D2(b) | schema patterns, `ProjectKit.from` rules | `refusingFixture` (eight fixtures) | none | checked, weak (L2-3) |
| D2(c) | no machine-config change | read of the spec and schema | none | checked |
| D3 | not built | none | the README row says `done` | cut, see L1-4 |
| Docs | developer guides, ADRs `core-config/016`, `runtime-config/012`, amended `015`, Traceability, owed-outside | documentation | none | checked, with a citation slip (L2-6) |

- L2-1 (minor): no test reads an on-disk empty array `[]` (the developer guide says it reads as `general`; `ecosystemsGeneralAlwaysStored` goes through `writeEcosystems(Set.of())`), and none calls `writeEcosystems` or `createEcosystems` with an invalid or duplicate set, so the `IllegalArgumentException` path of `normalizedEcosystems` is unpinned.
- L2-2 (minor): `MachineConfigurationSchemaParityTest.java:133` asserts `assertFalse(properties.containsKey("ecosystems_unlisted"))`, which can never fail; `ecosystemsMember` never checks `minItems: 1` and no test validates a document against the `ecosystems` node. `ProjectKitTest` shows a validator is usable from `pm-core` tests, so the lane's "no validator in `pm-runtime` test scope" did not force the structural-only control.
- L2-3 (minor): `ProjectKitTest.refusingFixture` asserts only `Status.INVALID` plus the schema verdict, not the finding code, pointer or reason; by reading each fixture isolates its rule today, so the eight tests fail for the intended reason, but a swap would go unnoticed.
- L2-4 (minor): `ProjectKitTest.java:54` registers the machine schema under `https://cuioss.de/planmarshall-mcp/...`; the schema `$id` and the `$ref` in `local-config.schema.json:56-58` use `plan-marshall-mcp` (re-read). The registered id never matches a `$ref`; the tests pass only because no kit document evaluates a `cleanup` ref. Latent test-helper defect.
- L2-5 (info): `ProjectKitTest` reads `../pm-runtime/src/main/resources/...` by relative path (`:52`), tying a `pm-core` test to a sibling module's source layout; no Maven edge is added. Recorded as a deviation from the dependency rules in the conformance table.
- L2-6 (minor): the guides and ADR `runtime-config/012` cite the label grammar as "Identifiers, The Label Vocabulary"; that section is in the Kits Specification (`kits/03`), Identifiers carries the row `id-kit-label`. Neither names the shipped-id gap.
- Not shown by reading: whether the `109 / 71` key-count assertions and `EffectiveConfigKeysSchemaParityTest` pass on the `kit.tools.*` and `kit.replacements.*` wildcard rows; the test-first order (the PR body's Test evidence carries it).

**Layer 2 verdict:** findings — 7 (4 minor, 3 info); not shown by reading — 2

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `ProjectKit.java:52` (`ITEM_ID_PATTERN`), `local-config.schema.json:61-94` | `kit.items: ["shipped:java/java-core"]`, or the same id in `switched_off`, or as a `replacements` key or value | the pattern is applied to every item id, so `ProjectKit.from`, `ConfigFileReader.admits` (`value_out_of_domain` at `/kit`) and the schema all refuse the form the specification names for a shipped skill. The project cannot hold a whitelist entry, a switch-off or a replacement of a shipped skill as the specification words it, and no test or ADR notes the shipped form. The same fact as L1-1, seen in the code | **major** (re-read) |
| L3-2 | `ProjectKit.java:201`, `:206-221` | `items` and `switched_off` both holding one id; a `replacements` key equal to its value or to an item in `items`; a `tools` server entry that names an item that is no server | accepted: the typed reader enforces the rules it lists, and these edges are open with no test. Not a defect against D2(b) | minor |
| L3-3 | `ProjectKit.java:52` | a schema pattern edit | the grammar constants are `public static` and no test ties them to the schema patterns (`membersMatchSchema` compares member names only), so the two copies can drift silently | minor |
| L3-4 | `MachineConfigurationCodec.java:1279-1300` | a file whose `ecosystems` member is invalid (`["general","Java"]`), then `writeEcosystems(..., Set.of("java"))` | `copyEcosystems` validates the existing member before it uses the replacement, so the write refuses `UNREADABLE`; the operator must repair the file by hand. Any other member's write also rewrites an existing `ecosystems` member normalised (adds `general`) without an ecosystems act | minor |
| L3-5 | `MachineConfigurationCodec.java:179`, `:496-512` | an invalid id or duplicate in the `Set` handed to `createEcosystems` or `writeEcosystems`; a `Document.builder()` call without `ecosystems` | an invalid set throws `IllegalArgumentException` while an invalid file member throws `StoreRefusal` (the guide and ADR document only the second form); the `Document` record validates nothing and its new required component makes a builder without `ecosystems` throw `NullPointerException` for any other caller | minor |
| L3-6 | `machine-config.schema.json:105` | a file with `ecosystems: []` or `["java"]` | schema-invalid yet read as `general` or `general`+`java`; ADR `runtime-config/012` states the tolerant read on purpose, but the on-disk file stays schema-invalid until a write normalises it. The ecosystem ids are free-form in the grammar although the specification calls the list closed (`KitDeclaration.ECOSYSTEMS` exists); the ADR declines closing it with a reason | minor |
| L3-7 | `ConfigFileReader.java:249` | a `PROJECT` or `WORKFLOW` reading, or an absent file | `projectKit` does not check `reading.kind()`: it answers empty for a reading that cannot carry a `kit`, and an absent file and an absent member give the same answer (both mean default) | info (re-read) |
| L3-8 | `ConfigFileReader.java:330-371` | the `admits` refactor | behaviour-preserving: null handling, `credential_key`, epic `parallelization_scope`, `ci_provider` and `github-code-scanning.tools` moved into `specialAdmits`; `kit` is checked first and only for `local-config.kit`, so `project.kit` and `workflow.kit` stay `unknown_config_key` | info |
| L3-9 | `MachineConfigurationCodec.java:1235` | the `transcribe` key | untouched in behaviour; the only textual overlap with PLAN-CL-74 is the extra positional `null` in each `Replacement` constructor call | info |
| L3-10 | the build | CI at the merge head, Sonar, coverage, `failOnWarning`, the key-count assertions, native build, the `ConfigFileKindPinTest` digests | cannot be seen by reading | not shown by reading |

**Layer 3 not shown by reading:** Sonar, CI at the merge head, coverage, the assertion-message scanner (the visible new messages are in range), the native build of `pm-mcpd`, and the pin digests.

**Layer 3 verdict:** findings — 10 (1 major, 5 minor, 3 info, 1 not shown by reading)

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md Code Standards | absence is `Optional`, `Optional` only as a return, `@Nullable` for absent parameters | conforms | `ConfigFileReader.projectKit` returns `Optional`; `ProjectKit` helpers take `@Nullable JsonNode` |
| CLAUDE.md Code Standards | a record of four or more components carries `@Builder` | conforms | `ProjectKit` (`:47`), `Document`, `Replacement` |
| CLAUDE.md Code Standards | assertion messages of 20 to 60 characters | conforms (scanner not run) | visible messages are 30 to 58 characters |
| CLAUDE.md Code Standards | generator test data, literals only where contract, no new hand-written double | conforms | `CoreGenerators.lowerCaseWords`; literals are grammar or wire contracts |
| CLAUDE.md Dependencies | no dependency or `pom.xml` change | conforms | no `pom.xml` in the 29-file diff |
| CLAUDE.md Dependency Rules | no module reads another beyond the allowed edges | deviates (minor) | `ProjectKitTest` reads `../pm-runtime/src/main/resources/...` (L2-5) |
| CLAUDE.md Module Documentation | developer guides and one ADR per design decision | conforms | `core-config.adoc`, `runtime-config.adoc`, ADRs `core-config/016` and `runtime-config/012`; citation slip L2-6 |
| R13 | schema changes keep `format_version` 1, pinned by an ADR-bound digest | conforms | both `ConfigFileKindPinTest` pins name the new ADRs; `format_version` const stays 1 |
| Identifiers `id-kit-item` (`02-registry-stores-to-web.adoc:195`) | kit item id grammar and the `shipped:<domain>/<name>` form | deviates | `ProjectKit.ITEM_ID_PATTERN` and both schema patterns reject the shipped form the cell names (L1-1; the spec is inconsistent, the code follows the pattern) |
| Identifiers `id-tool-name` (`01-general-rules-and-registry.adoc`) | tool name grammar `^[A-Za-z][A-Za-z0-9_.-]{0,63}$` | conforms | `ProjectKit.TOOL_NAME_PATTERN` and the schema use the same string |
| CLAUDE.md Build | `failOnWarning`, 80 percent coverage, Sonar, full verify | not shown by reading | needs a build run |

## Minors kept here (no deliverable)

Per the `default` plan profile (Handling leftovers), minors and infos stay in this record and are one Watch in `epic.md`:
L1-2 to L1-4, L2-1 to L2-6, L3-2 to L3-7. There is no blocker.

**One major, reported to the operator and not fixed inline:** L1-1 / L3-1. The spec's kit-item id grammar cannot admit the
shipped-skill form the same cell names, and the merged reader, the schema and the fixtures follow the pattern. Which side is
meant literally is a specification decision, and it comes before D3 is re-staged, because the default whitelist is made of
exactly those shipped ids. Candidate shapes (for the operator's word, nothing is staged): (a) correct the spec cell so the
grammar admits `shipped:<domain>/<name>` and widen `ProjectKit.ITEM_ID_PATTERN`, the three schema patterns and the fixtures to
it; or (b) correct the cell so a shipped skill's id is its plain name and the `shipped:` form is a display form only.

## Metrics and Anomalies

- Tokens: `unknown` (the harness measured none; an unobserved fact, not a zero)
- Duration: not supplied; the landing message is stamped 2026-12-21T12:12:59Z
- Anomalies: the plugin version is `unknown` (executor `0.1.2304`); the build server was `down` (`unreachable`), 25 builds ran in process; the 291-file pre-commit rewrite grew the PR to 319 files, both bots refused it, and the lane reverted the rewrite (`4514bec3b`) instead of committing it separately, so **it is still owed on `main`**; self-review round 1 ran after the PR was opened (the lane reports the ordering slip, round 2 was clean); `sourcery` refused for size and then for its monthly allowance (optional); CodeRabbit reviewed `4514bec3b` at 09:53:50Z; nine Sonar code smells on the first head were fixed in `d87ff2631`

## Routing and Merge Behavior

- Review: required reviewer `coderabbit` reviewed `4514bec3b` (3 inline comments, 3 review-body comments; all handled in `a7af3bb49` and `8d1f9bc6c`, one declined with a reason). Re-read on 2026-12-21 with `runbook_lane review-gate --pr-number 1137 --required-reviewer coderabbit`: `unresolved_review_threads` 0, `review_body_findings_total` 0, `merge_allowed: true`, `reason: all_handled` — equal to the landing.
- CI/merge: merged through the merge queue as `407e64e83`; the lane reports CI green at `2d936f332` (verify 22205 tests). Not re-read by this analysis.
- Halt-answer provenance: none (the landing records no operator question).
- Sonar: the landing reports `sonar_open_new_issues=0`, quality gate `ok`, 85.5% new-code coverage. **Not re-verified here.**
- Overlap at launch: the operator emitted this plan despite a weighted 2.0 to 4.0 overlap with PLAN-CL-98, CL-37 and CL-56 (the cross-check read the closure ledger, in which CL-37 and CL-98 were already merged). The lane reports no collision.

## Reconciliation Actions

- [x] row `status` → `shipped` — `orchestrator queue --transition PLAN-KIT-05 --status shipped`
- [x] row `pr` stamped — `1137`
- [x] row `landing` stamped — `landings/PLAN-KIT-05.md`
- [x] row `plan_marshall_plan_id` stamped — `rb-kit-05-kit-selection-data`
- [x] ten layer-1 verdicts persisted on the spec (`corpus set-verdict`, claims 0-5, 8, 9 `corroborated`; claims 6 and 7 `contradicted`, rescoped yes)
- [x] epic.md narrative reconciled (queue annotation, Open Defects for the incomplete landing and the shipped-id gap, Watch for the minors)
- [x] resume anchor updated in `resume_anchor.md`
- [x] `queue-view.md` regenerated and committed with the row change
- [x] inbox message archived, then `archive-plan` for the pair (the WS-03 charter moved with it: no live row left)

## Follow-Ups

Routing applied: the `default` plan profile (`standards/plan-profiles/default.md`), Handling leftovers. No follow-up
became a spec; none is staged without the operator's word.

- **L1-1 / L3-1 (major):** reported to the operator; needs the specification decision first.
- **D3 (the default whitelist):** owed and unbuilt. It re-stages after the shipped-id decision and once the shipped-item data and the detections exist; the epic's second decompose is the natural home.
- L1-2 to L1-4, L2-1 to L2-6, L3-2 to L3-7: stay in this record and in one Watch.
- The dropped 291-file pre-commit rewrite: owed as its own cleanup commit or plan, together with the 288-file one KIT-04 dropped (a gate rewrite outside a plan's scope goes in its own commit).
- The landing is incomplete (`total_tokens`, `plugin_version` unknown): an Open Defect in `epic.md`, recurring from KIT-01 to KIT-05.
- Owed outside, as the spec says: the onboarding's write of `kit` and `ecosystems`, the default units and call states (item 18), the machine onboarding's `ecosystems` aspect (all in `doc/plans/owed-outside.adoc`).
