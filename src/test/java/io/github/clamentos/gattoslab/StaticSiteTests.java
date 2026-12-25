package io.github.clamentos.gattoslab;

///
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

///
import io.github.clamentos.gattoslab.configuration.ApplicationProperties;
import io.github.clamentos.gattoslab.server.http.handling.components.HttpMethod;
import io.github.clamentos.gattoslab.server.http.handling.components.HttpStatus;
import io.github.clamentos.gattoslab.server.http.handling.components.resources.StaticResource;

///..
import java.io.ByteArrayInputStream;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.time.Duration;
import java.util.Arrays;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.zip.GZIPInputStream;

///..
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

///
class StaticSiteTests extends ApplicationTests {

    ///
    @ParameterizedTest
    @MethodSource("sitePaths")
    void servesEveryMappedSiteResource(final String path, final boolean isAttachment) throws Exception {

        final HttpResponse<byte[]> response = exchange(SITE_PORT, path, HttpMethod.GET, Map.of());

        assertEquals(HttpStatus.OK.getCode(), response.statusCode());
        checkHeadersForContent(response, false);

        if(isAttachment) assertEquals("attachment", response.headers().firstValue("Content-Disposition").orElse(null));
        final StaticResource resource = (StaticResource)Application.exposeResourceMappingsForTests().getPublic(HOST + ":" + SITE_PORT, path);

        if(resource.getDiskPath() != null) {

            try(final GZIPInputStream decompressor = new GZIPInputStream(new ByteArrayInputStream(response.body()))) {

                assertArrayEquals(Files.readAllBytes(resource.getDiskPath()), decompressor.readAllBytes());
            }
        }

        else {

            assertArrayEquals(resource.getCompressedContent(), response.body());
        }
    }

    ///..
    @Test
    void cors() throws Exception {

        final HttpResponse<byte[]> response = exchange(

            SITE_PORT,
            ApplicationProperties.HOMEPAGE_PATH,
            HttpMethod.OPTIONS,
            Map.of("Origin", "http://" + HOST + ":" + SITE_PORT)
        );

        assertEquals(HttpStatus.NO_CONTENT.getCode(), response.statusCode());

        checkDefaultHeaders(response);
        assertEquals("true", response.headers().firstValue("Access-Control-Allow-Credentials").orElse(null));
        assertEquals(Long.toString(Duration.ofDays(1).toSeconds()), response.headers().firstValue("Access-Control-Max-Age").orElse(null));
        assertEquals("Origin", response.headers().firstValue("Vary").orElse(null));
        assertEquals("http://" + HOST + ":" + SITE_PORT, response.headers().firstValue("Access-Control-Allow-Origin").orElse(null));

        assertEquals(

            Arrays.stream(HttpMethod.values()).map(HttpMethod::name).collect(Collectors.joining(", ")),
            response.headers().firstValue("Access-Control-Allow-Methods").orElse(null)
        );
    }

    ///.
    static Stream<Arguments> sitePaths() {

        return Application.exposeResourceMappingsForTests()

            .getPublicResourcesMappings()
            .get(HOST + ":" + SITE_PORT)
            .entrySet()
            .stream()
            .map(entry -> Arguments.of(entry.getKey(), entry.getValue().isAttachment()))
        ;
    }

    ///
}
