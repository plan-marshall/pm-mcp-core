envelope_version=1
sender_type=plan
sender_id=rb-v2-262-closeout-of-191-194-212-196-207-controls-caps-and-landing-subject
epic=pm-mcp-core-m2-m4-v2
kind=landing
created=2026-12-04T16:18:04Z

```landing-facts
schema=landing-facts/1
plan_id=rb-v2-262-closeout-of-191-194-212-196-207-controls-caps-and-landing-subject
epic=pm-mcp-core-m2-m4-v2
pr=#741
merge_state=merged
cleanup_owed=false
deliverables_total=8
deliverables_done=7
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2235
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

# PLAN-V2-262 landing

Standing rules: read `.plan/orchestrator/pm-mcp-core-m2-m4-v2/standing-rules.md` at revision **r8 (2026-12-03)**; the spec
names r7, and r8 adds R22, which binds the orchestrator only. Rule ids read: R01, R05–R08, R10, R11, R13, R15, R19, R20.

## 1. Deliverables

**D1 — the 191 controls — met.** Orders: 1(a), 1(b), 1(c), 1(d) are `mutation-after` (the shipped behaviour is pinned;
the failing runs come from reverting the code each control guards).
- 1(a) `RemovedSchemaMembersTest.removedTriggerKindsAreRefusedByTheValidator` — failing run with the pre-191
  `replan-record.schema.json`, log `d2289ce171e14229b8b4ab56bc4ca62d`; commit `0b4cfc32c`.
- 1(b) `CompiledInvariantsTest.missingOperatorWaitRefused`, `operatorWaitOutsideAQuestionStateRefused` — failing run with
  the pre-191 question-state loop, log `75b7f5da52c8434a900f8e17a4320e62`; commit `0b4cfc32c`. Both controls are built
  over the parsed definition (no unit loader), as the spec allows for the link form.
- 1(c) `QuestionRecordCodecTest.removedQuestionClassInit` + `anotherClassWithoutPlanTaskReads` — failing run with `init`
  re-added to `QuestionRecord.QuestionClass`, log `d9e7683220aa49cca572a9513f2ff340`; commit `0b4cfc32c`.
- 1(d) `RegistriesAndRecordsTest.questionClassVocabulary` — failing runs with `init` added to
  `QuestionClassRegistry.defaults()` (log `84a3704d12bf45dc93c4bbc6bc854a9d`) and with `ask` deleted from it (log
  `38890bc8612d4414a9e26f84c279707e`); commit `0b4cfc32c`.

**D2 — the 194 residue — met.** 2(a)/(b)/(d)/(e) hold at the head; 2(c) is `mutation-after`.
- 2(a) `JudgeCheckTest.predicatesAgreeWithTheVerdict` — failing runs with `current` dropping the corpus comparison (log
  `ebc767f8ef954c44ab7ee344a7b3a9d2`) and with `hasVerdict` returning true (log `25700589f1e647b7a39ea84bd9fd37bf`);
  commit `0fb897032`, review fix `75d8f1ffb`.
- 2(c) `RoleGraderTest.measuredVerdictlessCheckRefusesWithoutAStore` — failing run with the shipped write-before-decide,
  log `7faea2ab927e468ab80ffada2a4d546d`; commit `0fb897032`. Answer (B): the check store holds no new record and the
  second grading measures again.
- 2(d): `followsReference()` no longer defined; a file-tool grep of `pm-workflow` finds none.
- Base-sha clause (`fails at 394e868c`): the detached base tree at 394e868c came back `executor_in_worktree: absent`
  (generation exits 0 and writes nothing; copy-from-main is disabled for the base caller), so the failing run is the
  `mutation-after` run above and the base tree was removed. Blocker reported.

**D3 — the 212 residue — met.** 3(a)/(b) are `mutation-after`.
- 3(a) `LessonClaimTest.unclaimedInTransaction` — failing runs with the 212 acceptance reverted (log
  `ec2d82be975c4244b077d84099fe0b48`) and with the transaction's `replace` dropped (log
  `85050f181c4e4453b41d4e4236ca2cc0`); commit `90324e892`.
- 3(b) `CompiledInvariantsTest.mergedWithoutTheCleanupIsReported` — failing run with `merged` removed from
  `MERGE_OUTCOMES`, log `29b22808ad0843608b5f1c3db37326b8`; commit `90324e892`.
- 3(d) answered "narrow": `FinalizeInvariants` unchanged; the row is narrowed and `PM-WATCH-DSL-51` names both routes.

**D4 — the documents — met.** New ADR `workflow-verify/046` (next free number checked against origin/main: 001–045 taken),
ADR 008 and 004 amended (with the PLAN-V2-262 stamp) and 076 amended, `core-role.adoc` Related list 005–008, the
`03-reference-excerpt` `merged` outcome, the `Traceability` phrase, the narrowed INV-FIN-6 row, and `PM-WATCH-DISP-87`,
`PM-WATCH-DSL-50`, `51`. Commit `d6b8589cf`, review fixes `75d8f1ffb`, `0b49200ba`, `0e34e62ab`.

**D5 — the caps rule — met.** The four places, the timeouts sentence, the status-schema description and both Javadocs say
the cap is spent, the caller ends the loop when it reads it after `hook_failed`, the count-then-read order and the attempt
after the third fix task. A file-tool grep of `ends the loop` finds no false line in product code or documentation: only
the schema description, `CommitAttemptCaps`, the timeouts table and the test display name, each qualified. Commit
`1aad52479`; the schema and timeouts corrections in `75d8f1ffb` and `508d7c149`.

**D6 — the bracket statements — 6(a), 6(b), 6(c), 6(e) met; 6(d) not met as written.** The chosen option was the reworded
display name ("ends in a BMP name character"), which the spec permits; after that choice no 6(d) pin depends on the leading
supplementary character, so the Done-when's "the pins of 6(d) fail when the guarded character is replaced by an ASCII
letter" cannot be shown on those pins. The character-dependent pins (the leak and bracket-code cases) do fail the ASCII
swap: log `bc951ba3fee142de9777026b31b17a6c`; commit `71d253ddb`. The boundary's negative pin
`bracketWithOneSegmentBehindASupplementaryLetterIsKept` pins `]/a` staying a name, and the `Path.of`/`sun.jnu.encoding`
dependency is stated in the Javadoc and ADR 011. **The tests were not run under a non-UTF-8 locale**: a routed build
inherits the daemon's UTF-8 environment.

**D7 — the landing subject — met, order `mutation-after`.** `GitResolveMessagePrimitiveCallSiteTest.bodyWithLeadingLineBreak`
fails with the body strip reverted (log `e9d809e60b7e40acae7fea871e2b17d6`) and passes at `cd488afa9`. The CRLF pin, the
`Co-Authored-By:` body, the 2000-code-point boundary and the empty body are pinned; the no-body branch carries its comment;
the three causes are stated in ADR 013, the developer guide and the Javadoc; `noPullRequestTitle` guards names;
`06-reusable-sub-workflows.adoc:303` is corrected. The spec's `test-first`/`fails at aae07cfa` wording was met as
`mutation-after`: the detached base tree at aae07cfa also came back with the executor absent, so no base run exists.

**D8 — the records — met.** `PM-WATCH-DSL-52` records the assembly's `finalize.land-main` binding obligation, citing
owner-register E32; commit `3fe82f702`. The two narrative claims of the landings, as the spec asks:
- #688's "origin/main was merged into the branch (`cd92892c`)": `cd92892c` is the one-file rewrite of `IconStoreTest`; the
  merge commit is `ad00d99d`.
- #688's "repo-wide search finds `prTitle` only in the test's contract literal": the test has none; ADR 013 prose has four.

## 2. Personas and skills

D1 `persona-module-tester`; D2, D3, D6, D7 `persona-implementer`; D4, D5, D8 `persona-documenter`; every self-review
round and the PR triage `persona-code-reviewer`. Skills read before the outline: `java-core` (with
`java-core-patterns`), `javadoc` (with `javadoc-core`), `junit-core` (with `testing-junit-core`), `cui-testing` (with
`test-generator-framework`), `java-null-safety`, `ref-asciidoc`, `ref-documentation`; all resolved from the installed
bundles. D1 names `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`, `pm-dev-java:java-core`; D2/D3
`java-core`/`junit-core`/`javadoc`; D4 `ref-asciidoc`/`ref-documentation`/`javadoc`; D5 `javadoc`/`ref-asciidoc`; D6
`java-core`/`javadoc`/`junit-core`/`cui-testing`/`ref-asciidoc`; D7 `java-core`/`java-null-safety`/`javadoc`/`junit-core`/
`cui-testing`/`ref-asciidoc`; D8 `ref-asciidoc`.
Surface delta: `doc/specification/timeouts/01-job-budgets-and-waits.adoc` and
`pm-core/src/main/resources/de/planmarshall/core/store/status.schema.json` are outside the spec's Expected Surface but
carry the same caps sentence (the Done-when's `ends the loop` grep), and
`pm-core/src/test/java/de/planmarshall/core/spi/AwaitingBoundsCheckTest.java` is a pre-commit rewrite of a file from main.
`skills added: none` — the modules' skills were already loaded.

## 3. Hypotheses

- A fixture or a graph built without the unit loader can express `init.options` as an operator link — **confirmed**: the
  mutation parses and the control reports `routes 'set' to 'init.stamp'` (`CompiledInvariantsTest:359-406`).
- Another class than `task` may stand without a plan task — **confirmed** at
  `pm-core/src/main/java/de/planmarshall/core/store/QuestionRecord.java:459-461`.
- `Optional.empty()` from `Judge.scores` leaves the answer unscored — **confirmed** by
  `JudgeCheckTest.lostJudge` and the shipped `RoleGrader`.
- The unclaimed end is testable through `inTransaction` with a read-back — **confirmed**; dropping `replace` fails the
  test (`LessonClaimTest:636-659`).
- The three "kept" values do not depend on the leading supplementary character — **confirmed**; the reworded name states
  the claim they bear.

## 4. Findings

Self-review round 1 found: the surviving caps sentence in `status.schema.json` (blocker, fixed), the `hasVerdict` arm of
the equivalence test being tautological and one accuracy case mislabeled (fixed with expected reason lists), the missing
PLAN-V2-262 stamps on ADRs 004/008/076 (fixed), a nonexistent `FinalizeInvariantsTest` in a watch item (fixed), an
overstated comment in `noPullRequestTitle` (fixed), the INV-FIN-6 row still stronger than the check (narrowed further), the
timeouts omission of the attempt-after-third (fixed), the overbroad `PM-WATCH-DISP-87` (scoped), an assertAll heading
(fixed), and the missing delete-arm mutation for 1(d) (added). Findings left standing and reported: the `394e868c`/
`aae07cfa` base runs (environment blocker) and the 6(d) ASCII-mutation clause (spec/option contradiction).
Round 2 found one new minor (the watch item said "three routes" where the check reads four facts; fixed in `0e34e62ab`)
and declared the rest closed; nothing else open. `self-review: clear` at round 2, with the two standing limitations above.
PR review: CodeRabbit at `0e34e62ab` filed four inline findings (the archive-plan exception, the stale-record wording, the
missing rerun actor, the composing task's cause) — all fixed in `0b49200ba`, each thread answered and resolved. Its one
outside-diff finding (derive the parser vocabulary from the enum) is **declined on a stated reason**: the plan's control is
the enum → registry/parser direction the spec asks for, and deriving the parser's class set is a production change outside
this plan. Sonar found one open issue at the first head (`java:S6213`, a restricted identifier), fixed in `4a19c5698`; the
read at the merge head is 0.

## 5. Reviewers

- `coderabbit` (required): reviewed `0e34e62ab` with a formal `COMMENTED` review carrying the
  `final_review_risk_coverage` marker (`coveredCommitId 0e34e62ab`, `kind=reviewed`); quota-limited and marked
  `review_complete_after_handling`; every finding fixed or declined with a reason, all threads resolved. The later heads
  raise no re-trigger obligation under that flag; a re-trigger attempt would also have been refused (next included review
  in 37 minutes at the time).
- `sourcery` (optional): refused on its review budget ("request another review in 1 hour and 57 minutes"); optional and
  non-gating.

## 6. Operator questions

1. "INV-FIN-6: narrow the row or enforce the two routes?" — options: narrow (recommended) / enforce; selected
   **"Narrow the row (Recommended)"**.
2. "Landing refusal: (A) carry the reason or (B) state it?" — options: (B) state it (recommended) / (A) carry the reason;
   selected **"(B) State it (Recommended)"**.
No other question was asked. No free-text operator message changed the run.

## 7. Rule check

Guard: `guard: none` on this harness (unenforced), so no guard log exists and no refusal is attributed. Read-class shell
file operations the run issued and must self-report: several `git grep` invocations for line and anchor lookups (the lane
forbids git's grep subcommand; the file-tool grep was used for the later lookups) and `git show 394e868c^:` for the
pre-191 schema. No `cat`/`ls`/`find`/`sed`, no redirects, no temp writes outside `.plan/temp/`. Every routed build was
submitted (no in-process fallback, no launch fault); three long builds were re-attached with a bounded wait after the
wrapper returned `running`. No restart, no killed sub-agent; the self-review was re-dispatched once for round 2.
Spec read: `spec_source: ledger_worktree`, no `spec_differ` marker. Executor skew: **match**, executor and lane both
`0.1.2235`.

## 8. Build server

Setup preflight `ready` (registered). Every build was `daemon_longpoll`; fallbacks: none. Gate logs:
`94bb890cf0cd4f22b39eb8a775f836bb` (pre-commit at `75d8f1ffb`), `b6a361683e4f4756944adc811cc48c31` (pre-commit at
`0e34e62ab`), `1c201bd81c5845dab61ba2a29cb84086` (pre-commit after the main merge), `d47b551993b64537b7c8b14022142bde`
(pre-commit at `0b49200ba`), `6740e0b96a8544a7be0d8008cb944ba6` (pre-commit at `4a19c5698`). Full `verify` at
`508d7c149`: `b850878dc3b142dc92005768a4614ceb` (13 708 tests). Targeted runs: `f8b0e67ae83e4510b6231ff94615e08e` (143
pm-core tests), `398850f686334371b7f466d8fc3f6ad9` (126 pm-provider-git tests), `817426f47d124d8aa8ec73ace56d6eb4`
(JudgeCheckTest green) and the mutation runs named above. No `killed` job; no timeout. `runtime_stamp_reason` absent;
`plugin_version` is `unknown` because the resolve result carried none.

## 9. Residue

- The two exact-sha base runs (`394e868c`, `aae07cfa`) could not be produced: both detached base trees came back with
  `executor_in_worktree: absent`; both were removed. Their failing runs are recorded as `mutation-after`.
- D6's 6(d) ASCII-mutation clause is not met as written under the option the spec permits (the reword): no 6(d) pin
  depends on the leading supplementary character; the pins that do depend on it fail the swap.
- CodeRabbit's outside-diff finding (derive the parser vocabulary from the enum) is declined as out of scope; it remains a
  candidate for a later plan.
- `plugin_version` is `unknown` in the facts block: the resolve result carried none.
- Surplus: the surface delta of `timeouts/01` and `status.schema.json` is carried above rather than declared in the spec.
