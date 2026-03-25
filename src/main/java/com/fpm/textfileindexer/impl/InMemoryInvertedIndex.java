package com.fpm.textfileindexer.impl;

import java.nio.file.Path;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

final class InMemoryInvertedIndex {

    private final ConcurrentHashMap<String, ConcurrentHashMap.KeySetView<Path, Boolean>> wordToFiles =
            new ConcurrentHashMap<>();

    private final ConcurrentHashMap<Path, Set<String>> fileToWords =
            new ConcurrentHashMap<>();

    private final Object[] stripes;

    InMemoryInvertedIndex(int stripesCount) {
        if (stripesCount <= 0) throw new IllegalArgumentException("stripesCount must be > 0");
        this.stripes = new Object[stripesCount];
        for (int i = 0; i < stripesCount; i++) stripes[i] = new Object();
    }

    void upsertFileWords(Path file, Set<String> newWords) {
        if (file == null) throw new IllegalArgumentException("file is null");
        if (newWords == null) throw new IllegalArgumentException("newWords is null");

        Object lock = stripes[(file.hashCode() & 0x7fffffff) % stripes.length];
        synchronized (lock) {
            Set<String> oldWords = fileToWords.get(file);
            if (oldWords == null) oldWords = Set.of();
            for (String w : oldWords) {
                if (!newWords.contains(w)) {
                    ConcurrentHashMap.KeySetView<Path, Boolean> files = wordToFiles.get(w);
                    if (files != null) {
                        files.remove(file);
                        if (files.isEmpty()) {
                            wordToFiles.remove(w, files);
                        }
                    }
                }
            }
            for (String w : newWords) {
                if (!oldWords.contains(w)) {
                    wordToFiles.computeIfAbsent(w, __ -> ConcurrentHashMap.newKeySet()).add(file);
                }
            }

            fileToWords.put(file, Set.copyOf(newWords));
        }
    }

    void removeFile(Path file) {
        if (file == null) throw new IllegalArgumentException("file is null");
        Object lock = stripes[(file.hashCode() & 0x7fffffff) % stripes.length];
        synchronized (lock) {
            Set<String> oldWords = fileToWords.remove(file);
            if (oldWords == null) return;
            for (String w : oldWords) {
                ConcurrentHashMap.KeySetView<Path, Boolean> files = wordToFiles.get(w);
                if (files != null) {
                    files.remove(file);
                    if (files.isEmpty()) {
                        wordToFiles.remove(w, files);
                    }
                }
            }
        }
    }

    void removeFilesUnder(Path dir) {
        if (dir == null) throw new IllegalArgumentException("dir is null");
        Path normalized = dir.toAbsolutePath().normalize();
        for (Path file : fileToWords.keySet()) {
            if (file.startsWith(normalized)) {
                removeFile(file);
            }
        }
    }

    Set<Path> search(String wordLower) {
        if (wordLower == null) throw new IllegalArgumentException("wordLower is null");
        ConcurrentHashMap.KeySetView<Path, Boolean> files = wordToFiles.get(wordLower);
        if (files == null || files.isEmpty()) return Set.of();
        return Set.copyOf(files);
    }
}
