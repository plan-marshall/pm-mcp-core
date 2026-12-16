envelope_version=1
sender_type=plan
sender_id=rb-ar-09-build-parsers-freshness-evidence-uncovered
epic=pm-mcp-core-architecture
kind=landing
created=2026-12-15T22:12:27Z

```landing-facts
schema=landing-facts/1
plan_id=rb-ar-09-build-parsers-freshness-evidence-uncovered
epic=pm-mcp-core-architecture
pr=#940
merge_state=merged
cleanup_owed=false
deliverables_total=6
deliverables_done=6
total_tokens=unknown
harness=antigravity
model=unknown
effort=unknown
plugin_version=0.1.0
executor_version=0.1.2266
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=1
review_body_findings_handled=1
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

guard: none on this harness (unenforced)

Standing rules: revision `s3 (2026-12-13)` read and applied for rule ids `R01`, `R02`, `R05`, `R06`, `R07`, `R08`, `R10`, `R11`, `R12`, `R13`, `R14`, `R19`, `R20`.

Merge commit on `main`: `f1380c442601d5f2cf1c42fb6409a55315b4b7f8` (PR `#940`: https://github.com/plan-marshall/pm-mcp-core/pull/940). Final pushed PR head before merge queue: `8232bc98340062a89d925cbf2feab81aac23000e`. Worktree, local branch, and remote branch deleted; `main` updated via `switch-and-pull`.

## Added Surface and Schema/ADR Stamp

- **Added surface (operator decision D6(b), `2026-12-14` `handle-open` answer 1 of 4):**
  - `pm-core/src/main/java/de/planmarshall/core/build/FootprintLabels.java` — pure settlement helper (`BuildFamily`, `ModuleInput`, `ModuleInput.fromDiscovery(...)`, `Resolution`, `resolve(Collection<ModuleInput>)`, `evaluate(ExaminedPopulation, Collection<ModuleInput>)`) mapping footprint module discovery facts to parser-comparable labels and failing closed to `Resolution.Unknown.INSTANCE` / `PopulationCheck.Verdict.UNKNOWN` on underivable inputs, unmatchable path artifacts (`.`, `..`, leading `/`, backslash, Windows drive prefix), or cross-project label collisions (`:a:core` and `:b:core`).
  - `pm-core/src/test/java/de/planmarshall/core/build/FootprintLabelsTest.java` — unit tests pinning every family mapping, unmatchable-label fail-closed `UNKNOWN` verdicts, collision detection, and a `PASS` reached through mapped labels rather than identical literals.
- **ADRs created or amended (`R11`):**
  - `pm-core/doc/adr/core-build/018-the-skipped-test-record-drops-an-unlabelled-line-and-the-parsers-derive-one-module.adoc` (amended for `SkippedTest.moduleOf` vs `TestScopeDivergence.moduleForPath`)
  - `pm-core/doc/adr/core-build/019-the-examined-population-and-the-artifact-pattern-table.adoc` (amended for examined-population evidence predicates and D6(b) label contract)
  - `pm-core/doc/adr/core-build/020-the-build-neutral-freshness-gate-and-build-row-members.adoc` (new)
  - `pm-core/doc/adr/core-build/021-the-failure-gathering-tail-parser-and-uncovered-changes.adoc` (new; also documents the `gate_facts.uncovered_changes` schema addition under format version `1`, `R13`)
  - `pm-core/doc/adr/core-store/117-the-failure-envelope-codec-and-evidence-directory.adoc` (new; renumbered `116` -> `117` after `origin/main` PR `#954`)
- **Cross-epic scope ownership:**
  - `PLAN-CL-41` deliverable 2 owns the five remaining gathering classes (`ci`, `analysis`, `review`, `merge_conflict`, `qgate`) compiling against `FailureEnvelope`, `FailureEnvelopeCodec`, `EvidenceDirectory`, and `FailureFingerprint`.

## 1. Deliverables

The PR #940 **Test evidence** section holds the per-deliverable test-first / mutation-after order record once the feature branch is gone. All six deliverables met every Done-when condition (`deliverables_total=6`, `deliverables_done=6`):

