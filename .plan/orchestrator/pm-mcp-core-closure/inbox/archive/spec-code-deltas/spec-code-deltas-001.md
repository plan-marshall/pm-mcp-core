envelope_version=1
sender_type=orchestrator
sender_id=spec-code-deltas
epic=pm-mcp-core-closure
kind=finding
created=2026-12-25T15:23:40Z

# Handle-open of the contradictions between specification and code (pm-mcp-core #1246)

Subject: the seven contradictions listed in the body of #1246 and the smaller ones its reviewers reported. Threshold 70 (knob). Each point was re-read at the line on 2026-12-25 at `402609c59`. Ten are decided by the orchestrator of this run, one by the operator. Nothing is staged, no spec is changed. This run wrote nothing else to the ledger, because another session was in its own handle-open of this epic.

Asked of this epic: write the `## Decisions` entry, and put the follow-ups to the operator for staging. PLAN-CL-108 is full, so they need a new shared leftover plan.

## Decided by the operator

1. **`unclaimed` items of the self-review** (question 1 of 1, option 1 of 4, recommended at 68 %): split by effect. Each item names the kind of its effect in a closed field. The three kinds the specification names (deletes or rewrites existing data, changes a default, changes what existing callers observe) are filed as findings at their severity. Every other item does not block and is listed in the pull-request body, so nothing disappears.
   - Today: Phase Workflows 05 § Self-Review Submission files only the three kinds and says nothing of the rest; `SelfReviewSubmission.hasFinding` and ADR `core-spi/022` make every item a finding.
   - Follow-up: the field and the round outcome in `SelfReviewSubmission`, the specification with its section `pr-body-sections`, ADR `core-spi/022`, `PM-WATCH-PHASE-112`. Open for the plan: the names of the kinds, the round outcome of a round with only non-blocking items, and the section that lists them.

## Decided by the orchestrator, code follows the specification

2. **`lost` envelope** (82 %): always the exit `hand_back`, also while a plan task could run. Phase Workflows 03 § Task Envelope Execution item 1 and State Catalogue 03 say so without a condition. `EnvelopeReturn` sets `handBack` only when no task is runnable or in progress; no production code of the engine reads `handBack()`. Follow-up: `EnvelopeReturn`, its test `lostWithoutHandBack`, ADR `workflow-envelope/006`. PLAN-CL-106 is running and changes the same class, so this follows it.
3. **A criterion with two readings** (80 %): a `met` or `unmet` item whose reason is `two_readings` is refused with `invalid_link_args`. A review that hides the second reading cannot be detected by the server; that part stays an instruction to the role. Follow-up: `SelfReviewSubmission.criterionResultRefusal`.
4. **Unknown member of `machine-config.json`** (90 %): refused, naming the member, as `PM-WATCH-STORE-68` and the closed schema say; the nested readers already do it. A member the schema names and the codec does not read is still copied through. Follow-up: `MachineConfigurationCodec`, the deviation test in `MachineConfigurationSchemaParityTest`. PLAN-KIT-10 D3 and D4 touch the same codec and the parity tests.
5. **Rate limit without a reset instant** (90 %): `resets_at` stays absent and the wait keeps its re-poll cadence (Timeouts 03, `provider-rate-limit-reset`). Follow-up: `HttpClient.DEFAULT_RATE_LIMIT_WAIT` goes, with its case in `HttpClientTest`.
6. **`INV-FIN-5`** (88 %): the check covers `pr_merged` beside `merged`, as `PM-WATCH-DSL-50` asks; the observation of the gate itself stays exempt. Follow-up: `FinalizeInvariants.preMergeBarrier` and its class comment.
7. **Empty populations of the cleanup** (85 %): `FilesystemResidueSweep.report` answers with the four values of Store Schemas 13 (`root_absent`, `root_unreadable`, `nothing_listed`, `all_kept`) instead of `none` and `all kept`.
8. **`held` and `paused` in `work.scopes`** (85 %): `MetricsRecorder.recordScopes` accepts both: Runtime Lifecycle 03 gives `state` as an activity (`paused` is one), waiting for the operator, or held; the refusal names PLAN-CL-17 and PLAN-CL-14, which are both archived. Follow-up: the refusal and its two test cases in `MetricsRecorderTest`.

## Decided by the orchestrator, the documents follow the code

9. **`commit_failed` of a short landing** (76 %): a refusal and no hold, as the text of State Catalogue 18 and `ShortLandingWait.holdOf` say. Follow-up: the table row `git-land-<kind>.commit`, whose `stepped_out` leads to the hold for every cause, tells the refused push from the failed commit.
10. **`https://` proxy** (95 %): ADR `runtime-kit/009` already rejects it. Follow-up: the pattern of `proxy.https_proxy` in `machine-config.schema.json` admits `http://` only, with the schema's pin.
11. **Wording** (85 %): `observation_failed` and `cancel_failed` of `OverdueActs` get their place in the specification of the acts; Model Work 08 names `act_not_available`; Hypermedia Format 02 says, as Workflow DSL 01 does, that the verifier refuses a `secret` on a link of a worker unit.

## Left to this epic's own handle-open

The scope rule of `title` (decided there, PLAN-CL-108 D6) and the decoy instruction file of `PM-WATCH-CLIENT-16` against ADR `runtime-worker/034` (its question 5 is about the decoys).
