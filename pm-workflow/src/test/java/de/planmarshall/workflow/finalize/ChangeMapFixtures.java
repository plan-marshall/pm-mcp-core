/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.finalize;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;


import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.cuioss.test.generator.Generators;
import de.planmarshall.core.discovery.DiscoveryDiagnostic;
import de.planmarshall.core.discovery.ModuleCrawl.CrawledTree;
import de.planmarshall.core.discovery.ModuleDiscoverySnapshot;
import de.planmarshall.core.discovery.ModuleEdge;
import de.planmarshall.core.domain.DiscoveredModuleFacts;
import de.planmarshall.core.store.DeciderKind;
import de.planmarshall.core.store.DecisionRecord;
import de.planmarshall.core.store.QuestionChannel;
import de.planmarshall.core.store.QuestionEvent;
import de.planmarshall.core.store.QuestionRecord;
import de.planmarshall.core.store.QuestionRecord.Reversibility;
import de.planmarshall.core.store.ReferencesRecord.RealizedRename;
import de.planmarshall.core.store.ReferencesRecord.RealizedState;
import de.planmarshall.core.store.ReferencesRecord.State;
import de.planmarshall.core.testing.generators.DecisionRecordGenerator;
import de.planmarshall.workflow.testing.generators.CommitShaGenerator;

/**
 * The values the change-map tests build their trees, footprints and decision records from. The module ids, paths and
 * record ids a test passes are its fixture and the contract of its assertions.
 */
@UtilityClass
class ChangeMapFixtures {

    /** A descriptor hash of the form the snapshot requires; its value is read by no assertion. */
    static final String HASH = "0".repeat(64);

    static DiscoveredModuleFacts module(String id, String path, String buildSystem) {
        return DiscoveredModuleFacts.builder().moduleId(id).path(path).declaredDependencies(List.of())
                .buildSystems(Set.of(buildSystem)).testDirectoryPresent(false).files(Set.of())
                .coordinates(Map.of()).componentRefs(List.of()).descriptorHash(HASH).build();
    }

    static DiscoveredModuleFacts npm(String id) {
        return module(id, id, "npm");
    }

    static CrawledTree tree(List<DiscoveredModuleFacts> modules, List<ModuleEdge> edges) {
        return tree(modules, edges, Set.of(), List.of(), null);
    }

    static CrawledTree tree(List<DiscoveredModuleFacts> modules, List<ModuleEdge> edges, Set<String> partial,
            List<DiscoveryDiagnostic> failed, @Nullable String edgeFailure) {
        return new CrawledTree(new ModuleDiscoverySnapshot(HASH, modules, failed), edges, partial, failed,
                edgeFailure, List.of());
    }

    /** A tree that names the given submodules and symbolic links as entries it does not read. */
    static CrawledTree treeNotReading(List<DiscoveredModuleFacts> modules, List<ModuleEdge> edges,
            List<String> entriesNotRead) {
        return new CrawledTree(new ModuleDiscoverySnapshot(HASH, modules, List.of()), edges, Set.of(), List.of(),
                null, entriesNotRead);
    }

    static FootprintResolver.Resolution measured(List<String> files, List<RealizedRename> renames) {
        var shas = new CommitShaGenerator();
        var state = RealizedState.builder().state(State.MEASURED).baseRef(shas.next())
                .baseCommitsBehind(Generators.integers(0, 50).next())
                .capturedAt(Instant.ofEpochSecond(Generators.longs(1_600_000_000L, 1_900_000_000L).next()))
                .head(shas.next()).filesTotal(files.size())
                .insertionsTotal(Generators.integers(0, 500).next())
                .deletionsTotal(Generators.integers(0, 500).next()).build();
        return new FootprintResolver.Resolution(FootprintResolver.Source.LIVE_WORKTREE, files, renames, state,
                "fresh capture from the live worktree");
    }

    static FootprintResolver.Resolution unresolved(String reason) {
        return new FootprintResolver.Resolution(FootprintResolver.Source.UNRESOLVED, List.of(), List.of(),
                RealizedState.unresolvedPending(), reason);
    }

    static QuestionRecord asked(String questionId, String questionSet, @Nullable Reversibility reversibility,
            String title) {
        var decision = reversibility == null ? null
                : new QuestionRecord.Decision(title, "The header of " + questionId, "Why it is decided now",
                List.of(), reversibility);
        return QuestionRecord.builder().event(QuestionEvent.ASKED).questionId(questionId)
                .questionClass(QuestionRecord.QuestionClass.CLARIFICATION).origin(QuestionRecord.Origin.SERVER)
                .sourceEntity("change-map-test").questionSet(questionSet).revision(1).decision(decision)
                .envelope("{}").at(at()).build();
    }

    static QuestionRecord answered(String questionId, String decisionId, String... branchKeys) {
        return QuestionRecord.builder().event(QuestionEvent.ANSWERED).questionId(questionId).revision(1)
                .decisionId(decisionId)
                .answer(QuestionRecord.Answer.builder().kind(QuestionRecord.AnswerKind.CHOSEN)
                        .branchKeys(List.of(branchKeys)).afterChat(false).build())
                .channel(QuestionChannel.CLI).at(at()).build();
    }

    static DecisionRecord decided(String decisionId, DeciderKind decider, @Nullable String choice) {
        return new DecisionRecordGenerator().next().toBuilder().decisionId(decisionId)
                .decider(DecisionRecord.Decider.builder().kind(decider).build()).choice(choice).build();
    }

    static DecisionRecord corrected(String decisionId, @Nullable String choice) {
        return DecisionRecord.builder().event(DecisionRecord.Event.CORRECTED).decisionId(decisionId)
                .decider(DecisionRecord.Decider.builder().kind(DeciderKind.OPERATOR).waiverId("W-1").build())
                .choice(choice).rationale("the operator corrected the choice")
                .cause(DecisionRecord.Cause.OVERRIDDEN).ref("W-1").at(at()).build();
    }

    private static Instant at() {
        return Instant.ofEpochSecond(Generators.longs(1_600_000_000L, 1_900_000_000L).next());
    }
}
