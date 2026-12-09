package io.github.clamentos.gattoslab;

///
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

///..
import io.github.clamentos.gattoslab.configuration.ApplicationProperties;
import io.github.clamentos.gattoslab.observability.logging.LoggerRoot;
import io.github.clamentos.gattoslab.server.http.handling.components.HttpMethod;
import io.github.clamentos.gattoslab.server.http.handling.components.HttpStatus;

///..
import java.net.http.HttpResponse;
import java.util.Map;

///..
import org.junit.jupiter.api.Test;

///
class RateLimitTests extends ApplicationTests {

    ///
    @Test
    void rateLimitTripsAfterTheBudgetIsExhausted() throws Exception {

        HttpResponse<byte[]> response = null;
        int status = 0;
        int requests = 0;

        do {

            response = exchange(SITE_PORT, ApplicationProperties.HOMEPAGE_PATH, HttpMethod.GET, Map.of());
            status = response.statusCode();
            requests++;

        } while(status != HttpStatus.TOO_MANY_REQUESTS.getCode());

        assertEquals(

            Long.toString(ApplicationProperties.RATE_LIMIT_BLOCK_DURATION.toSeconds()),
            response.headers().firstValue("Retry-After").orElse(null)
        );

        assertTrue((requests * 2) >= LoggerRoot.getInstance().getApplicationProperties().getRateLimitAmount());
    }

    ///
}
