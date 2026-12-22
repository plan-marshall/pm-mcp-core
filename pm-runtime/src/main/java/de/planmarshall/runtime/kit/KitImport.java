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

import java.net.URI;
import java.util.List;
import java.util.Objects;

/**
 * A document of another tool, read as a list of intakes (PM-SKILL-6; Kits § Import Formats): a {@code skills-lock.json}
 * of {@code npx skills}, or the index a host serves at {@code /.well-known/agent-skills/index.json}. The import registers
 * nothing: every request passes the whole intake, and an entry that cannot become one is reported beside the others. A
 * name is the document's own text, and whether it can be an item's id is the intake's question.
 *
 * @param entries one entry per skill, in the order of the document
 * @since 0.1
 */
public record KitImport(List<Entry> entries) {

    /** The largest document the import reads, in bytes. */
    public static final int MAX_BYTES = 1024 * 1024;

    /**
     * What an entry of the document became.
     *
     * @since 0.1
     */
    public sealed interface Entry permits Request, Refused {

        /** @return the skill's name as the document writes it */
        String name();
    }

    /**
     * A request for the intake of one skill.
     *
     * @param name   the skill's name as the document writes it
     * @param source its source at the pin the document names
     * @since 0.1
     */
    public record Request(String name, KitSource source) implements Entry {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public Request {
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(source, "source");
        }
    }

    /**
     * An entry that cannot become a request.
     *
     * @param name   the skill's name as the document writes it
     * @param reason the closed reason
     * @param detail what is refused, never an address
     * @since 0.1
     */
    public record Refused(String name, KitRefusal.Reason reason, String detail) implements Entry {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public Refused {
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(reason, "reason");
            Objects.requireNonNull(detail, "detail");
        }
    }

    /**
     * @throws NullPointerException if the entries are {@code null}
     */
    public KitImport {
        entries = List.copyOf(Objects.requireNonNull(entries, "entries"));
    }

    /**
     * Reads a {@code skills-lock.json} of version 2.
     *
     * @param document the document, UTF-8 encoded
     * @return one entry per skill
     * @throws KitRefusal {@code import_invalid} if the document is malformed, too large or of another version
     */
    public static KitImport skillsLock(byte[] document) {
        return new KitImport(SkillsLockReader.read(document));
    }

    /**
     * Reads an agent-skills index of version 0.2.0.
     *
     * @param index    the address the index was read from; an entry's relative address is resolved against it
     * @param document the document, UTF-8 encoded
     * @return one entry per skill
     * @throws KitRefusal {@code source_invalid} if the index's address is not HTTPS, {@code import_invalid} if the
     *                    document is malformed, too large, of another version or names a skill twice
     */
    public static KitImport agentSkillsIndex(URI index, byte[] document) {
        return new KitImport(AgentSkillsIndexReader.read(index, document));
    }
}
