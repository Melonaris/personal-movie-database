-- ---------------------------------------------------------------------------
-- V14: collections (step 28, plan.md -> Feature 20, "Data model"). The user's
-- own groupings of entries; a collection's members are entries
-- (collection_entry) and other collections (collection_child), each with any
-- number of parents, never in a loop (refused by CollectionService). Names are
-- not unique at any level: a constraint could only ever reveal something.
-- hidden is chosen at creation and never changes; hidden and normal
-- collections are kept apart (a link only between two of the same flag,
-- enforced by collection_child's foreign keys below; a normal collection holds
-- no hidden entry, enforced by CollectionService). A collection is at the top
-- level exactly when it has no parent (no column). updated_at changes only on
-- the collection's own fields (name, description), never on members or links.
-- ---------------------------------------------------------------------------
CREATE TABLE collection (
    id           UUID        PRIMARY KEY,
    name         TEXT        NOT NULL,
    description  TEXT,
    hidden       BOOLEAN     NOT NULL DEFAULT false,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT collection_name_check        CHECK (char_length(name) BETWEEN 1 AND 100),
    CONSTRAINT collection_description_check CHECK (char_length(description) <= 2000),
    CONSTRAINT collection_id_hidden_key     UNIQUE (id, hidden)
);

-- ---------------------------------------------------------------------------
-- collection_child: the sub-collection links, a DAG (any number of parents).
-- hidden is both ends' flag: the two composite foreign keys make the database
-- refuse a link between a hidden and a normal collection, and keep a linked
-- collection's flag from changing.
-- ---------------------------------------------------------------------------
CREATE TABLE collection_child (
    parent_id  UUID    NOT NULL,
    child_id   UUID    NOT NULL,
    hidden     BOOLEAN NOT NULL,
    CONSTRAINT collection_child_pkey PRIMARY KEY (parent_id, child_id),
    CONSTRAINT collection_child_parent_fkey FOREIGN KEY (parent_id, hidden)
        REFERENCES collection (id, hidden) ON DELETE CASCADE,
    CONSTRAINT collection_child_child_fkey FOREIGN KEY (child_id, hidden)
        REFERENCES collection (id, hidden) ON DELETE CASCADE,
    CONSTRAINT collection_child_not_itself_check CHECK (parent_id <> child_id)
);
CREATE INDEX collection_child_child_idx ON collection_child (child_id);

-- ---------------------------------------------------------------------------
-- collection_entry: the member entries. No position (the order is by title).
-- A trashed entry keeps its memberships, like its tags; a permanent delete
-- takes them with it.
-- ---------------------------------------------------------------------------
CREATE TABLE collection_entry (
    collection_id  UUID NOT NULL REFERENCES collection (id) ON DELETE CASCADE,
    entry_id       UUID NOT NULL REFERENCES entry (id) ON DELETE CASCADE,
    CONSTRAINT collection_entry_pkey PRIMARY KEY (collection_id, entry_id)
);
CREATE INDEX collection_entry_entry_idx ON collection_entry (entry_id);

-- ---------------------------------------------------------------------------
-- collection_reach: derived data, never edited by hand. One row per pair
-- (ancestor, descendant) where the descendant is reachable through child
-- links, including (c, c) for every collection. No path flag: a normal
-- collection only ever reaches normal ones. Rebuilt by
-- CollectionReachRepository.rebuild() in the same transaction as every change
-- of links, deletes and imports.
-- ---------------------------------------------------------------------------
CREATE TABLE collection_reach (
    ancestor_id    UUID    NOT NULL REFERENCES collection (id) ON DELETE CASCADE,
    descendant_id  UUID    NOT NULL REFERENCES collection (id) ON DELETE CASCADE,
    CONSTRAINT collection_reach_pkey PRIMARY KEY (ancestor_id, descendant_id)
);
CREATE INDEX collection_reach_descendant_idx ON collection_reach (descendant_id);
