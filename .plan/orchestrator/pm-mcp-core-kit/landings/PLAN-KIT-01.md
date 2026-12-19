# Landing Analysis: PLAN-KIT-01 — The catalogue of local MCP server templates

epic: pm-mcp-core-kit
workstream: WS-01
pr: #1105 (https://github.com/plan-marshall/pm-mcp-core/pull/1105), merge commit `559669a8cb673e9a7ce7dad1c9078b18d6426f21`

> Landing record for one shipped plan. Written by the `analyze` verb on 2026-12-19 after verifying the
> lane's claims against ground truth (the merge commit, the PR state through the CI abstraction, the
> review gate). Source: inbox message `rb-kit-01-server-template-catalogue-001` (runbook lane,
> harness `opencode`, model `deepseek-v4.1-flash/high`, effort `high`, executor `0.1.2304`).

## Deliverable Fidelity vs Spec

PR #1105 reads `merged` through `ci pr view`, and its merge commit is `559669a8c` (squash on `main`). The diff
touches 32 files and no `pom.xml`.

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 record family `server-templates`: closed schema, validator, descriptor (release + machine only, every member sealed), shipped empty file, native-image entry | shipped-as-specified | `ServerTemplateCatalogue.java:104-110` (descriptor), `:222-236` (validate), `server-template-v1.schema.json`, `catalogues/server-templates.json` (`records: []`), `resource-config.json:5`, `CatalogueNativeImageTest` (config-text check) |
| D2 `TemplateRef` and `TemplateVerdict` | shipped-as-specified | `TemplateRef.java:49-66` (no `@`, two `@`, empty side, each naming which), `TemplateVerdict.java:84-110` (`current` / `update_available` / `template_unknown`, `catalogue_unreadable` its own result, version compared by `equals`) |
| Added, not a deliverable | added-unplanned (explained) | `CatalogueLoader` + `CatalogueDescriptor.refuseDuplicateKeys` carry the "duplicate `template_id`" clause of D1(a); `TemplateVerdictTest` carries D2(b),(c); `ConfigFileKindPinTest` pins the schema; `07-catalogues.adoc` and `domain-extensions.adoc` move `server-templates` from `pm-runtime` to `pm-core` |

Touched outside the declared Expected Surface (7 files): `CatalogueLoader.java`, `CatalogueDescriptor.java`,
`CatalogueLoaderTest.java`, `ConfigFileKindPinTest.java`, `TemplateVerdictTest.java`,
`doc/specification/domain-extensions/07-catalogues.adoc`, `doc/specification/domain-extensions.adoc`. The spec's
`## Expected Surface` named none of them, which under-declared the duplicate-key clause (see L1-1). No other
staged spec of this epic declares any of the seven, so no declaration needs correcting. The `surface_delta` of
`inbox landing-check` was `unmeasured` (the landing supplied neither side); the figure above is measured from
`git show --stat` at the merge commit.

## Three-Layer Analysis

The landing was read on three layers by one read-only leaf (`execution-context-level-3`, the
`orchestrator.analyze` surface), by reading only: no build, no test run, no write. The orchestrator re-read the
points marked "re-read" below at their `file:line` at `559669a8c` before recording them. Points it did not
re-read are the leaf's `checked` findings on test and trace lines, recorded here as the leaf's reading.

