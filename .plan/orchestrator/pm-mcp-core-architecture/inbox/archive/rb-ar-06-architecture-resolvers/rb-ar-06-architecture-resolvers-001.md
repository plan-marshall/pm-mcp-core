envelope_version=1
sender_type=plan
sender_id=rb-ar-06-architecture-resolvers
epic=pm-mcp-core-architecture
kind=landing
created=2026-12-15T17:29:43Z

```landing-facts
schema=landing-facts/1
plan_id=rb-ar-06-architecture-resolvers
epic=pm-mcp-core-architecture
pr=#955
merge_state=merged
cleanup_owed=false
deliverables_total=4
deliverables_done=4
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2266
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

## Deliverables

All four deliverables are met; the PR body's **Test evidence** section is the durable record of the failing-run identifiers and orders.

- **D1 — build-system resolvers and described-root fixture: met.** Tests `BuildSystemEdgeResolversTest` and `GradleDiscoveryOutputParserTest.readsADescribedRootHeading` (and the follow-up apostrophe/described/indented-heading regressions); order `test-first`; failing runs `820d9a5c29e9f609a186ef6af003e595b6776baa` (`.plan/local/plans/NO_PLAN/build-results/default/maven-2026-12-15-074600.log`) and `35af4b2304a64f68baf0a94c2db9dd3e42d82894` (`.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-15-083902.log`). Delivered commits `3a6bf72ac`, `3f22956ab`; review/hardening commits `490674774`, `da2808d5`, `ab482d116`, `af577623c`, `dedec240b`, `f99f511e4`, `f10e58a2`, plus the three base merges before landing.
- **D2 — markdown/documentation cross-reference resolvers: met.** Tests `CrossRefResolversTest` (`resolvesBothSlugForms`, `headingFormsIncludeBothSlugs`, `nonWhitespaceRawTitleIsNotAnAnchor`, `namesFileLocatorAndTarget`, `edgeFoundByBothResolversCarriesBothIds`, `unknownModuleIsDroppedByTheMerge`, `symlinkOutsideRootIsRefused`, `unownedTargetIsDroppedByTheResolver`, component-reference and document-syntax cases); order `test-first`; failing run `820d9a5c29e9f609a186ef6af003e595b6776baa` (`.plan/local/plans/NO_PLAN/build-results/default/maven-2026-12-15-081450.log`). Delivered commit `5f3368bb6`.
- **D3 — lsp/project-script, sealed permit and documentation: met.** Tests `LspAndProjectScriptResolversTest` (`answersNotRunWithReason`, `withoutEnrolledScriptIsNotRun`, `failedScriptIsError`, parameterised `contractViolationIsError`, `emptyEdgesScriptIsRan`, `succeededScriptYieldsRawEdges`, `healthyScriptStillCounts`, `permitsExactlyEightClasses`, `stampsTheEightResolverIds`); order `test-first`; failing run `820d9a5c29e9f609a186ef6af003e595b6776baa` (`.plan/local/plans/NO_PLAN/build-results/default/maven-2026-12-15-082725.log`). Delivered commit `d825a80e0`.
- **D4 — merge hardening and diagnostics: met.** Tests `DerivationMergeTest.Hardening` and `PathAttributionMergeTest` (`isolatesAnUncheckedFailure`, `isolatesANullClaimSet`, `sanitizesAndBoundsDropNotes`, `sanitizesTheFailureNote`, incoherent-pair and echoed-text cases); order `test-first`; failing run `35af4b2304a64f68baf0a94c2db9dd3e42d82894` (`.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-15-084001.log`, 10 failures). Delivered commit `3f22956ab`.

Per-head test runs and gates: initial deliverables at `3a6bf72ac`, `5f3368bb6`, `d825a80e0`, `3f22956ab` and self-review heads `3a9f3a6c1`, `61187b74a`, `66f1d1f75` are recorded in `progress.md` and the PR body; review-cycle heads ran `verify -Ppre-commit` green at `da2808d5b` (18170 tests, `default/maven-2026-12-15-122701.log`), `ab482d116` (18170, `default/maven-2026-12-15-130911.log`), `af577623c` (18170, `default/maven-2026-12-15-133736.log`), `fbedbf46e` (18264, `default/maven-2026-12-15-140444.log`), `dedec240b` (18270, `default/maven-2026-12-15-150008.log`), `f99f511e4` (18270, `default/maven-2026-12-15-152859.log`), `da9b4fa1` (18277, `default/maven-2026-12-15-160456.log`), and `99f849aa8` (18340, `default/maven-2026-12-15-165043.log`); coverage and integration profiles passed at `f99f511e4` (`pm-core/maven-2026-12-15-154735.log`, 8331 tests; `pm-core/maven-2026-12-15-155058.log`, 21 tests). Final CI run `49594565756` was green on `99f849aa885e719b1b174ac02953b09908fff1d0`; merge commit `c49620c4c6dcac5cf88278a624e875ea0c17e6eb`.

## Personas and skills

- Production and documentation work: `persona-implementer` applied per deliverable, with `persona-code-reviewer` for self-review and review triage.
- Declared skills: D1/D2/D3/D4 name `pm-dev-java:java-core`, `pm-dev-java:java-null-safety`, `pm-dev-java:java-lombok`, `pm-dev-java:javadoc`, `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`; D3 and D4 also declare `pm-documents:ref-asciidoc`. The progress file records the six Java/cui skills as read; `pm-documents:ref-asciidoc` was declared by the spec for D3/D4 but its load is not recorded in the progress file. No surface-drift skills were added.

## Hypotheses (Claim Labels from the spec)

- Eight resolver ids and the Axis-C split: corroborated (`01-four-axis-architecture.adoc:54`, `03-module-discovery.adoc:50`).
- No resolver class existed at `820d9a5c`: corroborated (`EdgeDerivationAxis.java:21-27`).
- `job_facts` shape and `DiscoveredModuleFacts` carrying coordinates/parent/componentRefs: corroborated (`fact-module-discovery.schema.json:27-39`, `DiscoveredModuleFacts.java:53-56`).
- Watch items EXT-3/-4/-42 and `edge_resolver` output shape: corroborated; the covered watch entries were removed/amended.
- `JobStarter` is not a resolver seam: corroborated (`JobStarter.java:29`, `JobRunner.java:23-31`).
- `job_facts` parsed by PLAN-AR-13 and recorded under `<build system>.<template>`: corroborated (`DiscoveryJobOutput.java:46`, `DiscoveryJobFacts.write`).
- Matching Maven coordinates uses PLAN-AR-12's `coordinate(buildSystem)`: corroborated (`DiscoveredModuleFacts.java:87`, `ModuleDiscovery.java:779-797`).
- Materialised `componentRefs` statement was contradicted in the spec's cleanup (`03-module-discovery.adoc` has no such 41/47 text); the resolver reads both the docs corpus and `componentRefs`, recorded as a deliberate observation in ADR core-architecture/003 and the guides.

## Findings and dispositions

- **Self-review:** round 1 fixed 9 findings in `3a9f3a6c1` (one intentional observation: cross-reference filesystem read vs. materialised claim); round 2 fixed 4 findings in `61187b74a` (symlink confinement, regression tests, progress record); round 3 reported none open — `self-review: clear`.
- **CodeRabbit initial review (66f1d1f, 20 inline + 1 nitpick):** all fixed or answered in `490674774`, `5dbece55d`, `09f7bd7fc` or with stated out-of-scope reasons (dependency-declaration provenance in `DiscoveredModuleFacts` belongs to PLAN-AR-12/AR-13 discovery widening; deriving the schema member set needs a shared contract artifact outside the spec's no-dependency/no-pom-edit boundary). Details in the progress `finding:` lines and thread replies.
- **CodeRabbit follow-up review (490674, 5 inline + thread follow-ups):** fixed in `dedec240b` and `f10e58a2` (nested Gradle job-fact ADR claim clarified; fenced-example component edge removed; backtick info-string fence rejection; Optional absence helpers; fixture arrays; subproject apostrophe heading; inaccessible skipped/root-documentation directories; query-before-anchor validation; Sonar complexity cleanup).
- **Sonar:** first read at `66f1d1f` 21 open issues, fixed in `09f7bd7fc` and `5dbece55d`; follow-up review introduced 4 in `da2808d5b`/`ab482d116` and 2 in `f99f511e`/`da9b4fa1`, all fixed in `ab482d116`, `af577623c`, `f10e58a2`; final read at `99f849aa` is `0 confirmed`, quality gate `OK` (coverage 82.0%, duplication 0.0%, hotspots 0).
- **CI:** one transient `build / quarkus-alignment` failure at `da9b4fa1` was `HTTP 429 Too Many Requests` fetching the Quarkus BOM from Maven Central, not code; rerun (`ci checks rerun --run-id 49584469623`) passed and the final run on `99f849aa` was fully green.
- **Operator questions:** none asked.

## Reviewers

- `coderabbit` (required): reviewed at `66f1d1f` (`2026-12-15T11:04:15Z`), then followed up on `490674`; `review_complete_after_handling=true`, qualifying review on record, no re-trigger posted after later heads. Final `review-gate --required-reviewer coderabbit`: `merge_allowed: true`, `unresolved_review_threads: 0`, `review_body_findings_total: 0`, `review_body_findings_handled: 0`.
- `sourcery` (optional): triggered at `66f1d1f`, refused because the PR diff exceeds its 150,000-character review limit; no review exists, optional only.

## Rule check

- `guard: none on this harness (unenforced)`; the progress file records `guard: none` and `guard_log: .plan/temp/guard.log`; no guard log line was used as proof of compliance.
- No skill/persona was missing; the D3/D4 `pm-documents:ref-asciidoc` load was not recorded (see above).
- One shell invocation typo (`python3 .plan/execute-tool ...`) failed harmlessly and was corrected to the executor; no shell file-listing/reading commands were used.
- Spec read: `spec_source: ledger_worktree` (worktree copy), no `spec_differ` marker. Executor-skew verdict: `match` (executor `0.1.2266`, lane `0.1.2266`).
- Reviewers are left out of re-trigger only for the `review_complete_after_handling` required bot with its qualifying review on record; no quota wait was needed for coderabbit; sourcery's refusal is recorded.

## Build server

- Setup preflight: `disabled` (project not registered; no daemon probe).
- Every build reported `mechanism=in_process_fallback`; no daemon long-poll build was submitted; no launch-fault retry and no killed job. Two pre-commit rewrites (`BuildSystemEdgeResolversTest` formatting at `da2808d5`, `GradleDiscoveryOutputParser` indentation at `f99f511e4`) were reviewed and committed; the next full gate was green.

## Cleanup and merge

- Worktree `.plan/local/worktrees/ar-06-architecture-resolvers` removed with `git worktree remove` after confirming a clean status; local and remote branch refs pruned; main checkout switched and pulled to the merge commit `c49620c4c6dcac5cf88278a624e875ea0c17e6eb`. No base-evidence worktrees remain (`cleanup_owed=false`).
- Mailbox: three reads (plus final pre-merge read) all reported `mailbox_state: no_mailbox`, `delivery_state: never_delivered`, `count: 0` — recorded as no mailbox, not as an empty delivered mailbox.
