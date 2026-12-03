package gg.grove.launcher.tools;

import gg.grove.launcher.auth.AccountView;
import gg.grove.launcher.auth.AuthException;
import gg.grove.launcher.auth.AuthService;
import gg.grove.launcher.auth.DeviceCode;
import gg.grove.launcher.auth.MinecraftSession;
import gg.grove.launcher.auth.elyby.ElyByAuthProvider;
import gg.grove.launcher.auth.microsoft.MicrosoftAuthProvider;
import gg.grove.launcher.auth.offline.OfflineAuthProvider;
import gg.grove.launcher.auth.store.AccountStore;
import gg.grove.launcher.auth.store.VaultException;
import gg.grove.launcher.auth.store.Vaults;
import gg.grove.launcher.core.AppPaths;
import gg.grove.launcher.core.HttpJson;
import gg.grove.launcher.core.UserAgent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.Desktop;
import java.io.BufferedReader;
import java.io.Console;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Terminal harness for the auth layer. The JCEF window will call the same
 * AuthService methods through the Java bridge.
 */
public final class AuthDemo {

    private static final Logger log = LoggerFactory.getLogger(AuthDemo.class);
    private static final BufferedReader STDIN =
            new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));

    /**
     * The public client id used by the Minecraft launcher. Register your own
     * Azure application before shipping a product and set GROVE_MS_CLIENT_ID.
     */
    private static final String MS_CLIENT_ID = System.getenv().getOrDefault(
            "GROVE_MS_CLIENT_ID",
            "00000000402b5328"
    );

    private AuthDemo() {
    }

    public static void main(String[] args) {
        if (args.length == 0 || "help".equalsIgnoreCase(args[0])) {
            printHelp();
            return;
        }

        AppPaths paths = AppPaths.defaultPaths();
        try {
            paths.ensureDirectories();
        } catch (IOException e) {
            System.out.println("Не удалось создать папку лаунчера:");
            System.out.println(paths.root());
            return;
        }

        AccountStore store = Vaults.openAccountStore(paths);
        store.loadProblem().ifPresent(problem -> {
            System.out.println(problem.userMessage());
            problem.hint().ifPresent(System.out::println);
            System.out.println();
        });

        HttpJson http = HttpJson.create(UserAgent.value());
        ExecutorService io = Executors.newVirtualThreadPerTaskExecutor();
        MicrosoftAuthProvider microsoft = MicrosoftAuthProvider.production(http, MS_CLIENT_ID, io);
        ElyByAuthProvider elyBy = ElyByAuthProvider.production(http, io);
        OfflineAuthProvider offline = new OfflineAuthProvider();

        try (AuthService auth = new AuthService(
                store, microsoft, elyBy, offline, io, Clock.systemUTC())) {
            switch (args[0].toLowerCase(Locale.ROOT)) {
                case "offline" -> runOffline(auth, args);
                case "microsoft" -> runMicrosoft(auth);
                case "elyby" -> runElyBy(auth);
                case "list" -> runList(auth);
                case "refresh" -> runRefresh(auth, args);
                case "remove" -> runRemove(auth, args);
                default -> printHelp();
            }
        }
    }

    private static void runOffline(AuthService auth, String[] args) {
        if (args.length < 2) {
            System.out.println("Укажите ник: offline <ник>");
            return;
        }
        try {
            printSession(auth.signInOffline(args[1]));
        } catch (AuthException e) {
            printError(e);
        }
    }

    private static void runMicrosoft(AuthService auth) {
        try {
            MinecraftSession session = auth.signInMicrosoft(AuthDemo::showDeviceCode)
                    .get(20, TimeUnit.MINUTES);
            printSession(session);
        } catch (CompletionException | ExecutionException e) {
            printError(e);
        } catch (Exception e) {
            printUnexpected(e);
        }
    }

    private static void runElyBy(AuthService auth) {
        String login = readLine("Логин Ely.by: ");
        char[] password = readPassword("Пароль: ");
        try {
            MinecraftSession session = auth.signInElyBy(login, password)
                    .get(2, TimeUnit.MINUTES);
            printSession(session);
        } catch (CompletionException | ExecutionException e) {
            printError(e);
        } catch (Exception e) {
            printUnexpected(e);
        } finally {
            Arrays.fill(password, '\0');
        }
    }

    private static void runList(AuthService auth) {
        List<AccountView> views = auth.accountViews();
        if (views.isEmpty()) {
            System.out.println("Пока нет сохранённых аккаунтов.");
            System.out.println("Добавьте первый: offline <ник>, microsoft или elyby.");
            return;
        }
        System.out.println("Сохранённые аккаунты:");
        for (AccountView view : views) {
            System.out.printf(
                    "%s %s (%s) %s%n",
                    view.active() ? "*" : " ",
                    view.username(),
                    view.type().label(),
                    view.uuid()
            );
        }
    }

    private static void runRefresh(AuthService auth, String[] args) {
        UUID id = readUuid(args);
        if (id == null) {
            return;
        }
        try {
            printSession(auth.refresh(id).get(2, TimeUnit.MINUTES));
        } catch (CompletionException | ExecutionException e) {
            printError(e);
        } catch (Exception e) {
            printUnexpected(e);
        }
    }

    private static void runRemove(AuthService auth, String[] args) {
        UUID id = readUuid(args);
        if (id == null) {
            return;
        }
        try {
            auth.signOut(id).get(2, TimeUnit.MINUTES);
            System.out.println("Аккаунт удалён.");
        } catch (CompletionException | ExecutionException e) {
            printError(e);
        } catch (Exception e) {
            printUnexpected(e);
        }
    }

    private static UUID readUuid(String[] args) {
        if (args.length < 2) {
            System.out.println("Укажите UUID аккаунта. Его можно скопировать из list.");
            return null;
        }
        try {
            return UUID.fromString(args[1]);
        } catch (IllegalArgumentException e) {
            System.out.println("UUID выглядит не так. Скопируйте его из list.");
            return null;
        }
    }

    private static void showDeviceCode(DeviceCode code) {
        System.out.println();
        System.out.println("Откройте ссылку и подтвердите вход:");
        System.out.println(code.bestVerificationUri());
        System.out.println("Код: " + code.userCode());
        System.out.println("Жду подтверждения. Это окно можно не закрывать.");
        openBrowser(code.bestVerificationUri());
    }

    private static void printSession(MinecraftSession session) {
        System.out.println();
        System.out.println("Готово. Аккаунт сохранён.");
        System.out.println("Ник: " + session.username());
        System.out.println("Тип: " + session.type().label());
        System.out.println("UUID: " + session.uuid());
        System.out.println("Скин: " + (session.skinUrl() == null ? "нет" : session.skinUrl()));
        if (session.authServer() != null) {
            System.out.println("authlib-injector: " + session.authServer());
        }
    }

    private static void printError(Throwable error) {
        Throwable cause = unwrap(error);
        if (cause instanceof AuthException auth) {
            System.out.println(auth.userMessage());
            auth.hint().ifPresent(System.out::println);
            return;
        }
        if (cause instanceof VaultException vault) {
            System.out.println(vault.userMessage());
            vault.hint().ifPresent(System.out::println);
            return;
        }
        printUnexpected(cause);
    }

    private static void printUnexpected(Throwable error) {
        log.error("Unexpected auth demo failure", error);
        System.out.println("Лаунчер столкнулся с неожиданной ошибкой.");
        System.out.println("Подробности записаны в лог.");
    }

    private static Throwable unwrap(Throwable error) {
        Throwable current = error;
        while ((current instanceof CompletionException || current instanceof ExecutionException)
                && current.getCause() != null) {
            current = current.getCause();
        }
        return current;
    }

    private static String readLine(String prompt) {
        System.out.print(prompt);
        try {
            String line = STDIN.readLine();
            return line == null ? "" : line;
        } catch (IOException e) {
            return "";
        }
    }

    private static char[] readPassword(String prompt) {
        Console console = System.console();
        if (console != null) {
            char[] value = console.readPassword(prompt);
            return value == null ? new char[0] : value;
        }
        return readLine(prompt).toCharArray();
    }

    private static void openBrowser(URI uri) {
        try {
            if (Desktop.isDesktopSupported()
                    && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                Desktop.getDesktop().browse(uri);
            }
        } catch (Exception e) {
            log.debug("Could not open the browser", e);
        }
    }

    private static void printHelp() {
        System.out.println("Grove, этап 1. Проверка входа без интерфейса.");
        System.out.println();
        System.out.println("  offline <ник>     локальный профиль");
        System.out.println("  microsoft         вход через Microsoft");
        System.out.println("  elyby             вход через Ely.by");
        System.out.println("  list              сохранённые аккаунты");
        System.out.println("  refresh <uuid>    обновить сессию");
        System.out.println("  remove <uuid>     удалить аккаунт");
        System.out.println();
        System.out.println("Данные лежат в " + AppPaths.defaultPaths().root());
        System.out.println("Папку можно изменить переменной GROVE_HOME.");
    }
}
