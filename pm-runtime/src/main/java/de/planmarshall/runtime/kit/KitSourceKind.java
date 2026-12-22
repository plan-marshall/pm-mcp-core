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

import java.util.Arrays;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Where an item comes from, each kind with the one form of its location and its pin (Kits § The Machine Registry).
 *
 * @since 0.1
 */
public enum KitSourceKind {

    /** A git repository {@code <host>/<owner>/<repo>} at a commit. */
    GIT("git", KitItemKind.SKILL, KitGrammar.COMMIT, true),

    /** An archive at an HTTPS address, pinned by its SHA-256. */
    ARCHIVE("archive", KitItemKind.SKILL, KitGrammar.DIGEST, true),

    /** A single file at an HTTPS address, pinned by its SHA-256. */
    RELEASE_ASSET("release_asset", KitItemKind.SKILL, KitGrammar.DIGEST, false),

    /** A directory of the machine, pinned by the digest over its files. */
    DIRECTORY("directory", KitItemKind.SKILL, KitGrammar.DIGEST, false),

    /** A path of a project's checkout at a commit. */
    CHECKOUT("checkout", KitItemKind.SKILL, KitGrammar.COMMIT, true),

    /** A remote server at an HTTPS address, pinned by the digest of its tool list. */
    REMOTE("remote", KitItemKind.SERVER, KitGrammar.DIGEST, false),

    /** A server template {@code template_id@version}, pinned by the digest of its effective record. */
    TEMPLATE("template", KitItemKind.SERVER, KitGrammar.DIGEST, false);

    private final String wire;
    private final KitItemKind itemKind;
    private final Pattern pin;
    private final boolean subpath;

    KitSourceKind(String wire, KitItemKind itemKind, Pattern pin, boolean subpath) {
        this.wire = wire;
        this.itemKind = itemKind;
        this.pin = pin;
        this.subpath = subpath;
    }

    /** @return the kind's wire name */
    public String wire() {
        return wire;
    }

    /**
     * @param kind a kind of item
     * @return whether an item of that kind can come from a source of this one
     */
    public boolean serves(KitItemKind kind) {
        return itemKind == kind;
    }

    /**
     * @param value a pin
     * @return whether it has the form of this kind's pins
     */
    public boolean acceptsPin(String value) {
        return pin.matcher(value).matches();
    }

    /** @return whether the item may lie in a directory of the source */
    public boolean hasSubpath() {
        return subpath;
    }

    /** @return whether a source of this kind states where its releases are announced, or that they are not */
    public boolean statesReleaseUrl() {
        return this == ARCHIVE || this == RELEASE_ASSET;
    }

    boolean acceptsLocation(String location) {
        return switch (this) {
            case GIT -> KitGrammar.isRepository(location);
            case ARCHIVE, RELEASE_ASSET, REMOTE -> KitGrammar.httpsUrl(location).isPresent();
            case DIRECTORY, CHECKOUT -> KitGrammar.isAbsolutePath(location);
            case TEMPLATE -> KitSource.isTemplateRef(location);
        };
    }

    /**
     * @param wire a wire name
     * @return the kind of that name; empty if there is none
     */
    public static Optional<KitSourceKind> ofWire(String wire) {
        return Arrays.stream(values()).filter(kind -> kind.wire.equals(wire)).findFirst();
    }
}
