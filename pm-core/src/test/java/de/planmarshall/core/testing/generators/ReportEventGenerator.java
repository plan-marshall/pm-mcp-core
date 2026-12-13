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
import java.time.Instant;
import java.util.Map;

import de.planmarshall.core.store.ReportEvent;
import de.planmarshall.core.store.ReportFrom;
import de.planmarshall.core.store.ReportId;
import de.planmarshall.core.store.ReportKind;
import de.planmarshall.core.store.ReportText;

/**
 * Generates a valid {@code report} {@link ReportEvent} with every member of its event set: a store-assigned id, a kind
 * of the closed catalogue, a plan origin, the two texts, both instants and a detail path. A test that needs a
 * {@code read} or a {@code deleted} event builds it from the record's builder, as those events carry other members.
 *
 * @since 0.1
 */
public final class ReportEventGenerator implements TypedGenerator<ReportEvent> {

    @Override
    public ReportEvent next() {
        var plan = "plan-" + Generators.integers(1_000, 999_999).next();
        var project = "project-" + Generators.integers(1_000, 999_999).next();
        var kind = Generators.enumValues(ReportKind.class).next();
        var createdAt = instant();
        var arguments = Map.of("plan_id", plan, "project_id", project);
        return ReportEvent.builder()
                .formatVersion(ReportEvent.FORMAT_VERSION)
                .event(ReportEvent.Event.REPORT)
                .at(createdAt.plusSeconds(1))
                .reportId(ReportId.of(Generators.longs(1, 9_999).next()))
                .kind(kind)
                .from(ReportFrom.plan(project, plan))
                .subject(new ReportText(kind.subjectKey(), arguments))
                .body(new ReportText(kind.bodyKey(), arguments))
                .createdAt(createdAt)
                .sentAt(createdAt.plusSeconds(1))
                .detail(kind.detailPath("projects/" + project + "/plans/" + plan + "/status.json"))
                .build();
    }

    private static Instant instant() {
        return Instant.ofEpochSecond(Generators.longs(0, 2_000_000_000L).next());
    }

    @Override
    public Class<ReportEvent> getType() {
        return ReportEvent.class;
    }
}
