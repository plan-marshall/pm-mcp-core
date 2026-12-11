# PLAN-CL-73: Build egress and the build read set, the worker's egress proxy in production, and the package's statements

epic: pm-mcp-core-closure
workstream: WS-11-worker-and-job-runtime
lane: runbook
package: job-confinement-and-environment

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-CL-73-build-egress-and-read-set.md` and is queued as one row file, `queue/PLAN-CL-73.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R16, R18, R19, R20. (R13 and R16: the job record, the enrolment and the launcher's argument vector are shipped formats; R14: the proxy start and stop are a durable multi-step protocol.)

Plan parameters:

- R06 developer documentation: `pm-runtime/doc/developer/runtime-job.adoc`, `pm-core/doc/developer/core-store.adoc`, `pm-runtime/doc/developer/runtime-enrolment.adoc`; ADR directories `pm-runtime/doc/adr/runtime-job/`, `pm-core/doc/adr/core-store/`, `pm-runtime/doc/adr/runtime-enrolment/`; the next free number per directory at outline time (R11).
- R12 log message holders: `RuntimeLogMessages` and `CoreLogMessages`, only where a deliverable needs a log record.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `java-security`, `cui-logging`, `junit-core`, `cui-testing`; say in the first progress note which you read.

## Objective

The build jobs of a project run code a worker writes, with an open network and a read set that is not listed; a worker's egress proxy exists as a class and is proven in its stage, but the supervisor starts none (`WorkerSupervisor` passes `egressProxy(null)`). This plan builds Build Egress and the Build Read Set of the specification: the enrolment members that name the admitted hosts, the open-network opt-in and the credential files; the build jobs' own proxy with its record mode and the build tool pointed at it; the read set that adds the named credential files for build jobs only; the job record's egress values and admitted hosts. It also gives the worker's proxy its production caller and the egress activity entries their producer, and closes the package's statements and gaps. **The platform enforcement (Landlock and Seatbelt network rules, the namespace, the tunnel) is `pm-exec`'s and stays owed; no record may say `enforced` until the launch report does.**

## Provenance

- Package `job-confinement-and-environment` T10 (Build Egress and Build Read Set): deliverables 1 to 3.
- Regrounding carry Op29 (the job record's egress field and the production caller of `WorkerEgressProxy`, with the producer of the `egress` activity entries): deliverable 4.
- Package T3 gaps (job environment table) and the statements of the PLAN-V2-146 landing (package "Remaining"): deliverable 5.
- Regrounding carry W4 (the operator's acceptance of unenforced egress and the admission gate that refuses a worker or build job until it is accepted): NOT built, blocked outside on `pm-mcp-clients` `exec-hardening` and on the open question "The Act That Accepts Unenforced Egress"; PLAN-CL-01 writes the _Blocked outside_ section, and this plan writes the tail into `doc/plans/owed-outside.adoc` and flips the row to `blocked` (deliverable 5, grilling pass 3, A-5). Until it lands every worker record states `unenforced`.
- Regrounding carry D2b (`JobConfinementComposer.java:476-486` link entry): PLAN-CL-04's.
- Package T1, T2, T4 to T9, T11 to T13: built, not carried; the CLI half of the git identity is owed to the plan that builds the CLI variant of the git contract.

## Deliverables

1. **The enrolment names the hosts, the open network and the credential files (tests first, R10).** (a) Verify first, at the head of `main`: read `ProjectEnrolment`, `EnrolmentCodec`, `CredentialLocations`, `Enrolments` and `EnrolmentPolicy`, and the specification "Enrolment Field Semantics" (`store-schemas/11-enrolment-store.adoc`); say in the progress note whether the enrolment file has a schema that must change with the record. (b) `ProjectEnrolment` and its codec carry `egress_hosts` (a list of `host:port`), `build_network` (`null` or `open`, default `null`) and `build_credential_files` (files of the compiled credential locations); an entry outside the compiled list, and a host that is an IP literal of a loopback, link-local or private range, are refused at enrolment; `build_network: open` is audited (`build_network_opened`, cleared `build_network_closed`). Done when: each member round-trips through the codec, each refusal is shown, and the audit records are written, each by a test that fails at `820d9a5c` (`ProjectEnrolment` carries none of the three members) with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:java-security, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **A build job gets its own egress proxy (tests first, R10).** (a) Verify first: read `WorkerEgressProxy`, `SubprocessJobRunner`, `JobEnvironmentComposer` and the specification "Build Egress & Build Read Set"; say how a build job's argument vector is composed and whether the proxy's forwarding through the machine's outbound proxy (`PM-WATCH-JOB-50`) is built. (b) A `build` and a `project_script` job start a proxy, an instance of the existing `WorkerEgressProxy` (reused, no second connection-opening class; grilling pass 4, A-13), that admits only the project's `egress_hosts` (matching by name, checking the address reached, reading no tunnel content), and in record mode, which only the recording build of an onboarding runs in, admits every reachable destination and records each admitted `host:port`; the build tool is pointed at it in the composed vector (`https.proxyHost`, `https.proxyPort`, `http.proxyHost`, `http.proxyPort` for a JVM build, `--proxy` and `--https-proxy` for npm, `--proxy` for pip, `HTTPS_PROXY` and `HTTP_PROXY` for every tool), stated as provisional until a confined build of each domain is verified; a refused destination is a `security` audit record `egress_refused` of the job and the failure envelope names the refused hosts and the enrolment field that admits them; with `build_network: open` no proxy is started and the build tool is pointed at the machine's outbound proxy where one is set, else at none. Because the proxy now also carries a build job's traffic, the exemption reason of `WorkerEgressProxy` in `OutboundCallsArchTest.EXEMPTIONS` (`:136-139`, "the destination of a model job") and its row in `pm-runtime/doc/developer/runtime-guard.adoc` (`:80-82`) are amended to name the build and `project_script` jobs, in the same pull request. Done when: an admitted and a refused host, record mode, the pointed argument vector and the failure envelope each fail at `820d9a5c` (no proxy is started for a build job) and pass after, with a failing run id; a job of a project with `build_network: open` starts no proxy; no new class opens a connection, and `OutboundCallsArchTest` stays green with the amended reason of `WorkerEgressProxy`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-security, pm-dev-java-cui:cui-logging, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **The build read set and the job record's egress (tests first, R10).** (a) Verify first: read `JobConfinementComposer.forJob` (the `build` and `project_script` branches), `WorkerReadSet`, `JobRecord`, `JobRecordCodec` and `job-record.schema.json:93`. (b) The listed read set of a build job adds, of the compiled credential locations, only the files the enrolment's `build_credential_files` names, to the build jobs of that project and never to a worker; the job record of a `build` or `project_script` job names its admitted hosts and `egress` (`enforced`, `open`, `unenforced`) in `JobRecord`, its codec and its schema together, and the `egress` of every other kind stays `null`; while the launch report cannot state enforcement a build job records `unenforced`, or `open` under the opt-in. Done when: a build job reads a named credential file and a worker of the same project does not; the record carries the three egress values and the hosts and the schema-parity test reads them; each fails at `820d9a5c` with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:java-security, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **The worker's egress proxy in production, and the producer of the `egress` entries (tests first, R10).** (a) Verify first: read `WorkerSupervisor` around the start request (`.egressProxy(null)`), `WorkerStart`, `WorkerEgressProxy.start`, and `ActivityEntry.Egress`. (b) The supervisor starts a proxy for a worker generation from the profile's `headless.endpoints`, passes its loopback URL in `WorkerStart`, and stops it with the generation; a refused destination becomes an `egress` activity entry, bounded and shaped before the entry is built (the proxy passes a request-line token of up to 8 KiB while `ActivityEntry.Egress` accepts 3 to 259 characters and no line break), one entry per distinct destination per generation so a worker that keeps asking for a refused destination cannot grow the journal; the record of a worker states `unenforced` (the proxy is configured, not enforced, without a platform that forces the route). Done when: a generation with endpoints starts and stops a proxy, an over-long and a line-break destination are shaped, and a repeated refused destination writes one entry, each shown by a test that fails at `820d9a5c` with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-security, pm-dev-java-cui:cui-logging, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
5. **The package's statements and gaps, and its row (documentation with its tests).** (a) Verify first, each at the head: the four statements of the PLAN-V2-146 landing listed in the package file (the specification's container-socket sentence does not name `/run/docker/docker.sock` which `CONTAINER_SOCKETS` holds; "A version probe writes nothing else"; an implementation gap stated in a specification where the watch belongs; ADR `runtime-job/021` on the one `--read` path), and the gaps of the job environment table of T3 (a `SSH_AUTH_SOCK` naming a directory lists every socket below it; a unix `DOCKER_HOST` naming the session bus is listed for an opted-in build job). (b) What remains of each is corrected in the specification, the ADR or the code, with a test where the code changes; a point the head has settled is reported as settled by name. (c) The package's tails (the enforcement and the launch report's `egress: enforced` in `pm-exec`, `pm-mcp-clients` / `exec-hardening`; the operator's acceptance of unenforced egress and its admission gate, W4; the CLI half of the git identity) are written by this plan into the register `doc/plans/owed-outside.adoc` (created by PLAN-CL-01), each with its recipient; the package file keeps the section _Blocked outside_ that PLAN-CL-01 wrote, brought to the remainder; the row `job-confinement-and-environment` is flipped to `blocked` in `doc/plans/README.adoc`, naming its recipient (`pm-mcp-clients` / `exec-hardening`) (grilling pass 3, A-5); the developer guides and `doc/Traceability.adoc` say what T10 built. Done when: each remaining statement and gap is corrected, shown by a test that fails at `820d9a5c` where code changed; every tail is a register line with its recipient; the row reads `blocked` with its recipient named.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-documents:ref-asciidoc, pm-documents:ref-documentation
   - Persona: documenter

**Done when (plan level):**
- Re-read first at the head of `main` (the spec was written at `820d9a5c`; drop what a merge since then settled and name the commit).
- **No claim that outruns the evidence:** an enforcement claim is never made; every record states what the launcher applied, and the live runs stay owed.
- Build: `verify -Ppre-commit` (rewrites reviewed and committed), `verify -Pcoverage`, `verify -Pintegration-tests -pl pm-core -am` and `-pl pm-runtime -am` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

- **Out of scope:** the Landlock and Seatbelt network rules, the worker network namespace and the egress tunnel (`pm-exec`), the self-check mode's runtime wiring, the operator's acceptance act and the admission gate (W4), `pm-operator project add --egress-host` and `--build-credential-file`, the recording build's orchestration in the onboarding unit, any `pom.xml` change.
- **Owed outside (recipients):** `pm-mcp-clients` (`pm-exec`: `exec-hardening`, `exec-listed-read-set`, `exec-socket-list`, the launch report's `egress` member, the CLI git variant of the enforcement; the clients' commands for the enrolment members and the acceptance); `plan-marshall-mcp` (the onboarding unit that runs the recording build and proposes the hosts and files, the status line for the egress state); `plan-marshall-documentation` (the concept _Job Confinement_). This plan writes the package's tails among them into `doc/plans/owed-outside.adoc` (deliverable 5).
- Orchestrator (2026-12-11, grilling pass 3, A-5, ~90 %): deliverable 5 flips `job-confinement-and-environment` to `blocked`, naming its recipient, and writes its tails into `doc/plans/owed-outside.adoc`.
- Orchestrator (2026-12-11, grilling pass 3, A-6, ~90 %): PLAN-CL-72 also edits `WorkerSupervisor.java` and `WorkerSupervisorStartTest.java`; this plan never runs concurrently with PLAN-CL-72.
- **Operator decisions still owed (R07):** the act that accepts unenforced egress (open question in the documentation repository), a precondition of the admission gate and not of this plan; whether the enrolment members take a version of the enrolment file is settled at the outline (R13: format versions stay 1).
- **ADR rule (R11):** one ADR per design decision (the proxy lifecycle of a build job; the shaping of the activity entry); the next free number per directory at outline time, never assumed.
- A build job's proxy forwards through the machine's outbound proxy where one is set; it never reads a tunnel's content; the credential rule (`CredentialLocations`) holds for every grant.
- `pm-runtime` opens no connection outside the exemption map: a new listener or connection class follows the guard's rule A/B procedure (`runtime-guard.adoc`) in the same pull request.
- Quality must not fall. No new hand-written double (EasyMock); no dependency or plugin added; shipped `.properties` and `.schema.json` stay byte-stable except `job-record.schema.json` (deliverable 3) and the enrolment members of deliverable 1, each with its parity test.
- Where the project analyses its pull requests with Sonar: an open Sonar issue is fixed in a pushed commit, or dismissed only on the operator's selection, transmitted through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`. A dismissal the run cannot transmit is a blocker.
- Orchestrator (2026-12-11, grilling pass 3, follow-up of A-4/A-5, ~90 %): this plan writes its tails into `doc/plans/owed-outside.adoc`, which `PLAN-CL-01` creates, so `PLAN-CL-01` is a prerequisite, as for `PLAN-CL-70` and `PLAN-CL-71`.
- Orchestrator (2026-12-11, grilling pass 4, A-13, ~75 %): deliverable 2 reuses `WorkerEgressProxy` for the build jobs' proxy (no second connection-opening class) and amends its exemption reason in `OutboundCallsArchTest` and `runtime-guard.adoc` to name the build and `project_script` jobs; both files join the surface.

## Claim Labels

- OBSERVED: `ProjectEnrolment` carries `writePaths`, `buildEnvironment`, `containerEngine` and the others of its record and no `egress_hosts`, `build_network` or `build_credential_files` (`ProjectEnrolment.java:56-70`); those three names occur in no file of `pm-*/src/main` (path query at `820d9a5c`); the specification states them (`store-schemas/11-enrolment-store.adoc:39`).
- OBSERVED: `JobRecord` carries `egress` for a worker only ("a worker carries egress ... every other kind carries neither", `JobRecord.java:46`), with the two values `enforced` and `unenforced` (`:296-317`); `job-record.schema.json:93` says the values of a build and a `project_script` job "join the member with their own implementation".
- OBSERVED: `WorkerSupervisor` builds the start request with `.egressProxy(null)` (`WorkerSupervisor.java:511`); `WorkerEgressProxy.start` exists (`WorkerEgressProxy.java:188`, `:207`) and its only caller in main is the `egress` stage (`EgressStage.java:23`).
- OBSERVED: `ActivityEntry.Egress(String destination)` exists (`ActivityEntry.java:370`) and the package file records that it accepts 3 to 259 characters and refuses a line break.
- OBSERVED: the specification section of the build proxy, its record mode and its read set is `doc/specification/job-runtime/02-confinement-and-environment.adoc:171-189`.
- HYPOTHESIS: the enrolment file has no separate JSON schema in `pm-core/src/main/resources` (a path query for `*enrol*` finds none), so the members change the record and the codec only (verify-first, D1(a)).
- HYPOTHESIS: the four statements and the two gaps of D5 are still present at the head; the specification has been edited since the landing (the line numbers of the package file no longer match) (verify-first, D5(a): each is re-read and reported settled or open).
- Verify-first clause: the outline reads the classes named in each (a) at the head before it scopes; a refutation loops back to re-scope.

## Expected Surface

- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/ProjectEnrolment.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/EnrolmentCodec.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/JobRecord.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/JobRecordCodec.java`
- OBSERVED: `pm-core/src/main/resources/de/planmarshall/core/store/job-record.schema.json`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/queue/ActivityEntry.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/enrolment/EnrolmentPolicy.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/job/WorkerEgressProxy.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/job/SubprocessJobRunner.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/job/JobConfinementComposer.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/job/JobEnvironmentComposer.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/worker/WorkerSupervisor.java`
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/job/BuildEgress.java` (new; the build job's proxy lifecycle over `WorkerEgressProxy` and the tool pointing, opening no connection itself; exact name at the outline)
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/guard/OutboundCallsArchTest.java` (the exemption reason of `WorkerEgressProxy` only)
- OBSERVED: `pm-runtime/doc/developer/runtime-guard.adoc` (the exemption row of `WorkerEgressProxy` only)
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/store/EnrolmentCodecTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/store/JobRecordCodecTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/store/JobRecordSchemaParityTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/job/WorkerEgressProxyTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/job/EgressJobTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/job/JobConfinementComposerTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/worker/WorkerSupervisorStartTest.java`
- OBSERVED: `pm-runtime/doc/developer/runtime-job.adoc`, `pm-runtime/doc/developer/runtime-enrolment.adoc`, `pm-core/doc/developer/core-store.adoc`
- OBSERVED: `doc/specification/job-runtime/02-confinement-and-environment.adoc`, `doc/implementation-watch/job-runtime.adoc`
- OBSERVED: `doc/plans/job-confinement-and-environment.adoc`
- OBSERVED: `doc/Traceability.adoc` [append]
- OBSERVED: `doc/plans/README.adoc` (the row of `job-confinement-and-environment` only)
- HYPOTHESIS: `doc/plans/owed-outside.adoc` [append] (created by PLAN-CL-01)
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/log/RuntimeLogMessages.java` [append]
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/log/CoreLogMessages.java` [append]
- OBSERVED: `doc/LogMessages.adoc` [append]

Not surface (R19): `pm-core/src/main/java/de/planmarshall/core/profile/` (`CredentialLocations` is read), the `pm-exec` launcher, `pom.xml`.

## Dependencies and Sequencing

- Depends on: PLAN-CL-01
- Waits outside this epic: `pm-mcp-clients` `exec-hardening` for any `enforced` claim (not for the code of this plan). PLAN-V2-52 (old epic) has landed (#851) its edits of `core.profile`, read here only; re-read it at the head of `main`.
- Overlaps with: PLAN-CL-04 (the `catch (RuntimeException ...)` sweep and the `JobConfinementComposer:476-486` entry touch `SubprocessJobRunner`, `JobSettlement` and `JobConfinementComposer`: run CL-04 first or merge its base) and PLAN-CL-02 (renames in `runtime.worker`). PLAN-CL-72 also edits `WorkerSupervisor.java` and `WorkerSupervisorStartTest.java` (deliverable 4 here, the resume gate there): never run concurrently with PLAN-CL-72; whichever lands second rebases. Ordered after PLAN-CL-01 (a prerequisite, grilling pass 3), which creates `doc/plans/owed-outside.adoc` and the _Blocked outside_ section of `job-confinement-and-environment.adoc` that deliverable 5 relies on; `doc/plans/README.adoc` and the register are shared with every plan that flips its own row: rebase, never hold.
- Adjacent to: `project-onboarding-unit` (blocked on this plan's T10 and on `pm-mcp-clients`) is not an in-epic plan.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-73-build-egress-and-read-set.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
