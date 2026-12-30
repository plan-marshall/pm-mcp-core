/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.selfreview;

import java.util.Objects;
import java.util.Optional;


import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.workflow.sanity.SurfacerSelection;

/**
 * One file a surfacer is handed, with its content at the base and at the head.
 *
 * @param path     the repository-relative path at the head, or at the base for a file the change deleted
 * @param basePath the path at the base when the change renamed the file; {@code null} otherwise
 * @param base     the content at the base; {@code null} for a file the change added
 * @param head     the content at the head; {@code null} for a file the change deleted
 * @since 0.1
 */
@Builder
public record ChangedContent(String path, @Nullable String basePath, @Nullable String base, @Nullable String head) {

    /**
     * @throws NullPointerException     if the path is {@code null}
     * @throws IllegalArgumentException if the file has no content on either side
     */
    public ChangedContent {
        Objects.requireNonNull(path, "path");
        if (base == null && head == null) {
            throw new IllegalArgumentException("a changed file has a content at the base or at the head: " + path);
        }
    }

    /**
     * @param path the path of a file the change did not touch
     * @param text its content, the same on both sides
     * @return the file
     */
    public static ChangedContent unchanged(String path, String text) {
        Objects.requireNonNull(text, "text");
        return new ChangedContent(path, null, text, text);
    }

    /** @return the content at the base; empty for a file the change added */
    public Optional<String> atBase() {
        return Optional.ofNullable(base);
    }

    /** @return the content at the head; empty for a file the change deleted */
    public Optional<String> atHead() {
        return Optional.ofNullable(head);
    }

    /** @return the path at the base, which is {@link #path()} unless the change renamed the file */
    public String pathAtBase() {
        return basePath == null ? path : basePath;
    }

    /** @return the content class of the path */
    public String contentClass() {
        return SurfacerSelection.contentClassOf(path);
    }
}
