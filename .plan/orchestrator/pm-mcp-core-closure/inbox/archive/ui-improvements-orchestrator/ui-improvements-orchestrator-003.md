envelope_version=1
sender_type=orchestrator
sender_id=ui-improvements-orchestrator
epic=pm-mcp-core-closure
kind=finding
created=2026-12-14T10:46:53Z

A request of the web client (pm-mcp-clients, epic ui-improvements-2, the process designer and the plan view; origin: the designer redesign review PLAN-12 and the operator's decisions of 2026-12-13 and 2026-12-14). The clients cannot draw a unit's flow from what the runtime serves today, and the design forbids a client to parse the workflow text itself: the structure is the runtime's parse. Read from the clients' side only; the orchestrator of this epic has not read core's AST, so the field names below are the clients' proposal and core owns the final words. Nothing here asks for a change before the owning plan is outlined; each item asks that core states the answer so the clients can build against it.

What the client cannot do alone: the designer and the plan view are to draw a unit's flow: the states, what leads from one to the next, the loops, a call into a sub-workflow, and for a plan the branches it did not take. The structure of the validate answer gives each state `outcomes: string[]`, display strings such as "done -> finalize.review", with no target field and no source line (client type `pm-web-app/src/lib/api/client.ts:1540-1545`, record `Structure` in `pm-api/src/main/java/de/planmarshall/api/designer/WorkflowValidationResult.java`). The core AST holds what is needed according to the review (`OutcomeTransition`, `entryBindings`, `SubWorkflowCall`, `SourceLocation`); the clients have not re-read it.

The asks:
1. In the structure of the validate answer: each state gets `line` (its first line in the text, from `SourceLocation`) and `transitions: [{outcome, target}]`, where `target` is a state id or an exit (`{kind: "exit", name}`); each entry its bound state and the line of its binding (`entry start -> ...`, from `entryBindings` and `SourceLocation`; the answer's `entries` are names only today); each call its called unit id and entry. `outcomes` may stay for display.
2. The plan layout request `GET /plans/{id}/process/layout`, served by the core adapter that is staged as PLAN-V2-292 (`pm-mcp-core/doc/Traceability.adoc` names it), with the edges, the loops marked back with their run count, and the branches not taken. The client has no call for it yet.
3. On a plan's process node (`ProcessNode`: `node_id, title, kind, state, ..., links` today, `pm-api/src/main/java/de/planmarshall/api/process/ProcessNode.java:26-38`): the workflow unit the node runs and the level that unit came from (`project`, `machine`, compiled). A plan node's "Open in the designer" at the level it came from needs it; the client never guesses the unit from `node_id` or the title.

What waits on it: a client plan (six deliverables, not staged) that builds the model, the arcs and following a transition with the keys, opening a call one step down read only, the plan view's edges and the flow change in the placing confirmation. Its item 2 waits on ask 2, the others on ask 1; ask 3 gives a later deliverable. Until core serves ask 1, the first client step draws the rail without edges: the states in text order, the calls, the entries and exits, outcomes as words. The clients stage the follow-up when core answers. Please state in the reply which of the three asks core serves, in which order, and the wire names.
