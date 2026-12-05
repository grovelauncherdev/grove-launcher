package gg.grove.launcher.ui;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import gg.grove.launcher.app.GroveService;
import gg.grove.launcher.core.LauncherException;
import org.cef.browser.CefBrowser;
import org.cef.browser.CefFrame;
import org.cef.callback.CefNativeAdapter;
import org.cef.callback.CefQueryCallback;
import org.cef.handler.CefMessageRouterHandler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.SwingUtilities;
import javax.swing.Timer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.Consumer;

/**
 * The only door between the page and Java. Every call is JSON in, JSON out;
 * events go the other way through {@code window.groveEvent}. Long operations
 * return a task id at once and report through task events.
 */
public final class GroveBridge extends CefNativeAdapter implements CefMessageRouterHandler, GroveService.UiSink {

    private static final Logger log = LoggerFactory.getLogger(GroveBridge.class);
    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {
    };

    private final GroveService service;
    private final ObjectMapper mapper;
    private final String origin;
    private final Runnable hideAction;
    private final Runnable quitAction;
    private final Consumer<String> titleBarAction;
    private final ConcurrentLinkedQueue<Map<String, Object>> logQueue = new ConcurrentLinkedQueue<>();
    private volatile CefBrowser browser;
    private volatile Timer logTimer;

    public GroveBridge(
            GroveService service,
            ObjectMapper mapper,
            String origin,
            Runnable hideAction,
            Runnable quitAction,
            Consumer<String> titleBarAction
    ) {
        this.service = service;
        this.mapper = mapper;
        this.origin = origin;
        this.hideAction = hideAction;
        this.quitAction = quitAction;
        this.titleBarAction = titleBarAction;
        service.setSink(this);
    }

    public void attach(CefBrowser browser) {
        this.browser = browser;
        Timer timer = new Timer(120, event -> flushLogs());
        timer.setCoalesce(true);
        timer.start();
        this.logTimer = timer;
    }

    public void detach() {
        Timer timer = logTimer;
        if (timer != null) {
            timer.stop();
        }
        browser = null;
    }

    @Override
    public boolean onQuery(
            CefBrowser browser,
            CefFrame frame,
            long queryId,
            String request,
            boolean persistent,
            CefQueryCallback callback
    ) {
        String url = browser == null ? "" : browser.getURL();
        if (url == null || !url.startsWith(origin)) {
            callback.failure(403, "Запрос пришёл не из окна Grove.");
            return true;
        }
        Thread.ofVirtual().name("grove-bridge").start(() -> {
            String id = "";
            try {
                JsonNode root = mapper.readTree(request);
                id = root.path("id").asText("");
                String method = root.path("method").asText("");
                Map<String, Object> params = root.has("params")
                        ? mapper.convertValue(root.get("params"), MAP_TYPE)
                        : Map.of();
                Object result = dispatch(method, params);
                Map<String, Object> response = new LinkedHashMap<>();
                response.put("id", id);
                response.put("ok", true);
                response.put("result", result == null ? Map.of() : result);
                callback.success(mapper.writeValueAsString(response));
            } catch (Throwable error) {
                Throwable cause = GroveService.unwrap(error);
                log.debug("Bridge call failed: {}", cause.toString());
                Map<String, Object> response = new LinkedHashMap<>();
                response.put("id", id);
                response.put("ok", false);
                response.put("error", GroveService.errorOf(cause));
                try {
                    callback.success(mapper.writeValueAsString(response));
                } catch (Exception serialization) {
                    callback.failure(500, "Не получилось собрать ответ.");
                }
            }
        });
        return true;
    }

    @Override
    public void onQueryCanceled(CefBrowser browser, CefFrame frame, long queryId) {
        // The page is allowed to abandon a request; the work either finished or
        // was a fire-and-forget task.
    }

