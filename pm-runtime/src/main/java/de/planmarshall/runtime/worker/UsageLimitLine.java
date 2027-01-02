/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.worker;

import java.nio.charset.StandardCharsets;
import java.time.DateTimeException;
import java.time.Instant;
import java.util.Optional;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.profile.JsonDocument;
import de.planmarshall.core.profile.JsonNode;
import de.planmarshall.core.profile.ProfileRefusal;
import de.planmarshall.runtime.launch.HeadlessBlock;

/**
 * Reads the line in which a harness reports the usage limit of its account (Harness Profiles § A Usage Limit). Only the
 * line the profile names is read, never the text of an error: a message that mentions a limit is no report of one.
 */
@UtilityClass
class UsageLimitLine {

    /**
     * Reads the last usage-limit line of a worker's output.
     *
     * @param output   what the worker wrote, one JSON document per line
     * @param declared the line as the harness's profile declares it
     * @return the reset time of a refusal; empty when the output holds no such line, when its last one reports no
     *         refusal, and when the refusal carries no reset time in whole seconds
     */
    static Optional<Instant> refusedUntil(String output, HeadlessBlock.UsageLimit declared) {
        return output.lines().toList().reversed().stream()
                .flatMap(line -> parsed(line).stream())
                .filter(line -> text(line, declared.matchPointer()).filter(declared.match()::contains).isPresent())
                .findFirst()
                .filter(line -> text(line, declared.status()).filter(declared.refused()::contains).isPresent())
                .flatMap(line -> ActivityEventMapper.resolve(line, declared.resetsAt()))
                .flatMap(UsageLimitLine::instant);
    }

    private static Optional<JsonNode> parsed(String line) {
        if (!line.stripLeading().startsWith("{")) {
            return Optional.empty();
        }
        try {
            return Optional.of(JsonDocument.parse(line.getBytes(StandardCharsets.UTF_8), "output line"));
        } catch (ProfileRefusal _) {
            return Optional.empty();
        }
    }

    private static Optional<String> text(JsonNode line, String pointer) {
        return ActivityEventMapper.resolve(line, pointer).flatMap(JsonNode::text);
    }

    private static Optional<Instant> instant(JsonNode seconds) {
        var value = seconds.integerValue();
        if (value.isEmpty()) {
            return Optional.empty();
        }
        try {
            return Optional.of(Instant.ofEpochSecond(value.getAsLong()));
        } catch (DateTimeException _) {
            return Optional.empty();
        }
    }
}
