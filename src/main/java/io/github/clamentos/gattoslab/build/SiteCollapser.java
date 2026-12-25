package io.github.clamentos.gattoslab.build;

///
import io.github.clamentos.gattoslab.configuration.ApplicationProperties;
import io.github.clamentos.gattoslab.datastructures.MutableString;
import io.github.clamentos.gattoslab.utils.GenericUtils;

///..
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Base64;
import java.util.Base64.Encoder;
import java.util.Comparator;
import java.util.List;
import java.util.Map.Entry;
import java.util.stream.Stream;

///..
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

///
@SuppressWarnings("squid:S106")

///
public class SiteCollapser {

    ///
    private static final Path INTERMEDIATE = Path.of("./merged_site");
    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS");

    ///
    public static void main() throws IOException, InterruptedException {

        final ApplicationProperties applicationProperties = new ApplicationProperties(true);
        minifyFrontend(applicationProperties);
    }

    ///.
    private static void minifyFrontend(final ApplicationProperties applicationProperties) throws IOException, InterruptedException {

        int exitCode = 0;
        simpleLog("SiteCollapser BEGIN");

        for(final Entry<Path, Path> mapping : applicationProperties.getBuildResourceMappings().entrySet()) {

            exitCode = collapse(mapping.getKey(), mapping.getValue());
            if(exitCode != 0) System.exit(1);
        }

        simpleLog("SiteCollapser END");
    }

    ///..
    private static int collapse(final Path source, final Path destination) throws IOException, InterruptedException {

        deleteDirectory(destination);
        deleteDirectory(INTERMEDIATE);

        try(final Stream<Path> stream = Files.walk(source)) {

            final Path[] paths = stream

                .filter(Files::isRegularFile)
                .toArray(Path[]::new)
            ;

            for(final Path path : paths) {

                processFile(path);
            }
        }

        final ProcessBuilder processBuilder = new ProcessBuilder(

            "/usr/bin/html-minifier-next",
            "--input-dir", INTERMEDIATE.toString(),
            "--output-dir", destination.toString(),
            "--config-file=./resources/minifier-config.json"
        );

        processBuilder.redirectErrorStream(true);

        final Process process = processBuilder.start();
        final String output = new String(process.getInputStream().readAllBytes());
        final int exitCode = process.waitFor();

        simpleLog("SiteCollapser :: html-minifier-next :: " + output);

        if(exitCode == 0) {

            try(final Stream<Path> stream = Files.walk(INTERMEDIATE)) {

                final Path[] paths = stream.filter(Files::isRegularFile).toArray(Path[]::new);

                for(final Path path : paths) {

                    finalPass(path, destination);
                }
            }

            deleteDirectory(INTERMEDIATE);
        }

        return exitCode;
    }

    ///..
    private static void processFile(final Path path) throws IOException {

        final byte[] data = Files.readAllBytes(path);

        if(hasExtension(path, ".html")) placeFile(path, modifyHtml(path, data));
        else if(!hasExtension(path, ".css") && !hasExtension(path, ".js") && !hasExtension(path, ".svg")) placeFile(path, data);
    }

    ///..
    private static void finalPass(final Path path, final Path destination) throws IOException {

        if(!hasExtension(path, ".html")) {

            final Path destinationPath = Path.of(destination.toString(), path.subpath(2, path.getNameCount()).toString());

            Files.createDirectories(destinationPath.getParent());
            Files.copy(path, destinationPath);
        }
    }

    ///..
    private static byte[] modifyHtml(final Path htmlPath, final byte[] data) throws IOException {

        final Document html = Jsoup.parse(new String(data));
        html.outputSettings().prettyPrint(false);

        concatenateCss(html, htmlPath);
        concatenateSvg(html, htmlPath);
        concatenateJs(html, htmlPath);

        return html.toString().getBytes(StandardCharsets.ISO_8859_1);
    }

    ///..
    private static void placeFile(final Path sourcePath, final byte[] content) throws IOException {

        final Path destinationPath = Path.of(INTERMEDIATE.toString(), sourcePath.subpath(5, sourcePath.getNameCount()).toString());

        Files.createDirectories(destinationPath.getParent());
        Files.createFile(destinationPath);

        try(final FileOutputStream os = new FileOutputStream(destinationPath.toFile())) {

            os.write(content);
        }
    }

    ///..
    private static Path getPath(final Path hook, final String path) {

        String temp = path;
        Path result = hook;

        while(temp.startsWith("../")) {

            temp = temp.substring(3);
            result = result.getParent();
        }

        return Path.of(result.resolve(temp).toString());
    }

    ///..
    private static void concatenateCss(final Document html, final Path htmlPath) throws IOException {

        final MutableString sb = new MutableString(16);

        for(final Element stylesheetElem : html.getElementsByAttributeValue("rel", "stylesheet")) {

            final String cssRef = stylesheetElem.attr("href");

            sb.append(new String(Files.readAllBytes(getPath(htmlPath.getParent(), cssRef))));
            stylesheetElem.remove();
        }

        final Element styleTag = html.createElement("style");
        final Element htmlHead = html.head();

        styleTag.text(sb.toString());
        htmlHead.appendChild(styleTag);
    }

    ///..
    private static void concatenateSvg(final Document html, final Path htmlPath) throws IOException {

        final List<Element> imgs = html.getElementsByTag("img").stream().filter(e -> e.attribute("src").getValue().endsWith(".svg")).toList();
        final Encoder encoder = Base64.getEncoder();

        for(final Element img : imgs) {

            final byte[] svgB64 = Files.readAllBytes(getPath(htmlPath.getParent(), img.attr("src")));
            img.attr("src", "data:image/svg+xml;utf8;base64, " + new String(encoder.encode(svgB64)));
        }
    }

    ///..
    private static void concatenateJs(final Document html, final Path htmlPath) throws IOException {

        final List<Element> scripts = html.getElementsByTag("script").stream().toList();

        for(final Element script : scripts) {

            final String jsRef = script.attr("src");

            if(jsRef != null && !jsRef.isEmpty()) {

                final String jsSource = new String(Files.readAllBytes(getPath(htmlPath.getParent(), jsRef)));

                script.removeAttr("src");
                script.text(jsSource);
            }
        }
    }

    ///..
    private static boolean hasExtension(final Path path, final String extension) {

        final String pathString = path.toString();
        return pathString.endsWith(extension);
    }

    ///..
    private static void deleteDirectory(final Path root) throws IOException {

        try(final Stream<Path> stream = Files.walk(root)) {

            for(final Path path : stream.sorted(Comparator.reverseOrder()).toList()) {

                Files.delete(path);
            }
        }

        catch(final NoSuchFileException _) {

            System.out.println("SiteCollapser: Directory was already not present: " + root);
        }
    }

    ///..
    private static void simpleLog(final String message) {

        System.out.println(DATE_FORMATTER.format(LocalDateTime.now(GenericUtils.DEFAULT_ZONE_ID)) + ": " + message);
    }

    ///
}
