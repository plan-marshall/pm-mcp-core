/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.decision;

import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.anyString;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.getCurrentArguments;
import static org.easymock.EasyMock.replay;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;


import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.cuioss.test.generator.Generators;
import de.planmarshall.core.role.EffectiveRole;
import de.planmarshall.core.role.EffortValue;
import de.planmarshall.core.role.RoleArtifact;
import de.planmarshall.core.role.RoleClass;
import de.planmarshall.core.role.RoleForm;
import de.planmarshall.core.role.RoleResolution;
import de.planmarshall.core.role.RoleResolver;
import de.planmarshall.core.store.DecisionPart;
import de.planmarshall.core.store.DecisionPart.AnswerType;
import de.planmarshall.core.store.DecisionPart.DecisionKind;
import de.planmarshall.core.store.DecisionPart.PartOption;
import de.planmarshall.core.store.DecisionPart.Recommendation;
import de.planmarshall.core.store.DecisionPart.ValueSchema;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.QuestionEvent;
import de.planmarshall.core.store.QuestionRecord;
import de.planmarshall.core.store.RetryCounters;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.store.WorkflowStatusCodec;
import de.planmarshall.core.store.WorkflowStatusStore;
import de.planmarshall.workflow.ast.DecisionDeclaration;
import de.planmarshall.workflow.ast.SourceLocation;
import de.planmarshall.workflow.model.AvailabilityGuard;
import de.planmarshall.workflow.model.QualificationLookup;

/**
 * The role, part, declaration and scope fixtures of the quorum decision tests. The ids, reason codes and state ids
 * are the contract of the store and the state catalogue; the fixtures are written for these tests.
 */
@UtilityClass
class QuorumFixtures {

    static final String QUESTION = "Q-001";
    static final String SECOND_QUESTION = "Q-002";
    static final Instant AT = Instant.parse("2026-12-20T10:00:00Z");

    static EffectiveRole role(String name, RoleClass roleClass, RoleForm form, String harness, String model,
            @Nullable String weightsIdentity) {
        var artifact = new RoleArtifact(1, name, Generators.letterStrings(10, 40).next(), roleClass, List.of(),
                harness, model, new EffortValue("high"), form, 1,
                List.of("skill://pm/role/" + name + "/SKILL.md"), null, 0, null,
                new RoleArtifact.Questions(0, 0), Map.of());
        return new EffectiveRole(artifact, harness, model, new EffortValue("high"), List.of(), "1.0",
                weightsIdentity, new RoleArtifact.Questions(0, 0), Map.of(), 400_000, null,
                "sha256:" + "0".repeat(64));
    }

    static EffectiveRole readOnly(String name, String model) {
        return role(name, RoleClass.READ_ONLY, RoleForm.FRESH, "opencode", model, null);
    }

    static RoleResolver resolver(Map<String, EffectiveRole> roles) {
        RoleResolver resolver = createMock(RoleResolver.class);
        expect(resolver.resolve(anyString())).andAnswer(() -> {
            var name = (String) getCurrentArguments()[0];
            return roles.containsKey(name) ? new RoleResolution.Defined(roles.get(name))
                    : new RoleResolution.Undefined(name, null, "absent from the effective role set");
        }).anyTimes();
        replay(resolver);
        return resolver;
    }

    static RoleResolver resolverOf(EffectiveRole... roles) {
        var map = new LinkedHashMap<String, EffectiveRole>();
        for (var role : roles) {
            map.put(role.artifact().name(), role);
        }
        return resolver(map);
    }

    static QualificationLookup qualified() {
        QualificationLookup lookup = createMock(QualificationLookup.class);
        expect(lookup.qualifiedForm(anyString(), anyString(), anyObject()))
                .andAnswer(() -> Optional.of((RoleForm) getCurrentArguments()[2])).anyTimes();
        replay(lookup);
        return lookup;
    }

    static QualificationLookup unqualified() {
        QualificationLookup lookup = createMock(QualificationLookup.class);
        expect(lookup.qualifiedForm(anyString(), anyString(), anyObject())).andReturn(Optional.empty()).anyTimes();
        replay(lookup);
        return lookup;
    }

    static QualificationLookup qualifiedExcept(Set<String> unqualified) {
        QualificationLookup lookup = createMock(QualificationLookup.class);
        expect(lookup.qualifiedForm(anyString(), anyString(), anyObject())).andAnswer(() -> {
            var role = (String) getCurrentArguments()[0];
            return unqualified.contains(role) ? Optional.empty()
                    : Optional.of((RoleForm) getCurrentArguments()[2]);
        }).anyTimes();
        replay(lookup);
        return lookup;
    }

    static AvailabilityGuard noGuard() {
        AvailabilityGuard guard = createMock(AvailabilityGuard.class);
        expect(guard.holds(anyString(), anyString())).andReturn(false).anyTimes();
        replay(guard);
        return guard;
    }

