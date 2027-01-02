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

import lombok.experimental.UtilityClass;

/**
 * The member names of a registry entry, shared by its reader and its writer.
 *
 * @since 0.1
 */
@UtilityClass
class KitFields {

    static final String KIND = "kind";
    static final String ORIGIN = "origin";
    static final String REPLACED_BY = "replaced_by";
    static final String SOURCE = "source";
    static final String LOCATION = "location";
    static final String SUBPATH = "subpath";
    static final String PIN = "pin";
    static final String RELEASE_URL = "release_url";
    static final String RECORDED_AT = "recorded_at";
    static final String LICENCE = "licence";
    static final String NAME = "name";
    static final String NOTICE = "notice";
    static final String RESERVED_NAME = "reserved_name";
    static final String READ_FROM = "read_from";
    static final String SENDS_CONFIRMED = "sends_confirmed";
    static final String DIGESTS = "digests";
    static final String VERDICTS = "verdicts";
    static final String LEVEL_1 = "level_1";
    static final String SCREENER = "screener";
    static final String ACCEPTED_REASON = "accepted_reason";
    static final String UNTRUSTED = "untrusted";
    static final String LABELS = "labels";
    static final String ECOSYSTEM = "ecosystem";
    static final String TECHNOLOGIES = "technologies";
    static final String CONCERNS = "concerns";
    static final String ACTIVITIES = "activities";
    static final String PROVIDES = "provides";
    static final String REFINES = "refines";
    static final String USE = "use";
    static final String STATUS = "status";
    static final String STATE = "state";
    static final String REASON = "reason";
    static final String NEW_SOURCE = "new_source";
    static final String SERVER = "server";
    static final String CREDENTIAL_KEY = "credential_key";
    static final String CONNECT_TIMEOUT_SECONDS = "connect_timeout_seconds";
    static final String READ_TIMEOUT_SECONDS = "read_timeout_seconds";
    static final String TOOLS = "tools";
    static final String DESCRIPTION = "description";
    static final String INPUT_SCHEMA = "input_schema";
    static final String OUTPUT_SCHEMA = "output_schema";
    static final String ANNOTATIONS = "annotations";

    /** The one value of {@link #USE}. */
    static final String USE_REFERENCE = "reference";
}
