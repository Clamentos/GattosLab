package io.github.clamentos.gattoslab.server.http.exchange.components;

///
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
public enum MimeType {

    ///
    CSS("text/css"),
    HTML("text/html"),
    JS("text/javascript"),
    JSON("text/json"),
    TXT("text/plain"),
    XML("text/xml"),

    ///..
    APNG("image/apng"),
    AVIF("image/avif"),
    GIF("image/gif"),
    ICO("image/x-icon"),
    JPEG("image/jpeg"),
    JPG("image/jpg"),
    PNG("image/png"),
    SVG("image/svg+xml"),
    WEBP("image/webp"),

    ///..
    AVI("video/x-msvideo"),
    MKV("video/x-matroska"),
    MOV("video/quicktime"),
    MP4("video/mp4"),
    MPG("video/mpeg"),
    WEBM("video/webm"),

    ///..
    AAC("audio/aac"),
    FLAC("audio/flac"),
    MIDI("audio/midi"),
    MP3("audio/mpeg"),
    OPUS("audio/opus"),
    WAV("audio/wav");

    ///.
    private static final Map<String, MimeType> MAPPINGS = Arrays.stream(MimeType.values()).collect(Collectors.toMap(

        MimeType::name,
        Function.identity()
    ));

    ///.
    private final String responseValue;

    ///
    public static MimeType decode(final String fileExtension) {

        return MAPPINGS.get(fileExtension.toUpperCase(Locale.US));
    }

    ///
}
