/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
/**
 * The build-system records of the build-system catalogue (Domain Extensions § Catalogues as Data, Build Systems).
 * <p>
 * A record of {@code build-system-v1} names the build system's descriptor globs, its wrappers, its default canonical
 * and discovery templates, and the compiled implementation ids of its discovery, build-log and coverage parsers. The
 * validator is handed the ids of the registries the record resolves against and refuses an id outside them as
 * {@code unknown_implementation}. {@link de.planmarshall.core.buildsystem.BuildSystemRecords} loads the shipped
 * catalogue, {@code classpath:/catalogues/build-systems.json}.
 *
 * @since 0.1
 */
@NullMarked
package de.planmarshall.core.buildsystem;

import org.jspecify.annotations.NullMarked;
