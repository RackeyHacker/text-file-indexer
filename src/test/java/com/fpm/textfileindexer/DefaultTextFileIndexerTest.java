package com.fpm.textfileindexer;

import com.fpm.textfileindexer.api.TextFileIndexer;
import com.fpm.textfileindexer.api.TextFileIndexerBuilder;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class DefaultTextFileIndexerTest {

    @Test
    void indexesTxtFilesAndSearchWorks(@TempDir Path dir) throws IOException {
        Path a = dir.resolve("a.txt");
        Path b = dir.resolve("b.txt");
        Path c = dir.resolve("c.md");

        Files.writeString(a, "Hello world", StandardCharsets.UTF_8);
        Files.writeString(b, "world of java", StandardCharsets.UTF_8);
        Files.writeString(c, "world", StandardCharsets.UTF_8);

        try (TextFileIndexer idx = new TextFileIndexerBuilder().build()) {
            idx.addPath(dir);
            awaitCondition(2, TimeUnit.SECONDS, () -> idx.search("world").equals(List.of(a, b, c)));

            List<Path> res = idx.search("world");
            assertEquals(List.of(a, b, c), res);
        }
    }

    @Test
    void tracksFileModification(@TempDir Path dir) throws IOException {
        Path a = dir.resolve("a.txt");
        Files.writeString(a, "alpha", StandardCharsets.UTF_8);

        try (TextFileIndexer idx = new TextFileIndexerBuilder().build()) {
            idx.addPath(dir);
            awaitCondition(2, TimeUnit.SECONDS, () -> idx.search("alpha").equals(List.of(a)));
            assertEquals(List.of(a), idx.search("alpha"));
            assertTrue(idx.search("beta").isEmpty());

            Files.writeString(a, "beta", StandardCharsets.UTF_8);

            awaitCondition(3, TimeUnit.SECONDS, () -> idx.search("beta").equals(List.of(a)));

            assertTrue(idx.search("alpha").isEmpty());
            assertEquals(List.of(a), idx.search("beta"));
        }
    }

    @Test
    void tracksDirectoryDeletion(@TempDir Path dir) throws IOException {
        Path sub = dir.resolve("sub");
        Files.createDirectories(sub);
        Path a = sub.resolve("a.txt");
        Files.writeString(a, "hello", StandardCharsets.UTF_8);

        try (TextFileIndexer idx = new TextFileIndexerBuilder().build()) {
            idx.addPath(dir);
            awaitCondition(2, TimeUnit.SECONDS, () -> idx.search("hello").equals(List.of(a)));

            deleteRecursively(sub);

            awaitCondition(5, TimeUnit.SECONDS, () -> idx.search("hello").isEmpty());
        }
    }

    private static void deleteRecursively(Path root) throws IOException {
        if (!Files.exists(root)) return;
        Files.walk(root)
                .sorted((p1, p2) -> p2.getNameCount() - p1.getNameCount())
                .forEach(p -> {
                    try {
                        Files.deleteIfExists(p);
                    } catch (IOException e) {
                        throw new RuntimeException(e);
                    }
                });
    }

    private static void awaitCondition(long timeout, TimeUnit unit, Condition condition) {
        long deadline = System.nanoTime() + unit.toNanos(timeout);
        AssertionError last = null;
        while (System.nanoTime() < deadline) {
            try {
                if (condition.ok()) return;
            } catch (AssertionError e) {
                last = e;
            }
            try {
                Thread.sleep(30);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        if (last != null) throw last;
        throw new AssertionError("Condition was not met within timeout");
    }

    @FunctionalInterface
    private interface Condition {
        boolean ok();
    }
}

