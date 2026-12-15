# PLAN-CL-84: The shared epic worktree, the epic ledger resolver and the epic landing job

epic: pm-mcp-core-closure
workstream: WS-03-epic-engine
lane: runbook
package: none (the "Left out" paragraph of `epic-ledger-records`: the shared epic worktree with its resolution seam and the epic landing; operator decision 24 of the old epic left it without a package)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-CL-84-epic-worktree-and-landing-job.md` and is queued as one row file in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief. This is the second half of the split of the epic-ledger remainder: the landing store, the linkage, the mailbox and the anchor are `PLAN-CL-81`.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R01, R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R18, R19, R20, R24. (R10: each rule is proved by a test that fails first; R12: the held landing and a refused ledger path log a record only where the outline finds one owed; R13: the new landing-state record, codec and schema are format version 1; R14: the worktree and the landing state survive a crash between their steps; R15: the `pm-workflow` checklist for `workflow.epic` and the new `workflow.land`; R24: the unit text and the primitive registrations are listed as owed.)

Plan parameters:

- R06 developer documentation: `pm-workflow/doc/developer/workflow-epic.adoc`, `pm-workflow/doc/developer/workflow-land.adoc` (new; the guide of the package `workflow.land` this plan creates, which `PLAN-CL-82` extends), `pm-providers/pm-provider-git/doc/developer/provider-git-primitive.adoc` (`EpicWorktree` lives in `provider.git.primitive`) and `pm-core/doc/developer/core-store.adoc`; ADR directories `pm-workflow/doc/adr/workflow-epic/`, `pm-workflow/doc/adr/workflow-land/` (new), `pm-providers/pm-provider-git/doc/adr/provider-git-primitive/` and `pm-core/doc/adr/core-store/` (next free number of each at outline time, R11).
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `javadoc`, `junit-core` and `cui-testing` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read.

## Objective

Ledger changes of every epic are edited in one shared worktree on one long-lived branch and reach the default branch in one pull request, the epic landing. At `d9f4aa11` the pieces around it exist (the epic scope's staging set, the ledger commit message, the lock key, the recognition of the `_epics` worktree) and nothing composes them: no class creates or adopts the worktree, none resolves the ledger directory, none guards a stranded change in the primary checkout, none decides what a landing may touch, when it is stamped landed, or what a failed one holds. This plan builds that logic: the worktree and its stranded-change guard, the one ledger resolver and its guard that no write lands in the primary checkout, the landing snapshot with its path rule and composition, and the landing's outcomes, hold and resync. It builds no unit text and registers no primitive.

## Provenance

- New work, no old deliverable: operator decision 24 of the old epic left "the epic ledger surroundings" unowned; `PLAN-CL-05`, `-06` and `-09` list the shared worktree, the resolution seam, the epic landing job and the commit state as having no package.
- Deliverable 1: Filesystem Layout § Shared Epic Worktree (location, branch, lifecycle, stranded-change guard); watch `PM-WATCH-FS-4`.
- Deliverable 2: the same section's _Epic Ledger Resolution Seam_ and _Concurrency_ (the epics-worktree lock after the epic lock); `PM-WATCH-FS-4`, `PM-WATCH-STORE-30` (its test is `PLAN-CL-81`'s).
- Deliverables 3 and 4: Model Work § Epic Landing items 1 to 8 and State Catalogue § `epic.commit-ledger`, `epic.landing`, `epic.archive` (the landed end `PLAN-CL-09` waits for).
- Carried: the hold `landing_failed` and its act `retry` (State Catalogue § Holds) is shown by `PLAN-CL-17`'s hold record; this plan produces the cause and the rule that the same head is not landed again.
- Owed outside: see Standing Constraints.

## Deliverables

Four deliverables, one pull request, one commit per concern, in this order. Each re-reads its points at the head of `main` first and says in the progress note what it found. A deliverable not built is said so in the landing message.

1. **The shared epic worktree and the stranded-change guard (tests first, R10, R14).** (a) Verify first: read Filesystem Layout § Shared Epic Worktree, `ProjectResolution.EPICS_WORKTREE` and `ProjectResolver` (they recognise `_epics`), `LinkedWorktrees`, `GitOperations.worktreeAdd`, `worktreeList` and `worktreeRemove`, `WorktreeAddInput`, `GitResolveMessagePrimitive` (`epic.commit-ledger`), and `PM-WATCH-FS-4`; say in the progress note which of the guard's reads (the uncommitted changes, a `git status` under `.marshall/epics/**` that `PLAN-PV-01` adds; the unpushed commits that touch it, a path-limited log read that `PLAN-PV-09` adds) the contract serves at the head. Both halves are called through ports declared here in `pm-core` and tested with EasyMock; an adapter the contract cannot yet serve is reported owed until `PLAN-PV-01` or `PLAN-PV-09` lands, and neither holds the emit. (b) An `EpicWorktree` in `pm-provider-git` ensures the worktree at `.marshall/local/worktrees/_epics/` on the fixed branch `pm-mcp/epics`, created once off `origin/<default branch>`, reused as it is afterwards (idempotent), recreated from its branch when `.marshall/local/` was deleted, never removed by an ordinary operation (`teardown` is the operator's act alone) and never taken for an orphaned plan worktree. Before the first ledger write is routed into it the guard checks the primary checkout for uncommitted or unpushed changes under `.marshall/epics/**` and refuses with `ledger_changes_stranded` naming the paths until `adopt` carries them into the worktree; two diverging copies are never left behind. (c) Tests on a real repository fixture for the worktree (first creation, a second call changing nothing, a deleted worktree recreated) and with EasyMock on the two read ports for the guard (an uncommitted and an unpushed stranded change each refused with its paths, the same change adopted and then written once, the matched control of a clean primary checkout); each fails at `d9f4aa11` (no class exists).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The one ledger resolver, the epics-worktree lock and the path rule (tests first, R10).** `EpicLedgerResolver` (`pm-core`, `core.store`) maps a worktree root, an epic id and a root kind to the ledger directory (`.marshall/epics/<epic_id>/`) or the archived directory (`.marshall/archived-epics/<epic_id>-<YY-MM-DD>/`) and to the two roots `PLAN-CL-81`'s linkage and enumeration read; it refuses a path that leaves the worktree and never answers a path of the primary checkout. The resolver creates the ledger directory `.marshall/epics/<epic_id>/` inside the worktree when it does not exist (the landed `EpicHeaderStore.create` creates no parent), so the first write of a new epic lands there and never in the primary checkout, whose rule this plan owns (Operator (2026-12-11, grilling pass 2, H30)). `LedgerPaths` is the one test of "a ledger path" (`.marshall/epics/**`, and `.marshall/archived-epics/**` only while the epic archives) shared with the staging set, so the landing's diff refusal and `StagingSets` cannot drift apart. A git operation on the worktree runs under the project-wide epics-worktree lock taken after the epic lock (`LockKey.epicsWorktree`, `LockLevel.EPICS_WORKTREE`). Tests (`PM-WATCH-FS-4`): after the switch a write through every in-repository ledger store (header, queue row, inbox, register, and the landing store of `PLAN-CL-81` when present) lands in the worktree and none in the primary checkout's `.marshall/epics/`; the first header of a new epic is created through the resolver with its ledger directory made inside the worktree (fails at `d9f4aa11`: `EpicHeaderStore.create` refuses a missing directory); a path with `..` or a link out refused; the lock order accepted and the inverse refused as `lock_order_violation`; `LedgerPaths` and `StagingSets` agree on a table of paths. Fails at `d9f4aa11`: no resolver exists.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **The landing snapshot, the paths rule and the pull-request composition (tests first, R10).** In `pm-workflow` (`workflow.epic`), pure over observations passed in through ports declared in `pm-core` as `PLAN-CL-55` declares its own: `EpicLandingSnapshot` is what the epic branch holds that the default branch lacks (the commits, the changed paths grouped as epics touched, queue rows changed, and landings and inbox records added), and `ledger_unlanded` is true when that is non-empty and the last landing did not fail on the same head; it is the predicate of the outcome `ledger_unlanded` of `epic.next-work`, which `PLAN-CL-08`'s `EpicNextWork` takes as a value (no edge; grilling pass 5, B-2). A snapshot with a path that is not a ledger path (`LedgerPaths`) refuses the landing. One landing covers every pending change whatever epic made it, never a per-epic pull request; a repeated landing reuses the open pull request of the epic branch and opens no duplicate; title and body are composed from the snapshot, never from plan artifacts; the gate is the required CI checks only (no plan pre-merge barrier, no review bot); the landing follows the project's landing in force (`landing.pull-request` and `landing.files` one pull request, `landing.main` a push of the branch's commits onto the base branch); the dispatch to `ci.merge` or `ci.enqueue` bound to the snapshot's head is `PLAN-CL-55`'s `merge.dispatch`, called and not copied. Tests: an empty snapshot, a snapshot with a stray path refused naming it, two epics landed in one pull request, a second landing reusing the open pull request, each landing variant; each fails at `d9f4aa11`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **The landing's outcomes, the hold and the resync, and the statements (tests first, R10, R14).** `LandingOutcome` (a shared type in a new package `workflow.land`, which the short landings of `PLAN-CL-82` use, so the epic's landing and a short landing are stamped by one rule) stamps a landing `landed` only from the provider's observed pull-request state (`merged`, with the merge commit on the base branch), never from a merge command's return value or exit code, and maps `merged`, `ejected`, `closed` and `timed_out` (a queue wait bounded by stall as `finalize.merge-queue-wait`, `timed_out` a no-verdict outcome) to the exits of `epic.landing` (`succeeded` or `failed`). A failed landing, `cancelled` included, leaves worktree and branch exactly as they were, shows as the hold `landing_failed` with its cause, lands the same epic-branch head again only on `retry`, and is resumed by the next ledger commit or an advance of the default branch, also for the archive. What a landing must remember across a restart (the head it last tried, its outcome and cause, the open pull request of the epic branch) is a landing-state record with its codec, schema and store in `pm-core` `core.store` (names at outline; the machine store of the project, location from Filesystem Layout at outline), written in the transaction that stamps the outcome and read by deliverable 3's `ledger_unlanded` (B-17). `EpicBranchResync` decides the post-merge step: fetch, then a merge commit of the new default branch into the epic branch inside the worktree, the worktree kept and the post-snapshot writes kept; a reset of the branch, a rebase and a recreation are refused by construction. `primary_checkout_behind` is a fact that names `git pull` for the operator when the primary checkout's default branch is checked out and behind the merged landing; the server never moves the primary checkout. The guides, one ADR per design decision (the landing outcome is observed, never inferred; the resync is a merge), the condensed Epic Landing and Shared Epic Worktree sections (R05; every anchor stays), `doc/Traceability.adoc` lines of `PM-WF-15` and `PM-ARCH-5` and the removal of the "Left out" items from `doc/plans/epic-ledger-records.adoc` are written with the code; where `PLAN-CL-81` has landed before this plan, this plan flips the `epic-ledger-records` row to `done` and deletes the package file (the flip is the later of the two plans'; `PLAN-CL-06` does neither). Tests: a merge command that returns success while the observation says `open` is not `landed`; each of the four outcomes; a failed landing and the same head not landed again until a new head or `retry`, also after a restart (the landing-state record round-trips, matches its schema and is read back); a resync keeping a post-snapshot ledger write; a reset, a rebase and a recreation refused; `primary_checkout_behind` set and clear. Each fails at `d9f4aa11`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
5. The mailbox and landing-store documents say what the code of the identity fix does
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:**
- Re-read first at the head of `main` (the drafting read `d9f4aa11`); drop what a merge since settled and name the commit.
- D1: the worktree is created, reused and recreated; a stranded change (uncommitted through the status port, unpushed through the log port, both EasyMock) is refused with its paths and adopted once; an adapter the contract cannot yet serve is reported owed, not simulated (each other case fails at `d9f4aa11`).
- D2: no write of an in-repository ledger store lands in the primary checkout (`PM-WATCH-FS-4`'s guard, the matched control being the pre-switch layout); the lock order holds.
- D3: a stray path refuses a landing; two epics share one pull request; a repeat reuses it.
- D4: a landing is stamped only from the observed state; a failed one is held and not repeated on the same head, also across a restart through the landing-state store; the resync keeps post-snapshot writes.
- **No claim that outruns the evidence:** the git and CI operations are tested against the contract's doubles or the real repository fixture, and a behaviour that only the provider shows is listed as an assumption; a Done-when met by form is reported as such.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone), `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-core -am` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready; Leftover of the PLAN-CL-91 landing (analysis of the merge 4f0358488, majors M1 to M3). ADRs core-store/113 and 114 cite as the authority for 'absence of a fact is indeterminate, never ok' an ADR that says it: core-store/019 is the enrolment schema and does not, so the citation is replaced by the repository-qualified ADR that does or by the principle in the ADR's own words. No document says that a write can report not_running or that not_running never withholds delivery: MailboxDelivery.java:45 and :378-381, core-store.adoc:2486 and 08-epic-coordination.adoc:353 are corrected to the code, in which a readable status reports running, an absent or unreadable status is refused target_undeliverable, and only liveness(planId) answers not_running or indeterminate. The reconciliation of landings is described the way the code behaves: LandingDelivery.reconcile refuses and names the plan when a line of the store cannot be attributed (Traceability.adoc:1835 says it skips, and the display name of corruptStoreSkipsAndNamesThePlan says skipped while the test asserts the IllegalStateException), or reconcile skips that plan and reports it as the Done-when of PLAN-CL-91 asked, shown by a test that fails at 4f0358488; which of the two is the operator's decision at the outline.

## Standing Constraints

- **Out of scope:** the landing store, the linkage, the mailbox and the anchor (`PLAN-CL-81`); the epic's archive move and its terminal (`PLAN-CL-09`, which waits for this plan's landed end); the reconciliation of rows (`PLAN-CL-12`); the project release (`PLAN-CL-13`), which runs no epic landing and performs no short landing: it waits for a short landing through `PLAN-CL-82`'s in-flight landing-state port and never reads `LandingOutcome` (grilling pass 5, B-13); the merge dispatch and its refusal routing (`PLAN-CL-55`); the operation contracts themselves (`PLAN-PV-01` to `PLAN-PV-04`).
- **Owed outside:** the unit text of `epic.commit-ledger`, `epic.landing` and `epic.next-work`'s `ledger_unlanded` branch, the registration of the primitives, `pm-operator epic-worktree adopt` and `teardown` and their routes, the rendering of the hold and of `primary_checkout_behind`, and the assembly's choice of the worktree location: `plan-marshall/plan-marshall-mcp` and `plan-marshall/pm-mcp-clients`; the CLI variant of the worktree and fetch operations: `plan-marshall/plan-marshall-mcp`.
- **Operator decisions still owed (R07):** none. The read of "unpushed changes under `.marshall/epics/**`" is a path-limited log of unpushed commits that `PLAN-PV-09` adds to the git contract (Operator decision (2026-12-11, grilling G3)); the guard's unpushed half is tested against its port and the adapter is reported.
- Orchestrator (2026-12-11, grilling pass 2): this plan is emitted without `PLAN-PV-09`; the stranded-change guard's unpushed half calls a port declared here and is tested with EasyMock (wait policy H1, edge policy G4); the real read is wired once `PLAN-PV-09` lands.
- Orchestrator (2026-12-11, grilling pass 3, B-9, ~70 %): the guard's uncommitted half reads `git status` through a port declared here in `pm-core` (EasyMock-tested), like the `PLAN-PV-09` half; its adapter is reported owed until `PLAN-PV-01` lands, and `PLAN-PV-01` does not hold the emit.
- Orchestrator (2026-12-11, grilling pass 3, B-2, ~70 %): `PLAN-CL-13` waits for a short landing through `PLAN-CL-82`'s in-flight landing-state port and never reads `LandingOutcome`; it performs no landing (corrected by grilling pass 5, B-13, after pass 4, B-11).
- Orchestrator (2026-12-11, grilling pass 5, B-2, ~75 %): deliverable 3's `ledger_unlanded` is the predicate of that outcome of `epic.next-work`, handed to `PLAN-CL-08`'s `EpicNextWork` as a value; no edge.
- Operator (2026-12-11, grilling pass 3, I13): `PLAN-CL-06` is an edge of this plan: deliverable 2's test writes through the inbox and register stores, which `PLAN-CL-06` builds.
- Orchestrator (2026-12-11, grilling pass 4, B-9, ~80 %): `PLAN-CL-12` is no consumer of `LandingOutcome`; the consumer list names `PLAN-CL-09`, `PLAN-CL-13` (through `PLAN-CL-82`'s port) and `PLAN-CL-82`.
- Orchestrator (2026-12-11, grilling pass 4, B-16, ~80 %): the snapshot's changed-path list is an input whose adapter is owed to `PLAN-PV-09` deliverable 2, not `PLAN-PV-01`; `DiffSummary` is dropped.
- Orchestrator (2026-12-11, grilling pass 4, B-17, ~70 %): the landing state that must survive a restart (head tried, outcome and cause, open pull request) is a record with codec, schema, parity test and store in `pm-core` `core.store`, built in deliverable 4 (format version 1).
- Orchestrator (2026-12-11, grilling pass 4, B-18, ~75 %): R15 applies; this plan creates `pm-workflow/doc/developer/workflow-land.adoc` with the package `workflow.land` (`PLAN-CL-82` extends it); `EpicWorktree` is documented in `provider-git-primitive.adoc` with its ADR in `provider-git-primitive/`.
- Orchestrator (2026-12-11, grilling pass 4, G-8, ~75 %): `PLAN-CL-82` reuses this plan's `EpicLandingPort` for the pull-request open and the merge dispatch of the short landings; the port's shape serves both callers.
- Orchestrator (2026-12-11, grilling pass 4, G-10, ~90 %): `pm-workflow/src/main/java/de/planmarshall/workflow/land/package-info.java` is this plan's; `PLAN-CL-82` reads it.
- Orchestrator (2026-12-11, grilling pass 4, G-15, ~75 %): `PLAN-CL-61` takes its epic ledger directory from `EpicLedgerResolver`, which serves it unchanged.
- Operator (2026-12-11, grilling pass 2, H30): deliverable 2 creates the ledger directory `.marshall/epics/<epic_id>/` inside the worktree; this plan owns the rule that no ledger write lands in the primary checkout.
- **ADR rule:** the next free number of each ADR directory at outline time and again before finalize (R11); never assume a number.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin; no `pom.xml` edit. Shipped `.schema.json` and `.properties` files stay byte-stable. No `catch` of `Exception` or `RuntimeException` in production code. Sonar issues are fixed in a pushed commit or dismissed with a stated reason through `plan-marshall:workflow-integration-sonar:sonar_rest transition`.

- Carry note (2026-12-11): the landed `EpicHeaderStore.create` needs the ledger directory to exist (no parent creation); deliverable 2's resolver creates it inside the worktree (H30). A crash leaves an untracked `epic.json.tmp.<uuid>` in the git-tracked ledger worktree: the landing job stages by name, never `git add -A`. (predecessor landing analysis, 2026-12-11, `.plan/archived-orchestrators/pm-mcp-core-m2-m4-v2/landings/PLAN-V2-03.md`).

## Claim Labels

Read at `d9f4aa11` (`820d9a5c` plus #847, which touches only the epic-header files of `core.store`).

- OBSERVED: the pieces that exist: the epic staging set (`StagingSets.java:47,114`), the ledger commit message (`GitResolveMessagePrimitive.java:229`), the lock key and level (`LockKey.java:119`, `LockLevel.java`: `EPIC` before `EPICS_WORKTREE`), the recognition of the worktree key `_epics` (`ProjectResolution.java:37`, `ProjectResolver.java:213`), and the git contract's `worktreeAdd`, `worktreeList`, `worktreeRemove`, `fetch`, `push` and `commit` (`GitOperations.java:54-130`).
- OBSERVED: no class creates, adopts or guards the worktree; no source under `pm-*/src/main` names `ledger_changes_stranded`, `landing_failed`, `ledger_unlanded` or `primary_checkout_behind`; the epic stores take a ledger directory and say its resolution is the consumer's (`EpicHeaderStore.java:24-26`, ADR `core-store/095`).
- OBSERVED: `GitOperations` has no status read, merge base or diff (`GitOperations.java`, method list); `PLAN-PV-01` adds the first two, `PLAN-PV-09` the diff hunks and the path-limited log of unpushed commits.
- OBSERVED: the specification states every rule used above (`filesystem-layout/01-repository-workspace.adoc:90-102`, `model-work/08-epic-coordination.adoc:361-374`, `state-catalogue/06-setup-epic-other.adoc` (the epic landing states).
- Settled (pass 4, B-16): the snapshot's changed paths (the epic branch against the default branch) are an input of deliverable 3 through its port; the adapter is owed to `PLAN-PV-09` deliverable 2 (the per-file diff), non-holding, and is reported owed until it lands. `DiffSummary` and `CommitSite.diffSummary` are not used.
- HYPOTHESIS: "required CI checks only" is the requiredness a `ci.checks` result or `ci.pr-observe` carries (`PLAN-PV-04`); verify first, and if it is not a member of either, deliverable 3 takes the required set as an input.
- HYPOTHESIS: `PLAN-CL-55`'s `merge.dispatch` may not have landed when this plan runs; deliverable 3 calls it only through a port this plan declares (EasyMock in the tests; the caller wires the real dispatch). Verify first and say which type deliverable 3 calls.

## Expected Surface

- `pm-providers/pm-provider-git/src/main/java/de/planmarshall/provider/git/primitive/EpicWorktree.java` (new; names at the outline)
- `pm-providers/pm-provider-git/src/test/java/de/planmarshall/provider/git/primitive/EpicWorktreeTest.java` (new)
- `pm-providers/pm-provider-git/src/main/java/de/planmarshall/provider/git/primitive/StagingSets.java`
- `pm-core/src/main/java/de/planmarshall/core/store/EpicLedgerResolver.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/store/LedgerPaths.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/spi/EpicLandingPort.java` (new; the ports of the landing observations, names at the outline)
- `pm-core/src/main/java/de/planmarshall/core/spi/` the two read ports of the stranded-change guard, the uncommitted status and the unpushed log (new; names at the outline; B-9)
- `pm-core/src/test/java/de/planmarshall/core/store/EpicLedgerResolverTest.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/store/LedgerPathsTest.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/store/EpicLedgerWriteLocationTest.java` (new; the guard of `PM-WATCH-FS-4`)
- `pm-core/src/main/java/de/planmarshall/core/store/` the landing-state record, its codec and its store (new; names at the outline; B-17)
- `pm-core/src/main/resources/de/planmarshall/core/store/` the landing-state record's schema (new; name at the outline; B-17)
- `pm-core/src/test/java/de/planmarshall/core/store/` the landing-state store test and schema-parity test (new; names at the outline; B-17)
- `pm-workflow/src/main/java/de/planmarshall/workflow/epic/EpicLandingSnapshot.java` (new)
- `pm-workflow/src/main/java/de/planmarshall/workflow/epic/EpicLandingPlan.java` (new)
- `pm-workflow/src/main/java/de/planmarshall/workflow/land/LandingOutcome.java` (new)
- `pm-workflow/src/main/java/de/planmarshall/workflow/land/package-info.java` (new; this plan's, read only for `PLAN-CL-82`, G-10)
- `pm-workflow/src/main/java/de/planmarshall/workflow/epic/EpicBranchResync.java` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/epic/EpicLandingSnapshotTest.java` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/epic/EpicLandingPlanTest.java` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/land/LandingOutcomeTest.java` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/epic/EpicBranchResyncTest.java` (new)
- `pm-workflow/src/main/java/de/planmarshall/workflow/epic/package-info.java`
- `pm-workflow/doc/developer/workflow-epic.adoc`
- `pm-workflow/doc/developer/workflow-land.adoc` (new; extended by `PLAN-CL-82`, B-18)
- `pm-providers/pm-provider-git/doc/developer/provider-git-primitive.adoc` (B-18)
- `pm-core/doc/developer/core-store.adoc`
- `pm-workflow/doc/adr/workflow-land/NNN-a-landing-is-stamped-from-the-observed-pull-request.adoc` (new; the directory is new, number at outline, R11)
- `pm-providers/pm-provider-git/doc/adr/provider-git-primitive/NNN-the-shared-epic-worktree-is-ensured-and-never-removed-by-an-operation.adoc` (new; number at outline, R11)
- `doc/specification/filesystem-layout/01-repository-workspace.adoc`
- `doc/specification/model-work/08-epic-coordination.adoc`
- `doc/implementation-watch/filesystem-layout.adoc`
- `doc/plans/epic-ledger-records.adoc`
- `doc/plans/README.adoc` [append]
- `doc/Traceability.adoc` [append]

Not surface (R19): `pom.xml`, `EpicHeaderStore` and the other ledger stores (read; their directory comes from the resolver), the landing store (`PLAN-CL-81`), `GitOperations` (a read it lacks is `PLAN-PV-01`'s).

- OBSERVED: `pm-core/doc/adr/core-store/113-a-repeated-message-id-is-a-fault-of-the-log.adoc`
- OBSERVED: `pm-core/doc/adr/core-store/114-a-mailbox-refuses-an-unreadable-target-status.adoc`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/MailboxDelivery.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/store/LandingDeliveryTest.java` [append]

