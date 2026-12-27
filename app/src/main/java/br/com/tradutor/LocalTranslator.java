package br.com.tradutor;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.LongBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.regex.Pattern;

final class LocalTranslator implements AutoCloseable {
    private static final int INPUT_LIMIT = 192;
    private static final int OUTPUT_LIMIT = 320;
    private static final int DECODER_LAYERS = 6;
    private static final int KV_HEADS = 1;
    private static final int CACHE_CAPACITY = 512;
    private static final int HEAD_DIM = 256;
    private static final long[] SELF_CACHE_SHAPE = {DECODER_LAYERS, 1, KV_HEADS, CACHE_CAPACITY, HEAD_DIM};
    private static final int SELF_CACHE_FLOATS = DECODER_LAYERS * KV_HEADS * CACHE_CAPACITY * HEAD_DIM;

    private static final Pattern DUTCH_PLATFORM = Pattern.compile("spoor\\s*([0-9]+[a-z]?)", Pattern.CASE_INSENSITIVE);
    private static final Pattern DUTCH_PLATFORM_IN_TEXT = Pattern.compile("\\bspoor\\s*([0-9]+[a-z]?)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern PORTUGUESE_TRACK = Pattern.compile(
        "\\b(?:pista|via|trilho|trilha|faixa|rail|linha|ferro|estação|trajetória|spoor)\\s*([0-9]+[a-z]?)\\b",
        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern NUMBER = Pattern.compile("[0-9]+");
    private static final Pattern WORD_SPLIT = Pattern.compile("[\\p{L}\\p{N}]+");
    private static final Map<String, Set<String>> NEGATIONS = Map.of(
        "pt", Set.of("não", "nao", "nunca", "jamais", "nenhum", "nenhuma", "nada", "nem", "sem"),
        "nl", Set.of("geen", "niet", "nooit", "niemand", "niets", "zonder"),
        "en", Set.of("no", "not", "never", "none", "nobody", "nothing", "without"),
        "fr", Set.of("ne", "pas", "jamais", "aucun", "aucune", "rien", "personne", "sans"),
        "de", Set.of("nicht", "kein", "keine", "keinen", "keinem", "keiner", "nie", "niemals", "nichts", "ohne")
    );

    private final OrtEnvironment environment = OrtEnvironment.getEnvironment();
    private final OrtSession encoder;
    private final OrtSession decoder;
    private final TranslationTokenizer tokenizer;
    private final FloatBuffer zeroSelfCache = ByteBuffer.allocateDirect(SELF_CACHE_FLOATS * Float.BYTES)
        .order(ByteOrder.nativeOrder()).asFloatBuffer();
    private float[] logitsRow;

    static LocalTranslator fromFiles(InputStream vocabulary, File encoderFile, File decoderFile)
        throws IOException, OrtException {
        return new LocalTranslator(vocabulary, encoderFile, decoderFile);
    }

    private LocalTranslator(InputStream vocabulary, File encoderFile, File decoderFile)
        throws IOException, OrtException {
        tokenizer = new TranslationTokenizer(vocabulary);
        try (OrtSession.SessionOptions options = new OrtSession.SessionOptions()) {
            options.setIntraOpNumThreads(4);
            options.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.BASIC_OPT);
            options.setCPUArenaAllocator(false);
            options.setMemoryPatternOptimization(true);
            encoder = environment.createSession(encoderFile.getAbsolutePath(), options);
            try {
                decoder = environment.createSession(decoderFile.getAbsolutePath(), options);
            } catch (OrtException | RuntimeException error) {
                encoder.close();
                throw error;
            }
        }
    }

    synchronized String translate(String text, String from, String to) throws OrtException {
        return translateProgressive(text, from, to, true, () -> false, null, null);
    }

    synchronized String translateProgressive(String text, String from, String to,
                                             BooleanSupplier cancelled, Consumer<String> onPartial) throws OrtException {
        return translateProgressive(text, from, to, true, cancelled, onPartial, null);
    }

