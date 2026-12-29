/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.selfreview.java;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Stream;


import org.jspecify.annotations.Nullable;

/**
 * Which type extends which in one version of the handed files, by the simple names. The base and the head have one
 * each, because a change can give a type another parent or bind a type parameter to another type.
 *
 * @since 0.1
 */
final class Hierarchy {

    private final Map<String, Set<String>> supertypes = new HashMap<>();
    private final Map<String, Set<String>> headWords = new HashMap<>();

    /**
     * @param files the files of the version; {@code null} for one it does not have
     */
    Hierarchy(Stream<@Nullable JavaSource> files) {
        files.filter(Objects::nonNull).flatMap(file -> file.types().stream()).forEach(type -> {
            supertypes.computeIfAbsent(type.simpleName(), _ -> new HashSet<>()).addAll(type.supertypes());
            headWords.computeIfAbsent(type.simpleName(), _ -> new HashSet<>())
                    .addAll(List.of(type.head().split(" ")));
        });
    }

    /** @return the types a type names as those it extends */
    Set<String> extendedBy(String type) {
        return supertypes.getOrDefault(type, Set.of());
    }

    /** @return whether a type extends another one, over any number of types */
    boolean isExtending(String type, String other) {
        return isExtending(type, other, new HashSet<>());
    }

    private boolean isExtending(String type, String other, Set<String> seen) {
        var direct = extendedBy(type);
        return seen.add(type) && (direct.contains(other)
                || direct.stream().anyMatch(each -> isExtending(each, other, seen)));
    }

    /** @return whether two types are one, or one of them extends the other */
    boolean isRelated(String type, String other) {
        return type.equals(other) || isExtending(type, other) || isExtending(other, type);
    }

    /** @return whether the declaration of a type or of one it extends names a word */
    boolean names(String type, String word) {
        return headWords.entrySet().stream().anyMatch(head -> head.getValue().contains(word)
                && (head.getKey().equals(type) || isExtending(type, head.getKey())));
    }
}
