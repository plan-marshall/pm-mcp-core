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

- **Forgejo pull-request reviews as findings** (operator, 2026-12-11): not built. No `FindingSourceKind` value for Forgejo; the exemption of `ProviderNeutralityArchTest` stays at `GITHUB_PR` and `GITLAB_MR`. Recorded in PLAN-PV-05.

## Blocked outside

- **The runtime's own update (old PLAN-CL-28; package `runtime-control` tasks 6 and 7)** (operator, 2026-12-11): moved out of the epic into the project's milestone planning as a separate open issue. Revisited after the runtime's first usage. Owed to the documentation repository: `doc/discussions/open-questions.adoc#registry-credential` records the decision to leave it open until the first usage; `doc/roadmap.adoc` takes the Milestone 2 item (the check for and installation of a newer release) out of the milestone into a separate open item.

## Open (to be dispositioned)

- **The fix balance (`net_worse`) of the completion report** has no owner. It needs a diff-hunk read that no plan builds, plus the round records of PLAN-CL-41. Found while drafting PLAN-CL-21 and PLAN-CL-83.
- **The recovery manifest of `DecoyPlacement` sits in `java.io.tmpdir`** (`DecoyPlacement.java:254`). The operator deferred it on 2026-12-10. Re-check it at the PLAN-CL-70 landing.
