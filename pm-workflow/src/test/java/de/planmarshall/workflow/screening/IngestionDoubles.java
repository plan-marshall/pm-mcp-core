/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.screening;

import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.getCurrentArgument;
import static org.easymock.EasyMock.replay;

import java.util.List;


import lombok.experimental.UtilityClass;

import de.planmarshall.core.spi.IngestionValidationPort;
import de.planmarshall.core.spi.IngestionValidationPort.Cleaned;
import de.planmarshall.core.spi.IngestionValidationPort.Report;

/** The level-1 validator of the tests, an EasyMock double of its port. */
@UtilityClass
public class IngestionDoubles {

    /** The text the double removes, so that a test sees whether a text went through it. */
    public static final String REMOVED = "<!-- hidden -->";

    /** @return a validator that removes {@link #REMOVED}, reports each removal, and encloses a text in brackets */
    public static IngestionValidationPort validator() {
        IngestionValidationPort port = createMock(IngestionValidationPort.class);
        expect(port.clean(anyObject(String.class), anyObject())).andAnswer(() -> cleaned(getCurrentArgument(0)))
                .anyTimes();
        expect(port.enclose(anyObject(String.class))).andAnswer(() -> enclosed(getCurrentArgument(0))).anyTimes();
        replay(port);
        return port;
    }

    /** @return the text as the double encloses it */
    public static String enclosed(String text) {
        return "[untrusted]" + text + "[/untrusted]";
    }

    private static Cleaned cleaned(String text) {
        return text.contains(REMOVED)
                ? new Cleaned(text.replace(REMOVED, ""), List.of(new Report("html_comment", REMOVED)))
                : new Cleaned(text, List.of());
    }
}
