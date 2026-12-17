/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.start;

import java.io.IOException;
import java.io.InputStream;
import java.util.Set;

import de.planmarshall.core.config.LimitProperties;

/**
 * Loads the detectors and the limit reader itself, so the reader resolves a limits resource through this loader. An
 * alternate resource therefore reaches the threshold and factor constants when the classes initialize, which is what
 * hard-coded constants cannot follow.
 * <p>
 * The isolated names are derived from the classes, so a rename fails to compile instead of silently leaving the old
 * name in the set.
 */
final class AlternateLimitsLoader extends ClassLoader {

    private static final Set<String> ISOLATED = Set.of(
            StalledScopeDetector.class.getName(),
            OverdueWaitDetector.class.getName(),
            LimitProperties.class.getName());

    private final String resource;
    private final String alternate;

    /**
     * @param parent    the loader every non-isolated class resolves through
     * @param resource  the resource the class reads
     * @param alternate the resource the class must be given instead
     */
    AlternateLimitsLoader(ClassLoader parent, String resource, String alternate) {
        super(parent);
        this.resource = absolute(resource);
        this.alternate = absolute(alternate);
    }

    private static String absolute(String name) {
        return name.startsWith("/") ? name.substring(1) : name;
    }

    @Override
    protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
        if (!ISOLATED.contains(name)) {
            return super.loadClass(name, resolve);
        }
        synchronized (getClassLoadingLock(name)) {
            var loaded = findLoadedClass(name);
            if (loaded == null) {
                try (InputStream in = getParent().getResourceAsStream(name.replace('.', '/') + ".class")) {
                    if (in == null) {
                        throw new ClassNotFoundException(name);
                    }
                    var bytes = in.readAllBytes();
                    loaded = defineClass(name, bytes, 0, bytes.length);
                } catch (IOException e) {
                    throw new ClassNotFoundException(name, e);
                }
            }
            if (resolve) {
                resolveClass(loaded);
            }
            return loaded;
        }
    }

    @Override
    public InputStream getResourceAsStream(String name) {
        return super.getResourceAsStream(resource.equals(name) ? alternate : name);
    }
}
