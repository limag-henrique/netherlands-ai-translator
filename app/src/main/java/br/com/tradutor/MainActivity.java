package br.com.tradutor;

import android.Manifest;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.ImageDecoder;
import android.graphics.Rect;
import android.graphics.RectF;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;
import android.widget.FrameLayout;
import androidx.activity.ComponentActivity;
import androidx.activity.OnBackPressedCallback;
import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;
import com.k2fsa.sherpa.onnx.GeneratedAudio;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

public final class MainActivity extends ComponentActivity implements TravelView.Actions {
    private static final String TAG = "TradutorOffline";
    private static final String PREFS = "tradutor_prefs";
    private static final String KEY_DARK = "dark_mode";
    private static final int RECORD = 1;
    private static final int CAMERA = 2;
    private static final int GALLERY = 3;
    private static final int IMAGE_EDGE = 1600;
    private static final int DISPLAY_EDGE = 1600;
    private static final long EDIT_DEBOUNCE_MS = 450L;

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final AudioPlayer audioPlayer = new AudioPlayer();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final AtomicInteger translationGen = new AtomicInteger();
    private final AtomicInteger speechGen = new AtomicInteger();
    private Runnable pendingEditTranslate;

    private SharedPreferences prefs;
    private FrameLayout rootFrame;
    private TravelView screen;
    private OfflineModels models;
    private TextRecognizer ocr;
    private volatile String foreign = "nl";
    private volatile boolean fromPortuguese;
    private boolean busy;
    private boolean recording;
    private String speakingRole;
    private String status = "";
    private String detail = "";
    private boolean errorState;
    private boolean permissionBlocked;
    private boolean reviewNeeded;
    private volatile String original = "";
    private String translated = "";
    private Microphone microphone;
    private InlineCamera camera;
    private boolean photoOperation;
    private boolean takingPhoto;
    private boolean transcribing;
    private String photoText = "";
    private final OnBackPressedCallback cameraBack = new OnBackPressedCallback(false) {
        @Override public void handleOnBackPressed() { closeCamera(); }
    };
    private final OnBackPressedCallback fullscreenBack = new OnBackPressedCallback(false) {
        @Override public void handleOnBackPressed() { screen.closePhotoFullscreen(); }
    };
    private Bitmap rawOcrBitmap;
    private Bitmap displayedPhoto;
    private boolean enhancedActive;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        boolean darkMode = prefs.getBoolean(KEY_DARK, false);
        models = new OfflineModels(getAssets(), getFilesDir());
        rootFrame = new FrameLayout(this);
        screen = new TravelView(this, this, darkMode);
        rootFrame.addView(screen, new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        screen.setFullscreenHost(rootFrame, fullscreenBack::setEnabled);
        if (state != null) {
            foreign = state.getString("language", "nl");
            fromPortuguese = state.getBoolean("fromPortuguese");
            original = state.getString("original", "");
            translated = state.getString("translated", "");
            screen.restoreDirection(foreign, fromPortuguese);

        }
        setContentView(rootFrame);
        getOnBackPressedDispatcher().addCallback(this, cameraBack);
        getOnBackPressedDispatcher().addCallback(this, fullscreenBack);
        screen.post(() -> {
            if (!isDestroyed()) screen.applySystemBars();
        });
        render();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putString("language", foreign);
        state.putBoolean("fromPortuguese", fromPortuguese);
        if (original.length() < 100_000) state.putString("original", original);
        if (translated.length() < 100_000) state.putString("translated", translated);
    }

    @Override public void darkModeChanged(boolean darkMode) {
        prefs.edit().putBoolean(KEY_DARK, darkMode).apply();
    }

    @Override public void directionChanged(String foreignCode, boolean portugueseSource) {
        foreign = foreignCode;
        fromPortuguese = portugueseSource;
        stopPlayback();
        cancelPendingEdit();
        // Bump generation so any in-flight translation in the old direction aborts cleanly
        translationGen.incrementAndGet();
        translated = "";
        reviewNeeded = false;
        errorState = false;
        permissionBlocked = false;
        detail = "";
        if (photoOperation || transcribing) {
            render();
            return;
        }
        if (!photoText.isBlank()) {
            translateText(photoText);
            return;
        }
        String current = original.trim();
        if (!recording && !current.isEmpty()) {
            scheduleTranslation(current, 120L);
        } else {
            status = recording ? "Gravando…" : "";
            render();
        }
    }

