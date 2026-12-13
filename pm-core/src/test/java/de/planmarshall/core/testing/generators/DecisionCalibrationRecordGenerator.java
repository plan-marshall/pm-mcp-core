/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.testing.generators;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.TypedGenerator;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import de.planmarshall.core.role.RoleForm;
import de.planmarshall.core.role.qualification.DecisionCalibrationRecord;
import de.planmarshall.core.role.qualification.TokenTotal;
import de.planmarshall.core.store.DecisionPart.DecisionKind;

/**
 * Generates a valid {@link DecisionCalibrationRecord} with every member set: a decision kind of the closed vocabulary,
 * a digest and a corpus revision, a declaration of one to three uniquely named roles with their role configurations, the
 * three shares inside their bounds, a graded instant of second precision (the one shape the codec writes), and one item
 * with a measured token split and one vote.
 *
 * @since 0.1
 */
public final class DecisionCalibrationRecordGenerator implements TypedGenerator<DecisionCalibrationRecord> {

    @Override
    public DecisionCalibrationRecord next() {
        var suffix = Generators.integers(1_000, 999_999).next();
        var configurations = new ArrayList<DecisionCalibrationRecord.RoleConfig>();
        var names = new ArrayList<String>();
        var roleCount = Generators.integers(1, 3).next();
        for (var index = 0; index < roleCount; index++) {
            var name = "role-" + suffix + "-" + index;
            names.add(name);
            configurations.add(new DecisionCalibrationRecord.RoleConfig(name,
                    Generators.enumValues(RoleForm.class).next(), digest(), "opencode", "model-" + suffix));
        }
        var tokensIn = Generators.integers(1, 1_000).next();
        var tokensOut = Generators.integers(0, 1_000).next();
        var item = new DecisionCalibrationRecord.Item("item-" + suffix,
                List.of(new DecisionCalibrationRecord.Vote(configurations.getFirst().role(),
                        Generators.integers(0, 1).next() == 1 ? "branch-" + suffix : null,
                        Generators.integers(0, 100).next())),
                Generators.integers(0, 1).next() == 1,
                Generators.integers(0, 1).next() == 1 ? "option-" + suffix : null,
                Generators.integers(0, 1).next() == 1,
                TokenTotal.measured(tokensIn + tokensOut, tokensIn, tokensOut),
                Generators.longs(0, 10_000).next());
        return DecisionCalibrationRecord.builder()
                .decisionKind(Generators.enumValues(DecisionKind.class).next())
                .declarationDigest(digest())
                .declaration(new DecisionCalibrationRecord.Declaration(List.copyOf(names),
                        Generators.integers(50, 100).next()))
                .roles(List.copyOf(configurations))
                .corpusRevision("corpus-" + Generators.integers(1, 99).next())
                .itemsGraded(Generators.integers(0, 1_000).next())
                .autoShare(share())
                .falseAutoShare(share())
                .constantBaseline(share())
                .gradedAt(Instant.ofEpochSecond(Generators.longs(1_600_000_000L, 1_900_000_000L).next()))
                .items(List.of(item))
                .build();
    }

    @Override
    public Class<DecisionCalibrationRecord> getType() {
        return DecisionCalibrationRecord.class;
    }

    private static String digest() {
        return "%064x".formatted(Generators.longs().next());
    }

    private static BigDecimal share() {
        return BigDecimal.valueOf(Generators.integers(0, 100).next());
    }
}
