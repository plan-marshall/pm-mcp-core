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
 * The discovery of the modules of a project and of their facts (Domain Extensions § Server-Owned Module Discovery).
 * <p>
 * {@link de.planmarshall.core.discovery.ModuleDiscovery} is the live crawl: it confines the project root through
 * {@code core.store} ({@link de.planmarshall.core.store.PathConfinement}) and produces a
 * {@link de.planmarshall.core.discovery.ModuleDiscoverySnapshot} of the module facts Axis A reads
 * ({@link de.planmarshall.core.domain.DiscoveredModuleFacts}) keyed by the live descriptor tree hash, with a per
 * descriptor diagnostic for a malformed declaration. The compiled-in parsers read only what a file declares literally:
 * {@link de.planmarshall.core.discovery.PomDescriptorParser},
 * {@link de.planmarshall.core.discovery.GradleDescriptorParser},
 * {@link de.planmarshall.core.discovery.PackageJsonParser} over the bounded JSON tree of
 * {@link de.planmarshall.core.discovery.JsonTreeReader}, and
 * {@link de.planmarshall.core.discovery.PyprojectParser} over the strict subset reader
 * {@link de.planmarshall.core.discovery.TomlSubsetReader}. {@link de.planmarshall.core.discovery.DocumentationScan} and
 * {@link de.planmarshall.core.discovery.MarshallPluginScan} are the file-tree scans of their modules.
 * <p>
 * {@link de.planmarshall.core.discovery.ModuleCrawl} runs the crawl over two trees for the change map of a plan: the
 * tree at a base revision, read from git objects through {@link de.planmarshall.core.spi.WorktreeGitRead} into a
 * scratch directory and never checked out, and the worktree; the edges between the modules come through the port
 * {@link de.planmarshall.core.discovery.ModuleEdgeSource}.
 * <p>
 * The crawl starts no child process of its own; a build system's enrolled discovery job is the job runtime's, not the
 * crawl's. Specification: {@code doc/specification/domain-extensions/03-module-discovery.adoc}; developer guide:
 * {@code pm-core/doc/developer/core-discovery.adoc}.
 */
@NullMarked
package de.planmarshall.core.discovery;

import org.jspecify.annotations.NullMarked;
