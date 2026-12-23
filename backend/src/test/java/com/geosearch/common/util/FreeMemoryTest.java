package com.geosearch.common.util;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.geosearch.common.exception.ApiException;
import com.geosearch.common.exception.ErrorCode;
import org.junit.jupiter.api.Test;

class FreeMemoryTest {

    @Test
    void refusesWhatTheHeapHasNoRoomFor() {
        assertThatCode(() -> FreeMemory.require(1)).doesNotThrowAnyException();
        assertThatThrownBy(() -> FreeMemory.require(Runtime.getRuntime().maxMemory()))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.code()).isEqualTo(ErrorCode.DATA_TOO_LARGE));
    }
}
