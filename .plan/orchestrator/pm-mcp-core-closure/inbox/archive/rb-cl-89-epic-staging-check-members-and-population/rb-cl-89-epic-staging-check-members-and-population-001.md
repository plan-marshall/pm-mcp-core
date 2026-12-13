envelope_version=1
sender_type=plan
sender_id=rb-cl-89-epic-staging-check-members-and-population
epic=pm-mcp-core-closure
kind=landing
created=2026-12-13T18:28:19Z
revision=1
amended=2026-12-13T18:28:45Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-89-epic-staging-check-members-and-population
epic=pm-mcp-core-closure
pr=#901
merge_state=merged
cleanup_owed=false
deliverables_total=2
deliverables_done=2
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2268
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

`guard: none on this harness (unenforced)` — no guard log line can exist for this run.

# PLAN-CL-89 — landing

Standing rules: **s2 (2026-12-11)**, R01, R02, R05, R06, R07, R08, R10, R11, R15, R18, R19, R20 read and applied; no rule contradicted `CLAUDE.md`, so nothing was reported through that channel. Spec read from the ledger worktree (`spec_source: ledger_worktree`, no `spec_differ`), re-read at `main`'s head `d4220884c` (which holds `900da1fc9`); no merge since had settled anything in the spec.

## Deliverables

**D1 — one unrelated member no longer blocks every candidate.** Met.
- Ordered member with an undeclarable surface is admitted: `test-first`; `EpicStagingCheckTest.UnevaluableMembers.orderedMemberUndeclarable`; failing at `3f6b317ea` (`maven-2026-12-13-143058.log`: `Unexpected type, expected Admitted but was Refused`) and at base `900da1fc9` (`maven-2026-12-13-143343.log`: the same); passed at `727b1fe48`.
- Two undeclarable unordered members both named in one refusal: `test-first`; `EpicStagingCheckTest.UnevaluableMembers.twoUndeclarableMembers`; failing at `3f6b317ea` (same log: 2 assertion failures) and at base `900da1fc9` (`143343`); passed at `727b1fe48`.
- An overlap and an undeclarable member both reported: `test-first`; `EpicStagingCheckTest.UnevaluableMembers.overlapAndUndeclarableMember`; failing at `3f6b317ea` (`143058`: 3 assertion failures) and at base `900da1fc9` (`143343`); passed at `727b1fe48`.
- The candidate's own undeclarable surface keeps `surface_undeclared`: `none` (unchanged behaviour); `EpicStagingCheckTest.Refusals.undeclarableCandidate`.
- The rewritten `undeclarableMember` test holds the final rule (rewritten, not deleted): `none` (the single-member rule is unchanged); `EpicStagingCheckTest.Refusals.undeclarableMember`.
- ADR `002` no longer contradicts itself or the watch file, `PM-WATCH-DISP-16` stands with its remainder: `none`; reading of ADR `workflow-epic/002`, the guide, `doc/implementation-watch/model-work.adoc:706-718`, the specification section; the contradiction was removed in `2c43345aa`/`6820fe282` and the terminal-row distinction added in `1ca883d57`.
- Commits: `3f6b317ea` (tests), `727b1fe48` (fix), `2c43345aa` (docs).

**D2 — the population contract is settled and tested (option A).** Met.
- The operator selected option A: recorded here and in the progress file (`EpicPopulation` names its epic).
- Option A's test fails at `900da1fc9` (no population value exists): `test-first`; `EpicPopulationTest` and `EpicStagingCheckTest.Population.foreignEpicRowRefused`; failing at `b6a8dee2a` (`maven-2026-12-13-143737.log`: compile failure, `EpicPopulation` not present) and at base `900da1fc9` (`maven-2026-12-13-143933.log`: the same); passed at `c3658d6e8`.
- A foreign row is refused with a matched admitted control, no `EpicQueueRow`/schema/store change: `test-first`; `EpicStagingCheckTest.Population.foreignEpicRowRefused` + `.oneEpicPopulationAdmitted` (the control differs only in the attribution); failing at `b6a8dee2a`; passed at `c3658d6e8`.
- Docs: `none`; guide, ADR `workflow-epic/004` (next free after `001`–`003`, re-checked against `origin/main`), `doc/Traceability.adoc`, `doc/plans/README.adoc` package row.
- Commits: `b6a8dee2a` (tests), `c3658d6e8` (feature), `a9d432192` (docs), plus the review-fix commits below.

