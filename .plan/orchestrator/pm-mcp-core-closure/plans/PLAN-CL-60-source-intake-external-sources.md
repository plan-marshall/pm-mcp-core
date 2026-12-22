# PLAN-CL-60: Source intake of external sources: rate limits, screening once stored, fail closed, the end of a claimed lesson, instruction files of a pull request

epic: pm-mcp-core-closure
workstream: WS-10-start-sources-units-lessons-grants
lane: runbook
runner: land-spec
package: start-source-intake

> Staged plan spec, one shippable unit of work, ready for the `/land-spec` hand-off. Lives at `plans/PLAN-CL-60-source-intake-external-sources.md` and is queued as one row file, `queue/PLAN-CL-60.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R01, R02, R05, R06, R07, R08, R10, R11, R12, R14, R15, R19, R20, R22. (R10: every claim is proved by a test that fails first; R12: a log record where a deliverable shows a message.)

Plan parameters:

- R06 developer documentation: `pm-workflow/doc/developer/workflow-screening.adoc` (new) and its ADR directory `pm-workflow/doc/adr/workflow-screening/` (new); `pm-core/doc/developer/core-store.adoc` for the lesson-claim ends.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-security`, `javadoc`, `junit-core` and `cui-testing`; say in the first progress note which you read.

## Objective

Build the intake logic of the external sources of a start that this repository owns: the source-level cause `rate_limited`, the screening of a stored source with the verdict in the manifest, the fail-closed wait when the screener cannot run, the end of a claimed lesson by the plan's own end (not its refusal states, which are shipped, and not the retirement of a handed-back plan's lesson, which is `PLAN-CL-12`'s), and the flag of a pull request that changes an instruction file. Nothing but the screener reads an external source before its verdict is clean or the operator accepted it. The units, routes and the supervision loop that drives the screener are owed to plan-marshall-mcp.

## Provenance

