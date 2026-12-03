package gg.grove.launcher.crash;

import gg.grove.launcher.core.AppPaths;
import gg.grove.launcher.game.instance.Instance;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns a crash report into a short explanation and a few concrete steps. The
 * full log stays available; this is the part a player can act on.
 */
public final class CrashAnalyzer {

    private static final Logger log = LoggerFactory.getLogger(CrashAnalyzer.class);
    private static final Pattern DESCRIPTION = Pattern.compile("Description:\\s*(.+)");
    private static final Pattern MOD_ID = Pattern.compile(
            "(?:Mod ID|modid|modId|mod id)[\\s:=]+['\"]?([a-zA-Z0-9_.-]+)"
    );
    private static final Pattern MIXIN_MOD = Pattern.compile(
            "(?:from mod|modid)[\\s:=]+['\"]?([a-zA-Z0-9_.-]+)",
            Pattern.CASE_INSENSITIVE
    );

    private final AppPaths paths;

    public CrashAnalyzer(AppPaths paths) {
        this.paths = paths;
    }

    public CrashAnalysis analyze(Instance instance) {
        Path crash = latestCrashReport(instance);
        Path latestLog = instance.logsDir(paths.instances()).resolve("latest.log");
        if (crash != null && Files.isRegularFile(latestLog)
                && latestLog.toFile().lastModified() - crash.toFile().lastModified() > 5_000) {
            crash = null;
        }
        Path source = crash;
        if (source == null) {
            if (!Files.isRegularFile(latestLog)) {
                return CrashAnalysis.none();
            }
            List<String> tail = readTail(latestLog, 900);
            if (!looksLikeCrash(tail)) {
                return CrashAnalysis.none();
            }
            source = latestLog;
        }
        List<String> lines = readTail(source, 900);
        String text = String.join("\n", lines);
        String lower = text.toLowerCase(Locale.ROOT);
        String description = description(text);
        List<String> mods = mods(text);
        String excerpt = excerpt(lines);

        if (lower.contains("outofmemoryerror") || lower.contains("java heap space")) {
            return new CrashAnalysis(true,
                    "Игре не хватило памяти",
                    "Клиент упёрся в выделенный лимит. Обычно это моды, дальность прорисовки или тяжёлый ресурспак.",
                    List.of(
                            "Поднимите память инстанса в настройках. Для сборки с модами начните с 6 ГБ.",
                            "Закройте браузер и другие тяжёлые программы перед запуском.",
                            "Если память уже выше 10 ГБ, ищите утечку в модах: попробуйте запустить без половины модов."
                    ),
                    mods, source.toString(), excerpt);
        }

        if (lower.contains("unsupportedclassversionerror")) {
            return new CrashAnalysis(true,
                    "Java не подходит этой версии",
                    "Игра запустилась на старой или слишком новой Java. Minecraft и моды ждут конкретную версию.",
                    List.of(
                            "Откройте настройки Java и выберите версию, которую просит версия игры.",
                            "Для 1.20.5 и новее нужна Java 21, для 1.17 до 1.20.4 обычно Java 17.",
                            "Если не уверены, нажмите «Скачать Java» в настройках."
                    ),
                    mods, source.toString(), excerpt);
        }

        if (lower.contains("pixel format not accelerated")
                || lower.contains("glfw error 65542")
                || lower.contains("failed to create display")
                || lower.contains("could not create window")
                || lower.contains("unsupported opengl")
                || lower.contains("opengl 3.2 is not supported")) {
            return new CrashAnalysis(true,
                    "Видеокарта не дала создать окно",
                    "Драйвер OpenGL не ответил так, как ждёт Minecraft. Часто помогает обновление драйвера или отключение оверлеев.",
                    List.of(
                            "Обновите драйвер видеокарты с сайта производителя.",
                            "Закройте Discord, MSI Afterburner и другие программы с оверлеем.",
                            "Если игра запускается в полноэкранном режиме, попробуйте оконный."
                    ),
                    mods, source.toString(), excerpt);
        }

        if (lower.contains("duplicatemodsfoundexception") || lower.contains("duplicate mods")) {
            return new CrashAnalysis(true,
                    "В папке mods лежат две копии одного мода",
                    "Загрузчик нашёл одинаковый мод дважды и не смог выбрать, какой из них главный.",
                    List.of(
                            "Откройте папку mods инстанса.",
                            "Удалите старую копию мода, оставьте одну версию.",
                            "Перезапустите игру."
                    ),
                    mods, source.toString(), excerpt);
        }

        if (lower.contains("modresolutionexception")
                || lower.contains("incompatible mod set")
                || lower.contains("missing or unsupported mandatory dependencies")
                || lower.contains("requires version")
                || lower.contains("depends on")) {
            return new CrashAnalysis(true,
                    "Моды не договорились о версиях",
                    "Один мод просит другую версию соседнего мода или загрузчика, чем установлена.",
                    List.of(
                            "Прочитайте в логе строку с названием мода и требуемой версией.",
                            "Обновите или удалите конфликтующий мод.",
                            "Проверьте, что все моды собраны под эту версию Minecraft и загрузчика."
                    ),
                    mods, source.toString(), excerpt);
        }

        if (lower.contains("mixin apply failed") || lower.contains("mixintransformererror")
                || lower.contains("mixin apply")) {
            return new CrashAnalysis(true,
                    "Мод не смог встроиться в игру",
                    "Mixin одного из модов не подошёл к этой версии Minecraft или к другому моду.",
                    List.of(
                            "Обновите мод до версии под эту сборку.",
                            "Если мод старый, проверьте, нет ли у него отдельной ветки для вашей версии.",
                            "Уберите моды, которые меняют тот же класс, и запустите снова."
                    ),
                    mods, source.toString(), excerpt);
        }

        if (lower.contains("nosuchmethoderror") || lower.contains("noclassdeffounderror")
                || lower.contains("illegalaccesserror") || lower.contains("abstractmethoderror")) {
            return new CrashAnalysis(true,
                    "Мод обращается к коду, которого больше нет",
                    "Скорее всего, мод собран под другую версию Minecraft или загрузчика.",
                    List.of(
                            "Проверьте версию мода на Modrinth или странице автора.",
                            "Убедитесь, что версия загрузчика совпадает с требованием мода.",
                            "Уберите мод и запустите игру, чтобы проверить, что дело в нём."
                    ),
                    mods, source.toString(), excerpt);
        }

        if (lower.contains("exception in thread \"main\"")
                || lower.contains("the game crashed whilst")
                || lower.contains("exit code -1073741819")
                || lower.contains("0xc0000005")) {
            return new CrashAnalysis(true,
                    "Игра аварийно завершилась",
                    description == null ? "Клиент закрылся до того, как успел показать понятную ошибку." : description,
                    List.of(
                            "Попробуйте запустить без модов, чтобы найти виновника.",
                            "Обновите драйвер видеокарты и проверьте целостность файлов игры.",
                            "Если ошибка повторяется, пришлите лог автору сборки."
                    ),
                    mods, source.toString(), excerpt);
        }

        return new CrashAnalysis(true,
                "Игра завершилась с ошибкой",
                description == null ? "В логе есть ошибка, но она не похожа на типичную." : description,
                List.of(
                        "Откройте полный лог и посмотрите последние строки.",
                        "Попробуйте запустить без модов.",
                        "Если не поможет, пересоздайте инстанс."
                ),
                mods, source.toString(), excerpt);
    }

