# Closing Register of pm-mcp-core

Standing rule R22 point 7: every minor without a carrier is dispositioned here before the epic closes. The dispositions are accepted (with the reason), dropped, folded into a staged plan, or blocked outside (naming the repository). The last plan of the closure epic checks this register.

## Accepted

- **The PLAN-V2-297 side items** (operator, 2026-12-10), kept as they are:
  - the three copies of `GeneratedBuilderContractTest` (ADR 034);
  - the Proxy of the generated check, which is part of the check and not a test double;
  - the doubles scan, which is not widened;
  - the scan tests, which keep their own parsers;
  - the `pm-runtime:tests` includes;
  - the seven `*IT` classes, which stay on `TestBases`.

- **The baseline of hand-written test doubles** (operator, 2026-12-11, grilling pass 2, H8): the population the scan baseline of ADR 026 names stays as frozen debt; PLAN-V2-125's conversion is not staged. The rule of `CLAUDE.md` is unchanged: a new hand-written double needs ADR 026 amended. Recorded by PLAN-CL-03 D4.

- **Forgejo pull-request reviews as findings** (operator, 2026-12-11): not built. No `FindingSourceKind` value for Forgejo; the exemption of `ProviderNeutralityArchTest` stays at `GITHUB_PR` and `GITLAB_MR`. Recorded in PLAN-PV-05.

- **The landing-record minors of the predecessor** (orchestrator, 2026-12-11; the default profile keeps minors in their landing record): those of PLAN-V2-276, -278, -286, -287 and the R22 minors (R25); the 141 minors of the conformance family (R32); the residues of the old watches Wa59, Wa61, Wa63 to Wa79, Wa10 and Wa17 (R58). Each stays in its landing record in the predecessor's archive.
- **The minors of the five last landings** (orchestrator, 2026-12-11): PLAN-V2-03, -14, -23, -44 and -52. Each stays in `.plan/archived-orchestrators/pm-mcp-core-m2-m4-v2/landings/PLAN-V2-NN.md`, § Minors kept here. Their majors are folded into PLAN-CL-05, -33, -25 and -02 and into the architecture epic's PLAN-AR-12.

## Folded into a staged plan

- **The fix balance (`net_worse`) of the completion report** (operator, 2026-12-11, grilling G2): built by PLAN-CL-85, which waits on the diff-hunk read of PLAN-PV-09 and the round records of PLAN-CL-41.

## Blocked outside

- **The runtime's own update (old PLAN-CL-28; package `runtime-control` tasks 6 and 7)** (operator, 2026-12-11): moved out of the epic into the project's milestone planning as a separate open issue. Revisited after the runtime's first usage. Documentation change: plan-marshall-documentation PR #237 (operator-authorized 2026-12-11; link check clean): `roadmap.adoc` moves the Milestone 2 item into the new section "Open Items Outside the Milestones" (`#open-items`), and `open-questions.adoc#registry-credential` gains "Decided when: after the first usage of the runtime". Merged as `c7f4686` (operator 2026-12-11: "Check and do the merge").

## Open (to be dispositioned)

- **The recovery manifest of `DecoyPlacement` sits in `java.io.tmpdir`** (`DecoyPlacement.java:254`). The operator deferred it on 2026-12-10. Re-check it at the PLAN-CL-70 landing.
