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

import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * One enrolled argument template of a canonical build verb or a discovery operation (Domain Extensions § Sealed Java
 * Interfaces for Axes A–D; Store Schemas § Tier 2 Enrolled Argument Templates).
 * <p>
 * {@code {module}} is the only template placeholder. A template that carries any other placeholder is refused at
 * construction, because a placeholder the engine does not substitute would reach the argument vector literally. A
 * template that names its build profile literally ({@code -Pintegration-tests}) is a literal argument, not a
 * placeholder, and renders unchanged.
 *
 * devoid of the module-argument group: the group and the whole-tree form are the enrolled command's contract
 * (`ProjectEnrolment.Argv`, `ArgumentCheck`), which a later plan wires; this type carries the declared vector Axis B
 * states and renders its one slot.
 *
 * @param arguments the argument vector template, in order
 * @since 0.1
 */
public record ArgumentTemplate(List<String> arguments) {

    /** The one placeholder the engine substitutes. */
    public static final String MODULE_SLOT = "{module}";

    private static final Pattern PLACEHOLDER = Pattern.compile("\\{([^{}]*)}");

    /**
     * @throws NullPointerException     if the list or an argument is {@code null}
     * @throws IllegalArgumentException if an argument carries a placeholder other than {@code {module}}
     */
    public ArgumentTemplate {
        arguments = List.copyOf(Objects.requireNonNull(arguments, "arguments"));
        for (var argument : arguments) {
            var matcher = PLACEHOLDER.matcher(argument);
            while (matcher.find()) {
                if (!MODULE_SLOT.equals(matcher.group())) {
                    throw new IllegalArgumentException("A template names no placeholder but {module}: "
                            + matcher.group());
                }
            }
        }
    }

    /**
     * @param module the path of the module, which the {@code {module}} slot receives
     * @return the argument vector with the slot substituted
     */
    public List<String> render(String module) {
        Objects.requireNonNull(module, "module");
        return arguments.stream().map(argument -> argument.replace(MODULE_SLOT, module)).toList();
    }
}
