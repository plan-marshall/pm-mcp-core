/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.ingest;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.ArrayDeque;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The spotlighting stage: a per-delivery nonce that the text does not contain, the untrusted mark, and a text that
 * contains the first nonce never delimited by it.
 */
@EnableGeneratorController
@DisplayName("SpotlightStage")
class SpotlightStageTest {

    @Test
    @DisplayName("two deliveries of one text carry different nonces and are marked untrusted")
    void twoDeliveriesDifferentNonces() {
        var text = "The build failed on the module.";

        var first = SpotlightStage.deliver(text);
        var second = SpotlightStage.deliver(text);

        assertAll("the two deliveries",
                () -> assertNotEquals(first.nonce(), second.nonce(), "each delivery carries its own nonce"),
                () -> assertTrue(first.untrusted(), "the first delivery is marked untrusted"),
                () -> assertTrue(second.untrusted(), "the second delivery is marked untrusted"),
                () -> assertTrue(first.content().contains(first.nonce()), "the delimiters carry the nonce"),
                () -> assertTrue(first.content().contains(text), "the delivery carries the text"));
    }

    @Test
    @DisplayName("a repeated nonce that the test contains is varied until it does not occur")
    void repeatedNonceIsVaried() {
        var text = "the text holds nonce and nonce-deadbeef and nonce-deadbeef-1";
        Supplier<String> supplier = () -> "nonce";

        var delivery = SpotlightStage.deliver(text, supplier);

        assertAll("the repeated nonce",
                () -> assertFalse(text.contains(delivery.nonce()), "the final nonce is not in the text"),
                () -> assertEquals("nonce", SpotlightStage.NONCE, "the member name is the documented one"),
                () -> assertTrue(delivery.content().contains(delivery.nonce()), "the delimiters carry the nonce"));
    }

    @Test
    @DisplayName("an alternating contained supplier reaches a checked suffix without cycling")
    void alternatingContainedSupplierTerminates() {
        var text = "a b a-x b-x a-1 b-1";
        var calls = new AtomicInteger();
        Supplier<String> supplier = () -> calls.getAndIncrement() % 2 == 0 ? "a" : "b";

        var delivery = SpotlightStage.deliver(text, supplier);

        assertAll("the alternating supplier",
                () -> assertFalse(text.contains(delivery.nonce()), "the checked suffix is absent from the text"),
                () -> assertTrue(delivery.content().contains(delivery.nonce()),
                        "the delimiters carry the suffix nonce"));
    }

    @Test
    @DisplayName("a text that contains the offered nonce is never delimited by it")
    void nonceContainedInTextIsRejected() {
        var queue = new ArrayDeque<String>();
        queue.add("nonce-one");
        queue.add("nonce-two");
        var text = "the text holds nonce-one inside it";

        var delivery = SpotlightStage.deliver(text, queue::removeFirst);

        assertAll("the nonce rejection",
                () -> assertEquals("nonce-two", delivery.nonce(), "the contained nonce is replaced"),
                () -> assertNotEquals("nonce-one", delivery.nonce(), "the contained nonce is never used"),
                () -> assertTrue(delivery.content().contains("\"nonce-two\""), "the delimiters use the clean nonce"));
    }
}