    /**
     * A normal log is full of scary-looking library names. Without a crash
     * report, only clear fatal markers justify showing a crash card.
     */
    private static boolean looksLikeCrash(List<String> lines) {
        String text = String.join("\n", lines).toLowerCase(Locale.ROOT);
        return text.contains("---- minecraft crash report ----")
                || text.contains("a fatal error has been detected")
                || text.contains("exception in thread \"main\"")
                || text.contains("could not create the java virtual machine")
                || text.contains("unsupportedclassversionerror")
                || text.contains("outofmemoryerror")
                || text.contains("java heap space")
                || text.contains("minecraft has crashed")
                || text.contains("the game crashed whilst")
                || text.contains("failed to start the game");
    }

    private Path latestCrashReport(Instance instance) {
        Path directory = instance.crashReportsDir(paths.instances());
        if (!Files.isDirectory(directory)) {
            return null;
        }
        try (var stream = Files.list(directory)) {
            return stream.filter(Files::isRegularFile)
                    .max(Comparator.comparingLong(path -> path.toFile().lastModified()))
                    .orElse(null);
        } catch (IOException e) {
            log.debug("Could not list crash reports", e);
            return null;
        }
    }

    private static List<String> readTail(Path file, int count) {
        try {
            List<String> all = Files.readAllLines(file, StandardCharsets.UTF_8);
            int from = Math.max(0, all.size() - count);
            return all.subList(from, all.size());
        } catch (IOException e) {
            try {
                return Files.readAllLines(file, StandardCharsets.ISO_8859_1);
            } catch (IOException ignored) {
                return List.of();
            }
        }
    }

    private static String description(String text) {
        Matcher matcher = DESCRIPTION.matcher(text);
        if (matcher.find()) {
            return matcher.group(1).trim();
        }
        return null;
    }

    private static List<String> mods(String text) {
        Set<String> found = new LinkedHashSet<>();
        Matcher direct = MOD_ID.matcher(text);
        while (direct.find() && found.size() < 12) {
            found.add(direct.group(1));
        }
        Matcher mixin = MIXIN_MOD.matcher(text);
        while (mixin.find() && found.size() < 12) {
            found.add(mixin.group(1));
        }
        return new ArrayList<>(found);
    }

    private static String excerpt(List<String> lines) {
        int from = Math.max(0, lines.size() - 70);
        StringBuilder builder = new StringBuilder();
        for (int i = from; i < lines.size(); i++) {
            String line = lines.get(i);
            if (line.length() > 400) {
                line = line.substring(0, 400) + "…";
            }
            builder.append(line).append('\n');
        }
        return builder.toString();
    }
}
