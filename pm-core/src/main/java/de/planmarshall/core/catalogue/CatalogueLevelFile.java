/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.catalogue;

import java.util.Objects;
import java.util.OptionalLong;
import org.jspecify.annotations.Nullable;

/**
 * What a load found of one level's file (Domain Extensions § The Published View): the file was read and has this
 * {@code revision}, the level has no file, or its file was refused whole. Only a file that was read gives a number: a
 * client that changes the level names the revision it saw, and there is none to name for a file that is absent or
 * refused.
 *
 * @param level    the level, {@link CatalogueLevel#MACHINE} or {@link CatalogueLevel#PROJECT}
 * @param state    what the load found
 * @param revision the {@code revision} of the file that was read; {@code null} in every other state
 * @since 0.1
 */
public record CatalogueLevelFile(CatalogueLevel level, State state, @Nullable Long revision) {

    /**
     * What a load found of a level's file.
     *
     * @since 0.1
     */
    public enum State {

        /** The file was read: its shape is valid and its records were applied or refused one by one. */
        READ("read"),

        /** The level has no file. */
        ABSENT("absent"),

        /** The file was refused whole, with its finding among the refused entries of the catalogue. */
        REFUSED("refused");

        private final String wireName;

        State(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the state in the published view */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * @throws NullPointerException     if the level or the state is {@code null}
     * @throws IllegalArgumentException if the level is the release, which has no file, if a file that was read has no
     *                                  revision or a negative one, or if another state names a revision
     */
    public CatalogueLevelFile {
        Objects.requireNonNull(level, "level");
        Objects.requireNonNull(state, "state");
        if (level == CatalogueLevel.RELEASE) {
            throw new IllegalArgumentException("The release level has no file");
        }
        if (state == State.READ ? revision == null || revision < 0 : revision != null) {
            throw new IllegalArgumentException("Only a file that was read has a revision, and never a negative one");
        }
    }

    /**
     * @param level    the level
     * @param revision the revision of the file
     * @return the file that was read
     */
    public static CatalogueLevelFile read(CatalogueLevel level, long revision) {
        return new CatalogueLevelFile(level, State.READ, revision);
    }

    /**
     * @param level the level
     * @return the level without a file
     */
    public static CatalogueLevelFile absent(CatalogueLevel level) {
        return new CatalogueLevelFile(level, State.ABSENT, null);
    }

    /**
     * @param level the level
     * @return the level whose file was refused whole
     */
    public static CatalogueLevelFile refused(CatalogueLevel level) {
        return new CatalogueLevelFile(level, State.REFUSED, null);
    }

    /**
     * @return the revision of the file that was read, or empty for a level without a file or with a refused one
     */
    public OptionalLong revisionRead() {
        return revision == null ? OptionalLong.empty() : OptionalLong.of(revision);
    }
}
