/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.upstream;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.catalogue.TemplateRef;

/**
 * The typed refusal of an upstream-server launch (Job Runtime § Local Upstream MCP Servers): the closed reasons
 * {@code template_unknown}, {@code update_available} and {@code catalogue_unreadable}, each naming the template.
 * <p>
 * The template ids and versions are generated; the reason codes are the contract.
 */
@EnableGeneratorController
@DisplayName("Upstream refusal")
class UpstreamRefusalTest {

    @Test
    @DisplayName("each refusal carries its reason code and names the template")
    void refusalCodesAndTemplate() {
        var id = UpstreamFixture.templateId();
        var version = UpstreamFixture.version();
        var reference = TemplateRef.parse(id + "@" + version);
        var effectiveVersion = UpstreamFixture.version();

        var unknown = UpstreamRefusal.templateUnknown(reference);
        var update = UpstreamRefusal.updateAvailable(reference, effectiveVersion, UpstreamFixture.digest());
        var unreadable = UpstreamRefusal.catalogueUnreadable(reference);

        assertAll("The typed refusals",
                () -> assertEquals("template_unknown", unknown.code(), "the unknown code is template_unknown"),
                () -> assertEquals("update_available", update.code(), "the update code is update_available"),
                () -> assertEquals("catalogue_unreadable", unreadable.code(),
                        "the unreadable code is catalogue_unreadable"),
                () -> assertEquals(reference, unknown.template(), "the unknown refusal names the template"),
                () -> assertEquals(reference, update.template(), "the update refusal names the template"),
                () -> assertTrue(unknown.getMessage().contains(reference.text()),
                        "the unknown message names the template"),
                () -> assertTrue(update.getMessage().contains(reference.text()),
                        "the update message names the template"),
                () -> assertTrue(update.getMessage().contains(effectiveVersion),
                        "the update message names the effective version"));
    }

    @Test
    @DisplayName("a refusal carries no null template and no blank reason")
    void constructorContracts() {
        var reference = TemplateRef.parse(UpstreamFixture.templateId() + "@" + UpstreamFixture.version());
        List<UpstreamRefusal.Reason> reasons = new ArrayList<>(List.of(UpstreamRefusal.Reason.values()));

        assertAll("The refusal contracts",
                () -> assertThrows(NullPointerException.class,
                        () -> new UpstreamRefusal(UpstreamRefusal.Reason.TEMPLATE_UNKNOWN, null, "detail"),
                        "a null template is refused"),
                () -> assertThrows(NullPointerException.class,
                        () -> new UpstreamRefusal(null, reference, "detail"), "a null reason is refused"),
                () -> assertEquals(3, reasons.size(), "the reason set is closed with three values"));
    }
}
