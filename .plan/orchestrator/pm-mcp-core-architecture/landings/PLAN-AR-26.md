# Landing Analysis: PLAN-AR-26 — The catalogue records, second round (leftovers of PLAN-AR-22)

epic: pm-mcp-core-architecture
workstream: WS-04
pr: #1150 (merge `b94e9ae225f56c622d768d4eaee9bf180f1d63d9`, on `origin/main`, merged 2026-12-21T19:43:15Z, squash through the merge queue, its parent is `916b5fc7e` (#1138))

> Landing record for one shipped plan. Written by the `analyze` verb on 2026-12-21 from the inbox message `rb-ar-26-catalogue-records-second-leftovers-001.md` (a runbook-lane landing, stamped 2026-12-21T19:45:17Z, harness `opencode`, model `deepseek-v4.1-flash/high`, effort `high`, `total_tokens` and `plugin_version` `unknown`), after verifying each claim against git, the CI abstraction and the provider. A claim of the lane is a lead, never a fact.

## Deliverable Fidelity vs Spec

PR #1150 is `merged` at `b94e9ae22` (`gh pr view`: `MERGED`, `mergedAt 2026-12-21T19:43:15Z`; the local `main` head at the start of this analysis); 36 files, +763/-215: `pm-core` and `pm-runtime` production files (`ModuleDiscovery`, `DomainCatalog`, `DomainDescriptorValidator`, `ShippedLabelsCheck`, `BuildSystemRecordValidator`, `LanguageServerRecords`, `LanguageServerProposal`, `BuildLogParsers`, two `resource-config.json`), their tests, the ADRs, the guides, `doc/plans/README.adoc`, `doc/plans/owed-outside.adoc`, `doc/Traceability.adoc`, `doc/implementation-watch/domain-extensions.adoc`, and the deletion of `doc/plans/catalogue-records.adoc`. The lane reports `deliverables_done=5` of 5. `runbook_lane review-gate --pr-number 1150` reads `unresolved_review_threads 0`, `review_body_findings_total 0`, `merge_allowed true`, equal to the landing's numbers (re-read 2026-12-21).

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 The pyproject test-root check finds its record | shipped-as-specified: (a) built with a refuted premise (the fixture was already excluded, only the diagnostic changes; the lane says so), (b) Maven test plus a Gradle pin, (c) every record id of a family is searched, (d) the dead branch removed; one unrecorded behaviour change (L2-7) | `ModuleDiscovery.java:136-141,473,487,568-577`, `ModuleDiscoveryCatalogueTest.java:99,137` |
| D2 Ties of the closed id sets can fail | shipped-as-specified: the domain-verb tie reads the schema description, the canonical-verb tie reads the table `#canonical-build-verbs` of `job-runtime/02-…` by path, the reserved-id tie compares two literal sets and the catalogue; the arch-gate tie is removed and the guide says the set has one definition; the language-server tie is owed outside | `DomainDescriptorSchemaParityTest.java:187-218`, `BuildSystemRecordValidatorTest.java:131,168` |
| D3 Registration names what the code loads | shipped-modified: the four test-only schemas are removed and the guard derives its list by a scan; **three registrations (`config-project`, `config-workflow`, `local-config`) stay although no `src/main` class reads them, because the spec's premise listed two label sites as loads (L1-1, L2-1)**; the `pm-runtime` guard has an empty derived population (L2-3) | `resource-config.json:8-10`, `ConfigFileReader.java:79-88,118`, `CatalogueNativeImageTest.java:44,150-160` (both modules) |
| D4 The `enabled` flag honoured by every consumer | shipped-as-specified: `LanguageServerRecords` filters, `findIncludingDisabled` keeps the proposal's `Disabled`, the child of a disabled parent is switched off, a refused technology descriptor stays for later checks, the orphan check is by domain; four layer-3 minors in the new code (L3-1 to L3-4) | `LanguageServerRecords.java:87-151`, `DomainCatalog.java:53-80`, `ShippedLabelsCheck.java:146-165`, `DomainDescriptorValidator.java:485,526` |
| D5 Statements match the specification, files and index | shipped-as-specified: ADR core-domain/009, the two ADR citations, the `BuildLogParsers` Javadoc, the plan index (row done, no link, package file deleted, as Project Setup says), `PM-WATCH-EXT-47`, the owed-outside row, the guides, `AdrLinkTargetsTest` | `AdrLinkTargetsTest.java:31`, `BuildLogParsers.java:60-72`, `doc/plans/README.adoc:22` |

