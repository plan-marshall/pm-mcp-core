/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.upstream;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.Objects;
import java.util.Optional;

/**
 * The single owner of a local upstream MCP server instance (Job Runtime § Local Upstream MCP Servers): a worker for a
 * {@code per_worker} template and a worktree for a {@code shared} template. The owner ends the instance when it ends:
 * a worker when it ends, a worktree when it is removed.
 * <p>
 * A worker owner is one generation of a worker, named by its generation id, which equals the generation's job id, and
 * never by the stable worker name: a restarted worker is a new generation and a new owner, so the instance of the
 * generation before it ends with that generation and the new one starts its own.
 *
 * @param type the kind of owner
 * @param id   the generation id of the worker, or the normalized absolute path of the worktree
 * @since 0.1
 */
public record UpstreamServerOwner(Type type, String id) {

    /**
     * The closed kind of an owner.
     *
     * @since 0.1
     */
    public enum Type {

        /** A worker: the owner of an instance of a {@code per_worker} template. */
        WORKER("worker"),

        /** A worktree: the owner of an instance of a {@code shared} template. */
        WORKTREE("worktree");

        private final String wireName;

        Type(String wireName) {
            this.wireName = wireName;
        }

        /** @return the wire name of the owner kind */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName a wire name
         * @return the kind of that name; empty for a name outside the closed set
         */
        public static Optional<Type> fromWireName(String wireName) {
            Objects.requireNonNull(wireName, "wireName");
            return Arrays.stream(values()).filter(type -> type.wireName.equals(wireName)).findFirst();
        }
    }

    /**
     * @throws NullPointerException     if a component is {@code null}
     * @throws IllegalArgumentException if the id is blank, or a worktree id is not an absolute path
     */
    public UpstreamServerOwner {
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(id, "id");
        if (id.isBlank()) {
            throw new IllegalArgumentException("An owner id is not blank");
        }
        if (type == Type.WORKTREE) {
            var path = Path.of(id);
            if (!path.isAbsolute()) {
                throw new IllegalArgumentException("A worktree owner names an absolute path: " + id);
            }
            id = path.toAbsolutePath().normalize().toString();
        }
    }

    /**
     * @param workerId the generation id of the worker
     * @return its owner
     */
    public static UpstreamServerOwner worker(String workerId) {
        return new UpstreamServerOwner(Type.WORKER, workerId);
    }

    /**
     * @param worktree the worktree path
     * @return its owner, with the normalized absolute path as id
     */
    public static UpstreamServerOwner worktree(Path worktree) {
        Objects.requireNonNull(worktree, "worktree");
        return new UpstreamServerOwner(Type.WORKTREE, worktree.toAbsolutePath().normalize().toString());
    }

    /** @return the owner in its written form {@code <type>:<id>} */
    public String text() {
        return type.wireName() + ":" + id;
    }
}
