# PLAN-CL-93 landing — catalogue mechanism and shipped records

epic: pm-mcp-core-closure
workstream: WS-01
pr: #991

PR #991, merge commit `42444d107` (squash, through the merge queue, 2026-12-16). Lane plan id: `rb-cl-93-catalogue-mechanism-and-shipped-records`.
Harness `opencode`, model `deepseek-v4.1-flash/high`, effort high, executor 0.1.2268. Five deliverables, all reported met; the lane first stopped
before merge (message revision 0: 21 threads, PR open), then handled the review findings and landed (revision 1). Self-review ended
`budget-exhausted`; Sourcery refused the PR (over 150,000 diff characters); CodeRabbit's last review covered `27254ac10`, the later head was covered by
the `review_complete_after_handling` exemption.

Analysis: one read-only level-3 leaf over the merged code (`git show 42444d107:<path>`, no build run), then the orchestrator re-read the points named
below at the merge commit. The leaf's 27 findings are not all recorded as checked: each point the orchestrator did not re-read is listed as an
unverified lead, and one finding was refuted by the re-read and dropped.

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 the one catalogue mechanism (`core.catalogue`) | shipped-modified | The package, `CatalogueLoaderTest` and `CatalogueNativeImageTest` exist (leaf, not re-read as a test run). `ConfigHash` and `EffectiveConfiguration.catalogues` are built and tested but no production code calls them; the watch guards of EXT-45 and EXT-47 were deleted without their tests (M2). |
| D2 review-bot records and reader | shipped-as-specified (library level) | `ReviewBotCatalogue` and `review-bots.json` exist; `ReviewBotCatalogue.require` has no production caller until PLAN-CL-54 (re-read). The removals of `no_new_commits_class` and `review.bot_registry` hold (leaf, schema read). |
| D3 providers become records | shipped-modified | `Provider` is a record read from `catalogues/providers.json`; `providers` keys are refused by the codec; `integrations` keys are checked only by `ProviderCatalogue.checkIntegrations`, which no production code calls (re-read). The lane's own residue and `owed-outside.adoc` record that wiring as owed: D3 is met by form for `providers` only (M1, M3). |
| D4 shipped profiles through the index | shipped-as-specified | `ShippedProfiles.read` reads `META-INF/pm-api/profiles.index` and lists no directory (leaf; `ShippedProfilesTest` covers it). |
| D5 `upstream_mcp` removed from the project's `local-config.json` | shipped-as-specified | Schema member, `EffectiveConfigKeys` and `CompiledDefaults` rows are gone from `pm-*/src/main` (leaf). |

Surface delta (declared `## Expected Surface` against `git diff 42444d107^1 42444d107`): 71 realized paths, 52 declared file entries, 29 realized and
never declared (the new classes `CatalogueAudit`, `CatalogueLevel`, `CatalogueRequest`, `CatalogueValidator`, `EffectiveRecord`, `ReviewBotCatalogue`,
`UnregisteredKindException`, `ProviderCatalogue`, the four ADRs, the new tests, `ConfigFileReader`, `MachineConfigurationStore`), 11 declared and not
touched (among them `doc/specification/domain-extensions/07-catalogues.adoc`, `store-schemas/12-machine-stores.adoc`, `doc/log-messages/pm-core.adoc`,
`ProviderVerification.java`, `MachineConfigurationCodecTest.java`). Against the other staged specs the footprint overlaps only the shared documents
(`doc/Traceability.adoc`, `doc/plans/README.adoc`, `doc/plans/owed-outside.adoc`) and, for PLAN-CL-02, `pm-core/doc/developer/core-profile.adoc`,
which that spec already declares. No unpredicted collision, so no declaration is corrected.

## Three-Layer Analysis

