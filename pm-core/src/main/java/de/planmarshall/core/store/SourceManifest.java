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

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.text.Normalizer;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The manifest {@code sources/sources.json} of an entry's source directory or of a plan's (Filesystem Layout § The
 * Source Directory): the record of the sources a start holds, one {@link Source} per stored source, and the revision
 * every write of a source advances.
 * <p>
 * The manifest is the record of the sources, not a second copy of them: a source is a set of files of the source
 * directory, each with its size and SHA-256, verified against the manifest when it is read. A stored source is never
 * changed; a source added later is a new entry of the manifest.
 *
 * @param revision the revision of the manifest, advanced by every write
 * @param sources  the sources, each with a source id of its own
 * @since 0.1
 */
@Builder
public record SourceManifest(long revision, List<Source> sources) {

    /** The format version of the manifest that is read and written. */
    public static final int FORMAT_VERSION = 1;

    /** The longest reference the schema admits. */
    public static final int MAX_REFERENCE = 2048;

    /** The longest origin the schema admits. */
    public static final int MAX_ORIGIN = 512;

    /** The longest verdict reason the schema admits. */
    public static final int MAX_VERDICT_REASON = 2000;

    private static final Pattern SOURCE_ID = Pattern.compile("[a-z][a-z0-9_]{0,63}");
    private static final Pattern SHA256 = Pattern.compile("[0-9a-f]{64}");

    /**
     * @throws NullPointerException     if the sources are {@code null}
     * @throws IllegalArgumentException if the revision is negative, a source id is used twice, a file path is stored
     *                                  by more than one source or repeats another in case or in another Unicode
     *                                  normalisation form, one stored path is the directory of another, the file name
     *                                  of the manifest is used as a stored path, or a source breaks its rules
     */
    public SourceManifest {
        Objects.requireNonNull(sources, "sources");
        if (revision < 0) {
            throw new IllegalArgumentException("'revision' must not be negative: " + revision);
        }
        sources = List.copyOf(sources);
        var ids = new HashSet<String>();
        var paths = new HashMap<String, String>();
        for (var source : sources) {
            if (!ids.add(source.sourceId())) {
                throw new IllegalArgumentException("The source id '%s' is used twice".formatted(source.sourceId()));
            }
            for (var file : source.files()) {
                requireDistinctPath(source.sourceId(), file.path(), paths);
            }
        }
    }

    /**
     * The sources are one set of files of one directory, so a path is stored once: the second source that names it is
     * refused here, where the manifest is built, instead of the move writing one file twice. The comparison folds the
     * case and unifies the Unicode normalisation form, because a case-insensitive or normalisation-insensitive
     * filesystem addresses one file either way and the paths are the operator's file names; a path that is the
     * directory of another is refused too, because one create target cannot be a file and a directory at once. Each
     * rule answers with its own message, so a refusal names what the two paths have in common and not a text four
     * rules share.
     */
    private static void requireDistinctPath(String sourceId, String path, Map<String, String> paths) {
        var folded = fold(path);
        var reserved = fold(SourceManifestCodec.FILE_NAME);
        if (reserved.equals(folded) || folded.startsWith(reserved + "/")) {
            throw new IllegalArgumentException("The source '%s' stores the reserved path '%s'".formatted(sourceId, path));
        }
        for (var stored : paths.entrySet()) {
            if (folded.equals(stored.getKey())) {
                throw new IllegalArgumentException(collision(path, stored.getValue()));
            }
            if (nests(folded, stored.getKey())) {
                throw new IllegalArgumentException(("The source file '%s' and '%s' are one file and its directory, "
                        + "which one create target cannot be").formatted(path, stored.getValue()));
            }
        }
        paths.put(folded, path);
    }

    /**
     * The refusal of one collision, by the rule that makes the two names address one file: the same path stored twice,
     * two names in one Unicode normalisation form, or two names whose case the fold unifies. A pair whose names differ
     * in case and whose normalisation forms differ is the case rule: the fold's case mapping unifies what the
     * normalisation comparison did not. The case rule states the fold's width, because the fold maps the full case of a
     * name and so unifies more than case: {@code ß} and {@code ss}, {@code ı} and {@code i}, and a ligature and its
     * letters.
     */
    private static String collision(String path, String stored) {
        if (path.equals(stored)) {
            return "The source file '%s' is stored twice".formatted(path);
        }
        if (normalised(path).equals(normalised(stored))) {
            return ("The source file '%s' and '%s' differ only in their Unicode normalisation form, which a "
                    + "normalisation-insensitive filesystem addresses as one file").formatted(path, stored);
        }
        return ("The source file '%s' and '%s' differ only in case: the case fold maps the full case of a name, so it "
                + "also unifies 'ß' with 'ss', 'ı' with 'i' and a ligature with its letters").formatted(path, stored);
    }

