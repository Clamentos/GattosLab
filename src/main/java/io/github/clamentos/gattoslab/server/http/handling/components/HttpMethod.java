package io.github.clamentos.gattoslab.server.http.handling.components;

///
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

///..
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;

///
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@Getter

///
public enum HttpMethod {

    ///
    OPTIONS("OPTIONS".getBytes(StandardCharsets.ISO_8859_1), "Allowed method: OPTIONS".getBytes(StandardCharsets.ISO_8859_1)),
    QUERY("QUERY".getBytes(StandardCharsets.ISO_8859_1), "Allowed method: QUERY".getBytes(StandardCharsets.ISO_8859_1)),
    HEAD("HEAD".getBytes(StandardCharsets.ISO_8859_1), "Allowed method: HEAD".getBytes(StandardCharsets.ISO_8859_1)),
    GET("GET".getBytes(StandardCharsets.ISO_8859_1), "Allowed method: GET".getBytes(StandardCharsets.ISO_8859_1)),
    POST("POST".getBytes(StandardCharsets.ISO_8859_1), "Allowed method: POST".getBytes(StandardCharsets.ISO_8859_1)),
    PUT("PUT".getBytes(StandardCharsets.ISO_8859_1), "Allowed method: PUT".getBytes(StandardCharsets.ISO_8859_1)),
    DELETE("DELETE".getBytes(StandardCharsets.ISO_8859_1), "Allowed method: DELETE".getBytes(StandardCharsets.ISO_8859_1));

    ///.
    private static final Map<String, HttpMethod> MAPPINGS = Arrays.stream(HttpMethod.values()).collect(Collectors.toMap(HttpMethod::name, Function.identity()));

    ///.
    private final byte[] name;
    private final byte[] message;

    ///
    public static HttpMethod decode(final String method) {

        return MAPPINGS.get(method);
    }

    ///
}
