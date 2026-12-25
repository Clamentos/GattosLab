package io.github.clamentos.gattoslab;

///
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;

///..
import io.github.clamentos.gattoslab.configuration.ApplicationProperties;
import io.github.clamentos.gattoslab.server.http.handling.components.HttpStatus;
import io.github.clamentos.gattoslab.utils.GenericUtils;

///..
import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

///..
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

///
class ConnectionLimitTests extends ApplicationTests {

    ///
    final List<Socket> clients = new ArrayList<>();
    final Random random = new Random();

    ///
    @AfterEach
    void afterEach() {

        GenericUtils.silentSleep(2000);
        final Iterator<Socket> iterator = this.clients.iterator();

        while(iterator.hasNext()) {

            final Socket client = iterator.next();

            assertDoesNotThrow(() -> {

                if(!client.isClosed()) {

                    client.shutdownOutput();

                    InputStream in = client.getInputStream();
                    while(in.read() != -1) { /* ignore */ }

                    client.close();
                    iterator.remove();
                }
            });
        }

        GenericUtils.silentSleep(2000);
    }

    ///
    @Test
    void perIpConnectionLimitTrips() throws Exception {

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

        this.tipOver();
    }

    ///..
    @Test
    void globalConnectionLimitTrips() throws Exception {

        for(int i = 0; i < ApplicationProperties.MAX_CLIENT_SOCKETS; i += 64) {

            for(int j = 0; j < 64; j++) {

                final Socket socket = this.createAndBindToRandom();

                socket.connect(new InetSocketAddress(HOST, SITE_PORT), TIMEOUT_MS);
                socket.getOutputStream().write(("GET /index.html HTTP/1.1\r\n" + TEST_HEADERS).getBytes());
                socket.getOutputStream().flush();

                final byte[] response = readFullResponse(socket.getInputStream());
                final int status = extractStatusCode(response);

                assertEquals(HttpStatus.OK.getCode(), status);
            }
        }

        this.tipOver();
    }

    ///.
    private void tipOver() throws Exception {

        try(final Socket illegal = new Socket()) {

            illegal.connect(new InetSocketAddress(HOST, SITE_PORT), TIMEOUT_MS);
            GenericUtils.silentSleep(250);
            assertEquals(-1, illegal.getInputStream().read());
        }
    }

    ///..
    private Socket createAndBindToRandom() throws IOException {

        final Socket socket = new Socket();
        clients.add(socket);

        IOException failure = null;
        int attempts = 100;

        while(attempts > 0) {

            try {

                final int a = random.nextInt(2, 254);
                final int b = random.nextInt(2, 254);
                final int c = random.nextInt(2, 254);

                socket.bind(new InetSocketAddress("127." + a + "." + b + "." + c, 8099));
                return socket;
            }

            catch(final IOException exc) {

                failure = exc;
            }

            attempts--;
        }

        throw failure;
    }

    ///
}
