# PLAN-CL-28: The runtime updates itself: check, verified fetch, switch, rollback

status: parked — blocked outside: the registry credential question and the form of a release (operator decisions, `doc/discussions/open-questions.adoc#registry-credential` of the documentation repository)

epic: pm-mcp-core-closure
workstream: WS-05-operator-surfaces
lane: runbook
package: runtime-control (tasks 6 and 7)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off once its blocker is lifted. Lives at `plans/PLAN-CL-28-runtime-update.md` and is queued as one row file, `queue/PLAN-CL-28.json`, in the epic ledger (lane `runbook`) only when the orchestrator unparks it. The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R03, R04, R06, R07, R08, R10, R11, R12, R13, R14, R16, R18, R19, R20. (R10: every claim is proved by a test that fails first; R16: `pm-runtime` code; R14: `upgrade.json` is a durable machine record.)

Plan parameters:

- R06 developer documentation: `pm-runtime/doc/developer/runtime-start.adoc` and `pm-runtime/doc/developer/runtime-guard.adoc`; ADR directory `pm-runtime/doc/adr/runtime-start/`; layout: workstream WS-05.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `javadoc`, `junit-core`, `cui-logging`, `cui-http` and `cui-testing` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read.

## Objective

Let the runtime ask for a newer release, fetch it, verify it and switch to it, and undo the switch if its successor does not answer. The runtime asks the organisation's registry under the consent `check_updates` and keeps the version state in `state/upgrade.json`; an upgrade fetches the release and its build attestation, verifies the attestation and the archive's digest against the one the attestation states, unpacks, rewrites the service unit, records `switching`, switches the links, stops and restarts, and the successor settles the result at its start or rolls back. The plan is parked: whether the runtime may hold a credential to fetch from the registry, and what a release is, are operator decisions that the specification does not yet settle.

## Provenance

- PLAN-V2-73 D6 (the update check and the version state; package task 6): deliverable 1.
- PLAN-V2-73 D7 (the upgrade; package task 7): deliverables 2 to 5, split along the specification's own steps (fetch and verify; unpack and switch; successor settlement and rollback; withdrawal and refusals).
- PLAN-V2-73 D1 to D5 and D8: PLAN-CL-27.

## Deliverables

Five deliverables, one commit per concern, in this order. Each re-reads its points at the head of `main` first and says in the progress note what it found. A deliverable not built is said so in the landing message and the pull request.

