/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.model;

import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.capture;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.expectLastCall;
import static org.easymock.EasyMock.getCurrentArguments;
import static org.easymock.EasyMock.newCapture;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;


import org.easymock.Capture;
import org.easymock.CaptureType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.queue.QueueTaskRecord;
import de.planmarshall.core.role.EffectiveRole;
import de.planmarshall.core.role.RoleCatalog;
import de.planmarshall.core.role.RoleClass;
import de.planmarshall.core.role.RoleForm;
import de.planmarshall.core.role.RoleResolution;
import de.planmarshall.core.role.RoleResolver;
import de.planmarshall.core.role.RoleValidationReason;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.workflow.testing.generators.WorkflowGenerators;

/**
 * The one model caller of {@code model-work/01-roles-and-configuration.adoc#model-caller}: Resolve, Qualify, Available,
 * Queue, Serve in that order; the {@code judge}, the {@code steward} and the {@code kit-labeller} skip Qualify and are
 * queued without a qualification record; the task's own scope picks the machine or the project lookup; a task closed
 * without an attempt carries {@code role_undefined}, {@code class_mismatch}, {@code role_unqualified} or
 * {@code role_unavailable}.
 */
@EnableGeneratorController
@DisplayName("The model caller")
class ModelCallerTest {

    // The fixture state id and the fixture role name are the keys the caller is exercised with.
    private static final String STATE = "implement.envelope-3";
    private static final String IMPLEMENT = "implement";
    private static final String JUDGE = RoleCatalog.JUDGE;
    private static final String STEWARD = RoleCatalog.STEWARD;

    @Test
    @DisplayName("a qualified fresh role is queued with its effective configuration")
    void qualifiedRoleIsQueued() {
        var role = ModelFixtures.role(IMPLEMENT, RoleClass.WRITER, RoleForm.FRESH);
        var fixtures = new Fixtures(Map.of(IMPLEMENT, role));
        fixtures.qualifies(IMPLEMENT, RoleForm.FRESH);

        var result = fixtures.caller.call(job("task", IMPLEMENT, false));

        var queued = (ModelCallResult.Queued) result;
        var request = fixtures.enqueued().getFirst();
        assertAll(
                () -> assertEquals(ModelFixtures.QUEUE_TASK, queued.queueTaskId(),
                        "the queued task carries the queue id"),
                () -> assertEquals(IMPLEMENT, queued.role(), "the queue names the implementing role"),
                () -> assertEquals(RoleForm.FRESH, queued.form(), "the queued role runs in the fresh form"),
                () -> assertFalse(queued.formDowngraded(), "the fresh role keeps its own form"),
                () -> assertEquals(role.configurationDigest(), request.configurationDigest(),
                        "the queued task carries the configuration digest"),
                () -> assertEquals(role.qualificationDigest(), fixtures.digests().getFirst(),
                        "the lookup is asked with the role's digest"),
                () -> assertEquals(ModelFixtures.HARNESS, request.harness(), "the queued task names the harness"),
                () -> assertEquals(ModelFixtures.MODEL, request.model(), "the queued task names the model"),
                () -> assertEquals(STATE, request.stateId(), "the queued task carries the state id"),
                () -> assertFalse(request.consultation(), "a model job is not a consultation"),
                () -> assertEquals(IMPLEMENT, fixtures.looked().getFirst(),
                        "the qualification lookup is asked for the role"));
    }

    @Test
    @DisplayName("a qualified warm role is downgraded to fresh when only the fresh form qualifies")
    void warmRoleIsDowngraded() {
        var fixtures = new Fixtures(Map.of(IMPLEMENT,
                ModelFixtures.role(IMPLEMENT, RoleClass.WRITER, RoleForm.WARM)));
        fixtures.qualifies(IMPLEMENT, RoleForm.FRESH);

        var queued = (ModelCallResult.Queued) fixtures.caller.call(job("task", IMPLEMENT, false));

        assertAll(
                () -> assertEquals(RoleForm.FRESH, queued.form(), "the downgraded role runs fresh"),
                () -> assertTrue(queued.formDowngraded(), "the warm role is downgraded to fresh"),
                () -> assertEquals(RoleForm.FRESH, fixtures.enqueued().getFirst().form(),
                        "the queue receives the fresh form"));
    }