1. **Build-neutral freshness derivation and build-row member derivation** — **met**; tests: `FreshnessGateTest`; `order`: `test-first`; failing run at base `e2505bb40` (`pm-core/maven-2026-12-14-201005.log`; base `820d9a5c` predated `RoutePrecedence`/`ChangeLedgerRecord.head`); passing commit: `438bb7a35` (`pm-core/maven-2026-12-14-201225.log`, `9/9`).
2. **Failure envelope, codec, evidence directory, `build` gathering, and generic tail parser** — **met**; tests: `FailureEnvelopeSchemaParityTest`, `FailureEnvelopeBuilderContractTest`, `EvidenceDirectoryTest`, `FailureGatheringTest`; `order`: `test-first`; failing run at `438bb7a35` (`pm-core/maven-2026-12-14-201745.log`); passing commit: `43461387e` (`pm-core/maven-2026-12-14-202210.log`, `267/267` including `UnreadSchemaFilesTest`, `GeneratedBuilderContractTest`, `HandWrittenDoubleScanTest`).
3. **Coverage parser line records, `uncovered_changes`, `gate_facts` extension, and docs/ADRs/Traceability** — **met**; tests: `UncoveredChangesTest`, `GateFactsSchemaParityTest`, `JobRecordSchemaParityTest`, `JacocoReportParserTest`, `CoberturaReportParserTest`, `LcovReportParserTest`; `order`: `test-first`; failing run at `43461387e` (`pm-core/maven-2026-12-14-202417.log`); passing commit: `501b16169` (`pm-core/maven-2026-12-14-202747.log`, `321/321`; AsciiDoc `verify-links` `0` broken links).
4. **Failure envelope fingerprint & kind parity with `FailureFingerprint` + `03-parsers-and-gates.adoc` spec** — **met**; test: `FailureEnvelopeFingerprintParityTest`; `order`: `test-first`; failing run at `e2505bb40` (`pm-core/maven-2026-12-14-203621.log`); passing commit: `9b9e94320` (`pm-core/maven-2026-12-14-203829.log`, `52/52` with `AssertionMessagesTest`; AsciiDoc `verify-links` `0` format violations).
5. **Examined-population compile/test evidence across Maven, Gradle, pyproject, Jest + one-line mutations** — **met**; tests: `MavenOutputParserTest`, `GradleOutputParserTest`, `PyprojectOutputParserTest`, `JestOutputParserTest`, `PopulationCheckTest`, `AssertionMessagesTest`; `order`: `test-first` (5a–5d) and `mutation-after` (5e); failing base run `e2505bb40` (`pm-core/maven-2026-12-14-204318.log`, `8` failures), mutation pass 1 (`pm-core/maven-2026-12-14-204516.log`, `3` failures: Gradle compile prefix, pyproject `ruffModules`, Maven `builtProject`), mutation pass 2 (`pm-core/maven-2026-12-14-204600.log`, `1` failure: Maven `reactorModule`); passing commit: `c4b7a4949` (`pm-core/maven-2026-12-14-204641.log`, `162/162`; `verify-links` `0` broken links).
6. **Module label contract (`SkippedTest.moduleOf` vs `TestScopeDivergence.moduleForPath`), `FootprintLabels`, `PopulationCheck` trim/empty guards, `ParsedBuild` null contract** — **met**; tests: `SkippedTestTest`, `PopulationCheckTest`, `ParsedBuildTest`, `FootprintLabelsTest`, `EslintOutputParserTest`, `TapOutputParserTest`, `NpmErrorParserTest`, `TypeScriptOutputParserTest`, `GeneratedBuilderContractTest`, `AssertionMessagesTest` / `AssertionMessageScanTest`; `order`: `test-first`; D6 base commit `6d7cc8598` (`e2505bb40` failing `pm-core/maven-2026-12-14-204934.log`, `6d7cc8598` passing `pm-core/maven-2026-12-14-205004.log`, `366/366`) + D6(b) `FootprintLabels` commit `b0be63e7b` (`e2505bb40` failing `pm-core/maven-2026-12-14-215126.log`, `b0be63e7` passing `pm-core/maven-2026-12-14-215249.log`, `270/270`).

