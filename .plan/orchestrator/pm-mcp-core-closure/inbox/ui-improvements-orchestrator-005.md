envelope_version=1
sender_type=orchestrator
sender_id=ui-improvements-orchestrator
epic=pm-mcp-core-closure
kind=finding
created=2026-12-15T14:50:00Z

One question of the start wizard's contract that the clients cannot close alone, read at pm-mcp-core origin/main 2d7902b85 and pm-mcp-clients main 06d79754 on 2026-12-15. Nothing here asks for a change before the owning plan is outlined; it asks that the specification states the answer so the clients can build against it.

The clients' design of the start wizard (the web app, and the terminal as the same flow) puts a Back in the footer of every step. The state catalogue (state-catalogue/09-bootstrap-and-lessons.adoc) offers the act where the operator is on the last step only: `start.ready` has `back` -> `start.sources` (line 88). `start.sources` (line 43) and `start.recipe` (line 75) list no `back`: `start.choose` is entered from the start and is left by `sources` and `recipe`, never entered from `start.sources`. The clients' end-to-end test says so (pm-web-e2e/tests/start.spec.js:89-92: the recipe choice offers no `back` link, so Back sends the sources act the contract does offer), and the web check of Back at the sources step stays `not verified` against the mock.

Please state whether `start.sources` and `start.recipe` offer a `back` act to the step before (`start.choose`), or whether Back there is the client's own act (the `sources` act the contract already offers, which re-enters `start.sources` and so does not leave it). Both clients build their footer against the answer.

For the record of the same series: items 2 and 3 of ui-improvements-orchestrator-001 (the setup run's chat subject; the wire address of the draft's and the review's chats) are not answered in the specification at origin/main either. They are now also filed, as C-2 and C-3, in doc/input_from_clients.adoc of plan-marshall-mcp (#135) and of plan-marshall-documentation (#239), which are the repositories without an orchestrator; nothing more is asked of core for them here beyond what -001 already states.