    @Test
    @DisplayName("a role without a qualification record closes role_unqualified")
    void unqualifiedRoleCloses() {
        var fixtures = new Fixtures(Map.of(IMPLEMENT,
                ModelFixtures.role(IMPLEMENT, RoleClass.WRITER, RoleForm.FRESH)));

        var result = (ModelCallResult.Closed) fixtures.caller.call(job("task", IMPLEMENT, false));

        assertAll(
                () -> assertEquals("role_unqualified", result.reason(),
                        "the missing record closes role_unqualified"),
                () -> assertTrue(fixtures.enqueued().isEmpty(), "an unqualified role is never queued"),
                () -> assertEquals("role_unqualified", fixtures.closed().getFirst().reason(),
                        "the close carries the same reason"));
    }

    @Test
    @DisplayName("an absent role closes role_undefined without a validation reason")
    void absentRoleCloses() {
        var fixtures = new Fixtures(Map.of());

        var result = (ModelCallResult.Closed) fixtures.caller.call(job("task", IMPLEMENT, false));

        assertAll(
                () -> assertEquals("role_undefined", result.reason(), "an absent role closes role_undefined"),
                () -> assertNull(result.validationReason(), "an absent role carries no validation reason"),
                () -> assertTrue(fixtures.enqueued().isEmpty(), "an undefined role is never queued"));
    }

    @Test
    @DisplayName("an invalid role closes role_undefined naming the reason")
    void invalidRoleClosesWithReason() {
        var detail = WorkflowGenerators.identifiers(10, 40).next();
        RoleResolver refusing = name -> new RoleResolution.Undefined(name,
                RoleValidationReason.MODEL_NOT_ALLOWED, detail);
        var fixtures = new Fixtures(refusing, ModelFixtures.resolver(Map.of()));

        var result = (ModelCallResult.Closed) fixtures.caller.call(job("task", IMPLEMENT, false));

        assertAll(
                () -> assertEquals("role_undefined", result.reason(), "the absent role still closes undefined"),
                () -> assertEquals(RoleValidationReason.MODEL_NOT_ALLOWED, result.validationReason(),
                        "the closed result names the validation reason"));
    }

    @Nested
    @DisplayName("the reply of a chat")
    class ChatReply {

        // The state id and the kind are the contract of the chat sub-workflow; the routed role is the plan's.
        private static final String REPLAN = "replan";

        private ModelJob chat() {
            return ModelJob.forModelJob(planScope(), "chat.reply", "chat-reply-1", RoleUse.CHAT_REPLY, REPLAN);
        }

        @Test
        @DisplayName("a writer role is queued narrowed to read_only and asked in the warm form, whatever its own")
        void writerRoleIsNarrowedAndWarm() {
            var fixtures = new Fixtures(Map.of(REPLAN, ModelFixtures.role(REPLAN, RoleClass.WRITER, RoleForm.FRESH)));
            fixtures.qualifies(REPLAN, RoleForm.WARM);

            var queued = assertInstanceOf(ModelCallResult.Queued.class, fixtures.caller.call(chat()),
                    "a writer role of a chat is queued");

            assertAll("the queued reply",
                    () -> assertEquals(RoleClass.READ_ONLY, fixtures.enqueued().getFirst().narrowedClass(),
                            "the task runs with the read_only class"),
                    () -> assertEquals(List.of(RoleForm.WARM), fixtures.asked.getValues(),
                            "the qualification is asked for the warm form"),
                    () -> assertEquals(RoleForm.WARM, queued.form(), "the chat is served warm"),
                    () -> assertFalse(queued.formDowngraded(), "a warm qualification is no downgrade"));
        }