## Three-Layer Analysis

The landing was read on three layers — the spec, the deliverable trace and the merged code — by one read-only leaf (`execution-context-level-3`, resolved on the `orchestrator.analyze` surface), and the orchestrator re-read the points recorded below as `re-read` at their `file:line` at the merge commit (the working tree of the main checkout is that commit). The reading is **by reading, no build, no test run, no write**: what only a run could show is tagged `not shown by reading`, never left as clean.

- **Dispatch:** one read-only leaf per landing — reason: five deliverables with twenty-three lettered conditions over 36 files, each a claim about a test that can or cannot fail, and a scan-based guard. The spec and the lane's narrative reached the leaf in the prompt as data; it opened no `.plan/` path and fetched nothing. It wrote nothing.
- **Verdict:** layer 1 — 1 major, 4 minors; layer 2 — 1 major, 9 minors, 5 infos; layer 3 — 0 blocker, 0 major, 4 minors, 1 info. The leaf's summary line says "4 major"; its list holds three, and I graded one of them differently (the reviewer finding below).
- **Re-read by the orchestrator at the merge commit:** `ConfigFileReader.java:79-119` and every caller of `schemaResource()` in both `src` trees (only `CompiledDefaultsTest.java:103,105` and `ConfigFileReaderTest.java:237`), `CompiledDefaults.java:52-58`, `resource-config.json:1-22`, `DomainCatalog.java:50-80`, `ShippedLabelsCheck.java:140-165`, `DomainDescriptorValidator.java:480-490,520-530`, the `pm-runtime` guard `CatalogueNativeImageTest.java:55-62,122-132`, the `pm-core` guard `CatalogueNativeImageTest.java:42-46,150-160`, `BuildLogParsers.java:60-72` and every `testCounts()` caller in `pm-runtime/src/main`, the two further sentences of `runtime-job/015` and `runtime-job.adoc:300`, and the commit order `f47fdd4f9` → `cc4c84811` (`git merge-base --is-ancestor`, parents, `git diff --stat` of `src/main`). The remaining `checked` rows are the leaf's.

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence (file:line) |
|---------|-------|---------|----------|----------------------|
| L1-1 (major) | D3(a) lists `ConfigFileReader.java:79-87` and `CompiledDefaults.java:54-57` as classpath loads of `config-project`, `config-workflow` and `local-config`. They are not: `Kind.schemaResource()` is called by two tests only, and `CompiledDefaults.java:54-57` are owner-label constants. The premise was false, and the lane carried it into the registration | checked (re-read) | refutes | `ConfigFileReader.java:79-88,118`; `grep schemaResource()` over `pm-core/src` and `pm-runtime/src`: `CompiledDefaultsTest.java:103,105`, `ConfigFileReaderTest.java:237`; `CompiledDefaults.java:52-58` |
| L1-2 | D1(a) premise "a nested pyproject fixture below a member test root is discovered as a module" is false: the ancestor-descriptor rule already excluded it, only the diagnostic changes. The lane refuted it itself | checked | refutes | `ModuleDiscovery.java:487-495` (leaf); the lane's `progress.md` |
| L1-3 | D1(b) asks for a failing run for Maven and Gradle with operator records of other ids; the old lookup already took the family, so only a pin can exist. The lane labels it a pin; the spec did not say so | checked | refutes | the lane's narrative (D1(b)); `ModuleDiscoveryCatalogueTest` (leaf) |
| L1-4 | D5(d) says keep the link and the package file, against Project Setup (`project-setup.adoc:96,101`: a done row keeps no link, the package file is deleted). The lane followed Project Setup | checked | refutes | `doc/plans/README.adoc:22` (leaf) |
| L1-5 | The Expected Surface names `doc/implementation-watch/kits.adoc [append]`; D5(d) names `domain-extensions.adoc` and `PM-WATCH-EXT-47`. The lane edited only `domain-extensions.adoc` | checked | refutes | `doc/implementation-watch/domain-extensions.adoc:595` (leaf) |