**Per-head verification runs against pushed/final heads:**
- `50f27e3cc`: `verify -Ppre-commit` (`default/maven-2026-12-14-205723.log`, `17818` tests), `verify -Pcoverage` (`default/maven-2026-12-14-211944.log`, `17818` tests).
- `cfc803498`: targeted (`pm-core/maven-2026-12-14-213523.log`, `71` tests), `verify -Pintegration-tests -pl pm-core -am` (`pm-core/maven-2026-12-14-213626.log`, `21` tests).
- `c72ea86e5`: full `verify` (`default/maven-2026-12-15-064538.log`, `18175` tests).
- `bf366d64`: `verify -Ppre-commit -pl pm-core -am` (`pm-core/maven-2026-12-15-072258.log`, `8272` tests), full `verify` (`default/maven-2026-12-15-072753.log`, `18175` tests).
- `837f25a50`: `verify -Ppre-commit -pl pm-core -am` (`pm-core/maven-2026-12-15-084009.log`, `8272` tests), full `verify` (`default/maven-2026-12-15-084649.log`, `18175` tests).
- `9f443b817`: `verify -Ppre-commit -pl pm-core -am` (`pm-core/maven-2026-12-15-091428.log`, `8272` tests), full `verify` (`default/maven-2026-12-15-094131.log`, `18175` tests).
- `68cadfce`: `verify -Ppre-commit -pl pm-core -am` (`pm-core/maven-2026-12-15-150722.log`, `8280` tests), full `verify` (`default/maven-2026-12-15-151237.log`, `18183` tests).
- `95beab33`: `verify -Ppre-commit -pl pm-core -am` (`pm-core/maven-2026-12-15-154101.log`, `8338` tests), full `verify` (`default/maven-2026-12-15-154701.log`, `18284` tests).
- `72b27b43` / `d03863d8`: `verify -Ppre-commit -pl pm-core -am` (`pm-core/maven-2026-12-15-163257.log`, `8371` tests), full `verify` (`default/maven-2026-12-15-163919.log`, `18380` tests).
- `3970b9e03`: `verify -Ppre-commit -pl pm-core -am` (`pm-core/maven-2026-12-15-171203.log`, `8380` tests), full `verify` (`default/maven-2026-12-15-171645.log`, `18380` tests).
- `ad9169f3` / `77eb62d90`: `verify -Ppre-commit -pl pm-core -am` (`pm-core/maven-2026-12-15-175648.log`, `8383` tests), full `verify` (`default/maven-2026-12-15-180138.log`, `18456` tests).
- `901d12600`: full `verify` (`default/maven-2026-12-15-183642.log`, `18456` tests).
- `ece87f13` / `ed97e9dde`: `verify -Ppre-commit -pl pm-core -am` (`pm-core/maven-2026-12-15-191913.log`, `8457` tests), full `verify` (`default/maven-2026-12-15-192724.log`, `18457` tests).
- `483e419cb`: `verify -Ppre-commit -pl pm-core -am` (`pm-core/maven-2026-12-15-200246.log`, `8457` tests), full `verify` (`default/maven-2026-12-15-201108.log`, `18457` tests).
- `b2d41ee3a`: full `verify` (`default/maven-2026-12-15-204705.log`, `18486` tests).
- `c4cf9ba9` / `8232bc983` (final PR head): `verify -Ppre-commit -pl pm-core -am` (`pm-core/maven-2026-12-15-212111.log`, `8462` tests), full `verify` (`default/maven-2026-12-15-212810.log`, `18491` tests).

## 2. Personas and Skills

