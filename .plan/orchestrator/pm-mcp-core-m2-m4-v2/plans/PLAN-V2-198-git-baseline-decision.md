# PLAN-V2-198: The git-metadata baseline survives a restart and follows a legitimate git job: the operator's choice, its ADR, and the chosen implementation

epic: pm-mcp-core-m2-m4-v2
workstream: WS-06
origin: PLAN-V2-162 (#567) landing revision 25, section 9: item 41(a)
lane: runbook
> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. SELF-SUFFICIENT together with the standing rules.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-m2-m4-v2/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with their revision (`r7`; R21 binds the orchestrator's analysis and not this plan), and repeat the revision and the rule ids in your landing message.

Rules that apply to this plan: R05, R06, R10, R11, R13, R14, R19, R20 (the drafter's candidates, confirmed by the orchestrator against the rules file at staging; an id the lane finds not applicable it says so).

## Objective

`GitMetadataGuard` keeps the baseline in an in-memory `ConcurrentHashMap`.
- After a restart `verify` answers `Unchanged` with no baseline, and the next worker spawn baselines the tree as it is. Ending a worker does not revert what it wrote, so there is a window of undetected change.
- The baseline is only taken (`putIfAbsent`) or replaced by the operator (`rebaseline`). A legitimate server `git worktree add` or `push -u` after the first spawn changes the digested config, so the next `git` job is refused until the operator rebaselines.

This plan puts the choice to the operator, records it in an ADR first, and then implements exactly that choice with tests.

## Deliverables

1. **The decision (ASK-AT-REFINE, R07; the plan does not pick silently).** The outline asks one question with three options, the evidence below and the recommendation. The answer is recorded in a new ADR before any code.
   - **(1) Persist the baseline outside the process.** ADR 019 option C: a file below the project's store. Closes the restart window. It adds a layout entry, a schema, a codec and a parity test, and it must say what a torn or foreign file means.
   - **(2) Advance the baseline after a `git` job whose pre-check read `Unchanged`** (Q2-A, not built). Closes the false refusal. Hazard: ADR 019 keeps the baseline fixed so that a concurrent worker's write is not re-blessed. The advance must therefore be limited to the parts the job's own argv can change.
   - **(3) Refuse `git` jobs after a restart until the first record.** Closes the window by refusing. It adds a state and a refusal reason.
   - Evidence: options 1 and 3 address the restart window, and option 2 addresses the false refusal, so they are not alternatives for the same problem. The question must allow a combination (restart window: 1 or 3; legitimate change: 2 or keep the operator's `rebaseline`).
   - Recommendation: option 1 for the restart window (about 60 % sure) and keep `rebaseline` for the legitimate change unless the operator wants option 2.
   - Skills: pm-documents:ref-asciidoc
   - Persona: documenter
2. **The implementation of the answer, test first.** Controls per option (the chosen ones only):
   - (1): a second guard over the same store reads the tampered tree as `Changed`. The first spawn of a never-recorded project takes the baseline. A torn file, a foreign file or a version mismatch is refused fail-closed. `rebaseline` replaces the stored baseline. Also test two projects, and a store that cannot be written.
   - (2): a `git worktree add` and a `push -u` through the server advance the baseline. A worker's write between the pre-check and the post-check is NOT advanced (negative control). An `Unchanged` pre-check is the only trigger.
   - (3): the first `git` job after a restart is refused with its reason until the first record. A job after the record is admitted. A project without git is not refused.
   - Production change in `GitMetadataGuard`, its callers in `SubprocessJobRunner` (`record`, `verify`, the pre-check) and, for (1), a new store type with its schema (R10, R13: new format starts at version 1).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **Documents.** Guide `runtime-job.adoc` and `doc/plans/job-confinement-and-environment.adoc`, the confinement specification section on git metadata, PM-WATCH-JOB-48, Traceability, and an amended-by note in ADR `runtime-job/019` pointing at the new ADR.
   - Skills: pm-documents:ref-asciidoc
   - Persona: documenter

4. **The git-metadata points the PLAN-V2-162 landing analysis left (`history.md#PLAN-V2-162` L2-3, L2-4, L3-4).** (a) `GitMetadataDigest.java:100-110` fails closed on every skipped worktree record; a linked worktree whose directory was removed before `git worktree prune` (`GitMetadataPaths.java:169`, `TARGET_MISSING`) makes the digest `unreadable`, no baseline is taken and every git job is refused `git_metadata_changed` until the operator rebaselines. The product creates and removes item worktrees, so the outline decides with the option of deliverable 1 whether a stale record is "unreadable" (fail closed) or "target missing" (a recorded, tolerated state); the fail-closed intent of 41(b) stays for a record that cannot be read. Test first, with the matched control. (b) `SubprocessJobRunner.java:1082-1129` records the worker's `git_metadata` as `UNENFORCED` unless the composition sent a read-only path; `runtime-job.adoc` still says "no code path raises it to enforced except the copy of a report's value": make the statement and the code agree (a git-less project or a symlinked `.git` must not record `unenforced` whatever the launcher reports, or the guide says so). (c) `PM_RUNTIME-153`: its Javadoc says the record names the counts and never the paths, while the template logs the project root as its first argument (`JobConfinementComposer`); make them agree, and assert the record by its constant with `LogAsserts` (`JobConfinementComposerTest.java:281` uses a substring).
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
5. The closeout of the PLAN-V2-149 landing: the proxy tests that cannot fail on a wrong class, the two schema rules no parity test reads, and the package-file sentence that claims Task 8 (tests and one document; no production change)
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:**
- Deliverable 1 is answered and recorded before any code. Deliverables 2 and 3 are done for that answer only.
- Each new behaviour test fails at the post-#567 head of main with a failing run id. At 3ba79c4f the restart window is OBSERVED in the code (the guard's `baselines` map), so the window test is claimable as "fails at 3ba79c4f" once it exists.
- The existing guard and job tests keep their count per class and stay green.
- Build: `verify -Ppre-commit`, `verify` of `pm-runtime` (and `pm-core` for option 1), `verify -Pcoverage`, `verify -Pintegration-tests -pl pm-runtime -am` (and `-pl pm-core -am` for option 1). Use per-module runs with log ids if a full run exceeds the host's bound.
- Sonar: the open-finding read at the head is `0` or each key is selected for dismissal by the operator (`unknown` for a failed read, never `0`); Re-read first at the head of main (the analysis read 69595c5c5, #765, and re-read the points below at their lines; drop what a merge since then settled). (a) WorkerEgressProxyAddressTest: each embedded-IPv4 class has a matched public control and a refused vector whose result differs if the extraction is wrong: IPv4-compatible ::/96 (WorkerEgressProxy.java:507-509, no vector today), NAT64 /96 and 64:ff9b:1::/48, 6to4, Teredo with a client whose inverted and uninverted readings fall on different sides of public (today the vector reads 245.255.255.254 uninverted and is refused all the same), IPv6 multicast ff00::/8 (:478), and the CIDR edges 172.15/172.16/172.31/172.32, 100.63/100.64/100.127/100.128, 169.253/169.254. A profile that lists a private IPv4 literal and an IPv6 literal endpoint is refused address_not_public with the connector never called (checkAddress :301-303 has no non-public literal cell). The released connector (DIRECT_CONNECTOR, :74-75, reached through the four-argument start) is handed the checked address, proven with an InetAddress built by getByAddress(name, bytes) whose name differs from its bytes, so a second resolution by name would show. An answer that holds a public and a private address, in either order, refuses (the two-answer test today is two calls, not two addresses). Each cell has a failing run or a scratch mutation reported by its own log id (R10, no shared id): delete the invert at :496; drop the :507-509 branch; make the literal check unconditional; use address.getHostName() at :75; check only the first address. The runtime-job.adoc test entry ('every non-public class with its matched public control') stays only as far as these cells make it true. (b) JobRecordSchemaParityTest and LaunchReportSchemaParityTest read the two ABI rules (minimum 3 for confined, const 2 for partial(abi=2); job-record.schema.json:199-200, launch-report.schema.json:20-21) from each schema file and compare them with the code's rule, and the launch report's egress enum is compared with the set the code holds, not with a test literal; changing the schema to minimum 2 leaves no parity test green (scratch mutation, log id). (c) doc/plans/job-confinement-and-environment.adoc, Remaining, first bullet, says what PLAN-V2-149 delivered (Task 1 in its abi=2 form, the proxy, the record members, the self-check port with no caller) and names Task 8 and the CLI git identity as open, since 'staged and delivered as PLAN-V2-149' is false for both. The defect of the landing (colon-containing request text goes through InetAddress.getByName before admission, WorkerEgressProxy.java:562-574 and :258-263) is NOT this deliverable's: it is Deliverable 6 (operator's word, 2026-12-06; delivered to the running lane's mailbox because the plan had started; the text is in `inbox/to/rb-v2-198-git-baseline-decision/orchestrator-001.md`). No production behaviour changes in (a), (b) and (c).

## Standing Constraints

- Read every cited line at the head first; name the commit of anything a merge settled. The plan starts after PR #567 merged, so claims on the branch are HYPOTHESIS.
- Do not pick an option before the operator answers. Do not widen the answer.
- No new dependency. No more than 100 files per PR. Pre-1.0: no shim, no migration of the in-memory form.
- A stored baseline never holds file contents, only the digest parts the guard already names.
- CLAUDE.md test and logging rules apply (a new `LogRecord` is a constant in `RuntimeLogMessages`, asserted with `LogAsserts`, with the next free id of its level). Each new test fails on the code it guards.
- Sonar dismissal only on the operator's selection, through `sonar_rest transition`; the lane never records one of its own.

## Claim Labels

- OBSERVED: `GitMetadataGuard` stores baselines in `ConcurrentHashMap<Path, SortedMap<String, String>>`. `record` uses `putIfAbsent`, `rebaseline` uses `put`, and `verify` answers `Unchanged` when no baseline exists. Read at 3ba79c4f.
  - verdict: corroborated | checked_at: 69595c5c5d90de427e32debd848027cc1c7dc16e | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: n/a | evidence: GitMetadataGuard.java (pm-runtime/.../job/) untouched since 4e0ee0cfb; ConcurrentHashMap :41, putIfAbsent :73, put :105, Unchanged :90-91
- OBSERVED: Callers in `SubprocessJobRunner` at `:589` (verify before a git job), `:1116` (record at spawn) and `:1763` (verify after the fate), and the default at `:405`. (re-scoped at 69595c5c5)
  - verdict: contradicted | checked_at: 69595c5c5d90de427e32debd848027cc1c7dc16e | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: yes | evidence: #765 inserted 3 lines at SubprocessJobRunner.java:1186-1188: callers now :589 verify (before git job), :1116 record (spawn), :1763 verify after the fate (was :1760), default :405
- OBSERVED: ADR `runtime-job/019` at main names option C (a file below the project's store) and says "the guard's interface is the seam: a later plan changes only its storage"; since #567 it says that ending the worker does not revert what it wrote (:52-53, :67), and no longer says "accepted because the recovery ends such a worker". (re-scoped at 4e0ee0cfb)
  - verdict: contradicted | checked_at: 69595c5c5d90de427e32debd848027cc1c7dc16e | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: yes | evidence: text already re-scoped at 4e0ee0cfb and kept; text already rescoped; ADR runtime-job/019 untouched (option C :54-56; not-revert :52-53,:66-68)
- HYPOTHESIS: on the 162 branch the same ADR and the guard Javadoc are reworded to say that ending the worker does not revert its writes. Confirm at `GitMetadataGuard.java` and the ADR once #567 merged.
  - verdict: corroborated | checked_at: 69595c5c5d90de427e32debd848027cc1c7dc16e | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: n/a | evidence: GitMetadataGuard.java:28 Javadoc and ADR 019:52-53,:66-68 untouched
- HYPOTHESIS: option 1 needs a project-store entry (`ProjectStore`), a schema and codec in `pm-core`, and a parity test. Confirm at `pm-core/src/main/java/de/planmarshall/core/store/ProjectStore.java`.
  - verdict: corroborated | checked_at: 69595c5c5d90de427e32debd848027cc1c7dc16e | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: n/a | evidence: ProjectStore.java untouched (enum Directory :49); #765 added only Seccomp to JobRecord/schema/parity test; no baseline codec exists in pm-core
- Verify-first clause: the outline reads `SubprocessJobRunner` callers at the head. A caller added since may change which option is cheap.
  - verdict: unverifiable | checked_at: 69595c5c5d90de427e32debd848027cc1c7dc16e | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: n/a | evidence: process clause; callers at HEAD are SubprocessJobRunner.java:589, :1116, :1763, default :405

## Expected Surface

9 existing files in every case. Option 1 adds about 6 new files (HYPOTHESIS), and the new ADR is 1.

- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/job/GitMetadataGuard.java`, `pm-runtime/src/main/java/de/planmarshall/runtime/job/SubprocessJobRunner.java`, `pm-runtime/src/test/java/de/planmarshall/runtime/job/GitMetadataGuardTest.java`, `pm-runtime/src/test/java/de/planmarshall/runtime/job/GitMetadataJobTest.java`, `pm-runtime/doc/adr/runtime-job/019-git-metadata-digest-and-baseline.adoc`, `pm-runtime/doc/developer/runtime-job.adoc`, `doc/plans/job-confinement-and-environment.adoc`, `doc/specification/job-runtime/02-confinement-and-environment.adoc`, `doc/implementation-watch/job-runtime.adoc`
- HYPOTHESIS (option 1 only): `pm-core/src/main/java/de/planmarshall/core/store/ProjectStore.java`, `doc/specification/store-schemas.adoc`, a new baseline codec and schema in `pm-core/src/main/java/de/planmarshall/core/store/`, and their tests under `pm-core/src/test/java/de/planmarshall/core/store/`.
- HYPOTHESIS: a new ADR in `pm-runtime/doc/adr/runtime-job/`, numbered as the next free number of that directory at the head of main when the outline is written.
- OBSERVED (folded from the PLAN-V2-162 landing, `90505ad2`): `pm-runtime/src/main/java/de/planmarshall/runtime/job/GitMetadataDigest.java`, `pm-runtime/src/main/java/de/planmarshall/runtime/job/GitMetadataPaths.java`, `pm-runtime/src/main/java/de/planmarshall/runtime/job/JobConfinementComposer.java`, `pm-runtime/src/main/java/de/planmarshall/runtime/log/RuntimeLogMessages.java`, `pm-runtime/src/test/java/de/planmarshall/runtime/job/JobConfinementComposerTest.java`, `pm-runtime/src/test/java/de/planmarshall/runtime/job/GitMetadataJobTest.java`, `pm-runtime/doc/developer/runtime-job.adoc`, `doc/log-messages/pm-runtime.adoc`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/job/WorkerEgressProxyAddressTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/job/WorkerEgressProxyTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/store/JobRecordSchemaParityTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/job/LaunchReportSchemaParityTest.java`

## Dependencies and Sequencing

- Depends on: PLAN-V2-201
- Dependency notes (the previous wording of the bullet above, moved here because the bullet is machine-read): PR #567 merged. This plan starts after it.
- Overlaps with: PLAN-V2-193 (`JobConfinementComposer`, `SubprocessJobRunner`) on `SubprocessJobRunner`. Sequence after it or rebase over it; the gate decides.
- Adjacent to: PLAN-V2-125 (not touched).

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-m2-m4-v2/plans/PLAN-V2-198-git-baseline-decision.md
```

## Write-Boundary

The plan touches only its own repository source and tests. It creates and edits NO file under `.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message. See `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.

## Re-Ground Record of 2026-11-27 (cleanup, head 115d5987)

Binding, like every earlier record: where a claim above and this record disagree, the record is what is true at the head; the claim bullets are not rewritten. Read by read-only leaves (R21) from the head `origin/main` 115d5987; each contradicted claim is absorbed here (`rescoped: yes`).

- Claim 1: SubprocessJobRunner.java:560 (verify before a git job) and :1047 (gitMetadataGuard.record(job.projectRoot)) hold, but the verify after the fate is at :1691 (gitMetadataGuard.verify(root) ... reportChange WORKER_END), not :1674.
- Claim 2: ADR runtime-job/019 names option C (file below the project's store) and "the guard's interface is the seam: a later plan changes only its storage" (Alternatives), but the phrase "accepted because the recovery ends such a worker" is absent (git grep "accepted because" empty); the ADR was reworded by 90505ad2 (#567): "ending the worker does not revert its writes".

## Re-Ground Record of 2026-11-28 (cleanup, forty-seventh run, at `0a47c6ca`, BINDING over any contradicting older text of this spec)

- **Operator decision of 2026-11-28 ("4", the combination):** the git-metadata baseline is PERSISTED OUTSIDE THE PROCESS (covers the restart window) AND ADVANCED after a git job that reports `Unchanged` (covers the false refusal after a legitimate `worktree add` or `push -u`); options 1 and 2 together. This plan is no longer ask-at-refine for that question. No cited file changed since the last re-ground.

## Re-Ground Record of 2026-11-29 (cleanup, forty-ninth run, at `e3a62554`, BINDING over any contradicting older text of this spec)

Read by read-only leaves (R21) from the head; each contradicted claim is absorbed here (`rescoped: yes`); the claim bullets are not rewritten. Where a claim above and this record disagree, the record is what is true at the head.

- Claim 2: pm-runtime/doc/adr/runtime-job/019-git-metadata-digest-and-baseline.adoc:54-56 names option C (file below the project's store) and 'the guard's interface is the seam'; the quote 'accepted because the recovery ends such a worker' is gone, reworded (:52-53) to 'does not revert'.

## Re-Ground Record of 2026-11-30 (cleanup, fifty-fifth run, at `3fbf2389`, BINDING over any contradicting older text of this spec)

Read by a read-only leaf (R21) from the head; each contradicted claim above is absorbed here (`rescoped: yes`); the claim bullets are not rewritten. Where a claim above and this record disagree, the record is what is true at the head.

- Claim 2: ADR runtime-job/019 at the head still names option C (a file below the project's store) and says the guard's interface is the seam where a later plan changes only its storage (:54-56), but it no longer says accepted because the recovery ends such a worker; #567 (90505ad2) reworded it to: ending the worker does not revert what that worker wrote, so the next spawn baselines whatever the tree then holds (:52-53, :67; Javadoc GitMetadataGuard.java:28-31). The claim 3 hypothesis is therefore already true at main; callers are :563, :1058, :1702.



## Re-Ground Record of 2026-12-04 (cleanup, sixty-fourth run, at `c5f1627a5`, BINDING over any contradicting older text of this spec)

One claim was contradicted by the head and the deliverable does not change: ADR `runtime-job/019:54-56` still names option C and says "the guard's interface is the seam", but the phrase "accepted because the recovery ends such a worker" is gone: `:53` and `:67` now say ending the worker does not revert its writes (reworded by #567). `GitMetadataGuard` now has a withheld set (`:49`): `record` and `verify` return `Changed(unreadable)` for a withheld project. The callers are at `SubprocessJobRunner.java:564`, `:1060` and `:1704`; the constructor default is `:404`.

## Re-ground record (2026-12-05, cleanup, HEAD `4e0ee0cfb`, BINDING over any contradicting older text of this spec)

- Claim 1 corrected: the callers are at `SubprocessJobRunner.java:589` (verify before a git job), `:1116` (record at spawn) and `:1760` (verify after the fate).
- Claim 2 corrected: ADR `runtime-job/019` names option C and the seam sentence, and since #567 says that ending the worker does not revert what it wrote; it no longer says "accepted because the recovery ends such a worker".

## Re-ground record (2026-12-06, cleanup, HEAD `69595c5c5`, BINDING over any contradicting older text of this spec)

Read by a read-only leaf; the verdicts are stamped on the claims. One claim moved: #765 inserted three lines at `SubprocessJobRunner.java:1186-1188`, so the callers of `GitMetadataGuard` are `:589`, `:1116` and `:1763`, the default at `:405` (claim 1 is re-scoped in place). Deliverable 5 (the closeout of the PLAN-V2-149 landing) was appended on the same day; its claims are read at its own lines by the outline.

## Deliverable 6 (operator's word 2026-12-06, handle-open item 1; delivered by mailbox, the plan was running)

The colon-text lookup of the egress proxy (`WorkerEgressProxy.Destination.parse` -> `asLiteral` -> `InetAddress.getByName`, `:570`, before `admit` at `:263`): a text that is no IPv6 literal never reaches a resolver; recording-resolver test, matched control for a valid literal, scratch mutation restoring the call. Surface: `WorkerEgressProxy.java`, `WorkerEgressProxyTest`, `WorkerEgressProxyAddressTest`, `runtime-job.adoc`. The only production change of the closeout. Scope-bloat rationale: six deliverables, D5 and D6 are one landing's closeout over one file family; the outline may cut. PLAN-V2-148 (running) reads the proxy: rebase over its landing. The full text is the mailbox message.
