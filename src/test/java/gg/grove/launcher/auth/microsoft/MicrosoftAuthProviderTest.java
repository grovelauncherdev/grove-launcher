package gg.grove.launcher.auth.microsoft;

import gg.grove.launcher.auth.MinecraftSession;
import gg.grove.launcher.core.HttpJson;
import gg.grove.launcher.core.Sleeper;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

class MicrosoftAuthProviderTest {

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
    void walksFromDeviceCodeToMinecraftProfile() throws Exception {
        server.enqueue(json("""
                {
                  "device_code": "device-123",
                  "user_code": "ABCD-EFGH",
                  "verification_uri": "https://microsoft.com/link",
                  "expires_in": 900,
                  "interval": 1
                }
                """));
        server.enqueue(json("""
                {"error":"authorization_pending","error_description":"waiting"}
                """).setResponseCode(400));
        server.enqueue(json("""
                {
                  "token_type": "Bearer",
                  "expires_in": 3600,
                  "access_token": "ms-access",
                  "refresh_token": "ms-refresh"
                }
                """));
        server.enqueue(json("""
                {"Token":"xbl-token","DisplayClaims":{"xui":[{"uhs":"user-hash"}]}}
                """));
        server.enqueue(json("""
                {"Token":"xsts-token","DisplayClaims":{"xui":[{"uhs":"user-hash"}]}}
                """));
        server.enqueue(json("""
                {"access_token":"mc-access","expires_in":86400}
                """));
        server.enqueue(json("""
                {
                  "id": "069a79f444e94726a5befca90e38aaf5",
                  "name": "Notch",
                  "skins": [
                    {"id":"skin","state":"ACTIVE","url":"http://textures.minecraft.net/texture/abc","variant":"SLIM"}
                  ],
                  "capes": [
                    {"id":"cape","state":"ACTIVE","url":"http://textures.minecraft.net/texture/cape","alias":"Migrator"}
                  ]
                }
                """));

        try (ExecutorService io = Executors.newVirtualThreadPerTaskExecutor()) {
            MicrosoftAuthProvider provider = new MicrosoftAuthProvider(
                    HttpJson.create("GroveTest/1.0"),
                    "client-id",
                    endpoints(),
                    io,
                    Clock.systemUTC(),
                    Sleeper.none()
            );

            var code = provider.requestDeviceCode().get(5, TimeUnit.SECONDS);
            assertThat(code.userCode()).isEqualTo("ABCD-EFGH");

            MinecraftSession session = provider.awaitSignIn(code).get(5, TimeUnit.SECONDS);
            assertThat(session.type().name()).isEqualTo("MICROSOFT");
            assertThat(session.username()).isEqualTo("Notch");
            assertThat(session.uuid().toString()).isEqualTo("069a79f4-44e9-4726-a5be-fca90e38aaf5");
            assertThat(session.accessToken()).isEqualTo("mc-access");
            assertThat(session.refreshToken()).isEqualTo("ms-refresh");
            assertThat(session.skinUrl()).startsWith("https://textures.minecraft.net/");
            assertThat(session.capeUrl()).startsWith("https://textures.minecraft.net/");
            assertThat(session.skinModel()).isEqualTo("slim");
            assertThat(session.xuid()).isEqualTo("user-hash");
        }
    }

    @Test
    void productionPicksTheLegacyLiveFlowForTheClassicClientId() {
        MicrosoftEndpoints endpoints = MicrosoftEndpoints.production(MicrosoftEndpoints.LEGACY_CLIENT_ID);

        assertThat(endpoints.flow()).isEqualTo(MicrosoftEndpoints.Flow.LEGACY_LIVE);
        assertThat(endpoints.deviceCode().toString())
                .isEqualTo("https://login.live.com/oauth20_connect.srf");
        assertThat(endpoints.token().toString())
                .isEqualTo("https://login.live.com/oauth20_token.srf");
        assertThat(endpoints.scope()).isEqualTo(MicrosoftEndpoints.LEGACY_SCOPE);
        assertThat(endpoints.prefixRpsTicket()).isFalse();
    }

    @Test
    void productionPicksTheV2FlowForACustomClientId() {
        MicrosoftEndpoints endpoints = MicrosoftEndpoints.production("11111111-2222-3333-4444-555555555555");

        assertThat(endpoints.flow()).isEqualTo(MicrosoftEndpoints.Flow.MODERN_V2);
        assertThat(endpoints.deviceCode().toString())
                .isEqualTo("https://login.microsoftonline.com/consumers/oauth2/v2.0/devicecode");
        assertThat(endpoints.scope()).isEqualTo(MicrosoftEndpoints.MODERN_SCOPE);
        assertThat(endpoints.prefixRpsTicket()).isTrue();
    }

