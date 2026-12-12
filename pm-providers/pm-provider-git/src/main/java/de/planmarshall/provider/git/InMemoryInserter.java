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

import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import org.eclipse.jgit.errors.IncorrectObjectTypeException;
import org.eclipse.jgit.errors.MissingObjectException;
import org.eclipse.jgit.lib.AnyObjectId;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.ObjectLoader;
import org.eclipse.jgit.lib.ObjectReader;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.transport.PackParser;

/**
 * The object inserter of the trial merge: it computes the id of every inserted object and keeps the object in memory, so
 * nothing it inserts reaches the object database, and it serves a reader that answers those objects back.
 * <p>
 * JGit's own {@link ObjectInserter.Formatter} computes the ids too but cannot be given to a {@code Merger}, whose
 * {@code setObjectInserter} reads through {@code newReader()}; the recursive merger additionally reads back the virtual
 * base commit it inserts when a criss-cross history has several merge bases. The in-memory store keeps both promises: the
 * merger reads what it wrote, and the repository's object database sees none of it (ADR provider-git/012).
 *
 * @since 0.1
 */
final class InMemoryInserter extends ObjectInserter {

    private final ObjectReader repositoryReader;

    private final Map<ObjectId, ObjectLoader> inserted = new HashMap<>();

    private final ObjectInserter.Formatter formatter = new ObjectInserter.Formatter();

    /**
     * @param repository the repository the inserted objects are read back against
     */
    InMemoryInserter(Repository repository) {
        this.repositoryReader = repository.newObjectReader();
    }

    @Override
    public ObjectId insert(int type, long length, InputStream in) throws IOException {
        byte[] content = in.readAllBytes();
        ObjectId id = formatter.idFor(type, content);
        inserted.put(id, new ObjectLoader.SmallObject(type, content));
        return id;
    }

    @Override
    public ObjectReader newReader() {
        return new InsertedObjectReader(repositoryReader, inserted);
    }

    /**
     * Never called: the trial merge parses no pack.
     *
     * @param in the source of the pack
     * @return never
     */
    @Override
    public PackParser newPackParser(InputStream in) {
        throw new UnsupportedOperationException("the trial merge parses no pack");
    }

    @Override
    public void flush() {
        // the objects stay in memory: there is nothing to flush into the object database
    }

    @Override
    public void close() {
        repositoryReader.close();
    }

    /**
     * The reader a merger reads its own inserts back through: the in-memory objects first, then the repository's.
     */
    private static final class InsertedObjectReader extends ObjectReader.Filter {

        private final ObjectReader delegate;

        private final Map<ObjectId, ObjectLoader> inserted;

        private InsertedObjectReader(ObjectReader delegate, Map<ObjectId, ObjectLoader> inserted) {
            this.delegate = delegate;
            this.inserted = inserted;
        }

        @Override
        protected ObjectReader delegate() {
            return delegate;
        }

        @Override
        public ObjectLoader open(AnyObjectId id, int typeHint)
                throws MissingObjectException, IncorrectObjectTypeException, IOException {
            ObjectLoader loader = inserted.get(id.toObjectId());
            return loader != null ? loader : delegate.open(id, typeHint);
        }

        @Override
        public boolean has(AnyObjectId id, int typeHint) throws IOException {
            return inserted.containsKey(id.toObjectId()) || delegate.has(id, typeHint);
        }

        @Override
        public ObjectReader newReader() {
            return this;
        }

        @Override
        public void close() {
            // the inserter owns the repository reader
        }
    }
}
