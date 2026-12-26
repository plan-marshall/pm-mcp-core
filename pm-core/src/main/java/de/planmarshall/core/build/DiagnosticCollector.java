/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.build;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.queue.SecretRedactor;

/**
 * The deduplication, filing, redaction and message truncation the JVM parsers share.
 * <p>
 * The ported parsers deduplicate by category, file, line and the first 100 characters of the message, so the reactor
 * summary and the per-module output of one error produce one diagnostic. Every message passes through
 * {@link #stored(String)}, which redacts the credential shapes and then stores at most 500 characters of the message:
 * the redaction runs first, so a cut value cannot keep a prefix the redactor would have matched whole. The
 * deduplication key is computed from that redacted message, so two lines that differ only in a redacted value are one
 * diagnostic. Both parsers use this one implementation, so the two identities cannot drift apart, and every parser that
 * files a {@link Diagnostic} passes its message through {@code stored} (the OpenRewrite log parser files its own
 * {@code RewriteFinding} records, which redact their path and message in their constructor); the collected stack trace
 * reaches the same redaction and the same bound in the {@link Diagnostic} constructor, which redacts the file too.
 *
 * @since 0.1
 */
@UtilityClass
class DiagnosticCollector {

    private static final int DEDUP_MESSAGE_LENGTH = 100;

    private static final int MAX_MESSAGE_LENGTH = 500;

    /**
     * What a collection filed.
     *
     * @param diagnostics the filed diagnostics, in log order
     * @param errorLost   whether an error line was dropped as a duplicate although it says something else than the filed
     *                    one: the two agree in the part the deduplication reads and differ after it, in more than their
     *                    run time and in more than the project of a goal whose failures have lines of their own
     *                    ({@link BuildToolLines#isSameGoalOfAnotherProject(String, String)})
     */
    record Collected(List<Diagnostic> diagnostics, boolean errorLost) {
    }

    /**
     * Files the diagnostics one line classifier yields, dropping a duplicate of one already filed.
     *
     * @param lines      the log lines, in log order
     * @param classifier the per-line classifier, returning an empty {@link Optional} for a line that is no diagnostic
     * @return the filed diagnostics, in log order
     */
    static List<Diagnostic> collect(List<String> lines, Function<String, Optional<Diagnostic>> classifier) {
        return collectAll(lines, classifier).diagnostics();
    }

    /**
     * Files the diagnostics as {@link #collect(List, Function)} does and says whether an error was lost by it.
     *
     * @param lines      the log lines, in log order
     * @param classifier the per-line classifier, returning an empty {@link Optional} for a line that is no diagnostic
     * @return the filed diagnostics and whether an error line of another content was dropped
     */
    static Collected collectAll(List<String> lines, Function<String, Optional<Diagnostic>> classifier) {
        var diagnostics = new ArrayList<Diagnostic>();
        Map<String, Diagnostic> filed = new HashMap<>();
        boolean errorLost = false;
        for (String line : lines) {
            Optional<Diagnostic> read = classifier.apply(line);
            if (read.isEmpty()) {
                continue;
            }
            var diagnostic = read.get();
            var first = filed.putIfAbsent(key(diagnostic), diagnostic);
            if (first == null) {
                diagnostics.add(diagnostic);
            } else {
                errorLost |= diagnostic.severity() == Severity.ERROR && !sameFailure(first, diagnostic);
            }
        }
        return new Collected(List.copyOf(diagnostics), errorLost);
    }

    /**
     * Whether dropping the second of two diagnostics of one deduplication key loses no failure: they state one failure,
     * the dropped one at the same or a milder severity, or they are the goal lines of two projects whose failures are
     * filed line by line.
     */
    private static boolean sameFailure(Diagnostic filed, Diagnostic dropped) {
        return filed.severity() == Severity.ERROR && (filed.message().equals(dropped.message())
                || withoutRunTime(filed).equals(withoutRunTime(dropped))
                || BuildToolLines.isSameGoalOfAnotherProject(filed.message(), dropped.message()));
    }

    private static String withoutRunTime(Diagnostic diagnostic) {
        return BuildToolLines.withoutRunTime(FailureFingerprint.normalize(diagnostic.message()));
    }

    /**
     * Returns the deduplication key of a diagnostic.
     *
     * @param diagnostic the diagnostic to key
     * @return the key: category, file, line and the first 100 characters of the message
     */
    static String key(Diagnostic diagnostic) {
        return diagnostic.category().name() + ":" + diagnostic.file() + ":" + diagnostic.line() + ":"
                + messageKey(diagnostic.message());
    }

    /**
     * The message part of a deduplication key: the first 100 characters of a stored message. The cut tail's count path
     * deliberately keeps its own key — the execution ordinal plus the whole stored message — because the first 100
     * characters collide on two failing classes under one long package prefix; where the count path mirrors the
     * collector's identity it calls {@link #key(Diagnostic)}, never this reader alone (ADR {@code core-build/013}).
     *
     * @param message the stored message
     * @return the first {@value #DEDUP_MESSAGE_LENGTH} characters of the message
     */
    static String messageKey(String message) {
        return truncate(message, DEDUP_MESSAGE_LENGTH);
    }

    /**
     * Redacts a message and truncates it to the stored length.
     * <p>
     * The redaction runs before the cut, so a value the cut would split cannot keep a prefix the redactor would have
     * matched whole. Every parser files its message through here, so one seam covers all of them.
     *
     * @param message the message
     * @return the redacted message, or its first {@value #MAX_MESSAGE_LENGTH} characters
     */
    static String stored(String message) {
        return truncate(SecretRedactor.redactText(message).orElseThrow(), MAX_MESSAGE_LENGTH);
    }

    /**
     * Redacts and truncates a message, or reports it absent when only whitespace or invisible characters are left after
     * the redaction. A producer skips such a line: {@link Diagnostic} rejects a blank message, so filing it would fail
     * the parse of the whole log.
     *
     * @param message the message
     * @return the redacted stored message, or {@link Optional#empty()} when nothing visible is left
     */
    static Optional<String> storedOrEmpty(String message) {
        String stored = stored(message);
        return stored.isBlank() ? Optional.empty() : Optional.of(stored);
    }

    /**
     * Redacts a collected stack trace and cuts it to the stored length, never splitting a surrogate pair.
     * <p>
     * A stack frame's credential therefore cannot leave a longer residue than a stored message, and the store never
     * holds half of a pair.
     *
     * @param stackTrace the frames collected for a diagnostic, joined by {@code \n}
     * @return the redacted stack trace, or its first {@value #MAX_MESSAGE_LENGTH} characters
     */
    static String storedTrace(String stackTrace) {
        var redacted = SecretRedactor.redactText(stackTrace).orElseThrow();
        if (redacted.length() <= MAX_MESSAGE_LENGTH) {
            return redacted;
        }
        var end = Character.isHighSurrogate(redacted.charAt(MAX_MESSAGE_LENGTH - 1))
                ? MAX_MESSAGE_LENGTH - 1
                : MAX_MESSAGE_LENGTH;
        return redacted.substring(0, end);
    }

    private static String truncate(String text, int maxLength) {
        if (text.length() <= maxLength) {
            return text;
        }
        // never split a surrogate pair: the store would hold a lone high surrogate, which no reader can render
        var end = Character.isHighSurrogate(text.charAt(maxLength - 1)) ? maxLength - 1 : maxLength;
        return text.substring(0, end);
    }
}