- **Dispatch:** one read-only leaf for this landing — reason: reading merged code is the depth the Dispatch Decision Rule exists for, and the landing is a single full ship.
- **Verdict:** layer 1 findings (2 minor); layer 2 findings (1 minor); layer 3 findings (5 minor, 3 info). No blocker, no major.

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence (file:line) |
|---------|-------|---------|----------|----------------------|
| L1-0..6 | the seven `## Claim Labels` claims (4 OBSERVED, 3 HYPOTHESIS) | checked | confirms | persisted as `corroborated` on claims 0-6 of the spec; re-read: `ConfigHash` callers grep (none), `ServerTemplateCatalogue.java:24-27`, `TemplateVerdict.java:84` |
| L1-1 | D1(a) says "the validator refuses a duplicate `template_id`" | checked | refutes | `07-catalogues.adoc:276`; a `CatalogueValidator` is a function of one record, so the refusal lives in `CatalogueLoader.java:265`, which the Expected Surface did not list |
| L1-2 | D1(b) matched control says a valid machine record replaces the release record "as a whole" | checked | refutes | the table says merge mode `patch` (`07-catalogues.adoc:279`) and the descriptor sets `PATCH` (`ServerTemplateCatalogue.java:107`); the landing implements `patch` |

Claim 6 holds only on the caller side: `TemplateVerdict.evaluate` takes the recorded pin as a `String`, but no kit
intake exists yet, so that the registry will write the same pin form (`CatalogueLoader.digest`, lowercase hex
without an algorithm prefix) is not shown. The second `decompose` of this epic takes that up.

L1-1 and L1-2 are not `## Claim Labels` claims, so no corpus verdict is persisted for them; the spec is archived
with this landing.

**Layer 1 verdict:** findings — 2 (minor)

### Layer 2 — Implemented

| Deliverable | Code trace | Test that can fail | Unexplained file / unborne claim | Verdict |
|-------------|------------|--------------------|---------------------------------|---------|
| D1(a) | `ServerTemplateCatalogue.java:222` | `ServerTemplateCatalogueTest` `refusingFixtures()` (`:182-190`), `duplicateTemplateIdIsRefused` (`:193`) | none | checked |
| D1(b) | `ServerTemplateCatalogue.java:104-110` | `ServerTemplateCatalogueTest:155-180`, `:215`, `:254`, `:272` | none | checked |
| D1(c) | `resource-config.json:5`, `server-templates.json` | `CatalogueNativeImageTest` (`serverTemplateCatalogueIsRegistered`, `everyIncludeNamesAShippedCatalogue`) | the check reads config text; it is not a native build | checked |
| D2(a) | `TemplateRef.java:49-66` | `TemplateRefTest` | none | checked |
| D2(b),(c) | `TemplateVerdict.java:84-110` | `TemplateVerdictTest` (empty catalogue, machine switch-off, two versions, higher and lower, pin-only difference, loader refusal) | none | checked |

- The narrative's claim that duplicate refusal is scoped to `CatalogueDescriptor.refuseDuplicateKeys` and leaves
  `ProviderCatalogue` and `ReviewBotCatalogue` unchanged is borne out (re-read: the only setter in production is
  `ServerTemplateCatalogue.java:108`, and the check at `CatalogueLoader.java:265` is short-circuited when it is
  false). "Unchanged" is by reading only: no test pins the flag at `false`.
- "Test-first, failing runs `5c2bfb76d` and `ccb0bf711`" cannot be established from a squashed diff and no run is
  allowed here: **not shown by reading**. The PR body's Test evidence section is where a later reader checks it.
- One edit is named neither by the narrative nor by a deliverable: the `egress_hosts` wording change in
  `07-catalogues.adoc` ("host:port destinations the server is intended to reach").

