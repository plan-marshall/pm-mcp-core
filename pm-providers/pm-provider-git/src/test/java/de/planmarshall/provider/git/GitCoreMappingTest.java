/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.provider.git;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;

import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitResult;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.function.Function;
import org.eclipse.jgit.transport.CredentialsProvider;
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import de.planmarshall.provider.git.GitOperations.GitCredential;

/**
 * The one mapping of this module's vocabulary onto {@code git-core}'s (PLAN-PV-10 D2).
 * <p>
 * The closed outcome list of the library is the smaller sub-set (the operator's decision of 2026-12-13): an outcome it
 * does not name is reported under its nearest constant with a detail that opens with the name of the lost class, so the
 * table here is one case per mapped outcome. The credential mapping is the second half: the contract's record onto the
 * provider every library operation takes per call.
 */
@EnableGeneratorController
@DisplayName("Git core mapping")
class GitCoreMappingTest {

    @ParameterizedTest(name = "{0} is {1} with the detail {2}")
    @CsvSource(delimiter = '|', textBlock = """
            UNKNOWN_REVISION   | NOT_FOUND         | unknown revision:
            ABBREVIATED        | NOT_FOUND         | abbreviated commit id:
            PATH_NOT_FOUND     | NOT_FOUND         | path not found:
            NO_COMMON_ANCESTOR | CONFLICT          | no common ancestor:
            BINARY_FILE        | FAILED            | binary file:
            RANGE_REFUSED      | FAILED            | range refused:
            UNBORN_HEAD        | FAILED            | unborn head:
            UNAVAILABLE        | FAILED            | unavailable:
            """)
    @DisplayName("a mapped outcome carries the library's constant and its naming detail")
    void prefixedOutcome(String mapping, GitOutcome expected, String prefix) {
        var detail = Generators.letterStrings(1, 20).next();

        GitResult<String> result = mapping(mapping).apply(detail);

        assertEquals(expected, result.outcome(), "the library constant of the mapping");
        assertEquals(prefix + " " + detail, result.detail(), "the lost class opens the detail");
    }

    @ParameterizedTest(name = "{0} is {1} with the caller's detail")
    @CsvSource(delimiter = '|', textBlock = """
            AMBIGUOUS          | AMBIGUOUS
            IDENTITY_MISMATCH  | IDENTITY_MISMATCH
            REMOTE_REFUSED     | REFUSED_BY_POLICY
            CAPABILITY_REFUSED | REFUSED_BY_POLICY
            REJECTED           | REJECTED
            LEASE_REFUSED      | LEASE_REFUSED
            """)
    @DisplayName("an outcome the library names maps onto its constant, detail unchanged")
    void passThroughOutcome(String mapping, GitOutcome expected) {
        var detail = Generators.letterStrings(1, 40).next();

        GitResult<String> result = mapping(mapping).apply(detail);

        assertEquals(expected, result.outcome(), "the library constant of the mapping");
        assertEquals(detail, result.detail(), "the caller's detail is carried unchanged");
    }

    @Test
    @DisplayName("the credential becomes a username and password provider")
    void credentialMapping() {
        var username = Generators.letterStrings(3, 12).next();
        var secret = Generators.letterStrings(8, 24).next().toCharArray();

        CredentialsProvider provider = GitCoreMapping.credentials(new GitCredential(username, secret));

        assertInstanceOf(UsernamePasswordCredentialsProvider.class, provider, "the provider is JGit's");
    }

    @Test
    @DisplayName("no credential maps to no provider")
    void noCredential() {
        assertNull(GitCoreMapping.credentials(null), "a call without a credential carries no provider");
    }

    private static Function<String, GitResult<String>> mapping(String name) {
        return switch (name) {
            case "UNKNOWN_REVISION" -> GitCoreMapping::unknownRevision;
            case "ABBREVIATED" -> GitCoreMapping::abbreviated;
            case "PATH_NOT_FOUND" -> GitCoreMapping::pathNotFound;
            case "AMBIGUOUS" -> GitCoreMapping::ambiguous;
            case "IDENTITY_MISMATCH" -> GitCoreMapping::identityMismatch;
            case "REMOTE_REFUSED" -> GitCoreMapping::remoteRefused;
            case "CAPABILITY_REFUSED" -> GitCoreMapping::capabilityRefused;
            case "NO_COMMON_ANCESTOR" -> GitCoreMapping::noCommonAncestor;
            case "BINARY_FILE" -> GitCoreMapping::binaryFile;
            case "RANGE_REFUSED" -> GitCoreMapping::rangeRefused;
            case "UNBORN_HEAD" -> GitCoreMapping::unbornHead;
            case "UNAVAILABLE" -> GitCoreMapping::unavailable;
            case "REJECTED" -> GitCoreMapping::rejected;
            case "LEASE_REFUSED" -> GitCoreMapping::leaseRefused;
            default -> throw new IllegalArgumentException("no mapping: " + name);
        };
    }
}
