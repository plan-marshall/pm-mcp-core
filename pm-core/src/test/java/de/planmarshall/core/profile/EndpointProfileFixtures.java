/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.profile;

import static java.nio.charset.StandardCharsets.UTF_8;

import de.cuioss.test.generator.Generators;

/**
 * A valid endpoint profile and its variants, for the tests of the endpoint profile schema (Client Profiles § Endpoint
 * Profile Schema). The endpoint is a loopback one, the only form the schema admits. The display name is drawn per
 * document, inside the seed of the running test; it is no contract.
 */
public final class EndpointProfileFixtures {

    private static final String TEMPLATE = """
            {
              "profile_kind": "endpoint",
              "schema_version": 1,
              "harness_id": "local-runner",
              "display_name": "%1$s",
              "min_daemon_version": "0.1.0",
              "icon": null,
              "executable": "ollama",
              "identity": {"version_probe": ["--version"], "version_pattern": "version ([0-9.]+)"},
              "update_evidence": {"method": "none", "signer": null},
              "endpoint": {
                "protocol": "openai_chat",
                "base_url": "http://127.0.0.1:11434",
                "readiness_path": "/api/tags",
                "models_path": "/api/tags",
                "models_pointer": "/models",
                "result_schema": "enforced",
                "context_tokens": 8192,
                "answer_reserve_tokens": 1024,
                "request_timeout_seconds": 60
              },
              "model_tiers": {"frontier": "big", "standard": "mid", "fast": "small"},
              "weights_probe": {"source": "models_listing", "pointer": "/digest", "argv": null, "pattern": null}
            }
            """;

    private EndpointProfileFixtures() {
    }

    /**
     * @return the valid document, at the shape the specification's schema block states, with a drawn display name
     */
    public static String validDocument() {
        return TEMPLATE.formatted("Local " + Generators.letterStrings(3, 10).next());
    }

    /**
     * @param document a profile document
     * @return the validated tree
     */
    public static JsonNode validate(String document) {
        return ProfileValidator.validate(document.getBytes(UTF_8), "profiles/local-runner.json", ProfileRules.none());
    }

    /** @return the validated endpoint profile */
    public static JsonNode valid() {
        return validate(validDocument());
    }

    /** @return the loaded endpoint profile */
    public static LoadedProfile loaded() {
        var bytes = validDocument().getBytes(UTF_8);
        return new LoadedProfile("local-runner", ProfileSetKind.MACHINE,
                ProfileValidator.validate(bytes, "profiles/local-runner.json", ProfileRules.none()), bytes,
                LoadedProfile.State.VERIFIED, null);
    }

    /**
     * @param from the text of the valid document to replace
     * @param to   the replacement
     * @return the variant document
     */
    public static String variant(String from, String to) {
        return validDocument().replace(from, to);
    }
}
