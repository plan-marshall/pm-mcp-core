/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.unit;

import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import de.planmarshall.core.role.EffectiveRole;
import de.planmarshall.core.role.EffortValue;
import de.planmarshall.core.role.RoleArtifact;
import de.planmarshall.core.role.RoleClass;
import de.planmarshall.core.role.RoleForm;
import de.planmarshall.core.role.RoleResolution;
import de.planmarshall.core.role.RoleResolver;
import de.planmarshall.core.role.RoleSet;
import de.planmarshall.core.role.RoleSetLoader;
import de.planmarshall.core.role.RoleSets;
import de.planmarshall.core.spi.AwaitedEvent;
import de.planmarshall.core.spi.CycleMeasure;
import de.planmarshall.core.spi.FreeParam;
import de.planmarshall.core.spi.OutcomeClass;
import de.planmarshall.core.spi.Primitive;
import de.planmarshall.core.spi.PrimitiveOutcome;
import de.planmarshall.core.spi.PrimitiveRegistry;
import de.planmarshall.core.spi.PrimitiveResult;
import de.planmarshall.core.spi.WorkflowExecutionContext;
import de.planmarshall.workflow.ast.InputType;
import de.planmarshall.workflow.ast.UnitOrigin;
import de.planmarshall.workflow.ast.WorkflowDefinition;
import de.planmarshall.workflow.dsl.ParseResult;
import de.planmarshall.workflow.dsl.WorkflowParser;
import de.planmarshall.workflow.model.SkillCatalogue;
import de.planmarshall.workflow.plan.CompositionRequest;
import de.planmarshall.workflow.plan.PlanFacts;
import de.planmarshall.workflow.plan.PlanInstanceHeader;
import de.planmarshall.workflow.unit.UnitValidation.Environment;
import de.planmarshall.workflow.unit.UnitValidation.Request;
import de.planmarshall.workflow.unit.UnitValidation.Target;
import de.planmarshall.workflow.verify.ConfigKeyRegistry;
import de.planmarshall.workflow.verify.FactKindRegistry;
import de.planmarshall.workflow.verify.InvariantFixtures;
import de.planmarshall.workflow.verify.QuestionClassRegistry;
import de.planmarshall.workflow.verify.SchemaRegistry;

/**
 * The fixtures of the process-designer tests: the fixture units of the invariant and unit-loader tests extended by the
 * three missing axis variants so that every declaration schema has a default unit, the fixture context over a registry
 * that carries one free-parameter primitive, an effective role set with two roles, a role resolver that defines every
 * role as read-only, a skill catalogue that resolves every URI and the dry-run facts.
 */
final class DesignerFixtures {

    /** The runtime version the catalogue tests pass. */
    static final String RUNTIME_VERSION = "0.1.0";

    /** A configuration digest the header schema accepts. */
    static final String CONFIG_HASH = "0".repeat(64);

    /** The Phase 5 verification steps of the fixture plan. */
    static final List<String> VERIFICATION_STEPS = List.of("verify:quality-gate", "verify:module-tests");

    /** The Phase 6 finalize steps of the fixture plan. */
    static final List<CompositionRequest.Step> FINALIZE_STEPS = List.of(
            new CompositionRequest.Step("default:finalize-step-simplify", 5),
            new CompositionRequest.Step("default:pre-push-quality-gate", 10),
            new CompositionRequest.Step("default:push", 11),
            new CompositionRequest.Step("default:create-pr", 20),
            new CompositionRequest.Step("default:ci-verify", 22),
            new CompositionRequest.Step("default:automatic-review", 30),
            new CompositionRequest.Step("default:analysis-roundtrip", 40),
            new CompositionRequest.Step("default:branch-cleanup", 70),
            new CompositionRequest.Step("default:lessons-capture", 991),
            new CompositionRequest.Step("default:emit-landing", 1000),
            new CompositionRequest.Step("default:archive-plan", 1100));

    private DesignerFixtures() {
    }

    /**
     * @return the fixture registry with the free-parameter primitive and the primitives of the invariant fixtures
     */
    static PrimitiveRegistry registry() {
        var primitives = new ArrayList<Primitive<?, ?>>();
        primitives.add(messagePrimitive());
        var base = InvariantFixtures.registry();
        for (var id : base.ids()) {
            base.find(id).ifPresent(primitives::add);
        }
        return new PrimitiveRegistry(primitives);
    }

