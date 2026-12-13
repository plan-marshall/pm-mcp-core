/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.regex.Pattern;

/**
 * One text of a report to the operator (PM-WF-21): the key of a message and the arguments its text is rendered with.
 * <p>
 * A report carries no text of its own: its subject is one line and its body the longer statement, and both are the
 * server's message texts, keyed and parameterised. The key travels verbatim and so does every argument, so a reason, a
 * title or a provider's text reaches the operator unchanged. An argument is text; a number travels in the decimal form
 * its producer wrote.
 *
 * @param key  the key of the message text, {@code report.subject.} or {@code report.body.} and the kind
 * @param args the arguments of the text, by name; sorted by name so a written document is stable
 * @since 0.1
 */
public record ReportText(String key, Map<String, String> args) {

    /** The grammar of a message key, the schema file's pattern character for character. */
    static final Pattern KEY_FORM = Pattern.compile("^[a-z][a-z0-9_.-]{0,127}$");

    /**
     * @throws NullPointerException     if the key, the arguments or an argument value is {@code null}
     * @throws IllegalArgumentException if the key is outside the grammar
     */
    public ReportText {
        Objects.requireNonNull(key, "key");
        if (!KEY_FORM.matcher(key).matches()) {
            throw new IllegalArgumentException("Not a message key (lower case, digits, '.', '_' and '-'): " + key);
        }
        var sorted = new TreeMap<String, String>();
        Objects.requireNonNull(args, "args").forEach((name, value) ->
                sorted.put(Objects.requireNonNull(name, "argument name"), Objects.requireNonNull(value, name)));
        args = Collections.unmodifiableMap(sorted);
    }

    /** @return the text without arguments */
    public static ReportText bare(String key) {
        return new ReportText(key, Map.of());
    }
}
