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

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import lombok.experimental.UtilityClass;

/**
 * Validates a whole set of domain descriptors, including the rules that span documents (Domain Extensions § Declarative
 * Domain Descriptor Schema, {@code additive_to}; Core Architectural Invariants).
 * <p>
 * Each document is validated on its own by {@link DomainDescriptorValidator}; then the {@code additive_to} links are
 * resolved over the set. A parent that no held descriptor names and an {@code additive_to} cycle each refuse the
 * descriptor that carries the link as {@link DomainDescriptorRefusal.Outcome#DESCRIPTOR_UNRESOLVED}, naming the file and
 * the {@code /additive_to} pointer. Nothing is applied partially: a set with one broken link yields no descriptors at
 * all, because a domain whose parent is absent would otherwise apply under rules the deployment never declared.
 *
 * @since 0.1
 */
@UtilityClass
public class DomainDescriptors {

    private static final String FILE_SUFFIX = ".json";
    private static final String POINTER_ADDITIVE_TO = "/additive_to";

    /**
     * @param documents the descriptor documents keyed by their file name, for example {@code java.json}
     * @return the validated descriptors keyed by domain id, in domain-id order
     * @throws DomainDescriptorRefusal if a document breaks its schema or a link cannot be resolved
     */
    public static Map<String, DomainDescriptor> validateAll(Map<String, byte[]> documents,
            DomainDescriptorRegistries registries) {
        var descriptors = new TreeMap<String, DomainDescriptor>();
        for (var entry : new TreeMap<>(documents).entrySet()) {
            var descriptor = DomainDescriptorValidator.validate(entry.getValue(), entry.getKey(), registries);
            var earlier = descriptors.put(descriptor.domainId(), descriptor);
            if (earlier != null) {
                throw DomainDescriptorRefusal.invalid(entry.getKey(), "/" + DomainDescriptorValidator.NAME_DOMAIN_ID,
                        "the domain id '%s' occurs in more than one file".formatted(descriptor.domainId()));
            }
        }
        for (var descriptor : descriptors.values()) {
            resolveParent(descriptor, descriptors);
        }
        return Collections.unmodifiableMap(descriptors);
    }

    private static void resolveParent(DomainDescriptor descriptor, Map<String, DomainDescriptor> descriptors) {
        var parent = descriptor.additiveTo();
        if (parent == null) {
            return;
        }
        if (!descriptors.containsKey(parent)) {
            throw DomainDescriptorRefusal.unresolved(descriptor.domainId() + FILE_SUFFIX, POINTER_ADDITIVE_TO,
                    "the domain '%s' names no held parent".formatted(parent));
        }
        var chain = new ArrayList<String>();
        var visited = new LinkedHashSet<String>();
        visited.add(descriptor.domainId());
        chain.add(descriptor.domainId());
        var previous = descriptor.domainId();
        var cursor = parent;
        while (cursor != null) {
            var link = descriptors.get(cursor);
            if (link == null) {
                throw DomainDescriptorRefusal.unresolved(previous + FILE_SUFFIX, POINTER_ADDITIVE_TO,
                        "the chain reaches '%s', which no held descriptor names".formatted(cursor));
            }
            if (!visited.add(cursor)) {
                var cycle = List.copyOf(chain.subList(chain.indexOf(cursor), chain.size()));
                throw DomainDescriptorRefusal.unresolved(previous + FILE_SUFFIX, POINTER_ADDITIVE_TO,
                        "the additive chain cycles: %s".formatted(String.join(" -> ", cycle)));
            }
            chain.add(cursor);
            previous = cursor;
            cursor = link.additiveTo();
        }
    }
}
