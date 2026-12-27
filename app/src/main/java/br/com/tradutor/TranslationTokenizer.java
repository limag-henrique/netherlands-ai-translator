package br.com.tradutor;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

final class TranslationTokenizer {
    static final int PAD = 0;
    static final int EOS = 1;
    static final int BOS = 2;
    private static final int UNKNOWN = 3;
    private static final char SPACE = '▁';

    private static final Map<String, String> FLORES = Map.of(
        "pt", "por_Latn",
        "nl", "nld_Latn",
        "en", "eng_Latn",
        "fr", "fra_Latn",
        "de", "deu_Latn"
    );

    private final Map<String, Integer> ids = new HashMap<>(140_000);
    private final Map<Integer, String> pieces = new HashMap<>(140_000);
    private final Map<String, Integer> ranks = new HashMap<>(260_000);

    TranslationTokenizer(InputStream table) throws IOException {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(table, StandardCharsets.UTF_8), 65_536)) {
            String row;
            int rank = 0;
            while ((row = reader.readLine()) != null) {
                if (row.startsWith("M\t")) {
                    int second = row.indexOf('\t', 2);
                    if (second > 2) {
                        ranks.put(row.substring(2, second) + " " + row.substring(second + 1), rank++);
                    }
                    continue;
                }
                int tab = row.indexOf('\t');
                if (tab < 0) continue;
                int id = Integer.parseInt(row.substring(0, tab));
                String piece = unescape(row.substring(tab + 1));
                ids.put(piece, id);
                pieces.put(id, piece);
            }
        }
    }

    private static String unescape(String raw) {
        if (raw.indexOf('\\') < 0) return raw;
        StringBuilder out = new StringBuilder(raw.length());
        for (int i = 0; i < raw.length(); i++) {
            char ch = raw.charAt(i);
            if (ch == '\\' && i + 1 < raw.length()) {
                char next = raw.charAt(++i);
                if (next == 'n') out.append('\n');
                else if (next == 'r') out.append('\r');
                else if (next == 't') out.append('\t');
                else if (next == '\\') out.append('\\');
                else {
                    out.append('\\');
                    out.append(next);
                }
            } else {
                out.append(ch);
            }
        }
        return out.toString();
    }

    int sourceLanguage(String code) {
        return specialTag("<src=" + flores(code) + ">");
    }

    int targetLanguage(String code) {
        return specialTag("<tgt=" + flores(code) + ">");
    }

    private static String flores(String code) {
        String tag = FLORES.get(code);
        if (tag == null) throw new IllegalArgumentException("Idioma indisponível: " + code);
        return tag;
    }

    private int specialTag(String tag) {
        Integer id = ids.get(tag);
        if (id == null) throw new IllegalArgumentException("Tag indisponível: " + tag);
        return id;
    }

    List<Integer> encode(String text) {
        if (text == null || text.isEmpty()) return List.of();
        String replaced = text.replace(' ', SPACE);
        List<Integer> result = new ArrayList<>();
        int len = replaced.length();
        int start = 0;
        for (int i = 1; i < len; i++) {
            if (replaced.charAt(i) == SPACE) {
                encodeChunk(replaced.substring(start, i), result);
                start = i;
            }
        }
        encodeChunk(replaced.substring(start, len), result);
        return result;
    }

    private void encodeChunk(String chunk, List<Integer> out) {
        if (chunk.isEmpty()) return;
        Integer exact = ids.get(chunk);
        if (exact != null) {
            out.add(exact);
            return;
        }
        List<String> tokens = new ArrayList<>(chunk.length());
        chunk.codePoints().forEach(cp -> tokens.add(new String(Character.toChars(cp))));
        merge(tokens);
        for (String token : tokens) {
            Integer id = ids.get(token);
            if (id != null) {
                out.add(id);
            } else {
                byte[] utf8 = token.getBytes(StandardCharsets.UTF_8);
                for (byte b : utf8) {
                    String hex = String.format(Locale.ROOT, "<0x%02X>", b & 0xff);
                    out.add(ids.getOrDefault(hex, UNKNOWN));
                }
            }
        }
    }

    static List<String> splitWhitespace(String text) {
        List<String> words = new ArrayList<>();
        int length = text.length();
        int start = -1;
        for (int i = 0; i < length; ) {
            int cp = text.codePointAt(i);
            int chars = Character.charCount(cp);
            if (Character.isWhitespace(cp) || cp == 0x00A0 || cp == 0x202F || cp == 0xFEFF) {
                if (start >= 0) {
                    words.add(text.substring(start, i));
                    start = -1;
                }
            } else if (start < 0) {
                start = i;
            }
            i += chars;
        }
        if (start >= 0) words.add(text.substring(start));
        return words;
    }

    private void merge(List<String> tokens) {
        while (tokens.size() > 1) {
            int best = -1;
            int bestRank = Integer.MAX_VALUE;
            for (int i = 0; i + 1 < tokens.size(); i++) {
                Integer rank = ranks.get(tokens.get(i) + " " + tokens.get(i + 1));
                if (rank != null && rank < bestRank) {
                    best = i;
                    bestRank = rank;
                }
            }
            if (best < 0) break;
            tokens.set(best, tokens.get(best) + tokens.remove(best + 1));
        }
    }

    boolean startsWord(int token) {
        String piece = pieces.get(token);
        return piece != null && !piece.isEmpty() && piece.charAt(0) == SPACE;
    }

    String decode(List<Integer> output) {
        StringBuilder result = new StringBuilder();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        for (int token : output) {
            if (token <= UNKNOWN) continue;
            String piece = pieces.get(token);
            if (piece == null) continue;
            if (piece.startsWith("<src=") || piece.startsWith("<tgt=")) continue;
            if (piece.length() == 6 && piece.startsWith("<0x") && piece.endsWith(">")) {
                bytes.write(Integer.parseInt(piece.substring(3, 5), 16));
            } else {
                if (bytes.size() > 0) {
                    result.append(bytes.toString(StandardCharsets.UTF_8));
                    bytes.reset();
                }
                result.append(piece.replace(SPACE, ' '));
            }
        }
        if (bytes.size() > 0) {
            result.append(bytes.toString(StandardCharsets.UTF_8));
        }
        return result.toString().strip();
    }
}
