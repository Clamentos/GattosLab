package io.github.clamentos.gattoslab.server.http.handling.components;

///
import java.nio.charset.StandardCharsets;

///..
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;

///
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@Getter

///
public enum HttpStatus {

    ///
    OK(200, "HTTP/1.1 200 OK\r\n".getBytes(StandardCharsets.ISO_8859_1)),
    NO_CONTENT(204, "HTTP/1.1 204 No Content\r\n".getBytes(StandardCharsets.ISO_8859_1)),
    SEE_OTHER(303, "HTTP/1.1 303 See Other\r\n".getBytes(StandardCharsets.ISO_8859_1)),
    BAD_REQUEST(400, "HTTP/1.1 400 Bad Request\r\n".getBytes(StandardCharsets.ISO_8859_1)),
    UNAUTHORIZED(401, "HTTP/1.1 401 Unauthorized\r\n".getBytes(StandardCharsets.ISO_8859_1)),
    NOT_FOUND(404, "HTTP/1.1 404 Not Found\r\n".getBytes(StandardCharsets.ISO_8859_1)),
    METHOD_NOT_ALLOWED(405, "HTTP/1.1 405 Method Not Allowed\r\n".getBytes(StandardCharsets.ISO_8859_1)),
    CONTENT_TOO_LARGE(413, "HTTP/1.1 413 Content Too Large\r\n".getBytes(StandardCharsets.ISO_8859_1)),
    UNPROCESSABLE(422, "HTTP/1.1 422 Unprocessable Content\r\n".getBytes(StandardCharsets.ISO_8859_1)),
    TOO_MANY_REQUESTS(429, "HTTP/1.1 429 Too Many Requests\r\n".getBytes(StandardCharsets.ISO_8859_1)),
    INTERNAL_SERVER_ERROR(500, "HTTP/1.1 500 Internal Server Error\r\n".getBytes(StandardCharsets.ISO_8859_1)),
    NOT_IMPLEMENTED(501, "HTTP/1.1 500 Not Implemented\r\n".getBytes(StandardCharsets.ISO_8859_1)),
    SERVICE_UNAVAILABLE(503, "HTTP/1.1 503 Service Unavailable\r\n".getBytes(StandardCharsets.ISO_8859_1)),
    HTTP_VERSION_NOT_SUPPORTED(505, "HTTP/1.1 505 HTTP Version Not Supported\r\n".getBytes(StandardCharsets.ISO_8859_1)),

    ///..
    TRUNCATED(599, null),
    UNMAPPED(999, null);

    ///
    private final int code;
    private final byte[] responseValue;

    ///
    public static HttpStatus decode(final int code) {

        switch(code) {

            case 200: return HttpStatus.OK;
            case 204: return HttpStatus.NO_CONTENT;
            case 303: return HttpStatus.SEE_OTHER;
            case 400: return HttpStatus.BAD_REQUEST;
            case 401: return HttpStatus.UNAUTHORIZED;
            case 404: return HttpStatus.NOT_FOUND;
            case 405: return HttpStatus.METHOD_NOT_ALLOWED;
            case 413: return HttpStatus.CONTENT_TOO_LARGE;
            case 422: return HttpStatus.UNPROCESSABLE;
            case 429: return HttpStatus.TOO_MANY_REQUESTS;
            case 500: return HttpStatus.INTERNAL_SERVER_ERROR;
            case 501: return HttpStatus.NOT_IMPLEMENTED;
            case 503: return HttpStatus.SERVICE_UNAVAILABLE;
            case 505: return HttpStatus.HTTP_VERSION_NOT_SUPPORTED;
            case 599: return HttpStatus.TRUNCATED;

            default: return HttpStatus.UNMAPPED;
        }
    }

    ///..
    public static HttpStatus extractFromResponseLine(final CharSequence responseLine) {

        int codeNumber = (responseLine.charAt(9) - '0') * 100;
        codeNumber += (responseLine.charAt(10) - '0') * 10;
        codeNumber += (responseLine.charAt(11) - '0');

        return HttpStatus.decode(codeNumber);
    }

    ///
    public boolean isSuccessfull() {

        return (this.code >= 100 && this.code <= 399) || this.code == 999;
    }

    ///
}