    synchronized String translateProgressive(String text, String from, String to,
                                             boolean verifyContext,
                                             BooleanSupplier cancelled,
                                             Consumer<String> onPartial,
                                             Consumer<Boolean> onReview) throws OrtException {
        int sourceId = tokenizer.sourceLanguage(from);
        int targetId = tokenizer.targetLanguage(to);
        boolean anyNeedsReview = false;
        List<String> lines = contextLines(text);
        List<String> translated = new ArrayList<>(lines.size());
        for (String line : lines) {
            if (cancelled.getAsBoolean()) return "";
            String sign = translateDutchSign(line, from, to);
            if (sign != null) {
                translated.add(sign);
            } else {
                List<String> parts = new ArrayList<>();
                for (List<Integer> tokens : contextWindows(normalizeDutchInput(normalizeSignCase(line), from))) {
                    if (cancelled.getAsBoolean()) return "";
                    String decodedSource = tokenizer.decode(tokens);
                    String result = translateTokens(tokens, sourceId, targetId, cancelled);
                    if (cancelled.getAsBoolean()) return "";
                    if (from.equals("nl") && to.equals("pt")) result = localizePlatform(decodedSource, result);

                    boolean hardMismatch = verifyContext
                        && (!preservesNumbers(decodedSource, result)
                            || hasNegation(decodedSource, from) != hasNegation(result, to)
                            || (decodedSource.length() >= 24 && result.length() < decodedSource.length() * 0.4));
                    if (hardMismatch) {
                        List<String> sentences = splitSentences(decodedSource);
                        if (sentences.size() >= 2) {
                            List<String> retryParts = new ArrayList<>(sentences.size());
                            for (String sentence : sentences) {
                                if (cancelled.getAsBoolean()) return "";
                                String one = translateTokens(tokenizer.encode(sentence.strip()), sourceId, targetId, cancelled);
                                if (from.equals("nl") && to.equals("pt")) one = localizePlatform(sentence, one);
                                retryParts.add(one);
                            }
                            String retry = String.join(" ", retryParts);
                            if (preservesNumbers(decodedSource, retry)
                                && (hasNegation(decodedSource, from) == hasNegation(retry, to)
                                    || hasNegation(decodedSource, from) != hasNegation(result, to))) {
                                result = retry;
                                hardMismatch = !preservesNumbers(decodedSource, result)
                                    || hasNegation(decodedSource, from) != hasNegation(result, to);
                            }
                        }
                        anyNeedsReview |= hardMismatch;
                    }
                    parts.add(result);
                    if (!cancelled.getAsBoolean() && onPartial != null) {
                        String currentLine = String.join(" ", parts);
                        onPartial.accept(translated.isEmpty()
                            ? currentLine
                            : String.join("\n", translated) + "\n" + currentLine);
                    }
                }
                translated.add(String.join(" ", parts));
            }
            if (!cancelled.getAsBoolean() && onPartial != null) onPartial.accept(String.join("\n", translated));
        }
        if (!cancelled.getAsBoolean() && onReview != null) onReview.accept(anyNeedsReview);
        return cancelled.getAsBoolean() ? "" : String.join("\n", translated);
    }

    private List<List<Integer>> contextWindows(String text) {
        List<List<Integer>> windows = new ArrayList<>();
        List<Integer> current = new ArrayList<>();
        for (String sentence : splitSentences(text)) {
            String trimmed = sentence.strip();
            if (trimmed.isEmpty()) continue;
            List<Integer> tokens = tokenizer.encode(trimmed);
            if (tokens.isEmpty()) continue;
            if (!current.isEmpty() && current.size() + tokens.size() > 48) {
                windows.add(current);
                current = new ArrayList<>();
            }
            int start = 0;
            while (tokens.size() - start > INPUT_LIMIT) {
                int boundary = start + INPUT_LIMIT;
                while (boundary > start && !tokenizer.startsWord(tokens.get(boundary))) boundary--;
                if (boundary == start) boundary = start + INPUT_LIMIT;
                windows.add(tokens.subList(start, boundary));
                start = boundary;
            }
            current.addAll(tokens.subList(start, tokens.size()));
        }
        if (!current.isEmpty()) windows.add(current);
        return windows;
    }

    static List<String> contextLines(String text) {
        List<String> paragraphs = new ArrayList<>();
        for (String line : splitLines(text)) {
            String trimmed = line.strip();
            int last = paragraphs.size() - 1;
            if (last >= 0 && !trimmed.isEmpty() && Character.isLowerCase(trimmed.codePointAt(0))) {
                String previous = paragraphs.get(last);
                if (!previous.isEmpty() && Character.isLetter(previous.codePointBefore(previous.length()))
                    && TranslationTokenizer.splitWhitespace(previous).size() >= 5) {
                    paragraphs.set(last, previous + " " + trimmed);
                    continue;
                }
            }
            paragraphs.add(trimmed);
        }
        return paragraphs;
    }

