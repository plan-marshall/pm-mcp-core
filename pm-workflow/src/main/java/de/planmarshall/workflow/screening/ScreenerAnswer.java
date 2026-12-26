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

import java.io.IOException;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;


import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.StrictJson;
import de.planmarshall.workflow.model.ModelCallResult;
import de.planmarshall.workflow.screening.ScreeningVerdicts.Span;
import de.planmarshall.workflow.screening.ScreeningVerdicts.Verdict;

/**
 * What one screener task came back with for its part of a batch (Model Work § Screener).
 *
 * @since 0.1
 */
public sealed interface ScreenerAnswer permits ScreenerAnswer.Returned, ScreenerAnswer.Lost {

    /** The cause of a task whose output is no {@code screen-verdict-v1} document. */
    String INVALID_OUTPUT = "invalid_output";

    /**
     * The verdict on one item, as the screener named it.
     *
     * @param itemId  the item the screener names
     * @param verdict the verdict
     * @param spans   the flagged spans
     * @since 0.1
     */
    record ItemVerdict(String itemId, Verdict verdict, List<Span> spans) {

        /** @throws NullPointerException if a component is {@code null} */
        public ItemVerdict {
            Objects.requireNonNull(itemId, "itemId");
            Objects.requireNonNull(verdict, "verdict");
            spans = List.copyOf(Objects.requireNonNull(spans, "spans"));
        }
    }

    /**
     * The task succeeded with a valid document. Whether it judges exactly the items asked is the reader's to check.
     *
     * @param items the verdicts in the order of the document, a repeated item included
     * @since 0.1
     */
    record Returned(List<ItemVerdict> items) implements ScreenerAnswer {

        /** @throws NullPointerException if the verdicts are {@code null} */
        public Returned {
            items = List.copyOf(Objects.requireNonNull(items, "items"));
        }
    }

    /**
     * No verdict: the worker failed, its output did not validate, or no worker was started.
     *
     * @param cause  the cause by its code, for example {@code role_unqualified} or {@code timed_out}
     * @param detail what to show the operator, or {@code null}
     * @since 0.1
     */
    record Lost(String cause, @Nullable String detail) implements ScreenerAnswer {

        private static final Pattern CODE = Pattern.compile("[a-z][a-z0-9_]{0,63}");

        /**
         * @throws NullPointerException     if the cause is {@code null}
         * @throws IllegalArgumentException if the cause is no code
         */
        public Lost {
            Objects.requireNonNull(cause, "cause");
            if (!CODE.matcher(cause).matches()) {
                throw new IllegalArgumentException("Not the code of a cause: " + cause);
            }
        }
    }

    /**
     * @param closed the close of a screener task that was never started
     * @return no verdict, with the reason of the close as the cause
     */
    static ScreenerAnswer closed(ModelCallResult.Closed closed) {
        return new Lost(closed.reason(), closed.detail());
    }

    /**
     * Reads the output of a screener whose task succeeded.
     *
     * @param document the output
     * @return the verdicts, or {@link #INVALID_OUTPUT} for anything that is no {@code screen-verdict-v1} document
     */
    static ScreenerAnswer read(String document) {
        Objects.requireNonNull(document, "document");
        try (var parser = StrictJson.factory().createParser(document)) {
            parser.nextToken();
            var items = ScreenerAnswerReader.document(parser);
            return parser.nextToken() == null ? new Returned(items)
                    : new Lost(INVALID_OUTPUT, "content after the document");
        } catch (StrictJson.Malformed e) {
            return new Lost(INVALID_OUTPUT, e.getMessage());
        } catch (IOException _) {
            // The parser's message quotes the output, which repeats untrusted text
            return new Lost(INVALID_OUTPUT, "not a JSON document");
        }
    }
}
