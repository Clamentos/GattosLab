package io.github.clamentos.gattoslab.server.components.connection;

///
import io.github.clamentos.gattoslab.configuration.ApplicationProperties;

///..
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;

///
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@Getter

///
public enum BufferType {

    ///
    HTTP_INPUT(ApplicationProperties.HTTP_SERVER_INPUT_BUFFER_SIZE),
    HTTP_OUTPUT(ApplicationProperties.HTTP_SERVER_OUTPUT_BUFFER_SIZE),
    HTTP_PROXY_INPUT(ApplicationProperties.HTTP_PROXY_INPUT_BUFFER_SIZE),
    HTTP_PROXY_OUTPUT(ApplicationProperties.HTTP_PROXY_OUTPUT_BUFFER_SIZE),
    TCP_PROXY(ApplicationProperties.TCP_PROXY_IO_BUFFERS_SIZE);

    ///
    private final int bufferSize;

    ///
}
