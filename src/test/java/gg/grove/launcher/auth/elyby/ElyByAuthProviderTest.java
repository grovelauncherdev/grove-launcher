package gg.grove.launcher.auth.elyby;

import gg.grove.launcher.auth.MinecraftSession;
import gg.grove.launcher.core.HttpJson;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

class ElyByAuthProviderTest {

    private MockWebServer server;

    @BeforeEach
    void startServer() throws Exception {
        server = new MockWebServer();
        server.start();
    }

    @AfterEach
    void stopServer() throws Exception {
        server.shutdown();
    }

    @Test
    void readsTheProfileAndTexturesFromTheAuthserver() throws Exception {
        String textures = Base64.getEncoder().encodeToString("""
                {
                  "textures": {
                    "SKIN": {"url": "http://ely.by/storage/skin.png", "metadata": {"model": "slim"}},
                    "CAPE": {"url": "http://ely.by/storage/cape.png"}
                  }
                }
                """.getBytes(StandardCharsets.UTF_8));

        server.enqueue(json("""
                {
                  "accessToken": "ely-access",
                  "clientToken": "client-1",
                  "selectedProfile": {
                    "id": "069a79f444e94726a5befca90e38aaf5",
                    "name": "ElyUser",
                    "properties": [
                      {"name": "textures", "value": "%s"}
                    ]
                  }
                }
                """.formatted(textures)));

        char[] password = "secret".toCharArray();
        try (ExecutorService io = Executors.newVirtualThreadPerTaskExecutor()) {
            ElyByAuthProvider provider = new ElyByAuthProvider(
                    HttpJson.create("GroveTest/1.0"),
                    server.url("/auth/").uri(),
                    server.url("/authlib").uri(),
                    io
            );

            MinecraftSession session = provider.authenticate("user@example.com", password)
                    .get(5, TimeUnit.SECONDS);

            assertThat(session.username()).isEqualTo("ElyUser");
            assertThat(session.uuid().toString()).isEqualTo("069a79f4-44e9-4726-a5be-fca90e38aaf5");
            assertThat(session.accessToken()).isEqualTo("ely-access");
            assertThat(session.clientToken()).isEqualTo("client-1");
            assertThat(session.skinUrl()).isEqualTo("https://ely.by/storage/skin.png");
            assertThat(session.capeUrl()).isEqualTo("https://ely.by/storage/cape.png");
            assertThat(session.skinModel()).isEqualTo("slim");
            assertThat(session.authServer()).isEqualTo(server.url("/authlib").toString());
            assertThat(password).containsOnly('\0');
        }
    }

    @Test
    void refreshKeepsTheProfileWhenTheServerDoesNotRepeatIt() throws Exception {
        server.enqueue(json("""
                {
                  "accessToken": "new-access",
                  "clientToken": "client-1"
                }
                """));

        try (ExecutorService io = Executors.newVirtualThreadPerTaskExecutor()) {
            ElyByAuthProvider provider = new ElyByAuthProvider(
                    HttpJson.create("GroveTest/1.0"),
                    server.url("/auth/").uri(),
                    server.url("/authlib").uri(),
                    io
            );
            MinecraftSession stored = new MinecraftSession(
                    gg.grove.launcher.auth.AccountType.ELY_BY,
                    java.util.UUID.randomUUID(),
                    "ElyUser",
                    "old-access",
                    null,
                    "client-1",
                    null,
                    server.url("/authlib").toString(),
                    "https://skinsystem.ely.by/skins/ElyUser.png",
                    null,
                    "classic",
                    null
            );

            MinecraftSession refreshed = provider.refresh(stored).get(5, TimeUnit.SECONDS);
            assertThat(refreshed.accessToken()).isEqualTo("new-access");
            assertThat(refreshed.username()).isEqualTo("ElyUser");
            assertThat(refreshed.skinUrl()).isEqualTo(stored.skinUrl());
            assertThat(refreshed.clientToken()).isEqualTo("client-1");
        }
    }

    private static MockResponse json(String body) {
        return new MockResponse()
                .addHeader("Content-Type", "application/json")
                .setBody(body);
    }
}
