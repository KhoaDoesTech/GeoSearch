package com.geosearch.common.util;

import com.geosearch.common.exception.ApiException;
import com.geosearch.common.exception.ErrorCode;

/**
 * What is left of the heap. Running out of it does not only end the request that needed too much: any thread can be the
 * one that gets nothing, also the one that accepts connections, and the server never answers again. So data is refused
 * while there still is some.
 */
public final class FreeMemory {

    private static final long HEAP = Runtime.getRuntime().maxMemory();
    /** Never given to new data, so that searches go on. */
    public static final long RESERVE = HEAP / 16;

    private FreeMemory() {
    }

    /**
     * @param bytes about to be used, besides the reserve
     * @throws ApiException when they are not there
     */
    public static void require(long bytes) {
        if (free() - RESERVE >= bytes) {
            return;
        }
        // What is used includes objects that nothing needs any more. Only worth the time when it is getting tight.
        System.gc();
        if (free() - RESERVE < bytes) {
            throw new ApiException(ErrorCode.DATA_TOO_LARGE, "Not enough memory to read this data. Run the server on a "
                    + "machine with more memory, or raise -Xmx");
        }
    }

    private static long free() {
        Runtime runtime = Runtime.getRuntime();
        return HEAP - (runtime.totalMemory() - runtime.freeMemory());
    }
}
