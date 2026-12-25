/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.kit;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * What one changed file is attributed to (PM-SKILL-6, one technology per file).
 * <p>
 * A file is attributed to at most one technology. Where a technology's glob is the most specific claim, the attribution
 * names the technology and the ecosystem it brings into the task. Where a path claim of a module is the most specific,
 * the file is that module's and has no technology of its own. Where no claim takes the file, or the most specific claims
 * of different owners are equally specific, it names neither, and the tie names its contenders.
 *
 * @param path       the repository-relative path of the file
 * @param technology the technology the file is attributed to; {@code null} where none takes it
 * @param ecosystem  the ecosystem of that technology; {@code null} where the file has no technology
 * @param module     the module whose path claim takes the file; {@code null} where no path claim wins
 * @param contenders the owners of the equally specific claims of a tie, sorted; empty where the attribution is decided
 * @param contendingTechnologies the contenders that are technologies, sorted, so that a module of the same name is not
 *                   taken for one
 * @since 0.1
 */
@Builder
public record FileAttribution(String path, @Nullable String technology, @Nullable String ecosystem,
@Nullable String module, List<String> contenders, List<String> contendingTechnologies) {

    /**
     * @throws NullPointerException if the path or a list of contenders is {@code null}
     */
    public FileAttribution {
        Objects.requireNonNull(path, "path");
        contenders = List.copyOf(Objects.requireNonNull(contenders, "contenders"));
        contendingTechnologies = List.copyOf(Objects.requireNonNull(contendingTechnologies, "contendingTechnologies"));
    }

    /** @return the technology the file is attributed to; empty where none takes it */
    public Optional<String> technologyValue() {
        return Optional.ofNullable(technology);
    }

    /** @return the ecosystem the file's technology brings; empty where the file has no technology */
    public Optional<String> ecosystemValue() {
        return Optional.ofNullable(ecosystem);
    }

    /** @return the module whose path claim takes the file; empty where no path claim wins */
    public Optional<String> moduleValue() {
        return Optional.ofNullable(module);
    }

    /** @return whether equally specific claims of different owners left the file without an attribution */
    public boolean tied() {
        return !contenders.isEmpty();
    }
}
