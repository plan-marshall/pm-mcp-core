envelope_version=1
sender_type=plan
sender_id=rb-v2-259-closeout-of-209-216-214-parity-pins-and-boundary-tests
epic=pm-mcp-core-m2-m4-v2
kind=landing
created=2026-12-08T10:08:38Z

```landing-facts
schema=landing-facts/1
plan_id=rb-v2-259-closeout-of-209-216-214-parity-pins-and-boundary-tests
epic=pm-mcp-core-m2-m4-v2
pr=#804
merge_state=open
cleanup_owed=false
deliverables_total=16
deliverables_done=6
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2247
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:blocked,merge:n/a
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

guard: none on this harness (unenforced)

## Deliverables

Deliverables 1 to 6 are delivered on #804 (head `5de5d69e`). Deliverables 7 to 16 are **not delivered**: the
operator's decision of 2026-12-08 was to land the tested half as a scoped pull request and leave the rest, three of
which are production behaviour changes, to a follow-up. The pull request stays **open** on the operator's decision of
2026-12-08: the required reviewer is rate-limited and holds no review, so the merge gate cannot be passed.

| # | Verdict | Test | order | Failing run | Commit |
|---|---|---|---|---|---|
| 1(a) | met | `PlanInstanceHeaderTest.deliverableRemovedIsNoFallbackCause` | mutation-after | 5a2540f9, `48fb1e5380e940f29da75407a2c29e52.log` | d0ef0de4 |
| 1(b) | met | `GapRecordSchemaParityTest.causeOutsideTheEnumerationIsRefused`, `.causeIsRequired` | mutation-after | 5a2540f9, `2755945e545d42599f0b025cfb71915a.log`, `5e2e0782c4154a60b2ce6eac15933f16.log` | d0ef0de4 |
| 1(c) | met | `GapRecordSchemaParityTest.gapCausesAreTheSpecificationsList` | mutation-after | 5a2540f9, `47c10e8cc76044e890c964695525d28d.log` | d0ef0de4 |
| 1(d) | met | `PlanInstanceHeaderTest.fallbackCausesAreTheGapCauses` | mutation-after | 5a2540f9, `6ce935a9f7cf411d85b52219210a0056.log`, `dd800e25488043d4a0391046255481d8.log` | d0ef0de4 |
| 1(e) | met | rename of `newMergePathFallbackCausesValidate` to `newMergePathFallbackCausesAreListedAndWritten` | none | — | d0ef0de4 |
| 1(f) | met | `GapRecordSchemaParityTest.baselineRedCauseIsDescribed` | test-first | d0ef0de4, `e43c4daf171f46db840e1ef502183808.log` | 5a2540f9 |
| 2(a) | met | `OutlineRecordTest.refusesNullMembers` | mutation-after | 0521eb39, `b0ae787eee4c4f6fb518d403ff43857f.log`, `548ac8a4bc1242aeb3d9848a69581189.log` | ac7ce3db |
| 2(b) | met | `OutlineSchemaParityTest.revisionRequiredMembers`, `.affectedFileRequiredMembers`, `.verificationRequiredMembers` | mutation-after | 0521eb39, `6e5b80673a864235a81a7e1ce81638e1.log`, `d248af5be4bc4cc49f224089212c566c.log`, `78d495750f7d490ca58f3d1e43c8ce5c.log`, `186bd51cc79c4393906a2bf879d54346.log`, `cecd3554f62345aaa0e062c08aaac6d2.log`, `12d29ccb21d544ddb13a74cba778ddef.log` | ac7ce3db |
| 2(c) | met | `PlanOverridesSchemaParityTest.baseBranchDescriptionNamesItsWriters`, `WorkflowStatusSchemaParityTest.mainShaDescriptionNamesItsRestampers` | mutation-after | 0521eb39, `fe3d4b5282464c6e838d5074e308b957.log`, `a66dab50a593429fa6670706dd8a69e6.log` | ac7ce3db |
| 2(c) | met | `RemovedSchemaMembersTest.abandonedClauseNamesTheMergedWithAnotherHeadObservation` | test-first | ac7ce3db, `e43c4daf171f46db840e1ef502183808.log` | 0521eb39 |
| 2(d) | met | `CoverageParseResultTest.namesTheFormatAndReason` | none | — | ac7ce3db |
| 3(b) | met | `core-store.adoc` gap-record paragraph | none | — | af9901bb |
| 3(c) | met | ADR `core-store/006` and the `RemovedSchemaMembersTest` Javadoc: no `the same nine keys`, no `Eight cases` in `pm-core/doc`/`pm-core/src/test` | none | — | af9901bb |
| 3(d) | met | `OutlineSchemaParityTest` Javadoc, `PlanOverrides.UpdatedBy`, the class Javadoc wrap | none | — | af9901bb |
| 3(a) | dropped | the binding re-ground record of 2026-12-04 (PLAN-V2-224 shipped; `store-schemas/14:57` states the server channel). The Done-when clause that names it is void with it; the three sentences are true at the head and unchanged | none | — | — |
| 4 | met (answer B) | ADR `core-store/092`, `identifiers/01:40,54,60`, `core-store.adoc:1839-1843`, `PM-WATCH-STORE-42` | none | — | 3b59ad53, 5de5d69e |
| 5 | met | `LockKeyTest.entryFormBoundaryCounts`, `.entryFormWithANonHexTailIsAPlanId`, `JournalScopeTest.entryFormRefused` | mutation-after | 23515452, `e41be90684c6472fb8e979acc083f117.log` | 23515452 |
| 5(c) | settled at the head | `JobLogTest.logBackAtTheFirstLengthIsComplete` already names the documented limit; nothing changed | none | — | — |
| 6 | met | `LockKeyTest.entryFormBoundaryCounts` (refusal text); `QuestionLogRecordReader:92-97`, `JobLog:249-257`, `PmExecLauncher:246-252` | mutation-after | fb312564, `1c799b283036441590140707d63902a7.log` | fb312564, 5de5d69e |
| 6(d) | holds at the head | `JobLogTest:509-529` matches what `truncated(remaining, size)` says for the second guard; the production message is unchanged, as the deliverable requires | none | — | — |
| 7 | **not delivered** | the operator's scoped-PR decision | — | — | — |
| 8 | **not delivered** | same | — | — | — |
| 9 | **not delivered** | same; the fix the operator decided on 2026-11-28 is owed | — | — | — |
| 10 | **not delivered** | same | — | — | — |
| 11 | **not delivered** | same (11(b) is settled at the head) | — | — | — |
| 12 | **not delivered** | same | — | — | — |
| 13 | **not delivered** | same | — | — | — |
| 14 | **not delivered** | same; the operator's answer A (pin the merged variant) is owed | — | — | — |
| 15 | **not delivered** | same | — | — | — |
| 16 | **not delivered** | same | — | — | — |

Per-head test runs: `verify -Ppre-commit -pl pm-core -am` 6222 tests, `verify -Ppre-commit -pl pm-workflow -am`
9517 tests, `test -pl pm-runtime -am` 9811 tests, green at `ea93b6fe`; CI green at `5de5d69e` (build, integration tests,
dependency review) and the two targeted runs green after the self-review fixes.

## Personas and skills

- Personas applied: `persona-module-tester` for 1, 2 and 5; `persona-documenter` for 3 and 4; `persona-implementer` for
  6; `persona-code-reviewer` for the self-review round and for triaging every PR comment.
- Domain skills read: `pm-dev-java:java-core`, `pm-dev-java:junit-core`, `pm-dev-java:javadoc`,
  `pm-dev-java-cui:cui-testing`, `pm-documents:ref-asciidoc`. No skill added for surface drift.

## Hypotheses

- "the composition line `newMergePathFallbackCausesValidate` builds is a complete record that validates": **not
  pursued**. `SchemaValidation` lives in `pm-core`'s test tree and is deliberately not part of the published
  `pm-core:tests` artifact (`pm-core/src/test/java/de/planmarshall/core/SchemaValidation.java:28-31`), so the
  `pm-workflow` test cannot call it; 1(e) took the rename branch.
- "the first deliverable of `OutlineFixtures.valid()` carries an affected file and a verification entry": **confirmed**,
  `pm-core/src/test/java/de/planmarshall/core/store/OutlineFixtures.java:54,57`; the nested walks are non-vacuous and each
  new test asserts its list is not empty.
- "the module-tests run of the merge head failed once on `CoverageParseResultTest`": **not readable from git**; 2(d)
  rests on the generator's draw, and `Generators.nonBlankStrings()` replaces the one-character draw.

## Findings

Self-review round 1 (`persona-code-reviewer` lenses), all disposed:

- **Dead link in ADR 092's Source** (major): the `runtime-model/01-processes-and-transport.adoc#event-streams` link
  pointed at a tree this repository does not hold. Fixed in `5de5d69e` — the entry-id row of the identifier registry is
  the in-repo place that states the reader's scope.
