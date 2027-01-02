package com.aurora.rag;

import java.util.ArrayList;
import java.util.List;

final class ArticleChunks {
    private static final int LIMIT = 800;
    private static final int OVERLAP = 100;

    static List<String> split(String body) {
        List<String> parts = new ArrayList<>();
        if (body == null) return parts;
        String text = body.replace("\r\n", "\n").replace('\r', '\n');
        for (int start = 0; start < text.length();) {
            int end = Math.min(start + LIMIT, text.length());
            if (end < text.length()) {
                // Prefer a heading, paragraph, line or sentence in the second half.
                for (String boundary : new String[]{"\n#", "\n\n", "\n", "。", ". "}) {
                    int cut = text.lastIndexOf(boundary, end - boundary.length());
                    if (cut >= start + LIMIT / 2) {
                        end = cut + 1;
                        break;
                    }
                }
                if (Character.isLowSurrogate(text.charAt(end))) end--;
            }
            String part = text.substring(start, end).trim();
            if (!part.isEmpty()) parts.add(part);
            if (end == text.length()) break;
            start = end - OVERLAP;
            if (Character.isLowSurrogate(text.charAt(start))) start--;
        }
        return parts;
    }
}
