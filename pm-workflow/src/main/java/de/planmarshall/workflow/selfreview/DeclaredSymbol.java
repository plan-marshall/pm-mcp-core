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

import de.planmarshall.workflow.finalize.LineRange;

/**
 * A symbol whose declaration a change added, changed or removed.
 *
 * @param path    the path of the file that declares it
 * @param name    the simple name other files use for it
 * @param kind    what the symbol is
 * @param lines   its lines at the head; {@code null} when the head no longer declares it
 * @param visible whether a file other than its own can use it, by the rules of its language
 * @since 0.1
 */
@Builder
public record DeclaredSymbol(String path, String name, Kind kind, @Nullable LineRange lines, boolean visible) {

    /** What a symbol is. */
    public enum Kind {
        /** A method or a constructor, whose consumers call it. */
        MEMBER,
        /** A type, whose consumers refer to it. */
        TYPE,
        /** A field or an enum constant, whose consumers refer to it. */
        FIELD
    }

    /**
     * @throws NullPointerException if a required component is {@code null}
     */
    public DeclaredSymbol {
        Objects.requireNonNull(path, "path");
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(kind, "kind");
    }

    /** @return the lines at the head; empty when the head no longer declares the symbol */
    public Optional<LineRange> atHead() {
        return Optional.ofNullable(lines);
    }
}
