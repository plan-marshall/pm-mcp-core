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
- **Rests of landed plans** (orchestrator, 2026-12-23, handle-open; the operator's rule that only majors become deliverables):
  - PLAN-CL-89: a mixed refusal names every overlap and every unevaluable member in one list; Phase Workflows 08 (`:284`) asks for exactly that.
  - PLAN-CL-57 D6: the test of the consequence class needs its consumer, which is owed to plan-marshall-mcp and registered.
  - PLAN-CL-98 D4: the clause on releasing a lease after a failed start is dropped, because that path holds no lease; the bound of 64 hosts is tested (`JobRecordCodecTest`).
  - PLAN-CL-63 and -64: the self-referential directory check and the canonical form of unit names, the catalogue digest without bodies, and one hand-written double in the baseline.
  - PLAN-CL-84: the generator half of (f). PLAN-CL-62: one assertion of `RecipeRegistryTest` that cannot fail.
  - The leads of the providers epic: Forgejo answers `CONFLICT` for an unchanged head (`ForgejoCiProvider.java:259-267`), the code scanning's call of `ci.prObserve`, the fail-closed `blockedRefusal`, a refusal without a reason in `Finding`, `EpicWorktreeTest.deletedWorktreeRecreated` on one host, the branch coverage of `pm-runtime` on lane hosts (not re-measured).

- **Rests of PLAN-CL-76** (orchestrator, 2026-12-25; `landings/PLAN-CL-76.md`):
  - The rows of one epic change are written one by one, so a failure in the middle leaves a part of it. The ledger has no journal by ADR `core-store/095`, its history is git, and a repeated apply converges.
  - The lock map of `ChatRecordStore` is never emptied: one lock per record path, no functional effect, as in `ChatTranscriptStore`.

- **Rests of PLAN-CL-88** (orchestrator, 2026-12-25; `landings/PLAN-CL-88.md`, minors 2, 4 to 7 and 10): the log line before the commit, the uncommitted fixes beside an infeasible last one (as for an ordinary chain), the two review kinds told apart by their text, the long task title, one assertion message, and the missing test of a linked worktree below a further root.
- **Rests of PLAN-CL-106** (orchestrator, 2026-12-26; `landings/PLAN-CL-106.md`, minors 1, 3, 4, 6, 9 and 11 to 13): a removed successor that still counts as the answer, a leftover under another content filter, the creation instant of a store without its cut, a removed link beside a real `docs` folder, two crossing edges of one pass, an unreadable queue row, a lessons directory that is gone, and three weak tests.
- **Rests of PLAN-CL-109** (orchestrator, 2026-12-26; `landings/PLAN-CL-109.md`, minors 2 to 7 and 9 to 14): the narrow rollback of the decoys, two daemons with different base directories, a late session file, a staged file of a killed run, a tiny window at the removal, the missing log line, the dropped entry into the project's temporary directory, the profile's paths and the runtime's base, a reason that starts with "Two readings of", the uncalled `recordScopes`, three weak tests, and the failed sweep step.
- **Rests of PLAN-CL-107** (orchestrator, 2026-12-26; `landings/PLAN-CL-107.md`, minors 3, 4 and 7 to 10): a held role that an enrolment does not open before its probe, an unlisted `.env` in a clone the outer rules ignore (by design), a log that was missing and comes back, the sentence `PlanWorktrees.create` lacks, three weak tests, and one stale line of the guide.
- **A root inside a directory an outer repository ignores as a whole lists no secret file** (message `pm-mcp-core-kit-001`; orchestrator, 2026-12-25): a project's root is a git toplevel, and a secret in a wholly ignored directory is an accepted residual risk of Job Runtime 02 § Worker Read Set (`PM-SEC-5`).

## Folded into a staged plan

- **The fix balance (`net_worse`) of the completion report** (operator, 2026-12-11, grilling G2): landed with PLAN-CL-85 on 2026-12-26 (#1273, #1280); PLAN-CL-113 D8 corrects its figures. As planned: built by PLAN-CL-85, which waits on the diff-hunk read of PLAN-PV-09 and the round records of PLAN-CL-41.

## Blocked outside

- **The runtime's own update (old PLAN-CL-28; package `runtime-control` tasks 5 and 6)** (operator, 2026-12-11): moved out of the epic into the project's milestone planning as a separate open issue. Revisited after the runtime's first usage. Documentation change: plan-marshall-documentation PR #237 (operator-authorized 2026-12-11; link check clean): `roadmap.adoc` moves the Milestone 2 item into the new section "Open Items Outside the Milestones" (`#open-items`), and `open-questions.adoc#registry-credential` gains "Decided when: after the first usage of the runtime". Merged as `c7f4686` (operator 2026-12-11: "Check and do the merge").

## Open (to be dispositioned)

- **The recovery manifest of `DecoyPlacement` sits in `java.io.tmpdir`** (`DecoyPlacement.java:254`). The operator deferred it on 2026-12-10. Re-check it at the PLAN-CL-70 landing. **Decided 2026-12-25** (operator): the deferral ends and the manifest moves to the runtime's own directory; carried by PLAN-CL-109 D1. **Closed 2026-12-26:** landed with #1262.
- **Six outdated comments** (message `spec-code-deltas-002` of 2026-12-25, re-read at `402609c59`; minor, corrected by the next plan that changes the file): `GitHubOperation.RUNS_CANCEL` says the specification lacks `actions: write`, and `GRANTED_READ` counts four reads where three are left; `ReportKind` names its producers by archived plan ids, in the Javadoc and as a constructor argument; the package comment of `core.profile.stage` names PLAN-V2-148 instead of `runtime.verify`; `SshAgentResolverTest.realSshGOutputFixture` calls an invented host real, and its fixture holds a real user name; ADR `workflow-verify/047` cites lines of `CompiledInvariants` that have moved and names `startingStates()` for `referenceStartingKeys()`.
- **The task-lease half of the carried item `PM-WATCH-GEN-64`** (a re-check only brings a deadline closer; cited at `doc/implementation-watch/runtime-lifecycle.adoc:192`, no watch anchor of its own) (orchestrator, 2026-12-11, grilling pass 5, H-17, ~70 %): PLAN-CL-55 limits its carry to the merge holder's lease (deliverable 1) and reports that half in its landing. PLAN-CL-18 and PLAN-CL-19 carry the re-check half, PLAN-CL-10 closes it as not applicable and PLAN-CL-60 relies on the shipped lease refresh. The lease-refresh half for the task leases (the `pm-runtime` queue leases) is not built by PLAN-CL-55 and is carried by no staged plan; to be dispositioned (moved to a plan of the job runtime, accepted with a reason, or owed). **Decided 2026-12-25** (orchestrator, ~90 %): not applicable. A task's lease is released at the submit or at the fence of its generation and has no expiry (`QueueTaskRecord.Lease`; Model Work 02 § Leases), so no check can move a deadline. PLAN-CL-108 D6 removes the row of `owed-outside.adoc`.
- **PLAN-CL-60 landing, minors 3 and 5 to 10** (`landings/PLAN-CL-60.md`; orchestrator, 2026-12-26): no plan takes them. Minors 5 and 8 belong to the wiring of the screening routes in plan-marshall-mcp; minor 7 is corrected by the next plan that changes `PlanEndActs`; minor 10 is told to the operator.
- **PLAN-CL-85 landing, minors 2, 3, 5 to 7, 11 and 12** (`landings/PLAN-CL-85.md`; orchestrator, 2026-12-26): no plan takes them. The next plan that changes `RemediationOffer`, `LoopBackBudget` or `RemediationCommit` corrects 3, 5 and 11; 12 is one sentence of Store Schemas 03, which PLAN-CL-113 D8 changes anyway.
- **Rests of the landings of 2026-12-27** (`landings/PLAN-CL-13.md`, `-80.md`, `-111.md`, `-112.md`, `-114.md`, `-115.md`; orchestrator, 2026-12-27): no plan takes them; the next plan that changes the file corrects them.
  - PLAN-CL-13, minors 4, 5 and 7 to 9: the grants of a release that stopped before its record (fails closed), the reason of an overtaken release, two weak tests, an entry from an ended-work chat of a released project, the consultation tasks of an entry, the text of a refusal after a rename.
  - PLAN-CL-80, minors 3 and 5: a reason code that is any lower-snake word, a chat revision that re-enters at the outline while the plan waits on a decision, the cause of a lost generation, the cost per piece of a reply (bounded by 64 KiB).
  - PLAN-CL-111, minors 7 to 9: the row of a hold that is not cut by sleep, the instant of a history line at the end of an advance, the wait before a pause at once, the floor of an epic's figure, one weak test. A condition other than a breach counts as `runtime`, as PLAN-CL-111 settled.
  - PLAN-CL-112, minors 3 to 7: an unverified read before a manifest is replaced (it needs an edit by hand on the operator's machine), the lesson and the base branch of the request, the directory of an aborted creation, the Javadoc of `HtmlTags`, a copied file on GitHub.
  - PLAN-CL-115, minors 5 to 12 (`landings/PLAN-CL-115.md`): a repeated end whose archive is refused again throws through the act on a hold, the digest of a `metrics.json` an integrity hold was about, a worker that was started and holds no task yet, the listed reading of an end's workers, an I/O failure of the archive's move, a damaged flagged source that offers an act it refuses, and two weak tests.
  - PLAN-CL-114, minors 8 to 10 (`landings/PLAN-CL-114.md`): a sink that throws on every text slows the pump to one line per pass, the feed of a reply is asked without the attempt, and the pump and the reply call each other under their monitors.
- **Rests of the landings of 2026-12-28** (`landings/PLAN-CL-108.md`, `-110.md`, `-116.md`; orchestrator, 2026-12-28): no plan takes them; the next plan that changes the file corrects them.
  - PLAN-CL-108, minors 7 and 9: a chat opened during the creation of a scope moves open and is hidden (the caller is obliged to prevent it), and the self-check calls an open build network `unenforced`.
  - PLAN-CL-110, minors 1, 4 and 9: at a scope of 1 two running sources that wait for a follow-up count each other until the wait expires, pruning can turn an advisory into a refusal, and a fault that replaces a started result wastes a worker.
  - PLAN-CL-116, minors 3, 4 and 6: end reports of plans that are kept for good stay for good, a fenced or swept task is offered again after a revision that removed its task, and `withdrawWaitingTask` names the plan task to an adapter that looks up by the question.
  - PLAN-CL-113 (`landings/PLAN-CL-113.md`), minors 8 to 11: the confirmation in a catalogue of the mode `replace`, the commit the ADRs link the closed package at, a replaced first fix commit without a test, and the last revision of a catalogue file.
- **Rests of the landing of 2026-12-29** (`landings/PLAN-CL-117.md`; orchestrator, 2026-12-29): no plan takes them; the next plan that changes the file corrects them.
  - PLAN-CL-117, minors 2, 4 and 5: that a link whose configuration is missing is not offered lives in `GuardEvaluator` alone, a finding admits `review` as an analysis provider, and `theHeldPlanGoesOnToTheHandBack` cannot fail.
  - PLAN-CL-118, minors 1 to 7 (`landings/PLAN-CL-118.md`): a tombstone nobody can read, the count of a rebuilt start-failure guard after an instructed end, a stopped write that waits for an occupied path and is not named, an absolute path in a reason, a close noted twice, one class Javadoc, and the report of an end that was never repeated before its store was deleted.
