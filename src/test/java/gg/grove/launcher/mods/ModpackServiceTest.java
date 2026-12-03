package gg.grove.launcher.mods;

import com.fasterxml.jackson.databind.ObjectMapper;
import gg.grove.launcher.core.AppPaths;
import gg.grove.launcher.core.Downloader;
import gg.grove.launcher.core.Json;
import gg.grove.launcher.core.LauncherException;
import gg.grove.launcher.core.ProgressListener;
import gg.grove.launcher.game.instance.Instance;
import gg.grove.launcher.game.instance.LoaderType;
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry;
import org.apache.commons.compress.archivers.zip.ZipArchiveOutputStream;
import org.apache.commons.compress.archivers.zip.ZipFile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.InputStream;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ModpackServiceTest {

    @TempDir
    Path tempDir;

    private final ExecutorService io = Executors.newVirtualThreadPerTaskExecutor();

    @AfterEach
    void shutdown() {
        io.shutdownNow();
    }

    @Test
    void readsTheIndexAndMapsDependenciesToALoader() throws IOException {
        Path archive = tempDir.resolve("pack.mrpack");
        writeArchive(archive, List.of(
                entry("modrinth.index.json", index(Map.of(
                        "minecraft", "1.20.1",
                        "fabric-loader", "0.15.11"
                ), List.of(
                        file("mods/sodium.jar", "required"),
                        file("mods/server-only.jar", "unsupported")
                ))),
                entry("overrides/config/grove.txt", "hello"),
                entry("client-overrides/options.txt", "fov:90")
        ));

        ModpackService.Pack pack = service().read(archive);

        assertThat(pack.name()).isEqualTo("Уютная сборка");
        assertThat(pack.version()).isEqualTo("1.2.0");
        assertThat(pack.gameVersion()).isEqualTo("1.20.1");
        assertThat(pack.loader()).isEqualTo(LoaderType.FABRIC);
        assertThat(pack.loaderVersion()).isEqualTo("0.15.11");
        assertThat(pack.files()).hasSize(2);
        assertThat(pack.files().get(0).path()).isEqualTo("mods/sodium.jar");
        assertThat(pack.files().get(0).client()).isTrue();
        assertThat(pack.files().get(1).client()).isFalse();
    }

    @Test
    void rejectsFilesThatEscapeTheInstanceFolder() throws IOException {
        Path archive = tempDir.resolve("bad.mrpack");
        writeArchive(archive, List.of(
                entry("modrinth.index.json", index(Map.of("minecraft", "1.20.1"), List.of(
                        file("../escape.jar", "required")
                )))
        ));

        assertThatThrownBy(() -> service().read(archive))
                .isInstanceOf(LauncherException.class)
                .hasMessageContaining("небезопасный путь");
    }

    @Test
    void rejectsOverridesThatEscapeTheInstanceFolder() throws IOException {
        Path archive = tempDir.resolve("bad-overrides.mrpack");
        writeArchive(archive, List.of(
                entry("modrinth.index.json", index(Map.of("minecraft", "1.20.1"), List.of())),
                entry("overrides/../escape.txt", "nope")
        ));
        ModpackService.Pack pack = service().read(archive);

        assertThatThrownBy(() -> service().install(instance(), pack, archive, ProgressListener.NONE))
                .isInstanceOf(LauncherException.class)
                .hasMessageContaining("небезопасный путь");
        assertThat(tempDir.resolve("instances").resolve("test").resolve("escape.txt")).doesNotExist();
    }

    @Test
    void extractsOverridesAndClientOverrides() throws IOException {
        Path archive = tempDir.resolve("overrides.mrpack");
        writeArchive(archive, List.of(
                entry("modrinth.index.json", index(Map.of("minecraft", "1.20.1"), List.of())),
                entry("overrides/config/grove.txt", "hello"),
                entry("client-overrides/options.txt", "fov:90")
        ));
        ModpackService service = service();
        ModpackService.Pack pack = service.read(archive);

        ModpackService.InstallResult result = service.install(instance(), pack, archive, ProgressListener.NONE);

        Path game = tempDir.resolve("instances").resolve("test").resolve("game");
        assertThat(result.overridden()).isEqualTo(2);
        assertThat(Files.readString(game.resolve("config/grove.txt"))).isEqualTo("hello");
        assertThat(Files.readString(game.resolve("options.txt"))).isEqualTo("fov:90");
    }

    @Test
    void exportsTheInstanceAsOverridesAndKeepsPlayerDataOut() throws IOException {
        Path game = tempDir.resolve("instances").resolve("test").resolve("game");
        Files.createDirectories(game.resolve("mods"));
        Files.createDirectories(game.resolve("logs"));
        Files.createDirectories(game.resolve("saves").resolve("world"));
        Files.writeString(game.resolve("mods/sodium.jar"), "jar");
        Files.writeString(game.resolve("options.txt"), "fov:90");
        Files.writeString(game.resolve("logs/latest.log"), "noise");
        Files.writeString(game.resolve("saves/world/level.dat"), "world");
        Files.writeString(game.resolve("usercache.json"), "{}");
        Path target = tempDir.resolve("exported.mrpack");

        service().export(instance(), target);

        assertThat(target).exists();
        try (ZipFile zip = ZipFile.builder().setPath(target).get()) {
            List<String> names = new ArrayList<>();
            zip.getEntries().asIterator().forEachRemaining(entry -> names.add(entry.getName()));
            assertThat(names).contains("modrinth.index.json", "overrides/mods/sodium.jar", "overrides/options.txt");
            assertThat(names).noneMatch(name -> name.contains("latest.log"));
            assertThat(names).noneMatch(name -> name.contains("level.dat"));
            assertThat(names).noneMatch(name -> name.contains("usercache.json"));

            String index = read(zip, "modrinth.index.json");
            assertThat(index).contains("\"minecraft\" : \"1.20.1\"");
            assertThat(index).contains("\"fabric-loader\" : \"0.15.11\"");
            assertThat(index).contains("\"name\" : \"Тестовая сборка\"");
        }
    }

    private ModpackService service() {
        return new ModpackService(
                new AppPaths(tempDir),
                new Downloader(HttpClient.newHttpClient(), io, "GroveTest"),
                Json.mapper()
        );
    }

    private Instance instance() {
        return new Instance(
                "test",
                "Тестовая сборка",
                "1.20.1",
                LoaderType.FABRIC,
                "0.15.11",
                "fabric-loader-0.15.11-1.20.1",
                4096,
                null,
                List.of(),
                1280,
                720,
                false,
                false,
                null,
                null
        );
    }

    private static Map<String, Object> file(String path, String client) {
        Map<String, Object> file = new LinkedHashMap<>();
        file.put("path", path);
        file.put("hashes", Map.of("sha1", "a".repeat(40), "sha512", "b".repeat(128)));
        file.put("downloads", List.of("https://example.com/" + path.substring(path.lastIndexOf('/') + 1)));
        file.put("fileSize", 42);
        file.put("env", Map.of("client", client));
        return file;
    }

    private static byte[] index(Map<String, String> dependencies, List<Map<String, Object>> files) {
        try {
            Map<String, Object> index = new LinkedHashMap<>();
            index.put("formatVersion", 1);
            index.put("game", "minecraft");
            index.put("versionId", "1.2.0");
            index.put("name", "Уютная сборка");
            index.put("summary", "Тест");
            index.put("files", files);
            index.put("dependencies", dependencies);
            return Json.mapper().writerWithDefaultPrettyPrinter().writeValueAsBytes(index);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static ZipEntry entry(String name, String text) {
        return new ZipEntry(name, text.getBytes(StandardCharsets.UTF_8));
    }

    private static ZipEntry entry(String name, byte[] bytes) {
        return new ZipEntry(name, bytes);
    }

    private static void writeArchive(Path target, List<ZipEntry> entries) throws IOException {
        try (ZipArchiveOutputStream zip = new ZipArchiveOutputStream(target)) {
            zip.setEncoding("UTF-8");
            for (ZipEntry file : entries) {
                ZipArchiveEntry entry = new ZipArchiveEntry(file.name());
                zip.putArchiveEntry(entry);
                zip.write(file.bytes());
                zip.closeArchiveEntry();
            }
        }
    }

    private static String read(ZipFile zip, String name) throws IOException {
        ZipArchiveEntry entry = zip.getEntry(name);
        try (InputStream input = zip.getInputStream(entry)) {
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private record ZipEntry(String name, byte[] bytes) {
    }
}
