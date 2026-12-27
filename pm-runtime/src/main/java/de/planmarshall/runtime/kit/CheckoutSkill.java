/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.kit;

import java.util.Collections;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * A skill a project's checkout holds (PM-SKILL-6; Kits § The Project's Own Skills). It is listed only: none is part of a
 * kit before the operator adopts it through the intake.
 *
 * @param name          the name of the skill's directory, which becomes the item's id
 * @param path          the directory relative to the checkout, with {@code /}, after every link was resolved
 * @param harnesses     the profiles of the harnesses whose project skill directory holds it; empty for a skill of
 *                      {@code .marshall/skills/} alone, which is written for {@code PM-MCP}
 * @param installedFrom what the checkout's {@code skills-lock.json} says about the skill's source, or {@code null}
 *                      where it does not name the skill
 * @since 0.1
 */
@Builder
public record CheckoutSkill(String name, String path, Set<String> harnesses, KitImport.@Nullable Entry installedFrom) {

    /** @throws NullPointerException if a component that is never absent is {@code null} */
    public CheckoutSkill {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(path, "path");
        harnesses = Collections.unmodifiableSet(new TreeSet<>(Objects.requireNonNull(harnesses, "harnesses")));
    }

    /** @return the entry of the lock that names the skill, usable or refused; empty where the lock does not name it */
    public Optional<KitImport.Entry> installedFromValue() {
        return Optional.ofNullable(installedFrom);
    }
}
