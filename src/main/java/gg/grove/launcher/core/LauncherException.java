package gg.grove.launcher.core;

import java.util.Optional;

/**
 * An expected failure in the game layer. The text is written for the player;
 * the technical cause stays in the log.
 */
public final class LauncherException extends RuntimeException {

    public static final String NOT_FOUND = "not_found";
    public static final String BAD_INPUT = "bad_input";
    public static final String DOWNLOAD = "download";
    public static final String VERSION = "version";
    public static final String JAVA = "java";
    public static final String LAUNCH = "launch";
    public static final String ALREADY_RUNNING = "already_running";
    public static final String LOADER = "loader";
    public static final String MODS = "mods";
    public static final String UPDATE = "update";

    private final String code;
    private final String userMessage;
    private final String hint;

    public LauncherException(String code, String userMessage) {
        this(code, userMessage, null, null);
    }

    public LauncherException(String code, String userMessage, String hint) {
        this(code, userMessage, hint, null);
    }

    public LauncherException(String code, String userMessage, String hint, Throwable cause) {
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

    public static LauncherException download(Throwable cause) {
        return new LauncherException(
                DOWNLOAD,
                "Не получилось скачать файлы игры.",
                "Проверьте интернет и свободное место, затем попробуйте снова.",
                cause
        );
    }

    public static LauncherException javaMissing(int major) {
        return new LauncherException(
                JAVA,
                "Для этой версии нужна Java " + major + ".",
                "Скачайте её в настройках или укажите путь к уже установленной Java."
        );
    }

    public static LauncherException notFound(String what) {
        return new LauncherException(
                NOT_FOUND,
                what + " больше нет.",
                "Обновите список и попробуйте снова."
        );
    }
}
