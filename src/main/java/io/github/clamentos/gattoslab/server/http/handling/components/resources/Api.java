package io.github.clamentos.gattoslab.server.http.handling.components.resources;

///
import io.github.clamentos.gattoslab.server.http.handling.components.HttpMethod;

///..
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
public enum Api implements Resource {

    ///
    LOGIN(HttpMethod.POST, "/api/authentication/login", false),
    LOGOUT(HttpMethod.DELETE, "/api/authentication/logout", false),
    GET_SESSIONS(HttpMethod.GET, "/api/authentication/sessions", true),
    GET_LOGS(HttpMethod.GET, "/api/observability/logs", true),
    GET_REQUEST_METRICS(HttpMethod.GET, "/api/observability/request-metrics", true),
    GET_SYSTEM_METRICS(HttpMethod.GET, "/api/observability/system-metrics", true),
    GET_CRAWL_METRICS(HttpMethod.GET, "/api/observability/crawl-metrics", true);

    ///.
    private static final Map<String, Api> MAPPINGS = Arrays.stream(Api.values()).collect(Collectors.toMap(Api::getPath, Function.identity()));

    ///.
    private final HttpMethod method;
    private final String path;
    private final boolean isAuthenticated;

    ///
    public static Api decode(final String value) {

        return MAPPINGS.get(value);
    }

    ///
}
