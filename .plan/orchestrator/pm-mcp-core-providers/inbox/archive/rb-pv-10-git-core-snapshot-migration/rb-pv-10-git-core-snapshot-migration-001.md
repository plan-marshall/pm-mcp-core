envelope_version=1
sender_type=plan
sender_id=rb-pv-10-git-core-snapshot-migration
epic=pm-mcp-core-providers
kind=landing
created=2026-12-13T12:22:32Z

```landing-facts
schema=landing-facts/1
plan_id=rb-pv-10-git-core-snapshot-migration
epic=pm-mcp-core-providers
pr=#890
merge_state=merged
cleanup_owed=false
deliverables_total=5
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

# PLAN-PV-10 — `pm-provider-git` stands on the `git-core` foundation

Merged through the merge queue as `933e4ca89486f4209624cc85ada56a801c345961` (PR #890), from
`feature/pv-10-git-core-snapshot-migration`. Guard: none on this harness (unenforced). Standing rules: s2, R02, R05,
R06, R07, R08, R10, R11, R12, R18, R19, R20, R22, R24.

## 1. Deliverables

Spec read from the ledger worktree (`spec_source: ledger_worktree`, no `spec_differ` marker).

| # | Done-when | Verdict | Test | order | Failing run | Commit |
|---|---|---|---|---|---|---|
| 1 | re-read at `900da1fc` / `fd28514`; drop what a merge settled | met | reads at setup, client document at `fd28514` | none | — | `95d067e6` |
| 1 | `git-core` resolves by route A only; no `de.planmarshall` to a public repository; guards hold | met | control fails (`maven-2026-12-13-084424.log`), resolves from `sonatype-snapshots` as `0.1.0-20261211.083228-45` (`-084558.log`), closure (`-084621.log`), enforcer executions pass (`-084801.log`) | none | — | `95d067e6` |
| 2 | no `RefusingFS`/`RemotePolicy`/`GitResult`/`GitOutcome` class remains; operations through the library; one mapping class, one case per mapped outcome | met | four files deleted; `GitCoreMappingTest`; `JGitOperationsTest`; `JGitSourceRepositoryTest` | none | — | `49815434`, `e21098aa` |
| 2 | tests that stay green unchanged are named | met | progress note names each deleted test and its `git-core` replacement | none | — | `49815434` |
| 3 | no `LinkedWorktrees`; the commit with paths, its refusals and the digest keep their tests; the digest's ported fixtures stay green | **met with a stated bend** | `LinkedWorktrees.java`/`LinkedWorktreesTest.java` deleted; `JGitOperationsTest`'s 14 commit tests restored (`e21098aa`); `WorktreeShaDigestTest` and `ported/*` green | none | — | `fc8c3231`, `e21098aa` |
| 4 | the table of operation against counterpart is in the ADR; no repository opened outside the single opening point; adopted operations keep their tests | met | ADR provider-git/020 (nine rows); `SingleOpeningPointTest`; nothing adopted, so the last clause is vacuous and the ADR argues why per operation | none | — | `d4346902`, `e21098aa` |
| 4(f) | the Sonar read states the class-dependency count of `JGitOperations`; the suppression removed at ≤ 20, kept above, operator asked again | **not met as written** | the count could not be read: Sonar exposes no `class_dependencies` metric key (404) and `sonar_rest metrics` validates a plan-marshall component notation, not a Sonar file key. The annotation stays (never remove on a guess, the fail-closed branch) and the operator is asked again below | none | — | — |
| 5 | generators, ADR 012 and `CLAUDE.md` agree with `pm-provider-git:tests`; the module documentation names the dependency | met | ADR 012 amendment; README; developer guide; `CLAUDE.md` needed no change because the artifact's content did not change | none | — | `b83e0eeb`, `e21098aa` |
| — | build: `verify -Ppre-commit` and `verify` green, rewrites reviewed and committed | met | `maven-2026-12-13-100934.log` (module), `-105119.log` (16,372 tests), `-115034.log` (16,484 tests after the merge); rewrites as `9fe1d030` | none | — | `9fe1d030` |
| — | Sonar: open new-code read 0, or every key operator-selected | met | `sonar read_open_issues`: 0 confirmed at `a9805199`; quality gate OK (85.6 % new coverage, 0 duplicated lines) | none | — | — |

**D3's bend, stated.** "The ported digest tests and fixtures stay green unchanged" does not hold literally: the
operator's decision of 2026-12-13 removed `GitOutcome.UNAVAILABLE`, so `ported/*`, `WorktreeShaDigestTest` and
`JGitOperationsTreeTest` assert `FAILED` with the detail `unavailable: <step>:`. Every pinned relation is unchanged and
the ported assertions are strictly stronger (they now check the prefix). ADR 019 was corrected to say this instead of
"unchanged".

**D4(f), for the operator.** The suppression stays. The count is unreadable through the surfaces this lane may use;
the honest next step is a Sonar-side look at the rule's own measure for
`pm-providers/pm-provider-git/src/main/java/de/planmarshall/provider/git/JGitOperations.java` on PR #890, or a
`class_dependencies` export if the licence exposes it.

Per-head test runs (`test -pl pm-providers/pm-provider-git`): `49815434` 881, `fc8c3231` 877, `d4346902` 879,
`9fe1d030` 879, `b83e0eeb` 879, `e21098aa` 894, `d42f5d36` 896; whole reactor `verify` at `e21098aa` 16,372 and at
`a9805199` 16,484 (the merge with `main`).

## 2. Personas and skills

Per step: `persona-implementer` for the production code of D1–D4, `persona-documenter` for D5's documentation,
`persona-code-reviewer` for the self-review round and for triaging every PR comment. Domain skills: D1
`java-core`, `manage-maven-profiles`, `ref-asciidoc`; D2–D4 `java-core`, `java-null-safety`, `java-lombok`, `javadoc`,
`junit-core`, `cui-testing`; D5 `java-core`, `junit-core`, `cui-testing`, `ref-asciidoc` — all read. Skills added for
surface drift: none (the spec's Expected Surface covered every file, see §7).

## 3. Hypotheses

* "The guard rules hold unchanged with `de.cuioss:git-core` present" — **confirmed**: `provider-contract` bans
  `de.planmarshall:pm-provider-*` only (`pom.xml:359`), `provider` bans `de.planmarshall:*` (`pom.xml:333`),
  `foundation`/`workflow` ban JGit plus `de.planmarshall:*` (`pom.xml:237`, `262`); none names `de.cuioss`.
* "The library's outcomes and guards are a superset in strictness of this module's" — **refuted in part**: the library's
  outcome list is smaller (seven names missing) and its `readFile` is narrower (bare caches only);
  `messageStatus`/`worktreeStatus` folds conflicts into `changed`. ADRs 018–020 record the differences.
* "`InCoreMerger` and `RepositoryReader.changes`/`.history` are close to the trial merge, the diff and the range log" —
  **confirmed as close and refuted as equal**: no merge-base probe, no rename post-processing, no hunks, one path per
  history (ADR 020).

## 4. Findings

Self-review (one round, `persona-code-reviewer` as a sub-agent, 16 items):

| Finding | Severity | Disposition |
|---|---|---|
| `JGitOperationsTest` deleted with the repository part, taking the 14 commit-with-paths tests (the pre-staged path left out and the rest) | blocker | fixed: file restored, only the unknown-revision constant adapted (`e21098aa`) |
| ADR 019 claimed "stay green unchanged" while the ported fixtures were edited | major | fixed in the ADR's prose (`e21098aa`) |
| `unknownRevision`/`pathNotFound` added no discriminator, contrary to the ADR's claim | major | fixed: `unknown revision: ` and `path not found: ` prefixes; test rows split into prefixed/pass-through and strengthened |
| `provider-git-ported.adoc` still named `UNAVAILABLE` | major | fixed |
| `CAPABILITY_MISSING` left in the primitive guide, ADR primitive/005, the primitive's Javadoc and a test display name | major | fixed (the capability refusal of `REFUSED_BY_POLICY`) |
| contract Javadoc leftovers (`NO_COMMON_ANCESTOR`, `UNBORN_HEAD`, ported `package-info`) | major | fixed |
| `fetchCommit` Javadoc said `NOT_FOUND` for an unserved pin | major | fixed: `UNSERVED` |
| eleven records predicted the pre-switch vocabulary, none marked amended | major | fixed: each Status section says so and points at ADR 018 |
| ADR cross-reference `016` instead of `017` in `.mvn/settings.xml` and `pom.xml` | minor | fixed |
| dead `GitCoreMapping.value` | minor | deleted |
| the primitive's blank-detail branch is now unreachable (the library forbids a blank detail) | minor | **reported, not fixed**: the branch lives in the non-surface primitive package and no longer has a constructible input |
| `withoutValue` could NPE on a detail-less failure | minor | fixed (falls back to the outcome's name) |
| `worktreeSha` let `NoWorkTreeException` escape | minor | fixed (`FAILED`) |
| `GitCoreMappingTest`'s pass-through rows re-asserted their own input | minor | fixed (split, equality asserted) |
| `SingleOpeningPointTest` named only two builders | minor | fixed (`new FileRepository(`, `Git.open(` added) |
| 20 changed files outside the spec's per-class surface | minor | **reported** (R19: a report, not a failure; see §7) |

CodeRabbit (review on `e21098aa`, head then `d42f5d36`): two inline findings — the working-repository `readFile` skipped
the 16 MiB limit, and it had dropped the commit-type check — and one outside-diff finding (Traceability still linked
deleted tests). All three fixed in `d42f5d36`; both threads answered with the commit and resolved; the outside-diff item
fixed even though the gate's parser did not count it (`review_body_findings_total: 0`).

Sonar: `java:S1068` (unused `remotePolicy` field) on `e21098aa` — fixed in `d5bd1bfc`; the read at `a9805199` is 0.

Sourcery: refused the pull request ("larger than the review limit of 150,000 diff characters"). Optional reviewer, so no
gate; recorded.

## 5. Reviewers

| Reviewer | Required | Reviewed | Head | History |
|---|---|---|---|---|
| coderabbit | yes (`quota_limited: true`, `review_complete_after_handling: true`) | reviewed | `e21098aa` (marker `coveredCommitId: e21098aa`, `kind=reviewed`) | triggered at `11:07Z` on `e21098aa`; a rate-limit notice followed ("next included review in 45 minutes"); its findings were handled in `d42f5d36`, so the done-exemption applies at every later head and no re-trigger was posted |
| sourcery | no | refused | — | triggered at `11:08Z`; refused for size; optional, no gate |

Standing review authorization did not need to be invoked: CodeRabbit's review is the done-exemption, its findings are
handled, and the merge head's own conditions all hold.

## 6. Operator questions

1. "The spec contradicts itself on the contract's outcome type … Which do you want?" — options: {rename the types and
   keep 22 constants, adopt `git-core`'s types outright, keep the types as they are}. First wording: the operator
   answered **"re-ask"**; no option was taken from it. Re-asked in a tightened form; selected: **"make it two fold:
   Adapt the current smaller sub-set but add an inbox item for the component proposing your additional types:
   `git-document-repository/.plan/orchestrator/libraries-iteration-2/inbox`"**, followed by the free-text **"and of
   course land the changes in the other repo"**. Both followed: six inbox items filed through that epic's own
   `inbox write` and committed on its ledger branch `chore/orchestrator-ledger` (`54ce78c`, pushed to origin).
2. No other question was asked.

## 7. Rule check

* **Shell/file operations the run issued.** Two early `ls` calls to read directories (instead of the file tools), in the
  setup phase; one `find` to locate a Surefire report. Three read-class shell calls, all reported here.
* **A rule the run broke and corrected.** The first D1 edits were written into the **main checkout** (`pom.xml`,
  `.mvn/settings.xml`, the module POM) instead of the worktree; detected when the resolve still failed, reverted with
  the file tools and re-applied inside the worktree. `git status` in the main checkout was clean afterwards and stayed
  clean.
* **Foreign-repository write.** The six inbox items are a write into `git-document-repository`'s ledger, instructed by the
  operator; they went through that epic's own `inbox write` verb and were committed on its ledger branch, not on `main`.
* **A question re-asked.** The first outcome question was answered "re-ask"; the operator then selected an option, which
  is what was acted on.
* **Spec read.** `spec_source: ledger_worktree`, no `spec_differ` marker at either resolve.
* **`executor-skew`.** `match` (executor `0.1.2266`, lane `0.1.2266`) at setup.
* **Guard.** `guard: none` on this harness; nothing was enforced, and the guard log holds no line for this run. This is
  not a claim that every rule was kept: it is the statement that no tool call was checked by a hook.
* **Surface.** 20 changed files are outside the spec's per-class Expected Surface, all of them forced by the type move
  (the `primitive` import, `CaptureSnapshots`, `CommitPathRefusals`, the ported fixtures, and the test classes whose
  constant spelling moved). R19 makes that an observation for the analysis, not a failure; reported here.
* **Builds.** All builds were `in_process_fallback` (the project is not enrolled on the build server); one build hit the
  explicit 840 s bound with zero failures and was re-run at 1500 s (green).

## 8. Build server

Setup preflight: `disabled` (the project is not registered; no daemon probe). Every build reported
`mechanism: in_process_fallback`, `resolved: in_process`, `reason: disabled` — there is no daemon run and no
`daemon_longpoll` in this plan. Falling back or retrying builds: none; the one 840 s bound expiry
(`maven-2026-12-13-102918.log`, 14,398 tests, 0 failures at the moment of the bound) was re-run as the same gate at
1500 s (`-105119.log`, green). `killed` jobs: none. `runtime_stamp_reason`: not present (`plugin_version` is `unknown`
and reported as such).

## 9. Residue

1. **D4(f)** — the class-dependency count of `JGitOperations` is unreadable through this lane's surface; the
   `@SuppressWarnings("java:S6539")` and ADR provider-git/011 stay, and the operator is asked again (see §1).
2. **The primitive's blank-detail branch** is unreachable now that the library's `GitResult` forbids a blank detail; the
   case that asserted it was deleted with the state it constructed. A later conformance plan may delete the branch
   (the package is not this plan's surface).
3. **Owed outside** (also in the PR body): `plan-marshall-mcp` — the assembly's imports of the outcome types, the native
   build against the `SNAPSHOT`, the differential check, and the Apache-2.0 notice of the redistributed library;
   `git-document-repository` — the six change requests.
4. **The mailbox** reported `mailbox_state: no_mailbox`, `delivery_state: never_delivered` at all three reads: a
   mailbox that could not be looked at, not an empty one. No item was delivered to this plan's address.