    static String translateDutchSign(String text, String from, String to) {
        if (!"nl".equals(from) || !"pt".equals(to)) return null;
        String line = String.join(" ", TranslationTokenizer.splitWhitespace(text));
        var platform = DUTCH_PLATFORM.matcher(line);
        if (platform.matches()) return "Plataforma " + platform.group(1);
        if (line.equalsIgnoreCase("geen toegang")) return "Acesso proibido";
        if (line.equalsIgnoreCase("verboden toegang")) return "Acesso proibido";
        if (line.equalsIgnoreCase("niet instappen")) return "Não embarque";
        if (line.equalsIgnoreCase("ingang")) return "Entrada";
        if (line.equalsIgnoreCase("ingang / entrance")) return "Entrada";
        if (line.equalsIgnoreCase("vertrek")) return "Partida";
        if (line.equalsIgnoreCase("vertrek / departures")) return "Partidas";
        if (line.equalsIgnoreCase("aankomst")) return "Chegada";
        if (line.equalsIgnoreCase("aankomst / arrivals")) return "Chegadas";
        if (line.equalsIgnoreCase("toiletten")) return "Banheiros";
        if (line.equalsIgnoreCase("uitgang")) return "Saída";
        if (line.equalsIgnoreCase("uitgang / exit")) return "Saída";
        if (line.equalsIgnoreCase("uitgang links")) return "Saída à esquerda";
        if (line.equalsIgnoreCase("uitgang rechts")) return "Saída à direita";
        return null;
    }

    private static boolean preservesNumbers(String source, String translated) {
        List<String> available = new ArrayList<>();
        NUMBER.matcher(translated).results().forEach(match -> available.add(match.group()));
        var numbers = NUMBER.matcher(source);
        while (numbers.find()) {
            if (!available.remove(numbers.group())) return false;
        }
        return true;
    }

    private static boolean hasNegation(String text, String language) {
        Set<String> cues = NEGATIONS.getOrDefault(language, Set.of());
        if (cues.isEmpty()) return false;
        var matcher = WORD_SPLIT.matcher(text.toLowerCase(Locale.ROOT));
        while (matcher.find()) {
            if (cues.contains(matcher.group())) return true;
        }
        return false;
    }

    private static String localizePlatform(String source, String translation) {
        var reference = DUTCH_PLATFORM_IN_TEXT.matcher(source);
        if (!reference.find()) return translation;
        var candidate = PORTUGUESE_TRACK.matcher(translation);
        while (candidate.find()) {
            if (candidate.group(1).equalsIgnoreCase(reference.group(1))) {
                String label = candidate.start() == 0 ? "Plataforma " : "plataforma ";
                return translation.substring(0, candidate.start()) + label + candidate.group(1)
                    + translation.substring(candidate.end());
            }
        }
        return translation;
    }

    private static String normalizeDutchInput(String line, String from) {
        if (!"nl".equals(from)) return line;
        return DUTCH_PLATFORM.matcher(line).replaceAll("Spoor $1");
    }