        @Test
        @DisplayName("a role that qualifies only fresh serves the chat fresh and records form_downgraded")
        void freshOnlyQualificationIsADowngrade() {
            var fixtures = new Fixtures(Map.of(REPLAN,
                    ModelFixtures.role(REPLAN, RoleClass.READ_ONLY, RoleForm.FRESH)));
            fixtures.qualifies(REPLAN, RoleForm.FRESH);

            var queued = assertInstanceOf(ModelCallResult.Queued.class, fixtures.caller.call(chat()),
                    "a fresh-only role of a chat is queued");

            assertAll("the downgraded reply",
                    () -> assertEquals(RoleForm.FRESH, queued.form(), "the chat is served fresh per turn"),
                    () -> assertTrue(queued.formDowngraded(), "the task records form_downgraded"),
                    () -> assertNull(fixtures.enqueued().getFirst().narrowedClass(),
                            "a read_only role is not narrowed"));
        }

        @Test
        @DisplayName("a chat about ended work is asked fresh, which is no downgrade")
        void endedWorkIsServedFresh() {
            var fixtures = new Fixtures(Map.of(REPLAN, ModelFixtures.role(REPLAN, RoleClass.WRITER, RoleForm.WARM)));
            fixtures.qualifies(REPLAN, RoleForm.FRESH);
            var ended = ModelJob.forEndedChat(planScope(), "chat.reply", "chat-reply-1", REPLAN);

            var queued = assertInstanceOf(ModelCallResult.Queued.class, fixtures.caller.call(ended),
                    "the reply about ended work is queued");

            assertAll("the fresh reply",
                    () -> assertEquals(List.of(RoleForm.FRESH), fixtures.asked.getValues(),
                            "the qualification is asked for the fresh form"),
                    () -> assertEquals(RoleForm.FRESH, queued.form(), "ended work is served fresh"),
                    () -> assertFalse(queued.formDowngraded(), "fresh by rule is no downgrade"),
                    () -> assertEquals(RoleClass.READ_ONLY, fixtures.enqueued().getFirst().narrowedClass(),
                            "the writer role is narrowed here too"));
        }

        @Test
        @DisplayName("a zero_tool role of a chat closes class_mismatch")
        void zeroToolRoleCloses() {
            var fixtures = new Fixtures(Map.of(REPLAN,
                    ModelFixtures.role(REPLAN, RoleClass.ZERO_TOOL, RoleForm.FRESH)));

            var closed = assertInstanceOf(ModelCallResult.Closed.class, fixtures.caller.call(chat()),
                    "a zero_tool role of a chat is closed");

            assertEquals("class_mismatch", closed.reason(), "a zero_tool role cannot serve a chat");
        }
    }

    @Test
    @DisplayName("a read_only role on the task kind closes class_mismatch")
    void classMismatchCloses() {
        var fixtures = new Fixtures(Map.of("review-code",
                ModelFixtures.role("review-code", RoleClass.READ_ONLY, RoleForm.FRESH)));

        var result = (ModelCallResult.Closed) fixtures.caller.call(job("task", "review-code", false));

        assertAll(
                () -> assertEquals("class_mismatch", result.reason(), "a read_only role cannot take a task"),
                () -> assertTrue(fixtures.enqueued().isEmpty(), "a class mismatch is never queued"));
    }

    @Test
    @DisplayName("a consulted zero_tool role closes class_mismatch")
    void consultedZeroToolCloses() {
        var fixtures = new Fixtures(Map.of("screener",
                ModelFixtures.role("screener", RoleClass.ZERO_TOOL, RoleForm.FRESH)));

        var result = (ModelCallResult.Closed) fixtures.caller.call(job("decision", "screener", true));

        assertEquals("class_mismatch", result.reason(), "a consulted zero_tool role mismatches");
    }

