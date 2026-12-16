/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.corpus.sources;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.ProductCorpus;

/**
 * The source validator accepts the corpus of plan-marshall-mcp with its public sources (PM-WORK-6) as present in the
 * checkout {@code pm.product.root} names: its own items, the manifests and overlays of its sources, their attribution,
 * and no file of a source stored below the corpus; skipped, with the path named, when the checkout is absent. It reads
 * no dataset: the fetch is the local verification's.
 */
// This class carries no datum of its own: the product corpus it validates is the only input.
@DisplayName("Product corpus sources validation")
class ProductCorpusSourcesValidationTest {

    @Test
    @DisplayName("the corpus of plan-marshall-mcp and its sources have no violation")
    void productCorpusIsValid() {
        var corpus = ProductCorpus.root();

        var violations = new SourceValidator(corpus).validate();

        assertEquals(List.of(), violations, "the product corpus reports no violation");
    }
}
