envelope_version=1
sender_type=plan
sender_id=rb-v2-207-landing-main-message-from-the-bound-subject
epic=pm-mcp-core-m2-m4-v2
kind=landing
created=2026-12-01T06:48:06Z

```landing-facts
schema=landing-facts/1
plan_id=rb-v2-207-landing-main-message-from-the-bound-subject
epic=pm-mcp-core-m2-m4-v2
pr=#688
merge_state=merged
cleanup_owed=false
deliverables_total=2
deliverables_done=2
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2216
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
```

guard: none on this harness (unenforced).

# PLAN-V2-207 — landing.main message from the bound subject

Merged as `aae07cfa19df7318a908d27bb981a3cba4aa165b` through the merge queue (PR #688, branch
`fix/v2-207-landing-main-message-from-the-bound-subject`, base `main`). Setup-time base `3e281ff6`; the base moved
six commits before the enqueue and `origin/main` was merged into the branch (`cd92892c`, merge commit in the PR's
history). Main is at `aae07cfa` after `switch-and-pull`; worktree, local branch and remote ref removed; no cleanup
owed. Standing rules read: **r7**, ids **R05, R06, R11, R13, R14, R19, R20**; R13 (format versions) and R14
(durable protocols in `pm-runtime`/`core.store`) do not apply — the plan changes `pm-provider-git` only.

## 1. Deliverables

**D1 — the call site reads the bound subject (commit `fafb9ecd`, `ca3b09e1`, `cc99e7be`, `a61f5a56`).**

| Done-when | Verdict | Test | Order | Failing run | Commit |
|---|---|---|---|---|---|
| Deliverables 1 and 2 | met | see below | — | — | — |
| A bound subject is the first line, the sections follow after one blank line | met | `GitResolveMessagePrimitiveCallSiteTest.fixedMessage(FINALIZE_LAND_MAIN)`, `variants.subjectOnly`, `subjectWithTrailingLineFeed` | `test-first` | `3e281ff6` (then base), job `df76a5cf07344af0bc82c723780ac792`, log `.plan-marshall/marshalld/job-logs/df76a5cf07344af0bc82c723780ac792.log`: expected `<subject>\n\n<body>`, got the bound message alone; the trailing-line-feed case red at `a61f5a56`'s parent, job `78f20ccb414f4b8dafa455312cb5db89` (`NEEDS_INTERACTIVE`) | `fafb9ecd`, `a61f5a56` |
| `Params` has no `prTitle`, no production class reads one | met | `noPullRequestTitle` (closed component list) | `test-first` | same base run: expected `false`, got `true`; repo-wide search finds `prTitle` only in the test's contract literal | `fafb9ecd`, `cc99e7be` |
| The other call sites answer as before | met | the eight remaining call-site expectations, `boundMessageWins`, `missingInput` | `none` (regression guard) | — | `fafb9ecd` |
| A scratch mutation restoring the title as the subject fails the new tests | met | `fixedMessage(FINALIZE_LAND_MAIN)`, `variants`, `noPullRequestTitle` | `mutation-after` | at `ca3b09e1` with `Params.prTitle` re-added and used as the subject: job `03c2e3ed8aad418cafa7b5eb12bc949e`, log `.plan-marshall/marshalld/job-logs/03c2e3ed8aad418cafa7b5eb12bc949e.log`; mutation reverted, tree clean | `ca3b09e1` |
| Build: `verify -Ppre-commit`, `verify -pl pm-providers/pm-provider-git -am`, `verify -Pcoverage` | met | — | `none` | — | — |
| Sonar: the head's read is `0` or every key is operator-selected | met | read at `cd92892c`: 0 (issues + hotspots); quality gate passed | `none` | — | — |
| Companion: grep the assembly and state the obligation | met **as the stated obligation**; the grep was not run | — | `none` | — | — |

The "fails at `90505ad2`" clauses were proven **at `3e281ff6`**, the base the worktree was created from and a later
main that carries the same pre-fix code (`FINALIZE_LAND_MAIN` building from `prTitle`). The literal `90505ad2` was not
materialised as a detached base tree; the red output above is the evidence, and it is from unfixed code. Reported as a
deviation, not as evidence at the spec's literal sha.

The **companion** clause: the assembly `plan-marshall-mcp` is a separate checkout, and the lane's repository-boundary
rule forbids reading outside this repository, so the binding was not grepped and the spec's own claim label records it
as unverifiable. The obligation is real and stays open for the landing: the assembly must bind
`message = slot.landing_message` (and the optional `body`) and stop passing `prTitle` before or with this SNAPSHOT;
until then a `landing.main` run falls to `needs_interactive` (safe, but a lane fault surface), and an assembly built
against the new SNAPSHOT with `prTitle` does not compile.

**D2 — the developer documentation (commits `f3e54b9b`, `7e34c5b8`, `da592c7d`).** Met: `provider-git-primitive.adoc`
names the bound `message`, the optional `body` and the no-fixed-message route, and links ADR
`provider-git-primitive/013`; the `CallSite.FINALIZE_LAND_MAIN` and `Params` Javadoc are updated; the Traceability
row's `Verified by` list now names `GitResolveMessagePrimitiveCallSiteTest` (it was missing before this PR) and its
`Documentation` list names ADR 013. The re-ground record's "Traceability row that names the call-site's inputs" does
not exist (binding record of 2026-11-28), so nothing there names the inputs.