    @Test
    @DisplayName("a consultation is queued with its flag")
    void consultationIsQueued() {
        var fixtures = new Fixtures(Map.of("architecture",
                ModelFixtures.role("architecture", RoleClass.READ_ONLY, RoleForm.FRESH)));
        fixtures.qualifies("architecture", RoleForm.FRESH);

        var result = fixtures.caller.call(job("decision", "architecture", true));

        assertAll(
                () -> assertInstanceOf(ModelCallResult.Queued.class, result, "a consultation is queued"),
                () -> assertTrue(fixtures.enqueued().getFirst().consultation(),
                        "the queued consultation keeps its flag"));
    }

    @Test
    @DisplayName("a role whose start-failure guard holds closes role_unavailable")
    void unavailableRoleCloses() {
        var fixtures = new Fixtures(Map.of(IMPLEMENT,
                ModelFixtures.role(IMPLEMENT, RoleClass.WRITER, RoleForm.FRESH)));
        fixtures.qualifies(IMPLEMENT, RoleForm.FRESH);
        fixtures.holds(IMPLEMENT);

        var result = (ModelCallResult.Closed) fixtures.caller.call(job("task", IMPLEMENT, false));

        assertAll(
                () -> assertEquals("role_unavailable", result.reason(), "a held guard closes role_unavailable"),
                () -> assertTrue(fixtures.enqueued().isEmpty(), "an unavailable role is never queued"));
    }

    @Nested
    @DisplayName("skips Qualify")
    class SkipsQualify {

        @Test
        @DisplayName("a judge task is queued without a qualification record")
        void judgeIsQueued() {
            var fixtures = new Fixtures(Map.of(JUDGE,
                    ModelFixtures.role(JUDGE, RoleClass.ZERO_TOOL, RoleForm.FRESH)));

            var result = fixtures.caller.call(job("zero_tool", JUDGE, false));

            assertAll(
                    () -> assertInstanceOf(ModelCallResult.Queued.class, result, "the judge task is queued"),
                    () -> assertTrue(fixtures.looked().isEmpty(), "Qualify must be skipped"));
        }

        @Test
        @DisplayName("a steward task is queued from its machine configuration, not from the role resolver")
        void stewardIsQueued() {
            var harness = WorkflowGenerators.identifiers(5, 12).next();
            var model = WorkflowGenerators.identifiers(5, 12).next();
            var steward = ModelFixtures.roleIn(STEWARD, RoleClass.READ_ONLY, RoleForm.FRESH, harness, model);
            var artifactSteward = ModelFixtures.role(STEWARD, RoleClass.READ_ONLY, RoleForm.FRESH);
            var fixtures = new Fixtures(ModelFixtures.resolver(Map.of(STEWARD, artifactSteward)),
                    ModelFixtures.resolver(Map.of(STEWARD, steward)));

            var result = fixtures.caller.call(job("decision", STEWARD, false));

            assertAll(
                    () -> assertInstanceOf(ModelCallResult.Queued.class, result, "the steward task is queued"),
                    () -> assertTrue(fixtures.looked().isEmpty(), "Qualify must be skipped"),
                    () -> assertEquals(harness, fixtures.enqueued().getFirst().harness(),
                            "the steward runs on the machine harness"),
                    () -> assertEquals(model, fixtures.enqueued().getFirst().model(),
                            "the steward runs on the machine model"));
        }

        // Contract role name: the specification names the labeller role kit-labeller.
        @Test
        @DisplayName("a kit-labeller task is queued without a qualification record")
        void kitLabellerIsQueued() {
            var fixtures = new Fixtures(Map.of("kit-labeller",
                    ModelFixtures.role("kit-labeller", RoleClass.ZERO_TOOL, RoleForm.FRESH)));

            var result = fixtures.caller.call(job("zero_tool", "kit-labeller", false));

            assertAll(
                    () -> assertInstanceOf(ModelCallResult.Queued.class, result, "the labeller task is queued"),
                    () -> assertTrue(fixtures.looked().isEmpty(), "Qualify must be skipped"));
        }

