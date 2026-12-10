/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.profile;

import java.util.Optional;

/**
 * The seven canonical tool placeholders of the placeholder table (Harness Profiles § Normative Placeholder Syntax &
 * Resolution Table). Each is resolved from the member of the same name of a profile's {@code tools} block, so the table
 * is the target of the shipped profiles' {@code tools} and nothing here names a harness.
 * <p>
 * The table is closed. A {@code {{tool:<member>}}} whose member is not one of the seven is an unknown placeholder and
 * refuses the render; a member that is one of the seven but absent from a profile is a profile defect and refuses the
 * render too. A rendering dimension added later is resolved by the renderer beside this table, never as an eighth
 * member: the seven are the closed tool vocabulary of the specification.
 *
 * @since 0.1
 */
public enum ToolPlaceholder {

    /** {@code {{tool:read_file}}}, resolved from {@code tools.read_file}. */
    READ_FILE("read_file"),
    /** {@code {{tool:write_file}}}, resolved from {@code tools.write_file}. */
    WRITE_FILE("write_file"),
    /** {@code {{tool:edit_file}}}, resolved from {@code tools.edit_file}. */
    EDIT_FILE("edit_file"),
    /** {@code {{tool:search_code}}}, resolved from {@code tools.search_code}. */
    SEARCH_CODE("search_code"),
    /** {@code {{tool:find_files}}}, resolved from {@code tools.find_files}. */
    FIND_FILES("find_files"),
    /** {@code {{tool:run_shell}}}, resolved from {@code tools.run_shell}. */
    RUN_SHELL("run_shell"),
    /** {@code {{tool:ask_user}}}, resolved from {@code tools.ask_user}. */
    ASK_USER("ask_user");

    private final String member;

    ToolPlaceholder(String member) {
        this.member = member;
    }

    /** @return the member of the profile's {@code tools} block that resolves this placeholder */
    public String member() {
        return member;
    }

    /**
     * @param member the member a {@code {{tool:<member>}}} names
     * @return the placeholder of that member; empty for a member outside the seven
     */
    public static Optional<ToolPlaceholder> ofMember(String member) {
        for (var placeholder : values()) {
            if (placeholder.member.equals(member)) {
                return Optional.of(placeholder);
            }
        }
        return Optional.empty();
    }
}
