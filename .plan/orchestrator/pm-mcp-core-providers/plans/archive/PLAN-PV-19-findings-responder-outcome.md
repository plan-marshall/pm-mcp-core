# PLAN-PV-19: The finding responder answers its transmission outcome: `FindingResponder.respond` returns what was sent, and the provider-local `Dismissal` goes

epic: pm-mcp-core-providers
workstream: WS-02-ci-contract-and-providers
lane: runbook
package: none (the fix plan of the design question L1-1 / L3-2 of the layer analysis of PLAN-PV-06, `landings/PLAN-PV-06.md`; operator decision of 2026-12-18, `handle-open` item 2: "2 is to be preferred" — an outcome-bearing contract in `pm-core`, not the assembly's call of a provider method; "check the other epics for possible duplicates and prepare a fix plan to fix it properly")

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-PV-19-findings-responder-outcome.md` and is queued as one row file, `queue/PLAN-PV-19.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief. It holds two deliverables.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-providers/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states (s5 at the staging of this plan), and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R03, R04, R05, R06, R07, R08, R10, R11, R12, R18, R19, R20, R22, R24. (R10: every correction is proved by a test that fails first at the head of `main`, and a test added for behaviour that is already right is proved by a named mutation that turns it red, with the mutation log written AFTER the last code change; R11: ADR numbers are placeholders `NNN` renumbered against `origin/main`; R12: a log record only where a deliverable logs, then asserted by its constant.)

**This plan edits `pm-core` production code by the operator's word of 2026-12-18** (the contract of the findings package). It is the only plan of this epic that does; every other rule that forbids a `pm-core` edit names its own plan and does not bind this one.

Plan parameters:

- R06 developer documentation: `pm-core/doc/developer/core-findings.adoc` and `pm-providers/pm-provider-github/doc/developer/provider-github.adoc`; the ADR directories `pm-core/doc/adr/core-findings/` (`005` is the highest at `bde9e5ff9`; a new ADR takes the next free number at the outline, R11) and `pm-providers/pm-provider-github/doc/adr/provider-github/` (`007` is amended in place; PLAN-PV-18 stages ADRs there too, so no number is assumed); layout: workstream WS-02.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `javadoc`, `java-lombok`, `junit-core`, `cui-testing` and `cui-logging` of the skills the project configures for the files below; say in the first progress note which you read.

## Objective

The contract that answers a finding on its provider, `FindingResponder.respond`, returns nothing. A refused dismissal of a GitHub code scanning alert (an alert whose first instance is on another pull request, an incomplete read, a rejected write) is therefore a silent success for every caller that holds the responder through the `FindingRegistry`, and a dismissal closes the alert for the whole repository, a write that cannot be undone. The adapter already computes the outcome, in a provider-local record `Dismissal(TransmitOutcome, TransmitReason)` that its public `transmit` returns, and ADR `provider-github/007` makes the assembly keep the concrete class and call `transmit` instead. This plan moves the outcome into the contract: `respond` returns a closed, provider-neutral transmission record built from the outcome types `pm-core` already owns, the adapter answers it from `respond`, and the provider-local record and the public `transmit` go. It adds no operation and changes no disposition rule.

## Provenance

- The design question L1-1 / L3-2 of `landings/PLAN-PV-06.md` (the spec said a refused dismissal "is its transmit outcome"; the contract is `void`), asked in the `handle-open` run of 2026-12-18 (item 2). The operator decided for the outcome-bearing contract in `pm-core` (option 2 of the item, over "the assembly calls `transmit()`") on architectural grounds: a contract that can hide the refusal of an irreversible write fails open, and the registry stops being the abstraction when the assembly must hold the concrete class. The repository is pre-1.0 and `GitHubCodeScanningProvider` is the only responder, so the change is cheapest now.
- **Duplicate check across the epics of 2026-12-18 (the operator's instruction):** no staged spec of `pm-mcp-core-closure`, `pm-mcp-core-architecture`, `pm-mcp-core-kit` or `question-loop-corrections` names `FindingResponder` or `respond`; `PLAN-CL-51` (shipped, archived) lists "every provider's `FindingResponder`" as out of scope, and `PLAN-CL-55` reads `TransmitOutcome` for the gate entry's re-attempt without changing it. The archived `pm-mcp-core-m2-m4` `PLAN-36` is the origin of the contract and is history. Nothing duplicates this plan.
- Owed outside: see Standing Constraints.

## Deliverables

Two deliverables, one commit per concern, built in the order 1 to 2. Each one first re-reads its points at the head of `main` and says in the progress note what it found. A deliverable that is not built is reported as not built in the landing message and the pull request.

1. **The contract answers a transmission.** (a) Verify first. Read `FindingResponder` (`respond` is `void` at `:31`), `FindingRegistry` (`:29-55`: the responders by key; `responder(key)` returns the interface), `TransmitOutcome` and `TransmitReason` (the closed values already in `core.findings`: `SENT`, `NOT_SENT` and the rest; reasons such as `BELONGS_TO_OTHER_PR`, `PROVIDER_UNREACHABLE`, `PROVIDER_REJECTED`), `Finding` (`transmitOutcome` and `transmitReason` members and their invariant at `:194`: a reason accompanies every outcome but `SENT` and `PENDING`, to be re-read exactly), `package-info.java`, `FindingsContractTest`, `FindingRegistryTest` (its `FixtureResponder`) and ADR `core-findings/001`, `002` (the provider-neutrality guard) and `004`, and the developer documentation `core-findings.adoc`. Say in the note whether any caller of `respond` or implementer of `FindingResponder` exists beyond `GitHubCodeScanningProvider` by now, and whether the assembly has wired the registry. (b) Add one provider-neutral record `Transmission(TransmitOutcome outcome, @Nullable TransmitReason reason)` to `de.planmarshall.core.findings`, whose compact constructor enforces the same invariant `Finding` enforces for its two members (one rule in one place: the finding's check and the record's check do not disagree), and change `respond` to return it. The new type is documented, in the package that carries `@NullMarked`, and a record of two components keeps its canonical constructor. (c) Tests: the invariant (a `SENT` with a reason, a refusal without a reason and a `null` outcome are refused; every outcome with a legal reason is accepted, parameterised), a registry round trip that returns the responder's `Transmission` unchanged, and the neutrality guard still green. (d) A new ADR of `core-findings` records the decision with its two rejected alternatives (the assembly calls the provider's `transmit`; an exception for a refusal) and amends `core-findings.adoc`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
2. **The GitHub adapter answers the transmission from `respond`, and the provider-local record is gone.** (a) Verify first. Read `GitHubCodeScanningProvider` (`respond` at `:444` delegates to `transmit` and drops the answer; `transmit` at `:462` is public and returns `Dismissal`; the record `Dismissal` at `:99`; the refusals `:467-507`, each a `Dismissal(NOT_SENT, reason)`), `GitHubCodeScanningProviderTest` (the nested `Dismissals` at `:940`, the call of `respond` at `:1313`), ADR `provider-github/007` (its sentences that the assembly must keep the concrete class and call `transmit`) and `provider-github.adoc`. PLAN-PV-18 deliverable 1 rewrote the same class and test (merged in #1075, `c970a2b81`); the line numbers here are those of `120c9cd98`, re-read at the emit of 2026-12-18. (b) `respond` returns the `Transmission`; the public `transmit` becomes private or is folded into `respond`; the record `Dismissal` is deleted and every use takes `Transmission`; no refusal, reason or request changes. (c) Tests: every existing dismissal test asserts the returned `Transmission` through `respond` (the outcome and the reason per case: sent, belongs to another pull request, incomplete read, unreachable, rejected, nothing to transmit, a disposition that transmits nothing), and one test proves that the registry path (`FindingRegistry.responder(key)` then `respond`) returns the refusal and not a silent success; the `PATCH` is asserted to be absent for each refusal as before. (d) Amend ADR `provider-github/007` in place (the contract path now carries the outcome; the sentences about the concrete class go) and the guide.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-http, pm-dev-java-cui:cui-http-testing, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

Done when: (1) at `bde9e5ff9` a refused dismissal called through `FindingRegistry.responder(key).respond(...)` returns nothing and a test shows it cannot be observed; after this plan it returns a `Transmission` whose outcome is `NOT_SENT` and whose reason names the refusal, a test shows it on the registry path for each refusal and the `PATCH` is absent; (2) `Transmission` refuses a `SENT` with a reason, a refusal without one and a `null` outcome, parameterised over the outcomes; (3) no `Dismissal` record and no public `transmit` remain (a search of the module shows neither), ADR `provider-github/007` states the contract path, and a new `core-findings` ADR records the decision; every new test is green and `verify -Pcoverage` holds the 80% per module.

## Standing Constraints

Out of scope:

- A new disposition rule, a new `TransmitOutcome` or `TransmitReason` member, a change to `Finding` or its codec, the first-instance rule and every other finding of the code scanning provider (PLAN-PV-18), and the assembly's wiring of the registry and of the transmission into the finding's `transmitOutcome` members.
- A second responder (none exists; Sonar's adapter is a source, not a responder).

Owed outside (R24):

- `plan-marshall/plan-marshall-mcp` (the assembly): the registration of `github-code-scanning` as a source and a responder, and writing the returned `Transmission` into the finding's `transmitOutcome` and `transmitReason` members; the earlier row "keep the concrete class and call `transmit()`" no longer exists after this plan, and the assembly's wiring row reads "write the transmission `respond` returns".

Operator decisions owed (R07): none. Settled and not open at the outline: the outcome-bearing contract in `pm-core` (operator, 2026-12-18), the return type's name `Transmission` is the outline's own decision and is said in the note.

- **A refusal is a value of the contract, never silence and never an exception.** The caller reads a closed outcome; the adapter does not throw for a refused dismissal.
- **A new type is closed and provider-neutral:** it names no GitHub or Sonar concept (the guard of ADR `core-findings/002` stays green).
- **No new dependency or plugin;** no `pom.xml` is edited. Doubles are EasyMock, provider tests use `@EnableMockWebServer`; no new hand-written double (the existing `FixtureResponder` of `FindingRegistryTest` is adapted, not extended). Test data from `cui-test-generator`, a literal only where it is the contract (a wire name, a reason code) and the test says so.
- **Shipped `.properties` and `.schema.json` files stay byte-stable.**
- **The ADR rule (R11):** each new ADR takes the next free number of its module's directory at the outline, renumbered against `origin/main` before finalize and after every rebase. An amended ADR keeps its number. Never assume a number.
- **Native-image metadata:** a new record in `pm-core` is checked against the module's `META-INF/native-image/de.planmarshall/` metadata; a change is verified by the native build in the assembly (owed outside).
- **Condense and point (R05):** a document this plan corrects is reduced to what the code does not state.
- **The pre-commit gate's canonical output is not undone.**
- Where the project analyses its pull requests with Sonar, read the analysis over plain HTTP (`pullRequest=N`, never `branch=<feature>`). An open Sonar issue is fixed in a pushed commit, or dismissed with a stated reason recorded as `{issue-key}: {reason}` and transmitted through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`. A dismissal the run cannot transmit is a blocker. Do not suppress a finding inline in place of this route unless the operator has confirmed it.

## Claim Labels

- OBSERVED: `FindingResponder.respond(Finding, Disposition, String)` is `void` — read at `FindingResponder.java` (`:31`) at `origin/main` `bde9e5ff9`
  - verdict: corroborated | checked_at: 120c9cd98 | by: pm-mcp-core-providers/next | rescoped: n/a | evidence: re-read at 120c9cd98: FindingResponder.java:31 is void respond(Finding, Disposition, String)
- OBSERVED: `GitHubCodeScanningProvider` is the only implementer of `FindingResponder` and no production code calls `respond` — read by `git grep` over `*.java` at `bde9e5ff9` (the test at `GitHubCodeScanningProviderTest:1085` is the only caller)
  - verdict: corroborated | checked_at: 120c9cd98 | by: pm-mcp-core-providers/next | rescoped: n/a | evidence: re-read at 120c9cd98 by git grep: GitHubCodeScanningProvider (:75) is the only implementer of FindingResponder; the only caller of respond is GitHubCodeScanningProviderTest:1313
- OBSERVED: the adapter's `respond` delegates to the public `transmit`, which returns the provider-local record `Dismissal(TransmitOutcome, @Nullable TransmitReason)` — read at `GitHubCodeScanningProvider.java` (`:99`, `:444`, `:462`) at `bde9e5ff9`
  - verdict: corroborated | checked_at: 120c9cd98 | by: pm-mcp-core-providers/next | rescoped: n/a | evidence: re-read at 120c9cd98 (lines moved by PLAN-PV-18, #1075): respond :444 delegates to the public transmit :462, which returns the provider-local record Dismissal (:99); the refusals are :467-507
- OBSERVED: `TransmitOutcome` and `TransmitReason` are already in `de.planmarshall.core.findings` and `Finding` carries both as members — read at `TransmitOutcome.java`, `TransmitReason.java` and `Finding.java` (`:127-128`, `:194`) at `bde9e5ff9`
  - verdict: corroborated | checked_at: 120c9cd98 | by: pm-mcp-core-providers/next | rescoped: n/a | evidence: re-read at 120c9cd98: Finding carries transmitOutcome (:127) and transmitReason (:78-79 doc) in de.planmarshall.core.findings
- OBSERVED: ADR `provider-github/007` makes the assembly keep the concrete class and call `transmit` — read at `007-the-dismissal-is-refused-unless-the-first-instance-is-on-the-pull-request.adoc` at `bde9e5ff9`
  - verdict: corroborated | checked_at: 120c9cd98 | by: pm-mcp-core-providers/next | rescoped: n/a | evidence: re-read at 120c9cd98: ADR provider-github/007 :28 says the assembly calls transmit, which returns the Dismissal record
- OBSERVED: no staged spec of the closure, architecture and kit epics and of `question-loop-corrections` names `FindingResponder`, `respond` or `Dismissal` — read by `grep` over `.plan/orchestrator/*/plans` on 2026-12-18
  - verdict: corroborated | checked_at: 120c9cd98 | by: pm-mcp-core-providers/next | rescoped: n/a | evidence: re-read at 120c9cd98 by grep over the plans of every epic: only PLAN-PV-19 names FindingResponder or respond; no staged spec of the closure, architecture or kit epics or question-loop-corrections does
- HYPOTHESIS: the exact invariant of `Finding` for the pair (`transmitOutcome`, `transmitReason`) is the one `Transmission` can state unchanged — confirm/refute at `Finding.java` (`:194`) (verify-at-outline)
  - verdict: unverifiable | checked_at: 120c9cd98 | by: pm-mcp-core-providers/next | rescoped: n/a | evidence: the exact Finding invariant for (transmitOutcome, transmitReason); verify-at-outline at Finding.java
- Verify-first clause: before scoping, re-read every point above at the head of `main` and say in the progress note which line numbers moved and whether PLAN-PV-18 has merged; a refutation loops back to re-scope.

## Expected Surface

- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/findings/FindingResponder.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/findings/Transmission.java` (new)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/findings/FindingRegistry.java` and `pm-core/src/main/java/de/planmarshall/core/findings/package-info.java` (Javadoc only where they name the responder's answer; verify-at-outline)
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/findings/FindingRegistryTest.java` and `pm-core/src/test/java/de/planmarshall/core/findings/FindingsContractTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/findings/TransmissionTest.java` (new)
- OBSERVED: `pm-core/doc/developer/core-findings.adoc`
- OBSERVED: `pm-core/doc/adr/core-findings/NNN-the-finding-responder-answers-its-transmission.adoc` (new; the number is the next free one at the outline, R11)
- OBSERVED: `pm-providers/pm-provider-github/src/main/java/de/planmarshall/provider/github/GitHubCodeScanningProvider.java` and `pm-providers/pm-provider-github/src/test/java/de/planmarshall/provider/github/GitHubCodeScanningProviderTest.java`
- OBSERVED: `pm-providers/pm-provider-github/doc/developer/provider-github.adoc` and `pm-providers/pm-provider-github/doc/adr/provider-github/007-the-dismissal-is-refused-unless-the-first-instance-is-on-the-pull-request.adoc`
- OBSERVED: `doc/Traceability.adoc` [append]

## Dependencies and Sequencing

- Depends on: PLAN-PV-18
- Edge note: PLAN-PV-18 deliverable 1 rewrites `GitHubCodeScanningProvider.java` and `GitHubCodeScanningProviderTest.java` and amends ADR `provider-github/005`, so this plan starts from its merge and re-grounds against it at the emit; they never run together.
- Overlaps with: PLAN-PV-18 (`GitHubCodeScanningProvider.java`, `GitHubCodeScanningProviderTest.java`, `provider-github.adoc`, and an append to `doc/Traceability.adoc`); PLAN-PV-17 shares only the append to `doc/Traceability.adoc`. The orchestrator pairs this plan with PLAN-PV-17 only by the disjointness gate (`corpus cross-check`) at the emit.
- Adjacent to: `pm-core` `Finding.java` and `FindingCodec.java` (untouched), the closure epic's findings family (`PLAN-CL-51` shipped; no staged plan of it names the responder), `PLAN-CL-55` (reads `TransmitOutcome`, unchanged).
- Waits outside this epic: none.
- It unblocks the assembly's wiring row of the code scanning responder.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-providers/plans/PLAN-PV-19-findings-responder-outcome.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
