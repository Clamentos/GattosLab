package io.github.clamentos.gattoslab.server.http.handling.components;

///
import io.github.clamentos.gattoslab.configuration.ApplicationProperties;
import io.github.clamentos.gattoslab.configuration.components.HttpProxy;
import io.github.clamentos.gattoslab.datastructures.StreamWriter;
import io.github.clamentos.gattoslab.exceptions.HandlingException;
import io.github.clamentos.gattoslab.server.components.SocketReader;
import io.github.clamentos.gattoslab.server.components.connection.ProxyConnection;
import io.github.clamentos.gattoslab.server.http.handling.components.resources.Resource;
import io.github.clamentos.gattoslab.utils.GenericUtils;

///..
import java.io.IOException;
import java.net.InetAddress;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.EnumMap;
import java.util.Map;
import java.util.Map.Entry;

///..
import lombok.Getter;
import lombok.Setter;

///
@Getter

///
public final class HttpExchange {

    ///
    private final long startTime;

    ///..
    private final InetAddress clientRemoteAddress;
    private final HttpMethod method;
    private final String uri;

    ///..
    private final Map<HttpHeader, String> requestHeaders;
    private final Map<HttpHeader, String> responseHeaders;

    ///..
    private final SocketReader reader;
    private final StreamWriter writer;

    ///..
    @Setter
    private String domain;

    @Setter
    private HttpProxy proxy;

    @Setter
    private ProxyConnection proxyConnection;

    @Setter
    private Resource resource;

    ///..
    private HttpStatus responseStatus;
    private long endTime;

    ///..
    @Setter
    private boolean isUriBad;

    @Setter
    private boolean isTracked;

    private boolean isResponseStarted;
    private boolean isHandled;
    private boolean doForceClose;

    ///
    public HttpExchange(

        final InetAddress clientRemoteAddress,
        final HttpMethod method,
        final String uri,
        final Map<HttpHeader, String> requestHeaders,
        final SocketReader reader,
        final StreamWriter writer
    ) {

        this.startTime = System.currentTimeMillis();

        this.clientRemoteAddress = clientRemoteAddress;
        this.method = method;
        this.uri = uri;

        this.requestHeaders = requestHeaders;
        this.responseHeaders = new EnumMap<>(HttpHeader.class);

        this.reader = reader;
        this.writer = writer;

        this.domain = null;
        this.proxy = null;
        this.resource = null;

        this.responseStatus = null;
        this.endTime = this.startTime;

        this.isUriBad = false;
        this.isTracked = false;
        this.isResponseStarted = false;
        this.isHandled = false;
        this.doForceClose = false;
    }

    ///
    public void respond(

        final HttpStatus status,
        final Map<HttpHeader, String> headersOverride,
        final MimeType mimeType,
        final String cspPolicy,
        final Object body

    ) throws IOException {

        this.responseHeaders.putAll(ApplicationProperties.EXTRA_HEADERS);

        if(mimeType != null) this.responseHeaders.put(HttpHeader.CONTENT_TYPE, mimeType.getResponseValue());
        if(cspPolicy != null) this.responseHeaders.put(HttpHeader.CONTENT_SECURITY_POLICY, cspPolicy);

        if(this.doForceClose) {

            this.responseHeaders.remove(HttpHeader.KEEP_ALIVE);
            this.responseHeaders.putAll(ApplicationProperties.CLOSE_CONNECTION_HEADER);
        }

        else {

            this.responseHeaders.putAll(ApplicationProperties.KEEP_ALIVE_HEADERS);
        }

        this.responseHeaders.putAll(headersOverride);

        if(body != null) {

            if(body instanceof final byte[] byteBody) {

                this.responseHeaders.put(HttpHeader.CONTENT_LENGTH, Integer.toString(byteBody.length));
            }

            else if(body instanceof ChunkedResponseBodyCallback) {

                this.responseHeaders.putAll(ApplicationProperties.TRANSFER_CHUNKED_HEADER);
            }
        }

        else {

            this.responseHeaders.putAll(ApplicationProperties.NO_LENGTH_HEADER);
        }

        this.endTime = System.currentTimeMillis();
        this.responseHeaders.put(HttpHeader.DATE, this.formatMillisToRfcDate(this.endTime));
        this.responseStatus = status;
        this.isResponseStarted = true;

        this.writer.write(status.getResponseValue());

        for(final Entry<HttpHeader, String> header : this.responseHeaders.entrySet()) {

            this.writer.write(header.getKey().getResponseValue());
            this.writer.write(header.getValue());
            this.writer.write(GenericUtils.getNewLineBytes());
        }

        this.writer.write(GenericUtils.getNewLineBytes());

        if(body != null) {

            if(body instanceof final byte[] byteBody) {

                this.writer.write(byteBody);
                this.writer.flush();
            }

            else if(body instanceof final ChunkedResponseBodyCallback bodyCallback) {

                this.writeChunkedBody(bodyCallback);
            }
        }

        else {

            this.writer.flush();
        }

        this.isHandled = true;
    }

