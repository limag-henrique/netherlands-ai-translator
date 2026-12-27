package br.com.tradutor;

import ai.onnxruntime.OrtException;
import android.content.res.AssetFileDescriptor;
import android.content.res.AssetManager;
import com.k2fsa.sherpa.onnx.GeneratedAudio;
import com.k2fsa.sherpa.onnx.OfflineRecognizer;
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig;
import com.k2fsa.sherpa.onnx.OfflineStream;
import com.k2fsa.sherpa.onnx.OfflineTts;
import com.k2fsa.sherpa.onnx.OfflineTtsConfig;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

final class OfflineModels implements AutoCloseable {
    private static final int MAX_CACHE_ENTRIES = 300;

    private final AssetManager assets;
    private final File phonemeData;
    private final File translationDir;
    private final File asrDir;
    private final Map<String, String> cache = Collections.synchronizedMap(
        new LinkedHashMap<String, String>(128, 0.75f, true) {
            @Override protected boolean removeEldestEntry(Map.Entry<String, String> eldest) {
                return size() > MAX_CACHE_ENTRIES;
            }
        });

    private LocalTranslator translation;
    private OfflineRecognizer recognizer;
    private OfflineTts piper;
    private String piperLanguage;

    OfflineModels(AssetManager assets, File filesDirectory) {
        this.assets = assets;
        phonemeData = new File(filesDirectory, "espeak-ng-data-v2");
        translationDir = new File(filesDirectory, "translation-voxnexus-int4-v1");
        asrDir = new File(filesDirectory, "parakeet-tdt-v3-int8-v1");
        cleanupStale(new File(filesDirectory, "espeak-ng-data-v1"));
        cleanupStale(new File(filesDirectory, "translation-ort-v1"));
        cleanupStale(new File(filesDirectory, "translation-small100-v1"));
        cleanupStale(new File(filesDirectory, "translation-small100-latin-v1"));
    }

    private static void cleanupStale(File target) {
        if (!target.exists()) return;
        File[] children = target.listFiles();
        if (children != null) {
            for (File child : children) cleanupStale(child);
        }
        target.delete();
    }

    boolean isTranslationLoaded() {
        return translation != null;
    }

    String getCachedTranslation(String text, String source, String target) {
        if (text == null || text.isBlank()) return "";
        if (source.equals("nl") && target.equals("pt")) {
            String sign = LocalTranslator.translateDutchSign(text, source, target);
            if (sign != null) return sign;
        }
        return cache.get(cacheKey(text, source, target));
    }

    private static String cacheKey(String text, String source, String target) {
        return source + ">" + target + ":" + text.strip();
    }

    String recognize(float[] samples, String language) throws IOException {
        return recognize(samples, language, false);
    }

    String recognize(float[] samples, String language, boolean accurate) throws IOException {
        releasePiper();
        // Keep VoxNexus-MT warm so Falar -> Traduzir avoids an ~8s model reload on 6 GB RAM
        if (recognizer == null) {
            File encoder = extractAsset("parakeet/encoder.int8.onnx", new File(asrDir, "encoder.int8.onnx"));
            extractAsset("parakeet/encoder.int8.weights", new File(asrDir, "encoder.int8.weights"));
            File decoder = extractAsset("parakeet/decoder.int8.onnx", new File(asrDir, "decoder.int8.onnx"));
            File joiner = extractAsset("parakeet/joiner.int8.onnx", new File(asrDir, "joiner.int8.onnx"));
            File tokens = extractAsset("parakeet/tokens.txt", new File(asrDir, "tokens.txt"));
            OfflineRecognizerConfig config = new OfflineRecognizerConfig();
            config.getModelConfig().setNumThreads(4);
            config.getModelConfig().setModelType("nemo_transducer");
            config.getModelConfig().setTokens(tokens.getAbsolutePath());
            config.getModelConfig().getTransducer().setEncoder(encoder.getAbsolutePath());
            config.getModelConfig().getTransducer().setDecoder(decoder.getAbsolutePath());
            config.getModelConfig().getTransducer().setJoiner(joiner.getAbsolutePath());
            recognizer = new OfflineRecognizer(null, config);
        }
        OfflineStream stream = recognizer.createStream();
        try {
            stream.acceptWaveform(samples, AudioChunks.RATE);
            recognizer.decode(stream);
            return recognizer.getResult(stream).getText().strip();
        } finally {
            stream.release();
        }
    }

    String translate(String text, String source, String target) throws IOException, OrtException {
        return translateProgressive(text, source, target, true, () -> false, null, null);
    }

    String translateFast(String text, String source, String target,
                         BooleanSupplier cancelled,
                         Consumer<String> onPartial) throws IOException, OrtException {
        return translateProgressive(text, source, target, false, cancelled, onPartial, null);
    }