**Per-head test runs** (`module-tests` = `package`): `df76a5cf` (red, `3e281ff6`), `1c74ca9b` (`f3e54b9b`),
`8ec33654` (`7e34c5b8`), `65f18929` (`a61f5a56`), `9edd3e88` (post-merge `cd92892c` tree); every pushed head was also
covered by `verify -Ppre-commit` on the same content (`850b0381`, `42e5af19`, `d0473bf4`, `d313a219`, `f762d773`).

## 2. Personas and skills

| Step | Persona |
|---|---|
| D1 production code | `persona-implementer` |
| D1 unit tests | `persona-module-tester` |
| D2 documentation | `persona-documenter` |
| both self-review rounds | `persona-code-reviewer` |

D1 skills: `pm-dev-java:java-core`, `pm-dev-java:java-null-safety`, `pm-dev-java:javadoc`,
`pm-dev-java-cui:cui-testing`. D2 skills: `pm-documents:ref-asciidoc`, `pm-dev-java:javadoc`. `skills added: none` —
the diff stayed inside the Expected Surface. The ADR is an R06 decision record, not a domain skill.

## 3. Hypotheses

- OBSERVED claim 1 (the call site builds from `prTitle`): **confirmed**, `GitResolveMessagePrimitive.java:198-206` at
  `3e281ff6`; `Params.prTitle` at `:310-312`, `:319-320`, `:334-335` (the spec cited `:194-205`, +4).
- OBSERVED claim 2 (the test and the doc carry the old shape): **confirmed**,
  `GitResolveMessagePrimitiveCallSiteTest.java:43-53,71-91`, `provider-git-primitive.adoc:200` (the spec cited `:193`).
- OBSERVED claim 3 (the call site now runs `step_or_fallback` with `message = slot.landing_message`): **confirmed**,
  `doc/specification/workflow-dsl/06-reusable-sub-workflows.adoc:271`; `ADR_RENUMBERING` stays at
  `GitResolveMessagePrimitive.java:266`.
- HYPOTHESIS (`CommitMessages.validate` accepts a landing subject): **confirmed** — `ready()` validates every resolved
  message (`GitResolveMessagePrimitive.java:141`) and a plain subject plus body passes.
- HYPOTHESIS (the assembly binds nothing yet): **not verifiable** from this checkout; the spec already records it so,
  and the lane's boundary forbids the grep.

## 4. Findings

**Self-review round 1** (sub-agent, `persona-code-reviewer`): 14 findings. Fixed: `verify -Ppre-commit` wasn't run
(run at `ca3b09e1`, licence/OpenRewrite 0 rewrites, job `d81138bf…`); the mutation wording (replaced by a faithful
title restoration, `03c2e3ed…`); `landMainWithoutSubject` body data (`messages.next()`); body-append unpinned
(`boundMessageWins` now binds a body); missing `isRecord` assertion; a false `@return` clause; the hook parameter
renamed to `message`; the class-Javadoc bullet; the invalid-subject literal marker. Declined with reasons: the
companion grep (boundary rule, above); the pre-existing empty-body composition (residue, below); the pre-existing
wording contradiction in `workflow-dsl/06` (residue); build/commit timing (explained).

**Self-review round 2**: no code findings; the one open item was the Companion obligation, now stated above.

**CI**: green on `ca3b09e1` (run `46501067868`), `da592c7d` (run `46514532974`) and `cd92892c` (run `46586968979`,
the merge-group run `46590542416` also green).

**PR comments** (all handled; every thread replied and resolved):

- `sourcery-ai` "Landing assembly stops building" — answered: the removal is the spec's requirement; the companion
  assembly change is owed outside this checkout.
- `sourcery-ai` "Landing subject decision undocumented" — fixed in `7e34c5b8` (ADR provider-git-primitive/013),
  linked in `da592c7d`.
- `sourcery-ai` "New verification untracked" — fixed in `7e34c5b8` (Traceability `Verified by`/`Documentation`).
- `sourcery-ai` "Automatic landing is diverted" — answered: the rollout order is the companion obligation.
- `sourcery-ai` "Renamed title input escapes test" — fixed in `cc99e7be` (closed `Params` component list).
- `coderabbitai` "A subject ending in a line feed sends the landing to interactive composition" — **confirmed** against
  `ConventionalCommitValidator.RULE_BODY_SEPARATION` ("more than one blank line separates the header from the body");
  fixed in `a61f5a56` with `message.stripTrailing()`, test `subjectWithTrailingLineFeed` red first (job
  `78f20ccb…`) and green after (job `bae419fa…`).

**Unexplained file**: the merge brought `pm-runtime/.../icon/IconStoreTest.java`, and `verify -Ppre-commit` rewrote its
fully-qualified `org.junit.jupiter.api.Assumptions` into an import (OpenRewrite `ShortenFullyQualifiedTypeReferences`).
Reviewed and committed as `cd92892c` per the repository's rewrite rule; it is not part of this plan's logic.