    @Test
    void legacyFlowAsksForADeviceCodeAndKeepsTheRpsTicketRaw() throws Exception {
        server.enqueue(json("""
                {
                  "device_code": "device-123",
                  "user_code": "ABCD-EFGH",
                  "verification_uri": "https://www.microsoft.com/link",
                  "expires_in": 900,
                  "interval": 1
                }
                """));
        server.enqueue(json("""
                {
                  "token_type": "Bearer",
                  "expires_in": 3600,
                  "access_token": "ms-access",
                  "refresh_token": "ms-refresh"
                }
                """));
        server.enqueue(json("""
                {"Token":"xbl-token","DisplayClaims":{"xui":[{"uhs":"user-hash"}]}}
                """));
        server.enqueue(json("""
                {"Token":"xsts-token","DisplayClaims":{"xui":[{"uhs":"user-hash"}]}}
                """));
        server.enqueue(json("""
                {"access_token":"mc-access","expires_in":86400}
                """));
        server.enqueue(json("""
                {"id":"069a79f444e94726a5befca90e38aaf5","name":"Notch"}
                """));

        try (ExecutorService io = Executors.newVirtualThreadPerTaskExecutor()) {
            MicrosoftAuthProvider provider = new MicrosoftAuthProvider(
                    HttpJson.create("GroveTest/1.0"),
                    "client-id",
                    endpoints(MicrosoftEndpoints.Flow.LEGACY_LIVE),
                    io,
                    Clock.systemUTC(),
                    Sleeper.none()
            );

            var code = provider.requestDeviceCode().get(5, TimeUnit.SECONDS);
            provider.awaitSignIn(code).get(5, TimeUnit.SECONDS);
        }

        RecordedRequest device = server.takeRequest(5, TimeUnit.SECONDS);
        assertThat(device).isNotNull();
        assertThat(device.getBody().readUtf8())
                .contains("response_type=device_code")
                .contains("MBI_SSL");

        RecordedRequest token = server.takeRequest(5, TimeUnit.SECONDS);
        assertThat(token).isNotNull();
        assertThat(token.getBody().readUtf8())
                .contains("device_code=device-123");

        RecordedRequest xbox = server.takeRequest(5, TimeUnit.SECONDS);
        assertThat(xbox).isNotNull();
        assertThat(xbox.getBody().readUtf8())
                .contains("\"RpsTicket\":\"ms-access\"")
                .doesNotContain("d=ms-access");
    }

    @Test
    void turnsAMissingGameIntoAReadableMessage() throws Exception {
        server.enqueue(json("""
                {
                  "token_type": "Bearer",
                  "expires_in": 3600,
                  "access_token": "ms-access",
                  "refresh_token": "ms-refresh"
                }
                """));
        server.enqueue(json("""
                {"Token":"xbl-token","DisplayClaims":{"xui":[{"uhs":"user-hash"}]}}
                """));
        server.enqueue(json("""
                {"Token":"xsts-token","DisplayClaims":{"xui":[{"uhs":"user-hash"}]}}
                """));
        server.enqueue(json("""
                {"access_token":"mc-access","expires_in":86400}
                """));
        server.enqueue(json("""
                {"error":"NOT_FOUND"}
                """).setResponseCode(404));

        try (ExecutorService io = Executors.newVirtualThreadPerTaskExecutor()) {
            MicrosoftAuthProvider provider = new MicrosoftAuthProvider(
                    HttpJson.create("GroveTest/1.0"),
                    "client-id",
                    endpoints(),
                    io,
                    Clock.systemUTC(),
                    Sleeper.none()
            );
            MinecraftSession stored = new MinecraftSession(
                    gg.grove.launcher.auth.AccountType.MICROSOFT,
                    java.util.UUID.randomUUID(),
                    "Notch",
                    "mc-access",
                    "ms-refresh",
                    null,
                    java.time.Instant.now().plusSeconds(3600),
                    null,
                    null,
                    null,
                    "classic",
                    null
            );

            Throwable error = org.assertj.core.api.Assertions.catchThrowable(
                    () -> provider.refresh(stored).get(5, TimeUnit.SECONDS)
            );

            org.assertj.core.api.Assertions.assertThat(error)
                    .hasRootCauseInstanceOf(gg.grove.launcher.auth.AuthException.class);
            Throwable root = error;
            while (root.getCause() != null) {
                root = root.getCause();
            }
            gg.grove.launcher.auth.AuthException auth = (gg.grove.launcher.auth.AuthException) root;
            assertThat(auth.code()).isEqualTo("no_minecraft");
            assertThat(auth.userMessage()).contains("Minecraft");
        }
    }

    private MicrosoftEndpoints endpoints() {
        return endpoints(MicrosoftEndpoints.Flow.MODERN_V2);
    }

    private MicrosoftEndpoints endpoints(MicrosoftEndpoints.Flow flow) {
        return new MicrosoftEndpoints(
                server.url("/devicecode").uri(),
                server.url("/token").uri(),
                server.url("/xbl").uri(),
                server.url("/xsts").uri(),
                server.url("/mc/login").uri(),
                server.url("/mc/profile").uri(),
                flow
        );
    }

    private static MockResponse json(String body) {
        return new MockResponse()
                .addHeader("Content-Type", "application/json")
                .setBody(body);
    }
}