## Dependencies and Sequencing

- Depends on: PLAN-CL-05, PLAN-CL-06
- Edge policy (Operator decision (2026-12-11, grilling G4)): `PLAN-CL-55`'s merge dispatch is consumed through a port declared here, with no hard edge; without it the chain CL-84 → CL-55 would hold `PLAN-CL-82` and through it `PLAN-CL-60`, `-61`, `-66` and `-13` behind the providers epic's CI operations.
- Waits outside this epic: `PLAN-PV-01` (status and merge base the guard reads) is no emit hold: deliverable 1's uncommitted half calls `git status` through a port declared here, tested with EasyMock, the adapter reported owed until it lands (B-9); `PLAN-PV-09` (the per-file diff of its deliverable 2, which serves the snapshot's path list, and the path-limited log of unpushed commits under `.marshall/epics/**`) is no emit hold: deliverable 3's snapshot takes the path list as an input and deliverable 1's stranded-change guard calls the log through its port, both tested with EasyMock (Orchestrator (2026-12-11, grilling pass 2); pass 4, B-16); `PLAN-PV-09`'s Consumers line naming this plan for its deliverable 2 was applied in the sibling spec on 2026-12-11 (grilling pass 5, B-13); `PLAN-PV-02` to `PLAN-PV-04` (`ci.pr-observe`, `ci.merge`, `ci.enqueue`, `ci.pr-create`, `ci.pr-find`, `ci.checks`) for the real operations behind the ports of deliverables 3 and 4. Neither blocks the pure logic, which is tested against the ports; the worktree of deliverable 1 builds on the existing operations.
- Sequencing: `PLAN-CL-06`'s inbox and register stores exist before deliverable 2's write-location test runs (I13).
- Overlaps: `workflow-epic.adoc`, `core-store.adoc`, `doc/Traceability.adoc` and `doc/plans/epic-ledger-records.adoc` are shared with `PLAN-CL-81` and the epic-engine plans; `workflow-land.adoc` and `workflow/land/package-info.java` are created here and extended or read by `PLAN-CL-82` (G-10, B-18); `StagingSets.java` is read by `PLAN-CL-53` (commit boundary) and edited here only to share `LedgerPaths`. Consumers of the outcome type: `PLAN-CL-09` (the archive's landed end) through a port of its own with no hard edge (edge policy, Operator decision (2026-12-11, grilling G4)); `PLAN-CL-13` only through `PLAN-CL-82`'s in-flight landing-state port (it waits for a short landing and performs none, B-2, B-11); `PLAN-CL-82` (the short landings) builds on this plan for `LandingOutcome` and reuses `EpicLandingPort` for the pull-request open and the merge dispatch (G-8). Consumers of `EpicLedgerResolver`: `PLAN-CL-81` (the two ledger roots, through its caller), `PLAN-CL-09` (the ledger and archived directory of the archive move, through a port, B-6), `PLAN-CL-61` (the ledger directory of its epic copy, G-15) and the assembly's fill of `PLAN-CL-08`'s epic-told port (B-2). `PLAN-CL-08`'s `EpicNextWork` takes deliverable 3's `ledger_unlanded` as a value (grilling pass 5, B-2).

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-84-epic-worktree-and-landing-job.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
