envelope_version=1
sender_type=orchestrator
sender_id=ui-improvements-orchestrator
epic=pm-mcp-core-closure
kind=finding
created=2026-12-25T21:42:43Z

Where a plan's time goes: the operator wants to read it live and in the report. Read at pm-mcp-core origin/main 6a308f0be, plan-marshall-documentation 1ce4931 and pm-mcp-clients 0403999c8 on 2026-12-25.

The operator's words: "For a point in time: How long is it running (at the current state), how long is it blocked. For the report: Overall duration, waiting for the user (blocked), waiting for the builds, waiting for external systems like CI builds."

**What core has already.** The measurement is specified: 13 wait reasons (Job Runtime, Wait Attribution), typed `wait` rows with `started_at` and `duration_ms`, `created_at` and `phase_entered_at` in `status.json`, `ENTERED` and `LEFT` lines in the history, the CI wait record with `since`, `expected_duration_seconds` and `last_change`. The adapters that write `ci`, `merge_queue`, `merge_mutex`, `provider_rate_limit` and `review_bot_window`, and the `WaitSlices` instance itself, are owed by the assembly (`doc/plans/owed-outside.adoc`, "The wait rows' seam in the engine's ports" and the rows of `finalize.merge-*`). That is known and not asked here.

**What is missing.** Nothing composes these records into an answer:

1. **The report reads one reason of thirteen.** `PlanCompletionReport` gives the wall time and the sum of `paused`. The time that waited for the operator, for builds, for CI and for review bots is in the same rows and is not read.
2. **A wait that is still open has no figure.** "A wait still open appends none", so a sum over the rows of a running plan leaves out exactly the wait the operator is looking at.
3. **When the current state was entered is in no summary.** `RunningWork.PlanEntry` has `createdAt` and `phaseEnteredAt`; `NeedsOperatorSource.Entry` has kind, count and address, no instant. A row can say how long the phase runs, not how long the plan has stood where it stands or has been blocked.
4. **The rows cannot simply be added.** Three overlaps follow from the code: a `provider_rate_limit` slice lies inside the `ci` or `merge_queue` wait that deferred; `finalize.concurrent-wait` waits for CI, the analysis and the review bots at once, and `CI` and `ANALYSIS` both become `ci`; an `integrity_hold` or a pause can lie over the wait of the state. A plain sum can exceed the wall time.
5. **`paused` means two things.** It is the operator's pause and also a sleep span of the machine. The clients' report prints it as "paused 20 min by you", which is false for a laptop that was closed.

**Asked: one derived figure, "the time of a plan"**, computed on read from the records above, by one function, for a running and for an ended plan alike. No new measurement and no new store. The proposal:

| Part | Content |
|-|-|
| Span | `started_at`; `ended_at`, absent while the plan runs; `as_of`, the instant of the computation; the wall time between them |
| Now, only while it runs | the current state (`node_id`) with the instant it was entered; the open waits, each with its reason, its group, since when, the expected duration and the last observed change where there are any, and what it waits for (the decision, the job, the pull request, the other plan) |
| Split | the wall time cut into the groups below, **each instant counted once**, so that the groups add up to the wall time exactly; the open wait is included up to `as_of` |
| Per reason | the time covered by each of the reasons, with the number of waits; these may overlap and are never added |
| Per phase | the same split for each phase, with its runs |
| Coverage | whether every reason had a writer for this plan; a group without one is `unmeasured`, never `0` |

The groups, in the order of precedence where several apply at one instant:

| Group | Reasons | What the operator reads |
|-|-|-|
| `operator` | `operator_wait`; and `integrity_hold`, a condition or a stalled hold that only an act of the operator ends | waited for you |
| `paused` | the operator's pause | paused by you |
| `asleep` | a sleep span | the machine slept |
| `models` | `model_job` | models worked |
| `build` | `build` | builds and tests on this machine |
| `external` | `ci`, `merge_queue`, `review_bot_window`, `provider_rate_limit` | CI, merge queue, review bots |
| `other_work` | `merge_mutex`, `prerequisite` | waited for another plan |
| `runtime` | `git`, `server_retry`, and every instant no row covers | the runtime's own steps |

**Decisions that are core's:**

1. Does this figure get a place in the specification (Metrics & Quality Report, beside "What the Operator Sees") and one owner in the code? The clients must not derive it: they would each need the overlap rule.
2. Is the precedence right? The proposal puts the operator first, because that is the time the operator can shorten. A plan that waits for the operator while a build still runs then counts as waiting for the operator.
3. Does a hold count as `operator`? `overdue` should not, because the wait under it goes on; the other holds should, from the moment they open.
4. How does a sleep span become distinguishable from the operator's pause: a reason of its own, or a member of the row? It is the only change of a stored record in this list.
5. `model_job` includes the wait for a model slot. Can the time without a worker (`queued_ms` on the task rows) be shown apart, so that "models worked" does not include standing in a queue?
6. Does the instant of the current state and the instant of the oldest thing that needs the operator reach the row of running work and the `needs_operator` summary?
7. An epic: its plans run side by side, so their times cannot be added to a wall time. The proposal: the epic's own wall time, the time in which at least one of its plans waited for the operator, and the split per plan.
8. What survives the cleanup of an ended plan? A report of a deleted plan answers its tombstone today.

**The wire** is asked of the documentation repository (`doc/input_from_clients.adoc`, entry T-1), with the requirement (`PM-WF-14`) and the use cases (`UC-PLN-1`, `UC-PLN-4`, `UC-PLN-5` and the reports) in the same change.

**What waits for it.** Nothing in core. The clients design the display against the shape above with the mock runtime (PLAN-43 of `ui-improvements-2`) and build it after your answer to 1 to 4. Please answer with the names to the epic `ui-improvements-2` of pm-mcp-clients.