- **Personas applied:** `persona-implementer` for D1–D6 + review/Sonar fixes; `persona-code-reviewer` for self-review rounds 1 and 2.
- **Skills read at setup:** `pm-dev-java:java-core`, `pm-dev-java:java-null-safety`, `pm-dev-java:java-lombok`, `pm-dev-java:javadoc`, `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`, `pm-documents:ref-asciidoc`, `plan-marshall:persona-implementer`, `plan-marshall:persona-code-reviewer`, `plan-marshall:ref-code-quality`.
- **Per-deliverable domain skills (matching spec declarations):**
  - D1, D2: `pm-dev-java:java-core`, `pm-dev-java:java-null-safety`, `pm-dev-java:java-lombok`, `pm-dev-java:javadoc`, `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing` (`skills added: none`).
  - D3: above plus `pm-documents:ref-asciidoc` (`skills added: none`).
  - D4, D5, D6: `pm-dev-java:java-core`, `pm-dev-java:java-null-safety`, `pm-dev-java:javadoc`, `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`, `pm-documents:ref-asciidoc` (`skills added: none`).

## 3. Hypotheses

- **D1 confirmed:** No freshness rule existed at `main` (`e2505bb40`); `ChangeLedgerRecord.java:62` already carried `head`, `dirty_paths`, `test_files`, `failed_tests`, and `RoutePrecedence.java:66` existed.
- **D2 confirmed:** `failure-envelope.schema.json` existed with 16 properties in `CODECLESS` (`UnreadSchemaFilesTest:74`) with no `FailureEnvelope`, `FailureEnvelopeCodec`, `EvidenceDirectory`, `FailureGathering`, or `TailParser` yet.
- **D3 confirmed:** `GateFacts` had 8 members (no `uncovered_changes`) and JaCoCo/Cobertura/LCOV extracted percentages only without line records (ADR `core-build/014:56`).
- **D4 confirmed:** `FailureFingerprint.java:80-87` mapped 15 categories (`5` compile, `1` test, `7` quality_gate, `2` unparsed) at `main`; `03-parsers-and-gates.adoc` listed the closed kind set without the 15-category table, cut-then-normalise order, or code-points unit.
- **D5 confirmed:** `MavenOutputParser.java:281` accepted `clean`/`validate`/`package -DskipTests` without compile/test evidence; `GradleOutputParser.java:152` ignored `NO-SOURCE`/`SKIPPED` and collapsed `:a:core`/`:b:core`; `PyprojectOutputParser.java:244` missed verbose `PASSED`/progress lines; `JestOutputParser.java:129` counted crashed `FAIL` headers without executed tests (`ADR 019`).
- **D6 confirmed:** `SkippedTest.java:93`, `SkippedTestTest.java:21`, and `ADR 018:17` falsely claimed `moduleOf` aligned with `TestScopeDivergence.moduleForPath`; `PopulationCheck.java:106` lacked caller mapping/trim semantics; `ParsedBuild.java:99` coerced null `examinedPopulation` to `Unknown` against `@NullMarked`/Javadoc.

## 4. Findings

- **Self-review:**
  - Round 1 (`50f27e3cc`): 2 major (`IstanbulSummaryParser` missing `recordReportedFile` + `UncoveredChangesTest` Istanbul case; `ADR 020` & `core-build.adoc` false `same_head`/`allowlisted_dirty` prose) and 3 minor (`GateFacts` eight->nine Javadoc/doc, `PopulationCheckTest` slash/Windows fixture, `EvidenceDirectory` `truncateUtf8Bytes` `O(n)` pass) — all fixed in `cfc803498` (`pm-core/maven-2026-12-14-213523.log`, `71/71`).
  - Round 2 (`cfc803498`): `clear`, open: `none`.