    /** @return the path in the Unicode normalisation form the fold compares, NFC */
    private static String normalised(String path) {
        return Normalizer.normalize(path, Normalizer.Form.NFC);
    }

    /**
     * @return the case-folded, normalisation-unified form of a stored path, the form a case-insensitive or
     *         normalisation-insensitive filesystem addresses. The path is normalized to NFC before AND after the case
     *         fold: before, because a macOS filesystem is normalisation-insensitive and an operator's typed name and a
     *         directory listing can spell one file in two forms; after, because the case mapping can itself produce a
     *         non-NFC string, so a pair that differs only in the order of a combining mark would otherwise be admitted.
     *         The fold is then upper case then lower case, because the lower case of a capital sigma is otherwise a
     *         final sigma and the two forms would not meet. It errs toward a collision, never toward a missed one: a
     *         pair the fold makes equal — {@code ß} and {@code ss}, {@code ı} and {@code i}, a ligature and its
     *         letters, and a composed and a decomposed name — is refused even where a case-sensitive filesystem keeps
     *         the two files apart. The operator kept that width on 2026-11-23 (ADR core-store/084 rule 1).
     */
    private static String fold(String path) {
        var cased = normalised(path).toUpperCase(Locale.ROOT).toLowerCase(Locale.ROOT);
        return normalised(cased);
    }

    /** @return whether one of two case-folded paths lies below the other */
    private static boolean nests(String first, String second) {
        return first.startsWith(second + "/") || second.startsWith(first + "/");
    }

    /**
     * @return the manifest of an entry's empty source directory
     */
    public static SourceManifest empty() {
        return new SourceManifest(0, List.of());
    }

    /**
     * @param sourceId a source id
     * @return the source of that id; empty if the manifest holds none
     */
    public Optional<Source> source(String sourceId) {
        return sources.stream().filter(source -> source.sourceId().equals(sourceId)).findFirst();
    }

    /**
     * @return whether a source of the manifest is third-party content ({@link Trust#THIRD_PARTY}): a plan that holds
     *         one counts as a plan that read text marked untrusted, although the source itself is never screened
     *         (Model Work § Third-Party Content on This Machine)
     */
    public boolean holdsThirdPartyContent() {
        return sources.stream().anyMatch(source -> source.trust() == Trust.THIRD_PARTY);
    }

    /**
     * @param source a source to add
     * @return the manifest with the source added and its revision advanced
     * @throws IllegalArgumentException if the source id is used already
     */
    public SourceManifest withSource(Source source) {
        Objects.requireNonNull(source, "source");
        if (this.source(source.sourceId()).isPresent()) {
            throw new IllegalArgumentException("The source id '%s' is used already".formatted(source.sourceId()));
        }
        var added = new ArrayList<>(sources);
        added.add(source);
        return new SourceManifest(revision + 1, added);
    }

    /**
     * The manifest with the verdict of one source changed. Its files, its reference and its trust stay as they are: a
     * stored source is never rewritten, only its verdict moves.
     *
     * @param sourceId the source, one from outside the machine
     * @param verdict  its new verdict
     * @param reason   the operator's reason; required for {@link Verdict#ACCEPTED} and {@code null} for every other
     * @return the manifest with the next revision
     * @throws IllegalArgumentException if the manifest has no such source, or if the source takes no such verdict
     */
    public SourceManifest withVerdict(String sourceId, Verdict verdict, @Nullable String reason) {
        Objects.requireNonNull(verdict, "verdict");
        var changed = source(sourceId)
                .orElseThrow(() -> new IllegalArgumentException("The manifest has no source '%s'".formatted(sourceId)))
                .toBuilder().verdict(verdict).verdictReason(reason).build();
        return new SourceManifest(revision + 1, sources.stream()
                .map(source -> source.sourceId().equals(sourceId) ? changed : source).toList());
    }

