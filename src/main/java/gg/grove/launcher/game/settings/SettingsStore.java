package gg.grove.launcher.game.settings;

import com.fasterxml.jackson.databind.ObjectMapper;
import gg.grove.launcher.core.AppPaths;
import gg.grove.launcher.core.LauncherException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.concurrent.locks.ReentrantLock;

public final class SettingsStore {

    private static final Logger log = LoggerFactory.getLogger(SettingsStore.class);

    private final Path file;
    private final ObjectMapper mapper;
    private final ReentrantLock lock = new ReentrantLock();
    private LauncherSettings settings;

    public SettingsStore(AppPaths paths, ObjectMapper mapper) {
        this.file = paths.root().resolve("settings.json");
        this.mapper = mapper;
        this.settings = load();
    }

    public LauncherSettings get() {
        lock.lock();
        try {
            return settings;
        } finally {
            lock.unlock();
        }
    }

    public LauncherSettings update(LauncherSettings next) {
        lock.lock();
        try {
            Path temp = file.resolveSibling("settings.json.tmp");
            Files.createDirectories(file.getParent());
            mapper.writerWithDefaultPrettyPrinter().writeValue(temp.toFile(), next);
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
            settings = next;
            return settings;
        } catch (IOException e) {
            throw new LauncherException(
                    LauncherException.LAUNCH,
                    "Не получилось сохранить настройки.",
                    "Проверьте права на папку лаунчера.",
                    e
            );
        } finally {
            lock.unlock();
        }
    }

    private LauncherSettings load() {
        if (!Files.isRegularFile(file)) {
            return LauncherSettings.defaults();
        }
        try {
            return mapper.readValue(file.toFile(), LauncherSettings.class);
        } catch (IOException e) {
            log.warn("Settings file is damaged, starting with defaults", e);
            return LauncherSettings.defaults();
        }
    }
}