- Old `PLAN-V2-133` D1 (rate limits) = deliverable 1; D2 (screened once stored) = deliverable 2; D3 (fail closed) = deliverable 3; D4 (a claimed lesson ends with the landing) = deliverable 4; D5 (a pull request that changes an instruction file) = deliverable 5. The cut of 2026-12-10 had already reduced 133 to these five.
- Owner-register Wa89 (the milestones 10 and 12 deliverables carried by the split plan): closed by this plan and PLAN-CL-61, which together hold every deliverable of 133 and 296 (the register row is recorded in PLAN-CL-01's owed-outside register as done).
- Carried item of 133 "Fail closed maps three closes onto one outcome": folded into deliverable 3 (`role_unqualified`, `role_undefined`, `role_unavailable` close onto `source-<kind>.unscreened`, never `suspicious`).
- Carried item of 133 "which package carries the lesson remedy into the intent": decided in PLAN-CL-59 deliverable 4 (the source carries it); not repeated here.
- Carried PM-WATCH-GEN-64 (lease refresh): not a deliverable of this plan; the screener jobs use the shipped lease refresh of the job runtime (owed to nothing).
- Package `start-source-intake` T5, T8, T9, T10, T11 (T6, T7, T12, T13 are PLAN-CL-61; T1, T2, T3, T14 are shipped, see Claim Labels).
- Old 133 `by_others` carry (documents marked written by others): moved to PLAN-CL-61 deliverable 1; its scan effect on a plan (the plan counts as having read third-party content) is read here only as an input of deliverable 2's lesson rule.

## Deliverables

1. **The cause `rate_limited` of a fetch (package T5).** A fetch of an issue or a pull request that the forge refuses for its rate limit fails the source with the cause `rate_limited` and `resets_at` from the provider's answer, with or without a credential; the source is not retried by itself, and the operator tries again or adds a credential. The fetch stays in the provider modules (`Result.Outcome.RATE_LIMITED` with `resetAt`); this deliverable maps that result, carried to the engine as data, to the source failure and logs it. Done when: a rate-limited issue fetch and a rate-limited pull request fetch each end the source `failed` with `rate_limited` and the reset instant, and no second fetch is issued (fails at `820d9a5c`: no mapping exists); an ordinary failed fetch keeps its own cause (matched control).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java-cui:cui-logging
   - Persona: implementer
2. **Screened once stored (package T8).** The flow over a stored external source: fetched by a bounded job, cleaned by the level-1 validator, stored in the source directory with the verdict `unscreened`, the screener's batch built from the stored files (schema `batch-v1`), the screener's verdicts written into the source manifest (`clean`, `suspicious`, `accepted` with the operator's reason); the verdict cache of the scope takes only verdicts the screener returned; a source flagged `suspicious` (by the screener or by the rule of deliverable 5) writes the operator report `source.flagged` (`model-work/07-untrusted-text-screening.adoc:81`) through `PLAN-CL-20`'s `ReportSink`, called after the transaction that writes the verdict committed and outside it, consumed as a port (EasyMock in the tests, no hard edge; G4; Orchestrator (2026-12-11, grilling pass)); `ReportSink` is declared here only if `PLAN-CL-20` has not landed it, with that plan's name and shape (`core.service.ReportSink`); the cleaning by the level-1 validator is reached through a `core.spi` ingestion-validation port this deliverable declares (EasyMock in the tests), which the assembly fills from `pm-runtime`'s `IngestionValidator`, because `pm-workflow` cannot call a `pm-runtime` class; the operator's own text and the documents on the machine are never screened, and a lesson is screened only when `derived_from_untrusted` (PM-WATCH-STORE-58). Done when: no model but the screener can read a stored external source while its verdict is `unscreened` or `suspicious`, shown by a test that fails the screening and by a flagged source accepted with a reason (fails at `820d9a5c`: no screening class exists); a clean source is readable; a flagged source writes one `source.flagged` report and a clean one none; a trusted description and a trusted lesson are never put in a batch, a lesson `derived_from_untrusted` is (the matched control).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-security, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: security-expert
3. **Fail closed (package T9).** A screener that fails, or a role `screener` with no qualified configuration, leaves the source `unscreened` with the cause, and the source's wait `source-<kind>.unscreened` offers: try again, remove it, or accept it explicitly as untrusted, recorded with its reason like an accepted flagged source and audited `screen_accepted`; the three closes `role_unqualified`, `role_undefined` and `role_unavailable` map to it, never to `suspicious`. Done when: each of the three closes and a failing screener leave the source `unscreened` with that cause (fails at `820d9a5c`), a failure is never recorded `suspicious`, and the three actions each change the manifest and the audit exactly as stated (a retry re-screens only the uncached items).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-security, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: security-expert
4. **A claimed lesson ends with the landing (package T11).** The claim's write in the creation transaction after the plan scope and its recovery are `PLAN-CL-82` deliverable 3's (`CreateScopeSequence`, Orchestrator (2026-12-11, grilling pass)); the refusal states of a claim are shipped in `LessonStore.claim` (`RETIRED`, `CLAIMED`, a resolution that is not `Found`; `LessonStore.java:471-490`), `PLAN-CL-82`'s sequence calls them and `PLAN-CL-59` maps them onto its re-check reasons, so this deliverable builds none of them. It builds only the end of the claim, which ends by what the plan did: retired with the verdict `applied`, `by` the plan, when the plan lands its changes (the merge of `landing.pull-request`, the push of `landing.main`, the write of `landing.files`); released, the lesson staying `active`, on `returned`, `handed_back`, `no_change`, `cancelled`, `abandoned`, `released`, `aborted`. The plan's outcome is taken as the schema string of its end, so nothing of the plan unit is read. The retirement of a handed-back plan's lesson when its pull request is observed merged is `PLAN-CL-12` deliverable 1's, not this deliverable's. The end is one lesson-store transaction after the plan's terminal one, and the recovery of the end closes a claim whose plan is terminal. `LessonClaimEnd` is the only release and retire function of a claimed lesson at a plan's end: `PLAN-CL-16` deliverable 2 calls it for the ends it writes (until this plan lands, `PLAN-CL-16` calls `LessonStore.release` directly), and the call at a plan's landing is owed outside (K-1). Done when: a claimed lesson is retired `applied` on a merge and on a push to the base branch and released on every other end, one case each (fails at `820d9a5c`: nothing calls `endClaimApplied` or `release` outside `LessonStore`); a repeated end changes nothing and reports the state; the lesson another plan claimed since is left as it is.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
5. **A pull request that changes an instruction file (package T10).** A pull request the operator did not author whose changed files include an instruction file of any harness, at any depth (matched ignoring case after NFC normalisation), is flagged `suspicious` at its screening with those files as its reasons, whatever the screener's verdict on its text, so that no worker runs on its head before the operator accepted it with a reason or removed it (PM-WATCH-DISP-75). The instruction files are read from `PLAN-CL-53`'s compiled harness-integration table in `pm-core` (its instruction-file column); this plan compiles no table of its own and pins none (Operator (2026-12-11, grilling pass 2, H19)). The operator-authored exception reads the pull request's `author` member (the forge login), which `PLAN-PV-02` adds to the provider, and the login of the operator's credential, which is shipped (`Identity.login` or, for a GitHub App, `Identity.operatorLogin` of `CiProvider.whoami`), both taken as values through a port; until `PLAN-PV-02` lands, that branch is reported not built and the rule treats no pull request as the operator's. Done when: a pull request of another author that changes `CLAUDE.md`, `AGENTS.md` or another harness's file at any depth is flagged with those files and a pull request that changes none is not (matched control) (fails at `820d9a5c`: no such rule exists); a pull request the operator authored is not flagged, shown with the port values (EasyMock) where `PLAN-PV-02` has landed, else reported not built. Added 2026-12-16 (finding `verification-checks-ingestion-2026-12-15-001`, item 4; `PM-SEC-1`, `PM-WATCH-DISP-89`; `model-work/07-untrusted-text-screening.adoc#pr-protected-paths`): the same rule holds for a pull request the operator did not author whose changed files include a path of the protected families (forge CI, harness project configuration, editor and shell auto-run files, tracked hook definitions; `.marshall/**` stays with the open question `foreign-pr-team-configuration`), matched as the footprint check matches them: the pull request is flagged `suspicious` at its screening with those paths and their diff, whatever the screener's verdict; no worker runs on its head and no `adopt` plan starts before the operator's `accept` with a reason, and an accept covers exactly the shown diff. It reuses the matcher of `ProtectedPaths` (`pm-core/.../core/store/ProtectedPaths.java`, which matches only the hook family today and gains the other families in `PLAN-CL-53`, so this plan builds no list of its own). Done when (protected paths): a pull request of another author that changes a path of each family is flagged with the paths and the diff, one that changes none is not (matched control), an `accept` covers exactly the shown diff and a later changed diff is flagged again, shown by tests that fail at the head of main (no such rule exists; `ProtectedPaths` matches the hook family only).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-security, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: security-expert

Documentation inside the deliverables (R06): `workflow-screening.adoc` (new) with its ADR for the flow of deliverables 2 and 3, the lesson-claim section of `core-store.adoc`, the Traceability rows (PM-WF-10, PM-SEC-1), the watch items PM-WATCH-STORE-58 and PM-WATCH-DISP-75 deleted when their guard is a test, the package file `start-source-intake.adoc` trimmed, the index row.

Build and Sonar: `verify -Ppre-commit` (its rewrites reviewed, a foreign rewrite in its own commit), `verify -Pcoverage` per module, the integration tests of the touched modules. The builds of the gates run as `land-spec` says (Builds, Gates 1), the full `verify` at the head included and with no `--timeout`; targeted `-Dtest` and per-module runs serve the work between the gates and replace none. With the build server down a build runs in-process: one that outlasts the 600 s Bash bound is started in the background and its log read to the end. The Sonar open-finding read at the head is `0` or every remaining key is selected for dismissal by the operator (`unknown` for a failed read, never `0`).

## Standing Constraints

- **Runner (operator, 2026-12-22): the project skill `land-spec`** (`.claude/skills/land-spec/SKILL.md`), started by the operator on Fable; it replaces the runbook lane for this plan. "The lane" in this spec means that run, "the first progress note" its progress file, and "at outline" or "at refine" before the code that builds on the point is written. "One pull request" holds unless the 100-file limit of `land-spec` (Setup 1) forces a split. No deliverable is left out: where a "Done when" cannot be met as written, the run asks the operator before the merge; "reported as not built" applies only after the operator's answer.
- Out of scope: documents, the epic ledger copy, entries, the loopback restriction (PLAN-CL-61); the sources' stores (PLAN-CL-59); the cross-project grants (PLAN-CL-69); the write order of `start.create-scope` with the claim's write and its recovery, and the validator's stages 1, 3, 4 and 5 (PLAN-CL-82).
- Orchestrator (2026-12-11, grilling pass): `PLAN-CL-82` deliverable 3 owns the claim's write and recovery in the create-scope sequence; this plan's deliverable 4 keeps the end of the claim (revised by G-4 below: not the refusal states). This plan writes the report kind `source.flagged`.
- Orchestrator (2026-12-11, grilling pass 3, G-3, ~85 %): deliverable 4 drops the retirement of a handed-back plan's lesson on the observed merge; `PLAN-CL-12` deliverable 1 is its single owner. The `PLAN-PV-02` note and the `PLAN-CL-08` sentence for that item are gone.
- Orchestrator (2026-12-11, grilling pass 3, G-4, ~75 %): the refusal half of a claim is shipped in `LessonStore.claim` (`:471-490`); `PLAN-CL-82` calls it and `PLAN-CL-59` maps its states; deliverable 4 keeps only the end of the claim. `PLAN-CL-40` is no longer an edge: the plan outcomes are schema strings.
- Operator (2026-12-11, grilling pass 3, I4): deliverable 5's operator-authored exception takes the pull request's `author` and the operator's forge login from `PLAN-PV-02` as port values, a non-holding wait; until `PLAN-PV-02` lands that branch is reported not built.
- **Owed outside (plan-marshall-mcp):** the units `source-issue.pmwf`, `source-pr.pmwf`, `source-lesson.pmwf` and their waits `.flagged` and `.unscreened`; the screener role's content; the supervision loop that drives a screener job (owner-register D10, Op44/45); the routes; the call of deliverable 4's `LessonClaimEnd` at a plan's landing (the land step or the assembly's wiring of the plan's end; K-1). **Owed outside (plan-marshall-documentation):** none. **Owed outside (pm-mcp-clients):** none.
- Operator decisions still owed (R07): none. The park of milestones 10 and 12 (decision 2026-11-10) is lifted as of 2026-12-10, by the creation of this epic (Operator decision (2026-12-11, grilling G11)), recorded in `epic.md` § Decisions.
- ADR rule (R11): the next free number of the directory at outline time.
- No dependency or plugin is added; `pm-workflow` relies on `pm-core` alone and never on a provider module.
- The forge fetches are on the closed list of outbound calls; no class of `pm-workflow` opens a connection.
- Operator (2026-12-11, grilling pass 2, H19): deliverable 5 reads the instruction files from `PLAN-CL-53`'s single compiled harness-integration table in `pm-core`; it compiles no table and writes no pin test of the table (`PLAN-CL-53`'s one test pins it against the text of `harness-integration/01-harness-detection.adoc` of `pm-mcp-clients`). `PLAN-CL-53` is a hard dependency.
- The level-1 validator is `pm-runtime`'s `IngestionValidator`; this plan calls it through a port and does not complete its missing stages (stages 1, 3, 4 and 5 are `PLAN-CL-82`'s deliverables 4 and 5).
- Orchestrator (2026-12-11, grilling pass 4, G-13 / D-1, ~85 %): deliverable 2 calls `ReportSink` for `source.flagged` after its transaction committed and outside it; `ReportSink` is declared here only if `PLAN-CL-20` has not landed it, with `PLAN-CL-20`'s name and shape (`core.service.ReportSink`); no edge to `PLAN-CL-20`.
- Orchestrator (2026-12-11, grilling pass 4, G-14, ~70 %): this plan declares the ingestion-validation port in `pm-core` `core.spi` (EasyMock in the tests); the assembly fills it from `pm-runtime`'s `IngestionValidator`; `pm-workflow` never names the `pm-runtime` class.
- Orchestrator (2026-12-11, grilling pass 4, PV-02 note): the login of the operator's credential is shipped (`Identity.login`, `Identity.operatorLogin`, `Identity.java:39`, served by `CiProvider.whoami`); deliverable 5 waits on `PLAN-PV-02` for the pull request's `author` member alone (narrows I4).
- Orchestrator (2026-12-11, grilling pass 5, K-1, ~75 %): deliverable 4's `LessonClaimEnd` is the only release and retire function of a claimed lesson at a plan's end; `PLAN-CL-16` deliverable 2 calls it, or `LessonStore.release` directly until this plan lands; the call at a plan's landing is owed to plan-marshall-mcp.