        @Test
        @DisplayName("skipsQualification is false for the screener role")
        void skipsQualificationIsFalseForScreener() {
            assertFalse(ModelCaller.skipsQualification("screener"),
                    "the screener role must still be qualified");
        }

        @Test
        @DisplayName("skipsQualification is false for a custom role")
        void skipsQualificationIsFalseForACustomRole() {
            assertFalse(ModelCaller.skipsQualification(customRole()),
                    "a custom role must still be qualified");
        }

        @Test
        @DisplayName("skipsQualification is true for the named exempt roles")
        void skipsQualificationIsTrueForExemptRoles() {
            assertAll(
                    () -> assertTrue(ModelCaller.skipsQualification(RoleCatalog.JUDGE),
                            "the judge role skips qualification"),
                    () -> assertTrue(ModelCaller.skipsQualification(RoleCatalog.STEWARD),
                            "the steward role skips qualification"),
                    () -> assertTrue(ModelCaller.skipsQualification(RoleCatalog.KIT_LABELLER),
                            "the kit-labeller role skips qualification"));
        }

        // Contract role name in the matched control: the screener is none of the exempt roles.
        @Test
        @DisplayName("a screener task is still qualified")
        void screenerIsQualified() {
            var fixtures = new Fixtures(Map.of("screener",
                    ModelFixtures.role("screener", RoleClass.ZERO_TOOL, RoleForm.FRESH)));

            var result = (ModelCallResult.Closed) fixtures.caller.call(job("zero_tool", "screener", false));

            assertAll(
                    () -> assertEquals("role_unqualified", result.reason(),
                            "the unqualified screener closes"),
                    () -> assertEquals(List.of("screener"), fixtures.looked(),
                            "the screener is still looked up"));
        }

        @Test
        @DisplayName("a custom role is still qualified")
        void customRoleIsQualified() {
            var role = customRole();
            var fixtures = new Fixtures(Map.of(role,
                    ModelFixtures.role(role, RoleClass.WRITER, RoleForm.FRESH)));

            var result = (ModelCallResult.Closed) fixtures.caller.call(job("task", role, false));

            assertAll(
                    () -> assertEquals("role_unqualified", result.reason(),
                            "the unqualified custom role closes"),
                    () -> assertEquals(List.of(role), fixtures.looked(),
                            "the custom role is still looked up"));
        }

        @Test
        @DisplayName("a kit-labeller task is resolved by the plan resolver, not the steward one")
        void kitLabellerUsesThePlanResolver() {
            var fixture = ModelFixtures.role("kit-labeller", RoleClass.ZERO_TOOL, RoleForm.FRESH);
            var otherHarness = WorkflowGenerators.identifiers(5, 12).next();
            var otherModel = WorkflowGenerators.identifiers(5, 12).next();
            var stewardSide = ModelFixtures.roleIn("kit-labeller", RoleClass.ZERO_TOOL, RoleForm.FRESH,
                    otherHarness, otherModel);
            var fixtures = new Fixtures(ModelFixtures.resolver(Map.of("kit-labeller", fixture)),
                    ModelFixtures.resolver(Map.of("kit-labeller", stewardSide)));
            fixtures.qualifies("kit-labeller", RoleForm.FRESH);

            fixtures.caller.call(job("zero_tool", "kit-labeller", false));

            assertAll(
                    () -> assertEquals(ModelFixtures.HARNESS, fixtures.enqueued().getFirst().harness(),
                            "the labeller keeps the plan resolver's harness"),
                    () -> assertEquals(ModelFixtures.MODEL, fixtures.enqueued().getFirst().model(),
                            "the labeller keeps the plan resolver's model"));
        }
    }