    /**
     * What a source is.
     *
     * @since 0.1
     */
    public enum Kind {
        /** A description, as written. */
        DESCRIPTION("description"),
        /** Documents, as copied or moved. */
        DOCUMENTS("documents"),
        /** An issue of a forge. */
        ISSUE("issue"),
        /** A pull request of a forge. */
        PR("pr"),
        /** A lesson as claimed. */
        LESSON("lesson"),
        /** Captured local changes. */
        LOCAL_CHANGES("local_changes"),
        /** The staged section of the epic's queue row. */
        EPIC_ROW("epic_row");

        private final String wireName;

        Kind(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the value in the manifest */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName the name of a value in the manifest
         * @return the value of that name; empty if no value has it
         */
        public static Optional<Kind> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
        }
    }

    /**
     * Where a source came from, which decides whether it is trusted.
     *
     * @since 0.1
     */
    public enum Trust {
        /** What the operator wrote and what is on this machine. */
        TRUSTED("trusted"),
        /**
         * Documents on this machine the operator marked as written by others: third-party content, never screened,
         * and read by its plan as text marked untrusted (Model Work § Third-Party Content on This Machine).
         */
        THIRD_PARTY("third_party"),
        /** What comes from outside the machine. */
        UNTRUSTED("untrusted");

        private final String wireName;

        Trust(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the value in the manifest */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName the name of a value in the manifest
         * @return the value of that name; empty if no value has it
         */
        public static Optional<Trust> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
        }
    }

    /**
     * The screening verdict of an external source.
     *
     * @since 0.1
     */
    public enum Verdict {
        /** Stored and not screened yet. */
        UNSCREENED("unscreened"),
        /** Screened and clean. */
        CLEAN("clean"),
        /** Screened and suspicious. */
        SUSPICIOUS("suspicious"),
        /** The operator accepted a suspicious source with a reason. */
        ACCEPTED("accepted");

        private final String wireName;

        Verdict(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the value in the manifest */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName the name of a value in the manifest
         * @return the value of that name; empty if no value has it
         */
        public static Optional<Verdict> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
        }
    }