    ///..
    public void respondForProxy(final CharSequence responseLine, final Map<HttpHeader, String> proxyResponseHeaders, final SocketReader proxyReader)
    throws HandlingException, IOException {

        this.responseStatus = HttpStatus.extractFromResponseLine(responseLine);

        if(this.doForceClose) {

            proxyResponseHeaders.remove(HttpHeader.KEEP_ALIVE);
            proxyResponseHeaders.putAll(ApplicationProperties.CLOSE_CONNECTION_HEADER);
        }

        else {

            proxyResponseHeaders.putAll(ApplicationProperties.KEEP_ALIVE_HEADERS);
        }

        this.isResponseStarted = true;
        this.endTime = System.currentTimeMillis();

        proxyResponseHeaders.put(HttpHeader.DATE, this.formatMillisToRfcDate(this.endTime));

        this.writer.write(responseLine);
        this.writer.write(GenericUtils.getNewLineBytes());

        for(final Entry<HttpHeader, String> proxyResponseHeader : proxyResponseHeaders.entrySet()) {

            final HttpHeader proxyResponseHeaderKey = proxyResponseHeader.getKey();
            final String proxyResponseHeaderValue = proxyResponseHeader.getValue();

            this.responseHeaders.put(proxyResponseHeaderKey, proxyResponseHeaderValue);

            this.writer.write(proxyResponseHeaderKey.getResponseValue());
            this.writer.write(proxyResponseHeaderValue);
            this.writer.write(GenericUtils.getNewLineBytes());
        }

        this.writer.write(GenericUtils.getNewLineBytes());
        final String transferEncoding = proxyResponseHeaders.get(HttpHeader.TRANSFER_ENCODING);

        if(transferEncoding != null && transferEncoding.contains("chunked")) {

            proxyReader.transferToChunked(this.writer);
        }

        else {

            final String contentLength = proxyResponseHeaders.get(HttpHeader.CONTENT_LENGTH);
            final int bodyLength = contentLength != null && !contentLength.isEmpty() ? Integer.parseInt(contentLength) : 0;

            proxyReader.transferTo(this.writer, bodyLength);
        }

        this.isHandled = true;
    }

    ///..
    public void flagForClose() {

        this.doForceClose = true;
    }

    ///.
    private String formatMillisToRfcDate(final long millis) {

        return DateTimeFormatter.RFC_1123_DATE_TIME.format(OffsetDateTime.ofInstant(

            Instant.ofEpochMilli(millis),
            GenericUtils.DEFAULT_ZONE_ID
        ));
    }

    ///..
    private void writeChunkedBody(final ChunkedResponseBodyCallback bodyCallback) throws IOException {

        this.writer.startChunked();

        try {

            bodyCallback.writeBody(this.writer);
        }

        catch(final IOException exc) {

            this.writer.endChunked();
            throw exc;
        }

        this.writer.endChunked();
    }

    ///
}
