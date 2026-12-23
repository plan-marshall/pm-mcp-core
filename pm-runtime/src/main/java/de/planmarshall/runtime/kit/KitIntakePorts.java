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

import java.nio.file.Path;
import java.time.Clock;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.runtime.credentials.SecretStore;

/**
 * Everything the kit's intake works with (PM-SKILL-6): the machine's stores, the kit's fetchers, and the ports to what
 * {@code pm-runtime} cannot hold itself. The model calls of the screener and the labeller, the connection to a server,
 * the fetch of a git pin, the reading of an archive and the skill rule checker are behind interfaces, because their
 * implementations live in the engine, the providers or the assembly.
 *
 * @param base        the base directory of the runtime; the intake area is {@code kit/intake/<intake_id>/} and the machine
 *                    skill directory {@code skills/} below it
 * @param registry    the machine's kit registry
 * @param vocabulary  the machine's label vocabulary
 * @param users       who has an item switched on
 * @param ecosystems  the machine's ecosystems, read on every use
 * @param archives    the archive download
 * @param limits      the size and time bound of an archive download
 * @param credentials the credential entries of the source origins
 * @param releases    the lookup of a newer release on {@code kit check}
 * @param git         the fetch of a git pin
 * @param unpacker    the reading of a downloaded archive
 * @param rules       the skill rule checker
 * @param toolBounds  the bounds of a server's tool
 * @param connector   the connection to a server
 * @param screener    the screener for kit items
 * @param labeller    the labeller
 * @param verdicts    the cache of the screener's verdicts
 * @param secrets     the machine's credential store
 * @param clock       the clock a pin is recorded by
 * @param intakeIds   the source of intake ids
 * @since 0.1
 */
