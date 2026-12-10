/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.discovery;

import java.io.ByteArrayInputStream;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import javax.xml.XMLConstants;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

/**
 * Reads what a Maven {@code pom.xml} declares literally (Domain Extensions § Server-Owned Module Discovery, Maven
 * row): the module's coordinates, its packaging, its reactor parent and the {@code <modules>} reactor hierarchy.
 * <p>
 * The reader is a StAX parser with DTD support, external entities and entity replacement off
 * ({@link XMLInputFactory#SUPPORT_DTD}, {@link XMLInputFactory#IS_SUPPORTING_EXTERNAL_ENTITIES},
 * {@link XMLInputFactory#IS_REPLACING_ENTITY_REFERENCES}) and no protocol for an external DTD or schema where the
 * implementation accepts the two access properties; the {@code pom.xml} of a discovered module is untrusted content.
 * What the build tool computes from the build file — plugins, source sets, profiles and dependencies — is never parsed
 * here (Domain Extensions § What a File Declares, What the Build Tool Computes).
 *
 * @since 0.1
 */
@UtilityClass
public final class PomDescriptorParser {

    private static final String PROJECT = "project";
    private static final String PARENT = "parent";
    private static final String MODULES = "modules";
    private static final String MODULE = "module";
    private static final String GROUP_ID = "groupId";
    private static final String ARTIFACT_ID = "artifactId";
    private static final String VERSION = "version";
    private static final String PACKAGING = "packaging";

    /** Maven's effective packaging when a POM declares none. */
    private static final String DEFAULT_PACKAGING = "jar";

    /**
     * The facts a Maven descriptor declares literally.
     *
     * @param groupId         the module's {@code groupId}, {@code null} where the POM inherits it from its parent
     * @param artifactId      the module's {@code artifactId}
     * @param version         the module's {@code version}, {@code null} where the POM inherits it
     * @param packaging       the effective packaging, {@code pom}, {@code jar}, {@code war} or another declared value
     * @param parentGroupId   the reactor parent's {@code groupId}, {@code null} for a POM without a {@code <parent>}
     * @param parentArtifactId the reactor parent's {@code artifactId}, {@code null} without a {@code <parent>}
     * @param modules         the module directory names the {@code <modules>} block declares, in document order
     * @since 0.1
     */
    @Builder
    public record MavenDescriptor(@Nullable String groupId, String artifactId, @Nullable String version, String packaging,
    @Nullable String parentGroupId, @Nullable String parentArtifactId, List<String> modules) {

        /**
         * @param groupId          the module's group id
         * @param artifactId       the module's artifact id
         * @param version          the module's version
         * @param packaging        the effective packaging
         * @param parentGroupId    the parent's group id
         * @param parentArtifactId the parent's artifact id
         * @param modules          the declared module directories
         */
        public MavenDescriptor {
            modules = List.copyOf(modules);
        }
    }

    /**
     * Parses one {@code pom.xml}.
     *
     * @param content        the UTF-8 bytes of the POM
     * @param descriptorPath the descriptor path, as a diagnostic names it
     * @return the declared facts
     * @throws DescriptorParseException if the POM is not readable XML or declares no {@code artifactId}
     */
    public static MavenDescriptor parse(byte[] content, String descriptorPath) {
        XMLStreamReader reader = null;
        try {
            reader = factory().createXMLStreamReader(new ByteArrayInputStream(content));
            return read(reader, descriptorPath);
        } catch (XMLStreamException e) {
            throw new DescriptorParseException("%s: not readable Maven XML: %s".formatted(descriptorPath,
                    e.getMessage()), e);
        } finally {
            if (reader != null) {
                try {
                    reader.close();
                } catch (XMLStreamException _) {
                    // Closing a reader over an in-memory stream has nothing left to release.
                }
            }
        }
    }

    private static MavenDescriptor read(XMLStreamReader reader, String descriptorPath)
            throws XMLStreamException {
        var stack = new ArrayDeque<String>();
        var modules = new ArrayList<String>();
        String groupId = null;
        String artifactId = null;
        String version = null;
        String packaging = null;
        String parentGroupId = null;
        String parentArtifactId = null;
        StringBuilder module = null;
        var projectModules = false;
        while (reader.hasNext()) {
            switch (reader.next()) {
                case XMLStreamConstants.START_ELEMENT -> {
                    stack.push(reader.getLocalName());
                    if (MODULES.equals(reader.getLocalName())) {
                        projectModules = PROJECT.equals(parent(stack));
                    } else if (MODULE.equals(reader.getLocalName()) && projectModules
                            && MODULES.equals(parent(stack))) {
                        module = new StringBuilder();
                    }
                }
                case XMLStreamConstants.CHARACTERS,
                    XMLStreamConstants.CDATA -> {
                    var text = reader.getText();
                    var element = stack.peek();
                    if (module != null && MODULE.equals(element)) {
                        module.append(text);
                    } else if (element != null) {
                        var holder = parent(stack);
                        switch (element) {
                            case GROUP_ID -> {
                                if (PROJECT.equals(holder)) {
                                    groupId = value(groupId, text);
                                } else if (PARENT.equals(holder)) {
                                    parentGroupId = value(parentGroupId, text);
                                }
                            }
                            case ARTIFACT_ID -> {
                                if (PROJECT.equals(holder)) {
                                    artifactId = value(artifactId, text);
                                } else if (PARENT.equals(holder)) {
                                    parentArtifactId = value(parentArtifactId, text);
                                }
                            }
                            case VERSION -> {
                                if (PROJECT.equals(holder)) {
                                    version = value(version, text);
                                }
                            }
                            case PACKAGING -> {
                                if (PROJECT.equals(holder)) {
                                    packaging = value(packaging, text);
                                }
                            }
                            default -> {
                                // Every other element of the POM is not a declared module fact.
                            }
                        }
                    }
                }
                case XMLStreamConstants.END_ELEMENT -> {
                    if (MODULES.equals(reader.getLocalName())) {
                        projectModules = false;
                    }
                    if (MODULE.equals(reader.getLocalName()) && module != null) {
                        modules.add(module.toString().strip());
                        module = null;
                    }
                    stack.pop();
                }
                default -> {
                    // Comments, processing instructions and whitespace carry no declared module fact.
                }
            }
        }
        if (artifactId == null) {
            throw new DescriptorParseException("%s: the POM declares no artifactId".formatted(descriptorPath));
        }
        return new MavenDescriptor(groupId, artifactId, version, packaging == null ? DEFAULT_PACKAGING : packaging,
                parentGroupId, parentArtifactId, modules);
    }

    private static @Nullable String parent(Deque<String> stack) {
        var iterator = stack.iterator();
        if (iterator.hasNext()) {
            iterator.next();
        }
        return iterator.hasNext() ? iterator.next() : null;
    }

    private static String value(String current, String text) {
        return current != null || text.isBlank() ? current : text.strip();
    }

    private static XMLInputFactory factory() {
        var factory = XMLInputFactory.newFactory();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, Boolean.FALSE);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, Boolean.FALSE);
        factory.setProperty(XMLInputFactory.IS_REPLACING_ENTITY_REFERENCES, Boolean.FALSE);
        setIfAccepted(factory, XMLConstants.ACCESS_EXTERNAL_DTD);
        setIfAccepted(factory, XMLConstants.ACCESS_EXTERNAL_SCHEMA);
        return factory;
    }

    private static void setIfAccepted(XMLInputFactory factory, String property) {
        try {
            factory.setProperty(property, "");
        } catch (IllegalArgumentException _) {
            // An implementation that does not know the property already rejects external references by the two flags.
        }
    }
}