**Layer 1 verdict:** findings — 1 major (L1-1), 4 minors (spec defects: premises or Done-when conditions the lane could not meet as written, each handled honestly by the lane).

### Layer 2 — Implemented

| Deliverable | Code trace | Test that can fail | Unexplained file / unborne claim | Verdict |
|-------------|------------|--------------------|---------------------------------|---------|
| D1(a), (c) | `ModuleDiscovery.idsForFamily` (`:136-141`) is empty-safe, enabled records only, catalogue order | `uvWorkspaceMemberTestRootExcludesNestedPyprojectFixture`, `everyRecordIdOfADiscoveryFamilyIsSearched` fail at the old head and pass after (leaf) | the change is unrecorded in the guides: a pyproject descriptor named by a reactor but below a member's test root used to be a module and now needs a naming reactor outside that root (L2-7) | checked |
| D1(b), (d) | the Gradle record test; the dead branch removed | the Gradle test passes at the head (a pin, labelled by the lane) | none | checked |
| D2(a), (b), (c) | the domain-verb tie reads the `domain_verbs` description of the schema; the canonical-verb tie reads the `#canonical-build-verbs` table of `job-runtime/02-confinement-and-environment.adoc`; the reserved-id tie compares `BUILD_SYSTEMS`, `RESERVED_IDS` and the catalogue | each names a second, independent side and fails when one side is edited alone; the schema tie scrapes prose with a hyphen-token regex (brittle, info); `RESERVED_IDS` was made public only for the test (info) | the arch-gate tie was removed with no replacement, as the spec allows if the guide says the set has one definition, and `core-domain.adoc` does | checked |
| D2(d) | `templateKeysAreReadInStableOrder` uses a twelve-key `HashMap`; `sameShortNameInTwoDomainsDoesNotCollide` is a pin | the lane's order "mutation-after" has no failing run id in the diff; the chance of a pass without the sort is about 1 in 12! (L2-6) | none | checked (mutation run not shown by reading) |
| D3(a), (b) | the guard scans the sources for quoted `*.schema.json` literals and resolves them against the resources (`CatalogueNativeImageTest.java:44,150-160`); a literal that resolves to no file is skipped, a name built by concatenation is not matched (L2-2); the population is `*.schema.json` literals plus `catalogues/*`, so other classpath loads (`DecisionCalibrationReader:104`, `LimitProperties:62`, `DefaultAssignment:119`, `ShippedProfiles:68`) are neither registered nor seen by the guard (not shown whether the assembly registers them) | `everyLoadedSchemaIsRegistered` fails if a registration is dropped; the negative control removes one include and proves the matcher reports it, not that the scan finds a site | **three registrations of files that only tests read** (`config-project`, `config-workflow`, `local-config`), which is the defect D3(a) removes for four other files (L2-1) | checked, one major |
| D3(c) | the `pm-runtime` guard reads the real listing and the stale-include test exists (`:65,:97`) | `loadedSchemas()` (`:126`) is empty because `pm-runtime/src/main` holds no schema literal, so `everyLoadedSchemaIsRegistered` (`:57`) passes with no non-empty assertion; its negative control hard-codes `provider-v1` and never calls the derivation (L2-3) | none | checked |
| D3(d) | the four test-only schemas removed; the native build owed outside, no statement about native behaviour | n/a | none | checked |
| D4(a), (d) | `LanguageServerRecords.find`, `records`, `ids` filter `enabled`; `parse` rejects a duplicate id over all records before the omission (`:87-90`); `findIncludingDisabled` (`:151`) keeps the proposal's `Disabled` | `disabledRecordIsOmittedFromAccessors` fails at the old head; the proposal test (`LanguageServerProposalTest` ~`:290`) covers `findIncludingDisabled`; `disabledRecordContributesNoDescriptorOrModule` is a pin whose display name does not say so (the narrative does) | the lane's correction of the PLAN-AR-22 evidence is in the narrative | checked |
| D4(b), (c), (e) | `DomainCatalog.of` drops the child of an omitted parent; `ShippedLabelsCheck` keeps a refused technology descriptor; `checkKitSkillsListed` is by domain | `childOfDisabledParentIsSwitchedOff` and `refusedTechnologyDescriptorStaysForLaterChecks` fail at the old head (leaf); `orphanKitSkillSharingAnotherDomainsShortNameRefused` fails at the old head but asserts the outcome and that the message contains `core`, not the reason `ORPHAN_KIT_SKILL` (L2-4); `duplicateIdWithDisabledParentIsRefused` has a garbled display name and pins what the old code already refused (L2-5) | none | checked |
| D5(a), (b), (e) | ADR core-domain/009 quotes the earlier wording as it stands at `e7d791691^`; the citations of `runtime-enrolment/008` and `runtime-job/034` name `02-confinement-and-environment.adoc`; the owed row's grep finds only `LanguageServerProposal.java` | `AdrLinkTargetsTest.everyAdrDocPathCitationResolves` would have caught the `04-` and `03-` citations; it matches one-line `doc/specification/….adoc` citations only and exempts `module-structure.adoc` by name | the two specification files are rightly untouched | checked |
| D5(c) | `BuildLogParsers.java:60-72` names `BuildLogParsers` and `ChangeLedgerRowStep` as branching on `ParsedBuild.testCounts()` (re-read: `ChangeLedgerRowStep.java:350,604`, `BuildLogParsers.java:220`) | n/a | the new Javadoc writes the two class names in markdown backticks where the file uses `{@code}` (L2-8) | checked |
| D5(d), (f) | the row, the deleted package file, `PM-WATCH-EXT-47`, the guides of `core.discovery`, `core.store`, `core.build` | n/a | the three guides document behaviour of earlier landings (`JobRecord`, `CoverageParsers`, `DiscoveryParsers` are untouched in this diff): a catch-up, not a change of this PR (info) | checked |

