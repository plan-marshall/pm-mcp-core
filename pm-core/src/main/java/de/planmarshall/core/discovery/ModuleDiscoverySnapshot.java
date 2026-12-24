/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.discovery;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;

import de.planmarshall.core.domain.DiscoveredModuleFacts;

/**
 * The structural snapshot of one discovery crawl: the live descriptor tree hash, the discovered modules and the
 * diagnostics of the crawl (Domain Extensions § Live Crawl, Snapshot as Cache).
 * <p>
 * The shape is the persisted {@code module_discovery} derived fact
 * ({@code fact-module-discovery.schema.json}): {@code descriptor_tree_hash}, {@code modules} and {@code diagnostics}.
 * The snapshot is a denormalized cache and never the gatekeeper — a module directory on disk is discovered whether or
 * not a snapshot already names it. Writing this value through {@code DerivedFactStore} is the caller's; the crawl
 * returns it.
 *
 * @param descriptorTreeHash the SHA-256 hash, lowercase hexadecimal, of the live descriptor content the crawl read
 * @param modules            the discovered modules, in discovery order
 * @param diagnostics        what the crawl could not read or left out, in discovery order: the parse failures of the
 *                           descriptors, and the notes on descriptors the module set rule excludes, on a project root
 *                           that is third-party content and on ignored paths that could not be read
 * @since 0.1
 */
public record ModuleDiscoverySnapshot(String descriptorTreeHash, List<DiscoveredModuleFacts> modules,
List<DiscoveryDiagnostic> diagnostics) {

    private static final Pattern TREE_HASH = Pattern.compile("^[0-9a-f]{64}$");

    /**
     * @param descriptorTreeHash the live descriptor tree hash
     * @param modules            the discovered modules
     * @param diagnostics        the failures and notes of the crawl
     * @throws NullPointerException     if a value is {@code null}
     * @throws IllegalArgumentException if the hash is not 64 lowercase hexadecimal characters
     */
    public ModuleDiscoverySnapshot {
        Objects.requireNonNull(descriptorTreeHash, "descriptorTreeHash");
        if (!TREE_HASH.matcher(descriptorTreeHash).matches()) {
            throw new IllegalArgumentException("A descriptor tree hash is 64 lowercase hexadecimal characters");
        }
        modules = List.copyOf(Objects.requireNonNull(modules, "modules"));
        diagnostics = List.copyOf(Objects.requireNonNull(diagnostics, "diagnostics"));
    }

    /**
     * @param moduleId the module id
     * @return the discovered module with that id, if the crawl discovered one
     */
    public Optional<DiscoveredModuleFacts> module(String moduleId) {
        return modules.stream().filter(module -> module.moduleId().equals(moduleId)).findFirst();
    }
}