    String translateProgressive(String text, String source, String target,
                                BooleanSupplier cancelled,
                                Consumer<String> onPartial) throws IOException, OrtException {
        return translateProgressive(text, source, target, true, cancelled, onPartial, null);
    }

    String translateProgressive(String text, String source, String target,
                                boolean verifyContext,
                                BooleanSupplier cancelled,
                                Consumer<String> onPartial,
                                Consumer<Boolean> onReview) throws IOException, OrtException {
        if (cancelled.getAsBoolean()) return "";
        String wholeCached = cache.get(cacheKey(text, source, target));
        if (wholeCached != null) {
            if (onReview != null) onReview.accept(false);
            return wholeCached;
        }

        if (source.equals("nl") && target.equals("pt")) {
            List<String> lines = LocalTranslator.splitLines(text);
            List<String> signs = new ArrayList<>(lines.size());
            for (String line : lines) {
                String sign = line.isBlank() ? "" : LocalTranslator.translateDutchSign(line, source, target);
                if (sign == null) break;
                signs.add(sign);
            }
            if (signs.size() == lines.size()) {
                if (onReview != null) onReview.accept(false);
                return String.join("\n", signs);
            }
        }

        // Keep VoxNexus-MT warm across photo/voice/TTS transitions; only free heavy speech models if low on memory
        if (translation == null) {
            if (cancelled.getAsBoolean()) return "";
            translation = openTranslator();
        }
        String result = translation.translateProgressive(
            text, source, target, verifyContext, cancelled, onPartial, onReview);
        if (!cancelled.getAsBoolean() && !result.isBlank()) {
            cache.put(cacheKey(text, source, target), result);
        }
        return result;
    }

    private LocalTranslator openTranslator() throws IOException, OrtException {
        File encoderFile = extractAsset("translation/encoder.onnx", new File(translationDir, "encoder.onnx"));
        File decoderFile = extractAsset("translation/decoder.onnx", new File(translationDir, "decoder.onnx"));
        extractAsset("translation/shared_weights.data", new File(translationDir, "shared_weights.data"));
        try (InputStream vocabulary = assets.open("translation/vocabulary.tsv")) {
            return LocalTranslator.fromFiles(vocabulary, encoderFile, decoderFile);
        }
    }

    private File extractAsset(String asset, File target) throws IOException {
        File parent = target.getParentFile();
        if (parent != null) Files.createDirectories(parent.toPath());
        long expected = -1;
        try (AssetFileDescriptor descriptor = assets.openFd(asset)) {
            expected = descriptor.getLength();
        } catch (IOException ignored) {
        }
        if (target.isFile() && expected > 0 && target.length() == expected) return target;
        File temp = new File(parent, target.getName() + ".part");
        try (InputStream in = assets.open(asset)) {
            Files.copy(in, temp.toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
        if (!temp.renameTo(target)) {
            Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
        return target;
    }

    GeneratedAudio speak(String text, String language, float speed) throws IOException {
        releaseRecognizer();
        if (piper == null || !language.equals(piperLanguage)) {
            releasePiper();
            copyPhonemeData();
            OfflineTtsConfig config = new OfflineTtsConfig();
            config.getModel().setNumThreads(4);
            config.getModel().getVits().setModel("voices/" + language + "/voice.onnx");
            config.getModel().getVits().setTokens("voices/" + language + "/tokens.txt");
            config.getModel().getVits().setDataDir(phonemeData.getAbsolutePath());
            piper = new OfflineTts(assets, config);
            piperLanguage = language;
        }
        return piper.generate(LocalTranslator.joinLinesForSpeech(text), 0, speed);
    }

    private void copyPhonemeData() throws IOException {
        File marker = new File(phonemeData, ".ready");
        if (marker.isFile()) return;
        copyDirectory("voices/espeak-ng-data", phonemeData);
        Files.createFile(marker.toPath());
    }

    private void copyDirectory(String asset, File target) throws IOException {
        String[] children = assets.list(asset);
        if (children == null || children.length == 0) {
            try (InputStream in = assets.open(asset)) {
                Files.copy(in, target.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
            return;
        }
        Files.createDirectories(target.toPath());
        for (String child : children) copyDirectory(asset + "/" + child, new File(target, child));
    }

    private void releaseRecognizer() {
        if (recognizer != null) {
            recognizer.release();
            recognizer = null;
        }
    }

    private void releasePiper() {
        if (piper != null) {
            piper.release();
            piper = null;
        }
    }

    private void releaseTranslator() {
        if (translation != null) {
            try {
                translation.close();
            } catch (OrtException ignored) {
            }
            translation = null;
        }
    }

    void releaseSpeechModels() {
        releaseRecognizer();
        releasePiper();
    }

    void releaseIdleForMemoryPressure(boolean includeTranslator) {
        releaseSpeechModels();
        if (includeTranslator) releaseTranslator();
    }

    @Override public void close() {
        releaseSpeechModels();
        releaseTranslator();
    }
}
