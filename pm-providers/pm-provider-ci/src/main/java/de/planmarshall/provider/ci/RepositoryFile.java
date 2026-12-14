/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.provider.ci;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.provider.http.Result;

/**
 * The answer of {@code ci.repo-file}: one file of a repository at a named ref, the object identity of its blob and the
 * completeness of the read.
 * <p>
 * The content is remote text: this contract returns it unvalidated and says so, and the consumer runs the level-1
 * validator on it before a model sees it. A file the forge returns no content for (GitHub's contents read answers an
 * empty content and the encoding {@code none} above its inline limit) is {@link CheckRuns.Completeness#PROVIDER_RESULT_CAP}
 * with an empty content, never a cut file presented as the whole one.
 * <p>
 * A path the read refuses is answered {@link de.planmarshall.provider.http.Result.Outcome#REJECTED} with a
 * {@link Refusal} detail, before the forge is asked for a traversal segment and after it for an entry the forge itself
 * refuses to hand out: a directory, a symbolic link and a submodule are closed refusals and are never followed.
 *
 * @param path         the path of the file in the repository
 * @param ref          the ref the file was read at, as the read named it
 * @param objectId     the forge's identity of the blob
 * @param content      the file's text; empty where the forge returned no content inline
 * @param completeness whether the read is complete, or the bound that cut it
 * @since 0.1
 */
@Builder
public record RepositoryFile(String path, String ref, String objectId, String content,
CheckRuns.Completeness completeness) {

    /** The closed refusal of a path the forge hands out as something other than one file. */
    public enum Refusal {
        /** The path names a directory. */
        DIRECTORY("the path is a directory, not one file"),
        /** The path names a symbolic link, which is never followed. */
        SYMBOLIC_LINK("the path is a symbolic link, which is never followed"),
        /** The path names a submodule, which is never followed. */
        SUBMODULE("the path is a submodule, which is never followed");

        private final String detail;

        Refusal(String detail) {
            this.detail = detail;
        }

        /**
         * @return the detail a refused result carries
         */
        public String detail() {
            return detail;
        }
    }

    /**
     * @param path         the file path
     * @param ref          the ref
     * @param objectId     the blob identity
     * @param content      the content
     * @param completeness the completeness of the read
     * @throws NullPointerException     if a component is {@code null}
     * @throws IllegalArgumentException if the path or the ref is blank
     */
    public RepositoryFile {
        requireText(path, "path");
        requireText(ref, "ref");
        requireText(objectId, "objectId");
        Objects.requireNonNull(content, "content");
        Objects.requireNonNull(completeness, "completeness");
    }

    /**
     * The refusal of the path a repository-file read addresses, decided before anything is sent: a path is one
     * relative path of plain segments, so an absolute path, an empty segment and a {@code .} or {@code ..} segment are
     * refused.
     *
     * @param path the path the read addresses
     * @return the reason the path is refused; empty when it is one plain relative path
     */
    public static Optional<String> pathRefusal(String path) {
        if (path.isBlank()) {
            return Optional.of("the path is never blank");
        }
        if (path.startsWith("/") || path.endsWith("/") || path.contains("\\")) {
            return Optional.of("the path is not one relative path of plain segments");
        }
        List<String> segments = List.of(path.split("/", -1));
        boolean foreign = segments.stream()
                .anyMatch(segment -> segment.isEmpty() || ".".equals(segment) || "..".equals(segment));
        return foreign ? Optional.of("the path carries a segment outside the repository") : Optional.empty();
    }

    /**
     * The file of a forge's answer: its content decoded from the base64 the answer carries, or the empty content of a
     * file the forge returns no inline content for (an encoding other than {@code base64}).
     *
     * @param path     the path the read addressed
     * @param ref      the ref the read addressed
     * @param objectId the forge's blob identity; {@code null} where the answer carries none
     * @param encoding the encoding of the content; {@code null} where the answer carries none
     * @param content  the encoded content; {@code null} where the answer carries none
     * @return the file; {@code PROVIDER_RESULT_CAP} with an empty content for a file the forge returns no content for;
     *         {@code FAILED} for an answer that lacks a member or carries no base64
     */
    public static Result<RepositoryFile> read(String path, String ref, @Nullable String objectId,
            @Nullable String encoding, @Nullable String content) {
        if (objectId == null || encoding == null || content == null) {
            return Result.of(Result.Outcome.FAILED, "the file answer carries no identity, encoding or content");
        }
        if (!"base64".equals(encoding)) {
            RepositoryFile unencoded = RepositoryFile.builder().path(path).ref(ref).objectId(objectId).content("")
                    .completeness(CheckRuns.Completeness.PROVIDER_RESULT_CAP).build();
            return Result.ok(unencoded, unencoded.completeness().complete());
        }
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(content.replaceAll("\\s", ""));
        } catch (IllegalArgumentException _) {
            return Result.of(Result.Outcome.FAILED, "the file content is not base64");
        }
        RepositoryFile file = RepositoryFile.builder().path(path).ref(ref).objectId(objectId)
                .content(new String(bytes, StandardCharsets.UTF_8))
                .completeness(CheckRuns.Completeness.COMPLETE).build();
        return Result.ok(file, file.completeness().complete());
    }

    /**
     * @param path the path a file read addresses
     * @param ref  the ref the read addresses
     * @return the reason the read is refused before anything is sent; empty when the path is one plain relative path
     *         and the ref is not blank
     */
    public static Optional<String> readRefusal(String path, String ref) {
        Optional<String> pathRefusal = pathRefusal(path);
        if (pathRefusal.isPresent()) {
            return pathRefusal;
        }
        return ref.isBlank() ? Optional.of("the ref is never blank") : Optional.empty();
    }

    private static void requireText(String value, String name) {
        Objects.requireNonNull(value, name);
        if (value.isBlank()) {
            throw new IllegalArgumentException(name + " is never blank");
        }
    }
}
