package com.fpm.textfileindexer.cli;

import com.fpm.textfileindexer.api.TextFileIndexer;
import com.fpm.textfileindexer.api.TextFileIndexerBuilder;

import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Scanner;

public final class Main {

    public static void main(String[] args) {

        try (TextFileIndexer indexer = new TextFileIndexerBuilder().build()) {
            runRepl(indexer);
        }
    }

    private static void runRepl(TextFileIndexer indexer) {

        System.out.println("TextFileIndexer CLI");
        System.out.println("Commands: add <path> | search <word> | exit");

        try (Scanner sc = new Scanner(System.in)) {
            while (true) {
                System.out.print("> ");
                if (!sc.hasNextLine()) return;
                String line = sc.nextLine().trim();
                if (line.isEmpty()) continue;

                String[] parts = line.split("\\s+", 2);
                String cmd = parts[0].toLowerCase(Locale.ROOT);
                String arg = parts.length > 1 ? parts[1].trim() : "";

                switch (cmd) {
                    case "exit", "quit" -> {
                        return;
                    }
                    case "add" -> {
                        if (arg.isEmpty()) {
                            System.out.println("Usage: add <path>");
                            continue;
                        }
                        Path p = Path.of(arg);
                        indexer.addPath(p);
                        System.out.println("Added: " + p.toAbsolutePath().normalize());
                    }
                    case "search" -> {
                        if (arg.isEmpty()) {
                            System.out.println("Usage: search <word>");
                            continue;
                        }
                        List<Path> files = indexer.search(arg);
                        if (files.isEmpty()) {
                            System.out.println("(no matches)");
                        } else {
                            for (Path f : files) System.out.println(f);
                        }
                    }
                    default -> System.out.println("Unknown command: " + cmd);
                }
            }
        }
    }
}
