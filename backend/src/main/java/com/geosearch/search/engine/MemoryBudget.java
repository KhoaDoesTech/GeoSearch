package com.geosearch.search.engine;

import com.geosearch.common.exception.ApiException;
import com.geosearch.common.exception.ErrorCode;
import com.geosearch.place.model.Place;
import java.util.Collection;

/**
 * Indexed places live in the heap, and during a change the old ones stay there until the new ones are ready. A change
 * that cannot fit is refused with a message, instead of running the server out of memory.
 */
final class MemoryBudget {

    // What a place takes once indexed: itself, and each column that is not empty besides two bytes for each character.
    private static final long BYTES_PER_PLACE = 2_300;
    private static final long BYTES_PER_VALUE = 50;
    // The rest of the heap is for the application itself.
    private static final double SHARE_FOR_PLACES = 0.9;

    private final long heap;

    MemoryBudget(long heap) {
        this.heap = heap;
    }

    /**
     * @param kept places that are indexed now
     * @param built places that are about to be indexed, while the others are still kept
     * @throws ApiException when both do not fit in the heap
     */
    void require(Collection<Place> kept, Collection<Place> built) {
        long needed = weight(kept) + weight(built);
        long usable = (long) (heap * SHARE_FOR_PLACES);
        if (needed > usable) {
            throw new ApiException(ErrorCode.DATA_TOO_LARGE, "Not enough memory for these places: about "
                    + (needed >> 20) + " MB are needed and " + (usable >> 20) + " MB can be used. Run it on a machine "
                    + "with more memory, or raise -Xmx");
        }
    }

    private static long weight(Collection<Place> places) {
        return places.stream()
                .mapToLong(place -> BYTES_PER_PLACE + place.payload().values().stream()
                        .mapToLong(value -> value.isEmpty() ? Integer.BYTES : BYTES_PER_VALUE + 2L * value.length())
                        .sum())
                .sum();
    }
}
