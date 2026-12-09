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
    ACCESS_CONTROL_ALLOW_CREDENTIALS("Access-Control-Allow-Credentials: ".getBytes(StandardCharsets.ISO_8859_1), false),
    ACCESS_CONTROL_ALLOW_METHODS("Access-Control-Allow-Methods: ".getBytes(StandardCharsets.ISO_8859_1), false),
    ACCESS_CONTROL_ALLOW_ORIGIN("Access-Control-Allow-Origin: ".getBytes(StandardCharsets.ISO_8859_1), false),
    ACCESS_CONTROL_MAX_AGE("Access-Control-Max-Age: ".getBytes(StandardCharsets.ISO_8859_1), false),
    AUTHORIZATION("Authorization: ".getBytes(StandardCharsets.ISO_8859_1), true),
    CACHE_CONTROL("Cache-Control: ".getBytes(StandardCharsets.ISO_8859_1), false),
    CLEAR_SITE_DATA("Clear-Site-Data: ".getBytes(StandardCharsets.ISO_8859_1), false),
    CONTENT_ENCODING("Content-Encoding: ".getBytes(StandardCharsets.ISO_8859_1), false),
    CONTENT_LENGTH("Content-Length: ".getBytes(StandardCharsets.ISO_8859_1), false),
    CONTENT_SECURITY_POLICY("Content-Security-Policy: ".getBytes(StandardCharsets.ISO_8859_1), false),
    CONTENT_TYPE("Content-Type: ".getBytes(StandardCharsets.ISO_8859_1), false),
    CONNECTION("Connection: ".getBytes(StandardCharsets.ISO_8859_1), false),
    COOKIE("Cookie: ".getBytes(StandardCharsets.ISO_8859_1), true),
    DATE("Date: ".getBytes(StandardCharsets.ISO_8859_1), false),
    HOST("Host: ".getBytes(StandardCharsets.ISO_8859_1), false),
    KEEP_ALIVE("Keep-Alive: ".getBytes(StandardCharsets.ISO_8859_1), false),
    LOCATION("Location: ".getBytes(StandardCharsets.ISO_8859_1), false),
    RETRY_AFTER("Retry-After: ".getBytes(StandardCharsets.ISO_8859_1), false),
    SET_COOKIE("Set-Cookie: ".getBytes(StandardCharsets.ISO_8859_1), true),
    STRICT_TRANSPORT_SECURITY("Strict-Transport-Security: ".getBytes(StandardCharsets.ISO_8859_1), false),
    TRANSFER_ENCODING("Transfer-Encoding: ".getBytes(StandardCharsets.ISO_8859_1), false),
    USER_AGENT("User-Agent: ".getBytes(StandardCharsets.ISO_8859_1), false),
    X_CONTENT_TYPE_OPTIONS("X-Content-Type-Options: ".getBytes(StandardCharsets.ISO_8859_1), false),
    X_FRAME_OPTIONS("X-Frame-Options: ".getBytes(StandardCharsets.ISO_8859_1), false),

    ///..
    ACCEPT("Accept: ".getBytes(StandardCharsets.ISO_8859_1), false),
    ACCEPT_ENCODING("Accept-Encoding: ".getBytes(StandardCharsets.ISO_8859_1), false),
    ACCEPT_LANGUAGE("Accept-Language: ".getBytes(StandardCharsets.ISO_8859_1), false),
    ACCESS_CONTROL_ALLOW_HEADERS("Access-Control-Allow-Headers: ".getBytes(StandardCharsets.ISO_8859_1), false),
    ACCESS_CONTROL_EXPOSE_HEADERS("Access-Control-Exposure-Headers: ".getBytes(StandardCharsets.ISO_8859_1), false),
    ACCESS_CONTROL_REQUEST_HEADERS("Access-Control-Request-Headers: ".getBytes(StandardCharsets.ISO_8859_1), false),
    ACCESS_CONTROL_REQUEST_METHOD("Access-Control-Request-Method: ".getBytes(StandardCharsets.ISO_8859_1), false),
    ETAG("ETag: ".getBytes(StandardCharsets.ISO_8859_1), false),
    EXPECT("Expect: ".getBytes(StandardCharsets.ISO_8859_1), false),
    EXPIRES("Expires: ".getBytes(StandardCharsets.ISO_8859_1), false),
    FORWARDED("Forwarded: ".getBytes(StandardCharsets.ISO_8859_1), false),
    IF_MATCH("If-Match: ".getBytes(StandardCharsets.ISO_8859_1), false),
    IF_MODIFIED_SINCE("If-Modified-Since: ".getBytes(StandardCharsets.ISO_8859_1), false),
    IF_NONE_MATCH("If-None-Match: ".getBytes(StandardCharsets.ISO_8859_1), false),
    IF_UNMODIFIED_SINCE("If-Unmodified-Since: ".getBytes(StandardCharsets.ISO_8859_1), false),
    LAST_MODIFIED("Last-Modified: ".getBytes(StandardCharsets.ISO_8859_1), false),
    ORIGIN("Origin: ".getBytes(StandardCharsets.ISO_8859_1), false),
    PERMISSIONS_POLICY("Permissions-Policy: ".getBytes(StandardCharsets.ISO_8859_1), false),
    PRAGMA("Pragma: ".getBytes(StandardCharsets.ISO_8859_1), false),
    RANGE("Range: ".getBytes(StandardCharsets.ISO_8859_1), false),
    REFERER("Referrer: ".getBytes(StandardCharsets.ISO_8859_1), false),
    REFERRER_POLICY("Referrer-Policy: ".getBytes(StandardCharsets.ISO_8859_1), false),
    SERVER("Server: ".getBytes(StandardCharsets.ISO_8859_1), false),
    UPGRADE("Upgrade: ".getBytes(StandardCharsets.ISO_8859_1), false),
    VARY("Vary: ".getBytes(StandardCharsets.ISO_8859_1), false),
    VIA("Via: ".getBytes(StandardCharsets.ISO_8859_1), false),
    WWW_AUTHENTICATE("WWW-Authenticate: ".getBytes(StandardCharsets.ISO_8859_1), false),
    X_FORWARDED_FOR("X-Forwarded-For: ".getBytes(StandardCharsets.ISO_8859_1), false),
    X_FORWARDED_HOST("X-Forwarded-Host: ".getBytes(StandardCharsets.ISO_8859_1), false),
    X_FORWARDED_PROTO("X-Forwarded-Proto: ".getBytes(StandardCharsets.ISO_8859_1), false),

    ///..
    FILTER(null, false);

    ///.
    private static final Map<String, HttpHeader> MAPPINGS = Arrays.stream(HttpHeader.values()).collect(Collectors.toMap(

        e -> {

            if(e.getResponseValue() == null) return e.name().toLowerCase(Locale.US).replace('_', '-');

            final String temp = new String(e.getResponseValue(), StandardCharsets.ISO_8859_1).toLowerCase(Locale.US);
            return temp.substring(0, temp.length() - 2);
        },

        Function.identity()
    ));

    ///.
    private final byte[] responseValue;
    private final boolean isSensitive;

    ///
    public static HttpHeader decode(final String value) {

        return MAPPINGS.get(value);
    }

    ///
}