    @Nested
    @DisplayName("carries the scope")
    class CarriesTheScope {

        @Test
        @DisplayName("a plan task is queued with its plan scope")
        void planTaskIsQueuedWithItsScope() {
            var fixtures = new Fixtures(Map.of(IMPLEMENT,
                    ModelFixtures.role(IMPLEMENT, RoleClass.WRITER, RoleForm.FRESH)));
            fixtures.qualifies(IMPLEMENT, RoleForm.FRESH);
            var scope = new QueueTaskRecord.Scope(QueueTaskRecord.ScopeType.PLAN, planId());

            var result = fixtures.caller.call(job(scope, "task", IMPLEMENT, false));

            assertAll(
                    () -> assertInstanceOf(ModelCallResult.Queued.class, result, "the plan task must be queued"),
                    () -> assertEquals(scope, fixtures.enqueued().getFirst().scope(),
                            "the queued task carries the plan as its scope"));
        }

        @Test
        @DisplayName("a task of the workspace scope is queued with the workspace scope")
        void workspaceTaskIsQueued() {
            var fixtures = new Fixtures(Map.of(IMPLEMENT,
                    ModelFixtures.role(IMPLEMENT, RoleClass.WRITER, RoleForm.FRESH)));
            fixtures.qualifies(IMPLEMENT, RoleForm.FRESH);
            var scope = workspaceScope();

            var result = fixtures.caller.call(job(scope, "task", IMPLEMENT, false));

            assertAll(
                    () -> assertInstanceOf(ModelCallResult.Queued.class, result,
                            "the workspace task must be queued"),
                    () -> assertEquals(1, fixtures.enqueued().size(), "exactly one task is queued"),
                    () -> assertEquals(scope, fixtures.enqueued().getFirst().scope(),
                            "the queued workspace task keeps its scope"),
                    () -> assertTrue(fixtures.closed().isEmpty(), "a queued task is not also closed"));
        }

        @Test
        @DisplayName("a task of the workspace scope closes with the workspace scope")
        void workspaceTaskCloses() {
            var fixtures = new Fixtures(Map.of());
            var scope = workspaceScope();

            var result = (ModelCallResult.Closed) fixtures.caller.call(job(scope, "task", IMPLEMENT, false));

            assertAll(
                    () -> assertEquals("role_undefined", result.reason(), "the absent role closes role_undefined"),
                    () -> assertNull(result.validationReason(), "an absent role carries no validation reason"),
                    () -> assertEquals(1, fixtures.closed().size(), "exactly one task is closed"),
                    () -> assertEquals(scope, fixtures.closed().getFirst().scope(),
                            "the closed workspace task keeps its scope"),
                    () -> assertEquals("role_undefined", fixtures.closed().getFirst().reason(),
                            "the queue closes the task role_undefined"),
                    () -> assertTrue(fixtures.enqueued().isEmpty(), "a closed task is never queued"));
        }

        @Test
        @DisplayName("a consultation of the workspace scope is queued with the workspace scope")
        void workspaceConsultationIsQueued() {
            var fixtures = new Fixtures(Map.of("architecture",
                    ModelFixtures.role("architecture", RoleClass.READ_ONLY, RoleForm.FRESH)));
            fixtures.qualifies("architecture", RoleForm.FRESH);
            var scope = workspaceScope();

            var result = fixtures.caller.call(job(scope, "decision", "architecture", true));

            assertAll(
                    () -> assertInstanceOf(ModelCallResult.Queued.class, result,
                            "the workspace consultation is queued"),
                    () -> assertEquals(scope, fixtures.enqueued().getFirst().scope(),
                            "the workspace consultation keeps its scope"),
                    () -> assertTrue(fixtures.enqueued().getFirst().consultation(),
                            "the queued task keeps its consultation flag"));
        }
    }

    @Nested
    @DisplayName("the machine scope")
    class MachineScope {

