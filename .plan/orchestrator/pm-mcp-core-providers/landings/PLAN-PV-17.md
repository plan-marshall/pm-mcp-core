# Landing Analysis: PLAN-PV-17 — Forgejo corrections

epic: pm-mcp-core-providers
workstream: WS-02
pr: #1089 (https://github.com/plan-marshall/pm-mcp-core/pull/1089), merged at `a925cba6691a2f3334ef27f0d40879ce27b6c4c7`

> Landing record for one shipped plan. Written by `analyze` (inbox scan) from the message
> `rb-pv-17-forgejo-corrections-001.md` (the final report of the runbook lane, `merge_state=merged`), after verifying its
> claims against git and the merged tree. The message is a lead, not a fact. PLAN-PV-17 is the Forgejo and host-probe
> leftover plan the operator staged on 2026-12-18 (`handle-open` run 3, items 1, 4, 6 and 7): four deliverables.

## Deliverable Fidelity vs Spec

Corroborated: `a925cba66 fix(providers): classify forge 409s by follow-up reads and prove host probes (#1089)` is on `main`;
24 files (+579/-202). Production files changed: `MergeRefusal`, `ForgejoCiProvider`, `ForgejoClient`, `ForgejoHostProbe`,
`HostProbeResult` (deleted), `GitLabCiProvider`, `GitLabClient`, `GitLabHostProbe` (*re-read* with `git diff --name-only`); no
POM, no `pm-core`, `pm-runtime` or `pm-workflow` file. Lane `runbook` (harness `opencode`, `deepseek-v4.1-flash/high`);
`guard: none on this harness (unenforced)`. `deliverables_done=4` of 4.

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 Forgejo create reads open pull requests only | shipped | `ForgejoClient.pullRequests(String state)`; `create` calls `pullRequests("open")`, `find` calls `pullRequests("all")`; the incomplete-read refusal now says "open-pull-request read" (`ForgejoCiProvider` diff, *re-read*). |
| D2 a Forgejo `409` is classified by the follow-up read; `@Builder` on `MergeAnswer`/`PullRequestRow` | shipped | `refusalOutcome`: a moved-head text first, then the table (a new `409` conflict row), then for a `409` one `refusalOfHead` read (head equal to the expected head is `conflict`, different is `head_moved`, unreadable is `unknown`); never status alone. |
| D3 host probes proven on production factories; `HostProbeResult` removed; version-shape documented; (f) GitLab `401` by `x-gitlab-meta`; (g) trust assumption | shipped | `HostProbeResult.java` deleted; `GitLabHostProbe` counts the presence of `x-gitlab-meta` (`GITLAB_META_HEADER`); `ForgejoHostProbe` Javadoc states the shape-only match; the three `productionFactory…` tests per the message; ADR `provider-ci/024` and the guide carry the trust assumption. |
| D4 GitLab merge-train `409` by follow-up read | shipped | `GitLabCiProvider.enqueue409Outcome`: a moved-head text or table row first, else one read of the merge request (moved head is `head_moved`, unchanged or unreadable is `unknown`); `headMoved(status, reason)` stays for the merge call. |
| Done-when | met by form | the criteria that need a base run carry test-first logs in the message; not re-run here. |
| build, review, Sonar | reported met | CI green at the merge head, Sonar 0 open and gate OK, `review-gate` `merge_allowed: true`; the messages' numbers, not re-run. |

## Three-Layer Analysis

Layer 3 was read by the orchestrator (no leaf): the diffs of `ForgejoCiProvider`, `GitLabCiProvider`, `GitLabHostProbe`
and `MergeRefusal` at `a925cba66`.

### Layer 1 — Specified

| # | Severity | Finding |
|---|----------|---------|
| L1-1 | info | the spec said a bare `{"version": ...}` document is a real Forgejo shape; the lane documents the match as shape-only (a JSON object whose `version` is a version string). Any host that serves `/api/v1/version` with such a document is read as Forgejo when no other probe detects it and it is not in the host table. The operator accepted this on 2026-12-18 (`handle-open` item 4) after `gitea.com` answered a bare version. |
| L1-2 | info | the lane could not reach a second GitLab instance, so the `x-gitlab-meta` rule rests on one recorded instance (`gitlab.com`); the ADR says so. |

### Layer 2 — Implemented

| # | Severity | Finding |
|---|----------|---------|
| L2-1 | minor | six files are changed beyond the declared surface, all explained: `MergeRefusal` and `MergeRefusalTest` (the `409` row and Javadoc), `ForgejoOperationsTest`, ADR `provider-forgejo/002`, `GitLabClient` (Javadoc) and the in-place `Traceability.adoc` edit. |
| L2-2 | info | `verify -Pcoverage` reports the untouched `pm-runtime` module at 0.79 locally; the same figure appears in the PLAN-PV-18 and PLAN-PV-19 messages; CI and Sonar are green. Recorded as an environment lead in `epic.md` § Open Defects. |

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `ForgejoCiProvider.refusalOfHead` (*re-read*) | a Forgejo `409` whose text no row classifies, with the head unchanged, for a cause other than a conflict (the forge's own text is not recorded) | answered `conflict`, a refusal the caller treats as final; the follow-up read cannot tell a conflict from another `409` cause. The spec decided the head comparison as the rule (D2(b)); the wire text is an assumption in ADR `provider-forgejo/003`. | minor, not shown by reading |
| L3-2 | `GitLabCiProvider.enqueue409Outcome` (*re-read*) | a merge-train `409` whose head is unchanged | `unknown`, mapped on the enqueue path through `enqueueRefusalOutcome` (a `QUEUE_REQUIRED` becomes `blocked`); the caller hands back. Intended; no documented cause exists. | info |

Checked and found right: `create` reads `state=open` and a cap still ends `FAILED`; the merge call's documented `409` keeps
`head_moved` without a read; `GitLabHostProbe` counts the header presence only, parses no value and counts no front-proxy
header; `HostProbeResult` has no user left; `MergeAnswer` and `PullRequestRow` carry `@Builder`.

## Conformance

Rules R02-R08, R10-R12, R18-R20, R22, R24 reported kept; no deviation found in the diffs read. Test evidence per deliverable
is in the message and the PR body and is not re-run here.

## Metrics

24 files (+579/-202); 4 deliverables; Sonar 1 critical (`java:S3776`) -> 0; one CodeRabbit inline thread handled, three
architecture observations answered by reason; CI `quarkus-alignment` failed once on Maven Central `429` and passed on rerun.

## Routing

- L3-1: a minor that waits for a recorded live Forgejo response; it joins the Forgejo wire-shape watch in § Watches.
- Owed outside (R24): the assembly's recordings of the Forgejo and GitLab responses (`provider-forgejo/005`,
  `provider-ci/024`) and the check that a probed host comes from the operator's configuration.

## Reconciliation

- [x] Queue row `PLAN-PV-17` `running` -> `shipped`, `pr` 1089, `landing` `landings/PLAN-PV-17.md`, `plan_marshall_plan_id`
  `rb-pv-17-forgejo-corrections`.
- [x] `epic.md`: the queue annotation, the Decisions entry, the retired watch markers (PLAN-PV-03 L3-7 enqueue `409`,
  PLAN-PV-08 GitLab `401`), and the three placed defect entries relocated to `history.md`.
- [x] Inbox message archived, then `archive-plan PLAN-PV-17` last.

## Follow-Ups

- None placed. PLAN-PV-20 stays held on the library change.
