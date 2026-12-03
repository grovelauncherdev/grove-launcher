package gg.grove.launcher.auth;

import java.util.Optional;

/**
 * An expected sign-in failure. The message is written for the player, not for
 * the log. Technical details stay in the cause.
 */
public final class AuthException extends RuntimeException {

    public static final String NETWORK = "network";
    public static final String CANCELLED = "cancelled";
    public static final String EXPIRED = "expired";
    public static final String BAD_CREDENTIALS = "bad_credentials";
    public static final String RATE_LIMITED = "rate_limited";
    public static final String SERVER = "server";
    public static final String BAD_RESPONSE = "bad_response";
    public static final String ACCOUNT_MISSING = "account_missing";

    private final String code;
    private final String userMessage;
    private final String hint;

    public AuthException(String code, String userMessage) {
        this(code, userMessage, null, null);
    }

    public AuthException(String code, String userMessage, String hint) {
        this(code, userMessage, hint, null);
    }

    public AuthException(String code, String userMessage, String hint, Throwable cause) {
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

    public static AuthException network(Throwable cause) {
        return new AuthException(
                NETWORK,
                "Не получилось связаться с сервером входа.",
                "Проверьте интернет и попробуйте снова.",
                cause
        );
    }

    public static AuthException cancelled() {
        return new AuthException(CANCELLED, "Вход отменён.", "Можно попробовать снова в любой момент.");
    }

    public static AuthException expired() {
        return new AuthException(
                EXPIRED,
                "Сессия входа закончилась.",
                "Войдите в аккаунт снова, чтобы продолжить."
        );
    }

    public static AuthException server() {
        return new AuthException(
                SERVER,
                "Сервер входа временно не отвечает.",
                "Подождите пару минут и попробуйте снова."
        );
    }

    public static AuthException badResponse(Throwable cause) {
        return new AuthException(
                BAD_RESPONSE,
                "Сервер прислал неожиданный ответ.",
                "Попробуйте снова. Если не поможет, обновите лаунчер.",
                cause
        );
    }
}
