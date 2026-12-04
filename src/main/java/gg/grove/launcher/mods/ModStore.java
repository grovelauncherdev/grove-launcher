package gg.grove.launcher.mods;

import com.fasterxml.jackson.databind.ObjectMapper;
import gg.grove.launcher.core.LauncherException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.locks.ReentrantLock;

public final class ModStore {

    private static final Logger log = LoggerFactory.getLogger(ModStore.class);
    private static final String FILE = "mods.json";

    private final Path file;
    private final ObjectMapper mapper;
    private final ReentrantLock lock = new ReentrantLock();
    private List<InstalledMod> mods;

    public ModStore(Path instanceDirectory, ObjectMapper mapper) {
        this.file = instanceDirectory.resolve(FILE);
        this.mapper = mapper;
        this.mods = load();
    }

    public List<InstalledMod> list() {
        lock.lock();
        try {
            return List.copyOf(mods);
        } finally {
            lock.unlock();
        }
    }

    public Optional<InstalledMod> find(String projectId) {
        lock.lock();
        try {
            return mods.stream().filter(mod -> mod.projectId().equals(projectId)).findFirst();
        } finally {
            lock.unlock();
        }
    }

    public Optional<InstalledMod> findByFile(String fileName) {
        lock.lock();
        try {
            return mods.stream().filter(mod -> mod.fileName().equals(fileName)).findFirst();
        } finally {
            lock.unlock();
        }
    }

    public Optional<InstalledMod> findByLocation(String location) {
        lock.lock();
        try {
            if (location == null || location.isBlank()) {
                return Optional.empty();
            }
            Optional<InstalledMod> exact = mods.stream()
                    .filter(mod -> mod.relativePath().equals(location))
                    .findFirst();
            if (exact.isPresent()) {
                return exact;
            }
            return mods.stream()
                    .filter(mod -> mod.fileName().equals(location))
                    .findFirst();
        } finally {
            lock.unlock();
        }
    }

    public Optional<InstalledMod> findByProject(ContentType type, String projectId) {
        lock.lock();
        try {
            return mods.stream()
                    .filter(mod -> mod.type() == type && mod.projectId().equals(projectId))
                    .findFirst();
        } finally {
            lock.unlock();
        }
    }

    public void put(InstalledMod mod) {
        lock.lock();
        try {
            List<InstalledMod> next = new ArrayList<>(mods);
            next.removeIf(existing -> {
                if (existing.relativePath().equals(mod.relativePath())) {
                    return true;
                }
                if (mod.type() == ContentType.DATAPACK) {
                    return false;
                }
                return existing.type() == mod.type()
                        && existing.projectId().equals(mod.projectId());
            });
            next.add(mod);
            save(next);
            mods = next;
        } finally {
            lock.unlock();
        }
    }

    public void remove(String fileName) {
        lock.lock();
        try {
            List<InstalledMod> next = new ArrayList<>(mods);
            if (!next.removeIf(mod -> mod.fileName().equals(fileName))) {
                return;
            }
            save(next);
            mods = next;
        } finally {
            lock.unlock();
        }
    }

    public void removeByLocation(String location) {
        lock.lock();
        try {
            Optional<InstalledMod> match = mods.stream()
                    .filter(mod -> mod.relativePath().equals(location)
                            || mod.fileName().equals(location))
                    .findFirst();
            if (match.isEmpty()) {
                return;
            }
            String relative = match.get().relativePath();
            List<InstalledMod> next = new ArrayList<>(mods);
            next.removeIf(mod -> mod.relativePath().equals(relative));
            save(next);
            mods = next;
        } finally {
            lock.unlock();
        }
    }

    private List<InstalledMod> load() {
        if (!Files.isRegularFile(file)) {
            return List.of();
        }
        try {
            InstalledMod[] loaded = mapper.readValue(file.toFile(), InstalledMod[].class);
            return List.of(loaded);
        } catch (IOException e) {
            log.warn("Mod list is damaged, starting empty", e);
            return List.of();
        }
    }

    private void save(List<InstalledMod> next) {
        try {
            Files.createDirectories(file.getParent());
            Path temp = file.resolveSibling(FILE + ".tmp");
            mapper.writerWithDefaultPrettyPrinter().writeValue(temp.toFile(), next);
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new LauncherException(
                    LauncherException.MODS,
                    "Не удалось сохранить список контента.",
                    "Проверьте права на папку сборки и попробуйте ещё раз.",
                    e
            );
        }
    }
}
