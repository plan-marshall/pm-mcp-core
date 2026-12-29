envelope_version=1
sender_type=orchestrator
sender_id=shared-engine-order-2026-12-29
epic=pm-mcp-core-closure
kind=finding
created=2026-12-29T18:50:42Z

# PLAN-SE-02 and PLAN-SE-04 are emitted; PLAN-CL-121 and PLAN-CL-122 come after them

From the epic `pm-mcp-core-shared-engine`, 2026-12-29, read at `42d35319c`.

PLAN-CL-117 has landed, so PLAN-SE-02 (splits `WorkflowEngine`) and PLAN-SE-04 (splits `WorkflowValidator`) no longer wait and are emitted. PLAN-SE-01 runs already.

Shared files, from `corpus cross-check`, beside the two append-only documents:

- PLAN-CL-121 with PLAN-SE-02: `engine/WorkflowEngine.java`, `plan/InstanceComposition.java`, `InstanceVersionEngineTest.java`, `workflow-engine.adoc`.
- PLAN-CL-122 with PLAN-SE-04: `verify/WorkflowValidator.java`, `WorkflowValidatorTest.java`, `workflow-verify.adoc`.
- PLAN-CL-122 with PLAN-SE-02: `EngineFixtures.java`.

What it means for this epic:

- Both SE plans move code and change no behaviour; golden files pin every finding of the verifier and every status and history line of the engine. PLAN-CL-122 deliverable 1 changes a verdict (`cancel_landed` in the place of `abort_landed`), so its change also changes the golden files of PLAN-SE-04.
- Proposed order: PLAN-CL-122 after the landing of PLAN-SE-04, PLAN-CL-121 after the landing of PLAN-SE-02, each read again first, because `checkAbortTerminalTargeting` and the parts of `WorkflowEngine.Run` will stand in other classes.
- If one of them has to go first, say so before its emit: then the SE plan records its golden files behind it.
