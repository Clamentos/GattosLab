package io.github.clamentos.gattoslab.exceptions;

///
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

///..
import lombok.Getter;

///
@Getter

///
public final class HandlingException extends Exception {

    ///
    private static final Map<String, byte[]> RESPONSE_CACHE = new ConcurrentHashMap<>();

    ///.
    private final Failure failure;

    ///
    public HandlingException(final String message, final Failure failure) {

        super(message);
        this.failure = failure;
    }

    ///
    public byte[] getResponseBody() {

        final String message = super.getMessage();
        byte[] responseBody = RESPONSE_CACHE.get(message);

        if(responseBody != null) return responseBody;

        responseBody = message.getBytes(StandardCharsets.ISO_8859_1);
        RESPONSE_CACHE.putIfAbsent(message, responseBody);

        return responseBody;
    }

    ///
}
