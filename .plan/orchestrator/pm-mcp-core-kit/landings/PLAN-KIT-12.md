# Landing Analysis: PLAN-KIT-12 — Default whitelist, level operations, checkout adoption, epic selection store

epic: pm-mcp-core-kit
workstream: WS-04
pr: #1285 (https://github.com/plan-marshall/pm-mcp-core/pull/1285), merge commit `e623b5883ed3b51ca769065dbfca3ae89eefbe27`

> Landing record for one shipped plan. Written by the `analyze` verb on 2026-12-27 after verifying the
> run's claims against ground truth (the merge commit, the PR state through the CI abstraction, the review gate,
> Sonar over HTTP). Source: inbox message `rb-kit-12-kit-levels-engine-001` (a `/land-spec` run,
> harness `claude`, model `claude-opus-5-6`, executor `0.1.2339`, lane `0.1.2340` to `0.1.2345`).

## Deliverable Fidelity vs Spec

PR #1285 reads `merged` through `ci pr queue-state`; the merge-group run 52051765011 concluded `success`, the three push runs of the
merge commit are green. 92 files, +6606 / -398, no `pom.xml`. `inbox landing-check` reported `surface_delta: unmeasured`; the figures are
from `git show --stat`. `C/` = `pm-core/src/main/java/de/planmarshall/core/`, `R/` = `pm-runtime/src/main/java/de/planmarshall/runtime/`;
line numbers are lines at `e623b5883`.

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 default whitelist | shipped-as-specified | `C/kit/DefaultWhitelist.java:40-66`, `ProjectWhitelist` (four cases); ADR `core-kit/018` |
| D2 level operations | shipped-modified: two refusals more (`replacement_invalid`, `refines_invalid`) | `C/kit/KitLevelOperations.java:47,209,239,259,273`, `KitOffer`, `RefinesCheck`, `C/store/ProjectKitStore.java`; ADRs `core-kit/019`, `core-store/174` |
| D3 checkout skills | shipped-as-specified; hostile links stop the listing (F2, F4) | `R/kit/CheckoutSkills.java:127,270,290`; ADR `runtime-kit/018` |
| D4 epic selection | shipped-as-specified; the text contradicts the ADR (F1) | `R/kit/EpicSelectionStore.java:159-181`, `kit-epic-selection.schema.json`; ADR `runtime-kit/019` |
| D5 unchanged pin | shipped-as-specified | `R/kit/KitIntake.java:279,323`; `KitIntakeReAddTest`; ADR `runtime-kit/017` |
| D6 take-back | shipped-modified: the premise "one confirmation loses both" was false, shown in two halves | `R/kit/KitIntakeRecorder.java:230-452`; `KitIntakeTakeBackTest`; ADR `runtime-kit/017` |
| D7 introductions | shipped-as-specified | `C/kit/DeliverableLabeller.java:136,179,205`; ADR `core-kit/017` settles 009 against 010 |
| D8 ecosystems, test roots | shipped-as-specified | `R/config/MachineConfigurationStore.java:319,336`, `C/discovery/ModuleDiscovery.java:299`; ADRs `runtime-config/014`, `core-discovery/015` |

## Three-Layer Analysis

Read by one read-only leaf, by reading only: no build, no test run, no write. The orchestrator re-read F1, F2 and F3 at `e623b5883`; the
rest is the leaf's.

- **Dispatch:** one read-only leaf for this landing — reason: every analyze of merged code is read by its own leaf (R21, operator).
- **Verdict:** layer 1 findings (F1, F5, F8); layer 2 clean; layer 3 findings (F2 to F4, F6, F7). No blocker, no major.
- **Reach:** no main code here calls `DefaultWhitelist`, `ProjectKitStore`, `CheckoutSkills`, `EpicSelectionStore`, `DeliverableLabeller` or `KitIntake`; the callers are booked in `owed-outside.adoc`. The rule of the test roots runs in `ModuleDiscovery` today.

### The earlier findings

PLAN-KIT-11 L3-1 (D5), L3-2 and L3-3 with L3-4, L3-5 and L2-1 (D6), PLAN-KIT-13 F1 with F2, F3 and F7 (D7), PLAN-KIT-10 F1 and F2 (D8): all resolved.

