package com.example.ai.knowledge;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Splits markdown/plain text into section-aware chunks with sentence-aware overlap.
 * Headings (# / ## / ###) start a new section and become the chunk's section label.
 */
@Component
public class TextChunker {

    public record Chunk(String section, String content) {
    }

    private static final Pattern HEADING = Pattern.compile("^#{1,6}\\s+.*");
    private static final Pattern SENTENCE_SPLIT = Pattern.compile("(?<=[。！？；!?;\\n])");

    public List<Chunk> chunk(String rawText, int chunkSize, int overlap) {
        List<Chunk> result = new ArrayList<>();
        if (rawText == null || rawText.isBlank()) {
            return result;
        }
        int size = Math.max(120, chunkSize);
        int ov = Math.max(0, Math.min(overlap, size / 2));
        String text = rawText.replace("\r\n", "\n").replace('\r', '\n').replace("\uFEFF", "").trim();
        String currentSection = null;
        StringBuilder body = new StringBuilder();
        for (String line : text.split("\n", -1)) {
            String trimmed = line.trim();
            if (HEADING.matcher(trimmed).matches()) {
                flushSection(result, currentSection, body.toString(), size, ov);
                body.setLength(0);
                currentSection = trimmed.replaceFirst("^#{1,6}\\s+", "").trim();
            } else {
                body.append(line).append('\n');
            }
        }
        flushSection(result, currentSection, body.toString(), size, ov);
        return result;
    }

    private void flushSection(List<Chunk> out, String section, String raw, int size, int overlap) {
        String normalized = raw.replaceAll("\\n{3,}", "\n\n").trim();
        if (normalized.isEmpty()) {
            return;
        }
        normalized = normalized.replace("**", "");
        String label = section == null || section.isBlank() ? "正文" : section;
        for (String piece : splitSection(normalized, size, overlap)) {
            if (!piece.isBlank()) {
                out.add(new Chunk(label, piece));
            }
        }
    }

    private List<String> splitSection(String text, int size, int overlap) {
        List<String> chunks = new ArrayList<>();
        if (text.length() <= size) {
            chunks.add(text);
            return chunks;
        }
        List<String> sentences = new ArrayList<>();
        for (String part : SENTENCE_SPLIT.split(text)) {
            String s = part.trim();
            if (!s.isEmpty()) {
                sentences.add(s);
            }
        }
        StringBuilder cur = new StringBuilder();
        for (String s : sentences) {
            if (s.length() > size) {
                if (cur.length() > 0) {
                    chunks.add(cur.toString().trim());
                    cur.setLength(0);
                }
                int step = Math.max(1, size - overlap);
                for (int i = 0; i < s.length(); i += step) {
                    int end = Math.min(s.length(), i + size);
                    String piece = s.substring(i, end).trim();
                    if (!piece.isEmpty()) {
                        chunks.add(piece);
                    }
                    if (end >= s.length()) {
                        break;
                    }
                }
                continue;
            }
            if (cur.length() > 0 && cur.length() + s.length() + 1 > size) {
                String prev = cur.toString().trim();
                chunks.add(prev);
                cur.setLength(0);
                if (overlap > 0) {
                    String tail = prev.length() > overlap ? prev.substring(prev.length() - overlap) : prev;
                    int cut = tail.indexOf('。');
                    if (cut >= 0 && cut + 1 < tail.length()) {
                        tail = tail.substring(cut + 1);
                    }
                    String trimmedTail = tail.trim();
                    if (!trimmedTail.isEmpty()) {
                        cur.append(trimmedTail).append("\n");
                    }
                }
            }
            cur.append(s);
            if (!s.endsWith("\n")) {
                cur.append("\n");
            }
        }
        if (cur.length() > 0) {
            String last = cur.toString().trim();
            if (!last.isEmpty() && (chunks.isEmpty() || !chunks.get(chunks.size() - 1).equals(last))) {
                chunks.add(last);
            }
        }
        return chunks;
    }
}
