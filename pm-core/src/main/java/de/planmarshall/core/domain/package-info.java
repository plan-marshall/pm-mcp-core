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
 * The domain extensions: the four axes of a domain and the descriptors that declare them.
 * <p>
 * This package holds the declarative domain descriptor {@code classpath:/domains/<domain_id>.json} with its closed,
 * fail-closed validation ({@link de.planmarshall.core.domain.DomainDescriptor},
 * {@link de.planmarshall.core.domain.DomainDescriptorValidator},
 * {@link de.planmarshall.core.domain.DomainDescriptors}), the discovered module facts Axis A evaluates
 * ({@link de.planmarshall.core.domain.DiscoveredModuleFacts}), Axis A (skill loading, profile mapping and
 * applicability: {@link de.planmarshall.core.domain.SkillLoadingAxis},
 * {@link de.planmarshall.core.domain.DeclarativeDomainAxisA},
 * {@link de.planmarshall.core.domain.DomainCatalog}) and Axis B (the file-to-build classification of a build system:
 * {@link de.planmarshall.core.domain.BuildRoutingAxis},
 * {@link de.planmarshall.core.domain.DeclarativeBuildSystemAxisB}). Axes C and D are their own plans and read their
 * declared members from the validated descriptor.
 * <p>
 * Specification: {@code doc/specification/domain-extensions/01-four-axis-architecture.adoc}; developer guide:
 * {@code pm-core/doc/developer/core-domain.adoc}.
 */
@NullMarked
package de.planmarshall.core.domain;

import org.jspecify.annotations.NullMarked;
