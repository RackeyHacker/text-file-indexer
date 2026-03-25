package com.fpm.textfileindexer.api;

import com.fpm.textfileindexer.impl.DefaultTextFileIndexer;
import com.fpm.textfileindexer.impl.SimpleWordTokenizer;

public final class TextFileIndexerBuilder {

    private WordTokenizer tokenizer = new SimpleWordTokenizer();

    public TextFileIndexerBuilder tokenizer(WordTokenizer tokenizer) {
        if (tokenizer == null) throw new IllegalArgumentException("tokenizer is null");
        this.tokenizer = tokenizer;
        return this;
    }

    public TextFileIndexer build() {
        return new DefaultTextFileIndexer(tokenizer);
    }
}
