package gg.grove.launcher.game.instance;

import com.fasterxml.jackson.databind.ObjectMapper;
import gg.grove.launcher.core.LauncherException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.text.Normalizer;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/**
 * Instances are plain folders. A player can copy one to a friend, back it up,
 * or delete it without touching the shared Minecraft cache.
 */
public final class InstanceStore {

    private static final Logger log = LoggerFactory.getLogger(InstanceStore.class);
    private static final String META_FILE = "instance.json";

    private final Path root;
    private final ObjectMapper mapper;

    public InstanceStore(Path instancesRoot, ObjectMapper mapper) {
        this.root = instancesRoot;
        this.mapper = mapper;
    }

    public Path root() {
        return root;
    }

    public List<Instance> list() {
        if (!Files.isDirectory(root)) {
            return List.of();
        }
        List<Instance> instances = new ArrayList<>();
        try (var stream = Files.list(root)) {
            for (Path directory : stream.filter(Files::isDirectory).toList()) {
                Path file = directory.resolve(META_FILE);
                if (!Files.isRegularFile(file)) {
                    continue;
                }
                try {
                    Instance instance = mapper.readValue(file.toFile(), Instance.class);
                    instances.add(instance);
                } catch (Exception e) {
                    log.warn("Skipping a broken instance in {}", directory, e);
                }
            }
        } catch (IOException e) {
            log.warn("Could not list instances", e);
        }
        instances.sort(Comparator
                .comparing((Instance instance) -> instance.lastPlayed() == null
                        ? Instant.EPOCH
                        : instance.lastPlayed())
                .reversed()
                .thenComparing(Instance::name, String.CASE_INSENSITIVE_ORDER));
        return instances;
    }

    public Optional<Instance> find(String id) {
        if (!safeId(id)) {
            return Optional.empty();
        }
        Path file = root.resolve(id).resolve(META_FILE);
        if (!Files.isRegularFile(file)) {
            return Optional.empty();
        }
        try {
            return Optional.of(mapper.readValue(file.toFile(), Instance.class));
        } catch (IOException e) {
            log.warn("Could not read instance {}", id, e);
            return Optional.empty();
        }
    }

    public Instance require(String id) {
        return find(id).orElseThrow(() -> LauncherException.notFound("Инстанса"));
    }

    public Instance create(
            String name,
            String minecraftVersion,
            LoaderType loader,
            String loaderVersion,
            String versionId,
            int memoryMb,
            int width,
            int height,
            String javaPath
    ) {
        String cleanName = validateName(name);
        if (minecraftVersion == null || minecraftVersion.isBlank()) {
            throw new LauncherException(
                    LauncherException.BAD_INPUT,
                    "Выберите версию Minecraft.",
                    "Без версии инстанс не запустится."
            );
        }
        String id = uniqueId(cleanName);
        Instance instance = new Instance(
                id,
                cleanName,
                minecraftVersion,
                loader,
                loaderVersion == null ? "" : loaderVersion,
                versionId,
                memoryMb,
                javaPath,
                List.of(),
                width,
                height,
                false,
                false,
                Instant.now(),
                null
        );
        Path directory = instance.directory(root);
        try {
            Files.createDirectories(instance.gameDir(root));
            Files.createDirectories(instance.modsDir(root));
            Files.createDirectories(instance.gameDir(root).resolve("saves"));
            Files.createDirectories(instance.gameDir(root).resolve("resourcepacks"));
            Files.createDirectories(instance.gameDir(root).resolve("shaderpacks"));
            Files.createDirectories(instance.gameDir(root).resolve("datapacks"));
            Files.createDirectories(instance.gameDir(root).resolve("config"));
            Files.createDirectories(instance.gameDir(root).resolve("logs"));
            Files.createDirectories(instance.gameDir(root).resolve("crash-reports"));
            Files.createDirectories(instance.nativesDir(root));
            save(instance);
            log.info("Created instance {} at {}", cleanName, directory);
            return instance;
        } catch (IOException e) {
            throw new LauncherException(
                    LauncherException.LAUNCH,
                    "Не получилось создать папку инстанса.",
                    "Проверьте свободное место и права на папку лаунчера.",
                    e
            );
        }
    }

    public void save(Instance instance) {
        Path directory = instance.directory(root);
        Path file = directory.resolve(META_FILE);
        try {
            Files.createDirectories(directory);
            Path temp = directory.resolve(META_FILE + ".tmp");
            mapper.writerWithDefaultPrettyPrinter().writeValue(temp.toFile(), instance);
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new LauncherException(
                    LauncherException.LAUNCH,
                    "Не получилось сохранить настройки инстанса.",
                    "Проверьте права на папку лаунчера.",
                    e
            );
        }
    }

    public Instance markPlayed(String id) {
        Instance instance = require(id).withLastPlayed(Instant.now());
        save(instance);
        return instance;
    }

    public void delete(String id) {
        Instance instance = require(id);
        deleteTree(instance.directory(root));
    }

    public static String validateName(String name) {
        String value = name == null ? "" : name.trim();
        if (value.isEmpty()) {
            throw new LauncherException(
                    LauncherException.BAD_INPUT,
                    "Дайте инстансу имя.",
                    "Например, «Мир с друзьями» или «Ванилла 1.21»."
            );
        }
        if (value.length() > 48) {
            throw new LauncherException(
                    LauncherException.BAD_INPUT,
                    "Имя слишком длинное.",
                    "Оставьте не больше 48 символов."
            );
        }
        return value;
    }

    private boolean safeId(String id) {
        return id != null && id.matches("[a-z0-9][a-z0-9-]{0,63}");
    }

    private String uniqueId(String name) {
        String slug = slug(name);
        for (int attempt = 0; attempt < 20; attempt++) {
            String suffix = UUID.randomUUID().toString().substring(0, 6);
            String candidate = slug + "-" + suffix;
            if (!Files.exists(root.resolve(candidate))) {
                return candidate;
            }
        }
        return UUID.randomUUID().toString();
    }

    private static String slug(String name) {
        String normalized = Normalizer.normalize(name, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-+|-+$", "");
        if (normalized.isBlank()) {
            normalized = "instance";
        }
        if (normalized.length() > 28) {
            normalized = normalized.substring(0, 28).replaceAll("-+$", "");
        }
        return normalized.isBlank() ? "instance" : normalized;
    }

    private static void deleteTree(Path root) {
        if (root == null || !Files.exists(root)) {
            return;
        }
        try (var stream = Files.walk(root)) {
            stream.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException e) {
                    log.warn("Could not delete {}", path, e);
                }
            });
        } catch (IOException e) {
            throw new LauncherException(
                    LauncherException.LAUNCH,
                    "Не получилось удалить инстанс.",
                    "Закройте игру и проводник с этой папкой, затем попробуйте снова.",
                    e
            );
        }
    }
}
