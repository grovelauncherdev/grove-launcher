package gg.grove.launcher.auth.store;

import gg.grove.launcher.auth.AccountType;
import gg.grove.launcher.auth.MinecraftSession;
import gg.grove.launcher.core.Json;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TokenVaultTest {

    @TempDir
    Path tempDir;

    @Test
    void roundTripsAccountsThroughAesGcm() throws Exception {
        Path file = tempDir.resolve("accounts.vault");
        MemorySecretStore secrets = new MemorySecretStore();
        TokenVault vault = new TokenVault(file, secrets, Json.mapper());

        MinecraftSession session = session("secret-access", "secret-refresh");
        vault.write(new AccountVault(List.of(session), session.uuid()));

        AccountVault restored = vault.read(AccountVault.class).orElseThrow();
        assertThat(restored.accounts()).hasSize(1);
        assertThat(restored.accounts().get(0).accessToken()).isEqualTo("secret-access");
        assertThat(restored.accounts().get(0).refreshToken()).isEqualTo("secret-refresh");
        assertThat(restored.activeAccountId()).isEqualTo(session.uuid());

        byte[] raw = Files.readAllBytes(file);
        assertThat(new String(raw, java.nio.charset.StandardCharsets.US_ASCII))
                .doesNotContain("secret-access");
    }

    @Test
    void refusesToReadWhenTheKeyIsGone() throws Exception {
        Path file = tempDir.resolve("accounts.vault");
        ByteArrayOutputStream fake = new ByteArrayOutputStream();
        fake.write("GRV1".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        fake.write(12);
        fake.write(new byte[12]);
        fake.write(new byte[16]);
        Files.write(file, fake.toByteArray());

        TokenVault vault = new TokenVault(file, new MemorySecretStore(), Json.mapper());
        assertThatThrownBy(() -> vault.read(AccountVault.class))
                .isInstanceOf(VaultException.class)
                .extracting(error -> ((VaultException) error).code())
                .isEqualTo(VaultException.KEY_MISSING);
    }

    @Test
    void detectsTampering() throws Exception {
        Path file = tempDir.resolve("accounts.vault");
        MemorySecretStore secrets = new MemorySecretStore();
        TokenVault vault = new TokenVault(file, secrets, Json.mapper());
        MinecraftSession session = session("access", "refresh");
        vault.write(new AccountVault(List.of(session), session.uuid()));

        byte[] bytes = Files.readAllBytes(file);
        bytes[bytes.length - 1] ^= 0x01;
        Files.write(file, bytes);

        assertThatThrownBy(() -> vault.read(AccountVault.class))
                .isInstanceOf(VaultException.class)
                .extracting(error -> ((VaultException) error).code())
                .isEqualTo(VaultException.DECRYPT);
    }

    private static MinecraftSession session(String access, String refresh) {
        return new MinecraftSession(
                AccountType.MICROSOFT,
                UUID.randomUUID(),
                "Notch",
                access,
                refresh,
                null,
                Instant.now().plusSeconds(3600),
                null,
                "https://textures.minecraft.net/texture/abc",
                null,
                "classic",
                "user-hash"
        );
    }

    private static final class MemorySecretStore implements SecretStore {
        private final Map<String, String> values = new HashMap<>();

        @Override
        public Optional<String> read(String service, String account) {
            return Optional.ofNullable(values.get(service + "/" + account));
        }

        @Override
        public void write(String service, String account, String secret) {
            values.put(service + "/" + account, secret);
        }

        @Override
        public void delete(String service, String account) {
            values.remove(service + "/" + account);
        }
    }
}
