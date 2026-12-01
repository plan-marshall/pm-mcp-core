/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.testing;

import static org.junit.jupiter.api.Assertions.fail;

import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.testing.assertions.AssertionMessages;

/**
 * Guards the rule of the {@code junit-core} skill that every assertion carries a message of 20 to 60 characters, for
 * the test tree of this module.
 * <p>
 * The scan is the shared scanner of the {@code pm-core} {@code tests} JAR (ADR 012, PLAN-V2-103); this module names its
 * own base package and reads its own {@code src/test/java}, so the artifact carries no copy of this tree. It walks
 * every package of the module's test tree, not a list, so a package added later is guarded without an edit here. A
 * message the scan accepts without measuring it is allowed only while the module's allow-list records why, and the
 * ratchet fails when the scan grows past that record or the record outlives the message.
 */
@DisplayName("Every assertion carries a message")
class AssertionMessageScanTest {

    /** The base package this module's tests are written below. */
    private static final String BASE_PACKAGE = "de/planmarshall/runtime";

    /** Where the offenders of a failing scan are written, so the failure names a readable list. */
    private static final Path VIOLATIONS = Path.of("target/assertion-message-violations.txt");

    /** Where the messages the scan accepts without measuring are listed, the count of what the rule does not reach. */
    private static final Path UNMEASURED = Path.of("target/assertion-message-unmeasured.txt");

    /** Where this module records why a message is accepted without measuring it. */
    private static final Path ALLOW_LIST = Path.of("src/test/resources/assertion-message-allow-list.txt");

    /** Where the entries that disagree with the allow-list are written. */
    private static final Path GROWTH = Path.of("target/assertion-message-growth.txt");

    @Test
    @DisplayName("every assertion below the base package carries a 20 to 60 character message")
    void everyAssertionOfTheModuleCarriesAMessage() {
        var root = AssertionMessages.testSourceRoot(BASE_PACKAGE);
        var scan = AssertionMessages.scan(root, BASE_PACKAGE, Map.of());
        AssertionMessages.writeViolations(UNMEASURED, scan.unmeasured());
        var violations = scan.violations();
        if (violations.isEmpty()) {
            return;
        }
        AssertionMessages.writeViolations(VIOLATIONS, violations);

        fail(() -> AssertionMessages.failureMessage(violations, VIOLATIONS));
    }

    @Test
    @DisplayName("the unmeasured messages are the ones the allow-list records, with their reasons")
    void theUnmeasuredMessagesAreTheAllowList() {
        var root = AssertionMessages.testSourceRoot(BASE_PACKAGE);
        var scan = AssertionMessages.scan(root, BASE_PACKAGE, Map.of());
        var growth = AssertionMessages.growth(AssertionMessages.readAllowList(ALLOW_LIST), scan);
        if (growth.isEmpty()) {
            return;
        }
        AssertionMessages.writeViolations(GROWTH, growth);

        fail(() -> AssertionMessages.growthMessage(growth, ALLOW_LIST));
    }
}
