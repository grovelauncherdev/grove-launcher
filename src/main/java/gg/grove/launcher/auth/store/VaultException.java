package gg.grove.launcher.auth.store;

import java.util.Optional;

public final class VaultException extends RuntimeException {

    public static final String KEY_MISSING = "key_missing";
    public static final String KEYCHAIN = "keychain";
    public static final String CORRUPT = "corrupt";
    public static final String DECRYPT = "decrypt";
    public static final String WRITE = "write";

    private final String code;
    private final String userMessage;
    private final String hint;

    public VaultException(String code, String userMessage, String hint) {
        this(code, userMessage, hint, null);
    }

    public VaultException(String code, String userMessage, String hint, Throwable cause) {
        super(userMessage, cause);
        this.code = code;
        this.userMessage = userMessage;
        this.hint = hint;
    }

    public String code() {
        return code;
    }

    public String userMessage() {
        return userMessage;
    }

    public Optional<String> hint() {
        return Optional.ofNullable(hint);
    }

    public static VaultException keyMissing() {
        return new VaultException(
                KEY_MISSING,
                "Ключ от сохранённых аккаунтов не найден.",
                "Возможно, вы сменили учётную запись или очистили связку ключей. Войдите заново."
        );
    }

    public static VaultException keychain(Throwable cause) {
        return new VaultException(
                KEYCHAIN,
                "Системное хранилище ключей недоступно.",
                "Разблокируйте связку ключей или перезапустите лаунчер.",
                cause
        );
    }
}
