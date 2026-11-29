package io.github.clamentos.gattoslab.server.http.exchange.components.resources;

///
import io.github.clamentos.gattoslab.security.components.AuthorizationAction;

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
    LOGIN("/api/authentication/login", AuthorizationAction.ALLOW),
    LOGOUT("/api/authentication/logout", AuthorizationAction.ALLOW),
    GET_SESSIONS("/api/authentication/sessions", AuthorizationAction.REDIRECT),
    GET_LOGS("/api/observability/logs", AuthorizationAction.REDIRECT),
    GET_REQUEST_METRICS("/api/observability/request-metrics", AuthorizationAction.REDIRECT),
    GET_SYSTEM_METRICS("/api/observability/system-metrics", AuthorizationAction.REDIRECT),
    GET_CRAWL_METRICS("/api/observability/crawl-metrics", AuthorizationAction.REDIRECT);

    ///.
    private static final Map<String, Api> MAPPINGS = Arrays.stream(Api.values()).collect(Collectors.toMap(Api::getPath, Function.identity()));

    ///.
    private final String path;
    private final AuthorizationAction authorizationAction;

    ///
    public static Api decode(final String value) {

        return MAPPINGS.get(value);
    }

    ///
}
