# Landing Analysis: PLAN-KIT-14 — Upstream pool: owner-end hooks, confinement, proxy control

epic: pm-mcp-core-kit
workstream: WS-07
pr: #1306, merged 2026-12-27T21:54Z through the merge queue as `dbd7535450087cf077059bcc0acca4d0965e6273`

Analyzed 2026-12-28 at `dbd753545`. Paths: `R` is `pm-runtime/src/main/java/de/planmarshall/runtime`.

## Deliverable Fidelity vs Spec

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 worker-end listener | shipped-as-specified | `R/worker/WorkerEnding.java:261-266,329-339`; `WorkerEndingTest`, `UpstreamOwnershipTest`; ADR `runtime-worker/046` |
| D2 worktree-removal seam | shipped-as-specified | `R/workspace/WorktreeRemovals.java:61-71`, `R/worker/WorkerGradingHarness.java:316-317`; `WorktreeRemovalsTest`, `WorkerGradingHarnessTest`; ADR `runtime-workspace/002`. The old constructor of the harness reports to nobody, so the assembly uses the new one |
| D3 late ownership | shipped-as-specified | `R/upstream/UpstreamServerRegistry.java:161-169,199-213,245-252`; ADR `runtime-upstream/003` (bound 8192) |
| D4 confinement | shipped-modified: the worktree is granted to a `shared` instance alone; one of three places of the wrong sentence was missed (F3) | `R/job/JobConfinementComposer.java:260-369`; `UpstreamServerConfinementTest`; ADR `runtime-job/041` |
| D5 proxy control | shipped-as-specified, as a refusal; `HTTP_PROXY` alone satisfies it (F1) | `R/upstream/UpstreamServerLauncher.java:236,305-322`; ADR `runtime-upstream/004` |

## Three-Layer Analysis

Read by one read-only leaf, by reading only: no build, no test run, no write. The orchestrator re-read F1 to F7 at `dbd753545` or, for F5, at `f63fa4c92`; the
rest is the leaf's.

- **Dispatch:** one read-only leaf for this landing — reason: every analyze of merged code is read by its own leaf (R21, operator).
- **Verdict:** layer 1 sound, one premise incomplete ("both places" were three, F3); layer 2 clean but for F3; layer 3 findings (F1, F2, F4 to F7). No blocker, no major.
- **Reach:** no main code here builds a `WorkerEnding`, a `WorktreeRemovals` with listeners, an `UpstreamServerLauncher` or an `UpstreamServerRegistry`; everything below is latent until the assembly wires it.
- **Security:** no path was found that grants a compiled credential location or an entry of `build_credential_files`; every grant passes `CredentialLocations.refuses`, which checks the normalised and the resolved path.

### Findings

| Finding | File:line | Triggering input | Effect | Severity |
|---------|-----------|------------------|--------|----------|
| F1 | `R/upstream/UpstreamServerLauncher.java:319-322`, ADR `runtime-upstream/004` (_Require `HTTPS_PROXY` alone_) | a template with `egress_hosts` and `HTTP_PROXY` alone | it starts, but the proxy serves `CONNECT` alone (`R/job/WorkerEgressProxy.java:376`) and refuses addresses that are not public, so a client that reads `HTTPS_PROXY` for HTTPS has no proxy; the reason the ADR gives (plain HTTP to a local host) is false | minor, false claim |
| F2 | `R/job/JobConfinementComposer.java:363`, `R/job/WorkerReadSet.java:148` | a program that is a link: a `python` of a virtual environment, a bin link of `npx` | only the resolved target and its prefix are granted, not the environment around the link; _Consequences_ of ADR `runtime-job/041` reads as if an absolute path were enough | minor |
| F3 | `doc/specification/domain-extensions/07-catalogues.adoc:420`, `pm-runtime/README.adoc:43` | — | both still give the server "the confinement of a job of its project", which ADR 041 says is corrected; `job-runtime/02:74` still says _Workers only_ for the withheld files, against `:62` | minor, false claim |
| F4 | `doc/specification/job-runtime/02-confinement-and-environment.adoc:62` | a home below `/tmp` | the sentence on the write set does not say that the temporary directory is then left out; `TMPDIR` still names it | info |
| F5 | `R/upstream/UpstreamServerRegistry.java:214-219` | an exception in the end of one instance | the other instances of that owner run on; the loop PLAN-KIT-15 repairs in three other places | info |
| F6 | `R/worker/SupervisionPass.java:194`, `R/worker/WorkerEnding.java:329-339` | servers that ignore SIGTERM | the listener runs inside the pass and ends them one after the other, up to 5 s each, so every generation waits; ADR 046 names the successor alone | info |
| F7 | `R/worker/WorkerEnding.java:336` | an `Error` of the listener | it leaves `exited` before the successor, and the listener is not told again; consistent with ADR 035 | info |
| F8 | `R/job/JobConfinementComposer.java:309` | — | older than this plan: the project root with `.git` is writable for a third-party server | info |

The four points of the landing's own residue (two concurrent `exited`, a pending start completed with the ended instance, the lexical path of a worktree, a refused signal) are stated correctly; none is worse than info.

**Not shown by reading:** the "seen to fail" claims; enforcement by `pm-exec`; macOS case matching, an unset `user.home`, a link changed between composition and launch.

## Metrics and Anomalies

- `inbox landing-check`: `complete: false`, missing `total_tokens` only (`unknown`); ignored by the standing rule of 2026-12-21.
- The landing's sentence "the served worktree is read-only" holds only outside the project root; ADR 041 says it right.
- The first push failed `integration-tests`, because the pull request was opened before the local integration build; fixed in `824ff6664`.
- About two hours went into the review bot's limit of one review per hour.
- Commits no reviewer saw as a whole: `fffb937a5`, `96bb5b6dc`, `7298fb763`, `2e08dfaae` and two merges of `main`; this read covers them.

## Routing and Merge Behavior

- Review gate re-read 2026-12-28: 0 unresolved threads, `review_body_findings_total: 8`, equal to the landing. It says `body_findings_undisposed`, because it reads dispositions only from its arguments; the progress file names the comment that answers all eight.
- Sonar re-read over HTTP for pull request 1306: 0 open issues, quality gate `OK`, new coverage 96.4 %.
- It ran beside PLAN-CL-108, -113, -114 and -115; no conflict is reported, two merges of `main` were needed.

## Reconciliation Actions

- [x] row `status` → `shipped`; `pr`, `landing`, `plan_marshall_plan_id` stamped
- [x] the three staged specs re-grounded at `f63fa4c92` (cleanup of the same day)
- [x] `epic.md`, resume anchor and `queue-view.md` updated
- [x] inbox message archived, then `archive-plan` for the pair

## Follow-Ups

Routing applied: the `default` plan profile, Handling leftovers.

- F5 and the untested end of an owner during an idle end: in the text of PLAN-KIT-15, deliverables 1 and 2.
- F2, F3 and F4: PLAN-KIT-15 deliverable 5, the documents (leftovers rule of the operator, 2026-12-13: a staged plan on a similar location; F3 and F2 are false claims in the documents).
- F1: reported to the operator, who chose the fix on 2026-12-28: `HTTPS_PROXY` is required; PLAN-KIT-15 deliverable 5. Open Defect in `epic.md` until it has landed.
- F6, F7 and F8: watch in `epic.md` for the wiring in `plan-marshall-mcp`.
