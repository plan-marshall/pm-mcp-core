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
import java.net.URISyntaxException;
import java.util.Arrays;
import java.util.Optional;
import java.util.regex.Pattern;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.id.RoleName;

/**
 * The grammars the records of the kit stores share: digests, commits, the paths of an item's files, HTTPS addresses and
 * the identifiers of the registry's items (Identifiers § {@code id-kit-item}, {@code id-server-id},
 * {@code id-kit-label}, {@code id-kit-provides}).
 *
 * @since 0.1
 */
@UtilityClass
class KitGrammar {

    /** A SHA-256 as 64 lower-case hexadecimal digits. */
    static final Pattern DIGEST = Pattern.compile("^[0-9a-f]{64}$");

    /** A full git commit as 40 lower-case hexadecimal digits. */
    static final Pattern COMMIT = Pattern.compile("^[0-9a-f]{40}$");

    /** A {@code server_id}. */
    static final Pattern SERVER_ID = Pattern.compile("^[a-z][a-z0-9]{0,15}$");

    /** A label of one axis, in the product's one grammar of names. */
    static final Pattern LABEL = RoleName.PATTERN;

    /** The job an item provides, {@code <kind>:<subject>}. */
    static final Pattern PROVIDES = Pattern.compile("^[a-z][a-z0-9-]{1,23}:[a-z0-9][a-z0-9-]{1,47}$");

    /** The host of a repository, with its port if it states one. */
    private static final Pattern HOST = Pattern.compile("^[A-Za-z0-9][A-Za-z0-9.-]*(:\\d{1,5})?$");

    /** One part of the path of a repository. */
    private static final Pattern REPOSITORY_PART = Pattern.compile("^[A-Za-z0-9._~-]+$");

    /** The least parts of a repository location: the host, an owner of any depth and the repository. */
    private static final int REPOSITORY_PARTS = 3;

    /**
     * @param path a path below a root, written with {@code /}
     * @return whether the path names something below the root: relative, without an empty, {@code .} or {@code ..} part
     */
    static boolean isContainedPath(String path) {
        return path.indexOf('\\') < 0 && path.chars().noneMatch(Character::isISOControl) && hasPlainParts(path);
    }

    /**
     * @param path a path of the machine
     * @return whether the path is absolute and has no empty, {@code .} or {@code ..} part
     */
    static boolean isAbsolutePath(String path) {
        return path.startsWith("/") && isContainedPath(path.substring(1));
    }

    /**
     * @param location a repository location
     * @return whether it is {@code <host>/<owner>/<repo>} without a scheme, a user or a {@code ..} part
     */
    static boolean isRepository(String location) {
        var parts = location.split("/", -1);
        return parts.length >= REPOSITORY_PARTS && HOST.matcher(parts[0]).matches()
                && Arrays.stream(parts).skip(1).allMatch(part -> REPOSITORY_PART.matcher(part).matches())
                && hasPlainParts(location);
    }

    /**
     * @param address an address
     * @return the address as a URI; empty unless it is HTTPS, the scheme in lower case, with a host and without a user or a fragment
     */
    static Optional<URI> httpsUrl(String address) {
        try {
            return Optional.of(new URI(address)).filter(KitGrammar::isHttpsUrl);
        } catch (URISyntaxException _) {
            return Optional.empty();
        }
    }

    /**
     * @param url a URI
     * @return whether it is HTTPS, the scheme in lower case, with a host and without a user or a fragment
     */
    static boolean isHttpsUrl(URI url) {
        return "https".equals(url.getScheme()) && url.getHost() != null && url.getRawUserInfo() == null
                && url.getRawFragment() == null;
    }

    private static boolean hasPlainParts(String path) {
        return Arrays.stream(path.split("/", -1))
                .noneMatch(part -> part.isEmpty() || ".".equals(part) || "..".equals(part));
    }
}