    private Object dispatch(String method, Map<String, Object> params) {
        return switch (method) {
            case "app.bootstrap" -> service.bootstrap();
            case "app.openFolder" -> {
                service.openLauncherFolder();
                yield Map.of();
            }
            case "app.openUrl" -> {
                service.openUrl(text(params, "url"));
                yield Map.of();
            }
            case "app.chooseJava" -> Map.of("path", nullSafe(service.chooseJava()));
            case "app.checkUpdate" -> task(service.checkUpdate());
            case "app.downloadUpdate" -> task(service.downloadUpdate(
                    text(params, "url"), text(params, "fileName")));
            case "app.openUpdate" -> {
                service.openUpdate(text(params, "path"));
                yield Map.of();
            }
            case "app.hide" -> {
                hideAction.run();
                yield Map.of();
            }
            case "app.quit" -> {
                quitAction.run();
                yield Map.of();
            }
            case "app.titleBar" -> {
                titleBarAction.accept(text(params, "tone"));
                yield Map.of();
            }
            case "accounts.list" -> service.accounts();
            case "accounts.microsoft" -> task(service.startMicrosoft());
            case "accounts.elyby" -> task(service.startElyBy(
                    text(params, "login"), text(params, "password")));
            case "accounts.offline" -> service.signInOffline(text(params, "username"));
            case "accounts.setActive" -> {
                service.setActiveAccount(text(params, "uuid"));
                yield Map.of();
            }
            case "accounts.signOut" -> task(service.signOut(text(params, "uuid")));
            case "accounts.refresh" -> task(service.refreshAccount(text(params, "uuid")));
            case "versions.list" -> task(service.loadVersions(bool(params, "refresh")));
            case "loaders.gameVersions" -> task(service.loadLoaderGameVersions(text(params, "loader")));
            case "loaders.versions" -> task(service.loadLoaderVersions(
                    text(params, "loader"), text(params, "gameVersion")));
            case "instances.list" -> service.instances();
            case "instances.get" -> service.instance(text(params, "id"));
            case "instances.create" -> task(service.createInstance(params));
            case "instances.update" -> {
                service.updateInstance(text(params, "id"), params);
                yield Map.of();
            }
            case "instances.delete" -> {
                service.deleteInstance(text(params, "id"));
                yield Map.of();
            }
            case "instances.select" -> {
                service.selectInstance(text(params, "id"));
                yield Map.of();
            }
            case "instances.openFolder" -> {
                service.openFolder(text(params, "id"));
                yield Map.of();
            }
            case "game.launch" -> task(service.launch(text(params, "id")));
            case "game.stop" -> {
                service.stop(text(params, "id"));
                yield Map.of();
            }
            case "game.logs" -> Map.of("lines", service.logs(
                    text(params, "id"),
                    number(params, "lines", 400)
            ));
            case "game.crash" -> service.crash(text(params, "id"));
            case "mods.installed" -> service.installedMods(text(params, "id"));
            case "mods.search" -> task(service.searchMods(params));
            case "mods.versions" -> task(service.modVersions(
                    text(params, "instanceId"), text(params, "projectId"),
                    text(params, "contentType")));
            case "mods.install" -> task(service.installMod(
                    text(params, "instanceId"), text(params, "versionId"),
                    text(params, "contentType"), text(params, "world")));
            case "mods.worlds" -> service.contentWorlds(text(params, "instanceId"));
            case "mods.toggle" -> {
                service.toggleMod(
                        text(params, "instanceId"),
                        firstNonBlank(text(params, "location"), text(params, "fileName")),
                        bool(params, "enabled")
                );
                yield Map.of();
            }
            case "mods.remove" -> {
                service.removeMod(text(params, "instanceId"),
                        firstNonBlank(text(params, "location"), text(params, "fileName")));
                yield Map.of();
            }
            case "modpacks.search" -> task(service.searchModpacks(params));
            case "modpacks.versions" -> task(service.modpackVersions(text(params, "projectId")));
            case "modpacks.install" -> task(service.installModpack(params));
            case "modpacks.choose" -> service.chooseModpackArchive();
            case "modpacks.import" -> task(service.importModpack(text(params, "path")));
            case "modpacks.export" -> task(service.exportModpack(text(params, "id")));
            case "skins.choose" -> service.chooseSkin();
            case "skins.upload" -> task(service.uploadSkin(
                    text(params, "uuid"),
                    text(params, "path"),
                    text(params, "variant")
            ));
            case "skins.reset" -> task(service.clearSkin(text(params, "uuid")));
            case "settings.get" -> service.settings();
            case "settings.save" -> service.saveSettings(params);
            case "settings.appearance" -> service.saveAppearance(params);
            case "system.gpus" -> service.gpus();
            case "java.list" -> service.javas();
            case "java.download" -> task(service.downloadJava(number(params, "major", 21)));
            default -> throw new LauncherException(
                    LauncherException.BAD_INPUT,
                    "Неизвестная команда: " + method,
                    "Обновите лаунчер."
            );
        };
    }

    private static Map<String, Object> task(String taskId) {
        return Map.of("taskId", taskId);
    }

    @Override
    public void event(String type, Object payload) {
        if ("game.log".equals(type) && payload instanceof Map<?, ?> map) {
            Map<String, Object> line = new LinkedHashMap<>();
            line.put("instanceId", map.get("instanceId"));
            line.put("line", map.get("line"));
            logQueue.add(line);
            return;
        }
        send(type, payload);
    }

    private void flushLogs() {
        if (logQueue.isEmpty()) {
            return;
        }
        List<Map<String, Object>> batch = new ArrayList<>(160);
        Map<String, Object> next;
        while (batch.size() < 200 && (next = logQueue.poll()) != null) {
            batch.add(next);
        }
        send("game.log.batch", Map.of("lines", batch));
    }

    private void send(String type, Object payload) {
        CefBrowser current = browser;
        if (current == null) {
            return;
        }
        Map<String, Object> event = new LinkedHashMap<>();
        event.put("type", type);
        event.put("payload", payload);
        String json;
        try {
            json = mapper.writeValueAsString(event);
        } catch (Exception e) {
            log.debug("Could not serialize event {}", type, e);
            return;
        }
        String script = "window.groveEvent(" + json + ");";
        SwingUtilities.invokeLater(() -> {
            try {
                CefBrowser target = browser;
                if (target != null) {
                    target.executeJavaScript(script, origin, 0);
                }
            } catch (RuntimeException e) {
                log.debug("Could not deliver event {}", type, e);
            }
        });
    }

    private static String text(Map<String, Object> params, String key) {
        Object value = params.get(key);
        return value == null ? null : value.toString();
    }

    private static String nullSafe(String value) {
        return value == null ? "" : value;
    }

    private static String firstNonBlank(String first, String second) {
        return first != null && !first.isBlank() ? first : second;
    }

    private static int number(Map<String, Object> params, String key, int fallback) {
        Object value = params.get(key);
        if (value instanceof Number number) {
            return number.intValue();
        }
        if (value instanceof String text) {
            try {
                return Integer.parseInt(text.trim());
            } catch (NumberFormatException e) {
                return fallback;
            }
        }
        return fallback;
    }

    private static boolean bool(Map<String, Object> params, String key) {
        Object value = params.get(key);
        if (value instanceof Boolean flag) {
            return flag;
        }
        return value != null && Boolean.parseBoolean(value.toString());
    }
}