### Findings

| Finding | File:line | Triggering input | Effect | Severity |
|---------|-----------|------------------|--------|----------|
| F1 | `C/kit/KitOffer.java:92`, `kits/04-levels-and-selection.adoc:51`, `R/kit/EpicSelectionStore.java:42-43` | the project denies a skill it brought itself and an epic holds | the skill stays in effect in the epic, as ADR `runtime-kit/019` says; the sentence the plan added to the specification and the Javadoc say the opposite | minor |
| F2 | `R/kit/CheckoutSkills.java:199-210` | `.claude/skills/x` linked to a directory outside that may not be entered, or a target name over 255 characters | the whole listing fails, no skill is listed; visible, but repository content causes it | minor |
| F3 | `C/store/ProjectKitCodec.java:51-62,73`, `ProjectKitStore.java:102-116` | a hand edit that puts one id in `items` and `switched_off` | `read` and `write` refuse, so `allow` and `deny` are blocked until a hand edit; D8 removed the same for `ecosystems` | minor |
| F4 | `R/kit/CheckoutSkills.java:222-236` | `a -> b/x` and `b -> a/y` | no circle is seen and the listing fails; disclosed | minor |
| F5 | `doc/specification/domain-extensions/06-configuration.adoc` | — | the schema list lacks `kit-epic-selection.schema.json` | info |
| F6 | `C/discovery/ModuleDiscovery.java:690-700` | files below `src/testimonials/`; `src/it/resources/site.css` | the first are dropped, the second still gives `javascript` and `css` | info |
| F7 | `C/kit/KitVocabulary.java:515` | a documentation tree without a diagram | `plantuml` reaches the default whitelist (F8 of PLAN-KIT-10, unchanged) | info |
| F8 | `R/kit/KitIntake.java:214` | an update that states another origin | refused `source_invalid`; in ADR 017 and the guide, not found in `kits/02-intake` | info |

**Not shown by reading:** the "seen to fail" claims; macOS or a file system that ignores case; a byte order mark or CRLF in `local-config.json` (handled, no test seen).

## Metrics and Anomalies

- `inbox landing-check`: `complete: false`, missing `total_tokens` only (`unknown`); ignored by the standing rule of 2026-12-21.
- The landing says three additions to the surface; it leaves out `KitRegistry`, the changed specification files and that `EpicSettingsStore.write` now refuses a document above 64 KiB.
- The conflicts with #1289 lost nothing: both pins equal the SHA-256 of their schemas.
- `SecretRedactorTest.growingTextOfAnyPartsIsStable` failed once; its cause was fixed by #1287 the same day.
- Commits no reviewer saw as a whole: `94ed926af`, `e178bf3d8` and the merge `f7a68f5f7`; this read covers them, because the merged tree is what was read.

## Routing and Merge Behavior

- Review gate re-read 2026-12-27: 0 unresolved threads, `review_body_findings_total: 14`, equal to the landing. It says `body_findings_undisposed` because it reads dispositions only from its arguments; the answers stand in two comments of the PR (2026-12-26 22:52 and 2026-12-27 01:52 UTC).
- Sonar re-read over HTTP for pull request 1285: 0 open issues, quality gate `OK`, new coverage 96.1 %.

## Reconciliation Actions

- [x] row `status` → `shipped`; `pr`, `landing`, `plan_marshall_plan_id` stamped
- [x] the four staged specs re-grounded at `eb6aad3ed` (cleanup of the same day)
- [x] `epic.md`, resume anchor and `queue-view.md` updated
- [x] inbox message archived, then `archive-plan` for the pair

## Follow-Ups

Routing applied: the `default` plan profile, Handling leftovers.

- F1 to F5: PLAN-KIT-16 deliverable 7 (operator, 2026-12-27). F1 is decided: the epic keeps the skill, the text is corrected.
- F6 to F8 stay in this record.
- Test methods that name generated builder types (`ChatWorkerBindingTest`, `PlanChatApplyTest`): sent to `pm-mcp-core-closure`.
