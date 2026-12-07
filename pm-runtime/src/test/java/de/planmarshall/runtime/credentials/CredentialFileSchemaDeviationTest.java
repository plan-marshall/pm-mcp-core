/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.credentials;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The file {@link FileSecretStore} writes is narrower than {@code credential-file.schema.json}: the schema requires the
 * members the operator verbs of PM-CRED-3 write, which this slice does not write yet, and the slice writes
 * {@code value}, which the schema does not declare. Both differences are pinned by name, so a change to either side
 * alone fails here: a member the store starts writing, or one the schema starts requiring, moves this test.
 * <p>
 * The written members come from a file the store puts into a temporary directory; the required and the declared
 * members come from the schema. The deviation is recorded rather than removed because the store is unchanged until the
 * operator verbs exist.
 */
@EnableGeneratorController
@DisplayName("The credential file deviates from its schema (PM-CRED-3 operator verbs)")
class CredentialFileSchemaDeviationTest {

    private static final String SCHEMA = "de/planmarshall/runtime/credentials/credential-file.schema.json";

    /** The members the schema requires that the slice does not write until the operator verbs exist. */
    static final Set<String> NOT_YET_WRITTEN = Set.of(
            "credential_key", "url", "auth_type", "written_at", "verified_at");

    /** The member the slice writes that the schema does not declare. */
    static final Set<String> UNDECLARED_IN_SCHEMA = Set.of("value");

    @TempDir
    Path temporaryDirectory;

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    @DisplayName("the slice does not write the required members (PM-CRED-3 operator verbs)")
    void sliceDoesNotWriteTheRequiredMembers() throws Exception {
        var written = writtenMembers();

        assertEquals(NOT_YET_WRITTEN, difference(requiredMembers(), written),
                "the pin should name the required members left out");
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    @DisplayName("the slice writes the member the schema does not declare (PM-CRED-3 operator verbs)")
    void sliceWritesAnUndeclaredMember() throws Exception {
        var written = writtenMembers();

        assertEquals(UNDECLARED_IN_SCHEMA, difference(written, declaredMembers()),
                "the pin should name the member the schema lacks");
    }

    @Test
    @DisplayName("a written set equal to the required set has an empty difference")
    void matchedControlReportsNoDifference() {
        var required = requiredMembers();

        assertAll(
                () -> assertEquals(Set.of(), difference(required, required),
                        "a written set equal to required has no gap"),
                () -> assertEquals(Set.of(), difference(required, declaredMembers()),
                        "a required set of declared members has none left"));
    }

    private Set<String> writtenMembers() throws IOException {
        var key = "key-" + CoreGenerators.lowerCaseWords(3, 12).next();
        var store = new FileSecretStore(temporaryDirectory.resolve("credentials"));
        var account = CredentialAccount.global(key);
        store.put(account, Generators.letterStrings(8, 24).next());
        var file = store.path(account);

        return SchemaResource.object(SchemaResource.parse(Files.readString(file))).keySet().stream()
                .map(String::valueOf)
                .collect(Collectors.toCollection(TreeSet::new));
    }

    private static Set<String> requiredMembers() {
        return SchemaResource.array(SchemaResource.load(SCHEMA).get("required")).stream()
                .map(String::valueOf)
                .collect(Collectors.toCollection(TreeSet::new));
    }

    private static Set<String> declaredMembers() {
        return SchemaResource.object(SchemaResource.load(SCHEMA).get("properties")).keySet().stream()
                .map(String::valueOf)
                .collect(Collectors.toCollection(TreeSet::new));
    }

    private static Set<String> difference(Set<String> left, Set<String> right) {
        var difference = new TreeSet<>(left);
        difference.removeAll(right);
        return difference;
    }
}
