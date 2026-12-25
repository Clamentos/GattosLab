package io.github.clamentos.gattoslab.server.http.handling.components;

///
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Locale;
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
public enum HttpHeader {

    ///
    ACCESS_CONTROL_ALLOW_CREDENTIALS("Access-Control-Allow-Credentials: ".getBytes(StandardCharsets.ISO_8859_1)),
    ACCESS_CONTROL_ALLOW_METHODS("Access-Control-Allow-Methods: ".getBytes(StandardCharsets.ISO_8859_1)),
    ACCESS_CONTROL_ALLOW_ORIGIN("Access-Control-Allow-Origin: ".getBytes(StandardCharsets.ISO_8859_1)),
    ACCESS_CONTROL_MAX_AGE("Access-Control-Max-Age: ".getBytes(StandardCharsets.ISO_8859_1)),
    AUTHORIZATION("Authorization: ".getBytes(StandardCharsets.ISO_8859_1)),
    CACHE_CONTROL("Cache-Control: ".getBytes(StandardCharsets.ISO_8859_1)),
    CLEAR_SITE_DATA("Clear-Site-Data: ".getBytes(StandardCharsets.ISO_8859_1)),
    CONTENT_DISPOSITION("Content-Disposition: ".getBytes(StandardCharsets.ISO_8859_1)),
    CONTENT_ENCODING("Content-Encoding: ".getBytes(StandardCharsets.ISO_8859_1)),
    CONTENT_LENGTH("Content-Length: ".getBytes(StandardCharsets.ISO_8859_1)),
    CONTENT_SECURITY_POLICY("Content-Security-Policy: ".getBytes(StandardCharsets.ISO_8859_1)),
    CONTENT_TYPE("Content-Type: ".getBytes(StandardCharsets.ISO_8859_1)),
    CONNECTION("Connection: ".getBytes(StandardCharsets.ISO_8859_1)),
    COOKIE("Cookie: ".getBytes(StandardCharsets.ISO_8859_1)),
    DATE("Date: ".getBytes(StandardCharsets.ISO_8859_1)),
    HOST("Host: ".getBytes(StandardCharsets.ISO_8859_1)),
    KEEP_ALIVE("Keep-Alive: ".getBytes(StandardCharsets.ISO_8859_1)),
    LOCATION("Location: ".getBytes(StandardCharsets.ISO_8859_1)),
    RETRY_AFTER("Retry-After: ".getBytes(StandardCharsets.ISO_8859_1)),
    SET_COOKIE("Set-Cookie: ".getBytes(StandardCharsets.ISO_8859_1)),
    STRICT_TRANSPORT_SECURITY("Strict-Transport-Security: ".getBytes(StandardCharsets.ISO_8859_1)),
    TRANSFER_ENCODING("Transfer-Encoding: ".getBytes(StandardCharsets.ISO_8859_1)),
    USER_AGENT("User-Agent: ".getBytes(StandardCharsets.ISO_8859_1)),
    X_CONTENT_TYPE_OPTIONS("X-Content-Type-Options: ".getBytes(StandardCharsets.ISO_8859_1)),
    X_FRAME_OPTIONS("X-Frame-Options: ".getBytes(StandardCharsets.ISO_8859_1)),

    ///..
    ACCEPT("Accept: ".getBytes(StandardCharsets.ISO_8859_1)),
    ACCEPT_ENCODING("Accept-Encoding: ".getBytes(StandardCharsets.ISO_8859_1)),
    ACCEPT_LANGUAGE("Accept-Language: ".getBytes(StandardCharsets.ISO_8859_1)),
    ACCESS_CONTROL_ALLOW_HEADERS("Access-Control-Allow-Headers: ".getBytes(StandardCharsets.ISO_8859_1)),
    ACCESS_CONTROL_EXPOSE_HEADERS("Access-Control-Exposure-Headers: ".getBytes(StandardCharsets.ISO_8859_1)),
    ACCESS_CONTROL_REQUEST_HEADERS("Access-Control-Request-Headers: ".getBytes(StandardCharsets.ISO_8859_1)),
    ACCESS_CONTROL_REQUEST_METHOD("Access-Control-Request-Method: ".getBytes(StandardCharsets.ISO_8859_1)),
    ETAG("ETag: ".getBytes(StandardCharsets.ISO_8859_1)),
    EXPECT("Expect: ".getBytes(StandardCharsets.ISO_8859_1)),
    EXPIRES("Expires: ".getBytes(StandardCharsets.ISO_8859_1)),
    FORWARDED("Forwarded: ".getBytes(StandardCharsets.ISO_8859_1)),
    IF_MATCH("If-Match: ".getBytes(StandardCharsets.ISO_8859_1)),
    IF_MODIFIED_SINCE("If-Modified-Since: ".getBytes(StandardCharsets.ISO_8859_1)),
    IF_NONE_MATCH("If-None-Match: ".getBytes(StandardCharsets.ISO_8859_1)),
    IF_UNMODIFIED_SINCE("If-Unmodified-Since: ".getBytes(StandardCharsets.ISO_8859_1)),
    LAST_MODIFIED("Last-Modified: ".getBytes(StandardCharsets.ISO_8859_1)),
    ORIGIN("Origin: ".getBytes(StandardCharsets.ISO_8859_1)),
    PERMISSIONS_POLICY("Permissions-Policy: ".getBytes(StandardCharsets.ISO_8859_1)),
    PRAGMA("Pragma: ".getBytes(StandardCharsets.ISO_8859_1)),
    RANGE("Range: ".getBytes(StandardCharsets.ISO_8859_1)),
    REFERER("Referrer: ".getBytes(StandardCharsets.ISO_8859_1)),
    REFERRER_POLICY("Referrer-Policy: ".getBytes(StandardCharsets.ISO_8859_1)),
    SERVER("Server: ".getBytes(StandardCharsets.ISO_8859_1)),
    UPGRADE("Upgrade: ".getBytes(StandardCharsets.ISO_8859_1)),
    VARY("Vary: ".getBytes(StandardCharsets.ISO_8859_1)),
    VIA("Via: ".getBytes(StandardCharsets.ISO_8859_1)),
    WWW_AUTHENTICATE("WWW-Authenticate: ".getBytes(StandardCharsets.ISO_8859_1)),
    X_FORWARDED_FOR("X-Forwarded-For: ".getBytes(StandardCharsets.ISO_8859_1)),
    X_FORWARDED_HOST("X-Forwarded-Host: ".getBytes(StandardCharsets.ISO_8859_1)),
    X_FORWARDED_PROTO("X-Forwarded-Proto: ".getBytes(StandardCharsets.ISO_8859_1)),

    ///..
    FILTER(null);

    ///.
    private static final Map<String, HttpHeader> MAPPINGS = Arrays.stream(HttpHeader.values()).collect(Collectors.toMap(

        e -> {

            if(e.getResponseValue() == null) return e.name().toLowerCase(Locale.US).replace('_', '-');

            final String key = new String(e.getResponseValue(), StandardCharsets.ISO_8859_1).toLowerCase(Locale.US);
            return key.substring(0, key.length() - 2);
        },

        Function.identity()
    ));

    ///.
    private final byte[] responseValue;

    ///
    public static HttpHeader decode(final String value) {

        return MAPPINGS.get(value);
    }

    ///
}