    @SuppressWarnings("unchecked")
    private static Primitive<MessageParams, MessageOutcome> messagePrimitive() {
        Primitive<MessageParams, MessageOutcome> message = createMock(Primitive.class);
        expect(message.id()).andReturn("designer.message").anyTimes();
        expect(message.parameterType()).andReturn(MessageParams.class).anyTimes();
        expect(message.outcomeType()).andReturn(MessageOutcome.class).anyTimes();
        expect(message.awaitedEvent()).andReturn(AwaitedEvent.NONE).anyTimes();
        expect(message.producedArtifacts()).andReturn(Set.of()).anyTimes();
        expect(message.requiredArtifacts()).andReturn(Set.of()).anyTimes();
        expect(message.waivableGates()).andReturn(Set.of()).anyTimes();
        expect(message.enqueuesJob()).andReturn(false).anyTimes();
        expect(message.cycleMeasure()).andReturn(CycleMeasure.NONE).anyTimes();
        expect(message.exhaustionOutcome()).andReturn(Optional.empty()).anyTimes();
        expect(message.execute(anyObject(WorkflowExecutionContext.class), anyObject(MessageParams.class)))
                .andReturn(new PrimitiveResult<>(MessageOutcome.DONE, Map.of(), null)).anyTimes();
        replay(message);
        return message;
    }

    /** The one configuration key of the fixture context, whose values a {@code depends_on_config} clause may name. */
    static final ConfigKeyRegistry.ConfigKey GUARD_KEY = new ConfigKeyRegistry.ConfigKey("project.review.mode",
            new InputType.Enumeration(List.of("strict", "lenient")), true);

    /**
     * @return the verification context over the fixture registries and the fixture entity unit
     */
    static VerificationContext context() {
        return context(ConfigKeyRegistry.of(List.of(GUARD_KEY)));
    }

    /**
     * @param configKeys the keys of the closed configuration the context carries
     * @return the verification context over the fixture registries, the given keys and the fixture entity unit
     */
    static VerificationContext context(ConfigKeyRegistry configKeys) {
        return new VerificationContext(registry(), InvariantFixtures.entityKinds(), QuestionClassRegistry.defaults(),
                SchemaRegistry.defaults(), configKeys, FactKindRegistry.empty(),
                List.of(InvariantFixtures.entityUnit()));
    }

    /**
     * @return the fixture default units extended by the three missing axis variants
     */
    static Map<String, WorkflowDefinition> defaultUnits() {
        var units = new LinkedHashMap<>(UnitFixtures.defaultUnits());
        units.put("method.tests-after", parse("method-tests-after.pmwf",
                variant(InvariantFixtures.read("method-test-first.pmwf"), "method.test-first", "method.tests-after",
                        "tests_first", "declaration")));
        units.put("ask.key-points", parse("ask-key-points.pmwf",
                askVariant("ask.every-phase", "ask.key-points", "[]", "true", "false")));
        units.put("ask.questions-only", parse("ask-questions-only.pmwf",
                askVariant("ask.every-phase", "ask.questions-only", "[]", "false", "true")));
        return units;
    }

    private static String variant(String text, String oldId, String newId, String oldOrder, String newOrder) {
        var next = text.replace("name: " + oldId, "name: " + newId);
        next = next.replace("workflow " + oldId, "workflow " + newId);
        next = next.replace("declare order = " + oldOrder, "declare order = " + newOrder);
        next = next.replace(oldId.replace('.', '-') + ".", newId.replace('.', '-') + ".");
        return next;
    }

    private static String askVariant(String oldId, String newId, String waitAfter, String outlineReview,
            String selfMerge) {
        var text = InvariantFixtures.read(oldId.replace('.', '-') + ".pmwf");
        var next = text.replace("name: " + oldId, "name: " + newId);
        next = next.replace("workflow " + oldId, "workflow " + newId);
        next = next.replace(oldId.replace('.', '-') + ".", newId.replace('.', '-') + ".");
        next = next.replace("declare wait_after = [init, refine, plan, execute]",
                "declare wait_after = " + waitAfter);
        next = next.replace("declare outline_review = true", "declare outline_review = " + outlineReview);
        next = next.replace("declare self_merge = false", "declare self_merge = " + selfMerge);
        return next;
    }

    private static WorkflowDefinition parse(String file, String text) {
        return assertInstanceOf(ParseResult.Parsed.class,
                WorkflowParser.parse(file, text, UnitOrigin.DEFAULT), "the fixture variant parses").definition();
    }

    /**
     * @return the resolver over the fixture defaults at the compiled level only
     */
    static UnitResolver resolver() {
        return resolver(Map.of(), Map.of());
    }