- **Dispatch:** one read-only level-3 leaf (`orchestrator.analyze` surface) — reason: a full ship over 71 files and 4,002 added lines, read on three layers.
- **Verdict:** layer 1 findings — 1 major, 2 minors, 2 not shown by reading; layer 2 findings — 2 majors, 7 minors; layer 3 findings — 1 major, 6 minors
  (one of the leaf's layer-3 points is unverified); 0 blockers.

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence |
|---------|-------|---------|----------|----------|
| L1-1 (major, re-read) | D3 asks that an `integrations` key naming no provider record be refused, but `local-config` is read in `pm-core` and the provider records live in `pm-runtime`, which `pm-core` must not depend on (CLAUDE.md dependency rules). The spec never says where the check lives, so D3's Done-when could not be met in full. | checked | refutes | spec D3 Done-when (`a key of providers or integrations that names no record refused with its finding`); `ConfigFileReader.java:252-255` holds only a provider-id pattern |
| L1-2 (minor, unverified) | The spec names `core.profile` for the sidecar to reuse; the type is `core.store.EnrolmentSidecar`. | not re-read | — | `EnrolmentSidecar.java:49` |
| L1-3 (minor, unverified) | D1 asks owner classes per member but the loader has no team level to apply them. | not re-read | — | `CatalogueDescriptor.java:39` |
| L1-4, L1-5 (info) | The `resource-config.json` form and the lock order against the machine-config lock are not settled by reading. | not_shown_by_reading | none | native build of `pm-mcpd` in plan-marshall-mcp |

**Layer 1 verdict:** findings — 1 major. The layer-1 claims are not persisted as corpus verdicts: the spec moves to `plans/archive/` in this reconciliation
and nothing reads the verdict field of an archived spec.

### Layer 2 — Implemented

| Deliverable | Finding | Verdict |
|-------------|---------|---------|
| D1 | **M2 (major, re-read)**: `PM-WATCH-EXT-45` and `PM-WATCH-EXT-47` were deleted from `doc/implementation-watch/domain-extensions.adoc` in the diff. The removed Guard of EXT-47 required an assertion that the implementations the shipped records name equal the registry's `ids()`, a parity test pinning each hand-written validator to its schema file, and the finding appearing in `catalogues[]`. A search of `pm-*/src/test` finds no such ids assertion for the catalogues (the only `ids()` test is `CodeAnalysisProviderRegistryTest`), and `catalogues[]` is never populated. The guard was removed without its coverage. | checked, refutes |
| D1 | `ConfigHash` has no production user outside its own class and `EffectiveConfiguration.catalogues` is populated by no production code: the digest-in-`config_hash` and the published view hold at library and test level only (re-read; minor, met by form). | checked, refutes |
| D2 | `ReviewBotCatalogue.require` has no production caller (re-read; info). The 65-character mention test does not isolate the length bound: `MENTION` (`ReviewBotCatalogue.java:72`) already caps the total at 64, so `MAX_MENTION_LENGTH` (`:73`, `:312`) is dead (re-read; minor). | checked |
| D3 | **M3 (major, re-read)**: the lane's "D3: met" line outruns the evidence: `checkIntegrations` (`ProviderCatalogue.java:227`) has no production caller. The audit record's `integration` is the `provider_id` has no test (leaf, minor, unverified). `ProviderListsParityTest.missingMemberIsReported` tests its own private helper (leaf, minor, unverified). | checked / unverified |
| D4, D5 | Confirmed by the leaf, not re-read; the `ShippedProfiles` Javadoc says an omitted resource "refuses the read" while code and test omit it silently (leaf, info, unverified). | not re-read |
| Narrative | "Fixed" Sonar issues: the diff also carries class-level `@SuppressWarnings` of `java:S3776`, `S1192`, `S3358`, `S1066`, `S7467` and `S6213` on `CatalogueLoader` (`:57`, re-read), and, per the leaf, on `ReviewBotCatalogue`, `ProviderCatalogue`, `Catalogue` and `CatalogueValidator` (unverified); the spec asked for a fix or a reasoned dismissal. The lane's "reuses `core.profile/EnrolmentSidecar`" names the wrong package and copies the verification from `ProfileLoader` (leaf, unverified). | checked / unverified |

**Dropped:** the leaf's claim that `PM-WATCH-STORE-66` was deleted is refuted by the re-read: the entry is still at `doc/implementation-watch/store-schemas.adoc:897`
at the merge commit. Its unbuilt clause (an edited file whose sidecar bytes no longer match has no test) is an unverified lead only.

**Layer 2 verdict:** findings — 2 majors (M2, M3).

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| **M4** (re-read) | `MachineConfigurationCodec.java:785-799` | a `machine-config.json` whose `providers` holds a key (for example `gitlab-work`) that names no effective record, because the record was later switched off (`CatalogueLoader.java:122-125` drops disabled records), removed, retired, or its file is refused as tampered | `providers()` throws `unreadable` on the first such key (`:795-798`): the whole document (`documents_mode`, `cleanup`, `plan_defaults`) cannot be read. The leaf adds that `write()` re-reads the old providers (`copyProviders :593`), so the store cannot rewrite them to repair it (unverified). CodeRabbit raised this in its summary body and it was not handled. | major |
| L3-2 (unverified) | `MachineConfigurationCodec.java:789-791` | the catalogue is loaded without taking `locks/catalogues.lock`; a writer between the level-file read and the sidecar read | a false `catalogue_tampered` and an audit security record per read | minor |
| L3-3 (re-read at `:122-125`) | `CatalogueLoader.java:122-125` | a switched-off record | `EffectiveRecord.enabled` is always `true`, so the published view cannot show a switched-off record, and the digest's `enabled` filter (`:373`) is dead | minor |
| L3-4 to L3-8 (unverified) | `CatalogueLoader.java:289`, `:157`; `ReviewBotCatalogue.java:349`; `local-config.schema.json:65`; `Provider.java:94` | a complete but invalid new key reported as `unknown_catalogue_record`; check-then-read size bound, no binding of the HMAC to catalogue name or level; regex members checked only as strings; `integrations.sonar = {variant:cli}` now accepted; `Provider.of` reads the shipped records only and re-parses per call | minor each | minor |

**Layer 3 not shown by reading:** the consumer outcome of an uncompilable or catastrophic regex member of a review-bot record (`BotRules`), and whether the native build prefers `resource-config.json` over `reachability-metadata.json`.

**Layer 3 verdict:** findings — 1 major (M4), reported to the operator in the same turn it was recorded; nothing is fixed inline and no spec is staged for it without the operator's word.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md § Code Standards | no generic `Exception`/`RuntimeException`/`Throwable` catch or throw | conforms (leaf) | specific catches in `CatalogueLoader` and the codec |
| CLAUDE.md § Code Standards | `@NullMarked` package-info, Optional returns | conforms (leaf) | `core/catalogue/package-info.java` |
| CLAUDE.md § Build Rules | warnings are fixed, not suppressed | deviates (re-read at `CatalogueLoader.java:57`) | class-level `@SuppressWarnings` of six Sonar rules |
| java-core | imports, not inline fully-qualified names | deviates (re-read: `ConfigFileReader.java:252`, `ProviderCatalogue.java:227`, `MachineConfigurationCodec.java:785-789`) | further sites listed by the leaf, unverified |
| CLAUDE.md § Code Standards | assertion messages of 20 to 60 characters | not_shown_by_reading | `CatalogueNativeImageTest` builds a dynamic message that can exceed 60 |
| CLAUDE.md § Dependency Rules | no new dependency; `pm-runtime` reads `pm-core`, never the reverse | conforms (leaf) | no `pom.xml` in the diffstat |
| CLAUDE.md § Module Documentation | developer guide, ADRs, README row in the same PR | conforms (leaf) | `core-catalogue.adoc`, four ADRs, `catalogues.adoc` |

## Minors kept here (no deliverable)

The layer-1 minors L1-2 and L1-3, the layer-2 minors (the dead `MAX_MENTION_LENGTH`, the unreproduced sidecar-bytes case, the unwired digest and
published view, the suppressions, the helper-only test, the audit-record test, the schema literals beside the constants) and the layer-3 minors
L3-2 to L3-8, each as listed above with its file and line, stay in this record under the default profile and are not separately chased.

## Metrics and Anomalies

- Tokens: `unknown` (the harness measured none); `plugin_version` `unknown`.
- Duration: lane start to merge about two hours (messages 10:19Z to 12:14Z).
- Anomalies: self-review `budget-exhausted`; the first message was a stop before merge and was amended to the landing; the build server was down and every build ran `in_process_fallback`; the lane used `cp`/`rm`/`mkdir` for base-evidence copies, recorded by it as rule deviations.

## Routing and Merge Behavior

- Review: CodeRabbit required, `quota_limited`; 21 threads at `110027e48`, all handled; `runbook_lane review-gate --pr-number 991` re-read at 12:39Z: `unresolved_review_threads: 0`, `review_body_findings_total: 0`, `merge_allowed: true`, equal to the landing's numbers, so there is no difference to classify. `review_body_findings_handled` is **not re-verified** (the lane's `finding:` lines were not read). CodeRabbit's summary-body observations (disabled provider blocking the machine-config read, provider-id binding, codec rollback, keyed against keyless store paths) were not raised as threads; the first of them is M4.
- CI/merge: `merge_state: merged` at the PR (`queue-state`: `pr_state: merged`, `merge_commit_sha: 42444d107…`); merge group run `49791824743` success per the lane. No conflict reported.
- Sonar: the landing says 0 open new-code issues and gate OK (81.2% coverage) at `18cba6ae1`. The read at 12:39Z is `undecidable` (`head_revision_unavailable`: the pull request is merged), with `analysis_revision` `18cba6ae1`, the revision the lane cites. The `0` is therefore the lane's claim at a revision the read confirms was analysed, **not re-verified** at the merge commit.

