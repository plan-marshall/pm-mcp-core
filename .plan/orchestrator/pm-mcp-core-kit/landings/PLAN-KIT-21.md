# Landing Analysis: PLAN-KIT-21 — What an update under a remembered consent needs recorded

epic: pm-mcp-core-kit
workstream: WS-08
pr: #1391, merged 2027-01-02 through the merge queue as `54d157c5041b4f5dc947a17e2edcb4065d67f11f`

Analyzed 2027-01-02 at `54d157c50`, which was the head of `main`. Paths: `K` is `pm-runtime/src/main/java/de/planmarshall/runtime/kit`.

## Deliverable Fidelity vs Spec

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 the five consents | shipped-as-specified; the state that asks the daily check is the assembly's, and no owed row names it (F3) | `ConsentKind.java:77-87`; `consents.schema.json`; `ConsentGateTest`, `ConsentCodecTest`, `ConsentKindTest`, `MachineSettingsStatesTest:159` |
| D2 the pin of a release | partly: the _Done when_ is met, the rule of `kits/01#kit-release-pin` is not for an item that already waits for an update (F1) | `K/ReleaseLookup.java:375-425`; `K/KitIntake.java:207-252`; `KitIntakeCheckTest:136-230`; ADR `runtime-kit/024` |
| D3 what a licence was read from | shipped-as-specified | `core/kit/LicenceReadFrom.java`; `K/KitLicence.java:29-55`; `KitIntakeReAddTest`; ADR `runtime-kit/025` |
| D4 what a call sends | shipped-as-specified; the rule its ADR chose has two faults (F2, F4) | `K/KitCallSends.java`; `K/KitItemRecord.java:79-82`; `K/KitIntakeRecorder.java:576-581`; ADR `runtime-kit/026` |
| D5 `scan_toolchains`, the length of a `server_id` | shipped-as-specified | `ConsentKind.SCAN_TOOLCHAINS`; `K/KitGrammar.java:38`; ADR `core-config` and `runtime-kit/027` |

## Three-Layer Analysis

Read by one read-only leaf, by reading only: no build, no test run, no write. The orchestrator re-read F1 to F9 and F12 at their lines.

- **Dispatch:** one read-only leaf for this landing — reason: every analyze of merged code is read by its own leaf (R21, operator).
- **Verdict:** layer 1 findings F2, F5, F11; layer 2 findings F1 (major), F3, F7, F12; layer 3 findings F4, F6, F8, F9, F10. No blocker.
- **Reach:** `KitIntake`, `callSends()` and `namesUnchanged()` have no production caller, so every finding is latent until the assembly wires them. F1 would take effect with PLAN-KIT-24, which builds on this code.
- **Found sound:** no lost update of the registry and no refused item overwritten by the check; the form of a pin (HTTPS, no userinfo, host without case, default port, a short or upper-case digest refused); `sends_confirmed` comes from the intake the operator saw; `read_from` is never given a default; a plain `yes` is refused for a standing consent.

### Findings

