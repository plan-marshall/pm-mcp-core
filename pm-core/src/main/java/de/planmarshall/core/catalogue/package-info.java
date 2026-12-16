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
 * The one catalogue mechanism of the engine (Domain Extensions § Catalogues as Data, PM-EXT-9): the three levels
 * (release, machine, project, with no epic level), the key member, the shallow member merge, the switch-off, the retired
 * keys, the member provenance, the owner classes and the canonical digest.
 * <p>
 * A catalogue contributes a {@link de.planmarshall.core.catalogue.CatalogueDescriptor} (its key member, its
 * team-settable members, its sealed host-deciding members, its merge mode, its levels, its implementation member and
 * its validator) and a release list of records with the retired keys. {@link CatalogueLoader} reads the release and the
 * machine and project level files, verifies the HMAC sidecar of a sealed file, merges level by level, refuses an
 * invalid record with its finding while the lower record stays in force, and returns the effective
 * {@link de.planmarshall.core.catalogue.Catalogue}.
 *
 * Specification:
 * <ul>
 * <li>{@code doc/specification/domain-extensions/07-catalogues.adoc}</li>
 * <li>{@code doc/specification/store-schemas/12-machine-stores.adoc} (Catalogue Level Files)</li>
 * <li>{@code doc/specification/store-schemas/13-leases-integrity-testing.adoc} (locks)</li>
 * </ul>
 */
@NullMarked
package de.planmarshall.core.catalogue;

import org.jspecify.annotations.NullMarked;