    /**
     * @param machine the machine-level copies
     * @param project the project-level copies
     * @return the resolver over the fixture defaults and the copies
     */
    static UnitResolver resolver(Map<String, WorkflowDefinition> machine,
            Map<String, WorkflowDefinition> project) {
        return assertInstanceOf(UnitResolver.Accepted.class,
                UnitResolver.of(defaultUnits(), UnitLoadResult.verified(machine),
                        UnitLoadResult.verified(project)), "the fixture levels build a resolver").resolver();
    }

    /**
     * @return the effective role set of the fixture: two shipped roles
     */
    static RoleSet roles() {
        var shipped = new LinkedHashMap<String, RoleSets.ShippedRole>();
        shipped.put("worker", new RoleSets.ShippedRole(roleJson("worker", "writer")));
        shipped.put("reviewer", new RoleSets.ShippedRole(roleJson("reviewer", "read_only")));
        return RoleSetLoader.load(RoleSets.of(shipped));
    }

    /**
     * @return an effective role set with one shipped role
     */
    static RoleSet singleRole() {
        return RoleSetLoader.load(RoleSets.of(Map.of("worker", new RoleSets.ShippedRole(roleJson("worker", "writer")))));
    }

    private static byte[] roleJson(String name, String roleClass) {
        return """
                {"format_version":1,"name":"%s","description":"A role written for the designer tests.",
                 "class":"%s","tools":[],"harness":"opencode","model":"model","effort":"high",
                 "form":"fresh","count":1,"skills":["skill://pm/role/%s/SKILL.md"],
                 "budget_floor_seconds":300}
                """.formatted(name, roleClass, name).getBytes(StandardCharsets.UTF_8);
    }

    /**
     * @return a role resolver that defines every role as read-only
     */
    static RoleResolver roleResolver() {
        return role -> new RoleResolution.Defined(effectiveRole(role));
    }

    private static EffectiveRole effectiveRole(String role) {
        var artifact = RoleArtifact.builder().formatVersion(1).name(role).description("A role of the fixture")
                .roleClass(RoleClass.READ_ONLY).tools(List.of()).harness("opencode").model("model-" + role)
                .effort(new EffortValue(null)).form(RoleForm.FRESH).count(1)
                .skills(List.of("skill://pm/role/" + role + "/SKILL.md")).budgetFloorSeconds(300)
                .offTrack(Map.of()).build();
        return EffectiveRole.builder().artifact(artifact).harness("opencode").model("model-" + role)
                .effort(new EffortValue(null)).skills(List.of()).harnessVersion("0.0").questions(
                new RoleArtifact.Questions(0, 0)).offTrack(Map.of()).contextBudgetTokens(100_000)
                .profileDigest("sha256:" + "0".repeat(64)).build();
    }

    /**
     * @return a skill catalogue resolving every URI
     */
    static SkillCatalogue skills() {
        return uri -> true;
    }

    /**
     * @return the dry-run plan facts of a deep full-posture plan with a push remote and a Sonar integration
     */
    static PlanFacts facts() {
        return PlanFacts.builder().lane(PlanInstanceHeader.Lane.DEEP).posture(PlanInstanceHeader.Posture.FULL)
                .configuration("integrations.sonar", "sonarcloud").configuration("derived.push_remote", "origin")
                .build();
    }

    /**
     * @param projectId the project identifier
     * @param resolver  the project's resolver
     * @return the project environment of the fixture
     */
    static Environment project(String projectId, UnitResolver resolver) {
        return Environment.builder().projectId(projectId).resolver(resolver).roles(roleResolver())
                .skills(skills()).facts(facts()).configHash(CONFIG_HASH).build();
    }

    /**
     * @param name   the unit name
     * @param text   the unit text
     * @param origin the origin
     * @param target the target
     * @return the validation request of the fixture
     */
    static Request validationRequest(String name, String text, UnitOrigin origin, Target target) {
        return Request.builder().kind(UnitNames.Kind.WORKFLOW).name(name).text(text).origin(origin).target(target)
                .context(context()).defaultRoster(InvariantFixtures.defaultRoster())
                .verificationSteps(VERIFICATION_STEPS).finalizeSteps(FINALIZE_STEPS).build();
    }

    /** The parameter record of the fixture primitive. */
    record MessageParams(@FreeParam(minLength = 1, maxLength = 80) String message) {
    }

    /** The outcome enum of the fixture primitive. */
    enum MessageOutcome implements PrimitiveOutcome {
        /** The message was delivered. */
        DONE("done");

        private final String wireName;

        MessageOutcome(String wireName) {
            this.wireName = wireName;
        }

        @Override
        public String wireName() {
            return wireName;
        }

        @Override
        public OutcomeClass outcomeClass() {
            return OutcomeClass.SUCCESS;
        }
    }
}
