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

- **The runtime's own update (old PLAN-CL-28; package `runtime-control` tasks 6 and 7)** (operator, 2026-12-11): moved out of the epic into the project's milestone planning as a separate open issue. Revisited after the runtime's first usage. Documentation change: plan-marshall-documentation PR #237 (operator-authorized 2026-12-11; link check clean): `roadmap.adoc` moves the Milestone 2 item into the new section "Open Items Outside the Milestones" (`#open-items`), and `open-questions.adoc#registry-credential` gains "Decided when: after the first usage of the runtime". Merged as `c7f4686` (operator 2026-12-11: "Check and do the merge").

## Open (to be dispositioned)

- **The fix balance (`net_worse`) of the completion report** has no owner. It needs a diff-hunk read that no plan builds, plus the round records of PLAN-CL-41. Found while drafting PLAN-CL-21 and PLAN-CL-83.
- **The recovery manifest of `DecoyPlacement` sits in `java.io.tmpdir`** (`DecoyPlacement.java:254`). The operator deferred it on 2026-12-10. Re-check it at the PLAN-CL-70 landing.