        @Test
        @DisplayName("a machine task consults the machine qualification lookup")
        void machineTaskUsesMachineLookup() {
            var fixtures = new Fixtures(Map.of(IMPLEMENT,
                    ModelFixtures.role(IMPLEMENT, RoleClass.WRITER, RoleForm.WARM)));
            fixtures.qualifies(IMPLEMENT, RoleForm.WARM);
            fixtures.qualifiesOnMachine(IMPLEMENT, RoleForm.FRESH);

            var result = fixtures.caller.call(job(machineScope(), "task", IMPLEMENT, false));

            assertAll(
                    () -> assertInstanceOf(ModelCallResult.Queued.class, result, "the machine task is queued"),
                    () -> assertEquals(RoleForm.FRESH, ((ModelCallResult.Queued) result).form(),
                            "the machine lookup's form is used"),
                    () -> assertTrue(((ModelCallResult.Queued) result).formDowngraded(),
                            "the machine lookup downgrades the warm artifact"),
                    () -> assertTrue(fixtures.looked().isEmpty(), "the project lookup is not consulted"),
                    () -> assertEquals(List.of(IMPLEMENT), fixtures.machineLooked(),
                            "the machine lookup is consulted"));
        }

        @Test
        @DisplayName("an unqualified machine task closes role_unqualified with the machine scope")
        void unqualifiedMachineTaskCloses() {
            var fixtures = new Fixtures(Map.of(IMPLEMENT,
                    ModelFixtures.role(IMPLEMENT, RoleClass.WRITER, RoleForm.FRESH)));
            fixtures.qualifies(IMPLEMENT, RoleForm.FRESH);
            var scope = machineScope();

            var result = (ModelCallResult.Closed) fixtures.caller.call(job(scope, "task", IMPLEMENT, false));

            assertAll(
                    () -> assertEquals("role_unqualified", result.reason(),
                            "the unqualified machine task closes"),
                    () -> assertTrue(fixtures.enqueued().isEmpty(), "an unqualified task is never queued"),
                    () -> assertEquals(scope, fixtures.closed().getFirst().scope(),
                            "the closed machine task keeps the machine scope"),
                    () -> assertTrue(fixtures.looked().isEmpty(), "the project lookup is not consulted"),
                    () -> assertEquals(List.of(IMPLEMENT), fixtures.machineLooked(),
                            "the machine lookup is consulted"));
        }

        @Test
        @DisplayName("a project task still consults the project qualification lookup")
        void projectTaskUsesProjectLookup() {
            var fixtures = new Fixtures(Map.of(IMPLEMENT,
                    ModelFixtures.role(IMPLEMENT, RoleClass.WRITER, RoleForm.FRESH)));
            fixtures.qualifies(IMPLEMENT, RoleForm.FRESH);

            fixtures.caller.call(job(workspaceScope(), "task", IMPLEMENT, false));

            assertAll(
                    () -> assertEquals(List.of(IMPLEMENT), fixtures.looked(),
                            "the project lookup is consulted"),
                    () -> assertTrue(fixtures.machineLooked().isEmpty(),
                            "the machine lookup is not consulted"));
        }
    }

    private static ModelJob job(String entityKind, String role, boolean consultation) {
        return job(planScope(), entityKind, role, consultation);
    }

    private static ModelJob job(QueueTaskRecord.Scope scope, String entityKind, String role, boolean consultation) {
        var entity = "entity-" + WorkflowGenerators.identifiers(3, 12).next();
        return consultation
                ? ModelJob.consultation(scope, STATE, entity, role)
                : ModelJob.forModelJob(scope, STATE, entity, entityKind, role);
    }

    private static QueueTaskRecord.Scope planScope() {
        return new QueueTaskRecord.Scope(QueueTaskRecord.ScopeType.PLAN, planId());
    }

