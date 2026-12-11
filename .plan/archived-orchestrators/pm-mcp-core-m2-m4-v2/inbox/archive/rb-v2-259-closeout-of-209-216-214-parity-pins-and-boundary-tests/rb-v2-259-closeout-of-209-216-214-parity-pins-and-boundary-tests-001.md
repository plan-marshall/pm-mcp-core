envelope_version=1
sender_type=plan
sender_id=rb-v2-259-closeout-of-209-216-214-parity-pins-and-boundary-tests
epic=pm-mcp-core-m2-m4-v2
kind=landing
created=2026-12-08T10:08:38Z
revision=1
amended=2026-12-08T13:44:23Z

```landing-facts
schema=landing-facts/1
plan_id=rb-v2-259-closeout-of-209-216-214-parity-pins-and-boundary-tests
epic=pm-mcp-core-m2-m4-v2
pr=#804
merge_state=merged
cleanup_owed=false
deliverables_total=16
deliverables_done=6
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2247
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

guard: none on this harness (unenforced)

## Deliverables

Deliverables 1 to 6 are delivered and merged in #804 (merge commit `20bc9b55`). Deliverables 7 to 16 are **not
delivered**: the operator's decision of 2026-12-08 was to land the tested half as a scoped pull request and leave the
rest, three of which are production behaviour changes, to a follow-up.

| # | Verdict | Test | order | Failing run | Commit |
|---|---|---|---|---|---|
| 1(a) | met | `PlanInstanceHeaderTest.deliverableRemovedIsNoFallbackCause` | mutation-after | 5a2540f9, `48fb1e5380e940f29da75407a2c29e52.log` | d0ef0de4 |
| 1(b) | met | `GapRecordSchemaParityTest.causeOutsideTheEnumerationIsRefused`, `.causeIsRequired` | mutation-after | 5a2540f9, `2755945e545d42599f0b025cfb71915a.log`, `5e2e0782c4154a60b2ce6eac15933f16.log` | d0ef0de4 |
| 1(c) | met | `GapRecordSchemaParityTest.gapCausesAreTheSpecificationsList` | mutation-after | 5a2540f9, `47c10e8cc76044e890c964695525d28d.log` | d0ef0de4 |
| 1(d) | met | `PlanInstanceHeaderTest.fallbackCausesAreTheGapCauses` | mutation-after | 5a2540f9, `6ce935a9f7cf411d85b52219210a0056.log`, `dd800e25488043d4a0391046255481d8.log` | d0ef0de4 |
| 1(e) | met | rename to `newMergePathFallbackCausesAreListedAndWritten` | none | — | d0ef0de4 |
| 1(f) | met | `GapRecordSchemaParityTest.baselineRedCauseIsDescribed` | test-first | d0ef0de4, `e43c4daf171f46db840e1ef502183808.log` | 5a2540f9 |
| 2(a) | met | `OutlineRecordTest.refusesNullMembers` | mutation-after | 0521eb39, `b0ae787eee4c4f6fb518d403ff43857f.log`, `548ac8a4bc1242aeb3d9848a69581189.log` | ac7ce3db |
| 2(b) | met | `OutlineSchemaParityTest.revisionRequiredMembers`, `.affectedFileRequiredMembers`, `.verificationRequiredMembers` | mutation-after | 0521eb39, `6e5b80673a864235a81a7e1ce81638e1.log`, `d248af5be4bc4cc49f224089212c566c.log`, `78d495750f7d490ca58f3d1e43c8ce5c.log`, `186bd51cc79c4393906a2bf879d54346.log`, `cecd3554f62345aaa0e062c08aaac6d2.log`, `12d29ccb21d544ddb13a74cba778ddef.log` | ac7ce3db |
| 2(c) | met | `PlanOverridesSchemaParityTest.baseBranchDescriptionNamesItsWriters`, `WorkflowStatusSchemaParityTest.mainShaDescriptionNamesItsRestampers` | mutation-after | 0521eb39, `fe3d4b5282464c6e838d5074e308b957.log`, `a66dab50a593429fa6670706dd8a69e6.log` | ac7ce3db |
| 2(c) | met | `RemovedSchemaMembersTest.abandonedClauseNamesTheMergedWithAnotherHeadObservation` | test-first | ac7ce3db, `e43c4daf171f46db840e1ef502183808.log` | 0521eb39 |
| 2(d) | met | `CoverageParseResultTest.namesTheFormatAndReason` | none | — | ac7ce3db |
| 3(b) | met | `core-store.adoc` gap-record paragraph | none | — | af9901bb |
| 3(c) | met | ADR `core-store/006`, `RemovedSchemaMembersTest` Javadoc: no `the same nine keys`, no `Eight cases` | none | — | af9901bb |
| 3(d) | met | `OutlineSchemaParityTest` Javadoc, `PlanOverrides.UpdatedBy`, the class Javadoc wrap | none | — | af9901bb |
| 3(a) | dropped | the binding re-ground record of 2026-12-04 (PLAN-V2-224 shipped; `store-schemas/14:57` states the server channel); the Done-when clause that names it is void with it | none | — | — |
| 4 | met (answer B) | ADR `core-store/092`, `identifiers/01:40,54,60`, `core-store.adoc` lock-key paragraph, `PM-WATCH-STORE-42` | none | — | 3b59ad53, 5de5d69e, 90d517b3 |
| 5 | met | `LockKeyTest.entryFormBoundaryCounts`, `.entryFormWithANonHexTailIsAPlanId`, `JournalScopeTest.entryFormRefused` | mutation-after | 23515452, `e41be90684c6472fb8e979acc083f117.log` | 23515452 |
| 5(c) | settled at the head | `JobLogTest.logBackAtTheFirstLengthIsComplete` already names the documented limit | none | — | — |
| 6 | met | `LockKeyTest.entryFormBoundaryCounts` (refusal text); three Javadocs | mutation-after | fb312564, `1c799b283036441590140707d63902a7.log` | fb312564, 5de5d69e, 90d517b3 |
| 6(d) | holds at the head | `JobLogTest:509-529` matches the second guard's message; production text unchanged | none | — | — |
| 7 | **not delivered** | the operator's scoped-PR decision | — | — | — |
| 8 | **not delivered** | same | — | — | — |
| 9 | **not delivered** | same; the fix decided on 2026-11-28 is owed | — | — | — |
| 10 | **not delivered** | same | — | — | — |
| 11 | **not delivered** | same (11(b) settled at the head) | — | — | — |
| 12 | **not delivered** | same | — | — | — |
| 13 | **not delivered** | same | — | — | — |
| 14 | **not delivered** | same; the operator's answer A is owed | — | — | — |
| 15 | **not delivered** | same | — | — | — |
| 16 | **not delivered** | same | — | — | — |

Per-head test runs: `verify -Ppre-commit` for `pm-core` (6222 tests at `ea93b6fe`, 6228 after the base merge), `pm-workflow`
(9517, 9523) and `pm-runtime` (9867 via `verify -Ppre-commit`), all green; CI green at `ea93b6fe`, `4fd62fcc`, `5de5d69e`,
`94c82674`.

## Personas and skills

- `persona-module-tester` for 1, 2 and 5; `persona-documenter` for 3 and 4; `persona-implementer` for 6;
  `persona-code-reviewer` for the self-review round and for triaging every PR comment.
- Domain skills read: `pm-dev-java:java-core`, `pm-dev-java:junit-core`, `pm-dev-java:javadoc`,
  `pm-dev-java-cui:cui-testing`, `pm-documents:ref-asciidoc`. No skill added for surface drift.

## Hypotheses

- "the composition line `newMergePathFallbackCausesValidate` builds is a complete record that validates": **not
  pursued** — `SchemaValidation` is pm-core test code and is deliberately not in the published `pm-core:tests` artifact
  (`SchemaValidation.java:28-31`), so the `pm-workflow` test cannot call it; 1(e) took the rename branch.
- "the first deliverable of `OutlineFixtures.valid()` carries an affected file and a verification entry": **confirmed**
  (`OutlineFixtures.java:54,57`); each new walk asserts its list is not empty.
- "the module-tests run of the merge head failed once on `CoverageParseResultTest`": **not readable from git**; 2(d)
  rests on the generator's draw.

## Findings

Self-review round 1 (before the review), all disposed in `5de5d69e`: a dead link in ADR 092's Source (major, fixed), the
missing pull-request link and amendment stamp (fixed), the false guard order in `JobLog.readWhole` (fixed), 1(f)'s pin
reading the whole description (now scoped to its clause), the missing prose-pin marker, and an over-wide line.

CodeRabbit reviewed `5de5d69e` (walkthrough, merge risk Low, `kind=reviewed`, `coveredCommitId` 5de5d69e) with three
Minor functional-correctness findings, all real and all fixed in `90d517b3`:

- the ADR 092 and `core-store.adoc` sentence "the question reader is not affected" — a stored plan whose id has the entry
  form is shadowed by the entry and stays unreadable; the text now says so;
- `baseline_red_required` also arises when the provider holds no result for a check at the base commit or cannot read it
  — the guide and `gap-record.schema.json` now name that case;
- the length-check claim — the check catches a log observed shorter during a read, not one that shrinks afterwards.

Each thread was answered with `90d517b3` and resolved. Sonar: 3 open issues at `ea93b6fe` (`java:S6213`, `record` used as
an identifier), fixed in `4fd62fcc`; 0 at `94c82674`. Minors left in the record, not delivered: the production
`JobLogTest` detail still says "10 were already read" for the second guard (the deliverable forbids changing it),
`JobLog` now states the size comparisons in two paragraphs that differ slightly (deliverable 16(b)'s surface),
`LockKey.mailbox` still passes the parameter name `planId`, `PlanOverrides.UpdatedBy`'s "a write through none" is vaguer
than the text it replaced, `runtime-question.adoc:57-60` still says "disjoint" without the lock-key scoping, and
`JournalScopeTest` asserts the exception type only.

## Reviewers

| Reviewer | Required | Outcome | Head | History |
|---|---|---|---|---|
| coderabbit | yes | reviewed | 5de5d69e | refused on quota at 07:41Z, 09:16Z, 09:17Z and 11:29Z; reviewed at 12:53Z; three findings fixed in 90d517b3 and their threads resolved; `merge_allowed: true`, `all_handled` |
| sourcery-ai | no | refused on quota | — | 10,000 reviewed lines for the month, resumes 2026-12-21; optional, does not gate |

## Operator questions

1. The six other copies of the id grammar — selected **(B) State it**.
2. The landing pin and a variant merged without a sub-workflow call — selected **(A) Pin the merged variant**; not
   implemented, deliverable 14 is not delivered.
3. How to proceed with 7-16 — selected **Land 1-6 as a scoped PR**.
4. The required reviewer was rate-limited — first selected **Stop with the PR open**, then said **"No: keep waiting"**;
   the wait resumed and the review arrived.

Free text: "No: keep waiting" (recorded above as question 4's reversal).

## Rule check

- `guard: none on this harness (unenforced)`; no guard log line exists and "all kept" is not claimed.
- Spec read: `spec_source: ledger_worktree`, no `spec_differ` marker. `executor-skew`: `match` at 0.1.2247.
- Builds: the routed `verify` hit the daemon's supervisory bound (`timeout_used_seconds` 381, learned); the split form ran
  `in_process`, and one `pm-workflow` run was cut by a learned 347-second bound before I raised it with `--timeout`.
- Violations I own: two early build calls ran without `--project-dir` (the first in the main checkout produced no claim;
  the second was repeated correctly); one `cat` of `target/assertion-message-violations.txt` was a shell file read; one
  `review-gate` call carried `--disposition none`, refused as `disposition_unparsable` and repeated without it. No
  `git grep` outside the spec's own Done-when greps; no temp file outside `.plan/temp/`; no repository file edited in the
  main checkout.
- Commit order: `required`; each red test went in its own commit before its description change.
- The self-review round ran after the PR was opened; its findings were fixed in `5de5d69e`, and the review round's in
  `90d517b3`.
- One revert commit (`94c82674`) removes the pre-commit rewrites of three files that are not this plan's: they added
  uncovered new lines and made the Sonar quality gate fail on `new_coverage` (50.0% < 80%). With them removed the gate
  is OK.

## Build server

- Setup preflight `ready`. Completed routed builds ran `daemon_longpoll`; everything after the bound expiry ran
  `in_process_fallback`. No `killed` job. Fallbacks: one `verify` bound expiry (split form), one learned-bound timeout
  (raised with `--timeout`), and one CI-side Sonar gate failure fixed by the revert.

## Residue

- **Deliverables 7 to 16 are not delivered.** The follow-up needs, in order: the composed-vector text and tests (7, 8);
  the residual fix (9, decided FIX); the PLAN-V2-187/201/258 residue (10, 11a, 12); the PLAN-V2-265 closeout (13); the
  landing pin (14, decided A); the parser vocabulary (15); the question-log scope (16).
- Owed outside this repository: the assembly's plan-id derivation refuses an entry-form id (owner-register E31), recorded
  in `PM-WATCH-STORE-42`.
- Cleanup done: the worktree removed, the local and remote branch pruned, the main checkout switched and pulled to
  `20bc9b55`.