- **SonarCloud:** Configured (`plan-marshall_pm-mcp-core`). Found and fixed `java:S4144` (`JestOutputParserTest:272`, fixed in `3970b9e0`), `java:S1192` x2 (`PyprojectOutputParser:133,136`, fixed in `179c2b85`), and `java:S5778` (`EvidenceDirectoryTest:222`, fixed in `483e419c`). Final read at `8232bc98340062a89d925cbf2feab81aac23000e`: `count_status=confirmed`, `open_issue_count=0`, `hotspots=0`, `gate_status=OK`, `new_coverage=86.5%`, `new_duplicated_lines_density=0.0%`.
- **CI:** Earlier transient `quarkus-alignment` HTTP `429` at `77eb62d90` cleared on rerun; final head `8232bc98340062a89d925cbf2feab81aac23000e` (`49654576848` / `49654576735`) passed all checks (`quarkus-alignment` `103s`, `build (25)` `508s`, `build (27)` `398s`, `integration-tests` `276s`, `SonarCloud` `66s`), followed by `merge_group` run `49658502052` (`completed` / `success`).
- **PR #940 CodeRabbit comments:**
  - Round 1 (`PRR_kwDOVBd2NM8AAAABerT-Gg`, 9 threads): 8 fixed in `68cadfce` (`PRRT_kwDOVBd2NM7EdV-Y`, `V-k`, `V-6`, `V_H`, `V_T`, `V_b`, `V_f`, `V_k`); 1 declined (`PRRT_kwDOVBd2NM7EdV-0`, `FootprintLabels:283`) per operator decision D6(b) (`2026-12-14` `handle-open` answer 1 of 4: last Gradle segment & collision -> `UNKNOWN`).
  - Round 2 (`PRR_kwDOVBd2NM8AAAABes3NwA`, 13 threads): all 13 fixed in `72b27b43` / `d03863d8` (`PRRT_kwDOVBd2NM7EgX9E`..`X-U`).
  - Round 3 (`PRR_kwDOVBd2NM8AAAABeubbvQ`, 18 threads): 16 fixed + `EvidenceDirectoryTest:150` (`PRRT_kwDOVBd2NM7EgX9w` follow-up) in `ad9169f3`; 2 declined with stated reasons and resolved: `PRRT_kwDOVBd2NM7EjarH` (`03-parsers-and-gates.adoc:161` — normative table + `FailureEnvelopeFingerprintParityTest` pins parity; `pom.xml` codegen out of scope) and `PRRT_kwDOVBd2NM7Ejar1` (`BuildRowMembers:144` — `Diagnostic` lacks a separate `testId` field; deferred to runtime/`PLAN-AR-11` residue).
  - Round 4 (`901d12600`, 5 threads + follow-up): all fixed in `ece87f13` (`PRRT_kwDOVBd2NM7EmIWR`, `IWa`, `IWe`, `IWl`, `IWp`, and `PRRT_kwDOVBd2NM7Ejas4` follow-up).
  - Round 5 (`PRR_kwDOVBd2NM8AAAABexQ_pA`, 6 threads + 1 review-body `unclassified-1` finding): all 6 threads (`PRRT_kwDOVBd2NM7EpIP8`, `IQE`, `IQM`, `IQV`, `IQf`, `IQn`) and `PyprojectOutputParser:137-141` (`review_body` `unclassified-1`) fixed in `c4cf9ba9` and verified on `8232bc983`.

## 5. Reviewers

- **`coderabbit` (required, `quota_limited=true`, `review_complete_after_handling=true`):**
  - Reviewed across 5 completed reviews (after 4 initial rate-limited triggers on `cfc803498`, `c72ea86e5`, `837f25a50`, `9f443b817`, respecting the 90m/cooldown window): `9f443b817` (`PRR_kwDOVBd2NM8AAAABerT-Gg`), `68cadfce`/`95beab33` (`PRR_kwDOVBd2NM8AAAABes3NwA`), `3970b9e03` (`PRR_kwDOVBd2NM8AAAABeubbvQ`), `901d12600` (5-thread incremental review), `483e419cb` -> `8232bc983` (`PRR_kwDOVBd2NM8AAAABexQ_pA`).
  - Final standing-review & merge-gate check on `8232bc98340062a89d925cbf2feab81aac23000e`: `unresolved_review_threads=0`, `review_body_findings_total=1`, `review_body_findings_handled=1`, disposition `"coderabbit unclassified unclassified-1 — c4cf9ba9"`, `merge_allowed=true` (`reason: all_handled`).
- **`sourcery` (optional):** Triggered at `cfc803498` (`2026-12-14T21:39:54Z`); `refused` because PR exceeded the 150,000 diff character limit.

## 6. Operator Questions