| Finding | File:line | Triggering input | Effect | Severity |
|---------|-----------|------------------|--------|----------|
| F1 | `K/KitIntake.java:238`; `K/ReleaseLookup.java:390`; `K/KitIntakeRecorder.java:580` | a check records release 2, release 3 is published with a pin, another check runs | the status keeps the pin of release 2 although the report says release 3; the update installs release 2 and is dated now, after release 3 was published, so the next check says `current` and release 3 stays hidden until a fourth. With PLAN-KIT-24 a release 2 that raised something blocks every later unattended update. The second half, a release published between the check and the confirmation, lies in the rule of `#kit-release-source` and is older | major |
| F2 | `K/KitCallSends.java:170-198`; ADR `runtime-kit/026` | a tool with the one parameter `request`, an object; the server adds `request.file_contents` | the confirmation shows `request` alone and nothing marks it; `namesUnchanged` answers true, so the rule would let the server ask for a new field without the operator. The leaf graded it major; the orchestrator grades it minor, because no route makes a remote server `update_available` (no release URL, no template), so the rule has no trigger and what remains is a confirmation that shows too little | minor, in the ADR |
| F3 | `runtime-config.adoc:246`; `doc/plans/owed-outside.adoc`; ADR `runtime-kit/025`, `026` | — | four things are called owed outside and have no row: the state `settings.kit-check-consent`, the display of `read_from` and of what a call sends, the prompt for the source of a licence. The landing says "as recorded" | minor, false claim |
| F4 | `K/KitCallSends.java:141` | an update drops a tool nobody has switched on, or adds one | the rule refuses it, while the specification speaks of every recorded tool and PLAN-KIT-24 wants such a drop to stop nothing | minor |
| F5 | `K/KitIntakeRecorder.java:575`; `K/KitIntakeCase.java:93` | an update to a new pin that states no licence | the licence keeps `read_from: artefact`, which nobody read from the new artefact, and `licence()` shows the operator none. The plan ordered the first half | minor |
| F6 | `K/KitCallSends.java:146,183` | a schema without `additionalProperties: false`, even compared with itself | never unchanged, so such a server is never updated unattended; the Javadoc of the return value is then untrue | minor |
| F7 | `KitCallSendsTest` | `admitsUnnamed()` or the comparison of the tool sets taken out of `namesUnchanged` | every test stays green | minor, test that cannot fail |
| F8 | `K/KitIntake.java:248` | the write of the registry fails with an `UncheckedIOException` | the whole check ends and the report of every other item is lost | minor |
| F9 | `K/KitIntake.java:233-251` | three conflicts in a row | the report says newer, the status stays `active`, nothing is logged; the next check repairs it | minor |
| F10 | `K/KitIntake.java:247` | a check writes in the middle of a confirmation | a second trigger of F6 of PLAN-KIT-20 (`take_back_failed`) | minor |
| F11 | `K/KitItemRecord.java:81`; `kits/02#kit-call-sends` | an unattended update with the same names | `sends_confirmed` names a list nobody confirmed, while the specification says such a list has no confirmation. ADR 026 settles it, the sentence was not changed | info |
| F12 | `kits/01:63` and `#kit-release-pin`; Javadoc of `ReleaseLookup` | — | the writers leave the check out; "on another host" stands beside the new rule of host and port | info |

**Not shown by reading:** the "seen failing" claims (D2 to D5 cite one red compile), coverage, the builds, how many real servers F6 concerns, how the clients will show the values.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| AGENTS.md § Code Standards, Testing, Dependencies; ADR `035` | null safety, builders, messages, doubles, catches | conforms | no new `@Nullable` return, no new generic `catch`, the cited lines 370 and 564 still match |
| Expected Surface | files not named | explained | `core-kit.adoc`, the documentation of the new enum |

## Metrics and Anomalies

- `inbox landing-check`: `complete: false`, missing `total_tokens` and `plugin_version` only; ignored by the standing rule of 2026-12-21.
- 54 files, 1,836 new lines for five deliverables.
- The lane reports its own breaks of its shell rules; nothing in the repository follows from them.

## Routing and Merge Behavior

- Review gate re-read 2027-01-02: 0 unresolved threads, 2 body findings, equal to the landing. It says `body_findings_undisposed`, because it reads dispositions only from its arguments.
- Sonar re-read for pull request 1391: 17 issues, all closed as fixed, no hotspot, quality gate `OK`, new coverage 87.7 %.
- No operator question in the lane.

## Reconciliation Actions

- [x] row `status` → `shipped`; `pr`, `landing`, `plan_marshall_plan_id` stamped
- [x] PLAN-KIT-16, 18, 22, 23 and 24 re-grounded at `54d157c50` and adapted to `/land-spec` (cleanup of the same day)
- [x] `epic.md`, WS-08, resume anchor and `queue-view.md` updated
- [x] inbox message archived, then `archive-plan` for the pair

## Follow-Ups

Routing applied: the operator's leftovers rule (a staged plan at a similar place, at most six deliverables) and severity threshold (majors, false claims, tests that cannot fail).

- F1, F2, F3, F4, F6, F7, F11 and F12: PLAN-KIT-24 deliverable 6, which builds on exactly this code; F8 and F9 go with it, because they are the same method. The orchestrator decided the rule of F2 and F6 (confidence 91; `epic.md`, Decisions).
- F10: PLAN-KIT-24 deliverable 4, which already closes the same gap for a refusal.
- F5 stays in this record and is a watch in `epic.md`.
