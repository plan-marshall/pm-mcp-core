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

import static de.planmarshall.runtime.kit.KitImportJson.invalid;
import static de.planmarshall.runtime.kit.KitImportJson.optionalText;
import static de.planmarshall.runtime.kit.KitImportJson.sourceInvalid;
import static de.planmarshall.runtime.kit.KitImportJson.text;

import java.math.BigDecimal;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.role.corpus.JsonValue.JsonNumber;
import de.planmarshall.core.role.corpus.JsonValue.JsonObject;

/**
 * Reads a {@code skills-lock.json} of {@code npx skills}, version 2 (Kits § Import Formats): an entry locked at a commit
 * of a git repository becomes a request, and every other one is reported.
 *
 * @since 0.1
 */
@UtilityClass
class SkillsLockReader {

    private static final BigDecimal VERSION = BigDecimal.TWO;
    private static final String FIELD_COMMIT = "commit";
    private static final String FIELD_TYPE = "sourceType";
    private static final String FIELD_URL = "sourceUrl";
    private static final String FIELD_SOURCE = "source";
    private static final String FIELD_PATH = "skillPath";
    private static final String GITHUB = "github";
    private static final String GITHUB_HOST = "github.com/";
    private static final Set<String> GIT_TYPES = Set.of(GITHUB, "gitlab", "git");
    private static final Set<String> URL_SCHEMES = Set.of("https", "ssh");

    /** {@code <owner>/<repo>}, the short form of a GitHub repository. */
    private static final Pattern SHORT_FORM = Pattern.compile("^[A-Za-z0-9._-]+/[A-Za-z0-9._-]+$");

    /** {@code <user>@<host>:<path>}, the short form of an SSH address. */
    private static final Pattern SSH_SHORT_FORM = Pattern.compile("^[A-Za-z0-9._-]+@([A-Za-z0-9.-]+):([^/].*)$");

    static List<KitImport.Entry> read(byte[] document) {
        var lock = KitImportJson.document(document);
        if (!(KitImportJson.member(lock, "version") instanceof JsonNumber(var version, var integral)) || !integral
                || version.compareTo(VERSION) != 0) {
            throw invalid("the lock is not of version " + VERSION);
        }
        return KitImportJson.members(lock, "skills").entrySet().stream().map(skill -> {
            var entry = KitImportJson.object(skill.getValue(), "an entry of 'skills'");
            return KitImportJson.entry(skill.getKey(), () -> source(entry));
        }).toList();
    }

    private static KitSource source(JsonObject entry) {
        KitImportJson.requireTexts(entry, FIELD_COMMIT, FIELD_TYPE, FIELD_URL, FIELD_SOURCE, FIELD_PATH);
        var commit = optionalText(entry, FIELD_COMMIT).orElseThrow(() -> KitImportJson.pinMissing(FIELD_COMMIT));
        var type = text(entry, FIELD_TYPE);
        if (!GIT_TYPES.contains(type)) {
            throw KitImportJson.typeUnsupported();
        }
        var address = optionalText(entry, FIELD_URL).orElseGet(() -> text(entry, FIELD_SOURCE));
        return new KitSource(KitSourceKind.GIT, location(type, address),
                optionalText(entry, FIELD_PATH).flatMap(SkillsLockReader::directory).orElse(null),
                KitImportJson.pin(commit), null);
    }

    private static String location(String type, String address) {
        if (GITHUB.equals(type) && SHORT_FORM.matcher(address).matches()) {
            return GITHUB_HOST + repository(address);
        }
        var ssh = SSH_SHORT_FORM.matcher(address);
        return ssh.matches() ? ssh.group(1) + "/" + repository(ssh.group(2)) : ofUrl(address);
    }

    /** The port of an SSH address is the one of its SSH service, so the location does not carry it. */
    private static String ofUrl(String address) {
        var url = url(address).filter(SkillsLockReader::namesRepository)
                .orElseThrow(() -> sourceInvalid("the address of the repository is neither HTTPS nor SSH"));
        var isHttps = "https".equals(url.getScheme());
        if (isHttps && url.getRawUserInfo() != null) {
            throw sourceInvalid("the address of the repository names a user");
        }
        var port = isHttps && url.getPort() >= 0 ? ":" + url.getPort() : "";
        return url.getHost() + port + "/" + repository(url.getRawPath().substring(1));
    }

    private static Optional<URI> url(String address) {
        try {
            return Optional.of(new URI(address));
        } catch (URISyntaxException _) {
            return Optional.empty();
        }
    }

    private static boolean namesRepository(URI url) {
        return url.getScheme() != null && URL_SCHEMES.contains(url.getScheme()) && url.getHost() != null
                && url.getRawPath().startsWith("/") && url.getRawQuery() == null && url.getRawFragment() == null;
    }

    private static String repository(String path) {
        var name = path.endsWith("/") ? path.substring(0, path.length() - 1) : path;
        return name.endsWith(".git") ? name.substring(0, name.length() - ".git".length()) : name;
    }

    /** @return the directory of the skill's file; empty for the root of the repository */
    private static Optional<String> directory(String skillPath) {
        if (KitDigests.SKILL_FILE.equals(skillPath)) {
            return Optional.empty();
        }
        var suffix = "/" + KitDigests.SKILL_FILE;
        if (!skillPath.endsWith(suffix)) {
            throw sourceInvalid("'skillPath' names no " + KitDigests.SKILL_FILE);
        }
        return Optional.of(skillPath.substring(0, skillPath.length() - suffix.length()));
    }
}
