package com.technova.tagstudio.service;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Splits knowledge documents into overlapping, heading-aware text chunks for RAG embedding and retrieval.
 */
@Component
public class TextChunker {

    public static final int DEFAULT_CHUNK_SIZE = 700;
    public static final int DEFAULT_OVERLAP = 120;
    private static final Pattern MARKDOWN_HEADING = Pattern.compile("^#{1,6}\\s+.*");

    public List<String> chunk(String content) {
        return chunk(content, DEFAULT_CHUNK_SIZE, DEFAULT_OVERLAP);
    }

    public List<String> chunk(String content, int maxChars, int overlapChars) {
        if (maxChars <= 0) {
            throw new IllegalArgumentException("maxChars must be strictly positive.");
        }
        int effectiveOverlap = Math.max(0, overlapChars);
        List<String> chunks = new ArrayList<>();
        if (content == null || content.isBlank()) {
            return chunks;
        }

        String normalized = content.replace("\r\n", "\n").replace("\r", "\n").trim();
        if (normalized.length() <= maxChars) {
            chunks.add(normalized);
            return chunks;
        }

        String[] paragraphs = normalized.split("\\n{2,}");
        StringBuilder current = new StringBuilder();
        String activeHeading = "";

        for (String rawPara : paragraphs) {
            String para = rawPara.trim();
            if (para.isEmpty()) continue;

            String firstLine = para.split("\\n", 2)[0].trim();
            boolean isHeadingPara = isMarkdownHeading(firstLine);

            if (current.length() > 0 && current.length() + para.length() + 2 > maxChars) {
                String finalized = current.toString().trim();
                chunks.add(finalized);

                current.setLength(0);
                // Preserve tail overlap for semantic continuity across boundaries using the previous section's heading
                if (effectiveOverlap > 0 && finalized.length() > effectiveOverlap) {
                    int start = Math.max(0, finalized.length() - effectiveOverlap);
                    int spaceIdx = finalized.indexOf(' ', start);
                    String tail = (spaceIdx > 0 && spaceIdx < finalized.length() - 10)
                            ? finalized.substring(spaceIdx + 1)
                            : finalized.substring(start);
                    if (!activeHeading.isEmpty() && !tail.contains(activeHeading)) {
                        current.append(activeHeading).append("\n");
                    }
                    current.append(tail).append("\n\n");
                } else if (!activeHeading.isEmpty() && !isHeadingPara) {
                    current.append(activeHeading).append("\n");
                }
            }

            if (isHeadingPara) {
                activeHeading = firstLine;
            }

            if (para.length() > maxChars) {
                // Hard-split oversized single paragraph on word boundaries
                int idx = 0;
                while (idx < para.length()) {
                    int end = Math.min(para.length(), idx + maxChars);
                    if (end < para.length()) {
                        int lastSpace = para.lastIndexOf(' ', end);
                        if (lastSpace > idx + maxChars / 2) {
                            end = lastSpace;
                        }
                    }
                    String slice = para.substring(idx, end).trim();
                    if (!slice.isEmpty()) {
                        chunks.add(slice);
                    }
                    if (end >= para.length()) {
                        break;
                    }
                    int nextIdx = end - Math.min(effectiveOverlap, maxChars / 4);
                    idx = (nextIdx > idx) ? nextIdx : end;
                }
            } else {
                if (current.length() > 0) {
                    current.append("\n\n");
                }
                current.append(para);
            }
        }

        if (current.length() > 0) {
            chunks.add(current.toString().trim());
        }

        return chunks;
    }

    public int estimateTokens(String text) {
        if (text == null || text.isBlank()) return 0;
        return Math.max(1, (int) Math.ceil(text.length() / 4.0));
    }

    private boolean isMarkdownHeading(String line) {
        return line != null && MARKDOWN_HEADING.matcher(line).matches();
    }
}