    @Override public void textEdited(String text) {
        if (photoOperation || transcribing || recording) return;
        original = text;
        cancelPendingEdit();
        // Cancel stale in-flight translation whenever user modifies a word
        int newGen = translationGen.incrementAndGet();
        if (text.trim().isEmpty()) {
            translated = "";
            busy = false;
            status = recording ? "Gravando…" : "";
            detail = "";
            errorState = false;
            render();
            return;
        }
        // Automatically re-translate shortly after user edits a word (including mid-translation)
        if (!recording && (!translated.isEmpty() || busy)) {
            pendingEditTranslate = () -> {
                if (isDestroyed() || translationGen.get() != newGen) return;
                enqueueTranslation(original.trim(), newGen);
            };
            mainHandler.postDelayed(pendingEditTranslate, EDIT_DEBOUNCE_MS);
        }
    }

    @Override public void clearAll() {
        if (photoOperation || transcribing || recording) return;
        stopPlayback();
        cancelPendingEdit();
        translationGen.incrementAndGet();
        releasePhotos();
        original = "";
        translated = "";
        busy = false;
        status = "";
        detail = "";
        errorState = false;
        permissionBlocked = false;
        screen.forceSourceText("");
        render();
    }

    @Override public void closePhoto() {
        if (photoOperation) return;
        cancelPendingEdit();
        translationGen.incrementAndGet();
        releasePhotos();
        busy = false;
        status = "";
        render();
    }

    @Override public void openSettings() {
        Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", getPackageName(), null));
        try {
            startActivity(intent);
        } catch (RuntimeException error) {
            fail("Não consegui abrir as configurações.", error);
        }
    }

