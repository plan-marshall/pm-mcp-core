envelope_version=1
sender_type=plan
sender_id=rb-v2-268-remainder-of-125-generators-statements-parity-limits
epic=pm-mcp-core-m2-m4-v2
kind=landing
created=2026-12-08T11:03:38Z

# PLAN-V2-268 landing

```landing-facts
schema=landing-facts/1
plan_id=rb-v2-268-remainder-of-125-generators-statements-parity-limits
epic=pm-mcp-core-m2-m4-v2
pr=#802
merge_state=merged
cleanup_owed=false
deliverables_total=6
deliverables_done=4
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2247
steps=setup:done,implement:done,build-gate:done,self-review:budget-exhausted,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
```

guard: none on this harness (unenforced).

Standing rules: read r8 (the spec names r6; r7 and r8 amend R05, R12 and R22 for the orchestrator, not for this run). Rules applied: R02, R05, R06, R07, R08, R10, R11, R13, R14, R15, R17, R18, R19, R20.

Spec read: `spec_source: ledger_worktree`, no `spec_differ` marker. Executor skew: `match`, executor and lane both `0.1.2247`.

Ship: the plan landed in ten pull requests, each merged through the merge queue: #762 (Deliverables 1 and 2, from PLAN-V2-125), #769, #776, #780, #781, #785, #790 and #801 (Deliverable 3), #787 (Deliverable 4), #795 (Deliverables 5 and 6), #802 (the carried Deliverable-2 point). The last merge is `b170aeb0ef0468a48845b460181e085aeb48568c` (#802).

## Deliverables

