# Landing Analysis: PLAN-KIT-20 — A registered item is refused when it is no longer what was checked

epic: pm-mcp-core-kit
workstream: WS-08
pr: #1374, merged 2027-01-01 through the merge queue as `f0d884d3f508c65ed8d0683ab5189f1315ea4f6b`

Analyzed 2027-01-01 at `4d3f4aab5`; `runtime/kit`, `runtime/upstream` and `InstallationDigest` are unchanged between the two. Paths: `K`, `U` and `J` are `pm-runtime/src/main/java/de/planmarshall/runtime/{kit,upstream,job}`.

## Deliverable Fidelity vs Spec

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 one write of `refused`, one way back | shipped-as-specified; the branch that reads again has no test that can fail (F7) | `K/KitRegistryStore.java:241-279`; `K/KitIntake.java:281`; `KitRegistryStoreTest`, `KitIntakeReAddTest`; ADR `runtime-kit/020` |
| D2 the read of a registered skill | shipped-as-specified but for one case (F4) | `K/KitSkillRead.java:101-170`; the marker of an intake in `K/KitIntakeRecorder.java`; `KitSkillReadTest`, `KitIntakeMarkerTest`; ADR `runtime-kit/021` settles (a) to (d) |
| D3 the tools of a server compared | shipped-as-specified | `K/KitToolComparison.java:87-158`; `KitToolComparisonTest`; `AuditEvent` factory, no schema change; owed row with caller and end of the calls |
| D4 the program verified before a start | shipped-as-specified; the specified rule has a fault (F1) | `J/InstallationDigest.java`; `U/UpstreamServerLauncher.java:329,370-515`; `K/KitProgramRefusal.java`; `UpstreamProgramPinTest` holds every fixture and control; ADR `runtime-job/048`, `runtime-kit/023` |
| D5 `kit_refused` | shipped-as-specified | `K/KitNeedsOperator.java`; `NeedsOperatorSource`; `KitNeedsOperatorTest`, `NeedsOperatorTest`; ADR `core-service/004` |
| D6 two leftovers of PLAN-KIT-15 | partly: (b) done, (a) for an instance alone (F3) | `U/UpstreamServerInstance.java:547-549`; `pm-runtime/README.adoc` |

## Three-Layer Analysis

Read by one read-only leaf, by reading only: no build, no test run, no write. The orchestrator re-read F1 to F12 and the two rule deviations at their lines.

- **Dispatch:** one read-only leaf for this landing — reason: every analyze of merged code is read by its own leaf (R21, operator).
- **Verdict:** layer 1 finding F1 (major), F2, F9, F10; layer 2 findings F3, F7, F8, F11, F12; layer 3 findings F4, F5, F6. No blocker.
- **Reach:** nothing here or in `plan-marshall-mcp` calls these types yet, so every finding is latent until the assembly wires them.
- **Found sound:** the lock order; no lost update of the registry; a marker left by a crash suppresses no refusal; no audit record is lost by a crash, doubled or wrongly promoted (but see F5 for its delivery); `argv[0]` and the containment in the prefix; the comparison of JSON values.

### Findings

