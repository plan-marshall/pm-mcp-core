envelope_version=1
sender_type=plan
sender_id=rb-kit-01-server-template-catalogue
epic=pm-mcp-core-kit
kind=landing
created=2026-12-19T21:22:02Z

```landing-facts
schema=landing-facts/1
plan_id=rb-kit-01-server-template-catalogue
epic=pm-mcp-core-kit
pr=#1105
merge_state=merged
cleanup_owed=false
deliverables_total=2
deliverables_done=2
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2304
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

guard: none on this harness (unenforced)

## 1. Deliverables

- **D1 — record family `server-templates`**
  - (a) **met** — `ServerTemplateCatalogueTest` — `order: test-first` — failing run `5c2bfb76d`, output `maven-2026-12-19-182147.log` — commit `f7c0143df` (refined `4f83298b6`, `c77fcedcf`, `b5cc7301b`, `a556a9211`, `3c36282fe`, `d34246d72`).
  - (b) **met** — `ServerTemplateCatalogueTest` — `order: test-first` — failing run `5c2bfb76d`, output `maven-2026-12-19-182147.log` — commit `f7c0143df` (refined as above).
  - (c) **met** — `ServerTemplateCatalogueTest`, `CatalogueNativeImageTest` — `order: test-first` — failing run `5c2bfb76d`, output `maven-2026-12-19-182147.log` — commit `f7c0143df` (refined as above).
- **D2 — kit item reference and verdict**
  - (a) **met** — `TemplateRefTest` — `order: test-first` — failing run `ccb0bf711`, output `maven-2026-12-19-183107.log` — commit `75e091a91` (refined `4f83298b6`, `b5cc7301b`, `a556a9211`).
  - (b) **met** — `TemplateVerdictTest` — `order: test-first` — failing run `ccb0bf711`, output `maven-2026-12-19-183107.log` — commit `75e091a91` (refined `4f83298b6`, `b5cc7301b`, `a556a9211`).
  - (c) **met** — `TemplateVerdictTest` — `order: test-first` — failing run `ccb0bf711`, output `maven-2026-12-19-183107.log` — commit `75e091a91` (refined `4f83298b6`, `b5cc7301b`, `a556a9211`).
- The PR body's **Test evidence** section is the place a later reader checks these orders once the branch is gone.
- Per-pushed-head runs (`module-tests`; `test-compile` where run):
  - `c77fcedcf`: module-tests `maven-2026-12-19-190703.log`, test-compile `maven-2026-12-19-191035.log` (green), verify `maven-2026-12-19-190852.log`, integration profile `pm-core/maven-2026-12-19-191118.log` (green).
  - `b5cc7301b`: module-tests `maven-2026-12-19-193356.log`.
  - `a556a9211`: module-tests `maven-2026-12-19-195931.log`, test-compile `maven-2026-12-19-200107.log` (green).
  - `3c36282fe`: module-tests `maven-2026-12-19-202318.log`.
  - `d34246d72`: module-tests `maven-2026-12-19-204123.log`.
  - `6116ea35a` (merge head): module-tests `maven-2026-12-19-205759.log`, quality-gate `maven-2026-12-19-205441.log`.
  - Every local `module-tests`/verify run at these heads failed only the two pre-existing environment-dependent `AsciidocLinkCheckerTest` cases described under Residue; CI is green at `6116ea35a` (run 50538851617).

## 2. Personas and skills

- Persona applied for both deliverables and their tests: `persona-implementer`; self-review and PR-comment triage: `persona-code-reviewer`.
- Domain skills named by the spec for both deliverables, loaded before work: `pm-dev-java:java-core`, `pm-dev-java:java-null-safety`, `pm-dev-java:java-lombok`, `pm-dev-java:javadoc`, `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`, `pm-dev-java:ref-asciidoc` (as declared: `pm-documents:ref-asciidoc`). No surface-drift skill was added; the records stayed in `pm-core` as the expected surface placed them.

## 3. Hypotheses

- D1 hypothesis: the validator needs no type of `pm-runtime` — **confirmed** (`CatalogueDescriptor.java:41` validator is a `CatalogueValidator` on `JsonNode`; `CatalogueValidator.java:32`; `RoleClass.java:22` lives in `pm-core`), so the records live in `pm-core` beside `core.catalogue` (ADR `core-catalogue/004`).
- D1 hypothesis: the spec names no shipped template record, so the release ships an empty list — **confirmed** (`doc/specification/domain-extensions/07-catalogues.adoc:380-411` names members only; `doc/specification/kits/01-items-and-registry.adoc:34-43` names no record).
- D2 hypothesis: the item's recorded pin is available to the caller as a value — **confirmed** (`doc/specification/store-schemas/12-machine-stores.adoc:146` names `template_id@version` with the digest of the effective record; `07-catalogues.adoc:397` names `package` as the pin of what is started).
- Expected-surface file hypotheses were realised: `ServerTemplate`, `ServerTemplateCatalogue`, `TemplateRef`, `TemplateVerdict`, `server-template-v1.schema.json`, `catalogues/server-templates.json`, `ServerTemplateCatalogueTest`, `TemplateRefTest`, `TemplateVerdictTest` (added to test the verdict), `core-catalogue.adoc` append and ADR `core-catalogue/004`.

## 4. Findings

- Self-review round 1: egress grammar conflict with build-job contract, shared duplicate rule undocumented/untested, weak contradictory-state test assertions, `ServerTemplate.from` NPE contract, schema parity gaps, doc drift — all fixed in `4f83298b6`.
- Self-review round 2: schema port upper bound accepted 65536–99999 while validator refused; parity hardening — fixed in `c77fcedcf`.
- Self-review round 3: all Done-when met; no genuinely open defects.
- CI at `c77fcedcf`: 14 Sonar issues (`java:S1192`, `S5843`, `S5998`, `S6353`, `S5961`, `S7158`, `S5785`, `S5778`, `javabugs:S6416`); all fixed in `b5cc7301b`.
- CI at `a556a9211`: `BuildLogBoundsTest.boundsTheUnparsedEvidenceCopyOfALogAtTheCap` failed once (unrelated allocation check flake); rerun passed and CI green.
- CI at `c77fcedcf`: `build / quarkus-alignment` failed on Maven Central HTTP 429 (transient); rerun passed.
- CodeRabbit inline findings: egress/build distinction, duplicate-key tracking independent of validation, ECMAScript whitespace semantics (including U+001C–U+001F), JSON-pointer escaping, Unicode code-point length — all fixed in `a556a9211` / `3c36282fe` and threads resolved. New thread "qualify which entry remains in force" fixed in `d34246d72` and resolved.
- CodeRabbit additional comments: non-contract identifiers generated, reverse native-image include check added (later tightened to `asMatchPredicate` in `d34246d72`), `catalogue_unreadable` listed in the guide — fixed; derive-mirrored-vocabulary answered with reason in PR comment 7873765131/7874358562 (compiled vocabulary pinned by `SchemaParity` per ADR `core-catalogue/001`/ADR 016).
- CodeRabbit architecture findings (provider defaults preservation, provider diagnostic, shared loader duplicate validity): addressed by scoping duplicate refusal to `CatalogueDescriptor.refuseDuplicateKeys` (set only by `ServerTemplateCatalogue`) and tracking per-level seen keys independently of validation, in `a556a9211`; ProviderCatalogue/ReviewBotCatalogue behaviour unchanged.
- Sonar after last push (`6116ea35a`): 0 open issues, quality gate OK, new-code coverage 91.3%.

## 5. Reviewers

- `coderabbit` (required, quota_limited, review_complete_after_handling): reviewed `c77fcedcf` (19:22Z) and later reviewed `3c36282fe` (20:30–20:34Z); triggered at 19:13:45Z; all its inline threads are resolved and its comments answered; no re-trigger was required after `3c36282fe` because the reviewer is marked review_complete_after_handling and holds a qualifying review; later pushes were checked by CI and `review-gate` with `--required-reviewer coderabbit` returned `merge_allowed: true`.
- `sourcery` (optional): triggered at 19:13:55Z and again at 20:54Z; refused both times because the free OSS monthly allowance is exhausted (next reset 2027-01-01); optional, does not gate the merge.

## 6. Operator questions

- None asked; no question-tool calls.
- Free-text operator messages: none.

## 7. Rule check

- `guard: none on this harness (unenforced)`.
- The run issued two shell file-operation forms where the file tools were required: one `ls` of `.plan/orchestrator/pm-mcp-core-kit/plans`, and four `sha256sum` reads of `server-template-v1.schema.json` to compute its digest pin. No guard refusal occurred (no guard installed).
- No session restarts, no killed sub-agents; the self-review sub-agent `ses_d70657a37ffe8O0nLGDQXdlgSD` was continued for 3 rounds (round 1, 2, 3) re-reading the updated diff each time.
- No `sleep`, no temp-directory writes, no direct build/test binaries, no `gh`/`glab` calls; builds through the resolved commands, CI through the executor.
- Spec read: `spec_source: ledger_worktree`; no `spec_differ` marker. `executor-skew: match` — executor `0.1.2304`, lane `0.1.2304` (source copy/flat install lane; recorded in the landing).

## 8. Build server

- Setup preflight: `down` (reason `unreachable`); worktree creation produced `executor_in_worktree: present`.
- Every routed build resolved `requested=auto`, `resolved=in_process`, `reason=unreachable`, `mechanism=in_process_fallback`; no daemon job ran, no `killed` job, no launch-fault retry.
- Per-build fallback entries (all `degraded`, reason `unreachable`):
  - `maven-2026-12-19-182147.log` module-tests D1 red; `maven-2026-12-19-182409.log` module-tests D1; `maven-2026-12-19-182642.log` module-tests D1; `maven-2026-12-19-183419.log` quality-gate; `maven-2026-12-19-183725.log` verify; `maven-2026-12-19-184003.log` verify -Pcoverage; `maven-2026-12-19-184153.log` module-tests; `maven-2026-12-19-184639.log` quality-gate; `maven-2026-12-19-185011.log` module-tests; `maven-2026-12-19-185149.log` quality-gate; `maven-2026-12-19-185543.log` module-tests; `maven-2026-12-19-185735.log` quality-gate; `maven-2026-12-19-190052.log` verify; `maven-2026-12-19-190305.log` quality-gate; `maven-2026-12-19-190703.log` module-tests; `maven-2026-12-19-190852.log` verify; `maven-2026-12-19-191035.log` test-compile; `pm-core/maven-2026-12-19-191118.log` integration-tests profile; `maven-2026-12-19-193014.log` quality-gate; `maven-2026-12-19-193356.log` module-tests; `maven-2026-12-19-195041.log` quality-gate; `maven-2026-12-19-195413.log` quality-gate; `maven-2026-12-19-195931.log` module-tests; `maven-2026-12-19-200107.log` test-compile; `maven-2026-12-19-201957.log` quality-gate; `maven-2026-12-19-202318.log` module-tests; `maven-2026-12-19-203755.log` quality-gate; `maven-2026-12-19-204123.log` module-tests; `maven-2026-12-19-205441.log` quality-gate; `maven-2026-12-19-205759.log` module-tests.
- `runtime_stamp_reason` was not supplied by resolve; the stamp is `harness=opencode`, `model=deepseek-v4.1-flash/high`, `effort=high`, `plugin_version=unknown` (executor version `0.1.2304`).

## 9. Residue

- Local full verify / coverage-profile runs fail only two pre-existing `AsciidocLinkCheckerTest` cases in this German-locale environment (the OS error message is localized, so `PathConfinement` classifies it as OTHER instead of NAME_TOO_LONG); neither those tests nor their production files were changed by this run, and GitHub CI at the merge head is green.
- Owed outside as the spec states: the catalogue digest registration in `config_hash` and `EffectiveConfiguration.catalogues` have no production caller for any catalogue (closure Open Defect M2); the assembly's shipped-record build test and native-image registration of `catalogues/server-templates.json` in `pm-mcpd` are owed to `plan-marshall/plan-marshall-mcp` (appended to `doc/plans/owed-outside.adoc`). The pool-process launcher is PLAN-KIT-02.
- Optional Sourcery review remained refused by its monthly quota; it does not gate the merge.
