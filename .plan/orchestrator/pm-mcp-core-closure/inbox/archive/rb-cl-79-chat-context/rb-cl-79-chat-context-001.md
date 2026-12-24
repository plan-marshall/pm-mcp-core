envelope_version=1
sender_type=plan
sender_id=rb-cl-79-chat-context
epic=pm-mcp-core-closure
kind=landing
created=2026-12-24T08:29:13Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-79-chat-context
epic=pm-mcp-core-closure
pr=#1215
merge_state=merged
cleanup_owed=false
deliverables_total=7
deliverables_done=7
total_tokens=unknown
harness=claude
model=claude-fable-5-2,claude-sonnet-5-6
effort=not-named
plugin_version=0.1.2311
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=14
review_body_findings_handled=14
sonar_open_new_issues=0
```

# Landing PLAN-CL-79, what a chat knows

Landed in two pull requests because of the 100-file limit of a review: #1214 (merge `7bc7ed3ac`, deliverables 5 to 7)
and #1215 (merge `6cb93821a`, deliverables 1 to 4). Runner: the project skill `land-spec` on Fable; one mechanical
edit of a test file was done by a Sonnet sub-agent.

## Standing rules

Revision s6 (2026-12-22). Rules of the spec: R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R16, R18, R19, R20.
Executor skew: executor 0.1.2311, lane 0.1.2316 (last number, 5), continued by the owner's decision of 2026-12-22.
Failing runs were made at the merge base, as the spec's constraint of 2026-12-23 says.

## Deliverables

1. The chat worker and the chat of a paused plan: done (#1215). `pm-runtime` `ChatWorkerBinding`, the supervisor's
   chat requests and slots, `core.spi.ChatOfferBinding`, the chat rules of `TaskProtocol`. Failing runs
   `6442f365a4e946b4a520e79fc02c6142`, `f6d5e6ec2a75`.
2. The writer-role narrowing and the chat skill: done (#1215). Failing runs `8049a663748b`, `76594acfd14b`.
3. The pushed core per subject and the context summary: done (#1215). `core.spi.ChatCorePort`, `ChatCore` with four
   readers, `ChatContextSummary`, the fact `context` of `chat.open`. Failing run
   `1b978671f9dc4244b326ec60b5d255ed`.
4. The act named, never performed: done (#1215). Failing run `eeafa27131cd`.
5. The origin of every change a chat leads to: done (#1214), seven records.
6. The review commit guards each item's reviewed version, writes the row first, bounds the ordinal: done (#1214).
   Failing run `d1006059de2b4016801ac2ef431a492e`. The two threads of #996 are answered and resolved.
7. The relay's job token stays out of the command line: done (#1214). Failing run
   `790d6702b27f43b49d717ef407f485f0`.

Final gates of #1215 at `e5a0b0b51`: `verify -Ppre-commit` `6ab6d955e4d2` (no rewrite), `verify -Pcoverage`
`4471bbde8431`, integration tests `15ee52d95f1a` (pm-core) and `50fdac33a43e` (pm-runtime). Final gates of #1214 at
`67dcc8e7f`: `981e9de4c7c3`, `b792c0c88dab`, `ba876eb9e18b`, `a479e88ed941`.

## Hypotheses

- "The `read_only` class and the declaration of `chat-reply` are all the narrowing needs": refuted. The composition
  check refused a `writer` role for the kind; `RoleUse.narrowsWriter` and `ModelJob.chatForm` were needed, and the
  launch had to drop the PM-MCP tools outside the `read_only` set.
- "The warm-slot and offer machinery serves a chat-bound generation without a new slot kind": partly refuted. No new
  slot kind is needed, but the supervisor counted a chat's worker against the role's `count`, and the offer knew no
  chat; both were built.
- The queue task record has no entity kind: a `chat-reply` task is told by its state id `chat.reply`.

## Findings

- `sonar_open_issues`: 0 at the head of both pull requests, quality gate OK (new coverage 91.5 % in #1214, 96.5 % in
  #1215). Fixed, none dismissed: 8 findings across three heads of #1214 (S2386, S1117, S3776 among them), 22 at the
  first analysis of #1215 (18 × S3457, one bug S2637, S8491, S6878, S1612).
- CodeRabbit: #1214 two reviews, 7 threads and 11 body findings (6 fixed, 5 answered); #1215 one review, 10 threads
  (9 fixed, 1 answered) and 3 body findings (3 fixed). All threads resolved. `review-gate` reported
  `review_body_findings_total: 0` for both; the 14 above is my own count.
- Sourcery reviewed neither pull request (allowance used).
- The independent review before #1215 found four major defects in my own work, all fixed before the pull request: a
  fresh chat worker was never offered its turn; an unbound turn went to the role's writer worker; the binding took
  warm or fresh from the artifact's form instead of the qualified form; the binding never dropped its entries.
- The pre-commit gate rewrote files on three of five runs of part 2 (indentation and import order of new tests),
  each costing one more build.

## Decisions taken without asking

- Part 1: the reviewed version of a register item is the SHA-256 of its record (a timestamp could not tell two edits
  of one instant apart); the queue row gains `promoted_from`; a row is owned by item id, staged fields and origin,
  which departs from the spec's "draft version"; the draft members are required-nullable; the re-planning record's
  `chat_id` and `turn_id` are required; the port `OfferedActs` is the assembly's; the split was cut before the whole
  work was done.
- The reason code `tool_set_advisory` is this plan's: the specification names the rule and no code. It is a fourth
  disabled reason where the State Catalogue speaks of three.
- A harness without a `read_only` class disables the chat on every platform with `role_unqualified`.
- The context summary is rendered on read (`ChatCore.summary`, the fact `context` of `chat.open`) and is no member of
  the chat record.
- The chat's slots reach the supervisor through a second constructor; slot pressure is
  `WorkerRecycling.yieldIdleSlot`, which takes an idle chat generation first.
- Where a binding is wired, a turn bound to no generation waits and no role worker takes it; the pause spares a
  chat's turn only there. Without a binding the turn is a task of its role and a pause holds it.
- `ChatReply.submit` answers `NotAnswered` (`too_long`, `turn_ended`) beside accepted and refused.
- A decision of a log with a refused line is rendered as one line that says it cannot be read.
- Commits no reviewer saw: `aafde7f64`, `3eccd9bee`, `67dcc8e7f` (#1214); `2ea97f4f2`, `e5a0b0b51` (#1215, the
  incremental review was held back by CodeRabbit's rate limit).

## Questions asked

None.

## Residue

- **For the specification's owner:** a harness tool of a `writer` artifact stays in the chat worker's tool list.
  Model Work § Tool Sets rests the contract on the confinement and, without it, on an `enforced` tool set; no rule
  names which harness tools the `read_only` class allows. Without confinement and with an `enforced` set, a writing
  harness tool the artifact names remains usable. CodeRabbit raised it as major; answered, not changed.
- Nothing of part 2 is wired. `doc/plans/owed-outside.adoc`, row "The chat worker's wiring", lists what
  `plan-marshall-mcp` owes: the binding's construction and slots, `serve`, `turnClosed`, `chatEnded`, the retry of a
  declined turn, `ChatCore` bound to its port, `OfferedActs`, `ReadOnlyContract`, the refresh of `context` per turn.
  The read-only contract is proven against the fixture harness only; the live run on a harness is owed.
- The core leaves out the table members no store here holds: a plan's holds, the pull request's number and state,
  `since_last_turn`, the findings of a decomposition's checks, what a decision blocks, the phases with durations of
  ended work. The guide `workflow-chat.adoc` gives each reason.
- A line of the core is never cut, so a decision part with a very long envelope passes the core budget; a newest
  reply that alone exceeds the window leaves the window without a turn.
- The lists of a plan's open decisions and of the decisions of ended work give the readable log lines only. An
  ended epic's decisions are read from the live epic scope.
- A plan chat without a worktree names no plan, so the plan's end does not end its generation; the idle release
  does. The generic idle recycle and the role's start-failure guard apply to a chat's generation.
- `tool_set_advisory` is checked at `chat.open`, not per turn.
- Part 1: an orphan staged row after a changed promotion; row-first lets admission see an unpromoted row;
  `DecompositionSubmits` drops an origin on a re-stage; the ordinal defect of `DecompositionChecks.toQueueRow` is
  left to its owner; the member lists of the codecs are not derived from the schemas.
- The package file `doc/plans/chat-context.adoc` is deleted and its index row is `done`; `chat-reply-stream` is
  `done` in the index while its file still exists (not this plan's).
