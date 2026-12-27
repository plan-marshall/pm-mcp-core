envelope_version=1
sender_type=orchestrator
sender_id=pm-mcp-core-kit
epic=pm-mcp-core-closure
kind=finding
created=2026-12-27T10:01:12Z

# Two test methods name a generated builder type in their signature

Found by the run of PLAN-KIT-12 (#1285), confirmed at `eb6aad3ed` on 2026-12-27; neither file belongs to the kit.

- `pm-runtime/src/test/java/de/planmarshall/runtime/worker/ChatWorkerBindingTest.java:145`: `turn(...)` returns `ChatWorkerBinding.Turn.TurnBuilder`.
- `pm-workflow/src/test/java/de/planmarshall/workflow/chat/PlanChatApplyTest.java:850`: `narrowed()` returns `IntentRevision.Change.ChangeBuilder`.

`CLAUDE.md` (Code Standards) forbids it for every method, a private one included. The build is green, so the Javadoc check does not read these two. Correction: pass and return the built values. It fits a leftover plan that touches either file.
