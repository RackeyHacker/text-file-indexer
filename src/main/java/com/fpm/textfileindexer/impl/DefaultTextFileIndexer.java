package com.fpm.textfileindexer.impl;

import com.fpm.textfileindexer.api.TextFileIndexer;
import com.fpm.textfileindexer.api.WordTokenizer;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardWatchEventKinds;
import java.nio.file.WatchEvent;
import java.nio.file.WatchKey;
import java.nio.file.WatchService;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

public final class DefaultTextFileIndexer implements TextFileIndexer {
    private static final long MAX_FILE_BYTES = 2L * 1024L * 1024L;

    private final WordTokenizer tokenizer;
    private final InMemoryInvertedIndex index = new InMemoryInvertedIndex(256);

    private final ThreadPoolExecutor indexingPool = (ThreadPoolExecutor) Executors.newFixedThreadPool(
            Math.max(2, Runtime.getRuntime().availableProcessors() / 2),
            r -> {
                Thread t = new Thread(r, "indexing-pool");
                t.setDaemon(true);
                return t;
            }
    );

    private final WatchService watchService;
    private final Thread watcherThread;

    private final ConcurrentHashMap<WatchKey, Path> watchKeys = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Path, Boolean> watchedDirs = new ConcurrentHashMap<>();

    private volatile boolean closed = false;

    public DefaultTextFileIndexer(WordTokenizer tokenizer) {
        if (tokenizer == null) throw new IllegalArgumentException("tokenizer is null");
        this.tokenizer = tokenizer;

        try {
            this.watchService = Path.of(".").getFileSystem().newWatchService();
        } catch (IOException e) {
            throw new IllegalStateException("Failed to create WatchService", e);
        }

        this.watcherThread = new Thread(this::watchLoop, "fs-watcher");
        this.watcherThread.setDaemon(true);
        this.watcherThread.start();
    }

    @Override
    public void addPath(Path path) {
        if (path == null) throw new IllegalArgumentException("path is null");
        Path normalized = path.toAbsolutePath().normalize();
        if (Files.isDirectory(normalized)) {
            addDirectoryRecursive(normalized);
        } else {
            scheduleIndexFile(normalized);
            Path parent = normalized.getParent();
            if (parent != null) watchDirectory(parent);
        }
    }

    @Override
    public List<Path> search(String word) {
        if (word == null) throw new IllegalArgumentException("word is null");
        String w = word.trim().toLowerCase(Locale.ROOT);
        if (w.isEmpty()) return List.of();
        return index.search(w).stream().sorted(Comparator.comparing(Path::toString)).toList();
    }

    @Override
    public void close() {
        closed = true;
        try {
            watchService.close();
        } catch (IOException ignored) {
        }
        watcherThread.interrupt();

        indexingPool.shutdown();
        try {
            indexingPool.awaitTermination(5, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            indexingPool.shutdownNow();
        }
    }

    private void addDirectoryRecursive(Path dir) {
        watchDirectory(dir);
        try {
            Files.walkFileTree(dir, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult preVisitDirectory(Path d, BasicFileAttributes attrs) {
                    watchDirectory(d);
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                    scheduleIndexFile(file);
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException e) {
            throw new IllegalStateException("Failed to scan directory: " + dir, e);
        }
    }

    private void scheduleIndexFile(Path file) {
        if (closed) return;
        indexingPool.submit(() -> indexFileIfText(file));
    }

    private void indexFileIfText(Path file) {
        if (closed) return;

        try {
            if (!Files.exists(file) || Files.isDirectory(file)) {
                index.removeFile(file);
                return;
            }
            long size = Files.size(file);
            if (size < 0 || size > MAX_FILE_BYTES) {
                index.removeFile(file);
                return;
            }

            byte[] bytes = Files.readAllBytes(file);
            if (containsZeroByte(bytes)) {
                index.removeFile(file);
                return;
            }

            String content = decodeUtf8(bytes);
            List<String> tokens = tokenizer.tokenize(content);
            Set<String> unique = new HashSet<>(tokens);
            index.upsertFileWords(file, unique);
        } catch (IOException | RuntimeException e) {
            index.removeFile(file);
        }
    }

    private static boolean containsZeroByte(byte[] bytes) {
        for (byte b : bytes) {
            if (b == 0) return true;
        }
        return false;
    }

    private static String decodeUtf8(byte[] bytes) throws CharacterCodingException {
        CharsetDecoder decoder = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
        return decoder.decode(ByteBuffer.wrap(bytes)).toString();
    }

    private void watchDirectory(Path dir) {
        if (dir == null) return;
        Path normalized = dir.toAbsolutePath().normalize();
        if (!Files.isDirectory(normalized)) return;
        if (watchedDirs.putIfAbsent(normalized, Boolean.TRUE) != null) return;

        try {
            WatchKey key = normalized.register(
                    watchService,
                    StandardWatchEventKinds.ENTRY_CREATE,
                    StandardWatchEventKinds.ENTRY_MODIFY,
                    StandardWatchEventKinds.ENTRY_DELETE
            );
            watchKeys.put(key, normalized);
        } catch (IOException e) {
        }
    }

    private void watchLoop() {
        while (!closed) {
            WatchKey key;
            try {
                key = watchService.take();
            } catch (InterruptedException e) {
                if (closed) return;
                continue;
            } catch (RuntimeException e) {
                if (closed) return;
                continue;
            }

            Path dir = watchKeys.get(key);
            if (dir != null) {
                for (WatchEvent<?> event : key.pollEvents()) {
                    WatchEvent.Kind<?> kind = event.kind();
                    if (kind == StandardWatchEventKinds.OVERFLOW) continue;

                    Object ctx = event.context();
                    if (!(ctx instanceof Path relative)) continue;
                    Path child = dir.resolve(relative);

                    if (kind == StandardWatchEventKinds.ENTRY_DELETE) {
                        Path normalizedChild = child.toAbsolutePath().normalize();
                        index.removeFile(normalizedChild);
                        index.removeFilesUnder(normalizedChild);
                        continue;
                    }

                    if (Files.isDirectory(child)) {
                        addDirectoryRecursive(child);
                    } else {
                        scheduleIndexFile(child);
                    }
                }
            }

            boolean valid = key.reset();
            if (!valid) {
                Path removed = watchKeys.remove(key);
                if (removed != null) {
                    watchedDirs.remove(removed);
                    index.removeFilesUnder(removed);
                }
            }
        }
    }
}
