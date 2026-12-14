envelope_version=1
sender_type=plan
sender_id=rb-ar-13-discovery-jobs-of-maven-and-gradle
epic=pm-mcp-core-architecture
kind=landing
created=2026-12-14T01:42:43Z

```landing-facts
schema=landing-facts/1
plan_id=rb-ar-13-discovery-jobs-of-maven-and-gradle
epic=pm-mcp-core-architecture
pr=#896
merge_state=merged
cleanup_owed=false
deliverables_total=3
deliverables_done=3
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
step.sonar-roundtrip.gate_status=ok
```

guard: none on this harness (unenforced)

# PLAN-AR-13 — the discovery jobs of Maven and Gradle

Standing rules: **s2, R01, R02, R05, R06, R07, R08, R10, R11, R13, R19, R20, R24** (R12 not needed: no log record was added).

## 1. Deliverables

**D1 — the compiled templates, their resolution and the job's cache key (commit 77d4f257).** Met.
- "an absent override answers the compiled default and an enrolled one the enrolled vector": `DiscoveryTemplatesTest` — order `mutation-after`; failing run `pm-core/maven-2026-12-13-120443.log` (Maven vector mutated `dependency:tree` → `dependency:list`, 20 s after the committed head `3e62166d`); green at `77d4f257` (`pm-core/maven-2026-12-13-085515.log`, 24 tests).
- "a change of each of the four key inputs alone gives run; an unchanged key gives reuse": `DiscoveryJobKeyTest.Decision` — order `mutation-after`, the run above plus the earlier `pm-core/maven-2026-12-13-085808.log`.
- "a file outside the build system's descriptor set leaves the key unchanged": `DiscoveryJobKeyTest.MavenDescriptorSet`/`GradleDescriptorSet` — order `mutation-after`, `pm-core/maven-2026-12-13-085808.log`.
- "each fails at `5e1cef34` with a failing run id": base worktree at 5e1cef34 with the five committed tests copied in — `pm-core/maven-2026-12-13-114202.log`, "Symbol nicht gefunden: Klasse DiscoveryJobKey"; met.

**D2 — the parse of the two job outputs (commit 397aa3d7).** Met.
- "a recorded Maven output of a three-module reactor yields each module's dependencies and profiles": `MavenDiscoveryOutputParserTest` — order `mutation-after`, `pm-core/maven-2026-12-13-120525.log`; green at `397aa3d7` (`pm-core/maven-2026-12-13-092126.log`, 18 tests).
- "a recorded Gradle output of a two-project build yields the inter-project dependencies and the source sets": `GradleDiscoveryOutputParserTest` — order `mutation-after`, `pm-core/maven-2026-12-13-125846.log` (project reference left un-normalised, 30 s after `ac869f7e`).
- "a truncated output is a diagnostic, not an empty list": both parsers' `UnreadableOutput` cases — order `mutation-after`, the two runs above.
- "the fixtures are plain files of real tool output with the tool version and the recording command named in `PROVENANCE.txt`": `PROVENANCE.txt` names Maven 3.9.16 and Gradle 9.9.4, their commands, the recording files (`pm-core,pm-workflow,pm-runtime/maven-2026-12-13-090300.log`, `.plan/temp/gradle-fixture-{,-app-,-lib-}recorded.txt`) and every trim; met. The Gradle fixture was transcribed from the documented format in the first attempt and **recorded with Gradle 9.9.4** after the first self-review round; the transcription is gone.
- "each fails at `5e1cef34`": `pm-core/maven-2026-12-13-114202.log`, "Klasse DiscoveryJobOutput ist nicht vorhanden"; met.

**D3 — the write into `module_discovery`, the record of a job that could not run, and the documentation (commits 4b800d43, 1f1c852d, 3e62166d, ac869f7e).** Met.
- "a recorded ran result reads back from `derived-facts.json` and validates against the schema": `DiscoveryJobFactsTest.WritePath.writesARanResultThatValidates` — order `mutation-after`, `pm-core/maven-2026-12-13-120603.log`; green at `4b800d43` (`pm-core/maven-2026-12-13-093125.log`, 8 tests).
- "a timeout result reads back with its outcome and no dependencies": `recordsATimeoutWithoutDependency` — order `mutation-after`, same run.
- "a second write of the same key is a no-op": `isANoOpForTheSameKey` — order `mutation-after`, same run.
- "the job facts of a vanished module are gone after the next write": `dropsTheJobFactsOfAVanishedModule` — order `mutation-after`, same run.
- "each fails at `5e1cef34`": `pm-core/maven-2026-12-13-114202.log`; met.
- Its documentation clause is delivered: ADR `core-discovery/006`, the guide sections, the spec condense, the watch amendment, the package file and the Traceability rows.

