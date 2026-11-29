package io.github.clamentos.gattoslab.server.http.exchange.components;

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
    OPTIONS("Allowed method: OPTIONS".getBytes(StandardCharsets.ISO_8859_1)),
    QUERY("Allowed method: QUERY".getBytes(StandardCharsets.ISO_8859_1)),
    HEAD("Allowed method: HEAD".getBytes(StandardCharsets.ISO_8859_1)),
    GET("Allowed method: GET".getBytes(StandardCharsets.ISO_8859_1)),
    POST("Allowed method: POST".getBytes(StandardCharsets.ISO_8859_1)),
    PUT("Allowed method: PUT".getBytes(StandardCharsets.ISO_8859_1)),
    DELETE("Allowed method: DELETE".getBytes(StandardCharsets.ISO_8859_1));

    ///.
    private static final Map<String, HttpMethod> MAPPINGS = Arrays.stream(HttpMethod.values()).collect(Collectors.toMap(

        HttpMethod::name,
        Function.identity()
    ));

    ///.
    private final byte[] message;

    ///
    public static HttpMethod decode(final String method) {

        return MAPPINGS.get(method);
    }

    ///
}