## Claim Labels

- OBSERVED: the screening has no class: `pm-workflow/src/main/java/de/planmarshall/workflow/screening/` holds `package-info.java` and the resources `batch-v1.schema.json` and `screen-verdict-v1.schema.json`; `pm-core/src/main/resources/de/planmarshall/core/store/screen-verdict.schema.json` exists.
- OBSERVED: `LessonStore.claim` (`:471`), `release` (`:506`), `endClaimApplied` (`:547`) have no caller in the main sources; `Claims` and `claimedBy` serve the recovery; `claim` already refuses a retired lesson (`Refusal.RETIRED`), a claimed one (`Refusal.CLAIMED`, naming the plan) and a resolution that is not `Found` (`:476-487`).
- OBSERVED: `SourceManifest.Verdict` has `unscreened`, `clean`, `suspicious`, `accepted` (`SourceManifest.java:266-274`); `Trust` has no `third_party` yet (PLAN-CL-61).
- OBSERVED: `pm-runtime/.../ingest/IngestionValidator.java` implements stage 2 only; its class comment states the other stages are not part of that slice.
- OBSERVED: `Result.Outcome.RATE_LIMITED` with `resetAt` is the provider carrier (`pm-provider-http` `Result.java:27, 55`).
- OBSERVED: `start-source-intake` T1, T2, T3 and T14 are built: the entry directory, no expiry, the move at creation, `PendingEntrySchemaParityTest` not disabled.
- HYPOTHESIS: the screening classes belong to `pm-workflow/.../screening/` and the fetch result reaches them through a port in `pm-core`. Verify-first: read `core/spi/JobStarter.java` and `CommandSettlement.java` for how a job result crosses to the engine, then the placement of `IngestionValidator` (a `pm-runtime` class that `pm-workflow` cannot call).
- OBSERVED (2026-12-11): the Harness Integration Table is `doc/specification/harness-integration/01-harness-detection.adoc` of `pm-mcp-clients` (the documentation repository holds no such file); `PLAN-CL-53` compiles it into `pm-core`, its instruction files included (H19).
- OBSERVED (re-grounded 2026-12-11): the claim at creation is set by the `start.create-scope` step, whose write sequence and claim write `PLAN-CL-82` deliverable 3 builds (`CreateScopeSequence`) over the shipped refusals of `LessonStore.claim`; this plan builds only the end, not the sequence and not the refusals.
- HYPOTHESIS: `PullRequest` of `pm-provider-ci` carries no `author` member at the head — confirm at `pm-provider-ci/.../PullRequest.java:43` (verify-at-outline); `PLAN-PV-02` adds it.
- OBSERVED: the login of the operator's credential is shipped: `Identity` carries `login` and, for a GitHub App, `operatorLogin` (`pm-providers/pm-provider-ci/src/main/java/de/planmarshall/provider/ci/Identity.java:39`), answered by `CiProvider.whoami` (`CiProvider.java:55`).
- HYPOTHESIS: no ingestion-validation port exists in `pm-core/src/main/java/de/planmarshall/core/spi/` at the head — confirm at outline (G-14). Verify-first: read `PendingEntryCreation`, the specification's Creation paragraph and what `PLAN-CL-82` landed.

