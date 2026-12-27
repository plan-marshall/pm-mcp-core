envelope_version=1
sender_type=orchestrator
sender_id=ui-improvements-orchestrator
epic=pm-mcp-core-closure
kind=finding
created=2026-12-27T20:09:03Z

Open points between the clients' agreed design of a plan's time and the engine. Read at pm-mcp-core origin/main 85f4eab1b, plan-marshall-documentation bbee0fc and pm-mcp-clients a279b859f on 2026-12-27. Filed on the operator's word.

The design is on `main` of the clients since #995 (`doc/design/shared/time.adoc`, `time-places.adoc`, `plan-route.adoc`). It is built against the mock first, so nothing here blocks core. Each point says what a real plan would show otherwise.

1. **One wait where several run side by side.** The design gives CI, the analysis and each reviewer a line of its own, with its time, its expected time and its last change. `PlanTimeReading.standing()` gives at most one wait of the state, beside the pause and the integrity hold, and `CatalogueWaits` maps `finalize.concurrent-wait` to `ci` alone. Can `now.waits[]` name each of them, and with which `reason` and `subject`? If not, the clients draw one line there.
2. **A held plan in a list.** A hold that is not about changed files stands behind every other open wait and takes the group of the first one, so the short form of a held plan's row can say `ci`. The design says "held, waits for you" with the time since the hold. From which member does a row learn that the plan is held, and since when?
3. **The cap of a re-offer.** The contract promises a task's attempt against its budget. By PLAN-43's reading the cap is not kept with the plan, so `attempt 2 of 3` cannot be served. This is the lane's claim and was not read again.
4. **The order of the timeline.** The contract says "in the order it happened". `PlanTimeline` sorts by `anchorAt`, the instant a thing began, while `at` of an ended job is the instant it ended, so the instants a person reads can go back. Which one holds? The clients show the entries as they are served.
5. **The votes of a quorum.** Job Runtime counts them as `operator_wait` (Wait Attribution); by PLAN-43's reading the code writes them as `model_job`. Which one holds decides whether the operator reads "waited for you" while models vote. Not read again either.

Known and not asked: the writers of the external waits, and those of the builds in composite states (`doc/plans/owed-outside.adoc`). The clients add the words for that unmeasured time.

What the contract should state (the first of several waits, the part of an open hold, the kinds of a subject, a closed decision) is asked in `doc/input_from_clients.adoc` of the documentation, entries T-2 and D-1.