Unexplained by a deliverable: the row of ADR 035 (`doc/adr/035-…adoc:111`, `ModuleDiscovery.java:266` → `:263`), forced by D1's edit after `CatchAuditAdrTest` failed (info). Declared and untouched: `doc/implementation-watch/kits.adoc` (L1-5), `doc/specification/kits/01-items-and-registry.adoc` and `…/01-four-axis-architecture.adoc` (rightly: the operator's decision keeps the rewrite), ADRs `runtime-enrolment/008` and `runtime-job/034` are touched.

**Not borne out: a claim of the leaf, not recorded as a finding.** The leaf reads the two sentences "no production code branches on the result's `testCounts()` yet" of `runtime-job/015:53` and `runtime-job.adoc:300` as the false sentence the lane left. Re-read: those sentences are about the parse result, not `ParsedBuild`, and the callers I found (`ChangeLedgerRowStep.java:350,604`, `BuildLogParsers.java:220`) read `ParsedBuild.testCounts()`; whether any production code branches on the parse result's own `testCounts()` was not shown by reading, so the sentences stand as not shown.

**Process, from the lane's `progress.md` and `git` (re-read), corrected against the leaf.** Self-review (skill §5, the spec's First Instruction) was **not run**; the lane records it as a breach. The leaf adds a second deviation, that the required reviewer was not re-triggered after the last code commit (`cc4c84811`). That does not hold: `cc4c84811` is a merge of `origin/main` (parents `f47fdd4f9` and `916b5fc7e`) and the production changes between `f47fdd4f9` and it are `main`'s own (`WorkflowStatusCodec`, `policy-counter.schema.json`, `ScopeEvent*`); the last commit the lane wrote, `f47fdd4f9` (the S5778 fix), is the head CodeRabbit reviewed at 18:48:25Z, and the review-gate read after the merge agrees. So the reviewer read the final lane code; only the self-review is a deviation. The lane also records shell calls for file inspection, unrelated pre-commit rewrites it reverted, and a local full `verify` that was not green end to end (three `pm-workflow` `UnitPlacementTest` failures from `/var` against `/private/var`, an untouched module, and one timing flake that passed alone).

**Layer 2 verdict:** findings — 1 major (L2-1), 9 minors (L2-2 to L2-9 below, and the unrecorded D1 behaviour change), 5 infos; the rest traced.

