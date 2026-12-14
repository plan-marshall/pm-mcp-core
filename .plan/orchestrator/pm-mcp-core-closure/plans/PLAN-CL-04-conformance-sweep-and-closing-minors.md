# PLAN-CL-04: The generic-catch sweep and the closing minors

epic: pm-mcp-core-closure
workstream: WS-01-closure-and-index-truth
lane: runbook
package: none (conformance residue of the old epic; closes its minors with no carrier)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-CL-04-conformance-sweep-and-closing-minors.md` and is queued as one row file in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R06, R07, R08, R10, R11, R12, R14, R16, R18, R19, R20, R22. (R14: the icon store is a durable store; R16: facts about `pm-runtime`; R22: every minor with no carrier is dispositioned here, and no closeout of this closeout is staged; R20: read `java-core`, `java-security`, `junit-core`, `cui-testing` and `javadoc` first.)

## Objective

The old epic closed with a short list of defects that no package owned: ten generic `catch (RuntimeException …)` sites that `CLAUDE.md` forbids in production code, and six minors of earlier landings. This plan disposes of every one: a site is narrowed to the typed exception or recorded as a named last-resort handler with its reason, and each minor is either fixed with a test that fails first or closed with a stated reason. The sweep is wider than the register that named it: at the head of `main` there are twenty-four such sites in production code (two of them multi-catches `IOException | RuntimeException`), and the plan classifies all of them so that no later plan finds one unclassified.

## Provenance

- The `catch (RuntimeException …)` sweep of the old epic's closing register (regr-G): `JobSettlement:227`, `StageRunner:436,514`, `StageWorkerJobs:445,461`, `SubprocessJobRunner:1546,1615,1865,1874`, `GitConfigurationListing:273` — deliverable 1, together with the fourteen further sites found at the head (Claim Labels).
- Minors of the PLAN-V2-261 landing: `requireDecodable` blind to an ASCII start that names another encoding (`SvgSanitiser.java:152-169`); a transient `UncheckedIOException` on the icon index read quarantines it (`IconStore.java:288`); the sweep deletes a regular `.svg` or `.png` (`IconStore.java:339-342`) — deliverable 2.
- Minors of the PLAN-V2-278 and PLAN-V2-286 landings: the `~user` include of `GitMetadataDigest` (`:778-783`) — deliverable 3.
- The watch of the PLAN-V2-260 landing on `JobConfinementComposer.contains()` (a link entry inside the project root) — deliverable 3.
- The open point of the PLAN-V2-145 landing: the claimed half of `ProfileWorkerEligibilityTest.theRefusalDoesNotDependOnStageOrder` was never shown to fail (`:261`) — deliverable 3.
- Three closing leads of the predecessor (279 D3 remainder, 284, the QuestionLogRecordReader/ScopeIntegrity lead) — deliverable 4.
- Owed outside: none; the project-level hold of the change sink is the assembly's (E-register, PLAN-CL-01).

## Deliverables

1. **Every generic catch of production code is narrowed or recorded.** The twenty-four sites listed in the Claim Labels are read one by one and each is put in exactly one class: (a) narrowed to the exception the guarded call can throw; (b) forced by an API that declares `throws Throwable` (a `MethodHandle` downcall; the five `Throwable` sites are expected here) and kept with `@SuppressWarnings` carrying the reason; (c) a last-resort handler that a specification names (a cleanup that must not replace the primary failure, the settlement of a job) and kept with `@SuppressWarnings` and the specification section; (d) removable, because nothing needs it. A narrowed or removed site gets a test that fails at `d9f4aa11` where a failure path changes (tests first, R10). One ADR in the repository's `doc/adr/` (the rule binds the whole repository: the sites span `pm-workflow`'s `RoleGrader` and several `pm-runtime` packages) records the rule and lists each kept site with its class and reason, so that the next generic catch is a visible deviation. The `cui-rewrite:disable InvalidExceptionUsageRecipe` marker stays only on a kept site.
   - Skills: pm-dev-java:java-core, pm-dev-java-cui:cui-logging, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The icon store and the SVG sanitiser: three minors fixed or closed (tests first, R10).** (a) `SvgSanitiser.requireDecodable` also refuses a document whose ASCII start declares an encoding the DOCTYPE scan cannot read (an XML declaration naming UTF-16 or UTF-32 without a byte-order mark). (b) A transient `UncheckedIOException` while the icon index is read (`IconStore.java:283-290`) does not quarantine the index and does not let `recover()` delete every icon: the failure propagates, and only an unreadable index (`IconRefusal.INDEX_UNREADABLE`) is quarantined. (c) The sweep's deletion of a regular `.svg` or `.png` that the index does not name (`:339-342`) is kept as written: the icon directory belongs to the store, so a file the index does not name is the store's own debris; the developer guide and the ADR of the package state this, and a test pins it. Each fix has a test that fails at `d9f4aa11`; a minor the outline refutes is closed with the reason in the ADR of deliverable 2.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-security, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:javadoc
   - Persona: implementer
3. **Three remaining minors are fixed or closed.** (a) `GitMetadataDigest.expandHome` (`:778-783`) expands `~` and `~/…` and leaves `~user/…` as a relative path, where git expands it to that user's home: an include of that form is counted as a failure the digest cannot resolve (the delegated decision of 2026-12-10, Standing Constraints), recorded in an ADR; a test fails first. (b) `JobConfinementComposer.contains()` (`:478-484`) keeps an operator-named inside-root `write_paths` entry that is a link into the checkout: a test pins the current behaviour; the entry is NOT closed as accepted, and the epic's watch "does a sandbox follow a link entry?" stays open (Orchestrator (2026-12-11, grilling pass)). (c) The claimed half of `ProfileWorkerEligibilityTest.theRefusalDoesNotDependOnStageOrder` is shown to fail under a scratch mutation that makes the refusal depend on the order of the record's stages; if it cannot fail, the test is strengthened until it does. Every minor of this plan ends in the pull request body as `fixed (test)` or `closed (reason)`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-security, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. Three closing leads of the predecessor epic, each verify-first at the outline and fixed or recorded as not reproducible: (a) Heartbeat.touch() does not raise the episode counter (the remainder of PLAN-V2-279 deliverable 3: `.plan/archived-orchestrators/pm-mcp-core-m2-m4-v2/landings/PLAN-V2-279.md` on main, and `restructure/predecessor-open-defects-and-watches.md:11` of this epic); (b) the survivor test and the lock wording PLAN-V2-284 left open (`.plan/archived-orchestrators/pm-mcp-core-m2-m4-v2/landings/PLAN-V2-284.md` L2-8 and L2-9: no test of `DecoyPlacementTest` asserts that a failed close or rollback keeps the placement's own unremoved entries in the manifest, the loops of `DecoyPlacement.surviving()`; the Javadoc of `DecoyPlacement` and ADR `runtime-worker/034` say the lock is held "for as long as it is open" while `close()` releases it in `finally`); (c) QuestionLogRecordReader never consults ScopeIntegrity, and ADR runtime-question/003 omits the check-then-open residual (`restructure/predecessor-open-defects-and-watches.md:82`).
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer

**Done when:**
- Re-read first at the head of `main` (the staging read `d9f4aa11`); drop what a merge since settled and name the commit.
- D1: a content search of `src/main` of `pm-core`, `pm-workflow`, `pm-runtime` and `pm-providers` for a catch of `Exception`, `RuntimeException`, `Error` or `Throwable` finds only sites that carry `@SuppressWarnings` with a reason and are listed in the ADR; each narrowed site's new failure-path test fails at `d9f4aa11` and passes after.
- D2: the three minors each have a test that fails at `d9f4aa11` and passes after, or a reason in the ADR; the quarantine test shows an index kept in place after a transient read failure and all icons still served.
- D3: (a) the `~user` include has its decided outcome shown by a test that fails first; (b) a test pins the current behaviour of the link entry and the watch stays open; (c) the scratch mutation fails the order test (the failing run id is in the pull request body).
- D4: each of (a) to (c) is either fixed with a test that fails before the fix, or recorded in the landing as not reproducible at the head with the evidence read; the ADR states the residual.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit), `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-runtime -am` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

- **Out of scope:** any behaviour other than the sites and minors of deliverables 1 to 4; the profile verification stages; the project-level hold of the change sink; new log records (R12: a failure path that must be logged takes the next free `PM_RUNTIME` identifier of its level, and its entry appears in the generated listing `doc/log-messages/pm-runtime.adoc`, regenerated by the holder test).
- **Owed outside:** none.
- **Operator decisions still owed (R07):** none.
- Orchestrator (2026-12-11, grilling pass): deliverable 3(b) pins the current behaviour of a link entry with a test and does not close it as accepted; the epic's watch "does a sandbox follow a link entry?" stays open.
- **ADR rule:** the next free number of the target directory is read at outline time and renumbered against `origin/main` before finalize (R11); the ADRs are `doc/adr/` for the generic-catch rule of the sweep, `pm-runtime/doc/adr/runtime-job/` for the minors of deliverable 3 and `pm-runtime/doc/adr/runtime-launch/` for the icon store.
- Orchestrator (2026-12-11, grilling pass 2): the ADR of the generic-catch rule (deliverable 1) goes in the repository's `doc/adr/`, not `runtime-job/`: the sites span `pm-workflow`'s `RoleGrader` and several `pm-runtime` packages.
- Operator (2026-12-11, grilling pass 2, H12): deliverable 2(c) keeps the icon sweep as written: a regular `.svg` or `.png` that the icon index does not name is deleted, because the icon directory belongs to the store; the ADR states this.
- No assertion is weakened; no dependency or plugin is added; no new hand-written double.
- Operator-delegated decision (2026-12-10, operator: "decide all where you are more than 70% confident"): no standing scan guard for generic catches is added; the OpenRewrite recipe and Sonar S1181 suffice (~75 %). A `~user` include counts as unresolvable (~75 %).
- Orchestrator (2026-12-11, grilling pass 4, A-5/A-9/A-18, ~90 %): the sweep covers twenty-four generic catches, not twenty-two (`StageRunner:256` and `IsolationStage:246`, both `IOException | RuntimeException`, added); `IsolationStage.java` joins the surface, and the overlap with PLAN-CL-70 is declared in both specs with the soft order this plan first.
- Orchestrator (2026-12-11, grilling pass 4, A-6, ~80 %): the out-of-scope line reads "any behaviour other than the sites and minors of deliverables 1 to 4".

## Claim Labels

- OBSERVED: generic catches in production code at `d9f4aa11`: `RoleGrader.java:191` (`pm-workflow`); `BootTimeTicker.java:154`, `credentials/Posix.java:38`, `credentials/MacSecurity.java:316`, `worker/SystemProcessExecutables.java:165`, `job/KillBinding.java:72` (all `Throwable`); `JobSettlement.java:227`, `GitConfigurationListing.java:273`, `SubprocessJobRunner.java:1546,1615,1865,1874,1900,2072,2080,2294`, `StageRunner.java:436,514`, `StageWorkerJobs.java:445,461`, `WorkerGradingHarness.java:299,378` (`RuntimeException`); `StageRunner.java:256` and `IsolationStage.java:246` (`IOException | RuntimeException`, re-read at `5e1cef34`, grilling pass 4, A-5); the register of the old epic named ten of the twenty-four.
  - verdict: corroborated | checked_at: e2505bb40 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: 24 generic-catch sites at the cited files and lines, none narrowed since; IsolationStage catch is at :246, citation corrected from :242; the five Throwable sites are MethodHandle downcalls
- OBSERVED: five sampled sites (`JobSettlement:226`, `RoleGrader:190`, `StageRunner:435,513`, `WorkerGradingHarness:298,377`) carry `cui-rewrite:disable InvalidExceptionUsageRecipe`; `RoleGrader.java:186` carries `@SuppressWarnings("java:S1181")` with its reason.
  - verdict: corroborated | checked_at: e2505bb40 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: cui-rewrite disable markers at JobSettlement:226, RoleGrader:190, StageRunner:435 and :513, WorkerGradingHarness:298 and :377; RoleGrader:186 suppression
- OBSERVED: `IconStore.java:283-290` quarantines on a caught `UncheckedIOException`; `:339-342` deletes a regular file the index does not name; `SvgSanitiser.java:161-169` refuses a UTF-32 mark or an unmarked NUL lead only; `GitMetadataDigest.java:778-783` expands `~` and `~/` only; `JobConfinementComposer.java:478-484` compares normalised and link-resolved paths; `ProfileWorkerEligibilityTest.java:261-285` is the order test.
  - verdict: corroborated | checked_at: e2505bb40 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: IconStore :283-290 and :339-342, SvgSanitiser :161-169, GitMetadataDigest :778-783, JobConfinementComposer :478-484, ProfileWorkerEligibilityTest :261 hold
- HYPOTHESIS: the five `Throwable` sites are forced by `MethodHandle` downcalls that declare `throws Throwable` — confirm at each site (verify-at-outline); a site that is not forced is class (a) or (d).
- HYPOTHESIS: `recover()` of the icon store deletes every icon after a quarantine (`IconStore.java`, the method that follows `:283`) — confirm by reading `recover()` before writing the test (verify-at-outline); the behaviour claim of the landing is the lead, not a fact.
- HYPOTHESIS: git resolves `~user/…` in an include path to that user's home, so the digest follows a different file than git does — confirm in `GitMetadataDigest`'s own test and the git documentation reading before the ADR is written (verify-at-outline).
- Verify-first clause: the outline re-reads every site at the head of `main`; a site settled or moved by a merge since is dropped or re-addressed with the commit named.

## Expected Surface

- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/model/RoleGrader.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/start/BootTimeTicker.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/credentials/Posix.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/credentials/MacSecurity.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/worker/SystemProcessExecutables.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/worker/WorkerGradingHarness.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/verify/StageRunner.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/verify/StageWorkerJobs.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/verify/IsolationStage.java` (the catch at `:246` only; shared with PLAN-CL-70)
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/job/KillBinding.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/job/JobSettlement.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/job/SubprocessJobRunner.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/job/GitConfigurationListing.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/job/GitMetadataDigest.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/job/JobConfinementComposer.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/icon/IconStore.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/icon/SvgSanitiser.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/icon/IconStoreTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/worker/ProfileWorkerEligibilityTest.java`
- HYPOTHESIS: `pm-runtime/src/test/java/de/planmarshall/runtime/icon/SvgSanitiserTest.java` (new; the existing SVG test is `SvgSanitiserAllowListParityTest.java`, a sibling test file is chosen at the outline)
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/job/GitMetadataDigestTest.java`
- HYPOTHESIS: the test classes of the narrowed sites, one per site, chosen at the outline from the existing test of each class in the test packages `runtime.job`, `runtime.verify` and `runtime.worker` of `pm-runtime` (verify-at-outline; the file names are not asserted here)
- HYPOTHESIS: `doc/adr/` (new ADR of the generic-catch rule), `pm-runtime/doc/adr/runtime-job/` and `pm-runtime/doc/adr/runtime-launch/` (new ADR files, next free numbers read at outline time)
- OBSERVED: `doc/log-messages/pm-runtime.adoc` (the generated listing of the module's log messages, regenerated by the holder test, R12)
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/log/RuntimeLogMessages.java` [append]
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/start/Heartbeat.java`
- HYPOTHESIS: `pm-runtime/src/test/java/de/planmarshall/runtime/start/HeartbeatTest.java` (does not exist at `5e1cef34e`; the touch tests sit in `RuntimeSelfWatchTest.java`, the test file is chosen at the outline; deliverable 4(a))
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/verify/DecoyPlacement.java` (deliverable 4(b))
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/verify/DecoyPlacementTest.java` (deliverable 4(b))
- OBSERVED: `pm-runtime/doc/adr/runtime-worker/034-the-decoy-placement-writes-only-new-canary-files.adoc` (deliverable 4(b))
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/question/QuestionLogRecordReader.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/question/QuestionLogRecordReaderTest.java`
- OBSERVED: `pm-runtime/doc/adr/runtime-question/003-the-read-is-lock-free-confined-and-writes-nothing.adoc`

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic: none.
- Overlap: `SubprocessJobRunner`, `StageRunner`, `StageWorkerJobs`, `WorkerGradingHarness`, `JobSettlement` and `JobConfinementComposer` are edited by the plans of worker-and-job-runtime (PLAN-CL-70 to PLAN-CL-73) and by PLAN-CL-73 (build egress in the job record); PLAN-CL-74 D3 also edits `JobConfinementComposer` (soft order, this plan first); run this plan before them where the gate allows, or rebase. PLAN-CL-70 also edits `IsolationStage.java` (the job-root link of the cleanup, whose catch at `:242` is this plan's site): soft order, no edge, this plan first, never concurrently; whichever lands second rebases. The class files are disjoint from every other plan of WS-01 and WS-02.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-04-conformance-sweep-and-closing-minors.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