    private static QueueTaskRecord.Scope workspaceScope() {
        return new QueueTaskRecord.Scope(QueueTaskRecord.ScopeType.WORKSPACE, null);
    }

    private static QueueTaskRecord.Scope machineScope() {
        return new QueueTaskRecord.Scope(QueueTaskRecord.ScopeType.MACHINE, null);
    }

    private static String planId() {
        return "plan-" + CoreGenerators.lowerCaseWords(3, 12).next();
    }

    private static String customRole() {
        String role;
        do {
            role = "custom-" + CoreGenerators.lowerCaseWords(3, 10).next();
        } while (JUDGE.equals(role) || STEWARD.equals(role) || "kit-labeller".equals(role));
        return role;
    }

    /** One caller with its EasyMock task queue. */
    private static final class Fixtures {

        private final Capture<String> looked = newCapture(CaptureType.ALL);
        private final Capture<String> machineLooked = newCapture(CaptureType.ALL);
        private final Capture<String> digests = newCapture(CaptureType.ALL);
        private final Capture<RoleForm> asked = newCapture(CaptureType.ALL);
        private final Map<String, RoleForm> forms = new LinkedHashMap<>();
        private final Map<String, RoleForm> machineForms = new LinkedHashMap<>();
        private final Set<String> held = new HashSet<>();
        private final QualificationLookup qualifications = qualifications(looked, digests, asked, forms);
        private final QualificationLookup machineQualifications = qualifications(machineLooked,
                newCapture(CaptureType.ALL), newCapture(CaptureType.ALL), machineForms);
        private final AvailabilityGuard guard = guard();
        private final Capture<ModelQueue.Enqueue> enqueued = newCapture(CaptureType.ALL);
        private final Capture<ModelQueue.Close> closed = newCapture(CaptureType.ALL);
        private final ModelQueue queue;
        private final ModelCaller caller;

        private static QualificationLookup qualifications(Capture<String> capture, Capture<String> digests,
                Capture<RoleForm> asked, Map<String, RoleForm> forms) {
            QualificationLookup lookup = createMock(QualificationLookup.class);
            expect(lookup.qualifiedForm(capture(capture), capture(digests), capture(asked)))
                    .andAnswer(() -> Optional.ofNullable(forms.get((String) getCurrentArguments()[0]))).anyTimes();
            replay(lookup);
            return lookup;
        }

        private AvailabilityGuard guard() {
            AvailabilityGuard mock = createMock(AvailabilityGuard.class);
            expect(mock.holds(anyObject(String.class), anyObject(String.class)))
                    .andAnswer(() -> held.contains((String) getCurrentArguments()[0])).anyTimes();
            replay(mock);
            return mock;
        }

        private void qualifies(String role, RoleForm form) {
            forms.put(role, form);
        }

        private void qualifiesOnMachine(String role, RoleForm form) {
            machineForms.put(role, form);
        }

        private void holds(String role) {
            held.add(role);
        }

        private List<String> looked() {
            return looked.getValues();
        }

        private List<String> machineLooked() {
            return machineLooked.getValues();
        }

        private List<String> digests() {
            return digests.getValues();
        }

        private Fixtures(Map<String, EffectiveRole> roles) {
            this(ModelFixtures.resolver(roles), ModelFixtures.resolver(Map.of()));
        }

        private Fixtures(RoleResolver roles, RoleResolver steward) {
            queue = createMock(ModelQueue.class);
            expect(queue.enqueue(capture(enqueued)))
                    .andReturn(new ModelQueue.Queued(ModelFixtures.QUEUE_TASK)).anyTimes();
            queue.close(capture(closed));
            expectLastCall().anyTimes();
            replay(queue);
            this.caller = new ModelCaller(roles, steward, qualifications, machineQualifications, guard, queue);
        }

        private List<ModelQueue.Enqueue> enqueued() {
            return enqueued.getValues();
        }

        private List<ModelQueue.Close> closed() {
            return closed.getValues();
        }
    }
}
