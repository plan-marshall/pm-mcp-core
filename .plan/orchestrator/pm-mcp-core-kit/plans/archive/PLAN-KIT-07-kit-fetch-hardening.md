# PLAN-KIT-07: Hardening of the kit's fetchers and credential rule

epic: pm-mcp-core-kit
workstream: WS-05

## First Instruction

Read `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` before the rest of this spec. The kit epic has no rules file of its own; the rule ids this spec cites (R10, R11, R12, R13) and the ids `land-spec` cites are defined there, and those rules bind this plan. The other rules of that file do not. Note its revision and these ids in the progress file and in the landing.

A "failing at `<commit>`" in a _Done when_ is met by a test seen to fail without the change; `main` has moved since that commit.

## Objective

Close the open defects of PLAN-KIT-03 before the intake driver calls the fetchers: a credential origin with a password in an exception message, a failing secret store read as "no entry", the unbound operator proxy, the unchecked digest and duration, the overwritable archive name, a quadratic scan and a test that cannot fail.

## Deliverables

1. Credential rule (security). `SourceCredential.Entry` never puts userinfo into an exception message (message names scheme and host only), and a failing secret store is a distinct typed outcome (and a `LogRecord`), not "no entry".
   - Done when: failing at `2e4b02acc`: an origin `https://user:secret@host` is refused with a message that contains neither `user` nor `secret`; a throwing store yields the distinct outcome; the matched control for an absent entry still yields none.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-security, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java-cui:cui-logging
   - Persona: security-expert
2. `ArchiveFetcher`: a digest is checked as 64 lowercase hexadecimal digits (not only non-blank), a huge `Duration` is refused with a typed refusal instead of `ArithmeticException`, the archive's stored name is not the final redirect's last segment and an existing file is never replaced (`REPLACE_EXISTING` removed), and the operator's proxy setting (`machine-config.json` `proxy`: `https_proxy`, `no_proxy`) is bound. `cui-http` 3.2 has no proxy option, so the route is a `ProxySelector` made from the setting that the composition installs as the JVM's default; the class and its test are here, the installation at the daemon's start is owed to `plan-marshall-mcp` (row in `owed-outside.adoc`). If the verify-first check refutes this route, the proxy part is dropped, stays documented as a gap of every destination class and is named in the landing; no `HttpClient` beside `cui-http`, no dependency change.
   - Done when: failing at `2e4b02acc`: each case has a test; a fetch through a recording proxy fixture reaches only the proxy; the `KitFetchIT` matched control still sees no request without a kit act.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-security, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java-cui:cui-logging
   - Persona: implementer
3. `AbsoluteAddressScan`: the scheme-run pattern is linear on a long scheme-character run, the trimming of unbalanced closers is linear on a long run of `)` or `]` (it counts the whole match again per closer today), and the unit of span offsets is decided and documented (UTF-16 code units versus the bytes or characters the operator sees) with a supplementary-plane test.
   - Done when: failing at `2e4b02acc`: a 200000-character scheme-run input, and an address followed by 200000 closers, each complete within a bounded time in a test; offsets of a file with a supplementary character match the documented unit.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-security, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java-cui:cui-logging
   - Persona: implementer
4. A test that cannot fail is made to fail: `noKitActMakesNoRequest` asserts counts that a matched control (one kit act) makes non-zero. (The exemption-map test, named here before, already checks the map itself; see Claim Labels. It is not changed.)
   - Done when: the test fails when one kit act runs inside the guarded section.
   - Skills: pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: module-tester

## Standing Constraints

- Workflow rules: tests first; R10; R13; R11 (update `pm-runtime/doc/developer/runtime-kit.adoc`, remove the documented proxy gap, one ADR per decision; next free ADR number on `origin/main`); R12 (new records in `RuntimeLogMessages` with `doc/LogMessages.adoc`); no dependency or POM change without asking; assertion messages 20-60 characters; generator test data; no new hand-written test double.
- Build: `land-spec`, _Gates_ 1: `verify -Ppre-commit` (rewrites reviewed and committed), then `verify`, then `verify -Pcoverage`, and `verify -Pintegration-tests` for `pm-core` and `pm-runtime` where the change touches the module. Sonar: `land-spec`, _Gates_ 5: 0 open findings and a green quality gate at the final head; a dismissal or a merge on a red gate is the operator's word.
- No widening of the outbound-call guard; the two fetchers stay destination classes by name.
- Owed outside: `ReleaseLookup` comparison and `releaseUrl` belong to PLAN-KIT-11.

## Claim Labels

