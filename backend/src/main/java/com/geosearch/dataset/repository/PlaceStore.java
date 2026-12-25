package com.geosearch.dataset.repository;

import com.geosearch.dataset.importer.PlaceImporter;
import com.geosearch.place.model.Place;
import java.time.Instant;
import java.util.Collection;
import java.util.List;

/**
 * Where the places that are managed through the API are kept. Changes are made one at a time.
 */
public interface PlaceStore {

    /** A database table, a file of the server, or nothing that survives a restart. */
    enum Kind {
        DATABASE, SERVER, MEMORY
    }

    /**
     * @param rows how many were removed
     * @param ids that it does not have any more, as the store writes them, such as 7 for "007" where ids are numbers
     */
    record Removed(int rows, Collection<String> ids) {
    }

    Kind kind();

    /** For logs, never with a password. */
    String description();

    /** What is wrong with what it holds, null when nothing is. */
    default String damage() {
        return null;
    }

    /** When it was last changed, null when it does not know. */
    default Instant changedAt() {
        return null;
    }

    /** An id as it writes them, such as 7 for "007" where ids are numbers. */
    default String storedId(String id) {
        return id;
    }

    PlaceImporter.Result read();

    /**
     * Adds places, and replaces those with the same ids.
     *
     * @return the rows of these ids as the store holds them now
     */
    PlaceImporter.Result upsert(List<Place> places);

    /**
     * Removes the places of these ids. Ids it does not have are ignored.
     */
    Removed remove(Collection<String> ids);

    /**
     * Makes it hold these places only.
     *
     * @param deleteMissing whether places that are not among them may be removed
     * @return what it holds now
     */
    PlaceImporter.Result replace(List<Place> places, boolean deleteMissing);
}