| Finding | Claim | Severity |
|---------|-------|----------|
| L2-1 | `config-project`, `config-workflow` and `local-config` are registered (`resource-config.json:8-10`) though no `src/main` class loads them; the guide `core-catalogue.adoc:104` says the registration "names what its code loads", and the same paragraph counts `ConfigFileReader.Kind` identifiers and `CompiledDefaults` owner labels as loads. `Kind.schemaResource()` is public, so the assembly may call it: not shown by reading, and the lane stated no such reason | major (a false claim and a kept defect of the kind D3(a) removes) |
| L2-2 | the `pm-core` guard derives its list from quoted `*.schema.json` literals and skips a literal that resolves to no file; a name built by concatenation is invisible; its negative control proves the matcher, not the scan | minor |
| L2-3 | `pm-runtime`: the derived population is empty and nothing asserts it is not; the negative control hard-codes a name | minor |
| L2-4 | `orphanKitSkillSharingAnotherDomainsShortNameRefused` does not assert the reason | minor |
| L2-5 | `duplicateIdWithDisabledParentIsRefused`: a garbled display name, an unlabelled pin of old behaviour, and it does not cover a disabled and an enabled descriptor sharing an id (see L3-1) | minor |
| L2-6 | `templateKeysAreReadInStableOrder`: no mutation run visible in the diff | minor |
| L2-7 | the unrecorded behaviour change of D1(a) in `ModuleDiscovery` (a descriptor below a member's test root) | minor |
| L2-8 | `BuildLogParsers` Javadoc uses markdown backticks; `core-catalogue.adoc` statement and guard population (the four other classpath loads) | minor |
| L2-9 | test literals not labelled as contracts (`parent`, `child`, the `HashMap` keys), a deviation from CLAUDE.md § Code Standards (accepted, as in the earlier landings) | minor |

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `DomainCatalog.java:64,74` (re-read) | `[P disabled, P enabled, C additive_to P]` | the disabled descriptor's id goes into `omitted` although an enabled descriptor holds the same id (the duplicate check covers active ones only), so `C` is dropped silently while the enabled `P` is held; before the change `C` was kept. No test covers it | minor |
| L3-2 | `DomainDescriptorValidator.java:485-486` against `:526-527` (re-read) | two domains `A/x` and `B/x` both listed as optional skills | `checkOptionalSkillTechnologies` takes the technology of `kit.skills.<short name>` across domains, while `checkKitSkillsListed` now requires the descriptor's own domain prefix; the two rules disagree | minor |
| L3-3 | `ShippedLabelsCheck.java:146-158` (re-read of the structure; the order of the later checks is the leaf's) | a descriptor with an empty rule list and another refusal | the `technology_detection_rule` violation is added only after `validateKeepingDetectionRuleGap` succeeds, so another refusal hides it; the leaf reads the check order as masking it behind an orphan kit skill | minor |
| L3-4 | `ModuleDiscovery.java:568-577` (leaf) | an enabled pyproject-family record whose only glob is another file name | the id lookup uses the family, the fallback ancestor rule still keys on the literal `pyproject.toml`; no test | minor |
| L3-5 | `LanguageServerRecords.java:87-151` (leaf) | none | correct: duplicate ids rejected over all records before the omission, the accessors filter, `findIncludingDisabled` keeps `Disabled`; `ModuleDiscovery.idsForFamily` is empty-safe | info |

**Layer 3 not shown by reading:** whether the build is green (the lane's local gate was not green end to end; CI was, at `cc4c84811`); the assertion-message length of every new assertion beyond the leaf's count; whether the assembly registers the schemas the guard does not see; the order of `ShippedLabelsCheck`'s later checks (L3-3, the leaf's).

**Layer 3 verdict:** findings — 0 blocker, 0 major, 4 minors (L3-1 to L3-4), 1 info. Reported to the operator in the same turn, not fixed inline.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md § Code Standards | every assertion message 20 to 60 characters | conforms (the leaf's count) | the new assertions read; not re-counted |
| CLAUDE.md § Code Standards | no AAA phase comments; no new hand-written test double | conforms | no fake added, no phase comments |
| CLAUDE.md § Code Standards | test data from `cui-test-generator`; a literal only where it is the contract and the test says so | deviates (accepted) | `parent`, `child`, `HashMap` keys unlabelled (`DomainDescriptorValidatorTest.java:938-960`); generators only for display names |
| CLAUDE.md § Code Standards | absence returned as `Optional` | conforms | `findIncludingDisabled` returns `Optional<LanguageServerRecord>` |
| CLAUDE.md § Dependencies | no dependency or plugin added; `pom.xml` not edited | conforms | the diff lists no `pom.xml` |
| pm-dev-java:javadoc | `{@code}` for code references | deviates | `BuildLogParsers.java:67` uses markdown backticks |
| Spec, Expected Surface | touched files match the declared surface | deviates | declared and untouched: `doc/implementation-watch/kits.adoc`; touched and undeclared: `AdrLinkTargetsTest`, `DomainDescriptorValidatorTest`, `BuildSystemRecordValidatorTest`, `BuildLogParsers`, `LanguageServerProposal`, ADR 035 |
| Spec, First Instruction | self-review before the pull request | deviates | the lane's `progress.md` and the landing message: not run |
| Spec, First Instruction | re-trigger the required reviewer after the last code commit and wait for its review of that head | conforms | CodeRabbit reviewed `f47fdd4f9`, the last lane commit; the merge `cc4c84811` carries no lane code (re-read) |

## Findings placed (standing rule R22 point 1)

Under R22 point 1 a major, a false claim and a test that cannot fail are deliverable-grade; a minor and an info stay in this record. In this landing that is one item: L1-1 with L2-1 (the three config-schema registrations that nothing in `src/main` reads, and the guide statement that says the registration names what the code loads). No staged plan holds the catalogue registration (PLAN-AR-23 holds `core.build` baseline work), so R22 point 3b would put it in one specialised leftover plan of WS-04, or together with the four items of the PLAN-AR-24 landing in one plan. The default plan profile says no follow-up becomes a spec without the operator's word, and **staging is left to the operator** (see Follow-Ups).

| Finding | Class | Carrier |
|---------|-------|---------|
| L1-1 + L2-1 three config schemas registered for the native image that no `src/main` class loads, kept on a false spec premise; `core-catalogue.adoc:104` says the registration names what the code loads. The remedy is either to remove the three entries and exempt them in the guard with their reason, or to state in the owed-outside row that the assembly reads `Kind.schemaResource()` | major, false claim | none yet (proposed leftover plan) |

## Minors kept here (no deliverable)

Which severities stay in this record is the epic's plan profile's decision (`default`: "Minors and infos stay in the landing record and are not separately chased").

| Finding | Severity | File:line |
|---------|----------|-----------|
| L3-1 a disabled descriptor id masks an enabled one with the same id, dropping the child of the enabled parent | minor | `DomainCatalog.java:64,74` |
| L3-2 optional-skill technology resolved by short name across domains while the orphan check is by domain | minor | `DomainDescriptorValidator.java:485,526` |
| L3-3 a descriptor with an empty rule list and another refusal reports only the other | minor | `ShippedLabelsCheck.java:146-158` |
| L3-4 the pyproject ancestor fallback keys on the literal file name | minor | `ModuleDiscovery.java:568-577` |
| L2-2, L2-3 the guard scan is literal-only and the `pm-runtime` population is empty with no non-empty assertion | minor | `CatalogueNativeImageTest.java:44,150-160` (both modules) |
| L2-4, L2-5, L2-6 three tests: the reason not asserted, a garbled name and unlabelled pin, no mutation run visible | minor | `DomainDescriptorValidatorTest.java:921,938`, `BuildSystemRecordValidatorTest.java:131` |
| L2-7 the unrecorded behaviour change of the pyproject test-root lookup | minor | `ModuleDiscovery.java:473` |
| L2-8, L2-9 markdown backticks in a Javadoc; unlabelled test literals | minor | `BuildLogParsers.java:67`, `DomainDescriptorValidatorTest.java:938-960` |
| L1-2 to L1-5 spec defects: a refuted premise, a failing run that cannot exist for Maven and Gradle, a Done-when against Project Setup, a watch file named twice | minor | the spec's D1(a), D1(b), D5(d), Expected Surface |
| The `pm-core` guard's population omits `DecisionCalibrationReader:104`, `LimitProperties:62`, `DefaultAssignment:119`, `ShippedProfiles:68`; not shown whether the assembly registers them | minor | `pm-core/src/main` |
| ADR 035's row line moved by the D1 edit; three guides document earlier landings' behaviour; the schema-parity tie scrapes prose; `RESERVED_IDS` public for a test | info | as named |

## Metrics and Anomalies

- Tokens: `unknown` (the harness `opencode` measured none); `plugin_version` `unknown` (the runtime seam returned none). Both are covered by the operator's word of 2026-12-13, extended on 2026-12-20; no Open Defect. `model` is `deepseek-v4.1-flash/high` and `effort` is `high`, both carried this time; executor `0.1.2304`, lane `0.1.2304`, skew verdict `match`.
- Duration: the lane loaded its text on 2026-12-21, opened #1150 at about 16:24Z, waited for CodeRabbit's rate window (next window about 18:41Z), merged 19:43Z; the message is stamped 19:45Z.
- Anomalies: `quarkus-alignment` failed once on Maven Central HTTP 429 and was re-run green; local `verify` bounds were hit at 300 s, 816 s and 1800 s (three kills in `JobConfinementComposerTest`), the local coverage figure was not obtained; three unrelated `pm-workflow` files were rewritten by the pre-commit profile and reverted by hand; a `pm-runtime` build had to be re-run for ADR 035's row.

## Routing and Merge Behavior

- Review: CodeRabbit (required, `quota_limited`, `review_complete_after_handling`) reviewed `ee37df945` (4 inline threads, 4 additional comments, 1 architecture finding), was re-triggered on `bc6aed931` (rate-limited, waited) and reviewed `f47fdd4f9` at 18:48:25Z with no findings; every thread was replied to and resolved; one comment (generate the registration at build time) and the architecture finding (cross-record test-root ownership) were declined with a reason. Sourcery (optional) refused (monthly allowance exhausted). The review-gate re-read agrees (0 threads, 0 body findings, `merge_allowed true`).
- CI/merge: the lane reports CI green at `cc4c84811` (build jobs, integration tests, SonarCloud analysis); merged through the merge queue. `origin/main` was merged into the branch at `cc4c84811`; no conflict recorded. Surface collisions with sibling plans: none observed (the append-only owed-outside, watch and traceability files).
- Halt-answer provenance: none (no operator question was asked; the mailbox was `no_mailbox`).
- Sonar: the landing reads `sonar_open_new_issues 0`, quality gate `ok`, 95.7% new-code coverage at `cc4c84811` (`java:S6213` fixed in `bc6aed931`, `java:S5778` in `f47fdd4f9`); this analysis did not re-read it (the `sonarqube` MCP server failed to connect this session), so the figure stands as the lane's own and is **not re-verified**.

## Reconciliation Actions

- [x] row `status` → `shipped` — `orchestrator queue --transition PLAN-AR-26 --status shipped`
- [x] row `pr` stamped — `orchestrator queue --set-row PLAN-AR-26 --field pr --value 1150`
- [x] row `landing` stamped — `orchestrator queue --set-row PLAN-AR-26 --field landing --value landings/PLAN-AR-26.md`
- [x] row `plan_marshall_plan_id` stamped — `rb-ar-26-catalogue-records-second-leftovers`
- [x] epic.md narrative reconciled against the queue rows (the shipped list, the running and staged annotations, the PLAN-AR-22 findings entry and the residue-chain marker retired, a Decisions entry for this analysis, one Open Defect)
- [x] resume anchor updated in `resume_anchor.md`
- [x] `queue-view.md` regenerated and committed with the row change

## Follow-Ups

Routing applied under the `default` plan profile (`standards/plan-profiles/default.md`, Handling leftovers) and standing rule R22: a layer-3 defect is reported at once and never fixed inline; minors and infos stay in this record; nothing becomes a spec without the operator's word.

- **Layer-3 minors L3-1 to L3-4** reported to the operator in the same turn; staged only on the operator's word.
- **Deliverable-grade finding** (L1-1 with L2-1): R22 point 3b places it in one new specialised leftover plan (WS-04, or one plan with the four items of the PLAN-AR-24 landing); not staged, pending the operator's word. The remedy needs one decision of fact first: whether the assembly reads `Kind.schemaResource()`.
- **Owed outside (R24):** the native build of `pm-mcpd` against the registration, the `LanguageServerProposal` switch and the `DefaultTemplates` port change, carried by `doc/plans/owed-outside.adoc`.
- **Process:** the self-review was not run; recorded here and in `epic.md`, no further action.
