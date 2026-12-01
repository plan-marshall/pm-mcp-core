/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
/**
 * The deterministic scenario replay harness {@code pm-scenario} (PM-TEST-4), a test-scope part of this module:
 * JUnit, in process, against fixture units written for the test, without a live model.
 * <p>
 * A {@link de.planmarshall.workflow.scenario.ScenarioScript} is read from the text of a script in the test: a line
 * {@code scenario <name>}, the declaration of the scripted worker of each role, and one directive per line. The
 * harness runs the directives the engine and the task protocol support today: {@code start}, {@code complete_job},
 * {@code answer_question}, {@code assert_state}, {@code assert_outcome}, {@code assert_task_outcome},
 * {@code operator_do}, {@code worker_wait}, {@code worker_do}, {@code assert_worker_state}, {@code assert_refused},
 * the worker faults {@code kill_worker}, {@code stall_worker <seconds>}, {@code end_turn} and {@code kill_relay}, and
 * the runtime restart {@code restart_runtime}. Every other directive the specification names (the link directives,
 * the unqualified role, the instance version and the operator verbs) is refused by name with its line and the work
 * package that brings it; a word that is no directive at all is refused as unknown.
 * <p>
 * A fault applies the fact the supervisor reports for it at the deadline the fixture worker values give that fact (the
 * exit is observed at once), and fences the lost generation; the runtime restart rebuilds the engine, the task
 * protocol and the stores' objects over the same directory of the replay (ADR 010,
 * {@code pm-workflow/doc/adr/workflow-scenario/010-worker-faults-apply-the-supervisors-facts.adoc}).
 * <p>
 * The {@link de.planmarshall.workflow.scenario.ScenarioReplayRunner} replays a script against the real
 * {@link de.planmarshall.workflow.engine.WorkflowEngine} over the fixtures of
 * {@link de.planmarshall.workflow.scenario.ScenarioFixtures}, with the status store of the scope and the queue of the
 * replay in a temporary directory and without git. A task state is settled in one of two ways: the direct
 * {@link de.planmarshall.workflow.scenario.ScriptedFixtureWorker} of its role settles the queued task with the outcome
 * the script declares, or the {@link de.planmarshall.workflow.scenario.ScriptedProtocolWorker} of its role holds a
 * generation, waits at the real {@link de.planmarshall.workflow.task.TaskProtocol}, and acknowledges, submits or
 * reports infeasible through it; a role uses one of the two forms, never both. The runner keeps the bytes of the
 * status store and of the queue after every step; the determinism proof replays a script twice from empty stores and
 * compares them step by step.
 * <p>
 * Specification:
 * <ul>
 * <li>{@code plan-marshall-documentation/doc/specification/module-structure.adoc} (Test Placement)</li>
 * <li>{@code doc/specification/workflow-dsl/07-loop-back-diagrams-verification.adoc}</li>
 * </ul>
 */
package de.planmarshall.workflow.scenario;
