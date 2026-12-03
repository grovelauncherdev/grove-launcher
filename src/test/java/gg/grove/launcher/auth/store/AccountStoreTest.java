package gg.grove.launcher.auth.store;

import gg.grove.launcher.auth.MinecraftSession;
import gg.grove.launcher.auth.offline.OfflineAuthProvider;
import gg.grove.launcher.core.Json;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class AccountStoreTest {

    @TempDir
    Path tempDir;

    @Test
    void keepsAccountsAcrossRestartsAndMovesTheActiveMarker() {
        MemorySecretStore secrets = new MemorySecretStore();
        Path file = tempDir.resolve("accounts.vault");
        OfflineAuthProvider offline = new OfflineAuthProvider();

        AccountStore store = new AccountStore(new TokenVault(file, secrets, Json.mapper()));
        MinecraftSession alice = offline.signIn("Alice");
        MinecraftSession bob = offline.signIn("Bob");

        store.upsert(alice, true);
        store.upsert(bob, true);
        assertThat(store.active()).map(MinecraftSession::username).contains("Bob");

        store.setActive(alice.uuid());
        assertThat(store.active()).map(MinecraftSession::username).contains("Alice");

        store.remove(alice.uuid());
        assertThat(store.accounts()).hasSize(1);
        assertThat(store.active()).map(MinecraftSession::username).contains("Bob");

        AccountStore reopened = new AccountStore(new TokenVault(file, secrets, Json.mapper()));
        assertThat(reopened.accounts()).hasSize(1);
        assertThat(reopened.active()).map(MinecraftSession::username).contains("Bob");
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
