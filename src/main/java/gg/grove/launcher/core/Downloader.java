package gg.grove.launcher.core;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Downloads are the slowest part of a first launch, so they run in parallel,
 * resume through a temporary file, and are checked before they are trusted.
 */
public final class Downloader {

    private static final int ATTEMPTS = 3;
    private static final int BUFFER = 64 * 1024;

    private final HttpClient client;
    private final ExecutorService io;
    private final String userAgent;

    public Downloader(HttpClient client, ExecutorService io, String userAgent) {
        this.client = Objects.requireNonNull(client, "client");
        this.io = Objects.requireNonNull(io, "io");
        this.userAgent = Objects.requireNonNull(userAgent, "userAgent");
    }

    public CompletableFuture<Path> download(DownloadTask task, ProgressListener listener) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                downloadSync(task, listener);
                return task.target();
            } catch (Exception e) {
                throw new CompletionException(e);
            }
        }, io);
    }

    public CompletableFuture<Void> downloadAll(List<DownloadTask> tasks, int concurrency, ProgressListener listener) {
        return downloadAll(tasks, concurrency, "files", listener);
    }

    public CompletableFuture<Void> downloadAll(
            List<DownloadTask> tasks,
            int concurrency,
            String stage,
            ProgressListener listener
    ) {
        if (tasks.isEmpty()) {
            listener.onProgress(stage, 1, 1, "Всё уже на месте");
            return CompletableFuture.completedFuture(null);
        }
        int total = tasks.size();
        AtomicInteger done = new AtomicInteger();
        AtomicLong lastReport = new AtomicLong(0);
        Semaphore permits = new Semaphore(Math.max(1, concurrency));

        List<CompletableFuture<Void>> futures = tasks.stream()
                .map(task -> CompletableFuture.runAsync(() -> {
                    try {
                        permits.acquire();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw new CompletionException(e);
                    }
                    try {
                        downloadSync(task, listener);
                        int finished = done.incrementAndGet();
                        long now = System.nanoTime();
                        long previous = lastReport.get();
                        if (finished == total || now - previous > 120_000_000L) {
                            if (lastReport.compareAndSet(previous, now) || finished == total) {
                                listener.onProgress(stage, finished, total, task.label());
                            }
                        }
                    } catch (Exception e) {
                        throw new CompletionException(e);
                    } finally {
                        permits.release();
                    }
                }, io))
                .toList();

        return CompletableFuture.allOf(futures.toArray(CompletableFuture[]::new));
    }

    private void downloadSync(DownloadTask task, ProgressListener listener) throws Exception {
        Path target = task.target();
        if (isUsable(target, task)) {
            return;
        }
        Files.createDirectories(target.getParent());
        Path partial = target.resolveSibling(target.getFileName() + ".part");

        Exception last = null;
        for (int attempt = 1; attempt <= ATTEMPTS; attempt++) {
            try {
                Files.deleteIfExists(partial);
                HttpRequest request = HttpRequest.newBuilder(task.uri())
                        .timeout(Duration.ofMinutes(10))
                        .header("User-Agent", userAgent)
                        .GET()
                        .build();
                HttpResponse<InputStream> response = client.send(request, HttpResponse.BodyHandlers.ofInputStream());
                if (response.statusCode() < 200 || response.statusCode() >= 300) {
                    response.body().close();
                    throw new IOException("HTTP " + response.statusCode() + " for " + task.uri());
                }

                MessageDigest sha1 = digest("SHA-1");
                MessageDigest sha512 = digest("SHA-512");
                try (InputStream input = response.body();
                     var output = Files.newOutputStream(partial)) {
                    byte[] buffer = new byte[BUFFER];
                    int read;
                    while ((read = input.read(buffer)) >= 0) {
                        output.write(buffer, 0, read);
                        if (sha1 != null) {
                            sha1.update(buffer, 0, read);
                        }
                        if (sha512 != null) {
                            sha512.update(buffer, 0, read);
                        }
                    }
                }

                if (task.size() > 0 && Files.size(partial) != task.size()) {
                    throw new IOException("Size mismatch for " + task.label());
                }
                if (task.sha1() != null && sha1 != null
                        && !HexFormat.of().formatHex(sha1.digest()).equalsIgnoreCase(task.sha1())) {
                    throw new IOException("SHA-1 mismatch for " + task.label());
                }
                if (task.sha512() != null && sha512 != null
                        && !HexFormat.of().formatHex(sha512.digest()).equalsIgnoreCase(task.sha512())) {
                    throw new IOException("SHA-512 mismatch for " + task.label());
                }

                move(partial, target);
                return;
            } catch (Exception e) {
                last = e;
                listener.onLog("Повтор загрузки " + task.label() + ": " + e.getMessage());
                try {
                    Thread.sleep(400L * attempt);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw interrupted;
                }
            }
        }
        Files.deleteIfExists(partial);
        throw last == null ? new IOException("Download failed: " + task.label()) : last;
    }

    private static boolean isUsable(Path target, DownloadTask task) throws IOException {
        if (!Files.isRegularFile(target)) {
            return false;
        }
        if (task.size() > 0 && Files.size(target) != task.size()) {
            return false;
        }
        if (task.sha1() != null && task.size() <= 0) {
            return Hash.file("SHA-1", target).equalsIgnoreCase(task.sha1());
        }
        return true;
    }

    private static MessageDigest digest(String algorithm) {
        try {
            return MessageDigest.getInstance(algorithm);
        } catch (NoSuchAlgorithmException e) {
            return null;
        }
    }

    private static void move(Path from, Path to) throws IOException {
        try {
            Files.move(from, to, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(from, to, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
