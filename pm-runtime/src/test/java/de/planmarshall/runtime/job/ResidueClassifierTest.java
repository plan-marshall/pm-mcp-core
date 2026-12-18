/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.job;

import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertEquals;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.store.BuildTimings.Residue;
import de.planmarshall.core.store.JobId;
import de.planmarshall.core.store.JobRecord;
import de.planmarshall.core.store.JobRecord.BudgetDerivation;
import de.planmarshall.core.store.JobRecord.BudgetDerivation.Kind;
import de.planmarshall.core.store.JobRecord.Confinement;
import de.planmarshall.core.store.JobRecord.Execution;
import de.planmarshall.core.store.JobRecord.Fate;
import de.planmarshall.core.store.JobRecord.Scope;
import de.planmarshall.core.store.JobRecord.Status;
import de.planmarshall.runtime.testing.generators.RuntimeGenerators;

/**
 * The classification of a finished run into the baseline it feeds (Job Runtime § Adaptive Timeout Learning): a run over
 * the pinned hygiene threshold is poisoned, a run after a dependency sync or a build-cache invalidation is cold, and
 * every other run is clean. The two answers the specification states for a seam that cannot answer are pinned here: an
 * unanswered residue seam is poisoned (fail-closed), an unanswered cold-start seam is no event.
 * <p>
 * Contract literals that stay: the threshold of the specification row, the {@code 0} of a measured-clean worktree, and
 * the three baseline names. The file counts of the clean rows, the instants and the job id are generated.
 */
@EnableGeneratorController
@DisplayName("Residue classification")
class ResidueClassifierTest {

    /** The pinned hygiene threshold of the specification, stated here so a change of the constant fails this test. */
    private static final int THRESHOLD = 500;

    private JobRecord job;

    @BeforeEach
    void createJob() {
        var spawnedAt = Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 1_800_000_000L).next());
        job = JobRecord.builder().jobId(new JobId(RuntimeGenerators.jobIds(JobId.Kind.BUILD).next()))
                .execution(Execution.PROCESS).scope(new Scope(Scope.Type.PROJECT, null))
                .budgetKey("maven:verify").budgetSeconds(Generators.longs(1, 3600).next())
                .budgetDerivation(new BudgetDerivation(Kind.FLOOR_DEFAULT, null))
                .argvDigest(RuntimeGenerators.sha256Digests().next()).status(Status.ENDED).fate(Fate.SUCCEEDED)
                .outcomeRow(Generators.integers(1, 13).next()).pid(Generators.longs(2, 4_000_000).next())
                .processStartedAt(spawnedAt).confinement(Confinement.UNAVAILABLE)
                .egress(JobRecord.Egress.UNENFORCED).createdAt(spawnedAt)
                .spawnedAt(spawnedAt).endedAt(spawnedAt.plusSeconds(60)).exitCode(0L).clampedValues(List.of()).build();
    }

    /** The rows of the classification table: the count, the cold start, and the baseline the run feeds. */
    static Stream<Arguments> table() {
        var clean = Generators.integers(0, THRESHOLD).next();
        var coldStart = Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 1_800_000_000L).next());
        return Stream.of(
                Arguments.of("matched control: a measured clean run is clean", OptionalInt.of(clean), Optional.empty(),
                        Residue.CLEAN),
                Arguments.of("a measured count of zero is clean", OptionalInt.of(0), Optional.empty(), Residue.CLEAN),
                Arguments.of("a count equal to the threshold is still clean", OptionalInt.of(THRESHOLD),
                        Optional.empty(), Residue.CLEAN),
                Arguments.of("a count above the threshold is poisoned", OptionalInt.of(THRESHOLD + 1),
                        Optional.empty(), Residue.POISONED),
                Arguments.of("a cold start is cold", OptionalInt.of(0), Optional.of(coldStart), Residue.COLD),
                Arguments.of("a run that is poisoned and cold is poisoned", OptionalInt.of(THRESHOLD + 1),
                        Optional.of(coldStart), Residue.POISONED),
                Arguments.of("an unanswered residue seam is poisoned, fail-closed", OptionalInt.empty(),
                        Optional.empty(), Residue.POISONED),
                Arguments.of("an unanswered residue seam stays poisoned with a cold start", OptionalInt.empty(),
                        Optional.of(coldStart), Residue.POISONED));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("table")
    @DisplayName("classifies one row of the table")
    void rows(String description, OptionalInt ignoredFiles, Optional<Instant> coldStart, Residue expected) {
        var residue = ResidueClassifier.classify(ignoredFiles, coldStart);

        assertEquals(expected, residue, "the run feeds its table baseline");
    }

    @Test
    @DisplayName("pins the hygiene threshold the guide records")
    void pinsTheThreshold() {
        assertEquals(THRESHOLD, ResidueClassifier.RESIDUE_FILE_THRESHOLD,
                "the pinned threshold is the 500 the guide records");
    }

    @Test
    @DisplayName("reads an empty cold answer as no event and asks both seams")
    void unansweredColdSeamIsNoEvent() {
        var previous = Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 1_800_000_000L).next());
        ResidueProbe residueProbe = createMock(ResidueProbe.class);
        ColdStartProbe coldStartProbe = createMock(ColdStartProbe.class);
        expect(residueProbe.ignoredFiles(job)).andReturn(OptionalInt.of(0));
        expect(coldStartProbe.coldStartSince(job, previous)).andReturn(Optional.empty());
        replay(residueProbe, coldStartProbe);

        var residue = ResidueClassifier.classify(job, residueProbe, coldStartProbe, previous);

        assertEquals(Residue.CLEAN, residue, "an unanswered cold seam stays clean");
        verify(residueProbe, coldStartProbe);
    }
}
