envelope_version=1
sender_type=plan
sender_id=rb-v2-233-condense-the-model-work-specification-and-watch-files
epic=pm-mcp-core-m2-m4-v2
kind=landing
created=2026-12-03T16:40:09Z

guard: none on this harness (unenforced)

```landing-facts
schema=landing-facts/1
plan_id=rb-v2-233-condense-the-model-work-specification-and-watch-files
epic=pm-mcp-core-m2-m4-v2
pr=#715
merge_state=merged
cleanup_owed=false
deliverables_total=4
deliverables_done=4
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2235
steps=setup:done,implement:done,build-gate:done,self-review:budget-exhausted,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=1
review_body_findings_handled=1
sonar_open_new_issues=unknown
step.sonar-roundtrip.open_issue_rules=unknown
```

# PLAN-V2-233 — landing

Standing rules: r7, R01, R05, R07, R08, R10, R19, R20. Spec read from the ledger worktree (`spec_source: ledger_worktree`, no `spec_differ`).

PR #715, merged through the queue as `382035ee2e1afa9a6fdb7500c50f39f916896c39`.

## 1. Deliverables

Ceiling used: answer A of the spec's Ask at refine (84,585 / 76,409 / 63,430 / 18,913), which the epic row records as the intended reduction.

**D1 — the watch, met.** `doc/implementation-watch/model-work.adoc` 100,479 → **84,537** at the merge commit (`git cat-file -s HEAD:<path>`), ceiling 84,585. Checks: 70 `[#PM-WATCH-(DISP|CLI)-n]` anchors before and after; 20 `Fixture::` lines verbatim; the twelve named test classes present; `PLAN-V2-(162|200|202)` no longer occurs; the seven blocks over 2,200 bytes each smaller; no item retired, so the `70` row of `doc/ImplementationWatch.adoc` is unchanged. Evidence order: `none` (a documents Done-when: no test, no failing run; the size and grep clauses are commands a reviewer runs).
**D2 — `01-roles-and-configuration.adoc`, met.** 77,357 → **75,859**, ceiling 76,409. The three named paragraphs and the release-pinning restatement are each smaller; 26 anchors and the fourteen requirement ids unchanged.
**D3 — the two store-schema parts, met.** `12` 69,168 → **63,344** (ceiling 63,430); `16` 19,649 → **18,771** (18,913). Anchors 20 and 6 unchanged; no `include::` line or JSON schema block touched; `PM-*` sets identical per file.
**D4 — the closing check, met.** The census is in the PR body and here; the two PLAN-V2-50 leftovers were searched for and found neither; no inbound link was broken and no citing file needed repair.

Per-head build runs: `56aa0350` (quality-gate 1,130 s, module-tests 1,020 s, verify 1,015 s), `ee2fd40c` (verify 1,018 s), merge head `383c07db` (verify 1,027 s). CI green on `383c07db`.

## 2. Personas and skills

Documenter persona (`persona-documenter`) and `pm-documents:ref-asciidoc` for every deliverable, as declared. `persona-code-reviewer` for the self-review round. No skill added for surface drift; the touched set is exactly the spec's Expected Surface minus the `doc/ImplementationWatch.adoc` row (no retirement).

## 3. Hypotheses

- "a further 10–15 % of the watch is restated specification text in Guard paragraphs" — **confirmed**: the Guard fields and the `Hazard::` incident retellings carry the cut.
- "`12` holds about 4.7 KB of repeated text in the three large sections" — **confirmed**: 5,824 bytes left the file.
- "the two PLAN-V2-50 leftovers are findable in the four files" — **refuted**: the condensation found neither.
- Anchor counts at `3fbf2389` (30 / 21 / 6) — **refuted at the head**, which carries 26 / 20 / 6 (`01`, `12`, `16`); the anchors themselves are preserved.

## 4. Findings

**Self-review round (run after the merge, on the merged diff).** Three open items, all reported as residue below: (a) `12-machine-stores.adoc:363` lost its verb — "… are link:…[Credentials & Enrolment Specification, Security Audit Trail]" should read "are specified in"; (b) PM-WATCH-DISP-37's guard lost the two "never" clauses about a dependent row's start; (c) PM-WATCH-DISP-60's eligibility lost "the run is repeated against the job runtime's own launch". Nits: the `Anchor::` sub-locators dropped in about eight items, and three residual duplications (`12:62 ↔ :346`, `12:13 ↔ :309/:355`, `16:65 ↔ 01:325-326`). Everything the brief guarded — ids, anchors, fixtures byte-identical, test classes, schema blocks, includes, requirement citations, AsciiDoc structure — is intact.

