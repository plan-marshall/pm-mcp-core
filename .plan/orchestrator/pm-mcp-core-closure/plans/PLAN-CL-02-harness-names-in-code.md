# PLAN-CL-02: The harness named harness in the engine's messages, Javadoc and tests

epic: pm-mcp-core-closure
workstream: WS-01-closure-and-index-truth
lane: runbook
package: harness-names-in-code

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-CL-02-harness-names-in-code.md` and is queued as one row file in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R01, R02, R05, R06, R08, R10, R12, R18, R19, R20. (R12: no log record expected; R10: the three added message assertions fail first.)

## Objective

In the specification the coding agent a worker runs in is the _harness_; _host_ means only the machine. The engine's refusal messages, its Javadoc and the names of a few tests still say "host" for the harness. Deliverables 1 to 3 rename them with no behaviour change (deliverable 4, the landing carry of PLAN-V2-52, changes `HarnessProfileRenderer`'s behaviour: the bounded refusal token and the refused `{{`): no stored or wire value names the harness "host", so no reader of an old name is needed. It runs when few other plans touch `runtime.worker`, because it edits comments and test names in classes those plans change.

## Provenance

- Package `harness-names-in-code` task 1 (refusal messages) — deliverable 1; the `ConnectionSettings` message of the task is already built (Claim Labels).
- Package task 2 (Javadoc) and task 4 (module document) — deliverable 2.
- Package task 3 (test names) — deliverable 3, with the flip of the row.
- No old `PLAN-V2` spec carried this package.
- Deliverable 4: the landing carry of PLAN-V2-52 (landed, #851; re-read at the head of `main`): the renderer's trace and table conformance, the bounded refusal token, and the reserved `{{` of the grilling pass (Operator decision (2026-12-11, grilling G13)).
- Owed outside: the harness detection, the neutral profile's signal variable and the relay's session headers (`pm-mcp-clients` / `harness-names-in-code`, `relay-session-mode-removal`; `plan-marshall-mcp`) are renamed there, not here. Corrected 2026-12-15 (doc review message `doc-review-2026-12-15-001.md`, sent separately to `pm-mcp-clients`): the neutral profile's signal variable is not renamed but removed there, with `neutral.json`, its index line and `pm-mcp serve --client`; this plan neither renames nor removes it, and any register line it owes for it says removal.

## Deliverables

1. **The two refusal messages of the profile name the harness (tests first, R10).** `ProfileValidator` (`an eligible worker host has a headless block`) and `WorkerParameters` (`an eligible worker host declares its '<name>'`, two sites) say `an eligible harness has a headless block` and `an eligible harness declares its '<name>'`. `ProfileValidatorTest` and `WorkerParametersTest` do not assert these refusal messages at the head (they check the pointer and the refusal; `ProfileValidatorTest.java:484` carries the old wording only in a case description), so deliverable 1 first ADDS a message assertion for each of the three sites (one in `ProfileValidatorTest`, two in `WorkerParametersTest`), which fails on the old text, and then changes the messages (grilling pass 3, A-9); the messages are refusal details only, never a value a reader matches. The message of `ConnectionSettings` already names the harness (`ConnectionSettingsTest.java:34`) and is only re-read.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **Javadoc and the module document say harness where they mean the harness.** The Javadoc of `WorkerParameters` (the per-host values, the host's timing facts, an eligible host), `HarnessProfile`, `RoleArtifact`, `LossDetection` ("the host's silence grace", "the host's deadline"), `LossReason`, `WorkerRecycling` ("the host's `worker.idle_wakeups`", the idle bound), `SupervisorEnvironment`, the `package-info` of `runtime.worker` ("no value of a host or a role"), `HarnessVerification` (`runtime.launch`), `ProbeCandidate` (where a harness is meant; "a harness or a host tool" stays, the host tool is the machine's), `ConnectionSettings`, `ModelWait` and `WaitSelection` is read word by word and changed only where the harness is meant. The developer document `pm-runtime/doc/developer/runtime-worker.adoc` names the idle trigger `min(harness.worker.idle_wakeups, role.recycling.idle_wakeups)` (`:232`); the ADRs stay as written. What stays: the host tools, a URL's or forge's host, a `host:port` endpoint, the `Host` header, the machine's host name and "the host's clock" where the machine's clock is meant.
   - Skills: pm-dev-java:javadoc, pm-dev-java:java-core, pm-documents:ref-asciidoc
   - Persona: implementer
3. **The tests say harness, and the package is closed.** `WorkerParametersTest.IneligibleHost` becomes `IneligibleHarness`, `HarnessProfileEndpointTest.hostAndNoResumability` becomes `harnessAndNoResumability` (its display name says "a worker host" at `:47`), `WorkerRecyclingTest.roleIdleBoundOnlyLowersTheHostValue` becomes `roleIdleBoundOnlyLowersTheHarnessValue`, and the display names and messages of `EffectiveRoleFactsTest` (`:116,128,132,136`) say harness. The renamed tests pass under their new names. The row of `harness-names-in-code` in `doc/plans/README.adoc` is set to `done` without a link and its package file deleted (R01), after a final sweep of the three modules by `architecture search --content` for the old wording finds only the machine's host.
   - Skills: pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: module-tester
4. **The renderer's trace and table conformance, and the reserved `{{` (landing carry of PLAN-V2-52, #851).** The developer guide `core-profile.adoc` and the Verified-by lines of PM-CLIENT-2 and PM-SKILL-2 in `doc/Traceability.adoc` name `HarnessProfileRendererRefusalTest` for the refusals and the log record; `HarnessProfileRendererTest` checks the antigravity and codex columns against the normative table of `02-placeholders.adoc` (as literals of that table, the contract); the implemented rules of `02-placeholders.adoc` are condensed to one statement with a link to the guide (R05); the refusal token of an unclosed placeholder is bounded like the residual-token path before it is stored and logged. `02-placeholders.adoc` gains one sentence: a literal `{{` in a template is reserved and refused, with no escape; one renderer test pins that refusal (G13). The refusal carves out the recognised span forms: the technique markers and the idiom span `{{#idiom:<name>}}…{{/idiom}}` that PLAN-CL-71 adds; if PLAN-CL-71 has landed first, the span is a recognised token and the sentence and test name it as excepted; otherwise PLAN-CL-71 adds the carve-out (grilling pass 3, A-6).
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
5. The derived-bound documents say what the code derives, and a shape rule is held where it is enforced
   - Skills: pm-dev-java:java-core, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:**
- Re-read first at the head of `main` (the staging read `d9f4aa11`); drop what a merge since settled and name the commit.
- D1: three added message assertions (one per site: `ProfileValidator` and the two of `WorkerParameters`) assert the harness wording and fail on the old text at `d9f4aa11`, pass after the change (failing run id in the pull request body); the case description at `ProfileValidatorTest.java:484` says harness; the content search for `worker host` and `of a host whose` over `pm-core/src`, `pm-workflow/src` and `pm-runtime/src` finds nothing.
- D2: a reading of the classes named finds the word host only for the machine; the class and test behaviour holds at `d9f4aa11` (the whole targeted test set of the three modules is green and, over the files of deliverables 1 to 3, no `src/main` line other than a comment or a message string changed, shown by the pull request's diff summary; `HarnessProfileRenderer.java` is deliverable 4's and excepted); `runtime-worker.adoc:232` names the harness.
- D3: the three renamed tests and the `EffectiveRoleFactsTest` texts pass; no `IneligibleHost`, `hostAndNo` or `TheHostValue` is left; the row is `done` and the file gone.
- D4: Traceability and the guide name the refusal test; all four profile columns are asserted against the table (the opencode drift stays pinned as the known pm-api drift); an unclosed placeholder near the start of a large template yields a bounded token in the refusal and the log record (a test that fails on the unbounded path); `02-placeholders.adoc` states that a literal `{{` is reserved and refused with no escape, and a renderer test refuses a template carrying one, while a technique marker (and, if PLAN-CL-71 has landed, an idiom span) still renders.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit), `verify -Pcoverage` and the targeted test runs of `pm-core`, `pm-workflow` and `pm-runtime` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready; Leftover of the PLAN-CL-71 landing (analysis of the merge 62aaa8838, majors M1 to M3). ADR core-profile/025 no longer says that four times the median 'still admits the whole measured set': at the fixture of PM-WATCH-CLIENT-3 (median 119, maximum 721) the derived maximum is 480 and refuses the measured outliers, so the ADR names that on purpose with the count of measured components over it, and a SurfaceBoundTest case feeds the distribution's own maximum and asserts the refusal it is meant to give (acceptsTheFixtureSetAtTheBound draws lengths only from the derived range and cannot show it). ADR 025 and core-profile.adoc, section The Resident Surface Inventory, say which fields of the distribution SurfaceBound.derive reads (the median, the maximum line count and the control-character count) and which the derivation only records (count, mean, maximum and the largest share), and the SurfaceBound Javadoc 'a bound is never a chosen number' names the constants it does choose (the factor four, the quarter minimum, the rounding to sixteen). A DescriptionShapeRule is carried by the shape bound that is enforced: a ShapeBound or a Derivation built without a rule naming runtimes and models is refused, shown by a test that fails at 62aaa8838 (no type of pm-core main refers to DescriptionShapeRule today), or the Javadoc, the guide and the Traceability row say the record is a standalone carrier and nothing more; which of the two is the operator's decision at the outline.

## Standing Constraints

- **Out of scope:** in deliverables 1 to 3, any behaviour, member, enum value, file or wire name (deliverable 4 changes the behaviour of `HarnessProfileRenderer` only); the host tools (`HostTool`, `HostToolName`, `host-tools.json`), `ForgeUrl.BUILT_IN_HOSTS`, `GlabCommands.HOST`; the ADRs.
- **Owed outside:** the renames in `pm-mcp-clients` and `plan-marshall-mcp` named in the Provenance.
- **Operator decisions still owed (R07):** none.
- Operator decision (2026-12-11, grilling G13): a literal `{{` in a template is reserved and refused, with no escape; one sentence in `02-placeholders.adoc` and one renderer test (deliverable 4).
- Orchestrator (2026-12-11, grilling pass 3, A-9, ~90 %): `ProfileValidatorTest` and `WorkerParametersTest` do not assert the refusal messages at the head; deliverable 1 adds message assertions for the three sites first, failing on the old text.
- Orchestrator (2026-12-11, grilling pass 3, A-6, ~85 %): this plan overlaps PLAN-CL-71 (`HarnessProfileRenderer`, its test, `02-placeholders.adoc`, `core-profile.adoc`) and PLAN-CL-72 (`ProfileValidator`, `ProfileValidatorTest`); soft order: this plan before PLAN-CL-71. Deliverable 4's refusal of a literal `{{` carves out the idiom span `{{#idiom:<name>}}…{{/idiom}}` of PLAN-CL-71 (named here if PLAN-CL-71 landed first, else added by PLAN-CL-71).
- Orchestrator (2026-12-11, grilling pass 4, A-3, ~90 %): the no-behaviour-change rule and the D2 diff criterion cover deliverables 1 to 3 only; `HarnessProfileRenderer` (deliverable 4) is excepted.
- **No ADR:** a rename takes no design decision; should one arise, its number is the next free of the directory at outline time (R11).
- Quality must not fall: no assertion is weakened or deleted; no test is renamed to a name that another class already holds.
- Run when few plans touch `runtime.worker`: the edits are comment-only, so a conflict with a plan that edits `LossDetection` or `WorkerRecycling` is resolved by keeping both hunks.

## Claim Labels

- OBSERVED: `ProfileValidator.java:1252` and `WorkerParameters.java:115,126` still say `worker host` (at `5e1cef34`); `ProfileValidatorTest.java:484` carries the old wording only as a case description, and neither `ProfileValidatorTest` nor `WorkerParametersTest` asserts the refusal message of the three sites (grilling pass 3, A-9).
- OBSERVED: `ConnectionSettings` has no host wording and `ConnectionSettingsTest.java:34` asserts the harness wording; task 1 of the package is therefore three quarters built.
- OBSERVED: `WorkerParametersTest.java:169` (`IneligibleHost`), `HarnessProfileEndpointTest.java:47-48`, `WorkerRecyclingTest.java:147` and `EffectiveRoleFactsTest.java:116,128,132,136` carry the old names.
- OBSERVED: the Javadoc still says host at `WorkerParameters.java:20-41`, `LossDetection.java:25,90,131`, `WorkerRecycling.java:47,289`, `runtime/worker/package-info.java:17`, `ModelWait.java:82`, `WaitSelection.java:26`, and `runtime-worker.adoc:232`.
- HYPOTHESIS: `HarnessProfile`, `RoleArtifact`, `LossReason`, `HarnessVerification` and `ProbeCandidate` carry a "host" that means the harness — confirm by reading each class (verify-at-outline); a class with none needs no edit and is named so in the progress note.
- Verify-first clause: the outline reads each class at the head of `main` before it edits; a point settled by a merge since is dropped with the commit named.

## Expected Surface

- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/profile/ProfileValidator.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/profile/WorkerParameters.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/role/HarnessProfile.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/role/RoleArtifact.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/profile/ProfileValidatorTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/profile/WorkerParametersTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/role/HarnessProfileEndpointTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/role/EffectiveRoleFactsTest.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/worker/LossDetection.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/worker/LossReason.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/worker/WorkerRecycling.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/worker/SupervisorEnvironment.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/worker/package-info.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/launch/HarnessVerification.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/job/ProbeCandidate.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/worker/WorkerRecyclingTest.java`
- OBSERVED: `pm-runtime/doc/developer/runtime-worker.adoc`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/engine/ConnectionSettings.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/engine/ModelWait.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/engine/WaitSelection.java`
- OBSERVED: `doc/plans/harness-names-in-code.adoc` (deleted)
- OBSERVED: `doc/plans/README.adoc` (the row of `harness-names-in-code` only)
- OBSERVED: `pm-core/doc/developer/core-profile.adoc`
- OBSERVED: `doc/Traceability.adoc`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/profile/HarnessProfileRendererTest.java`
- OBSERVED: `doc/specification/harness-profiles/02-placeholders.adoc`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/profile/HarnessProfileRenderer.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/profile/SurfaceBound.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/profile/DescriptionShapeRule.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/profile/SurfaceBoundTest.java` [append]
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/profile/DescriptionShapeRuleTest.java` [append]
- OBSERVED: `pm-core/doc/adr/core-profile/025-the-resident-surface-inputs-and-the-derived-bounds.adoc`

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic: none.
- Overlap: the `runtime.worker` classes are edited by the plans of worker-and-job-runtime (PLAN-CL-70 to PLAN-CL-73) and by PLAN-CL-40; the edits here are comments, so this plan runs when few of them are in flight, and the pull request is rebased, never held. PLAN-CL-71 edits `HarnessProfileRenderer.java`, `HarnessProfileRendererTest.java`, `02-placeholders.adoc` and `core-profile.adoc` (the idiom span): soft order, no edge, this plan first, never concurrently; the idiom span is carved out of deliverable 4's `{{` refusal. PLAN-CL-72 edits `ProfileValidator.java` and `ProfileValidatorTest.java` (`headless.inline_settings`): never concurrently, whichever lands second rebases. `doc/plans/README.adoc` is shared with PLAN-CL-01, which lands first.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-02-harness-names-in-code.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