@Builder(toBuilder = true)
public record KitIntakePorts(Path base, KitRegistryStore registry, KitVocabularyStore vocabulary, KitItemUsers users,
Supplier<Set<String>> ecosystems, ArchiveFetcher archives, ArchiveFetcher.Source.Limits limits,
SourceCredential credentials, ReleaseLookup releases, GitFetch git, ArchiveUnpacker unpacker, SkillRules rules,
ToolBounds toolBounds, ServerConnector connector, Screener screener, Labeller labeller, KitVerdictCache verdicts,
SecretStore secrets, Clock clock, Supplier<String> intakeIds) {

    /** The reason of a screener task that closed without a verdict because its role is not qualified. */
    public static final String ROLE_UNQUALIFIED = "role_unqualified";

    /**
     * @throws NullPointerException if a component is {@code null}
     */
    public KitIntakePorts {
        Objects.requireNonNull(base, "base");
        Objects.requireNonNull(registry, "registry");
        Objects.requireNonNull(vocabulary, "vocabulary");
        Objects.requireNonNull(users, "users");
        Objects.requireNonNull(ecosystems, "ecosystems");
        Objects.requireNonNull(archives, "archives");
        Objects.requireNonNull(limits, "limits");
        Objects.requireNonNull(credentials, "credentials");
        Objects.requireNonNull(releases, "releases");
        Objects.requireNonNull(git, "git");
        Objects.requireNonNull(unpacker, "unpacker");
        Objects.requireNonNull(rules, "rules");
        Objects.requireNonNull(toolBounds, "toolBounds");
        Objects.requireNonNull(connector, "connector");
        Objects.requireNonNull(screener, "screener");
        Objects.requireNonNull(labeller, "labeller");
        Objects.requireNonNull(verdicts, "verdicts");
        Objects.requireNonNull(secrets, "secrets");
        Objects.requireNonNull(clock, "clock");
        Objects.requireNonNull(intakeIds, "intakeIds");
    }

    /**
     * What a port that fetches something answers: the fetched value, or why it could not be fetched.
     *
     * @param <T> what is fetched
     * @since 0.1
     */
    public sealed interface Fetch<T> permits Fetch.Done, Fetch.Failed {

        /**
         * What was fetched.
         *
         * @return the value of a fetch that succeeded, empty for one that failed
         */
        Optional<T> fetched();

        /**
         * The fetch succeeded.
         *
         * @param value what was fetched
         * @param <T>   what is fetched
         * @since 0.1
         */
        record Done<T>(T value) implements Fetch<T> {

            /** @throws NullPointerException if the value is {@code null} */
            public Done {
                Objects.requireNonNull(value, "value");
            }

            @Override
            public Optional<T> fetched() {
                return Optional.of(value);
            }
        }

        /**
         * The fetch failed, and nothing of it is used.
         *
         * @param detail what failed, never an address or a credential
         * @param <T>    what is fetched
         * @since 0.1
         */
        record Failed<T>(String detail) implements Fetch<T> {

            /** @throws NullPointerException if the detail is {@code null} */
            public Failed {
                Objects.requireNonNull(detail, "detail");
            }

            @Override
            public Optional<T> fetched() {
                return Optional.empty();
            }
        }
    }

    /**
     * The fetch of a git repository at a commit, a bounded operation of kind {@code git}. Its implementation and its
     * destination class belong to the providers.
     *
     * @since 0.1
     */
    @FunctionalInterface
    public interface GitFetch {

        /**
         * @param repository  the repository, {@code <host>/<owner>/<repo>}
         * @param commit      the full commit to fetch
         * @param credential  the credential of the entry whose origin is the repository's host, or {@code null}
         * @param destination a directory of the intake area the tree of the commit is written into
         * @return the directory that holds the tree, or why the fetch failed
         */
        Fetch<Path> fetch(String repository, String commit, @Nullable String credential, Path destination);
    }

    /**
     * The reading of a downloaded archive into a directory. The product names no archive format, so the reader that
     * knows one is given to the intake.
     *
     * @since 0.1
     */
    @FunctionalInterface
    public interface ArchiveUnpacker {

        /**
         * @param archive     the downloaded archive, already checked against its SHA-256
         * @param destination a directory of the intake area the files are written into
         * @return the directory that holds the files, or why the archive could not be read
         */
        Fetch<Path> unpack(Path archive, Path destination);
    }

    /**
     * The skill rule checker over one skill, with what it read from the frontmatter of the {@code SKILL.md}.
     *
     * @since 0.1
     */
    @FunctionalInterface
    public interface SkillRules {

        /**
         * @param name  the skill's name, which its frontmatter must state
         * @param files the text per file of the skill
         * @return what the checker found and read
         */
        Reading check(String name, Map<String, String> files);

        /**
         * One finding of the rule checker.
         *
         * @param file the file the finding is in
         * @param rule the closed id of the broken rule
         * @param line the refused line, a command line for the rule {@code executable}; {@code null} where the finding
         *             names no line
         * @since 0.1
         */
        record Violation(String file, String rule, @Nullable String line) {

            /** @throws NullPointerException if the file or the rule is {@code null} */
            public Violation {
                Objects.requireNonNull(file, "file");
                Objects.requireNonNull(rule, "rule");
            }
        }

        /**
         * What the rule checker found in a skill and read from its frontmatter.
         *
         * @param violations   the findings; none for a skill that may be served
         * @param description  the skill's declared purpose, the {@code description} of its frontmatter
         * @param authorLabels the labels the frontmatter declares ({@code domains}, or a {@code metadata} key), shown as
         *                     the author's proposal and never binding
         * @since 0.1
         */
        record Reading(List<Violation> violations, String description, List<String> authorLabels) {

            /** @throws NullPointerException if a component is {@code null} */
            public Reading {
                violations = List.copyOf(Objects.requireNonNull(violations, "violations"));
                Objects.requireNonNull(description, "description");
                authorLabels = List.copyOf(Objects.requireNonNull(authorLabels, "authorLabels"));
            }
        }
    }

    /**
     * The bounds of one tool of a server that the product fixes by measurement and not by a compiled number.
     *
     * @param maxDescriptionLength the longest description, in characters
     * @param maxSchemaLength      the longest JSON text of a tool's schemas and annotations together, in characters
     * @since 0.1
     */
    public record ToolBounds(int maxDescriptionLength, int maxSchemaLength) {

        /** @throws IllegalArgumentException if a bound is not positive */
        public ToolBounds {
            if (maxDescriptionLength < 1 || maxSchemaLength < 1) {
                throw new IllegalArgumentException("A bound of a tool is positive");
            }
        }
    }

    /**
     * The connection to a server that fetches its {@code tools/list}.
     *
     * @since 0.1
     */
    @FunctionalInterface
    public interface ServerConnector {

        /**
         * @param source     the server's source: an HTTPS address or a template
         * @param location   the address or the template reference
         * @param credential the secret the server is called with, or {@code null}
         * @return the server's tools, or why the connection failed
         */
        Fetch<List<KitTool>> tools(KitSourceKind source, String location, @Nullable String credential);
    }

    /**
     * What a model reads of an item: its name, its declared purpose and its cleaned parts.
     *
     * @param itemId      the item's name
     * @param description the item's declared purpose, the yardstick of the screener
     * @param parts       the cleaned text per file of a skill or per tool of a server
     * @since 0.1
     */
    public record Subject(String itemId, String description, Map<String, String> parts) {

        /** @throws NullPointerException if a component is {@code null} */
        public Subject {
            Objects.requireNonNull(itemId, "itemId");
            Objects.requireNonNull(description, "description");
            parts = Collections.unmodifiableMap(new LinkedHashMap<>(Objects.requireNonNull(parts, "parts")));
        }
    }

    /**
     * The screener for kit items: one task of the role {@code screener} with the prompt {@code kit-item}.
     *
     * @since 0.1
     */
    @FunctionalInterface
    public interface Screener {

        /**
         * @param subject the item with the parts to judge
         * @return the verdict per part, or that the task closed without one
         */
        Answer screen(Subject subject);

        /**
         * The screener's verdict on one file or tool.
         *
         * @param verdict the verdict as the task gave it; anything but {@code clean} and {@code suspicious} is invalid
         * @param spans   the flagged spans of the part
         * @since 0.1
         */
        record Verdict(String verdict, List<AbsoluteAddressScan.Span> spans) {

            /** @throws NullPointerException if a component is {@code null} */
            public Verdict {
                Objects.requireNonNull(verdict, "verdict");
                spans = List.copyOf(Objects.requireNonNull(spans, "spans"));
            }
        }

        /**
         * What the screener's task ended with.
         *
         * @since 0.1
         */
        sealed interface Answer permits Answer.Verdicts, Answer.Lost {

            /**
             * The task submitted verdicts.
             *
             * @param parts the verdict per file or tool
             * @since 0.1
             */
            record Verdicts(Map<String, Verdict> parts) implements Answer {

                /** @throws NullPointerException if the map is {@code null} */
                public Verdicts {
                    parts = Collections.unmodifiableMap(new LinkedHashMap<>(Objects.requireNonNull(parts, "parts")));
                }
            }

            /**
             * The task closed without a verdict: its role is unqualified, undefined or unavailable, or its fate is not
             * {@code succeeded}.
             *
             * @param reason the task's reason, {@link KitIntakePorts#ROLE_UNQUALIFIED} for an unqualified role
             * @since 0.1
             */
            record Lost(String reason) implements Answer {

                /** @throws NullPointerException if the reason is {@code null} */
                public Lost {
                    Objects.requireNonNull(reason, "reason");
                }
            }
        }
    }

    /**
     * The labeller: one task of the role {@code kit-labeller}, which only proposes.
     *
     * @since 0.1
     */
    @FunctionalInterface
    public interface Labeller {

        /**
         * @param subject the item with all its parts
         * @param schema  the closed set of labels per axis the submission may name
         * @return the proposal; empty where the task failed or was lost
         */
        Optional<KitLabelProposal> propose(Subject subject, KitLabelSchema schema);
    }
}