1. **The update check and the version state (tests first, R10, R14, R16).** `UpdateCheck` asks the registry for the newest release of the machine's platform through the runtime's outbound HTTPS client, under the consent `check_updates` (`ConsentKind.CHECK_UPDATES`, no fetch under _no_), at most once a day (`update-check-interval`) and on the operator's `check`; `UpgradeStore` writes `state/upgrade.json` under `locks/upgrade.lock` (members `format_version`, `newest_known`, `last_check`, `last_upgrade`, `way_back`) after every check and at every step; the status carries the version state: newest known with when checked, a failed check with its reason, whether the installation can be upgraded by the runtime, the release-notes link. Nothing about the machine is sent beyond the request. The new destination class is added to rule B of `OutboundCallsArchTest` and to the specification's closed list in the same pull request. Done when: a check under the consent records `newest_known` and `last_check`; no consent sends nothing; a failed check records its reason; the record validates against `upgrade.schema.json`; the arch test passes with the new class named; each fails at `820d9a5c`, where `upgrade.schema.json` is read by a schema-file test alone and no writer exists.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-http, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **Fetch and verification (tests first, R10, R16).** `ReleaseFetcher` fetches the release and its build attestation; `AttestationVerifier` verifies the signed provenance (signer: the release workflow of `plan-marshall/plan-marshall-mcp`; built from `refs/tags/v<version>`; subject the archive of the machine's platform for that version), then the archive against the digest the attestation states, never a digest the registry states alone. A failure is recorded with exactly one reason of the closed set: `fetch_failed`, `release_unattested`, `digest_mismatch`, `unpack_failed`, `service_unit_failed`, `switch_failed`, `successor_unresponsive`. Done when: a fixture release with a valid attestation verifies; a missing attestation yields `release_unattested`; a changed archive yields `digest_mismatch`; an unreachable registry yields `fetch_failed`; each failure leaves the installation unchanged; each fails at `820d9a5c`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-http, pm-dev-java-cui:cui-http-testing, pm-dev-java-cui:cui-testing
   - Persona: security-expert
3. **Unpack, switch and undo (tests first, R10, R16).** `UpgradeSwitch` unpacks the verified archive beside the installation, rewrites the service unit through `ServiceUnitInstaller`, records the step `switching` in `upgrade.json` before it switches the links, stops and restarts through the drain and restart of PLAN-CL-27, and undoes the link switch when a step after it fails. Done when: each step of a successful switch records its state; a failure after the switch restores the old links and the unit (`unpack_failed`, `service_unit_failed`, `switch_failed`); a kill between `switching` and the end leaves a state the next start settles; each fails at `820d9a5c`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **The successor's settlement and rollback (tests first, R10, R16).** At its start the successor reads `upgrade.json`: a successor that answers records `last_upgrade` and the transition `runtime_upgraded` (`from_version`, `to_version`) and announces `runtime.upgraded`; a successor that cannot answer is rolled back by the starter within the bound and records `runtime_upgrade_failed` with `successor_unresponsive` and announces `runtime.upgrade_failed`. Done when: each outcome writes its record and its event once; a rollback restores the previous version and leaves `way_back` pointing at it; each fails at `820d9a5c`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
5. **Withdrawal, refusals and the audit (tests first, R10, R16).** `POST /operator/runtime/upgrade` with `version` and `when` is the act the logic serves: an upgrade whose drain the operator asked can be withdrawn before the switch; an installation the runtime cannot upgrade (a package-managed one) is refused `upgrade_not_possible`; a step that cannot be withdrawn is refused `not_withdrawable`; each act appends its audit record with the channel (`runtime_upgrade_requested`, `runtime_upgrade_withdrawn`, `runtime_update_checked`). The documentation of the package goes with it: the guide, the guard guide's destination list, the condensed specification section, the Traceability rows and the package file closed. Done when: each refusal is answered with its reason and changes nothing; each act appends one record; each fails at `820d9a5c`. PM-WATCH-RUN-15 is re-read first and guarded by a test.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when (all):**
- Re-read first at the head of `main` (the staging read `820d9a5c` on 2026-12-10; drop what a merge since settled and name the commit). The first read is whether the operator has answered the registry credential question; without the answer the plan does not start and reports `blocked`.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone), `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-runtime -am` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.
- **No claim that outruns the evidence:** a Done-when met by form is reported as met by form; a verification the plan could not run against a real registry is reported as met against a fixture.

## Standing Constraints

- **Out of scope:** the stop, drain, withdrawal and restart acts (PLAN-CL-27); the routes and the `pm-operator runtime upgrade` verb; the publication of a release and its attestation (the release workflow of `plan-marshall/plan-marshall-mcp`).
- **Owed outside:** the routes `POST /api/v1/operator/runtime/upgrade`, `.../upgrade/check`, `GET /api/v1/system/release-notes` and the events' transport (`pm-mcp-server` of `plan-marshall/plan-marshall-mcp`); the verbs and the event types (`pm-mcp-clients`); the release and its attestation (`plan-marshall/plan-marshall-mcp`).
- **Operator decisions still owed (R07):** the registry credential question (`doc/discussions/open-questions.adoc#registry-credential` of the documentation repository, no recommendation recorded yet): whether and how the runtime holds a credential to fetch from the organisation's private registry. And the form of a release the runtime can fetch. The plan starts only after both are answered; the unparking is the orchestrator's.
- **ADR rule (R11):** the next free number in `pm-runtime/doc/adr/runtime-start/` at outline time, renumbered against `origin/main` before finalize and after every rebase.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin is added; `pom.xml` is not edited. The outbound destination is a class of the closed list of the guard, never a new connection elsewhere.
- Where the project analyses its pull requests with Sonar (read it over plain HTTP: `pullRequest=N`, never `branch=<feature>`): an open Sonar issue is fixed in a pushed commit, or dismissed with a stated reason recorded as `{issue-key}: {reason}` and transmitted through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`. A dismissal the run cannot transmit is a blocker.

## Claim Labels

- OBSERVED: `pm-runtime/src/main/resources/de/planmarshall/runtime/start/upgrade.schema.json` requires `format_version`, `newest_known`, `last_check`, `last_upgrade` and `way_back`; only `UnreadRuntimeSchemaFilesTest.java:119` names it, no writer exists.
- OBSERVED: `ConsentKind.CHECK_UPDATES` exists (`ConsentKind.java:59`); `RelayVersionCheck.java` and `ServiceUnitInstaller.java` exist in `runtime/start`.
- OBSERVED: `doc/specification/store-schemas/12-machine-stores.adoc:200` describes `state/upgrade.json` and `:358` the lifecycle records `runtime_upgrade_requested`, `runtime_upgrade_withdrawn`, `runtime_update_checked` and the transitions `runtime_upgraded` and `runtime_upgrade_failed`.
- OBSERVED: the closed failure reasons and the refusals are those of `doc/specification/runtime-lifecycle/01-startup-recovery-drain.adoc` (`#upgrade-failure-reasons`).
- OBSERVED: `check_updates` is on the closed outbound list; a new destination class is added to rule B of `OutboundCallsArchTest` and to the specification's list in one pull request (`pm-runtime/doc/developer/runtime-guard.adoc`).
- HYPOTHESIS: the outbound client for the registry is the `cui-http` client of the existing destination classes — verify-first by reading the closed list; a different client is a decision (R07).
- Verify-first clause: the outline reads the specification, the schema and the guard at the head of `main` before it scopes; a refutation loops back to re-scope.

