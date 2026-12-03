package gg.grove.launcher.auth.store;

import com.github.javakeyring.BackendNotSupportedException;
import com.github.javakeyring.Keyring;
import com.github.javakeyring.PasswordAccessException;

import java.util.Optional;

/**
 * Windows Credential Manager, macOS Keychain and the Linux Secret Service all
 * sit behind this small adapter.
 */
public final class KeyringSecretStore implements SecretStore {

    private final Keyring keyring;

    public KeyringSecretStore() {
        try {
            this.keyring = Keyring.create();
        } catch (BackendNotSupportedException e) {
            throw new SecretStoreException("No system keychain backend is available", e);
        }
    }

    @Override
    public Optional<String> read(String service, String account) {
        try {
            return Optional.ofNullable(keyring.getPassword(service, account));
        } catch (PasswordAccessException e) {
            return Optional.empty();
        }
    }

    @Override
    public void write(String service, String account, String secret) {
        try {
            keyring.setPassword(service, account, secret);
        } catch (PasswordAccessException e) {
            throw new SecretStoreException("Could not write to the system keychain", e);
        }
    }

    @Override
    public void delete(String service, String account) {
        try {
            keyring.deletePassword(service, account);
        } catch (PasswordAccessException e) {
            throw new SecretStoreException("Could not delete from the system keychain", e);
        }
    }
}