    /**
     * One source of the manifest.
     *
     * @param sourceId      the id of the source, unique in its manifest
     * @param kind          what the source is
     * @param reference     where the source is named, for an issue or a pull request its URL
     * @param origin        where it came from; {@link ChatOrigin#KIND} exactly for a description a chat proposed
     * @param trust         whether it is trusted
     * @param files         the stored files, relative to the source directory
     * @param addedAt       the instant the source was stored
     * @param verdict       the screening verdict of an external source; {@code null} for a trusted one and for a
     *                      third-party one, which is never screened
     * @param verdictReason the operator's reason of an accepted source; {@code null} otherwise
     * @param chatOrigin    the chat and the turn that proposed a description the operator accepted (PM-WF-24); the
     *                      manifest then writes it as the member {@code origin} in place of the text. {@code null}
     *                      for every other source
     * @since 0.1
     */
    @Builder(toBuilder = true)
    public record Source(String sourceId, Kind kind, String reference, String origin, Trust trust,
    List<SourceFile> files, Instant addedAt, @Nullable Verdict verdict, @Nullable String verdictReason,
    @Nullable ChatOrigin chatOrigin) {

        /**
         * @throws NullPointerException     if a non-nullable component is {@code null}
         * @throws IllegalArgumentException if a value breaks its rules
         */
        public Source {
            requireSourceId(sourceId);
            Objects.requireNonNull(kind, "kind");
            requireText(reference, "reference", MAX_REFERENCE);
            requireText(origin, "origin", MAX_ORIGIN);
            requireOriginForm(sourceId, kind, origin, chatOrigin);
            Objects.requireNonNull(trust, "trust");
            files = requireFiles(sourceId, files);
            Objects.requireNonNull(addedAt, "addedAt");
            requireVerdict(sourceId, trust, verdict, verdictReason);
        }

        /**
         * The member {@code origin} is a text or the chat object, never both and never one in the other's place: the
         * text {@code chat} and a text that is a JSON object belong to the object form.
         */
        private static void requireOriginForm(String sourceId, Kind kind, String origin,
                @Nullable ChatOrigin chatOrigin) {
            if (chatOrigin != null && kind != Kind.DESCRIPTION) {
                throw new IllegalArgumentException(
                        "only a description has a chat as its 'origin': %s".formatted(sourceId));
            }
            if ((chatOrigin != null) != ChatOrigin.KIND.equals(origin)) {
                throw new IllegalArgumentException(
                        "the 'origin' %s names the chat and the turn exactly as an object: %s"
                                .formatted(ChatOrigin.KIND, sourceId));
            }
            if (origin.strip().startsWith("{")) {
                throw new IllegalArgumentException(
                        "an 'origin' that is an object is no text: %s".formatted(sourceId));
            }
        }

        private static void requireSourceId(String sourceId) {
            Objects.requireNonNull(sourceId, "sourceId");
            if (!SOURCE_ID.matcher(sourceId).matches()) {
                throw new IllegalArgumentException("'source_id' is not a source id: " + sourceId);
            }
        }

        private static void requireText(String value, String name, int maximum) {
            Objects.requireNonNull(value, name);
            if (value.isBlank() || value.length() > maximum) {
                throw new IllegalArgumentException("'%s' must be 1 to %d characters".formatted(name, maximum));
            }
        }

        private static List<SourceFile> requireFiles(String sourceId, @Nullable List<SourceFile> files) {
            Objects.requireNonNull(files, "files");
            var copy = List.copyOf(files);
            if (copy.isEmpty()) {
                throw new IllegalArgumentException("The source '%s' holds no file".formatted(sourceId));
            }
            return copy;
        }

        private static void requireVerdict(String sourceId, Trust trust, @Nullable Verdict verdict,
                @Nullable String verdictReason) {
            if (verdictReason != null && verdictReason.isBlank()) {
                throw new IllegalArgumentException("'verdict_reason' must not be blank");
            }
            if (verdictReason != null && verdictReason.length() > MAX_VERDICT_REASON) {
                throw new IllegalArgumentException("'verdict_reason' has more than %d characters".formatted(
                        MAX_VERDICT_REASON));
            }
            if (trust == Trust.TRUSTED && verdict != null) {
                throw new IllegalArgumentException("A trusted source '%s' carries no verdict".formatted(sourceId));
            }
            if (trust == Trust.THIRD_PARTY && verdict != null) {
                throw new IllegalArgumentException(
                        "A third-party source '%s' is never screened and carries no verdict".formatted(sourceId));
            }
            if (trust == Trust.UNTRUSTED && verdict == null) {
                throw new IllegalArgumentException("An untrusted source '%s' carries a verdict".formatted(sourceId));
            }
            if (verdict != Verdict.ACCEPTED && verdictReason != null) {
                throw new IllegalArgumentException("Only an accepted source '%s' names a reason".formatted(sourceId));
            }
            if (verdict == Verdict.ACCEPTED && verdictReason == null) {
                throw new IllegalArgumentException("An accepted source '%s' names the operator's reason".formatted(
                        sourceId));
            }
        }
    }

    /**
     * One stored file of a source.
     *
     * @param path   the path of the file relative to the source directory
     * @param size   the size of the file, in bytes
     * @param sha256 the SHA-256 of the file, lower-case hexadecimal
     * @since 0.1
     */
    public record SourceFile(String path, long size, String sha256) {

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if the path is not relative and normalized, is no path of this platform (a
         *                                  NUL among its characters), the size is negative, or the digest is not a
         *                                  SHA-256
         */
        public SourceFile {
            Objects.requireNonNull(path, "path");
            if (path.isBlank() || path.startsWith("/") || Arrays.stream(path.split("/", -1))
                    .anyMatch(segment -> segment.isEmpty() || ".".equals(segment) || "..".equals(segment))) {
                throw new IllegalArgumentException("'path' is not a relative, normalized source path: " + path);
            }
            try {
                Path.of(path);
            } catch (InvalidPathException e) {
                throw new IllegalArgumentException("'path' is no path of this platform: " + path, e);
            }
            if (size < 0) {
                throw new IllegalArgumentException("'size' must not be negative: " + size);
            }
            Objects.requireNonNull(sha256, "sha256");
            if (!SHA256.matcher(sha256).matches()) {
                throw new IllegalArgumentException("'sha256' is not a lower-case SHA-256: " + sha256);
            }
        }
    }
}
