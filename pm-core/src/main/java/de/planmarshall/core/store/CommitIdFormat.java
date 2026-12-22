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

import java.util.regex.Pattern;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

/**
 * The one pattern of a full commit id of the status schema: 40 hexadecimal digits, or 64 for a SHA-256 object name,
 * in lower case. The step records, the firings and the verdict-currency evaluator read this one pattern.
 *
 * @since 0.1
 */
@UtilityClass
public class CommitIdFormat {

    /** The full-object-name pattern of the status schema's {@code head_at_completion}, {@code h_rec} and {@code h_cur}. */
    public static final Pattern FULL_COMMIT_ID = Pattern.compile("^[0-9a-f]{40}([0-9a-f]{24})?$");

    /**
     * @param value a candidate commit id; may be {@code null}
     * @return whether the value is a full lower-case commit id of 40 or 64 hexadecimal digits
     */
    public static boolean isValid(@Nullable String value) {
        return value != null && FULL_COMMIT_ID.matcher(value).matches();
    }
}