- OBSERVED: the userinfo-bearing origin is refused with a message that includes the origin — `pm-runtime/src/main/java/de/planmarshall/runtime/kit/SourceCredential.java:57-61`.
  - verdict: corroborated | checked_at: 0d00ff09c | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: at the parent of 0d00ff09c the refusal message appended the whole origin; SourceCredential.java:69-70 now names scheme and host only (leaf, re-read)
- OBSERVED: a failing store reads as empty — `SourceCredential.java:99-109` (catch of `SecretStoreException`).
  - verdict: corroborated | checked_at: 0d00ff09c | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: at the parent of 0d00ff09c a store failure returned empty; Lookup.StoreFailed and WARN 171 replace it (leaf)
- OBSERVED: the digest is checked only for blank — `ArchiveFetcher.java:155-157`; the archive name is the last segment of the final redirect and is placed with `REPLACE_EXISTING` — `ArchiveFetcher.java:362-363,372,498-505`, all at `341eb5d7a`.
  - verdict: corroborated | checked_at: 0d00ff09c | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: at the parent of 0d00ff09c the digest was blank-checked only and the name came from the final URL with REPLACE_EXISTING; ArchiveFetcher.java:398,412 (leaf, re-read)
- HYPOTHESIS: a huge `Duration` throws `ArithmeticException` — `Duration.toMillis()` and `toNanos()` at `ArchiveFetcher.java:411,442`; the first call stands inside the `try` of `attempt`, whose `catch` does not name `ArithmeticException` (verify before you build on it). `ReleaseLookup.java:246,284` has the same two calls; that file is PLAN-KIT-11's.
  - verdict: corroborated | checked_at: 0d00ff09c | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: a huge Duration reached toMillis with no ArithmeticException catch at the parent of 0d00ff09c; the run saw the overflow; ArchiveFetcher.java:270 now refuses before any conversion (leaf, re-read)
- OBSERVED: neither fetcher binds the proxy, and the `HttpHandler` builder of `cui-http` 3.2 has no proxy method — `pm-runtime/doc/developer/runtime-kit.adoc:230-232`; the rule is `doc/specification/credentials-and-enrolment/03-audit-and-outbound-https.adoc:43` ("the operator's `proxy` setting ... and no other proxy source").
- HYPOTHESIS: the client `cui-http` builds sets no proxy, so the JDK uses `ProxySelector.getDefault()` for it (verify before you build on it).
  - verdict: unverifiable | checked_at: 0d00ff09c | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: the cui-http 3.2 bytecode is not readable from this repository; the run reports a CONNECT recorded at its proxy fixture (OperatorProxySelectorTest.java:129), not shown by reading
- HYPOTHESIS: the scan is worst-case quadratic in two places — the pattern at `AbsoluteAddressScan.java:47` on a scheme-character run without `://`, and `trimUnbalanced` with `count` at `:127-143` on a run of closers (verify before you build on it).
  - verdict: corroborated | checked_at: 0d00ff09c | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: the pattern and the closer trim were quadratic at the parent of 0d00ff09c by reading; AbsoluteAddressScan.java:107-130 is one pass (leaf)
- OBSERVED: `exemptionMapDidNotGrow` asserts the size and the names of `EXEMPTIONS`, the map the rule itself uses — `OutboundCallsArchTest.java:135,247,456-461`; it fails when the map grows, so the former premise "checks its own constant" is refuted.
- OBSERVED: in `noKitActMakesNoRequest` no started part knows the fixture server's address, so the two zero counts hold whatever the code does — `KitFetchIT.java:177-235`.
  - verdict: corroborated | checked_at: 0d00ff09c | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: no part of the section receives the fixture address, KitFetchIT.java:228-250 (leaf, re-read); still true of the zero counts after the change
- Verify-first clause: confirm each HYPOTHESIS by a failing test before changing code; a refuted one is dropped and recorded.

## Expected Surface

- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/kit/SourceCredential.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/kit/ArchiveFetcher.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/kit/AbsoluteAddressScan.java`
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/kit/OperatorProxySelector.java` (new, deliverable 2; the name is the plan's)
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/kit/`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/log/RuntimeLogMessages.java`, `doc/LogMessages.adoc`
- OBSERVED: `pm-runtime/doc/developer/runtime-kit.adoc`
- OBSERVED: `doc/Traceability.adoc`, `doc/implementation-watch/kits.adoc`, `doc/plans/owed-outside.adoc` [append]

## Dependencies and Sequencing

- Depends on: none
- Overlaps with: PLAN-KIT-09 and PLAN-KIT-11 (same package, other files)
- Adjacent to: `pm-runtime/src/test/java/de/planmarshall/runtime/guard/OutboundCallsArchTest.java` is read, not changed.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/pm-mcp-core-kit/plans/PLAN-KIT-07-kit-fetch-hardening.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under `.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message, and reports its outcome through its PR and its inbox message.