package gg.grove.launcher.auth.store;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.Optional;

/**
 * Last-resort key store for systems without a keychain. The key sits next to
 * the vault, so this protects against casual inspection, not a full disk theft.
 * The launcher tells the player when it falls back to this mode.
 */
public final class FileSecretStore implements SecretStore {

    private final Path file;

    public FileSecretStore(Path file) {
        this.file = file;
    }

    @Override
    public Optional<String> read(String service, String account) {
        try {
            if (!Files.exists(file)) {
                return Optional.empty();
            }
            String value = Files.readString(file, StandardCharsets.UTF_8).trim();
            return value.isEmpty() ? Optional.empty() : Optional.of(value);
        } catch (IOException e) {
            throw new SecretStoreException("Could not read the local key file", e);
        }
    }

    @Override
    public void write(String service, String account, String secret) {
        try {
            Files.createDirectories(file.getParent());
            Path temp = Files.createTempFile(file.getParent(), "vault-key", ".tmp");
            try {
                Files.writeString(temp, secret, StandardCharsets.UTF_8,
                        StandardOpenOption.TRUNCATE_EXISTING);
                FilePermissions.ownerOnly(temp);
                try {
                    Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                } catch (java.nio.file.AtomicMoveNotSupportedException e) {
                    Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
                }
            } finally {
                Files.deleteIfExists(temp);
            }
        } catch (IOException e) {
            throw new SecretStoreException("Could not write the local key file", e);
        }
    }

    @Override
    public void delete(String service, String account) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException e) {
            throw new SecretStoreException("Could not delete the local key file", e);
        }
    }
}