**PR review (CodeRabbit, head `56aa0350`).**
- `coderabbit inline inline-1` — the qualification-record pointer was circular; **fixed in `ee2fd40c`**, the paragraph now states the project-first lookup and points at `filesystem-layout/03-project-store.adoc#role-sets`. Thread replied and resolved.
- `coderabbit additional additional-1` — DISP-71's guard did not reach past the queue-scan limit; **fixed in `ee2fd40c`** by restoring the sentence. Disposed with `ee2fd40c`.
- Sourcery (optional): reviewed `56aa0350`, raised nothing.

**CI:** green on every pushed head.

## 5. Reviewers

| reviewer | state | head reviewed | history |
|---|---|---|---|
| coderabbit (required) | reviewed | `56aa0350` (an ancestor of the merge head; `review_complete_after_handling`) | trigger refused on quota at 11:04Z ("next included review available in 32 minutes"), re-triggered at 11:42Z after the wait, review landed 12:07Z; both findings handled, so no re-trigger was posted for the later heads |
| sourcery (optional) | reviewed | `56aa0350` | one review, no findings |

`review-gate --required-reviewer coderabbit` on the merge head: `merge_allowed: true`, `all_handled`.

## 6. Operator questions

1. "The merge gate's Sonar condition is undecidable for PR #715 … how should I proceed?" — options: *Merge, recording the undecidable read* (marked recommended) / *Hold the PR unmerged*. **Selected: merge, recording the undecidable read.**
2. "Does your merge decision cover this head?" (the head moved from `ee2fd40c` to `383c07db` when `origin/main` was merged in) — options: *Merge at the merged head 383c07db* / *Hold the PR*. **Selected: merge at the merged head.**

No free-text operator messages.

## 7. Rule check

- `guard: none on this harness (unenforced)` — no tool-call guard exists on this harness, so nothing was enforced and no guard-log line is claimed. The run's own shell file operations were reads (`wc -c`, `git*` plumbing, executor calls), every build was routed and waited in the calling shell, and every script went through `python3 .plan/execute-script.py`. One deviation: `wc -c` was used to measure file sizes, a read-class shell operation the rule prefers through tooling; the sizes are independently confirmed with `git cat-file -s` at the merge commit.
- `executor-skew`: **match** (executor 0.1.2228, lane 0.1.2228). The executor later read 0.1.2235 at landing time; no lane text changed under it.
- Four read/edit helpers were dispatched for the condensation blocks and two for the specification files, all with the preservation rules as their brief; their work was verified here (counts, sizes, validate, diff review) before committing.
- Self-review ran after the merge rather than before the PR — the process deviation of this run; its findings are the residue below.

## 8. Build server

Preflight at setup: **ready** (registered). Five builds, all `daemon_longpoll` (mechanism from the client's own `[BUILD-SERVER] resolved build` line): quality-gate, module-tests, verify at `56aa0350`; verify at `ee2fd40c`; verify at `383c07db`. No fallback, no retry, no `killed` job. No `runtime_stamp_reason`.

## 9. Residue

1. **`12-machine-stores.adoc:363`** — the sentence lost its verb ("are link:…[Credentials & Enrolment Specification, Security Audit Trail]" for "are specified in"). One-word repair; `12` has 86 bytes of headroom, so it fits. Needs a follow-up change (this plan is merged and does not touch `main` again).
2. **PM-WATCH-DISP-37 and PM-WATCH-DISP-60** — two "never"-bearing guard clauses the condensation removed; restoring them costs about 150 bytes, which the watch's 48-byte headroom cannot carry. This is the case the spec's Standing Constraints name: the ceiling cannot take the restoration without breaching either the size clause or the rule, so the plan reports the figure reached (84,537, inside the ceiling) and names the two clauses for a staged follow-up.
3. Anchor sub-locators dropped in about eight watches (the section id still resolves) and three residual duplications in `12` and `16` — cosmetic, for the same follow-up.
4. The `Sonar` condition was merged undecidable on the operator's explicit selection, recorded above; nothing is reported as a measured zero.
