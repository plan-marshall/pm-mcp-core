envelope_version=1
sender_type=plan
sender_id=rb-cl-60-source-intake-external-sources
epic=pm-mcp-core-closure
kind=landing
created=2026-12-26T11:58:31Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-60-source-intake-external-sources
epic=pm-mcp-core-closure
pr=#1263
merge_state=merged
cleanup_owed=false
deliverables_total=8
deliverables_done=8
total_tokens=unknown
harness=claude
model=claude-opus-5-6
effort=not-named
plugin_version=0.1.2326
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=15
review_body_findings_handled=15
sonar_open_new_issues=0
```

# PLAN-CL-60: landed

Two pull requests, because the plan changes more than the 100 files a reviewer accepts: #1254 (deliverable 6, merge
commit `2fe268f19`) and #1263 (deliverables 1 to 5, 7 and 8, merge commit `d2a50ae3a`). The spec expected Fable; the run was
made on `claude-opus-5-6`. Executor 0.1.2311 and lane 0.1.2317 at the start; `resolve`
answers 0.1.2326 for both after the merge, so the plugin changed during the run.

## Standing rules

Revision s6 (2026-12-22): R01 R02 R05 R06 R07 R08 R10 R11 R12 R14 R15 R19 R20 R22.

## Deliverables

All 8 are met; the bodies of the two pull requests name the tests of each "Done when".

1. A fetch refused for the rate limit fails the source with `rate_limited` and the reset, and is not repeated.
2. `SourceScreening` screens the stored files; nothing is read while `unscreened` or `suspicious`.
3. A failed or missing screener leaves `unscreened` with its cause; retry, removal and acceptance are audited.
4. `LessonClaimEnd` retires a claimed lesson at a landing and releases it at every other end. Nobody here calls it at a
   landing yet (K-1).
5. `PullRequestFlags` holds a foreign pull request that changes an instruction file or a protected path.
6. The level-1 cleaning holds against hostile Markdown (#1254).
7. A document move deletes the originals after the creation, never before (`MovedDocumentsCompletion`).
8. `references.json` is staged in the transaction that creates the plan; `ReferencesCreatePort` is gone.

## Hypotheses

- The rate-limit answer and the verdict reader were already built (PLAN-CL-59, PLAN-CL-41): confirmed, built upon.
- Deliverable 6 fails at the base: confirmed, 8 failures of `HostileMarkdownTest` (`0113eb42`). The mutation run
  `1391f167` failed exactly the 3 tests it should.
- The classes of the other deliverables did not exist at the base, so they have no failing run there.

## Findings

- Internal review of the whole diff before the first gate: 21 findings on part 2 and a rewrite of the tag reader on part 1.
- CodeRabbit, #1254: 10 threads and 6 findings of the body. #1263: 18 threads and 9 findings of the body (two full reviews,
  of `9a5759e89` and `82fe38c72`). All are handled: one thread is declined (the raw comparison of `merge_outcome`) and one
  body finding is answered as intended (a held move of an archived plan). `review-gate` counts 1 body finding for #1263.
- Two answers to CodeRabbit were wrong and it said so: `screen_accepted` lacked `os_principal`, and a directory that may be
  written to but not opened ended the walk of the forced directories as a success. Both are fixed in `933370317`.
- A fresh internal review of the fixes for the first review of #1263: 3 major and 5 minor findings. The worst was a file moved
  first and picked again by copy, which was still deleted after the creation. 7 fixed, 1 kept because the specification asks
  for it (no acceptance covers a file without a diff) and documented.
- The second CodeRabbit review of #1263, which no gate asked for, found a major race: a source removed and added again under
  the same id before the write took the verdict of the first one. Fixed in `1d176ce44`; the test fails without the check.
- R18: `sonar_open_issues` = 0 at `1d176ce44`, quality gate OK. 11 findings were fixed on the way, none dismissed.
- Sourcery (optional) reviewed neither: its allowance was used up for #1254, and #1263 is above its limit of 2500 lines.

## Decisions taken without asking

- The split into two pull requests.
- A text that does not settle after 8 passes of the cleaning is withheld.
- An edited record of moved documents holds the move and is left as it is.
- A pull request with a cut list of files, or a file without a diff, never passes `recheck`: the operator removes it.
- An archived plan is kept by the cleanup while a lesson is still claimed by it.
- `AuditEvent.GrantOperator` is renamed `ActingOperator`, because an acceptance names its operator the same way.
- The held move of a plan that was archived is not completed any more: the originals stay.
- Commits no full review saw: of #1254 those after `1c60684b3` (head `13f3cd840`), of #1263 the last one, `1d176ce44`. Both
  hold fixes the reviewer asked for, and it read them in its threads only. No spec asks for a review of the final head.

## Questions asked

None.

## Residue

Owed to plan-marshall-mcp (rows in `doc/plans/owed-outside.adoc`): the port adapters, the screener job, `recheck` with
freshly read diffs at launch and adopt, `accept` with the operator, the call of `LessonClaimEnd` at a landing, the
registration of the two reconcilers, the completion of a move in the epic bootstrap, `removalEnded`, and the origin of a
request for the four intake calls.

Owed by the spec's own decision: the length of a long URL segment and the table of tunnel hosts.

Left for a follow-up:

- The rule `role_override` is quadratic on newlines (the specification's pattern, not changed).
- The bound of list items has no owner since `clampItems`, which nobody called, is removed.
- The payload of an escape sequence that stage 1 removes is not scanned by the rule table.
- The refusing mode refuses every link reference definition, so a recorded kit skill with one cannot be repaired.
- Files an instruction file imports (`@path`) are not resolved.
- A change of `.marshall/**` is not flagged, hooks excepted (open question `foreign-pr-team-configuration`).
- `screen-verdicts.jsonl` and the workspace file `mcp/status.json` that counts `BT-<n>` have no owner.
- `doc/plans/start-source-intake.adoc` keeps two open tasks.
- `recheck` reads the acceptance from the pending entry, which the creation deletes. A launch on the head after the creation
  needs a reading of the plan's copy of `flagged-changes.json` (in the owed row).
- `accept` names the source by its id alone. A client that shows one source while another client replaces it accepts the
  new one; the audit record names the digest that was accepted.
- What this runbook could say: review the fixes of a review round with a fresh agent before the gate build, because both
  rounds of fixes on #1263 held a major defect of their own or left one open.

The runs of the merge commit on `main` are green (build, integration tests, Scorecard), and the `SNAPSHOT` is deployed.