1. **Met (landed in #762, `f2753c00d`).** D1's tests were landed by PLAN-V2-125's own first pull request; this spec owes nothing of it. Order: `none` (nothing re-run here; the evidence gaps are in `landings/PLAN-V2-125.md`).
2. **Met.** The one point #762 left open is the per-component inequality of `LoadedProfile`. `LoadedProfileContractTest.shouldDistinguishOneComponent` (`pm-core/src/test/java/de/planmarshall/core/profile/LoadedProfileContractTest.java:73-109`) adds the four cases (harness id, set, state, verification record), each variant different by construction. Order: `mutation-after`. Failing run: `LoadedProfile.equals` mutated to drop `&& state == otherState`, `shouldDistinguishOneComponent` failed (log `b78231ed9d1045a59cc8030f8c1e4b49`, 1 failure of 6); reverted and green at `37a33cc3`; merged as #802 (`b170aeb0`).
3. **Met.** `CoreGenerators.lowerCaseWords` (with `WordGeneratorTest`) and `WorkflowGenerators.identifiers` (with `IdentifierGeneratorTest`) are the repeated expressions; no lower-case word helper remains in the 21 `core.store` classes or in `core/spi`; `PunctuatedTextGeneratorTest` now pins the bounds and the punctuation. The class-load draws of the fixture hubs move into `@BeforeEach`/per call (`TaskFixtures:55`, `WorkerStateCodecTest`, `ConsultationFixtures`, `UnitFixtures`, `QuestionRecordCodecTest`, `FindingTest`, `ValidationFixtures` in #790; `RoleFixtures:64`, `QualificationFixtures:79`, `ProfileFixtures`, `EndpointProfileFixtures` in #801), and a provider that builds a fixture reseeds at its start. The counts are in #801's body (`static final .*Generators\.` in `pm-core/src/test/java`: 255 before, 226 after; `pm-workflow`: 16 unchanged) with the counting command; every remaining static line keeps its one-line reason in the code. Suites green at every pushed head. Order: `none`.
4. **Not met as written.** (b) the named dead controllers are resolved; (c) the eight `core/build` classes carry the golden-data line; (d) the four `@GeneratorsSource` sites are decided in #787's body; the two depth classes are reported. But (a) is incomplete: `EnrolmentCodecTest` keeps its blanket statement ("Every datum in this class is a contract", `pm-core/src/test/java/de/planmarshall/core/store/EnrolmentCodecTest.java:59`) over budget literals built in `canonicalOrder` (`:216-218`), although the spec names exactly that map. And (e) the per-class table covers the touched classes and the two depth classes only, not every class of both test trees — #787's body reports that clause not met. Order: `none`; the evidence is #787's body and this finding.
5. **Met.** `AuditSchemaParityTest.rejectsWhatTheCodecCannotWrite` rejects an undeclared member, a value outside an enumeration and a missing required member; `MetricsSchemaParityTest` covers `workerIdleRow` (members, required, enumerations) with its controls, and the `TASK_ROW`/hash/commit/id literals and instants are drawn with contract notes. Order: `mutation-after`; failing runs at `a857bf25d` against a scratch accept-all validator and against a scratch schema edit (logs `maven-2026-12-07-052639.log`, `-052714`, `-052742`, `-052758`), all green after the revert. Merged as #795 (`48b0297a`).
6. **Not met as written.** (c) the unreachable second disjunct is reached through `ProjectUnitLoader.exceedsByteLimit` with a test; (d) the guide and the package text name `LimitProperties`; (b)'s messages name the resource and the key for a malformed escape in a *value* and for an overflow. But (a) fails the clause it was written for: the constant tests compare the constant with the seam's output for the same resource, so hard-coding all three constants to today's values leaves 250 tests green (reported in the run, log `maven-2026-12-07-052831.log`) — the run already graded it not met as written. And (b) is incomplete for a malformed escape in a *key* (finding A below). Order: `mutation-after` for the message cases (logs `maven-2026-12-07-052954.log`, `-053017`).

## Personas and skills

- Production-adjacent work (`LimitProperties`, `ProjectUnitLoader`, `UnitFrontmatterReader`, `UnitLimits`): `persona-implementer`.
- Test work (the sweeps): `persona-module-tester`.
- No trust boundary, no HTTP, no secrets, no documentation-only step.
- Skills read as standards: `pm-dev-java:java-core`, `java-lombok`, `java-null-safety`, `javadoc`, `junit-core` and `pm-dev-java-cui:cui-testing` (the six every deliverable names); `pm-dev-java:java-cdi` was not needed (no CDI change).
- Self-review: `persona-code-reviewer`.

## Hypotheses

- "Which assertion of `WaiverDeclineTest`, `AnswersTest` and `IntentRecordTest` is a persisted or parsed round trip" — resolved while D1 landed (#762); not re-read here.
- "The number of static draws that influence no assertion (and so may stay with a reason) is unknown until each file is read" — resolved: the hubs were converted, the remaining static lines keep a one-line reason in the code; the sweep's counts are in the D3 PR series.
- "A seam for 6(a) can be a package-private method without a new public type; if it cannot, the outline asks (R07)" — **refuted**: the implementation added the public `UnitLimits` type (`pm-workflow/src/main/java/de/planmarshall/workflow/dsl/UnitLimits.java:22`). The type was needed because `ProjectUnitLoader` lives in `workflow.unit` and reads the resource of `workflow.dsl`; the ask R07 requires was not recorded. Reported as finding C.
- The `ShouldHandleObjectContracts` hypothesis (the library's single-instance arm) — not re-read; the new D2 case is required whatever the library does, and it is independent of the library.
- The verify-first clause — followed at setup: the run listed the open pull requests and re-read the files at the head; no open PR touched the surface at the start.

## Findings

Self-review round 1 (after the merges, over the whole footprint). All are reported, none fixed here: the plan's pull requests are merged, and the lane's scope closed with them. The disposition of each is for the orchestrator's analysis.

- **A (major, defect)** — `LimitProperties` still loses its diagnostic for a malformed escape in a **key**. `offendingKey` (`pm-core/src/main/java/de/planmarshall/core/config/LimitProperties.java:76-93`) decodes the key through `decodedKey` (`:158-175`), which at `:166-168` calls `Integer.parseInt(raw.substring(index + 2, index + 6), 16)` without the guard `consumedByEscape` applies; a key such as `pm.core.test.key\u00ZZ` throws `NumberFormatException` and a truncated `\u00` throws `StringIndexOutOfBoundsException`, both escaping `read` instead of the `IllegalStateException` naming the resource and the key (`:24-28`, `:41-42`, `config/package-info.java:16-18`). The new fixtures put the fault in the value only (`malformed-limits.properties:5`). This is the failure class D6(b) set out to remove, for a reachable input.
- **B (major, false claim)** — D4(a)'s statement is still false in `EnrolmentCodecTest`: the class comment at `:59` says "Every datum in this class is a contract" while `canonicalOrder` builds the budget map from the literals `"git:fetch"`, `"maven:verify@pm-core"`, `60L`, `900L` (`:216-218`) — the map the spec names in D4(a).
- **C (major, process)** — a new public production type was added without the ask R07 and D6(a) require: `pm-workflow/src/main/java/de/planmarshall/workflow/dsl/UnitLimits.java:22` (with the resource and the three keys). It is documented in `workflow-dsl.adoc:28-30`, so it is intentional, but neither the Expected Surface nor the run record carries the ask, and no ADR was opened.
- **D (minor, false claim)** — `core-config.adoc:51-52` says "a test proves it takes the value of the resource it is given rather than a fixed one"; the tests prove the seam, not the constant — a constant hard-coded to today's value passes them (finding E).
- **E (major, test that cannot fail for its Done-when)** — the D6(a) constant tests (`UnitFrontmatterReaderTest.java:1026-1054`, `ProjectUnitLoaderTest.java:106-119`) compare `MAX_*` with the seam's output for the same resource; their names claim the constant, their bodies test the seam.
- **F (minor, false claim)** — `pm-workflow/src/test/java/de/planmarshall/workflow/testing/generators/package-info.java:12-15` still says "one `TypedGenerator` per workflow type" although the package now also holds the text generator `IdentifierGenerator`; the `pm-core` sibling package text was corrected, this one was not.
- **G (minor, weak test)** — `LimitPropertiesTest.java:85-97` asserts only that the refusal names the key and the resource, strings the absent-key and non-numeric refusals also carry; repairing the malformed escape in the fixture, or dropping the overflow key, leaves `aMalformedEscapeFails` and `aResourceValueAboveTheIntRangeFails` green.
- **H (minor, false claim)** — `MetricsSchemaParityTest.java:38-42` still describes only the task row; the `workerIdleRow` parity added for D5(b) is undocumented in the class Javadoc, and the two "negative controls" (`:251-268`) drive the shared `SchemaParity` helper rather than the worker-idle side.
- **I (minor, clause)** — the plan's final Done-when says "no `.properties` file changes", but D6 added six new limit fixtures and extended the two `alternate-limits.properties` files. No shipped limit changed; the literal clause does not hold.
- **J (info)** — `ChangeLedgerSchemaParityTest.java:175-190` asserts `diffs.contains(...)` rather than exact list equality (as `MetricsSchemaParityTest` does); a helper returning extra diffs still passes. Not attributable to this work without the diff; noted as a residual weakness.
- **K (info)** — double blank lines inside the import blocks of `IdentifierGeneratorTest.java:19-20` and `TaskProtocolReOfferTest.java:29-30`; the pre-commit gate would normalise them.

Review-cycle findings (all fixed before their merge, each thread replied to and resolved): #769 one inline (generator Javadoc); #780 two inline; #787 two inline (the assembled log and the category directives); #795 four inline (the escape diagnostics) plus nine Sonar issues; #801 three inline (two controllers, the digest table's provider draws — one answered with a reason, two refusal tables). #790's review was obtained only after five quota refusals, by closing and re-creating it as #776.

## Reviewers

- coderabbit (required, quota-limited, `review_complete_after_handling`): reviewed every merged head — #762, #769 (`3ae832d9c`), #776 (`5e2bbdd`), #780 (`18d94d6`), #781 (`73d8ca97`), #785, #790 (`a1e821d7`), #787 (`c0c706556`), #795 (`8c5a773a5`), #801 (`d46994df`, then `438b007f`), #802 (`6a702a60`). Refusals and waits: #771 five refusals then closed and re-created as #776; #788 four refusals then re-created as #795; #781 and #800-window waits recorded; all waits at the 90-minute policy, none shortened. #802's merge head carried only a `kind=unchanged_files_carry_forward` marker naming the reviewed `6a702a60`; the operator selected "Merge on the recorded review", then `origin/main` moved with production changes and CodeRabbit reviewed the new head (`d870bbaf`) with no findings, so the final gate passed without a bend.
- sourcery (optional): refused every pull request — its monthly 10,000-line allowance is exhausted until 2026-12-21. It is optional and gated nothing.

## Operator questions

1. "How should I deliver it?" (PR strategy) — options "Three PRs by deliverable, as the spec says" / "One PR" / "Five PRs by package sweep"; **selected "Three PRs by deliverable, as the spec says"**.
2. "How do you want the review gate handled?" (CodeRabbit's hourly quota) — options "Wait out each 90-minute window" / "Merge the rest without per-PR review" / "Stop after the next reviewed PR"; **selected "Wait out each 90-minute window"**.
3. "How should the review gate proceed?" (#776, six refusals) — options "Stop and report the blocker" / "Keep waiting in 90-minute cycles" / "Merge without the bot review"; **selected "Keep waiting in 90-minute cycles"**.
4. "D3(c) hub conversion scope" — **selected "Convert all hubs in this run"**.
5. "How should the merge be handled?" (#802, the carry-forward marker) — options "Merge on the recorded review" / "Keep waiting for a new review" / "Stop and report the blocker"; **selected "Merge on the recorded review"** (the head then received a fresh review, so the selection was not exercised).
6. Earlier in the run, the strategy question above was the only one before the first PR; the free-text messages were none.

## Rule check

- guard: none on this harness (unenforced) — no guard log exists to read, and nothing is claimed as enforced.
- `spec_source: ledger_worktree`, no `spec_differ`. `executor-skew: match` (`0.1.2247`).
- **Deviations of this run, stated once:** (1) the self-review round ran at the end of the run, after the pull requests had merged, not before each PR — the resume across many PRs left it out; round 1 is reported above with its findings open (`self-review: budget-exhausted`). (2) In a few places a file was read through `git show`/`git diff` or a build log through `tail` instead of the file tools. (3) The pre-commit gate's mass import rewrite (313 files) was discarded once with `git apply -R` of a saved patch, and its `pm-runtime` rewrites were reverted per R16; the `pm-workflow` rewrites were committed. (4) Finding C: a public type was added without the R07 ask. (5) The D3 deliverable was delivered in six pull requests by package rather than the three the Standing Constraints sketched, because CodeRabbit refuses a pull request over 100 files.
- R18 (Sonar): every merged head was read; the only new-code issues were fixed before the merge (#795 nine issues, #790 two, #802 one); every final read is `0` confirmed.

## Build server

- Setup preflight: `ready`.
- Every build of this session ran `daemon_longpoll`; one earlier build (recorded in the progress) fell back `in_process_fallback` with reason `unreachable` when the daemon was momentarily unavailable.
- One daemon supervisory bound expired (`pm-workflow` module-tests, 300 s floor) after 3682 tests passed with 0 failures; recorded, not resubmitted on the same bound.
- One submit waited `queued_behind` for 327 s and then ran. No `killed` job.

## Residue

- Deliverables 4 and 6 are not fully met (the per-class table and the constant guard of D6(a)); the five findings A–I are open, with A and B the ones that matter for correctness.
- The malformed-escape contract of `LimitProperties` is half-covered (value, not key).
- D3 shipped in six pull requests; the 100-file review limit is the cause.
- The plan's final "no `.properties` changes" clause did not hold for the test fixtures it added.
- CodeRabbit's per-hour quota dominated the run's wall time; the closes/re-creations are recorded per pull request.
