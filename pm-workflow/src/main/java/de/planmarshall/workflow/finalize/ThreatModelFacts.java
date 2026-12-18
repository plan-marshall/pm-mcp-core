/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.finalize;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Objects;

import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

/**
 * The threat-model facts the security audit task receives (Phase Workflows § Security Audit Calibration, item 4):
 * the team may keep {@code .marshall/config/threat-model.adoc} with the trust boundaries and their entry points, the
 * exposure of each deployed component ({@code exposed}, {@code internal} or {@code privileged}) and the assets with
 * their availability tier ({@code critical}, {@code standard} or {@code low}).
 * <p>
 * The content of the file arrives as a value from the caller: a present file's text, or the file's absent or
 * unreadable state. This class declares no git port and reads no file; the git read adapter that reads the file at
 * {@code HEAD} and hands over its state is owed to {@code plan-marshall-mcp} (H-5). The server parses nothing of the
 * document: a present content at most {@value #MAX_CONTENT_BYTES} UTF-8 bytes long is handed to the task as given,
 * verbatim, under the fact {@value #FACT_NAME}, beside the state fact {@value #STATE_FACT_NAME} that tells the task
 * which of the four states the content is in. An absent file states {@code threat_model: absent}; a present file
 * that cannot be read is named {@code unreadable} with its reason and is never rendered as absent; a content above
 * the bound is named {@code oversized} and is not handed to the task.
 *
 * @since 0.1
 */
@UtilityClass
public class ThreatModelFacts {

    /** The fact name the task receives the threat model under. */
    public static final String FACT_NAME = "threat_model";

    /** The fact name carrying the state the threat-model facts render. */
    public static final String STATE_FACT_NAME = "threat_model_state";

    /** The fact value of an absent threat model. */
    public static final String ABSENT = "absent";

    /** The fact value of a present file that cannot be read. */
    public static final String UNREADABLE = "unreadable";

    /** The fact value of a content above the size bound. */
    public static final String OVERSIZED = "oversized";

    /** The most UTF-8 bytes of a threat-model content that is handed to the task. */
    public static final int MAX_CONTENT_BYTES = 1024 * 1024;

    /**
     * The threat model as the caller read it: its content when the file is present at {@code HEAD}, or its absent or
     * unreadable state.
     *
     * @since 0.1
     */
    public sealed interface ThreatModel permits ThreatModel.Present, ThreatModel.Absent, ThreatModel.Unreadable {

        /**
         * The file is present at {@code HEAD}; its content is the document as it was read.
         *
         * @param content the content of {@code .marshall/config/threat-model.adoc} at {@code HEAD}
         * @since 0.1
         */
        record Present(String content) implements ThreatModel {

            /**
             * @throws NullPointerException if the content is {@code null}
             */
            public Present {
                Objects.requireNonNull(content, "content");
            }
        }

        /**
         * The file does not exist at {@code HEAD}.
         *
         * @since 0.1
         */
        record Absent() implements ThreatModel {
        }

        /**
         * The file is present at {@code HEAD} and could not be read.
         *
         * @param reason why the file could not be read
         * @since 0.1
         */
        record Unreadable(String reason) implements ThreatModel {

            /**
             * @throws NullPointerException     if the reason is {@code null}
             * @throws IllegalArgumentException if the reason is blank
             */
            public Unreadable {
                Objects.requireNonNull(reason, "reason");
                if (reason.isBlank()) {
                    throw new IllegalArgumentException("reason must not be blank");
                }
            }
        }
    }

    /** The state the threat-model facts render. */
    public enum Kind {
        /** A present, size-admitted content is handed to the task as given. */
        PRESENT("present"),
        /** The file is absent. */
        ABSENT(ThreatModelFacts.ABSENT),
        /** The file is present and cannot be read. */
        UNREADABLE(ThreatModelFacts.UNREADABLE),
        /** The content exceeds the size bound. */
        OVERSIZED(ThreatModelFacts.OVERSIZED);

        private final String wireName;

        Kind(String wireName) {
            this.wireName = wireName;
        }

        /** @return the state name the facts use */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * The threat-model facts handed to the security audit task.
     *
     * @param kind    the state of the threat model
     * @param content the content handed to the task as given; present exactly for {@link Kind#PRESENT}
     * @param reason  why an unreadable file or an oversized content was not handed over; {@code null} otherwise
     * @since 0.1
     */
    public record Facts(Kind kind, @Nullable String content, @Nullable String reason) {

        /**
         * @throws NullPointerException     if the kind is {@code null}
         * @throws IllegalArgumentException if the content and the reason do not match the kind, or a present content
         *                                  exceeds the UTF-8 byte bound
         */
        public Facts {
            Objects.requireNonNull(kind, "kind");
            var hasContent = content != null;
            var hasReason = reason != null;
            if (kind == Kind.PRESENT && (!hasContent || hasReason)) {
                throw new IllegalArgumentException("a present threat model carries its content alone");
            }
            if ((kind == Kind.UNREADABLE || kind == Kind.OVERSIZED) && (!hasReason || hasContent)) {
                throw new IllegalArgumentException("an " + kind.wireName() + " threat model carries its reason alone");
            }
            if (kind == Kind.ABSENT && (hasContent || hasReason)) {
                throw new IllegalArgumentException("an absent threat model carries no content and no reason");
            }
            if (kind == Kind.PRESENT && content != null
                    && content.getBytes(StandardCharsets.UTF_8).length > MAX_CONTENT_BYTES) {
                throw new IllegalArgumentException(
                        "a present threat model exceeds the limit of %d bytes".formatted(MAX_CONTENT_BYTES));
            }
        }

        /**
         * @return the value of the {@value ThreatModelFacts#FACT_NAME} fact: the content as given for a present
         *         document, and the state name, with the reason beside it for an unreadable or oversized one
         */
        public String value() {
            return switch (kind) {
                case PRESENT -> Objects.requireNonNull(content, "content");
                case ABSENT -> ABSENT;
                case UNREADABLE -> UNREADABLE + ": " + reason;
                case OVERSIZED -> OVERSIZED + ": " + reason;
            };
        }

        /**
         * @return the facts handed to the task, with {@value ThreatModelFacts#FACT_NAME} and
         *         {@value ThreatModelFacts#STATE_FACT_NAME}
         */
        public Map<String, String> asFacts() {
            return Map.of(FACT_NAME, value(), STATE_FACT_NAME, kind.wireName());
        }
    }

    /**
     * Derives the threat-model facts from the threat model the caller read.
     *
     * @param threatModel the threat model as the caller read it
     * @return the facts handed to the security audit task
     * @throws NullPointerException if the threat model is {@code null}
     */
    public static Facts from(ThreatModel threatModel) {
        Objects.requireNonNull(threatModel, "threatModel");
        return switch (threatModel) {
            case ThreatModel.Present(var content) -> {
                var bytes = content.getBytes(StandardCharsets.UTF_8).length;
                if (bytes > MAX_CONTENT_BYTES) {
                    yield new Facts(Kind.OVERSIZED, null,
                            "%d bytes exceeds the limit of %d bytes".formatted(bytes, MAX_CONTENT_BYTES));
                }
                yield new Facts(Kind.PRESENT, content, null);
            }
            case ThreatModel.Absent _ -> new Facts(Kind.ABSENT, null, null);
            case ThreatModel.Unreadable(var reason) -> new Facts(Kind.UNREADABLE, null, reason);
        };
    }
}