- **ADR 092 Source lacked the pull-request link and the amendment stamp** (minor): both added in `5de5d69e`.
- **`JobLog.readWhole(FileChannel, long)` claimed a guard order the code does not have** (minor): the second `size()` is
  asked before the completeness of the content. The false "in this order" is removed in `5de5d69e`.
- **1(f)'s pin read the whole cause description** (minor): now scoped to the `baseline_red` clause, `5de5d69e`.
- **2(c)'s prose-pin marker missing on one of the three pins** (minor): added, `5de5d69e`.
- **`core-store.adoc` lock-key paragraph over-wide line** (minor): rewrapped, `5de5d69e`.
- **3(a)'s Done-when clause** (minor): the premise was settled on `main` before the branch was cut, so it is reported
  above as dropped by the binding re-ground record, not as a defect.
- **5(c)'s premise** (minor): the head already names the documented limit; recorded as settled, nothing changed.
- Minor and info findings left in the record, not delivered: the `JobLogTest` production message still says "10 were
  already read" for the second guard (the deliverable forbids changing it); `JobLog` now states the three comparisons in
  two paragraphs that differ slightly (deliverable 16(b)'s surface); `LockKey.mailbox` still reports the parameter name
  `planId`; `PlanOverrides.UpdatedBy`'s "a write through none" is vaguer than the text it replaced;
  `runtime-question.adoc:57-60` still says "disjoint" without the lock-key scoping; `JournalScopeTest` asserts the
  exception type only.

Sonar: at `ea93b6fe`, 3 open issues (`java:S6213`, `record` as an identifier in `OutlineSchemaParityTest`), fixed in
`4fd62fcc`; re-read at `5de5d69e`: 0 open issues, 0 hotspots, quality gate passed.

PR comments: 11, all reviewer quota notices or my own triggers; no review thread, no review body, no finding.

## Reviewers

| Reviewer | Required | Outcome | Head | History |
|---|---|---|---|---|
| coderabbit | yes | refused on quota | 5de5d69e | trigger 07:41Z refused (38 min), 90-minute wait, trigger 09:16Z refused (49 min), escalated `full review` 09:17Z refused; no review on record, so `review-gate` answers `required_review_missing` |
| sourcery-ai | no | refused on quota | — | 10,000 reviewed lines for the month, resumes 2026-12-21; optional, does not gate |

## Operator questions

1. "do the six other copies of the id grammar apply the entry-form reservation?" — options (B) state it (Recommended),
   (A) apply it in all six; selected **(B) State it**.
2. "does the landing pin also find a variant merged without a sub-workflow call?" — options (A) pin the merged variant,
   (B) keep the limit documented; selected **(A) Pin the merged variant** — not implemented, deliverable 14 is not
   delivered.
3. "deliverables 1-6 are done; 7-16 remain and include three production behaviour changes — how should I proceed?" —
   options land 1-6 as a scoped PR (Recommended), continue through all 16, docs and tests only; selected **Land 1-6 as a
   scoped PR**.
4. "the required reviewer CodeRabbit is rate-limited and holds no review; CI, verify and Sonar are green — how should I
   proceed?" — options stop with the PR open (Recommended), keep waiting in 90-minute cycles, merge without the review on
   your selection; selected **Stop with the PR open**.

Free text: none.

## Rule check

- `guard: none on this harness (unenforced)`; no guard log line exists and "all kept" is not claimed.
- Spec read: `resolve` read the ledger-worktree copy (`spec_source: ledger_worktree`); no `spec_differ` marker.
- `executor-skew`: `match` at 0.1.2247.
- Builds: the routed `verify` hit the daemon's supervisory bound (`timeout_used_seconds` 381, `timeout_source: learned`);
  the split form ran `in_process` and one `pm-workflow` run was cut by a learned 347-second bound before I raised it with
  `--timeout 1500`. Step 2 targeted runs after that also ran `in_process`.
- Violations of the lane's rules that I own: two early build calls ran without `--project-dir` (the first ran in the main
  checkout against unmodified sources and produced no claim; the second was repeated correctly against the worktree);
  one `cat` of `pm-core/target/assertion-message-violations.txt` was a shell file read; the first `review-gate` call
  carried `--disposition none`, which the verb refused as `disposition_unparsable` (no finding existed) and was repeated
  without it. No `git grep` outside the spec's own Done-when greps; no temp file outside `.plan/temp/`; no repository
  file edited in the main checkout.
