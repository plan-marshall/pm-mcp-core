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

import java.util.Objects;
import java.util.function.Predicate;

import de.planmarshall.core.catalogue.TemplateRef;
import de.planmarshall.runtime.upstream.UpstreamProgramRefusal;

/**
 * The kit's implementation of {@link UpstreamProgramRefusal}: every registered item of a server template and pin
 * becomes {@code refused} with {@code program_unverified} through deliverable 1 of PLAN-KIT-20.
 *
 * @since 0.1
 */
public final class KitProgramRefusal implements UpstreamProgramRefusal {

    /** Why a registered local server whose program is not what its template pins is refused. */
    public static final String PROGRAM_UNVERIFIED = "program_unverified";

    private final KitRegistryStore registry;

    /**
     * @param registry the machine's kit registry
     */
    public KitProgramRefusal(KitRegistryStore registry) {
        this.registry = Objects.requireNonNull(registry, "registry");
    }

    @Override
    public void programUnverified(TemplateRef reference, String recordedPin) {
        Objects.requireNonNull(reference, "reference");
        Objects.requireNonNull(recordedPin, "recordedPin");
        var template = reference.text();
        Predicate<KitItemRecord> stillChecked = entry -> entry.kind() == KitItemKind.SERVER
                && entry.source().kind() == KitSourceKind.TEMPLATE
                && entry.source().location().equals(template)
                && entry.source().pin().equals(recordedPin);
        var ids = registry.read().registered().values().stream().filter(stillChecked)
                .map(KitItemRecord::id).toList();
        for (var id : ids) {
            registry.refuse(id, PROGRAM_UNVERIFIED, stillChecked);
        }
    }
}