    static AvailabilityGuard guardHolds(Set<String> holding) {
        AvailabilityGuard guard = createMock(AvailabilityGuard.class);
        expect(guard.holds(anyString(), anyString()))
                .andAnswer(() -> holding.contains((String) getCurrentArguments()[0])).anyTimes();
        replay(guard);
        return guard;
    }

    static PartOption option(String key, String label) {
        return new PartOption(key, label, Generators.letterStrings(10, 60).next(),
                Generators.letterStrings(10, 60).next());
    }

    static DecisionPart onePart(String questionId, String recommended, int confidence, String rationale,
            DecisionKind kind, PartOption... options) {
        return DecisionPart.builder().questionId(questionId)
                .questionText(Generators.letterStrings(20, 80).next())
                .decisionKind(kind).answerType(AnswerType.ONE).options(List.of(options))
                .recommendation(new Recommendation(recommended, confidence, rationale))
                .ownWords(false).note(false).delegation(false).build();
    }

    static DecisionPart onePart(String questionId, String recommended) {
        return onePart(questionId, recommended, 95, Generators.letterStrings(10, 60).next(), DecisionKind.APPROACH,
                option("beta", "Beta"), option("alpha", "Alpha"));
    }

    static DecisionPart onePartWithRecommendedFirst(String questionId) {
        return onePart(questionId, "zulu", 95, Generators.letterStrings(10, 60).next(), DecisionKind.APPROACH,
                option("zulu", "Zulu"), option("alpha", "Alpha"), option("middle", "Middle"));
    }

    static DecisionPart severalPart(String questionId, String recommended) {
        return DecisionPart.builder().questionId(questionId)
                .questionText(Generators.letterStrings(20, 80).next())
                .decisionKind(DecisionKind.APPROACH).answerType(AnswerType.SEVERAL)
                .options(List.of(option("alpha", "Alpha"), option("beta", "Beta"), option("gamma", "Gamma")))
                .recommendation(new Recommendation(recommended, 95,
                        Generators.letterStrings(10, 60).next()))
                .ownWords(false).note(false).delegation(false).build();
    }

    static DecisionPart valuePart(String questionId) {
        return DecisionPart.builder().questionId(questionId)
                .questionText(Generators.letterStrings(20, 80).next())
                .decisionKind(DecisionKind.APPROACH).answerType(AnswerType.VALUE)
                .options(List.of()).valueSchema(new ValueSchema.IntegerRange(1, 5))
                .recommendation(null).ownWords(false).note(false).delegation(false).build();
    }

    static DecisionDeclaration.Quorum quorum(List<String> roles, int score) {
        return new DecisionDeclaration.Quorum(roles, score,
                new SourceLocation("adjudicate-decisions.pmwf", 17, 1));
    }

    static Map<String, DecisionDeclaration> declarations(DecisionDeclaration... declarations) {
        var map = new LinkedHashMap<String, DecisionDeclaration>();
        var kinds = DecisionDeclaration.DECISION_KINDS;
        var index = 0;
        for (var declaration : declarations) {
            map.put(kinds.get(index++), declaration);
        }
        return map;
    }

    static JournalScope createdScope(Path root, String planId) {
        JournalScope scope;
        try {
            scope = JournalScope.plan(root, "project-a", planId);
            Files.createDirectories(scope.pathBase());
            Files.createDirectories(scope.journalFile().getParent());
            var status = WorkflowStatus.builder().scopeType(scope.type()).scopeId(scope.scopeId())
                    .phase("phase-4-plan").state("plan.await").callStack(List.of()).policyCounters(Map.of())
                    .waiverRequests(List.of()).retryCounters(RetryCounters.empty()).activeJobs(Map.of())
                    .activeTasks(Map.of()).createdAt(AT).phaseEnteredAt(AT).updatedAt(AT).retained(Map.of())
                    .build();
            var store = new WorkflowStatusStore(scope);
            Files.createDirectories(store.store().getParent());
            Files.write(store.store(), WorkflowStatusCodec.write(status));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return scope;
    }

    static QuestionRecord asked(String questionId, String questionSet,
            QuestionRecord.@Nullable Decision decision) {
        var effective = decision != null ? decision
                : questionId.equals(questionSet) ? decisionWithRevisits(null) : null;
        var builder = QuestionRecord.builder().event(QuestionEvent.ASKED).questionId(questionId)
                .questionClass(QuestionRecord.QuestionClass.CLARIFICATION).origin(QuestionRecord.Origin.SERVER)
                .sourceEntity("quorum-test").questionSet(questionSet).revision(1).envelope("{}").at(AT);
        if (effective != null) {
            builder.decision(effective);
        }
        return builder.build();
    }

    static QuestionRecord.Decision decisionWithRevisits(@Nullable String revisits) {
        return new QuestionRecord.Decision(Generators.letterStrings(4, 30).next(),
                Generators.letterStrings(4, 30).next(), Generators.letterStrings(10, 60).next(), List.of(),
                QuestionRecord.Reversibility.COSTLY, revisits);
    }
}
