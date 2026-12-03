package gg.grove.launcher.game.launch;

import gg.grove.launcher.auth.AccountType;
import gg.grove.launcher.auth.MinecraftSession;
import gg.grove.launcher.core.AppPaths;
import gg.grove.launcher.core.Downloader;
import gg.grove.launcher.core.HttpJson;
import gg.grove.launcher.core.Json;
import gg.grove.launcher.core.ProgressListener;
import gg.grove.launcher.game.instance.Instance;
import gg.grove.launcher.game.instance.LoaderType;
import gg.grove.launcher.game.java.JavaRuntime;
import gg.grove.launcher.game.version.PreparedVersion;
import gg.grove.launcher.game.version.VersionMeta;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.net.http.HttpClient;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executors;

import static org.assertj.core.api.Assertions.assertThat;

class GameLauncherTest {

    @Test
    void readsTheDownloadUrlFromTheLatestMetadata() {
        String metadata = """
                {
                  "build_number": 56,
                  "version": "1.2.8",
                  "download_url": "https://authlib-injector.yushi.moe/artifact/56/authlib-injector-1.2.8.jar"
                }
                """;

        assertThat(GameLauncher.authlibUri(metadata).toString())
                .isEqualTo("https://authlib-injector.yushi.moe/artifact/56/authlib-injector-1.2.8.jar");
    }

    @Test
    void fallsBackToThePinnedBuildForBrokenMetadata() {
        assertThat(GameLauncher.authlibUri("not json").toString())
                .isEqualTo("https://authlib-injector.yushi.moe/artifact/56/authlib-injector-1.2.8.jar");
        assertThat(GameLauncher.authlibUri("{}").toString())
                .isEqualTo("https://authlib-injector.yushi.moe/artifact/56/authlib-injector-1.2.8.jar");
    }

    @Test
    void rejectsAnUntrustedDownloadUrl() {
        String metadata = """
                {"download_url": "https://example.com/authlib-injector.jar"}
                """;

        assertThat(GameLauncher.authlibUri(metadata).toString())
                .isEqualTo("https://authlib-injector.yushi.moe/artifact/56/authlib-injector-1.2.8.jar");
    }

    @Test
    void launchesWithoutTheAgentWhenAuthlibIsUnavailable(@TempDir Path temp) {
        GameLauncher launcher = new GameLauncher(new AppPaths(temp), null, Json.mapper(), null);
        Instance instance = new Instance("test", "Test", "1.21.1", LoaderType.VANILLA, "",
                "1.21.1", 4096, "", List.of(), 1280, 720, false, false, Instant.now(), null);
        MinecraftSession session = new MinecraftSession(AccountType.ELY_BY, UUID.randomUUID(),
                "yapesdalis", "token", "refresh", "client", Instant.now().plusSeconds(3600),
                "https://authserver.ely.by/api/authlib-injector", null, null, "classic", null);
        VersionMeta meta = new VersionMeta("1.21.1", "release", "net.minecraft.client.main.Main",
                "1.21", null, null, null, List.of(), null,
                "--username ${auth_player_name} --version ${version_name} --gameDir ${game_directory}"
                        + " --assetsDir ${assets_root} --assetIndex ${assets_index_name}"
                        + " --uuid ${auth_uuid} --accessToken ${auth_access_token}",
                null, null, null, null);
        PreparedVersion prepared = new PreparedVersion(meta, temp.resolve("client.jar"),
                temp.resolve("libraries"), temp.resolve("assets"), "1.21", null,
                List.of(), List.of(), temp.resolve("game-assets"));
        JavaRuntime java = new JavaRuntime(temp.resolve("java.exe"), temp, "21", 21, "Test", false);

        List<String> command = launcher.command(instance, session, prepared, java,
                temp.resolve("game"), temp.resolve("natives"), null);

        assertThat(command).noneMatch(argument -> argument.startsWith("-javaagent:"));
    }

    @Test
    void addsTheAgentWhenAuthlibIsAvailable(@TempDir Path temp) {
        GameLauncher launcher = new GameLauncher(new AppPaths(temp), null, Json.mapper(), null);
        Instance instance = new Instance("test", "Test", "1.21.1", LoaderType.VANILLA, "",
                "1.21.1", 4096, "", List.of(), 1280, 720, false, false, Instant.now(), null);
        MinecraftSession session = new MinecraftSession(AccountType.ELY_BY, UUID.randomUUID(),
                "yapesdalis", "token", "refresh", "client", Instant.now().plusSeconds(3600),
                "https://authserver.ely.by/api/authlib-injector", null, null, "classic", null);
        VersionMeta meta = new VersionMeta("1.21.1", "release", "net.minecraft.client.main.Main",
                "1.21", null, null, null, List.of(), null,
                "--username ${auth_player_name} --version ${version_name} --gameDir ${game_directory}"
                        + " --assetsDir ${assets_root} --assetIndex ${assets_index_name}"
                        + " --uuid ${auth_uuid} --accessToken ${auth_access_token}",
                null, null, null, null);
        PreparedVersion prepared = new PreparedVersion(meta, temp.resolve("client.jar"),
                temp.resolve("libraries"), temp.resolve("assets"), "1.21", null,
                List.of(), List.of(), temp.resolve("game-assets"));
        JavaRuntime java = new JavaRuntime(temp.resolve("java.exe"), temp, "21", 21, "Test", false);
        Path agent = temp.resolve("authlib-injector.jar");

        List<String> command = launcher.command(instance, session, prepared, java,
                temp.resolve("game"), temp.resolve("natives"), agent);

        assertThat(command).contains("-javaagent:" + agent + "=" + session.authServer());
    }

    @Test
    void returnsNullInsteadOfFailingWhenTheCacheCannotBePrepared(@TempDir Path temp) throws Exception {
        Files.writeString(temp.resolve("cache"), "not a directory");
        AppPaths paths = new AppPaths(temp);
        HttpClient client = HttpClient.newHttpClient();
        var io = Executors.newVirtualThreadPerTaskExecutor();
        try {
            GameLauncher launcher = new GameLauncher(
                    paths,
                    new Downloader(client, io, "GroveTest"),
                    Json.mapper(),
                    new HttpJson(client, Json.mapper(), "GroveTest")
            );

            assertThat(launcher.ensureAuthlibInjector(ProgressListener.NONE)).isNull();
        } finally {
            io.shutdownNow();
        }
    }
}