    static List<String> splitLines(String text) {
        List<String> result = new ArrayList<>();
        int start = 0;
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (ch == '\r' || ch == '\n') {
                result.add(text.substring(start, i));
                if (ch == '\r' && i + 1 < text.length() && text.charAt(i + 1) == '\n') i++;
                start = i + 1;
            }
        }
        result.add(text.substring(start));
        return result;
    }

    static List<String> splitSentences(String line) {
        List<String> sentences = new ArrayList<>();
        int start = 0;
        int len = line.length();
        for (int i = 0; i < len; i++) {
            char ch = line.charAt(i);
            if (ch == '.' || ch == '!' || ch == '?') {
                int j = i + 1;
                if (j < len && Character.isWhitespace(line.charAt(j))) {
                    while (j < len && Character.isWhitespace(line.charAt(j))) j++;
                    if (j < len && Character.isUpperCase(line.codePointAt(j))) {
                        sentences.add(line.substring(start, i + 1));
                        start = j;
                        i = j - 1;
                    }
                }
            }
        }
        sentences.add(line.substring(start));
        return sentences;
    }

    static List<String> speechChunks(String text) {
        List<String> chunks = new ArrayList<>();
        if (text == null || text.isBlank()) return chunks;
        for (String line : splitLines(text)) {
            String trimmedLine = line.strip();
            if (trimmedLine.isEmpty()) continue;
            for (String sentence : splitSentences(trimmedLine)) {
                String trimmed = sentence.strip();
                if (!trimmed.isEmpty()) chunks.add(trimmed);
            }
        }
        return chunks;
    }

    static String joinLinesForSpeech(String text) {
        if (text == null || text.isBlank()) return "";
        StringBuilder out = new StringBuilder();
        for (String line : splitLines(text)) {
            String trimmed = line.strip();
            if (trimmed.isEmpty()) continue;
            if (out.length() > 0) {
                char last = out.charAt(out.length() - 1);
                if (last == '.' || last == '!' || last == '?' || last == ':' || last == ';' || last == '…') {
                    out.append(' ');
                } else {
                    out.append(". ");
                }
            }
            out.append(trimmed);
        }
        return out.toString();
    }

    static String normalizeSignCase(String line) {
        int letters = 0;
        int upper = 0;
        int firstLetter = -1;
        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (Character.isLetter(ch)) {
                if (firstLetter < 0) firstLetter = i;
                letters++;
                if (Character.isUpperCase(ch)) upper++;
            }
        }
        if (letters < 4 || upper != letters) return line;
        String lower = line.toLowerCase(Locale.ROOT);
        return lower.substring(0, firstLetter)
            + Character.toUpperCase(lower.charAt(firstLetter))
            + lower.substring(firstLetter + 1);
    }

    private String translateTokens(List<Integer> tokens, int sourceLangId, int targetLangId, BooleanSupplier cancelled)
        throws OrtException {
        if (tokens.isEmpty()) return "";
        long[] input = new long[tokens.size() + 4];
        long[] mask = new long[input.length];
        input[0] = TranslationTokenizer.BOS;
        input[1] = sourceLangId;
        input[2] = targetLangId;
        for (int i = 0; i < tokens.size(); i++) input[i + 3] = tokens.get(i);
        input[input.length - 1] = TranslationTokenizer.EOS;
        Arrays.fill(mask, 1);

        try (OnnxTensor sourceIds = longs(input);
             OnnxTensor attention = longs(mask);
             OrtSession.Result encoded = encoder.run(Map.of("tokens", sourceIds, "attention_mask", attention));
             OnnxTensor emptyK = OnnxTensor.createTensor(environment, zeroSelfCache, SELF_CACHE_SHAPE);
             OnnxTensor emptyV = OnnxTensor.createTensor(environment, zeroSelfCache, SELF_CACHE_SHAPE)) {
            OnnxTensor crossK = (OnnxTensor) encoded.get("n_layer_cross_k").orElseThrow();
            OnnxTensor crossV = (OnnxTensor) encoded.get("n_layer_cross_v").orElseThrow();

            Map<String, OnnxTensor> inputs = new HashMap<>(7);
            inputs.put("n_layer_cross_k", crossK);
            inputs.put("n_layer_cross_v", crossV);
            inputs.put("attention_mask", attention);

            int cur = TranslationTokenizer.BOS;
            int repeated = 0;
            int lastToken = -1;
            List<Integer> output = new ArrayList<>();
            OrtSession.Result previous = null;
            int maxSteps = Math.min(OUTPUT_LIMIT, CACHE_CAPACITY - 1);
            try {
                for (int step = 0; step < maxSteps; step++) {
                    if (cancelled.getAsBoolean()) return "";
                    try (OnnxTensor tokenTensor = longs(new long[]{cur});
                         OnnxTensor offsetTensor = OnnxTensor.createTensor(
                             environment, LongBuffer.wrap(new long[]{step}), new long[]{1})) {
                        inputs.put("tokens", tokenTensor);
                        inputs.put("offset", offsetTensor);
                        if (previous == null) {
                            inputs.put("in_n_layer_self_k_cache", emptyK);
                            inputs.put("in_n_layer_self_v_cache", emptyV);
                        } else {
                            inputs.put("in_n_layer_self_k_cache",
                                (OnnxTensor) previous.get("out_n_layer_self_k_cache").orElseThrow());
                            inputs.put("in_n_layer_self_v_cache",
                                (OnnxTensor) previous.get("out_n_layer_self_v_cache").orElseThrow());
                        }
                        OrtSession.Result current = decoder.run(inputs);
                        if (previous != null) previous.close();
                        previous = current;
                        int next = bestToken(current);
                        if (next == TranslationTokenizer.EOS) break;
                        if (next == lastToken) {
                            if (++repeated >= 4) break;
                        } else {
                            lastToken = next;
                            repeated = 0;
                        }
                        output.add(next);
                        cur = next;
                    }
                }
            } finally {
                if (previous != null) previous.close();
            }
            return tokenizer.decode(output);
        }
    }

    private int bestToken(OrtSession.Result step) {
        OnnxTensor logits = (OnnxTensor) step.get("logits").orElseThrow();
        FloatBuffer values = logits.getFloatBuffer();
        int vocabulary = (int) logits.getInfo().getShape()[2];
        if (logitsRow == null || logitsRow.length != vocabulary) {
            logitsRow = new float[vocabulary];
        }
        int last = values.limit() - vocabulary;
        values.position(last);
        values.get(logitsRow, 0, vocabulary);
        int best = TranslationTokenizer.EOS;
        float bestVal = logitsRow[best];
        for (int i = 0; i < vocabulary; i++) {
            float candidate = logitsRow[i];
            if (candidate > bestVal) {
                bestVal = candidate;
                best = i;
            }
        }
        return best;
    }

    private OnnxTensor longs(long[] values) throws OrtException {
        return OnnxTensor.createTensor(environment, LongBuffer.wrap(values), new long[]{1, values.length});
    }

    @Override public void close() throws OrtException {
        try {
            decoder.close();
        } finally {
            encoder.close();
        }
    }
}
