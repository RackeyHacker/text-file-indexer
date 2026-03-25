package com.fpm.textfileindexer.impl;

import com.fpm.textfileindexer.api.WordTokenizer;

import java.util.ArrayList;
import java.util.List;

public final class SimpleWordTokenizer implements WordTokenizer {

    @Override
    public List<String> tokenize(CharSequence text) {
        if (text == null || text.isEmpty()) return List.of();

        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();

        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (Character.isLetterOrDigit(c) || c == '_') {
                cur.append(Character.toLowerCase(c));
            } else if (!cur.isEmpty()) {
                out.add(cur.toString());
                cur.setLength(0);
            }
        }
        if (!cur.isEmpty()) out.add(cur.toString());
        return out;
    }
}
