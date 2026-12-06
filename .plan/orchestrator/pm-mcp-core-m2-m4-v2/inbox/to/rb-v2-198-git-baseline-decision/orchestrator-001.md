envelope_version=1
sender_type=orchestrator
sender_id=orchestrator
epic=pm-mcp-core-m2-m4-v2
kind=finding
created=2026-12-06T09:56:11Z

# Operator decision (2026-12-06): add Deliverable 6 to PLAN-V2-198

The operator answered handle-open item 1 of the twenty-sixth pass: the layer-3 defect of the PLAN-V2-149 landing
(`landings/PLAN-V2-149.md`, L3-1) is fixed by this plan, as **Deliverable 6**. The staged spec could not be appended to
because 198 is running (`row_in_flight`); this message carries the deliverable. It is a ninety-plus-percent operator
decision, not a lead. Deliverable 5 stays tests and one document; Deliverable 6 is the only production change of the
closeout. About six deliverables is the soft cap; the rationale is that D5 and D6 are one landing's closeout over one
file family (`WorkerEgressProxy*`), and the outline may cut.

## Deliverable 6: The colon-text lookup of the egress proxy (layer-3 defect of the PLAN-V2-149 landing): a request text that is no IPv6 literal never reaches a resolver, with a recording-resolver test

- Surface: `pm-runtime/src/main/java/de/planmarshall/runtime/job/WorkerEgressProxy.java`, `pm-runtime/src/test/java/de/planmarshall/runtime/job/WorkerEgressProxyTest.java`, `pm-runtime/src/test/java/de/planmarshall/runtime/job/WorkerEgressProxyAddressTest.java`, `pm-runtime/doc/developer/runtime-job.adoc`
- Skills: pm-dev-java:java-core, pm-dev-java:java-security, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
- Persona: implementer

**Done when:** Re-read first at the head of main (the analysis read 69595c5c5, #765; WorkerEgressProxy.java:250-270 handle, :545-580 Destination.parse and asLiteral; drop what a merge since then settled, and read what PLAN-V2-148 changed in the proxy). The defect: Destination.parse calls asLiteral, which runs InetAddress.getByName(host) (:570) for any host containing ':' before admit (:263); a text such as 'a:b.attacker.example:443' that is no IPv6 literal falls through, in the JDK, to a name lookup, so a worker-chosen label reaches the machine's resolver although the destination is then refused. The JDK behaviour is the analysis leaf's reading of the JDK source, not a run: the outline observes it first (a recording resolver or a system-resolver observation on the unfixed head, with a failing run id) and records the result. The fix parses an IPv6 literal without a name lookup (the eight groups with the IPv4 tail, brackets as the request form requires) or refuses a colon host that is not a valid literal before any lookup, with the refusal reason the proxy already uses for an unparseable destination; the outline picks one and says why. Test first, with a matched control: through a recording resolver, a colon text that is no literal (a:b.attacker.example:443, a text with a dot-name after a colon, a text with a zone id or an empty group) makes ZERO resolver calls and is refused; a valid IPv6 literal (bracketed, compressed, with an IPv4 tail) is still parsed to the same address as before and still goes through checkAddress; each test fails on the scratch mutation that restores the getByName call (a log id). The guide runtime-job.adoc sentence 'matches by name before it resolves anything' and the landing's 'no name fallback' are true for every input class after the change, or the guide names the exception. This deliverable is the only production change of the closeout (D5 is tests and one document).

Sequencing note: PLAN-V2-148 (running) reads `WorkerEgressProxy` for its egress stage; read its landing at the head
before changing the proxy, and rebase over it.
