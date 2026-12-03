package gg.grove.launcher.auth.store;

import com.fasterxml.jackson.databind.ObjectMapper;

import javax.crypto.AEADBadTagException;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.Optional;

/**
 * AES-GCM vault for account tokens. The key lives in the OS keychain, the
 * ciphertext lives on disk. The file is written atomically so a crash cannot
 * leave a half-written account list.
 */
public final class TokenVault {

    private static final byte[] MAGIC = "GRV1".getBytes(StandardCharsets.US_ASCII);
    private static final int IV_LENGTH = 12;
    private static final int TAG_BITS = 128;
    private static final String SERVICE = "GroveLauncher";
    private static final String KEY_ACCOUNT = "token-vault-key";

    private final Path file;
    private final SecretStore secrets;
    private final ObjectMapper mapper;
    private final SecureRandom random = new SecureRandom();

    private volatile SecretKey cachedKey;

    public TokenVault(Path file, SecretStore secrets, ObjectMapper mapper) {
        this.file = file;
        this.secrets = secrets;
        this.mapper = mapper;
    }

    public <T> Optional<T> read(Class<T> type) {
        if (!Files.exists(file)) {
            return Optional.empty();
        }
        byte[] data;
        try {
            data = Files.readAllBytes(file);
        } catch (IOException e) {
            throw new VaultException(
                    VaultException.CORRUPT,
                    "Не удалось прочитать файл аккаунтов.",
                    "Проверьте права на папку лаунчера и попробуйте снова.",
                    e
            );
        }
        if (data.length < MAGIC.length + 1 + IV_LENGTH + 16
                || !Arrays.equals(MAGIC, Arrays.copyOf(data, MAGIC.length))) {
            throw corrupt();
        }
        int ivLength = data[MAGIC.length] & 0xff;
        if (ivLength != IV_LENGTH) {
            throw corrupt();
        }
        int offset = MAGIC.length + 1;
        byte[] iv = Arrays.copyOfRange(data, offset, offset + ivLength);
        byte[] ciphertext = Arrays.copyOfRange(data, offset + ivLength, data.length);

        byte[] plain;
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(TAG_BITS, iv));
            cipher.updateAAD(MAGIC);
            plain = cipher.doFinal(ciphertext);
        } catch (AEADBadTagException e) {
            throw new VaultException(
                    VaultException.DECRYPT,
                    "Файл аккаунтов повреждён.",
                    "Сохранённые аккаунты придётся добавить заново.",
                    e
            );
        } catch (GeneralSecurityException e) {
            throw new VaultException(
                    VaultException.DECRYPT,
                    "Не удалось расшифровать сохранённые аккаунты.",
                    "Войдите в аккаунт заново.",
                    e
            );
        }

        try {
            return Optional.of(mapper.readValue(plain, type));
        } catch (IOException e) {
            throw corrupt();
        }
    }

    public void write(Object value) {
        try {
            byte[] plain = mapper.writeValueAsBytes(value);
            byte[] iv = new byte[IV_LENGTH];
            random.nextBytes(iv);

            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key(), new GCMParameterSpec(TAG_BITS, iv));
            cipher.updateAAD(MAGIC);
            byte[] ciphertext = cipher.doFinal(plain);

            ByteArrayOutputStream output = new ByteArrayOutputStream();
            output.write(MAGIC);
            output.write(iv.length);
            output.write(iv);
            output.write(ciphertext);
            atomicWrite(output.toByteArray());
        } catch (GeneralSecurityException | IOException e) {
            throw new VaultException(
                    VaultException.WRITE,
                    "Не удалось сохранить аккаунты.",
                    "Проверьте свободное место на диске и права на папку лаунчера.",
                    e
            );
        }
    }

    public Optional<Path> quarantine() {
        try {
            if (!Files.exists(file)) {
                return Optional.empty();
            }
            Path target = file.resolveSibling(file.getFileName() + ".corrupt-" + System.currentTimeMillis());
            Files.move(file, target, StandardCopyOption.REPLACE_EXISTING);
            return Optional.of(target);
        } catch (IOException e) {
            throw new VaultException(
                    VaultException.CORRUPT,
                    "Не удалось отложить повреждённый файл аккаунтов.",
                    "Проверьте права на папку лаунчера.",
                    e
            );
        }
    }

    private synchronized SecretKey key() {
        if (cachedKey != null) {
            return cachedKey;
        }

        Optional<String> stored;
        try {
            stored = secrets.read(SERVICE, KEY_ACCOUNT);
        } catch (SecretStoreException e) {
            throw VaultException.keychain(e);
        }

        byte[] keyBytes;
        if (stored.isPresent()) {
            try {
                keyBytes = Base64.getDecoder().decode(stored.get());
            } catch (IllegalArgumentException e) {
                throw new VaultException(
                        VaultException.KEYCHAIN,
                        "Системный ключ повреждён.",
                        "Очистите сохранённые данные лаунчера и войдите заново.",
                        e
                );
            }
            if (keyBytes.length != 32) {
                throw new VaultException(
                        VaultException.KEYCHAIN,
                        "Системный ключ имеет неверный размер.",
                        "Очистите сохранённые данные лаунчера и войдите заново."
                );
            }
        } else {
            if (Files.exists(file)) {
                throw VaultException.keyMissing();
            }
            keyBytes = new byte[32];
            random.nextBytes(keyBytes);
            try {
                secrets.write(SERVICE, KEY_ACCOUNT, Base64.getEncoder().encodeToString(keyBytes));
            } catch (SecretStoreException e) {
                throw VaultException.keychain(e);
            }
        }

        cachedKey = new SecretKeySpec(keyBytes, "AES");
        return cachedKey;
    }

    private void atomicWrite(byte[] bytes) throws IOException {
        Path parent = file.toAbsolutePath().getParent();
        if (parent == null) {
            throw new IOException("vault file has no parent directory");
        }
        Files.createDirectories(parent);
        Path temp = Files.createTempFile(parent, "accounts", ".tmp");
        try {
            Files.write(temp, bytes, StandardOpenOption.TRUNCATE_EXISTING);
            FilePermissions.ownerOnly(temp);
            try {
                Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (java.nio.file.AtomicMoveNotSupportedException e) {
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    private static VaultException corrupt() {
        return new VaultException(
                VaultException.CORRUPT,
                "Файл аккаунтов повреждён.",
                "Сохранённые аккаунты придётся добавить заново."
        );
    }
}