Per-head test runs (`package -pl pm-workflow -am`, the module-tests canonical): `a9d432192` (`maven-2026-12-13-144901.log`), `43ee422a3` (`150811`), `6820fe282` (`151824`), `780d7cb7a` (`162009`), `c5ddab55e` (`162400`), `1ca883d57` (pre-commit run `170251`, 11 108 tests), `ecf3af77b` (merge, `172508`/`172702`/`172952`), `e26035bc8` (merge, `175022`/`175302`/`175437`, 11 153 tests). The PR body's **Test evidence** section is where a later reader checks each order once the branch is gone.

## Personas and skills

- Personas: `persona-implementer` for both deliverables (the spec's `Persona: implementer`); `persona-code-reviewer` for the four self-review rounds and for triaging the PR comment.
- Declared skills loaded: `pm-dev-java:java-core`, `java-null-safety`, `java-lombok`, `junit-core`, `javadoc`, `pm-dev-java-cui:cui-testing` (D1 and D2). D2's declared `pm-documents:ref-asciidoc` was **not loaded** (rule break, § Rule check); the `.adoc` edits followed the neighbouring documents' style.
- Skills added: none beyond the declared set; the three specification parts corrected beyond the declared surface are prose corrections in the declared documentation vocabulary, reported under Residue rather than as a skill addition.

## Hypotheses

- The spec's HYPOTHESIS ("the specification states no rule for an unordered member that cannot be evaluated") — **confirmed** at `doc/specification/model-work/08-epic-coordination.adoc:284` (item 2 named only unordered overlaps) with `PM-WATCH-DISP-16` carrying the old per-row refusal; the rule is now stated there and in ADR `002`.
- The Claim Labels' OBSERVED items were re-read at the head: `EpicStagingCheck.java:84-86` (early return on the first undeclarable member), `:78-96` (ordering read after resolution), `:123-136` (`ordered` through `visited`), `EpicStagingCheckTest.java:266-280` (the old `undeclarableMember`), `:215-244` (same-epic population), ADR `002:17/:28/:49`, `EpicQueueRow.java:61` (no epic id) — all confirmed; no claim was refuted.

## Findings

Self-review, four rounds on `origin/main...HEAD` (round 4 on the operator's word after the limit):
- Round 1 (17 findings): the foreign check preceded the candidate's resolution while the docs said otherwise (major) — docs corrected; "one unrelated member never blocks every candidate" still contradicting a fail-closed rule (major) — both texts reworded; ADR `004`'s "no sibling row can enter silently" overclaim (major) — corrected to the attribution the guard rests on; minors: the "whole recovery" claim, the watch item's code choice, the stale `PM-WATCH-DISP-21` sentence, `{@code}` in AsciiDoc, the duplicated epic-id pattern (recorded in ADR `004`), an untested record-level check (test added), the foreign check and the partition (documented), the specification's refusal lists (completed), the double blank line (the formatter's output, withdrawn), a filler path, an assertion message, the unasserted wire string (own `Vocabulary` test), the weak admitted control (matched). Minor L3-2 (`Refused.paths` "sorted" vs `Set.copyOf`) left in the `PLAN-CL-07` record: out of scope by the spec.
- Round 2: N1 (major: ADR `002`'s Context still contradicted the foreign decision) fixed in `6820fe282`; N2 (two spec parts still listed two codes) fixed; N3 (dangling "item 1"), the test Javadoc remainder, the long line, the constant assertion in a behaviour test — fixed.
- Round 3: nothing open at blocker/major/minor; FN-1–FN-5 nits and F10. FN-1–FN-4 fixed in `780d7cb7a`; FN-5 (a commit subject's type) accepted, no force-push allowed; F10 out of scope.
- Round 4: FN-1–FN-4 verified, FN-5/F10 correctly dispositioned, one preference (`every other live member`) applied in `c5ddab55e`; verdict `self-review: clear`.

PR comment (head `c5ddab55e`): CodeRabbit's one inline finding — the population must keep terminal rows because the prerequisite graph is built from them — verified in the code and **fixed** in `1ca883d57` (ADR `002` item 6, ADR `004`, the guide, both watch entries and both class Javadocs now say the population carries terminal rows and only the comparison is filtered; `EpicStagingCheckTest.Ordering.orderedThroughTerminalRow` pins the chain), replied and resolved.

CI: green on every pushed head (`a9d432192`, `43ee422a3`, `6820fe282`, `780d7cb7a`, `c5ddab55e`, `1ca883d57`, `ecf3af77b`, `e26035bc8`), no failing check.

Sonar (configured, `plan-marshall_pm-mcp-core`): the head's open new-code findings went 4 → 2 → 0; the four `java:S5778`/`S135`/`S7475` smells were fixed in `05fc4adf2` and `d063c3c58`; the final read on `e26035bc8` is `confirmed`, 0 issues and 0 hotspots, quality gate `OK` (new coverage 100%, duplication 0%).

## Reviewers

- `coderabbit` (required, quota-limited, `review_complete_after_handling`): triggered `@coderabbitai review` 2026-12-13T16:25Z on `c5ddab55e`; **reviewed** (COMMENTED; summary marker `final_review_risk_coverage` with `coveredCommitId: c5ddab55e`, `kind=reviewed`). Its one inline finding is handled (reply naming `1ca883d57`, thread resolved). The done-exemption applies: the review is the review at any head, so the later heads (the two base merges) raised no obligation and no re-trigger was posted; its check is SUCCESS on every head. Standing authorization was not needed beyond that.
- `sourcery` (optional): triggered `@sourcery-ai review` 2026-12-13T16:26Z; **refused** on its monthly quota ("10,000 reviewed lines used; reviews resume on 21 December 2026"). Not re-triggered (a re-trigger before 2026-12-21 hits the same quota; it is optional and gates nothing).

## Operator questions

1. "D1 — unevaluable member" — options (1) fail closed, naming every member (recommended), (2) admit and report the unevaluated members; **selected (1)**.
2. "D2 — population contract" — options (A) `EpicPopulation` names its epic (recommended), (B) the caller owns the population; **selected (A)**.
3. "Self-review at the 3-round limit" — options (1) proceed with `budget-exhausted` (recommended), (2) run a fourth review round; **selected (2)**.
No free-text operator messages.

## Rule check

`guard: none on this harness (unenforced)` — the guard recorded nothing, so every count below is the run's own.

- **Shell file reads.** The run issued read-class shell operations where the file tools were required: `grep` on `doc/specification/model-work/08-epic-coordination.adoc`, `doc/Traceability.adoc`, `doc/implementation-watch/model-work.adoc`, `doc/plans/README.adoc`, `doc/state-catalogue`/`doc/specification`, `pm-core/.../EpicHeader.java`, `.plan/marshal.json`, and the merge markers of `doc/plans/README.adoc`; `sed -n` on `doc/Traceability.adoc`, `doc/plans/README.adoc`, `doc/implementation-watch/model-work.adoc`, `.plan/marshal.json`, `EpicPopulationTest.java`; `ls` on the epic package/ADR directories, `doc/plans` and one `.plan` directory. Each is a break of § 1's "files are read and searched with the file tools, never with shell `cat`, `ls`, `grep`, `find`, `head` or `sed`"; the content read was documentation, source and config, no credential file and nothing outside the repository.
- **Builds.** 32 builds, every one `in_process_fallback` (the daemon was `unreachable` at setup and on every build's own preflight); no `degraded` fallback beyond that routing answer, no launch-fault retry, no `killed` job, no `directory_busy`. One build (`143833`) failed on the test's own type error before the green run.
- **Base evidence.** The `{plan}-base` detached worktree was created once with the sanctioned verb at `900da1fc9` (executor `plugin_cache_generation`, `executor_produced: true`), the owner marker was written, its test copies were restored to the tracked state (file tools only) after each run, and the tree was removed clean at the end. No clone, no raw `git worktree add`, no hand-run generator.
- **Restarts and re-dispatches.** No server restart, no killed sub-agent, no model switch (`deepseek-v4.1-flash/high` throughout); the self-review sub-agent ran four rounds in one session.
- **Spec read.** `spec_source: ledger_worktree`, no `spec_differ` marker. `executor-skew`: `match` (executor `0.1.2266`, lane `0.1.2266`, read before `resolve`).
- **Deliberate scoping.** The gate ran per module (`-pl pm-workflow -am`) as the spec's Build clause allows, including after both base merges; the full-reactor `verify` exceeds the host's budget.
- **Merge.** Two base movements were merged (`5df115ae6` → `ecf3af77b`; `15c5f178b` → `e26035bc8`, one `doc/plans/README.adoc` conflict resolved in favour of the incoming row shape plus this plan's new package row); the gate, CI, the Sonar read and the review gate were re-run on each merged head. The enqueue took the queue, not a mutex.

## Build server

- Setup preflight on the worktree: **down** (`unreachable`, registered). The resolve result said the same for the project root.
- Per mechanism: `in_process_fallback: 32`, `daemon_longpoll: 0`.
- Fallbacks: every build fell back in-process with the routing reason `unreachable` (the daemon was unreachable on each build's own preflight); no `executor_absent_from_worktree` (the worktree carried a produced executor and `build-routing` answered `auto`), no launch-fault retry, no killed job.
- `runtime_stamp_reason`: absent (the resolve result carried none).

## Residue

- **Owed outside** (`plan-marshall-mcp`): the assembly's callers of the check pass the epic id with the rows they read (`EpicPopulation`), and register the refusal `foreign_population_row` beside `surface_undeclared` and `surface_overlap`. Appended to `doc/plans/owed-outside.adoc` (the register carries it under `PLAN-CL-89`).
- **Surface delta:** three specification parts corrected beyond the declared surface — `doc/specification/phase-workflows/06-finalize-re-entry-and-merge.adoc`, `phase-workflows/08-dynamic-re-planning.adoc`, `state-catalogue/17-epic-decomposition-and-review.adoc` — because each enumerated the `stage` refusals as exactly two codes and the third (`foreign_population_row`) now exists; `doc/plans/owed-outside.adoc` is R08 shared bookkeeping, not surface.
- **Accepted nits:** FN-5 (commit `6820fe282` typed `docs(epic)` although it moved a test) cannot be corrected without a force-push; the `Refused.paths` "sorted" vs `Set.copyOf` item is the `PLAN-CL-07` landing's minor L3-2, out of scope by the spec and left in that record.
- **Reviewer residue:** `sourcery` (optional) refused on its monthly quota, unchanged by this run.
- **Landing check:** `inbox landing-check` answers `complete: false` with `missing_keys: total_tokens, plugin_version` — both are the rule's `unknown`: this harness publishes no per-session token total, and the platform-runtime `runtime-info` seam answered `plugin_version: unknown` at landing time. Its `surface_delta` is `unmeasured` because the check was called without declared and realized paths; the run's own surface delta is stated above.
- **Close:** both worktrees removed, the branch refs pruned locally and remotely, `main` switched and pulled to `99bd5e2ca`; nothing owed to cleanup.
