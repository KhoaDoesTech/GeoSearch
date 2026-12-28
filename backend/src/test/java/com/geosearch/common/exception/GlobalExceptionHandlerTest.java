package com.geosearch.common.exception;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.EOFException;
import java.io.IOException;
import java.nio.file.NoSuchFileException;
import java.util.stream.Stream;
import org.apache.catalina.connector.ClientAbortException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.multipart.MultipartException;

class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();
    private final WebRequest request = new ServletWebRequest(new MockHttpServletRequest());

    static Stream<Exception> errorsOfTheDisk() {
        return Stream.of(new IOException("No space left on device"), new NoSuchFileException("/tmp/geosearch-1.tmp"),
                new MultipartException("Failed to parse", new IOException("Processing failed",
                        new IOException("No space left on device"))));
    }

    /** Not the client's fault, so it must not be told that its file is wrong. */
    @ParameterizedTest
    @MethodSource("errorsOfTheDisk")
    void aFullDiskIsAnErrorOfTheServer(Exception error) {
        ResponseEntity<Object> response = handler.unreadableBody(error, request);

        assertThat(response.getStatusCode().value()).isEqualTo(502);
        assertThat(((ProblemDetail) response.getBody()).getDetail()).contains("disk", "nothing was changed");
    }

    @Test
    void nobodyIsAnsweredWhenTheClientIsGone() {
        assertThat(handler.unreadableBody(new ClientAbortException(new IOException("reset")), request)).isNull();
        assertThat(handler.unreadableBody(new MultipartException("Failed to parse", new EOFException()), request))
                .isNull();
    }
}