## Expected Surface

Declared by file. Exact names of new types are settled at the outline.

- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/start/UpdateCheck.java` (new)
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/start/UpgradeStore.java` (new)
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/start/ReleaseFetcher.java` (new)
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/start/AttestationVerifier.java` (new)
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/start/UpgradeSwitch.java` (new)
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/start/UpgradeSettlement.java` (new)
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/start/UpgradeControl.java` (new)
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/start/ServiceUnitInstaller.java`
- HYPOTHESIS: `pm-runtime/src/test/java/de/planmarshall/runtime/start/UpdateCheckTest.java` (new)
- HYPOTHESIS: `pm-runtime/src/test/java/de/planmarshall/runtime/start/UpgradeStoreTest.java` (new)
- HYPOTHESIS: `pm-runtime/src/test/java/de/planmarshall/runtime/start/AttestationVerifierTest.java` (new)
- HYPOTHESIS: `pm-runtime/src/test/java/de/planmarshall/runtime/start/UpgradeSwitchTest.java` (new)
- HYPOTHESIS: `pm-runtime/src/test/java/de/planmarshall/runtime/start/UpgradeSettlementTest.java` (new)
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/guard/OutboundCallsArchTest.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/log/RuntimeLogMessages.java` [append]
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/testing/generators/RuntimeGenerators.java` [append]
- OBSERVED: `pm-runtime/doc/developer/runtime-start.adoc`
- OBSERVED: `pm-runtime/doc/developer/runtime-guard.adoc`
- HYPOTHESIS: `pm-runtime/doc/adr/runtime-start/NNN-an-upgrade-is-verified-against-the-attestation-digest.adoc` (new; NNN the next free number at outline)
- OBSERVED: `doc/specification/runtime-lifecycle/01-startup-recovery-drain.adoc`
- OBSERVED: `doc/implementation-watch/runtime-lifecycle.adoc`
- OBSERVED: `doc/plans/runtime-control.adoc`
- OBSERVED: `doc/plans/README.adoc` [append]
- OBSERVED: `doc/LogMessages.adoc` [append]
- OBSERVED: `doc/Traceability.adoc` [append]

Not surface (R19): `upgrade.schema.json` (read, byte-stable), `RuntimeDrain.java` and the participants (PLAN-CL-27's), `pom.xml`.

## Dependencies and Sequencing

- Depends on: PLAN-CL-27
- Waits outside this epic: the operator's answer to the registry credential question and the form of a release (documentation repository, `doc/discussions/open-questions.adoc#registry-credential`).
- The plan is parked and staged behind PLAN-CL-27, whose lifecycle state, drain ask and restart it extends. The package `runtime-control` closes with this plan, so the index row in `doc/plans/README.adoc` moves from `open` only here.
- Overlaps with PLAN-CL-27 in the `runtime-start` package and its guide; with PLAN-CL-29 and PLAN-CL-31 in the same package and `RuntimeLogMessages.java` (append-shaped).

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-28-runtime-update.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
