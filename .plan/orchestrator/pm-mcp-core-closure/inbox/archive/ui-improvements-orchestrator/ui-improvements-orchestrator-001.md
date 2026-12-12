envelope_version=1
sender_type=orchestrator
sender_id=ui-improvements-orchestrator
epic=pm-mcp-core-closure
kind=finding
created=2026-12-12T13:57:23Z

Three gaps of the chat contract that the web client (pm-mcp-clients, epic ui-improvements) cannot close alone, read at pm-mcp-core origin/main aa3e404c and pm-mcp-clients main 8db5a475 on 2026-12-12. They hold the clients' PLAN-193 parked. Nothing here asks for a change before the owning plan is outlined; each item asks that the plan states the answer so the clients can build against it.

1. The accepted follow-up of ended work returns no entry (PLAN-CL-76 deliverable 5, the `follow_up` outcome of `start.open`).
The clients' mock answers the accept with a boolean (`StartRegistry.openFollowUp`), and the specification defines no richer result (`state-catalogue.adoc:138`, `state-catalogue/09-bootstrap-and-lessons.adoc:32,46`). The web app can only tell the operator that a plan is being started in the project. Please state in the plan what the accept returns: the new entry's id, the event the entry announces itself with, and the listing a client reads to find it. The clients' half that needs none of this (the ended chat as the shared Chat, a composer that works, the follow-up accepted as today) is staged on our side as PLAN-260 and does not wait.

2. The project setup run has no chat subject.
The setup question is a decision of the project's workspace (`state-catalogue.adoc:91`), but the setup run's state names no question id and carries no chat link, and a run before its enrolment has an onboarding id and no project id. Please state whether the setup chat is the decision chat of the setup question (then the run's state must name the question id and the subject it belongs to, before and after the enrolment), or carries a `chat` link the client follows (the smaller change for the clients), what its scope and role are (the machine scope's decision offers no chat: `POST .../chat` there is refused `act_not_available`), and what `chat_disabled_reason` says while no subject exists. The setup state machine (`domain-extensions/04-setup-state-machine.adoc:139`) is where the question is raised. We found no plan of this epic that names it.

3. The draft's and the review's chats have no wire address.
`decomposition.chat` and `review.chat` are called states (`state-catalogue/17-epic-decomposition-and-review.adoc:69,192`), and PLAN-CL-10 and PLAN-CL-11 leave the chat out as adjacent to PLAN-CL-75/76. The runtime model names the `.../chat` routes of a plan, an epic, an entry, a decision and ended work only (`runtime-model/01-processes-and-transport.adoc:179,289-300`). Please state whether the two chats have an address of their own (below the epic, with the item or the register as the scope) or are the epic's `.../chat` with the draft or the review as the subject's scope, so the clients' route builders (`ChatRoutes`) and the daemon routes (owed to plan-marshall-mcp by PLAN-CL-75) agree.

Where it is read: the clients' brief is `.plan/orchestrator/ui-improvements/briefs/engine-chat-contract-work-package.md` (Parts A, B and D) in pm-mcp-clients, written 2026-11-23 and extended 2026-12-09; its Parts B (proposal states `refused`/`reject`, the line keys for the conflict and lapse notices) are not repeated here. The daemon's runtime model is in plan-marshall-documentation; the routes are plan-marshall-mcp's, so the same three questions go to its owner once the plan states the engine's answer.