## 5. Reviewers

| Reviewer | Status | Head reviewed | History |
|---|---|---|---|
| `coderabbit` (required, quota-limited, review-complete-after-handling) | reviewed | `da592c7d` (marker `kind=reviewed`, `coveredCommitId=da592c7d`; merge risk Low) | triggered 19:58:50Z (refused, quota), 21:33:44Z (refused), 23:22Z (refused), escalated `full review` 00:54Z (refused), 02:26Z (refused), 03:57:59Z → review triggered 03:58:06Z, reviewed 04:03:10Z; its one finding handled in `a61f5a56`; no re-trigger after the later heads (flagged reviewer with a qualifying review) |
| `sourcery` (optional, quota-limited) | reviewed, then silent | `ca3b09e1` (reviews at 20:01:52Z and 20:03:18Z) | 5 threads, all handled and resolved; re-triggered 05:58Z after the merge head; its check then answered `SKIPPED` (quota), which gates nothing |

## 6. Operator questions

1. **Executor skew** — asked when `executor-skew` reported `skew` (0.1.2209 vs lane 0.1.2216); options
   `Regenerate the executor (Recommended)` and `Stop the run here`; selected **"Regenerate the executor"**.
   `generate_executor preflight` regenerated in place to 0.1.2216; the re-check answered `match`.
2. **Ask-at-refine of the spec** — "when `finalize.land-main` has no bound `message`, what should `git.resolve-message`
   answer?"; options `needs_interactive (Recommended)` and `A derived subject`; selected **"needs_interactive"**.

No free-text operator messages besides the task brief.

## 7. Rule check

- `guard: none on this harness (unenforced)` — nothing was enforced, so no guard log line is claimed. No counted
  refusal from a guard.
- **Shell rule breaks by this run** (reported, not excused): file listings and content reads with `ls`, `head`,
  `grep`, `sed` instead of the file tools (early repository inspection, the daemon build logs, the specification
  excerpt, the maven logs); one `ls … | head` pipeline; and one `python3 - <<'EOF'` heredoc to read a Surefire XML
  report. The lane's Shell rule forbids all of these. No repository file was edited from the shell.
- **Reads outside the repository root**: the installed skill text under `~/.config/opencode/skills/…` (needed because
  the loaded skill was truncated) and the daemon job logs under `~/.plan-marshall/marshalld/job-logs/` (the build
  result names them and the Evidence rule requires reading them). Both are outside the root the lane names; neither
  touched credentials or configuration.
- **Git**: no staging of everything, no `stash`/`restore`/`checkout --`/`rebase`, no force push; the base was brought
  in by merge.
- **Commit trailer**: every commit ends with exactly `Co-Authored-By: plan-marshall <noreply@cuioss.de>`; the PR body
  carries no attribution footer.
- **Executor skew**: `skew` → regenerated with the operator's selection, then `match`.
- **Spec read**: `spec_source: ledger_worktree`, no `spec_differ` marker at setup or at landing.
- **Builds**: every build went through the resolved build notation; two spec-named argument forms
  (`verify -Ppre-commit`, `verify -Pcoverage`, `verify -pl … -am`) were run through that same notation because the
  resolve map publishes no separate canonical for them.
- The self-review sub-agents were instructed with section 1 verbatim; they reported no rule break of their own and
  edited nothing.

## 8. Build server

Setup preflight: **ready** (registered, version 1). Every build was routed: `mechanism: daemon_longpoll`,
`requested=auto`, `resolved=routed`, `reason=None`. No `degraded` result, no `in_process_fallback`, no launch-fault
retry, no `killed` job. Seventeen builds in total; several submits reported `queued` behind the machine-global slot
and were re-attached with a bounded wait (no retry, no mode change). Per-build job ids are recorded in the progress
file. `runtime_stamp_reason` was not carried; `plugin_version` itself is `unknown` (the resolve seam reports the
bundle version as unknown on this flat install).

## 9. Residue

1. **Companion (owed, cross-repo)**: `plan-marshall-mcp` must bind `message = slot.landing_message` and stop passing
   `prTitle`. Until it does, a `landing.main` run goes to `needs_interactive`, and an assembly built against this
   SNAPSHOT with `prTitle` does not compile. Not verifiable from this repository.
2. **Literal base sha**: the red runs are at `3e281ff6`, not the spec's `90505ad2` (same pre-fix code); no detached
   base tree was materialised.
3. **Pre-existing, not fixed here**: `withBoundMessage` composes `subject\n\n` for a bound empty body (the same shape
   the `prTitle` code had); `doc/specification/workflow-dsl/06-reusable-sub-workflows.adoc:303` still says "No call
   site in the table binds `message` or `files`", contradicting `:271` and the matrix row — outside this plan's
   surface, for the orchestrator.
4. **Reviewer quota**: CodeRabbit needed six triggers and one escalated trigger across ~8 hours because of the
   account-level free-review limit; Sourcery's later re-review answered `SKIPPED`. Neither left a finding open.
5. No base worktree, no temp files, no worktree and no branch left behind.