    @Override public void copyTranslation() {
        if (translated.isBlank()) return;
        ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText("Tradução", translated));
        }
    }

    @Override public void voice() {
        if (recording && microphone != null) {
            microphone.finish();
            recording = false;
            transcribing = true;
            status = "Transcrevendo…";
            detail = "";
            errorState = false;
            permissionBlocked = false;
            render();
            return;
        }
        if (busy) return;
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, RECORD);
        } else {
            startRecording();
        }
    }

    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] decisions) {
        super.onRequestPermissionsResult(request, permissions, decisions);
        if (request == CAMERA) {
            if (decisions.length > 0 && decisions[0] == PackageManager.PERMISSION_GRANTED) photo();
            else postResult("Permita a câmera para tirar fotos.", "", true, true, original, translated);
            return;
        }
        if (request != RECORD) return;
        if (decisions.length > 0 && decisions[0] == PackageManager.PERMISSION_GRANTED) {
            permissionBlocked = false;
            startRecording();
        } else {
            errorState = true;
            permissionBlocked = true;
            status = "Permita o microfone para gravar.";
            detail = "";
            render();
        }
    }

    private void startRecording() {
        stopPlayback();
        cancelPendingEdit();
        translationGen.incrementAndGet();
        releasePhotos();
        Microphone input = new Microphone();
        microphone = input;
        recording = true;
        begin("Gravando…", true);
        worker.execute(() -> {
            File file = null;
            try {
                file = File.createTempFile("gravacao-", ".pcm", getCacheDir());
                input.capture(file, (level, seconds) -> runOnUiThread(() -> {
                    if (!isDestroyed() && recording) screen.updateAudioLevel(level, seconds);
                }));
                File recorded = file;
                runOnUiThread(() -> {
                    if (isDestroyed()) recorded.delete();
                    else transcribe(chunks -> AudioFiles.readRecording(recorded, chunks), recorded);
                });
            } catch (Exception | LinkageError error) {
                if (file != null) file.delete();
                fail("Não consegui concluir a gravação.", error);
            }
        });
    }

    @FunctionalInterface
    private interface AudioReader { void read(AudioChunks chunks) throws Exception; }

    private void transcribe(AudioReader input, File temporary) {
        microphone = null;
        recording = false;
        transcribing = true;
        begin("Transcrevendo…", true);
        String language = source();
        worker.execute(() -> {
            try {
                long started = System.nanoTime();
                StringBuilder transcript = new StringBuilder();
                boolean[] accurate = {false};
                input.read(new AudioChunks(samples -> {
                    if (worker.isShutdown()) throw new InterruptedException();
                    if (samples.length < AudioChunks.RATE / 4) return;
                    double energy = 0;
                    for (float sample : samples) energy += sample * sample;
                    if (Math.sqrt(energy / samples.length) < 0.001) return;
                    accurate[0] |= samples.length >= AudioChunks.RATE * 12;
                    AudioChunks.appendTranscript(transcript,
                        models.recognize(Microphone.preprocess(samples, AudioChunks.RATE), language, accurate[0]));
                }));
                Log.d(TAG, "Fala ms=" + (System.nanoTime() - started) / 1_000_000L);
                runOnUiThread(() -> {
                    if (temporary != null) temporary.delete();
                    if (isDestroyed()) return;
                    transcribing = false;
                    if (transcript.length() == 0) {
                        postResult("Não reconheci a fala.", "", true, false, "", "");
                    } else {
                        translateText(transcript.toString());
                    }
                });
            } catch (Exception | LinkageError error) {
                if (temporary != null) temporary.delete();
                fail("Não consegui transcrever o áudio.", error);
            }
        });
    }

    @Override public void photo() {
        if (busy || recording) return;
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.CAMERA}, CAMERA);
            return;
        }
        stopPlayback();
        cancelPendingEdit();
        translationGen.incrementAndGet();
        releasePhotos();
        camera = new InlineCamera(this);
        photoOperation = true;
        cameraBack.setEnabled(true);
        screen.showCamera(camera.view, this::capturePhoto, this::closeCamera);
        begin("", true);
        worker.execute(models::releaseSpeechModels);
        camera.open(ready -> screen.setCameraReady(ready && !takingPhoto), this::cameraError);
    }

    private void capturePhoto() {
        if (camera == null || takingPhoto) return;
        try {
            File output = File.createTempFile("placa-", ".jpg", getCacheDir());
            takingPhoto = true;
            screen.setCameraReady(false);
            camera.take(output, () -> {
                detachCamera();
                processImageSource(() -> decodeScaled(ImageDecoder.createSource(output), IMAGE_EDGE), output);
            }, this::cameraError);
        } catch (IOException error) {
            cameraError(error);
        }
    }

    private void cameraError(Exception error) {
        closeCamera();
        fail("Não consegui tirar a foto.", error);
    }

    private void closeCamera() {
        detachCamera();
        photoOperation = false;
        busy = false;
        status = "";
        render();
    }

    private void detachCamera() {
        if (camera == null) return;
        camera.close();
        camera = null;
        takingPhoto = false;
        cameraBack.setEnabled(false);
        screen.hideCamera();
    }

    @Override public void gallery() {
        if (busy || recording) return;
        stopPlayback();
        try {
            Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            pick.addCategory(Intent.CATEGORY_OPENABLE);
            pick.setType("image/*");
            photoOperation = true;
            startActivityForResult(pick, GALLERY);
            begin("Escolhendo foto…", false);
        } catch (RuntimeException error) {
            fail("Não consegui abrir a galeria.", error);
        }
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == GALLERY) {
            Uri uri = data != null ? data.getData() : null;
            if (result != RESULT_OK || uri == null) {
                postResult("", "", false, false, original, translated);
                return;
            }
            processImageSource(() -> decodeScaled(ImageDecoder.createSource(getContentResolver(), uri), IMAGE_EDGE), null);
        }
    }

    @FunctionalInterface
    private interface BitmapLoader {
        Bitmap load() throws IOException;
    }

    private void processImageSource(BitmapLoader loader, File tempToDelete) {
        cancelPendingEdit();
        translationGen.incrementAndGet();
        releasePhotos();
        photoOperation = true;
        begin("Lendo texto…", true);
        worker.execute(() -> {
            Bitmap loaded = null;
            try {
                models.releaseSpeechModels();
                loaded = loader.load();
                runOcrPipeline(loaded, false, true);
                loaded = null;
            } catch (Exception | LinkageError error) {
                if (loaded != null) loaded.recycle();
                fail("Não consegui ler a foto.", error);
            } finally {
                if (tempToDelete != null) tempToDelete.delete();
            }
        });
    }

    @Override public void enhancePhoto() {
        if (busy || recording || rawOcrBitmap == null || rawOcrBitmap.isRecycled()) return;
        stopPlayback();
        boolean nextEnhanced = !enhancedActive;
        photoOperation = true;
        begin(nextEnhanced ? "Realçando…" : "Restaurando…", false);
        Bitmap base = rawOcrBitmap;
        worker.execute(() -> {
            try {
                runOcrPipeline(base, nextEnhanced, false);
            } catch (Exception | LinkageError error) {
                fail("Não consegui realçar a foto.", error);
            }
        });
    }

    private void runOcrPipeline(Bitmap baseBitmap, boolean useEnhanced, boolean takeBaseOwnership) throws Exception {
        if (ocr == null) ocr = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
        long started = System.nanoTime();
        Bitmap active = useEnhanced ? ImageEnhancer.enhanceForOcr(baseBitmap) : baseBitmap;
        boolean autoEnhanced = useEnhanced;
        List<PhotoSelectionView.Segment> segments;
        try {
            Text resultText = Tasks.await(ocr.process(InputImage.fromBitmap(active, 0)));
            segments = extractSegments(resultText, active.getWidth(), active.getHeight());
            if (segments.isEmpty() && !useEnhanced) {
                Bitmap boosted = ImageEnhancer.enhanceForOcr(baseBitmap);
                Text retryText = Tasks.await(ocr.process(InputImage.fromBitmap(boosted, 0)));
                List<PhotoSelectionView.Segment> retrySegments = extractSegments(retryText, boosted.getWidth(), boosted.getHeight());
                if (!retrySegments.isEmpty()) {
                    active = boosted;
                    autoEnhanced = true;
                    segments = retrySegments;
                } else {
                    boosted.recycle();
                }
            }
        } catch (Exception error) {
            if (active != baseBitmap) active.recycle();
            if (takeBaseOwnership) baseBitmap.recycle();
            throw error;
        }

        if (segments.isEmpty()) {
            if (active != baseBitmap) active.recycle();
            if (takeBaseOwnership) baseBitmap.recycle();
            postResult("Sem texto detectado. Tente aproximar.", "", true, false, original, translated);
            return;
        }

        Log.d(TAG, "OCR ms=" + (System.nanoTime() - started) / 1_000_000L);
        Bitmap preview = scaleForDisplay(active);
        if (active != baseBitmap && active != preview) active.recycle();
        boolean finalEnhanced = autoEnhanced;
        List<PhotoSelectionView.Segment> finalSegments = PhotoSelectionView.sortReadingOrder(segments);
        String allText = finalSegments.stream().map(segment -> segment.text).collect(Collectors.joining("\n"));
        runOnUiThread(() -> {
            if (isDestroyed()) {
                if (takeBaseOwnership) baseBitmap.recycle();
                if (preview != baseBitmap) preview.recycle();
                return;
            }
            if (takeBaseOwnership) {
                if (rawOcrBitmap != null && rawOcrBitmap != baseBitmap) rawOcrBitmap.recycle();
                rawOcrBitmap = baseBitmap;
            }
            if (displayedPhoto != null && displayedPhoto != rawOcrBitmap && displayedPhoto != preview) {
                displayedPhoto.recycle();
            }
            displayedPhoto = preview;
            enhancedActive = finalEnhanced;
            busy = false;
            errorState = false;
            permissionBlocked = false;
            detail = "";
            screen.showPhoto(preview, finalSegments, finalEnhanced);
            photoOperation = false;
            photoText = allText;
            translateText(photoText);
        });
    }

    static boolean isMeaningfulOcr(String text, Rect box) {
        if (text == null || box == null) return false;
        String trimmed = text.strip();
        if (trimmed.isEmpty()) return false;
        if (box.width() < 10 || box.height() < 12) return false;
        for (int i = 0; i < trimmed.length(); ) {
            int cp = trimmed.codePointAt(i);
            if (Character.isLetterOrDigit(cp)) return true;
            i += Character.charCount(cp);
        }
        return false;
    }

    private static List<PhotoSelectionView.Segment> extractSegments(Text resultText, int srcW, int srcH) {
        List<PhotoSelectionView.Segment> segments = new ArrayList<>();
        float scale = Math.min(1f, (float) DISPLAY_EDGE / Math.max(srcW, srcH));
        for (Text.TextBlock block : resultText.getTextBlocks()) {
            List<Text.Line> lines = block.getLines();
            if (lines.isEmpty()) {
                Rect box = block.getBoundingBox();
                String text = block.getText().trim();
                if (isMeaningfulOcr(text, box)) {
                    segments.add(new PhotoSelectionView.Segment(text, scaledRect(box, scale)));
                }
            } else {
                for (Text.Line line : lines) {
                    Rect box = line.getBoundingBox();
                    String text = line.getText().trim();
                    if (isMeaningfulOcr(text, box)) {
                        segments.add(new PhotoSelectionView.Segment(text, scaledRect(box, scale)));
                    }
                }
            }
        }
        return segments;
    }

    private static RectF scaledRect(Rect box, float scale) {
        return new RectF(box.left * scale, box.top * scale, box.right * scale, box.bottom * scale);
    }

    private static Bitmap decodeScaled(ImageDecoder.Source source, int maxEdge) throws IOException {
        return ImageDecoder.decodeBitmap(source, (decoder, info, image) -> {
            int width = info.getSize().getWidth();
            int height = info.getSize().getHeight();
            int edge = Math.max(width, height);
            decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
            if (edge > maxEdge) {
                decoder.setTargetSize(Math.max(1, width * maxEdge / edge),
                    Math.max(1, height * maxEdge / edge));
            }
        });
    }

    private static Bitmap scaleForDisplay(Bitmap source) {
        int edge = Math.max(source.getWidth(), source.getHeight());
        if (edge <= DISPLAY_EDGE) return source;
        int targetW = Math.max(1, source.getWidth() * DISPLAY_EDGE / edge);
        int targetH = Math.max(1, source.getHeight() * DISPLAY_EDGE / edge);
        return Bitmap.createScaledBitmap(source, targetW, targetH, true);
    }

    @Override public void translateText(String text) {
        if (photoOperation || transcribing || recording) return;
        cancelPendingEdit();
        String cleaned = text == null ? "" : text.trim();
        if (cleaned.isEmpty()) {
            postResult("Digite ou selecione um texto.", "", false, false, original, translated);
            return;
        }
        int gen = translationGen.incrementAndGet();
        original = cleaned;
        screen.forceSourceText(cleaned);
        enqueueTranslation(cleaned, gen);
    }

    private void scheduleTranslation(String cleaned, long delayMs) {
        cancelPendingEdit();
        int gen = translationGen.incrementAndGet();
        pendingEditTranslate = () -> {
            if (isDestroyed() || translationGen.get() != gen) return;
            enqueueTranslation(cleaned, gen);
        };
        mainHandler.postDelayed(pendingEditTranslate, delayMs);
    }

    private void enqueueTranslation(String cleaned, int gen) {
        stopPlayback();
        busy = true;
        errorState = false;
        permissionBlocked = false;
        detail = "";
        status = models.isTranslationLoaded() ? "Traduzindo…" : "Preparando tradutor…";
        render();
        String activeSource = source();
        String activeTarget = target();
        worker.execute(() -> {
            if (translationGen.get() != gen) return;
            try {
                runProgressiveTranslation(cleaned, activeSource, activeTarget, gen);
            } catch (Exception | LinkageError error) {
                if (translationGen.get() == gen) {
                    fail("Não consegui traduzir.", error);
                }
            }
        });
    }

    private void runProgressiveTranslation(String text, String activeSource, String activeTarget, int gen) throws Exception {
        if (translationGen.get() != gen) return;
        long started = System.nanoTime();
        boolean firstLoad = !models.isTranslationLoaded();
        if (firstLoad) {
            runOnUiThread(() -> {
                if (isDestroyed() || translationGen.get() != gen) return;
                status = "Preparando tradutor…";
                render();
            });
        }
        boolean[] flagged = {false};
        String result = models.translateProgressive(
            text, activeSource, activeTarget,
            true,
            () -> translationGen.get() != gen,
            partial -> runOnUiThread(() -> {
                if (isDestroyed() || translationGen.get() != gen) return;
                if (!partial.isBlank()) {
                    translated = partial;
                    status = "Traduzindo…";
                    errorState = false;
                    render();
                }
            }),
            review -> flagged[0] = review
        );
        if (translationGen.get() != gen) return;
        Log.d(TAG, "Tradução ms=" + (System.nanoTime() - started) / 1_000_000L + " review=" + flagged[0]);
        if (result.isBlank()) {
            postResult("Não consegui traduzir. Tente editar o texto.", "", true, false, text, "");
        } else {
            runOnUiThread(() -> {
                if (isDestroyed() || translationGen.get() != gen) return;
                microphone = null;
                busy = false;
                recording = false;
                translated = result;
                reviewNeeded = flagged[0];
                status = "";
                detail = "";
                errorState = false;
                permissionBlocked = false;
                render();
            });
        }
    }

    @Override public void speakSource(String text) {
        String cleaned = text == null ? "" : text.trim();
        if (recording || cleaned.isEmpty()) return;
        original = cleaned;
        speakText(cleaned, source(), "source");
    }

    @Override public void speakTarget() {
        if (recording || translated.isBlank()) return;
        speakText(translated, target(), "target");
    }

    @Override public void stopSpeaking() {
        stopPlayback();
        status = "";
        detail = "";
        errorState = false;
        render();
    }

    private void speakText(String text, String language, String role) {
        stopPlayback();
        int gen = speechGen.get();
        List<String> chunks = LocalTranslator.speechChunks(text);
        if (chunks.isEmpty()) return;
        audioPlayer.resetCancel();
        busy = true;
        speakingRole = role;
        errorState = false;
        permissionBlocked = false;
        status = "Preparando áudio…";
        detail = "";
        render();
        worker.execute(() -> {
            if (audioPlayer.isCancelled() || gen != speechGen.get()) return;
            BlockingQueue<float[]> queue = new ArrayBlockingQueue<>(2);
            boolean startedPlayback = false;
            try {
                long started = System.nanoTime();
                GeneratedAudio first = models.speak(chunks.get(0), language, 1.0f);
                if (audioPlayer.isCancelled() || gen != speechGen.get()) {
                    postResult("", "", false, false, original, translated);
                    return;
                }
                float[] firstSamples = first.getSamples();
                int sampleRate = first.getSampleRate();
                if (firstSamples == null || firstSamples.length == 0 || sampleRate <= 0) {
                    throw new IOException("Áudio vazio");
                }
                Log.d(TAG, "TTS first ms=" + (System.nanoTime() - started) / 1_000_000L
                    + " chunks=" + chunks.size());
                startedPlayback = true;
                Thread playThread = new Thread(() -> {
                    try {
                        audioPlayer.playStream(firstSamples, sampleRate, queue, () -> runOnUiThread(() -> {
                            if (isDestroyed() || audioPlayer.isCancelled() || gen != speechGen.get()) return;
                            busy = false;
                            status = "";
                            detail = "";
                            errorState = false;
                            render();
                        }));
                    } finally {
                        runOnUiThread(() -> {
                            if (isDestroyed() || gen != speechGen.get()) return;
                            if (role.equals(speakingRole)) {
                                speakingRole = null;
                                busy = false;
                                render();
                            }
                        });
                    }
                }, "tradutor-audio");
                playThread.start();

                for (int i = 1; i < chunks.size(); i++) {
                    if (audioPlayer.isCancelled() || gen != speechGen.get()) break;
                    GeneratedAudio next = models.speak(chunks.get(i), language, 1.0f);
                    if (audioPlayer.isCancelled() || gen != speechGen.get()) break;
                    float[] samples = next.getSamples();
                    if (samples != null && samples.length > 0) {
                        while (!audioPlayer.isCancelled() && gen == speechGen.get()) {
                            if (queue.offer(samples, 50, TimeUnit.MILLISECONDS)) break;
                        }
                    }
                }
            } catch (Exception | LinkageError error) {
                if (gen == speechGen.get()) {
                    fail("Não consegui reproduzir o áudio.", error);
                }
            } finally {
                if (startedPlayback) {
                    while (!queue.offer(AudioPlayer.END_OF_STREAM)) {
                        if (audioPlayer.isCancelled() || gen != speechGen.get()) {
                            queue.clear();
                            queue.offer(AudioPlayer.END_OF_STREAM);
                            break;
                        }
                        try {
                            Thread.sleep(20);
                        } catch (InterruptedException ignored) {
                            Thread.currentThread().interrupt();
                            break;
                        }
                    }
                }
            }
        });
    }

    private void cancelPendingEdit() {
        if (pendingEditTranslate != null) {
            mainHandler.removeCallbacks(pendingEditTranslate);
            pendingEditTranslate = null;
        }
    }

    private void begin(String message, boolean clearTexts) {
        busy = true;
        errorState = false;
        permissionBlocked = false;
        detail = "";
        if (clearTexts) {
            original = "";
            translated = "";
            reviewNeeded = false;
            screen.forceSourceText("");
        }
        status = message;
        render();
    }

    private void postResult(String message, String errorInfo, boolean isError, boolean needsPermission,
                            String recognized, String translation) {
        runOnUiThread(() -> {
            if (isDestroyed()) return;
            microphone = null;
            photoOperation = false;
            transcribing = false;
            busy = false;
            recording = false;
            speakingRole = null;
            original = recognized;
            translated = translation;
            reviewNeeded = false;
            status = message;
            detail = errorInfo;
            errorState = isError;
            permissionBlocked = needsPermission;
            render();
        });
    }

    private void fail(String message, Throwable error) {
        Log.e(TAG, message, error);
        postResult(message, "", true, false, original, translated);
    }

    private void render() {
        screen.render(busy, recording, speakingRole, status, detail, errorState, permissionBlocked,
            original, translated, reviewNeeded);
    }

    private String source() { return fromPortuguese ? "pt" : foreign; }
    private String target() { return fromPortuguese ? foreign : "pt"; }

    private void releasePhotos() {
        photoText = "";
        screen.hidePhoto();
        if (displayedPhoto != null && displayedPhoto != rawOcrBitmap) {
            displayedPhoto.recycle();
        }
        displayedPhoto = null;
        if (rawOcrBitmap != null) {
            rawOcrBitmap.recycle();
            rawOcrBitmap = null;
        }
        enhancedActive = false;
    }

    private void stopPlayback() {
        speechGen.incrementAndGet();
        audioPlayer.stop();
        speakingRole = null;
    }

    @Override public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (level == TRIM_MEMORY_RUNNING_CRITICAL || level >= TRIM_MEMORY_BACKGROUND) {
            boolean includeTranslator = level >= TRIM_MEMORY_COMPLETE;
            worker.execute(() -> {
                if (!busy && !recording && !photoOperation) {
                    models.releaseIdleForMemoryPressure(includeTranslator);
                }
            });
        }
    }

    @Override protected void onStop() {
        if (microphone != null) microphone.finish();
        if (camera != null && !takingPhoto) closeCamera();
        if (speakingRole != null) {
            stopPlayback();
            status = "";
            render();
        }
        super.onStop();
    }

    @Override protected void onDestroy() {
        cancelPendingEdit();
        translationGen.incrementAndGet();
        detachCamera();
        releasePhotos();
        audioPlayer.stop();
        worker.execute(() -> {
            if (ocr != null) ocr.close();
            try {
                models.close();
            } catch (Exception error) {
                Log.e(TAG, "Erro ao liberar os modelos", error);
            }
        });
        worker.shutdown();
        super.onDestroy();
    }
}