| Finding | File:line | Triggering input | Effect | Severity |
|---------|-----------|------------------|--------|----------|
| F1 | `U/UpstreamServerLauncher.java:486-497`, `K/KitProgramRefusal.java:41-52` | `argv` `[/opt/x/bin/server, stdio]` and a file named `stdio` in the project root or the worktree, from the repository or written by a worker | the start is refused as specified, and with it the item is `refused` on the whole machine, for every project; adding it again helps only until the next start there. The rule of the spec (operator, 2026-12-29) did not see that a relative element depends on the worktree | major, in the specification |
| F2 | `U/UpstreamServerLauncher.java:488-495` | `--require=/x/hook.js`, `-javaagent:/x.jar`, `node /outside/dir` | no whole element names a file, so the start goes on and that code can be replaced unseen. As specified | minor |
| F3 | `U/UpstreamServerRegistry.java:482-490,686-694` | a pending start or the leader of a failed end, alive 5 s after `SIGKILL` | `killPending` ignores the answer of `endUnended` and names it as terminated; nothing is logged. The landing says D6 is met | minor, false claim |
| F4 | `K/KitSkillRead.java:113-125` | `skills/<id>` replaced by a file or by a dangling link | the read is refused as `file_unreadable`, but the item stays `active` and offered; the spec counts a missing directory as changed | minor |
| F5 | `K/KitToolComparison.java:105,114` | the audit sink refuses the record of a refusal and no later comparison comes | the record stays owed: `deliverOwedAudit` is package-private and has this one caller | minor |
| F6 | `K/KitIntakeRecorder.java:353-371,455-470` | a refusal of another item between the entry and the replacement of a confirmation | the revision has moved, `replace` and the take-back both conflict, and the item stays recorded half done (`take_back_failed`). Before this plan nothing wrote the registry by itself | minor |
| F7 | `K/KitRegistryStore.java:253-258` | the `catch` of `SettingsConflict` taken out | every test stays green: each changes the registry before the first check | minor, test that cannot fail |
| F8 | `doc/plans/owed-outside.adoc`; ADR `runtime-kit/023:34` | an assembly that builds the launcher without `KitProgramRefusal` (the older constructors take `UpstreamProgramRefusal.NONE`) | the start is refused and the item never marked; the ADR says "owed outside", and no row names it | minor |
| F9 | `U/UpstreamServerLauncher.java:438`, `08-catalogue-records.adoc:200` | a program whose real path lies deeper or beside its dependencies (an npm install below a project's `node_modules`) | the pin covers less than "the dependencies lie below its prefix" says. The read set of the server is the same prefix, so under enforcement such a server cannot read them either | info |
| F10 | `J/InstallationDigest.java:259,271` | a link replaced by a file whose content is the link's target text | the same digest; the format is the specification's | info |
| F11 | `store-schemas/12-machine-stores.adoc:151` | — | the sentence still says that only a read writes `refused` | info |
| F12 | `UpstreamProgramPinTest.java:227-250` | the rule for the home directories taken out of the launcher | the three cases stay green, because their pins are random; `InstallationDigestTest` does cover the rule | info |

**Not shown by reading:** the "seen failing" claims, coverage, the builds; macOS paths without regard to case against the list of shared prefixes; file names the JVM cannot decode; whether `/api/v1/kit/items/<id>` is an address of the local API.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| AGENTS.md § Code Standards | no `@Nullable` return | deviates | `pathOf`, `U/UpstreamServerLauncher.java:499` |
| ADR `doc/adr/035` | each kept generic `catch` is in the table | deviates | `K/KitDocumentFile.java:157,185` are new and not listed; the test only notices a listed line that moves |
| AGENTS.md § Testing, Logging, Dependency Rules; ADR `026` | messages, doubles, log records, modules | conforms | no new hand-written double: `AuditSinkDoubles.refusing` is EasyMock, `KitIntakeMarkerProcess` a process of its own |

## Metrics and Anomalies

- `inbox landing-check`: `complete: false`, missing `total_tokens` and `plugin_version` only; ignored by the standing rule of 2026-12-21.
- 67 files, over 4,700 new lines for six deliverables; one optional reviewer refused the pull request for its size. Seven rounds of fixes after the first review, most of them in the audit intent and the marker of an intake.
- The lane's self-review closed "clear" with D6 half done and F8 open.

## Routing and Merge Behavior

- Review gate re-read 2027-01-01: 0 unresolved threads, 3 body findings, equal to the landing. It says `body_findings_undisposed`, because it reads dispositions only from its arguments; the handled count of 3 was not verified again.
- Sonar re-read for pull request 1374: 0 open issues, quality gate `OK`, new coverage 83.8 %.
- Halt-answer provenance: one halt, answered in free text ("main is fixed now, continue"), by the landing's own words the operator.

## Reconciliation Actions

- [x] row `status` → `shipped`; `pr`, `landing`, `plan_marshall_plan_id` stamped
- [x] PLAN-KIT-16, 21, 22, 23 and 24 re-grounded at `4d3f4aab5` (cleanup of the same day)
- [x] `epic.md`, WS-08, resume anchor and `queue-view.md` updated
- [x] inbox message archived, then `archive-plan` for the pair

## Follow-Ups

Routing applied: the operator's leftovers rule (a staged plan at a similar place, at most six deliverables) and severity threshold (majors, false claims, tests that cannot fail).

- F1, F3, F8 and F12: PLAN-KIT-22 deliverable 6, which works in the launcher. F1 was answered by the operator on 2027-01-01: only that start is refused, the item is not marked.
- F4 and F7: PLAN-KIT-23 deliverable 5, which works in `runtime.kit`.
- F6: PLAN-KIT-24 deliverable 4, because the unattended update makes it likely. F11: PLAN-KIT-24 deliverable 5, which corrects the same sentence.
- F2, F5, F9, F10 and the two deviations stay in this record; F2 and F5 are a watch in `epic.md`.