- Commit order: `required` (the Standing Constraints make 1(f) and 2(c) fail before their description changes); each red
  test went in its own commit before its description change.
- The self-review round ran after the PR was opened, not before it: the PR was created once the build gate was green and
  the round was dispatched immediately after; its findings were fixed in `5de5d69e` and CI re-run on that head.

## Build server

- Setup preflight: `ready`. Builds after the bound expiry ran `in_process_fallback`; the two routed builds that completed
  ran `daemon_longpoll`. No `killed` job. Fallbacks: one `verify` bound expiry (split form), one learned-bound timeout
  (raised with `--timeout`). No launch-fault retry.

## Residue

- **The merge is not done.** The only failing condition is the required reviewer: `review-gate` answers
  `required_review_missing` for `coderabbit`, and neither the `review_complete_after_handling` exemption nor the standing
  authorization applies because no qualifying review is on record. The operator chose to leave #804 open.
- **Deliverables 7 to 16 are not delivered.** The follow-up needs, in order: the composed-vector text and tests (7, 8);
  the residual fix (9, decided FIX — anchor from the right when the next slot is a known value, refuse
  unknown-literal-unknown at validation); the PLAN-V2-187/201/258 residue (10, 11a, 12); the PLAN-V2-265 closeout (13);
  the landing pin (14, decided A — pin the merged variant); the parser vocabulary (15); the question-log scope (16).
- Owed outside this repository: the assembly's plan-id derivation refuses an entry-form id (owner-register E31), now
  recorded in `PM-WATCH-STORE-42`.
- The worktree `.plan/local/worktrees/v2-259-closeout-of-209-216-214-parity-pins-and-boundary-tests` and the branch stay
  in place for the follow-up; no base-evidence tree was created, so `cleanup_owed=false`.
