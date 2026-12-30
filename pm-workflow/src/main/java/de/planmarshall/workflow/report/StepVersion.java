/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.report;

import java.util.Collection;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * The version a step had when it found something, with those of the reviewers that took part in it: what a step that
 * files their comments found is theirs. A reviewer takes part when it reviewed or commented, never by being enabled.
 *
 * @param own       the version of the step
 * @param reviewers the version of each reviewer that took part
 */
record StepVersion(String own, Map<String, String> reviewers) {

    /** @throws NullPointerException if a component is {@code null} */
    StepVersion {
        Objects.requireNonNull(own, "own");
        reviewers = Map.copyOf(reviewers);
    }

    /** @return the version of the step and of each reviewer, in the order of their names */
    String label() {
        return Stream.concat(Stream.of(own), new TreeMap<>(reviewers).entrySet().stream()
                .map(each -> each.getKey() + "@" + each.getValue())).collect(Collectors.joining("+"));
    }

    /**
     * How figures over some versions are told apart. They are of one version, that of the step, while neither the step
     * nor a reviewer had two; that other reviewers took part does not matter. Otherwise each version names every
     * reviewer, so that only figures of the same versions are added.
     *
     * @param versions the versions of all the figures
     * @return the name of each version
     */
    static Function<StepVersion, String> naming(Collection<StepVersion> versions) {
        var had = versions.stream().flatMap(version -> Stream.concat(Stream.of(Map.entry("", version.own)),
                version.reviewers.entrySet().stream())).collect(Collectors.toSet());
        var isOne = had.stream().map(Map.Entry::getKey).distinct().count() == had.size();
        return isOne ? StepVersion::own : StepVersion::label;
    }
}