## Expected Surface

- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/screening/SourceFetchCause.java` (new) — deliverable 1
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/screening/SourceScreening.java` (new) — deliverables 2, 3
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/screening/ScreenerVerdicts.java` (new) — deliverable 2
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/screening/InstructionFiles.java` (new) — deliverable 5, the flag rule over `PLAN-CL-53`'s table (no table of its own)
- Read only: `pm-core/src/main/java/de/planmarshall/core/store/HarnessIntegrationTable.java` (`PLAN-CL-53`'s compiled table; name and package as that plan lands them)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/store/LessonClaimEnd.java` (new) — deliverable 4
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/spi/` the ingestion-validation port (new; name at outline) — deliverable 2 (G-14)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/service/ReportSink.java` (`PLAN-CL-20`'s port; new only if that plan has not landed it, with its name and shape) — deliverable 2 (D-1)
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/LessonStore.java` — read, called
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/SourceManifest.java` — verdict writes through its builder
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/PendingEntryStore.java` — `replaceSources`
- OBSERVED: `pm-workflow/src/main/resources/de/planmarshall/workflow/screening/batch-v1.schema.json` — read
- OBSERVED: `pm-workflow/src/main/resources/de/planmarshall/workflow/screening/screen-verdict-v1.schema.json` — read
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/screening/SourceScreeningTest.java` (new)
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/screening/InstructionFilesTest.java` (new)
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/store/LessonClaimEndTest.java` (new)
- HYPOTHESIS: `pm-workflow/doc/developer/workflow-screening.adoc` (new)
- OBSERVED: `pm-core/doc/developer/core-store.adoc` — the lesson-claim section
- OBSERVED: `doc/implementation-watch/store-schemas.adoc` — PM-WATCH-STORE-58 deleted when covered
- OBSERVED: `doc/implementation-watch/model-work.adoc` — PM-WATCH-DISP-75 deleted when covered
- OBSERVED: `doc/plans/start-source-intake.adoc` — trimmed
- OBSERVED: `doc/plans/README.adoc` [append]
- OBSERVED: `doc/Traceability.adoc` [append]
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/log/WorkflowLogMessages.java` [append]
- OBSERVED: `doc/log-messages/pm-workflow.adoc` [append]

## Dependencies and Sequencing

- Depends on: PLAN-CL-59, PLAN-CL-82, PLAN-CL-53
- Waits outside this epic: `PLAN-PV-02` (providers epic), non-holding: the `PullRequest` `author` member for deliverable 5's operator-authored exception, taken through a port (the login of the operator's credential is the shipped `Identity`); that branch is reported not built until it lands, and the wait does not hold the emit (H1, I4). The provider `ci.issue-view` and `ci.pr-view` are shipped.
- Sequencing: deliverable 4 takes the plan's outcome as its schema string and reads nothing of `PLAN-CL-40`'s plan unit (G-4); deliverables 1 to 3 need only PLAN-CL-59's stores; deliverable 5 reads `PLAN-CL-53`'s compiled harness-integration table (H19). PLAN-CL-61 shares `doc/plans/start-source-intake.adoc` and `SourceManifest.java`: append-only edits on both sides, a merge conflict is resolved by keeping both hunks. The `source.flagged` report goes through `PLAN-CL-20`'s `ReportSink` as a port (edge policy G4: no hard dependency edge; declared here only if absent, D-1). The ingestion-validation port of deliverable 2 is declared here and filled by the assembly from `pm-runtime` (G-14). The retirement of a handed-back plan's lesson on the observed merge is `PLAN-CL-12` deliverable 1's (G-3). `PLAN-CL-16` deliverable 2 calls deliverable 4's `LessonClaimEnd` for the ends it writes, or `LessonStore.release` directly until this plan lands; no edge (K-1).

## Hand-Off Command

```text
/land-spec .plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-60-source-intake-external-sources.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
