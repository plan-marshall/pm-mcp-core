# PLAN-KIT-07: Hardening of the kit's fetchers and credential rule

epic: pm-mcp-core-kit
workstream: WS-05

## First Instruction

Read `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` before the rest of this spec. The kit epic has no rules file of its own; the rule ids this spec cites (R10, R11, R12, R13) and the ids `land-spec` cites are defined there, and those rules bind this plan. The other rules of that file do not. Note its revision and these ids in the progress file and in the landing.

A "failing at `<commit>`" in a _Done when_ is met by a test seen to fail without the change; `main` has moved since that commit.

## Objective

Close the open defects of PLAN-KIT-03 before the intake driver calls the fetchers: a credential origin with a password in an exception message, a failing secret store read as "no entry", the unbound operator proxy, the unchecked digest and duration, the overwritable archive name, a quadratic scan and two tests that cannot fail.

## Deliverables

1. Credential rule (security). `SourceCredential.Entry` never puts userinfo into an exception message (message names scheme and host only), and a failing secret store is a distinct typed outcome (and a `LogRecord`), not "no entry".
   - Done when: failing at `2e4b02acc`: an origin `https://user:secret@host` is refused with a message that contains neither `user` nor `secret`; a throwing store yields the distinct outcome; the matched control for an absent entry still yields none.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-security, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java-cui:cui-logging
   - Persona: security-expert
2. `ArchiveFetcher`: a digest is checked as 64 lowercase hexadecimal digits (not only non-blank), a huge `Duration` is refused with a typed refusal instead of `ArithmeticException`, the archive's stored name is not the final redirect's last segment and an existing file is never replaced (`REPLACE_EXISTING` removed), and the operator's proxy setting (`machine-config.json` `proxy`) is bound.
   - Done when: failing at `2e4b02acc`: each case has a test; a fetch through a recording proxy fixture reaches only the proxy; the `KitFetchIT` matched control still sees no request without a kit act.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-security, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java-cui:cui-logging
   - Persona: implementer
3. `AbsoluteAddressScan`: the scheme-run pattern is linear on a long scheme-character run, and the unit of span offsets is decided and documented (UTF-16 code units versus the bytes or characters the operator sees) with a supplementary-plane test.
   - Done when: failing at `2e4b02acc`: a 200000-character scheme-run input completes within a bounded time in a test; offsets of a file with a supplementary character match the documented unit.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-security, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java-cui:cui-logging
   - Persona: implementer
4. Two tests that cannot fail are made to fail: the exemption-map test checks the map of `OutboundCallsArchTest`, not its own constant, and `noKitActMakesNoRequest` asserts counts that a matched control (one kit act) makes non-zero.
   - Done when: each test fails when the map grows by one class / when the control act runs without the assertion's guard.
   - Skills: pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: module-tester

## Standing Constraints

- Workflow rules: tests first; R10; R13; R11 (update `pm-runtime/doc/developer/runtime-kit.adoc`, remove the documented proxy gap, one ADR per decision; next free ADR number on `origin/main`); R12 (new records in `RuntimeLogMessages` with `doc/LogMessages.adoc`); no dependency or POM change without asking; assertion messages 20-60 characters; generator test data; no new hand-written test double.
- Build: `land-spec`, _Gates_ 1: `verify -Ppre-commit` (rewrites reviewed and committed), then `verify`, then `verify -Pcoverage`, and `verify -Pintegration-tests` for `pm-core` and `pm-runtime` where the change touches the module. Sonar: `land-spec`, _Gates_ 5: 0 open findings and a green quality gate at the final head; a dismissal or a merge on a red gate is the operator's word.
- No widening of the outbound-call guard; the two fetchers stay destination classes by name.
- Owed outside: `ReleaseLookup` comparison and `releaseUrl` belong to PLAN-KIT-11.

## Claim Labels

- OBSERVED: the userinfo-bearing origin is refused with a message that includes the origin — `pm-runtime/src/main/java/de/planmarshall/runtime/kit/SourceCredential.java:57-61`.
- OBSERVED: a failing store reads as empty — `SourceCredential.java:99-109` (catch of `SecretStoreException`).
- HYPOTHESIS: the digest is checked only for blank, a huge `Duration` throws `ArithmeticException`, the archive name is the redirect's last segment with `REPLACE_EXISTING`, neither fetcher binds the proxy — carried from the landing analysis; confirm in `pm-runtime/src/main/java/de/planmarshall/runtime/kit/ArchiveFetcher.java` (verify before you build on it).
- HYPOTHESIS: the scan regex is worst-case quadratic — `pm-runtime/src/main/java/de/planmarshall/runtime/kit/AbsoluteAddressScan.java` (verify before you build on it).
- HYPOTHESIS: the two tests are as described in `ArchiveFetcherTest`/`KitFetchIT`/`OutboundCallsArchTest` (verify before you build on it).
- Verify-first clause: confirm each HYPOTHESIS by a failing test before changing code; a refuted one is dropped and recorded.

## Expected Surface

- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/kit/SourceCredential.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/kit/ArchiveFetcher.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/kit/AbsoluteAddressScan.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/kit/`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/log/RuntimeLogMessages.java`, `doc/LogMessages.adoc`
- OBSERVED: `pm-runtime/doc/developer/runtime-kit.adoc`
- OBSERVED: `doc/Traceability.adoc`, `doc/implementation-watch/kits.adoc`, `doc/plans/owed-outside.adoc` [append]

## Dependencies and Sequencing

- Depends on: none
- Overlaps with: PLAN-KIT-09 and PLAN-KIT-11 (same package, other files)
- Adjacent to: `pm-runtime/src/test/java/de/planmarshall/runtime/guard/OutboundCallsArchTest.java` is read; edit only to fix deliverable 4.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/pm-mcp-core-kit/plans/PLAN-KIT-07-kit-fetch-hardening.md effort=high
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under `.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message, and reports its outcome through its PR and its inbox message.