The spec's Done-when text says "tests first": the tests were written beside the implementation and the failing runs are `mutation-after` (the mutation of the committed fix), which the lane's evidence rule admits and which the PR body states per Done-when.

Per-head test runs against pushed heads (merge head `5bc7157e`, then `5e1cef34`-based evidence): `verify` `default/maven-2026-12-14-005314.log`, `verify -Pcoverage` `default/maven-2026-12-14-010416.log`, `verify -Pintegration-tests -pl pm-core -am` `pm-core/maven-2026-12-14-011547.log`; earlier heads `3e62166d` (`-120651`, `-122433`, `-123527`, `-124619`), `4fcbcbe2` (`-134748`, `-140417`, `-141546`, `-142802`), `21398498` (`-211152`, `-212654`, `-213805`, `-214926`) and `1aed0fe8` (`-221538`, `-223538`, `-224951`, `-230153`) each carry the four green runs.

## 2. Personas and skills

- Persona `persona-implementer` for the production code and the tests of all three deliverables (the spec's `Persona: implementer`); `persona-code-reviewer` for every self-review round and for the triage of every review comment; `persona-documenter` for the documentation of D3.
- D1 and D2 skills: `pm-dev-java:java-core`, `java-null-safety`, `java-lombok`, `javadoc`, `junit-core`, `pm-dev-java-cui:cui-testing`. D3: the same without Lombok, plus `pm-documents:ref-asciidoc`. All were read before their deliverable's work and are the ones the spec named; `skills added: none` (no surface drift).

## 3. Hypotheses

- "the `job_id` of a job that never started has no value of the pattern — verify-first at the job record's id allocation": **confirmed** — `JobRecordStore.allocate` draws an id only when a job writes its first record (`pm-core/src/main/java/de/planmarshall/core/store/JobRecordStore.java:188-205`), so a job that never started is recorded under the reserved id `b-0000000000000000` (`DiscoveryJobFacts.RESERVED_JOB_ID`, ADR `core-discovery/006`).

## 4. Findings

Self-review (four rounds; round 4 reported nothing open):
- Round 1, 15 findings — the blocking one: the Gradle fixture was transcribed, not recorded (fixed by recording Gradle 9.9.4); high: two writers dropped each other's job facts, a `ran` job wrote an empty edge set for an unreported module, an enrolled npm job's key ignored its descriptors; medium: three stale doc statements, a stale watch leg, an unsupported evidence order; low: a path guard, a test prefix, the template name, a dead `notRan`, dead branches, unused test parameters. All fixed in `3e62166d`/`bf898414`, with the Gradle recording and the post-commit mutation runs.
- Round 2, 11 findings — the spec still promised an applied-plugin fact no compiled template produces, `reported: true` untested, alternating writes derive twice (now stated in the ADR), an absolute listing path accepted, stale Javadoc, an untested bracket rendering, the guide's npm set, PROVENANCE precision, the ADR's plugin-id wording, the spec's keying sentence. All fixed in `ac869f7e`.
- Round 3, 3 findings — a broken ADR sentence, a wrong cost claim, an incomplete catalog guard. Fixed in `4fcbcbe2`; the operator chose a fourth round.
- Round 4: `self-review: clear`.

CodeRabbit (required reviewer): 12 inline findings in the first review, all fixed or answered with a stated reason (the reserved-id residual), and 5 in the second review, all fixed in `2b6de33c`/`48cc74b5`/`7f5e3577`/`21398498` — the build-system-qualified key, the identifier-first match, the `groupId:artifactId` identity, the template-digest group boundary, the constraint exclusion, the explicit plugin id, the per-project and per-module completion diagnostics, the path-stable carry, the outcome in the input digest, the expression catalog and the whitespace-tolerant import count. Every thread carries a reply and is resolved.

Sonar (the pull request's new code): 14 → 2 → 1 → 0 open; the quality gate passed on the merge head; the dismissal flag was never used (no lane dismissal).

The one deviation reported during the run: the D2 Done-when's "recorded" wording was first met with a transcribed Gradle fixture; the recording replaced it in the same run, before the pull request was opened.

## 5. Reviewers

- `coderabbit` (required, quota-limited, `review_complete_after_handling`): reviewed `4fcbcbe2` (qualifying review with its `final_review_risk_coverage` marker), then re-reviewed `7f5e3577`, `21398498`, `5a5c35ec` and answered in-thread after the fixes; the standing authorization applies and the review gate was re-read on the merge head (`all_handled`). Trigger history: `@coderabbitai review` at 14:30, 18:53, 18:57 and 21:19 UTC; the rate-limit windows were waited out with `ci pr wait-for-comments`, no operator question was needed for the quota.
- `sourcery` (optional): refused on quota ("10,000 reviewed lines used, resumes 21 December"), recorded; it does not gate.

## 6. Operator questions

1. "The self-review reached the 3-round limit … How should the run proceed?" — options "Accept the three fixes, no fourth round" and "Run a fourth review round"; selected **"Run a fourth review round"**. The fourth round reported `self-review: clear`.

No free-text operator message beyond the run's start command.

## 7. Rule check

- `guard: none on this harness (unenforced)` — the resolve result reported no guard for the opencode harness, so no guard-log line exists and no "all kept" claim is made.
- Rule breaks by the run: none known. Two mechanical slips were caught and reverted inside the run without a tool refusal: an `edit` of `MavenDiscoveryOutputParser` in round 2 that produced a no-op, and a `perl -pi` on `DiscoveryJobFactsTest` that removed two `.buildSystem(...)` lines (both re-established with the edit tool; the suite was green afterwards). Shell file operations issued by the run: the `cp` of the five tests into the base tree and the `rm` of those copies plus the owner marker, both the sanctioned base-sha recipe; no other shell read/list command.
- Routed builds: every build ran through the resolvable build command with `mechanism=in_process_fallback` (`build_server: disabled`); no routed build was used, so no fallback or launch-fault retry applies. A `killed` job did not occur.
- Spec read: `spec_source: ledger_worktree`, no `spec_differ` marker.
- `executor-skew`: `match` (executor 0.1.2266, lane 0.1.2266) at the run's start and at the landing resolve.
- Base tree: created, used, restored and removed (`cleanup_owed=false`); the worktree was removed with `git worktree remove` after a clean `status --porcelain`, the branch pruned locally and remotely, and the main checkout updated with `switch-and-pull` (0a7eacaa → 7e80ec14).

## 8. Build server

- Setup preflight: `disabled` (project not registered, no daemon probe).
- Per-mechanism: `in_process_fallback` for every build; `daemon_longpoll` 0.
- Fallbacks: every build took `resolved=in_process, reason=disabled` (the project is not enrolled), recorded per build; no degraded-per-build answer and no launch-fault retry.
- `killed` jobs: none. The one environment failure (pm-runtime `LspClientTest.stubborn`, `START_FAILED … PT5S`) was in a module this plan does not touch and passed on a re-run (`pm-core/…`? `pm-runtime/maven-2026-12-13-103511.log`).
- `runtime_stamp_reason`: none reported by the resolve.

## 9. Residue

- Owed outside (R24), named in the pull request and the package file: the registration and lazy start of the two discovery jobs under the job runtime with a `build` job's confinement, the capture of the build-environment and user-settings digests, the call of `DiscoveryJobFacts.write` with the job's recorded output, and the test that a discovery job never starts outside the job runtime — all `plan-marshall/plan-marshall-mcp`.
- Residual accepted by a stated reason: the reserved job id `b-0000000000000000` is not excluded by `JobRecordStore.allocate` (probability 2^-64); the exclusion belongs to that class's owner and is recorded in ADR `core-discovery/006`.
- The compiled templates state no applied plugin (Maven prints none, Gradle 9 prints `plugins: Plugin collection`), so `plugins` is empty for both; stated in the specification, the guide and the ADR.
