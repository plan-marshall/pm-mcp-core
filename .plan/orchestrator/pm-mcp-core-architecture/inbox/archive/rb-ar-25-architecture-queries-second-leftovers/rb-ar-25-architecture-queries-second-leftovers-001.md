envelope_version=1
sender_type=plan
sender_id=rb-ar-25-architecture-queries-second-leftovers
epic=pm-mcp-core-architecture
kind=landing
created=2026-12-20T01:43:36Z

```landing-facts
schema=landing-facts/1
plan_id=rb-ar-25-architecture-queries-second-leftovers
epic=pm-mcp-core-architecture
pr=#1111
merge_state=merged
cleanup_owed=false
deliverables_total=4
deliverables_done=4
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

Standing rules: s5, R01, R02, R05, R06, R07, R08, R10, R11, R14, R19, R20, R23, R24 (R12 not needed; no log record added). Standing rules read and revision noted in progress note.

## Deliverables

All four deliverables are met (D1–D4); the evidence orders below are the ones recorded in the PR body **Test evidence** section (where a later reader checks them once the branch is gone).

- D1(a) — met; order: `test-first`; tests: `EdgeDerivationAxisTest.buildsTheResolverListOnce` (failing run at 0112a745, `.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-19-203541.log`), `ArchitectureQueriesGraphTest.answersManyModuleQueryWithTheBuiltResolverList` (order `mutation-after`, injected per-call construction at a4adc2232, `.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-19-212531.log`); commits 68fa67bfa, 17a3ae832, a4adc2232, 311600c93.
- D1(b) — met (pin); order: `none` (behaviour already right at head); test: `EdgeDerivationAxisTest.listsEveryPermittedResolver`; the listed permits branch was chosen at outline and stated in the progress note; commits 68fa67bfa, 17a3ae832, 311600c93.
- D1(c) — met; order: `none` (statement/owed-outside row); native build of `pm-mcpd` in `plan-marshall-mcp` owed outside (R24), `doc/plans/owed-outside.adoc` row and `core-architecture.adoc`; native behaviour remains a hypothesis; commit 68fa67bfa.
- D2(a) — met (statement-rewording branch); order: `none`; reworded `EnrichmentFile` Javadoc, `core-architecture.adoc` and ADR core-architecture/007 to the tested behaviour; commit f8ce5e53c.
- D2(b) — met (pin); order: `none` (behaviour already right at head); test: `EnrichmentFileSecureReadTest.readsASymlinkedMarshallDirectoryInsideTheRoot` (passed at 0112a745, `.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-19-203827.log`); commit f8ce5e53c.
- D2(c) — met (statement narrowing); order: `none`; guide, ADR core-architecture/007 and `EnrichmentFileSchemaParityTest` Javadoc narrowed to keywords/type combinations the reader derives; commits f8ce5e53c, 311600c93.
- D2(d) — met (pin); order: `none` (behaviour already right at head); hypothesis confirmed (Jackson default nesting limit 1000); test: `EnrichmentFileTest.refusesADeeplyNestedDocument` (passed at 0112a745, `.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-19-203905.log`); commit f8ce5e53c.
- D2(e) — met (statement branch); order: `none`; guide states module-id validation lives in `read` alone and `relativePath` is a spelling helper; commit f8ce5e53c.
- D3(a) — met (statement); order: `none`; `IgnoredPathSource` Javadoc, `core-discovery.adoc` and owed-outside row say `ignoredPaths()` already declared `IOException` at the parent of #1100 and the compile-level change is removal of `of`/`unreadable`; commit 3774f7358.
- D3(b) — met (statement); order: `none`; owed-outside row names removal of two-argument `ModuleDiscovery.discover`, grep over this repository finds no consumer, assembly recompile owed (R24); commit 3774f7358.
- D3(c) — met (statement); order: `none`; ADR core-discovery/011, `core-discovery.adoc` and `ImpactClosure` Javadoc name the overloads answering without claims and the four-argument overload taking the caller's `OwningModule`; commits 3774f7358, 17a3ae832.
- D3(d) — met (statement); order: `none`; `core-architecture.adoc` and `doc/specification/domain-extensions/02-merge-algorithms.adoc` say `normalizeSpelling` preserves significant whitespace; commits 3774f7358, 17a3ae832.
- D3(e) — met (statement); order: `none`; `core-discovery.adoc` names the two provenance exceptions (fused incomplete-listing reason; free-text `whichModule` `build_map_refusal` source); commits 3774f7358, 17a3ae832.
- D3(f) — met (statement/Javadoc); order: `none`; four-argument `ImpactClosure.repositoryWideTestModules` Javadoc added (with `@throws NullPointerException`); commits 3774f7358, 17a3ae832.
- D4(a) — met; order: `test-first`; test: `EnrichmentFileReaderArchTest.failsOnAnOverrideCallerOutsideTheClosedList` (failing run at 3774f7358, `.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-19-204209.log`; passed at 1c09ed2af, `maven-2026-12-19-204553.log`); method-reference control added at 311600c93; commits 1c09ed2af, 17a3ae832, 311600c93.
- D4(b) — met; order: `mutation-after`; test: `DeclarativeBuildSystemAxisBTest.callsTheSharedRoutePrecedenceRule` (failing run from injected production private copy at 1c09ed2af, `maven-2026-12-19-204703.log`; passed at 1c09ed2af, `maven-2026-12-19-204553.log`); commits 1c09ed2af, 17a3ae832.
- D4(c) — met; order: `mutation-after`; tests: `DeriveVerificationTest.ordersTheDerivedPlan` (sort removed at 1c09ed2af, `maven-2026-12-19-204906.log`), `ranksSameDomainCommandsByScope` and `guideOrderTableMatchesComparator` (scope comparator flipped at 1c09ed2af, `maven-2026-12-19-204922.log`); passed at 1c09ed2af (`maven-2026-12-19-204553.log`); end-to-end `derivedPlanCarriesTheDocumentedOrder` pins derive()'s output order; commits 1c09ed2af, 17a3ae832.
- Per-head test runs: module-tests `package` and test-compile `package -DskipTests` were run on a4adc2232 and completed at `maven-2026-12-19-214405.log` (test-compile green) and `maven-2026-12-19-214453.log` (module-tests green except the pre-existing local `pm-provider-git` environment failure, 15221 passed); quality-gate reran on a4adc2232 (`maven-2026-12-19-212625.log`), on 311600c93 via targeted tests (`maven-2026-12-19-233052.log`), and on merged head f2dcfd251 (`maven-2026-12-20-010843.log`, 15396 passed, only the same untouched `pm-provider-git` environment failure); CI was green on a4adc2232, 311600c93 and f2dcfd251, and the merge queue was green at merge.

## Personas and skills

- Implementation steps (D1–D4): `persona-implementer` (declared `Persona: implementer` on every deliverable); tests: `persona-module-tester`; self-review rounds and PR comment triage: `persona-code-reviewer`.
- Declared domain skills loaded: D1 `pm-dev-java:java-core`, `java-null-safety`, `javadoc`, `junit-core`, `pm-dev-java-cui:cui-testing`; D2/D3 additionally `pm-documents:ref-asciidoc`; D4 `java-core`, `java-null-safety`, `junit-core`, `cui-testing`. All loaded as standards before work; lane-start global skills: none declared.
- `skills added: pm-documents:ref-asciidoc, reason: D1 and D4 touched guide statements (D1 core-architecture.adoc, D4 core-domain.adoc) outside their declared Skills lists; the skill was already read at lane start and applied to all AsciiDoc edits.`

## Hypotheses

- D1 native-image hypothesis (unregistered reflective constructor fails in native `pm-mcpd`): not decidable here — reflection was removed and the native build of `pm-mcpd` in `plan-marshall-mcp` is owed outside (R24); recorded as a hypothesis, not confirmed or refuted.
- D2 nested-document hypothesis: confirmed — `JsonValue.parse` uses `StrictJson.factory()` (`JsonValue.java:137`) with Jackson's default max nesting depth 1000 and recursive `JsonValue.read*` (`JsonValue.java:178-214`); `EnrichmentFileTest.refusesADeeplyNestedDocument` returns `malformed_document` naming nesting depth 1000.

## Findings

- Self-review round 1 (sub-agent `persona-code-reviewer`): fixed in 17a3ae832 (holder moved package-private, test wording/order, spec `02-merge-algorithms.adoc` trim sentence, watch doc no-follow sentence, generated `APP` test data and restored end-to-end order test, assertion messages, per-operation negative-control assertions, provenance wording, `@throws` Javadoc, guard limit statement). Round 2: nothing open.
- CodeRabbit review of a4adc2232 (2026-12-19T23:28:21Z): 5 findings in review body, all dispositioned in progress and in PR issue comment:
  1. per-module resolver lookup test — fixed 311600c93 (supplies one edge so the many-module graph query reaches `allEdgesKnown`/`edgesKnownFor` per module);
  2. literal resolver-ID order list — fixed 311600c93 (compares ids with sorted ids);
  3. derive resolver catalogue at build time — declined with reason (spec D1(b) explicitly chooses listed permits with a drift test; Standing Constraints forbid adding a dependency/plugin or editing `pom.xml`);
  4. parity claim for boolean `const` — fixed 311600c93 (claims narrowed to supported keyword/type combinations in Javadoc, guide, ADR 007 and parity-test Javadoc);
  5. method references in override caller guard — fixed 311600c93 (`getMethodReferencesFromSelf` + `EnrichmentOverrideReferenceFixture` and test).
- CodeRabbit review of 311600c93 (2026-12-20T01:07:55Z): no actionable comments; score 5/5 minimal risk; formal review + summary marker cover 311600c93.
- Sourcery (optional) refused on quota (free open-source lines exhausted until 2027-01-01); no findings.
- SonarCloud on PR #1111: quality gate passed, 0 new issues, 0 security hotspots, 100% coverage on new code; `sonar-gate` `merge_allowed: true` on f2dcfd251.

## Reviewers

- `coderabbit` (required, quota-limited, review_complete_after_handling): reviewed a4adc2232 (2026-12-19T23:28:21Z, 5 minor/low findings); reviewed 311600c93 (2026-12-20T01:07:55Z, clean, no actionable comments). Trigger/wait history: triggered 21:51:13Z on a4adc2232 → refused quota 21:51:06Z; waited 90 min; re-triggered 23:21:32Z → reviewed 23:28:21Z; fixes pushed 311600c93; re-triggered 23:31Z → refused quota 23:32:39Z; waited 90 min; re-triggered 01:03:25Z → reviewed 01:07:55Z clean. Standing review authorization was not needed (qualifying review on record, review_complete_after_handling).
- `sourcery` (optional, quota-limited): triggered at 2026-12-19T21:51:24Z on a4adc2232 → refused on quota (allowance exhausted until 2027-01-01); no review; no gating.

## Operator questions

none asked

## Rule check

- `guard: none on this harness (unenforced)` — resolve reported `guard: none`; no guard-log claim is made. Self-reported: no section 1 rule was broken; all scripts/builds/CI calls went through `python3 .plan/execute-script.py`; no `gh`/`glab`/build-wrapper/test-binary/sleep/inline-python calls; no shell file listing/reading/editing commands (Read/Grep/Glob/Edit/Write used); no temp files outside `.plan/temp/`; no writes under `.plan/orchestrator/`; no staging all, stash, restore, checkout --, rebase or force push; every commit ends with the resolved trailer; no dependency or plugin added and `pom.xml` untouched.
- Spec read: `spec_source: ledger_worktree`, no `spec_differ` marker. `executor-skew` verdict: `match` (executor 0.1.2304, lane 0.1.2304). Build-server preflight at setup: `disabled`.
- Sub-agents: two read-only self-review dispatches (rounds 1 and 2) to the same reviewer session; no restarts, no killed sub-agents, no re-dispatches beyond those two review rounds. `executor-skew` and spec-read facts recorded here as required.

## Build server

- Setup preflight: `disabled` (project not registered, no daemon probe).
- Build mechanisms: `in_process_fallback: 27`, `daemon_longpoll: 0` (every build printed `[BUILD-SERVER] resolved build ... mechanism=in_process_fallback`; reason `disabled`); no launch-fault retries, no `killed` jobs.
- Runtime stamp: no `runtime_stamp_reason` returned; `plugin_version: unknown` (resolve), model `deepseek-v4.1-flash/high`, effort `high`, executor `0.1.2304`.

## Residue

- Owed outside (R24): native build of `pm-mcpd` in `plan-marshall-mcp` against `EdgeDerivationAxis.all()`'s listed resolver instances; assembly recompile for the removed two-argument `ModuleDiscovery.discover` and removed `IgnoredPathSource` factories.
- Local environment only: `pm-provider-git` `EpicWorktreeTest.deletedWorktreeRecreated` fails locally with `ALREADY_EXISTS` in the untouched module (reproduced targeted); CI on GitHub is green on every pushed head and the merge queue.
- Orchestrator-owned PLAN-AR-18 landing/inbox narrative still says the Jackson nesting hypothesis was refuted; the new test confirms the limit is enforced (Jackson default 1000) and that file was not edited by this plan.
