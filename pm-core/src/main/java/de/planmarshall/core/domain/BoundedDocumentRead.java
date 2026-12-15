/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.domain;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.store.ConfinementOutcome.Confined;
import de.planmarshall.core.store.PathConfinement;
import de.planmarshall.core.store.WorkspaceRoots;

/**
 * The one confined, size-bounded document read of the {@code core.domain} resolvers (Domain Extensions § Core
 * Architectural Invariants): a document is read only when it lies inside the repository root and is at most
 * {@value #MAX_BYTES} bytes (1 MiB) of valid UTF-8, so a large document is never read whole and an unreadable or
 * non-UTF-8 document is reported as unreadable rather than mistaken for empty content.
 * <p>
 * {@code core.discovery}'s bounded read is package-private and {@code core.domain} may not import it, so this is the
 * domain package's own reader. The limit is recorded in ADR core-domain/007.
 *
 * @since 0.1
 */
@UtilityClass
public final class BoundedDocumentRead {

    /** The largest document the readers accept, in bytes (1 MiB). */
    public static final int MAX_BYTES = 1024 * 1024;

    /**
     * The outcome of one bounded document read.
     *
     * @since 0.1
     */
    public sealed interface Result permits Document, Oversized, Unreadable {
    }

    /**
     * The document's UTF-8 text within the bound.
     *
     * @param text the decoded text
     * @since 0.1
     */
    record Document(String text) implements Result {

        /** @throws NullPointerException if the text is {@code null} */
        public Document {
            Objects.requireNonNull(text, "text");
        }
    }

    /**
     * The document exceeds the byte bound and was not read.
     *
     * @param limitBytes the bound that was exceeded
     * @since 0.1
     */
    record Oversized(int limitBytes) implements Result {
    }

    /**
     * The document cannot be confined, read or decoded as UTF-8.
     *
     * @param reason what could not be done; a short statement that never names an absolute path
     * @since 0.1
     */
    record Unreadable(String reason) implements Result {

        /** @throws NullPointerException if the reason is {@code null} */
        public Unreadable {
            Objects.requireNonNull(reason, "reason");
        }
    }

    /**
     * Reads one document under the repository root within the size bound.
     *
     * @param root     the repository root
     * @param document the document to read
     * @return the decoded text, {@code oversized} or {@code unreadable}
     * @throws NullPointerException if an argument is {@code null}
     */
    public static Result read(Path root, Path document) {
        Objects.requireNonNull(root, "root");
        Objects.requireNonNull(document, "document");
        var confined = confine(root, document);
        if (confined.isEmpty()) {
            return new Unreadable("the document is outside the repository root or cannot be confined");
        }
        var file = confined.get();
        try {
            if (!Files.isRegularFile(file)) {
                return new Unreadable("the document is no regular file");
            }
            if (Files.size(file) > MAX_BYTES) {
                return new Oversized(MAX_BYTES);
            }
            byte[] bytes;
            try (var stream = Files.newInputStream(file)) {
                bytes = stream.readNBytes(MAX_BYTES + 1);
            }
            if (bytes.length > MAX_BYTES) {
                return new Oversized(MAX_BYTES);
            }
            return new Document(decodeUtf8(bytes));
        } catch (IOException e) {
            return new Unreadable("the document cannot be read: " + e.getClass().getSimpleName());
        }
    }

    private static Optional<Path> confine(Path root, Path document) {
        var outcome = PathConfinement.confine(new WorkspaceRoots(root.toAbsolutePath().normalize(), Set.of()),
                document.toAbsolutePath().normalize().toString());
        return outcome instanceof Confined confined ? Optional.of(confined.path()) : Optional.empty();
    }

    private static String decodeUtf8(byte[] bytes) throws CharacterCodingException {
        var decoder = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
        return decoder.decode(ByteBuffer.wrap(bytes)).toString();
    }
}