**Layer 2 verdict:** findings — 1 (minor: the undeclared surface above); not shown by reading — 1 (test-first order)

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `TemplateVerdict.java:90`, `CatalogueLoader.java:260-264` | a kit item naming a `template_id` that sits in the release `retired[]`, or a refusal of an unrelated key or of a project-level file | any refused finding makes an absent template `catalogue_unreadable` instead of `template_unknown`; latent, since the shipped `retired` is empty; no test covers it | minor (re-read) |
| L3-2 | `ServerTemplateCatalogue.java:74`, `:77`, `:232-235` | a record missing two or more required members | `REQUIRED` and `PACKAGE_REQUIRED` are `Set.of`, whose iteration order varies per JVM run, so the finding names a different member from run to run; still refused, no safety effect | minor (re-read) |
| L3-3 | `ServerTemplateCatalogueTest.java:215` | the matched control "replaces the release record as a whole" | `valid-executable.json` and `valid-package.json` carry the same member set, so the test passes for REPLACE and PATCH alike and cannot show the divergence of L1-2 | minor (re-read) |
| L3-4 | `CatalogueLoaderTest.java:378` | duplicate-key coverage | only a machine-level file with the flag on is tested; the release-level path (`CatalogueLoader.java:145-151`), the flag-false path and the same key at two levels are untested | minor |
| L3-5 | `TemplateVerdictTest.java:48-49`, `ServerTemplateCatalogueTest.java:72`, `:118-119` | CLAUDE.md "test data come from `cui-test-generator`" | `sample-server`, `1.0.0`, `2.0.0`, the digests and `RECORDED_PIN` are hard-coded and not marked as contract (re-read: lines 48-49, 72, 118-119) | minor |
| L3-6 | `ServerTemplateCatalogue.java:144-148` | a malformed shipped file whose `retired` is not an array | the member is dropped silently; unknown top-level members are ignored; the shipped file is under build control | info (re-read) |
| L3-7 | `ServerTemplateCatalogueTest.java:505` | schema/validator parity | the `package.version` pattern, the package-name pattern, the `$defs` tools pattern and the `allOf` rule are not pinned, so drift there would not fail a test | info |
| L3-8 | `TemplateRef.java:33`, `:36`, `:53-64` | any unvalidated input text | the exceptions echo the whole text, so control characters or a very long input reach whoever logs the message; no `LogRecord` is involved | info (re-read) |

**Layer 3 not shown by reading:** the validator accepts tools for the role class `zero_tool` and does not check
"telemetry switched off" in `argv`; the spec states neither rule, so this is a gap in meaning, not a defect. The
`env` allowlist has no denylist (`LD_PRELOAD` and the like pass); every member is operator-only and sealed. What
only a run could show — the native-image build, the assertion-message scanner, the full verify — is not claimed.

**Layer 3 verdict:** findings — 8 (5 minor, 3 info); not shown by reading — 1

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md Code Standards | `@NullMarked` `package-info.java` in every production package | conforms | no new package; the `catalogue` package already carries it |
| CLAUDE.md Code Standards | absence as `Optional`; `Optional` only as a return type | conforms | `ServerTemplate.java:76`, `:162-176` |
| CLAUDE.md Code Standards | record of four or more components carries `@Builder`; static-only class is `@UtilityClass` | conforms | `ServerTemplate`, `PackagePin`, `TemplateVerdict` carry `@Builder`; `ServerTemplateCatalogue` is `@UtilityClass` |
| CLAUDE.md Code Standards | logging only through the module holder | conforms | no logging and no `LogRecord` added; `doc/log-messages/pm-core.adoc` untouched |
| CLAUDE.md Dependency Rules | `pm-core` depends on `pm-api` alone among the modules; no new dependency | conforms | `pom.xml` is not in the stat (re-read: count 0) |
| CLAUDE.md Dependency Rules | no model-facing content in a JAR | conforms | the added resources are the catalogue and the schema |
| CLAUDE.md Code Standards | JUnit 5 only, no Mockito, no hand-written fake | conforms | `@TempDir`, a method-reference sink and fixtures |
| CLAUDE.md Code Standards | assertion messages of 20 to 60 characters | conforms | read in the three new classes; the scanner test was not run |
| CLAUDE.md Code Standards | test data from `cui-test-generator`; a literal only where it is the contract | deviates | L3-5 |
| CLAUDE.md Build Rules | native-image metadata travels with its module; verified by the `pm-mcpd` native build | conforms | the entry is added; the native build is owed outside and not run |

## Minors kept here (no deliverable)