- **Question 1 (`ask_question`, D4 `FailureFingerprint` category-to-kind table):** Options: `"Confirm all four as currently mapped"`, `"Move TEST_COLLECTION_ERROR to test"`, `"Move OPENREWRITE_INFO to unparsed"`, `"Move TEST_COLLECTION_ERROR to test and OPENREWRITE_INFO to unparsed"`. Selected: `"Confirm all four as currently mapped (NPM_ERROR and IMPORT_ERROR -> compile; TEST_COLLECTION_ERROR and OPENREWRITE_INFO -> quality_gate)"`.
- **Question 2 (`ask_question`, D6(b) initial design question):** Options: `"PopulationCheck maps via a caller-supplied mapping"`, `"The settlement of PLAN-AR-11 maps before calling PopulationCheck"`, `"The build output parsers map to footprint modules directly"`. Selected initially: `"PopulationCheck maps via a caller-supplied mapping"`.
- **Free-text operator message (`2026-12-14`, `handle-open` answer 1 of 4 + inbox `pm-mcp-core-architecture-001.md`):** Superseded Question 2 for D6(b): settled that `PLAN-AR-11` settlement maps footprint discovery facts to parser labels via pure `core.build` helper `FootprintLabels`, while `PopulationCheck` stays a plain label comparison and parsers stay pure log readers.

## 7. Rule Check

- `guard: none on this harness (unenforced)` (therefore no guard-log claims are made).
- `spec_source: ledger_worktree` (`spec_differ: true` against `main_checkout`, resolved via worktree-first rule).
- `executor_version: 0.1.2266` (`executor-skew: match` at setup; `executor_in_worktree: absent` / `worktree_not_created` reported after worktree removal at landing).
- Subagents: `1` (`Code Reviewer Round 1`, `conversationId=5252fe78-9f40-4b59-bcce-7e8df2dd478d`), zero restarts, zero killed subagents, zero shell/workspace boundary violations.

## 8. Build Server

- Setup preflight state: `disabled` (machine build-server not enabled).
- Per-mechanism build counts from run records (`progress.md` + subsequent gate runs): `daemon_longpoll: 0`, `in_process_fallback: 46` (12 deliverable/dev builds recorded at `progress.md:32`, plus 11 `pm-core -am` `verify -Ppre-commit`, 12 full `verify`, 1 `verify -Pcoverage`, 1 `verify -Pintegration-tests -pl pm-core -am`, 1 self-review targeted test run, 6 D6b/fail-first/passing runs, and 2 early timeout retries noted at `progress.md:45,53`), `killed: 0`.
- `runtime_stamp_reason`: `model=unknown`, `effort=unknown` (unmeasured by `runtime-info` seam on `antigravity` harness).

## 9. Residue

- **`PLAN-AR-11` (settlement & change ledger):**
  - Call `FootprintLabels.resolve` / `FootprintLabels.evaluate` during build settlement to map discovered footprint modules to examined-population labels.
  - Wire `BuildRowMembers`, `FreshnessGate`, `UncoveredChanges`, and `baseline_red` acceptance into the ledger writer.
  - If failed test cases need a dedicated `testId` field beyond `Diagnostic.message()` (deferred from `PRRT_kwDOVBd2NM7Ejar1`), extend `Diagnostic` and `BuildRowMembers` in `PLAN-AR-11`.
  - Keep `GradleOutputParser` last-segment label alignment vs full colon coordinate paths consistent if multi-level Gradle settlement evolves beyond D6(b).
- **`PLAN-CL-41` (deliverable 2):** Implement the five remaining failure-gathering classes (`ci`, `analysis`, `review`, `merge_conflict`, `qgate`) against `FailureEnvelope`, `FailureEnvelopeCodec`, `EvidenceDirectory`, and `FailureFingerprint`.
- **Assembly / `PLAN-PV-01` / `PLAN-PV-09`:** Wire `pm-runtime`'s `IngestionValidator` through `ExcerptValidator`, provide `ChangedLineSet` from git diff, and supply `@Nullable JobId buildJobId` to `FailureGathering.Context` for `TailParser`.
