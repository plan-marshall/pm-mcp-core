/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.kit;

import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;
import lombok.Builder;

/**
 * What the outline gate finds about a deliverable's kit (PM-SKILL-6). A finding is a value: it changes no label and cuts
 * no kit, and the caller files it.
 *
 * @since 0.1
 */
public sealed interface KitFinding {

    /** @return the closed code of the finding */
    String code();

    /** @return the id of the deliverable the finding is about */
    String deliverable();

    /** @return the text of the finding, naming what has to change */
    String message();

    /**
     * The role {@code outline} added a technology, and the deliverable changes no file that could introduce it.
     *
     * @param deliverable the deliverable's id
     * @param technology  the technology the role added
     * @since 0.1
     */
    record IntroductionWithoutFile(String deliverable, String technology) implements KitFinding {

        /** The code of the finding. */
        public static final String CODE = "introduced_technology_without_file";

        /** @throws NullPointerException if a component is {@code null} */
        public IntroductionWithoutFile {
            Objects.requireNonNull(deliverable, "deliverable");
            Objects.requireNonNull(technology, "technology");
        }

        @Override
        public String code() {
            return CODE;
        }

        @Override
        public String message() {
            return """
                    The deliverable %s introduces the technology '%s', but changes neither a build file of its module \
                    nor a file of the technology's globs""".formatted(deliverable, technology);
        }
    }

    /**
     * A task's kit holds more bytes than the task kit bound.
     *
     * @param deliverable the deliverable's id
     * @param taskId      the task whose kit it is
     * @param bytes       the bytes of the kit
     * @param bound       the most bytes a kit may hold
     * @param items       every item of the kit with its bytes, the largest first
     * @since 0.1
     */
    @Builder
    record KitAboveBound(String deliverable, String taskId, long bytes, long bound,
    List<ItemBytes> items) implements KitFinding {

        /** The code of the finding. */
        public static final String CODE = "task_kit_above_bound";

        /** @throws NullPointerException if a component is {@code null} */
        public KitAboveBound {
            Objects.requireNonNull(deliverable, "deliverable");
            Objects.requireNonNull(taskId, "taskId");
            items = List.copyOf(Objects.requireNonNull(items, "items"));
        }

        @Override
        public String code() {
            return CODE;
        }

        @Override
        public String message() {
            return "The kit of the task %s holds %d bytes, above the bound of %d: %s; split the deliverable %s"
                    .formatted(taskId, bytes, bound, items.stream()
                            .map(item -> "%s (%d)".formatted(item.id(), item.bytes()))
                            .collect(Collectors.joining(", ")), deliverable);
        }
    }

    /**
     * One item of a kit with the bytes it counts.
     *
     * @param id    the id of a skill item, or the upstream name of a tool
     * @param bytes the bytes it counts against the bound
     * @since 0.1
     */
    record ItemBytes(String id, long bytes) {

        /** @throws NullPointerException if the id is {@code null} */
        public ItemBytes {
            Objects.requireNonNull(id, "id");
        }
    }
}