Per the `default` plan profile (Handling leftovers) every minor and info stays in this record and none is
chased. They are L3-1 to L3-8 above and the two layer-1 findings L1-1 and L1-2. L3-1 and L3-3 are the two the
second `decompose` and PLAN-KIT-02 should read before relying on the verdict or on "replaces as a whole".

## Metrics and Anomalies

- Tokens: `unknown` (the harness measured none; an unobserved fact, not a zero)
- Duration: not supplied; the run's pushed heads span roughly 18:21Z to 21:22Z on 2026-12-19
- Anomalies: the plugin version is `unknown` (executor `0.1.2304`, lane `0.1.2304`); the build server was `down` (`unreachable`), so every routed build ran in process; one unrelated allocation flake (`BuildLogBoundsTest`) passed on rerun; one transient Maven Central 429 on `quarkus-alignment`; two pre-existing `AsciidocLinkCheckerTest` cases fail locally under a German locale; the run used one `ls` and four `sha256sum` reads where the file tools were required (no guard installed on this harness)

## Routing and Merge Behavior

- Review: required reviewer `coderabbit` reviewed `c77fcedcf` and `3c36282fe`; its inline threads are resolved. Optional `sourcery` was refused twice (monthly quota, reset 2027-01-01) and does not gate. Re-read on 2026-12-19 after the merge with `runbook_lane review-gate --pr-number 1105`: `unresolved_review_threads` 0, `review_body_findings_total` 0, `review_body_findings_handled` 0 (handled-complete true), `merge_allowed: true` — all three equal the landing's numbers. `review_body_findings_handled` was not re-verified against a disposition record.
- CI/merge: merged through the merge queue as `559669a8c`; CI green at the merge head `6116ea35a` (run 50538851617) per the landing. Not re-read by this analysis.
- Halt-answer provenance: none (the landing records no operator question and no halt answer).
- Sonar: the landing reports `sonar_open_new_issues=0`, quality gate `ok`, new-code coverage 91.3%. **Not re-verified here**: this analysis did not run the Sonar read.
- Overlap at launch: the operator accepted a weighted 2.5 overlap with PLAN-CL-31 (docs). No collision is reported by the landing.

## Reconciliation Actions

- [x] row `status` → `shipped` — `orchestrator queue --transition PLAN-KIT-01 --status shipped`
- [x] row `pr` stamped — `1105`
- [x] row `landing` stamped — `landings/PLAN-KIT-01.md`
- [x] row `plan_marshall_plan_id` stamped — `rb-kit-01-server-template-catalogue`
- [x] seven layer-1 verdicts persisted on the spec (`corpus set-verdict`, claims 0-6, `corroborated`)
- [x] epic.md narrative reconciled (queue annotations, Open Defect for the incomplete landing, Watch for the layer-3 minors)
- [x] resume anchor updated in `resume_anchor.md`
- [x] `queue-view.md` regenerated and committed with the row change
- [x] inbox message archived, then `archive-plan` for the pair

## Follow-Ups

Routing applied: the `default` plan profile (`standards/plan-profiles/default.md`), Handling leftovers. No
follow-up became a spec; none is staged without the operator's word.

- L3-1 to L3-8, L1-1, L1-2: stay in this record (minors and infos). Recorded as one Watch in `epic.md` so the
  second `decompose` and PLAN-KIT-02 read them.
- The landing is incomplete (`total_tokens`, `plugin_version` unknown): recorded as an Open Defect in `epic.md`.
- Owed outside, as the spec says: the registration of the catalogue digest in `config_hash` and
  `EffectiveConfiguration.catalogues` (closure Open Defect M2) and the assembly's shipped-record build test and the
  native-image registration in `pm-mcpd` (`plan-marshall/plan-marshall-mcp`), both already in
  `doc/plans/owed-outside.adoc`.
- `server-templates` now lives in `pm-core` (ADR `core-catalogue/004`). PLAN-KIT-02 reads the record from there;
  its spec still names `pm-runtime` for the pool process only, which is unchanged.
