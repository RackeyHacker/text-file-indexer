package com.fpm.textfileindexer.api;

import java.io.Closeable;
import java.nio.file.Path;
import java.util.List;

public interface TextFileIndexer extends Closeable {

    void addPath(Path path);

    List<Path> search(String word);

    @Override
    void close();
}
