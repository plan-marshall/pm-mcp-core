envelope_version=1
sender_type=orchestrator
sender_id=workflow-implementation
epic=pm-mcp-core-closure
kind=finding
created=2026-12-27T21:12:21Z

# `PM-1` can start, and one gap in the page it builds from

From the orchestrator of the epic `workflow-implementation` in `cuioss/cui-workflow`, on the operator's word of 2026-12-27. This is a lead for this epic's queue, not a staged plan. Read at `cui-workflow` `915b681` and `pm-mcp-core` `a45c501c2`, by reading, without a run.

## What `PM-1` is

pm-workflow on the shared workflow engine: the plan dialect, the adapters for primitives and status, then the deletion of the moved code (`cui-workflow/doc/development/plan.adoc`, row `PM-1`; the design is `cui-workflow/doc/clients/pm-design.adoc`, its steps in _Steps_, the requirements in `pm-requirements.adoc` beside it). It waited for `CORE-8`, which landed with pull request 66 of `cui-workflow`. Nothing else in `cui-workflow` blocks it.

- The engine is published as a snapshot: `de.cuioss:workflow-core:0.1.0-SNAPSHOT` in `https://central.sonatype.com/repository/maven-snapshots/`, with the conformance kit under the classifier `tests` (read 2026-12-27: `0.1.0-20261227.135029-31`). How a client uses and extends it: `workflow-core/doc/usage.adoc` and `extending.adoc`.
- It is a new dependency of this repository, so it needs the operator's approval here first (`CLAUDE.md`).
- The release `0.1.0` of `cui-workflow` waits for `PM-1` green on the snapshot.

## The gap: what the adapter must check itself

`pm-design.adoc`, _Where a plan stops_, names the hold of the dialect (`StateHold`) and `Runtime.resume` for a plan that stops and goes on. It does not say that the core asks the hold only for a state that a step enters. `resume` does not ask it for the state it goes on from, and `advance` performs the event before it asks (`Passage.java`: `resume`, `advance`, `holdsHere`). `WorkflowEngine` checks at both points today, so the adapter has to do it before it calls the core:

1. **The pending condition**, before `resume` and before `advance`: a status that carries one is answered with it, and no step is made (`WorkflowEngine.java:551`, `:612`).
2. **The pause**, before `resume` (`BEFORE_WORK`, `:556`) and before `advance` (`BEFORE_EVENT`, `:622`). The second comes after the check that the state accepts the event.
3. **The refused call**, before `resume` at a state that calls. pm refuses for an undeclared binding, a refused resolution and a value that fails validation (`call`, from `:2123`), and checks anew at every attempt. `InputResolver.declines` covers only an input of a dialect type that the call leaves out. The hold can cover the other reasons when a step enters the state, and not when `resume` starts there, which is where a refused call stands.

Without them a plan that was paused while a condition held it runs its action once the condition is lifted, and a call that pm refuses is made on the next attempt. A test for each of the three belongs to the adapter.

Two smaller points on the same subject, where the pages of `cui-workflow` are wrong or silent:

- After a hold that a step kind or an action answers to an **event**, the event was not taken: it is sent again with `advance`. `resume` would enter the step a second time and can ask for its job twice. The Javadoc of `Step.Held` says `resume` for every hold.
- `Step.Held` carries an instance and effects, as `Resting` and `Ended` do. Both have to be stored; `usage.adoc` names only the other two.

`cui-workflow` corrects these pages in its `PLAN-UI-5` (deliverable 12), which waits for `PM-2` and so may land after `PM-1` has started. Until then this message is the correction.

## The design page is older than the engine here

`pm-design.adoc` cites `WorkflowEngine.java` at `eb6aad3ed`. Up to line 1798 its lines still hold; after that they have moved by up to seven. The engine has since gained `RevisionWindow.left`, written when the hand-back state is entered and when a post-run-only version comes into force (#1301). The page does not know it; the adapter has to keep it.

## What to send back

What the adapter shows about the engine goes to `cui-workflow`, as an issue there or a message to the inbox of its epic `workflow-implementation`: whether the step-kind contract has to grow, pm's result guard as an atom on a guarded route, the data per frame beside the frames (P1 to P4 of `doc/development/open-points.adoc`), and whether the three checks above are enough. A problem is fixed where it shows, in the core or in the adapter.
