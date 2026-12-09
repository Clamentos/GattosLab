package io.github.clamentos.gattoslab;

///
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;

///..
import io.github.clamentos.gattoslab.configuration.ApplicationProperties;
import io.github.clamentos.gattoslab.server.http.handling.components.HttpStatus;
import io.github.clamentos.gattoslab.utils.GenericUtils;

///..
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.ArrayList;
import java.util.List;

///..
import org.junit.jupiter.api.Test;

///
class ConnectionLimitTests extends ApplicationTests {

    ///
    @Test
    void perIpConnectionLimitTrips() throws Exception {

        final List<Socket> clients = new ArrayList<>();

        for(int i = 0; i < ApplicationProperties.MAX_SOCKETS_PER_CLIENT_IP; i++) {

            final Socket socket = new Socket();
            clients.add(socket);

            socket.connect(new InetSocketAddress(HOST, SITE_PORT), TIMEOUT_MS);
            socket.getOutputStream().write(("GET /index.html HTTP/1.1\r\n" + TEST_HEADERS).getBytes());
            socket.getOutputStream().flush();

            final byte[] response = readFullResponse(socket.getInputStream());
            final int status = extractStatusCode(response);

            assertEquals(HttpStatus.OK.getCode(), status);
        }

        try(final Socket illegal = new Socket()) {

            illegal.connect(new InetSocketAddress(HOST, SITE_PORT), TIMEOUT_MS);
            GenericUtils.silentSleep(250);
            assertEquals(-1, illegal.getInputStream().read());
        }

        for(final Socket client : clients) {

            assertDoesNotThrow(client::close);
        }

        checkResponsive();
    }

    ///
}
