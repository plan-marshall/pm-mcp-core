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
 * {@link de.planmarshall.core.domain.DeclarativeBuildSystemAxisB}), the Axis-C contract with the values a resolver returns
 * ({@link de.planmarshall.core.domain.EdgeDerivationAxis},
 * {@link de.planmarshall.core.domain.ResolverExecutionResult}, {@link de.planmarshall.core.domain.RawEdge},
 * {@link de.planmarshall.core.domain.WorkspaceDiscoveryContext}) and the Axis-D contract with its one declarative adapter
 * ({@link de.planmarshall.core.domain.PathOwnershipAxis},
 * {@link de.planmarshall.core.domain.DeclarativeDomainAxisD}, {@link de.planmarshall.core.domain.PathClaimSet}). The domain
 * detection over a plan's footprint with its match provenance is this package's as well
 * ({@link de.planmarshall.core.domain.DomainDetector}, {@link de.planmarshall.core.domain.DomainDetection},
 * {@link de.planmarshall.core.domain.DomainMatch}), with the project's overrides of it
 * ({@link de.planmarshall.core.domain.DomainOverridesReader},
 * {@link de.planmarshall.core.domain.DomainOverrides}), the widen-only union and the one narrowing
 * ({@link de.planmarshall.core.domain.DomainNarrowing}). The merges
 * over the two axes live in {@code de.planmarshall.core.architecture}, which this package never imports.
 * <p>
 * Specification: {@code doc/specification/domain-extensions/01-four-axis-architecture.adoc};
 * {@code doc/specification/domain-extensions/02-merge-algorithms.adoc};
 * {@code doc/specification/phase-workflows/01-planning-phases-1-2.adoc} (Widen-Only Domain Re-Merge); developer guide:
 * {@code pm-core/doc/developer/core-domain.adoc}.
 */
@NullMarked
package de.planmarshall.core.domain;

import org.jspecify.annotations.NullMarked;
