package gg.grove.launcher.auth;

import gg.grove.launcher.auth.offline.OfflineAuthProvider;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OfflineAuthProviderTest {

    private final OfflineAuthProvider provider = new OfflineAuthProvider();

    @Test
    void buildsTheSameVersionThreeUuidAsMinecraft() {
        MinecraftSession session = provider.signIn("Notch");

        UUID expected = UUID.nameUUIDFromBytes("OfflinePlayer:Notch".getBytes(StandardCharsets.UTF_8));
        assertThat(session.uuid()).isEqualTo(expected);
        assertThat(session.uuid().version()).isEqualTo(3);
        assertThat(session.username()).isEqualTo("Notch");
        assertThat(session.type()).isEqualTo(AccountType.OFFLINE);
    }

    @Test
    void rejectsNamesThatMinecraftWouldReject() {
        assertThatThrownBy(() -> provider.signIn("ab"))
                .isInstanceOf(AuthException.class)
                .extracting(error -> ((AuthException) error).code())
                .isEqualTo("username_invalid");

        assertThatThrownBy(() -> provider.signIn("bad name"))
                .isInstanceOf(AuthException.class);
        assertThatThrownBy(() -> provider.signIn("name-that-is-way-too-long"))
                .isInstanceOf(AuthException.class);
    }
}
