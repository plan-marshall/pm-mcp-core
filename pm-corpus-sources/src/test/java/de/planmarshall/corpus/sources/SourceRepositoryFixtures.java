/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.corpus.sources;

import static java.nio.charset.StandardCharsets.UTF_8;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.domain.EmailGenerator;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import lombok.experimental.UtilityClass;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.errors.GitAPIException;
import org.eclipse.jgit.lib.PersonIdent;

/**
 * Source repositories on the local file system for the git fetch of the corpus sources: one commit with a plain file
 * and an LFS pointer, served by its id.
 */
@UtilityClass
class SourceRepositoryFixtures {

    /** The fixture path of the plain file of a source repository. */
    static final String CSV_PATH = "data/test.csv";

    /** The fixture path of the LFS pointer of a source repository. */
    static final String POINTER_PATH = "data/big.jsonl";

    /** @return a generated full commit id: 40 lower-case hex digits */
    static String commitId() {
        return Generators.strings("0123456789abcdef", 40, 40).next();
    }

    /** @return generated text of one line, ended by a line feed */
    static String line() {
        return Generators.letterStrings(1, 40).next() + "\n";
    }

    /**
     * Creates a source repository with a plain file and an LFS pointer, configured to serve any commit by its id.
     *
     * @param root    the working tree of the source repository
     * @param csv     the content of the plain file {@value #CSV_PATH}
     * @param pointer the content of the LFS pointer {@value #POINTER_PATH}
     * @return the id of its one commit
     */
    static String sourceRepository(Path root, String csv, String pointer) throws IOException {
        var author = new PersonIdent(Generators.letterStrings(3, 12).next(), new EmailGenerator().next());
        try (Git jgit = Git.init().setDirectory(root.toFile())
                     .setInitialBranch(Generators.strings("ghijklmnopqrstuvwxyz", 4, 12).next()).call()) {
            Files.createDirectories(root.resolve("data"));
            Files.writeString(root.resolve(CSV_PATH), csv, UTF_8);
            Files.writeString(root.resolve(POINTER_PATH), pointer, UTF_8);
            jgit.add().addFilepattern(".").call();
            var commit = jgit.commit().setMessage(Generators.letterStrings(3, 30).next()).setAuthor(author)
                    .setCommitter(author).setSign(false).call();
            var config = jgit.getRepository().getConfig();
            // the configuration key by which a remote serves any commit by its id
            config.setBoolean("uploadpack", null, "allowAnySHA1InWant", true);
            config.save();
            return commit.getId().name();
        } catch (GitAPIException e) {
            throw new IOException(e);
        }
    }
}
