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

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The epic header {@code epic.json} of the git-tracked epic ledger (Store Schemas § Epic Header): the epic's identity
 * and descriptive header, with no FSM state and no queue content.
 * <p>
 * Every member is the member of the schema file {@code de/planmarshall/core/store/epic.schema.json} in that file's
 * order, with the bounds the file states; {@code EpicHeaderSchemaParityTest} holds the record and the file together.
 * The record's one invariant is the file's "Set iff": {@code terminal_reason} is set exactly when {@code lifecycle} is
 * {@code terminal}.
 * <p>
 * The type carries no writer. A consumer changes a group of members through the copy method of that group
 * ({@link #withSettings(int, boolean, int)}, {@link #withDecomposition(EpicIntent, List, Lifecycle)} and
 * {@link #terminated(TerminalReason, Instant)}), and {@link EpicHeaderStore} writes the result under the epic lock; the
 * project values the bootstrap copies in ({@code 1}, {@code true}, {@code 0} and the compiled bound of
 * {@code overlap_max_files}) are the consumer's, never the record's defaults.
 *
 * @param formatVersion        the format version of the document; 1
 * @param epicId               the epic's identity in the identifier grammar, unchanged when the directory is archived
 * @param title                the display title, 1 to 200 characters
 * @param createdAt            when the epic was created
 * @param sources              what the epic started from, one entry per source of its source directory
 * @param intent               the epic's intent; {@code null} until the first agreed decomposition writes it
 * @param workstreams          the epic's workstreams, in their order
 * @param parallelizationScope the upper limit of the epic's running plans, at least 1
 * @param autoStart            whether the epic starts every launchable row up to the limit by itself
 * @param overlapMaxFiles      how many files a row's surface may share with a running plan, at least 0
 * @param lifecycle            the coarse lifecycle of the epic
 * @param terminalReason       why the epic ended; set exactly when {@code lifecycle} is {@code terminal}
 * @param archivedAt           the archive flag; set by the archive, uncoupled from {@code lifecycle} by the record
 * @param completionReview     the completion review's result, its instant and verdict; {@code null} until one ran
 * @since 0.1
 */
@Builder
public record EpicHeader(int formatVersion, String epicId, String title, Instant createdAt, List<Source> sources,
@Nullable EpicIntent intent, List<Workstream> workstreams, int parallelizationScope, boolean autoStart,
int overlapMaxFiles, Lifecycle lifecycle, @Nullable TerminalReason terminalReason,
@Nullable Instant archivedAt, @Nullable CompletionReview completionReview) {

    /** The one format version of the epic header document. */
    public static final int FORMAT_VERSION = 1;

    /** The grammar of the epic id, the schema file's pattern. */
    static final Pattern EPIC_ID = Pattern.compile("^[a-z0-9][a-z0-9-]{1,62}[a-z0-9]$");

    /** The grammar of a workstream id, the schema file's pattern. */
    static final Pattern WORKSTREAM_ID = Pattern.compile("^[a-z0-9][a-z0-9-]{0,62}[a-z0-9]$");

    /** The grammar of a source digest, the schema file's pattern. */
    static final Pattern DIGEST = Pattern.compile("^[0-9a-f]{64}$");

    /**
     * @throws IllegalArgumentException if a member is out of its bound, or {@code terminal_reason} is set on a
     *                                  non-terminal header or missing on a terminal one
     * @throws NullPointerException     if a non-nullable value is {@code null}
     */
    public EpicHeader {
        if (formatVersion != FORMAT_VERSION) {
            throw new IllegalArgumentException("'format_version' is %d: %d".formatted(FORMAT_VERSION, formatVersion));
        }
        Objects.requireNonNull(epicId, "epicId");
        if (!EPIC_ID.matcher(epicId).matches()) {
            throw new IllegalArgumentException("'epic_id' is not an identifier: " + epicId);
        }
        Objects.requireNonNull(title, "title");
        var titleLength = title.codePointCount(0, title.length());
        if (titleLength < 1 || titleLength > 200) {
            throw new IllegalArgumentException("a title is 1 to 200 characters: " + titleLength);
        }
        Objects.requireNonNull(createdAt, "createdAt");
        sources = List.copyOf(Objects.requireNonNull(sources, "sources"));
        workstreams = List.copyOf(Objects.requireNonNull(workstreams, "workstreams"));
        if (parallelizationScope < 1) {
            throw new IllegalArgumentException("'parallelization_scope' is at least 1: " + parallelizationScope);
        }
        if (overlapMaxFiles < 0) {
            throw new IllegalArgumentException("'overlap_max_files' is at least 0: " + overlapMaxFiles);
        }
        Objects.requireNonNull(lifecycle, "lifecycle");
        var terminal = lifecycle == Lifecycle.TERMINAL;
        if (terminal != (terminalReason != null)) {
            throw new IllegalArgumentException(
                    "'terminal_reason' is set exactly when 'lifecycle' is terminal: " + lifecycle.wireName());
        }
    }

    /**
     * @param parallelizationScope the upper limit of the epic's running plans, at least 1
     * @param autoStart            whether the epic starts every launchable row by itself
     * @param overlapMaxFiles      how many files a row's surface may share with a running plan, at least 0
     * @return this header with the settings a consumer copies from the project's values
     */
    public EpicHeader withSettings(int parallelizationScope, boolean autoStart, int overlapMaxFiles) {
        return new EpicHeader(formatVersion, epicId, title, createdAt, sources, intent, workstreams,
                parallelizationScope, autoStart, overlapMaxFiles, lifecycle, terminalReason, archivedAt,
                completionReview);
    }

    /**
     * @param intent       the epic's intent; {@code null} before the first agreed decomposition
     * @param workstreams  the workstreams the agreed decomposition writes
     * @param lifecycle    the lifecycle the decomposition leaves the epic in
     * @return this header with the decomposition's result
     */
    public EpicHeader withDecomposition(@Nullable EpicIntent intent, List<Workstream> workstreams,
            Lifecycle lifecycle) {
        return new EpicHeader(formatVersion, epicId, title, createdAt, sources, intent, workstreams,
                parallelizationScope, autoStart, overlapMaxFiles, lifecycle, terminalReason, archivedAt,
                completionReview);
    }

    /**
     * @param terminalReason why the epic ended
     * @param archivedAt     the instant the archive wrote, or {@code null} while the epic is not archived
     * @return this header as a terminal one
     */
    public EpicHeader terminated(TerminalReason terminalReason, @Nullable Instant archivedAt) {
        return new EpicHeader(formatVersion, epicId, title, createdAt, sources, intent, workstreams,
                parallelizationScope, autoStart, overlapMaxFiles, Lifecycle.TERMINAL, terminalReason, archivedAt,
                completionReview);
    }

    /**
     * @param completionReview the completion review's result; {@code null} to leave the header without one
     * @return this header with the completion review's record
     */
    public EpicHeader withCompletionReview(@Nullable CompletionReview completionReview) {
        return new EpicHeader(formatVersion, epicId, title, createdAt, sources, intent, workstreams,
                parallelizationScope, autoStart, overlapMaxFiles, lifecycle, terminalReason, archivedAt,
                completionReview);
    }

    /**
     * The completion review's result recorded in the epic header (Model Work § An Epic's Actions): when the review ran
     * and its verdict. A {@code continue} verdict is no completion; only {@code complete} closes the through point.
     *
     * @param at      when the completion review ran
     * @param verdict the review's verdict
     * @since 0.1
     */
    public record CompletionReview(Instant at, Verdict verdict) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public CompletionReview {
            Objects.requireNonNull(at, "at");
            Objects.requireNonNull(verdict, "verdict");
        }
    }

    /**
     * The verdict of a completion review (Model Work § Epic Workflow, {@code epic.review-completion}).
     *
     * @since 0.1
     */
    public enum Verdict {
        /** The completion review found the epic complete. */
        COMPLETE("complete"),
        /** The completion review proposed rows; it is no completion. */
        CONTINUE("continue");

        private final String wireName;

        Verdict(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the value in the schema file and the document */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * One source of the epic's source directory (Store Schemas § Epic Header, {@code sources[]}).
     *
     * @param sourceId  the source's identity, at least one character
     * @param kind      the source's kind
     * @param reference the issue's or pull request's URL, a lesson id, a document's name; {@code null} for a
     *                  description and the local changes
     * @param digest    the SHA-256 of the source, 64 lower-case hexadecimal digits
     * @since 0.1
     */
    @Builder
    public record Source(String sourceId, SourceKind kind, @Nullable String reference, String digest) {

        /**
         * @throws IllegalArgumentException if a member is out of its bound
         * @throws NullPointerException     if a non-nullable value is {@code null}
         */
        public Source {
            Objects.requireNonNull(sourceId, "sourceId");
            if (sourceId.isEmpty()) {
                throw new IllegalArgumentException("a source_id is at least 1 character");
            }
            Objects.requireNonNull(kind, "kind");
            if (reference != null && reference.codePointCount(0, reference.length()) > 2048) {
                throw new IllegalArgumentException("a reference is at most 2048 characters: "
                        + reference.codePointCount(0, reference.length()));
            }
            Objects.requireNonNull(digest, "digest");
            if (!DIGEST.matcher(digest).matches()) {
                throw new IllegalArgumentException("a digest is 64 lower-case hexadecimal digits: " + digest);
            }
        }
    }

    /**
     * One workstream of the epic's decomposition (Store Schemas § Epic Header, {@code workstreams[]}).
     *
     * @param workstreamId the workstream's identity
     * @param title        the display title, 3 to 200 characters
     * @param order        the workstream's place, 1 to 999
     * @since 0.1
     */
    public record Workstream(String workstreamId, String title, int order) {

        /**
         * @throws IllegalArgumentException if a member is out of its bound
         * @throws NullPointerException     if a non-nullable value is {@code null}
         */
        public Workstream {
            Objects.requireNonNull(workstreamId, "workstreamId");
            if (!WORKSTREAM_ID.matcher(workstreamId).matches()) {
                throw new IllegalArgumentException("'workstream_id' is not an identifier: " + workstreamId);
            }
            Objects.requireNonNull(title, "title");
            var titleLength = title.codePointCount(0, title.length());
            if (titleLength < 3 || titleLength > 200) {
                throw new IllegalArgumentException("a workstream title is 3 to 200 characters: " + titleLength);
            }
            if (order < 1 || order > 999) {
                throw new IllegalArgumentException("an order is 1 to 999: " + order);
            }
        }
    }

    /**
     * The coarse lifecycle of the epic (Store Schemas § Epic Header, {@code lifecycle}).
     *
     * @since 0.1
     */
    public enum Lifecycle {
        /** From creation until the first agreed decomposition. */
        DECOMPOSING("decomposing"),
        /** From the first agreed decomposition on. */
        ACTIVE("active"),
        /** Set by the archive, together with {@code terminal_reason} and {@code archived_at}. */
        TERMINAL("terminal");

        private final String wireName;

        Lifecycle(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the value in the schema file and the document */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * Why a terminal epic ended (Store Schemas § Epic Header, {@code terminal_reason}); a released epic keeps its
     * header and records {@code released} in the machine store only.
     *
     * @since 0.1
     */
    public enum TerminalReason {
        /** The operator's archive passed its archive check. */
        COMPLETED("completed"),
        /** The operator's cancel ended the epic. */
        CANCELLED("cancelled");

        private final String wireName;

        TerminalReason(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the value in the schema file and the document */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * What a source of the epic's source directory is (Store Schemas § Epic Header, {@code sources[].kind}).
     *
     * @since 0.1
     */
    public enum SourceKind {
        /** The epic's description. */
        DESCRIPTION("description"),
        /** A document the start copied or moved. */
        DOCUMENTS("documents"),
        /** An issue. */
        ISSUE("issue"),
        /** A pull request. */
        PR("pr"),
        /** A claimed lesson. */
        LESSON("lesson"),
        /** The local changes of the checkout. */
        LOCAL_CHANGES("local_changes");

        private final String wireName;

        SourceKind(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the value in the schema file and the document */
        public String wireName() {
            return wireName;
        }
    }
}
