package com.fpm.textfileindexer.api;

import java.util.List;

public interface WordTokenizer {

    List<String> tokenize(CharSequence text);
}
