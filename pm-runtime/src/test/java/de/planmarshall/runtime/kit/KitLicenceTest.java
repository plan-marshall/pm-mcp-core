/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.kit;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.kit.LicenceReadFrom;

/**
 * The licence an item states (Kits § The Licence Is the Pinned Artefact's): it always names what it was read from, and
 * the confirmation says when it is not established for the artefact. The sentence fragment is the contract the
 * confirmation shows.
 */
@EnableGeneratorController
@DisplayName("Kit licence")
class KitLicenceTest {

    @Test
    @DisplayName("a stated licence without read_from is refused")
    void readFromRequired() {
        var name = Generators.letterStrings(3, 10).next();
        var builder = KitLicence.builder().name(name);

        assertThrows(NullPointerException.class, builder::build,
                "a licence without read_from is refused");
    }

    @Test
    @DisplayName("the confirmation names a licence from the source repository as not established")
    void confirmationText() {
        var fromSource = new KitLicence(Generators.letterStrings(3, 10).next(), null, null,
                LicenceReadFrom.SOURCE_REPOSITORY);
        var fromArtefact = new KitLicence(Generators.letterStrings(3, 10).next(), null, null,
                LicenceReadFrom.ARTEFACT);

        assertAll(
                () -> assertTrue(fromSource.confirmationText().contains("not established for the artefact"),
                        "a source licence is not established for the artefact"),
                () -> assertFalse(fromSource.establishedForArtefact(),
                        "a source licence is not established for the artefact"),
                () -> assertFalse(fromArtefact.confirmationText().contains("not established"),
                        "an artefact licence is established"),
                () -> assertTrue(fromArtefact.establishedForArtefact(),
                        "an artefact licence is established for the artefact"));
    }
}