## Reconciliation Actions

- [x] row `status` → `shipped`
- [x] row `pr` stamped `#991`
- [x] row `landing` stamped `landings/PLAN-CL-93.md`
- [x] row `plan_marshall_plan_id` stamped `rb-cl-93-catalogue-mechanism-and-shipped-records`
- [x] epic.md: the stop-before-merge Watch retired, the layer-3 defect and the layer-1/2 majors recorded as Open Defects, the R09 watch recurrence noted
- [x] resume anchor updated; `queue-view.md` regenerated; message archived; pair archived

## Follow-Ups

Routing applied under the `default` profile (`standards/plan-profiles/default.md`, **Handling leftovers**): the layer-3 major M4 is reported to the operator and is
not staged; the layer-1 and layer-2 majors M1 to M3 are recorded as Open Defects with a proposed home each and are staged or folded only on the operator's word.

- **M4** (codec `providers()` makes `machine-config.json` unreadable): proposed home PLAN-CL-74 (it already rewrites `MachineConfigurationCodec`).
- **M2** (deleted watch guards EXT-45 and EXT-47 without their tests; digest and `catalogues[]` unwired): proposed home PLAN-CL-54 (the first consumer of the review-bot records), or a new shared leftover plan.
- **M1 and M3** (where the `integrations` check lives; `checkIntegrations` unwired): a specification question first (the check cannot live in `pm-core`); owed outside is already recorded in `doc/plans/owed-outside.adoc`.
- The kit's item 10 (`pm-mcp-core-kit`) rides on this mechanism; M2 and the unwired digest are what that epic reads first.
