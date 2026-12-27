package br.com.tradutor;

import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.net.Uri;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;
import java.io.File;
import java.io.FileOutputStream;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class OfflineModelsTest {
    @Test
    public void photoShowsTranslationInTheSeparateResultAutomatically() throws Exception {
        var instrumentation = InstrumentationRegistry.getInstrumentation();
        Context app = instrumentation.getTargetContext();
        File photo = File.createTempFile("placa-teste-", ".png", app.getCacheDir());
        Bitmap sign = signBitmap();
        try (var stream = new FileOutputStream(photo)) {
            assertTrue(sign.compress(Bitmap.CompressFormat.PNG, 100, stream));
        } finally {
            sign.recycle();
        }
        MainActivity screen = (MainActivity) instrumentation.startActivitySync(
            new Intent(app, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        try {
            instrumentation.runOnMainSync(() -> screen.onActivityResult(3,
                android.app.Activity.RESULT_OK, new Intent().setData(Uri.fromFile(photo))));
            long deadline = SystemClock.uptimeMillis() + 45_000;
            var translated = new java.util.concurrent.atomic.AtomicBoolean();
            while (SystemClock.uptimeMillis() < deadline && !translated.get()) {
                instrumentation.runOnMainSync(() -> translated.set(hasTranslatedResult(screen.getWindow().getDecorView())));
                if (!translated.get()) SystemClock.sleep(250);
            }
            assertTrue("A foto deve preencher o resultado separado sem confirmação", translated.get());
        } finally {
            instrumentation.runOnMainSync(screen::finish);
            photo.delete();
        }
    }

    private static boolean hasTranslatedResult(View view) {
        if (view instanceof TextView result && result.isShown()) {
            String text = result.getText().toString().toLowerCase(java.util.Locale.ROOT);
            if (text.contains("plataforma 4") && text.contains("acesso proibido")) return true;
        }
        if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                if (hasTranslatedResult(group.getChildAt(i))) return true;
            }
        }
        return false;
    }

    @Test
    public void readsSignAndTranslatesBundledSpeech() throws Exception {
        Context app = InstrumentationRegistry.getInstrumentation().getTargetContext();
        Bitmap sign = signBitmap();

        try (var ocr = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
             var models = new OfflineModels(app.getAssets(), app.getFilesDir())) {
            long t0 = System.nanoTime();
            String read = Tasks.await(ocr.process(InputImage.fromBitmap(sign, 0)), 30, TimeUnit.SECONDS).getText();
            long ocrMs = (System.nanoTime() - t0) / 1_000_000L;
            assertTrue(read, read.contains("SPOOR 4") && read.contains("GEEN TOEGANG"));
            t0 = System.nanoTime();
            String signTranslation = models.translate(read, "nl", "pt");
            long signTrMs = (System.nanoTime() - t0) / 1_000_000L;
            org.junit.Assert.assertEquals("Plataforma 4\nAcesso proibido", signTranslation);
            android.util.Log.i("TradutorTest", "OCR_MS=" + ocrMs + " SIGN_TR_MS=" + signTrMs + " => " + signTranslation);

            t0 = System.nanoTime();
            var dutch = models.speak("Waar is de uitgang?", "nl", 1.0f);
            long ttsNlMs = (System.nanoTime() - t0) / 1_000_000L;
            float[] recorded = resample(dutch.getSamples(), dutch.getSampleRate());
            t0 = System.nanoTime();
            String recognized = models.recognize(recorded, "nl");
            long asrNlMs = (System.nanoTime() - t0) / 1_000_000L;
            assertTrue(recognized, recognized.toLowerCase(java.util.Locale.ROOT).contains("uitgang"));
            t0 = System.nanoTime();
            String portuguese = models.translate(recognized, "nl", "pt");
            long trNlMs = (System.nanoTime() - t0) / 1_000_000L;
            assertTrue(portuguese, portuguese.toLowerCase(java.util.Locale.ROOT).contains("saída"));
            android.util.Log.i("TradutorTest", "TTS_NL_MS=" + ttsNlMs + " ASR_NL_MS=" + asrNlMs
                + " TR_NL_MS=" + trNlMs + " => " + recognized + " -> " + portuguese);

            for (var voice : Map.of("pt", "Onde fica a saída?", "en", "Where is the exit?",
                "fr", "Où est la sortie ?", "de", "Wo ist der Ausgang?").entrySet()) {
                t0 = System.nanoTime();
                var speech = models.speak(voice.getValue(), voice.getKey(), 1.0f);
                long vMs = (System.nanoTime() - t0) / 1_000_000L;
                assertTrue(voice.getKey(), speech.getSampleRate() > 0 && speech.getSamples().length > 0);
                android.util.Log.i("TradutorTest", "TTS_" + voice.getKey().toUpperCase(java.util.Locale.ROOT) + "_MS=" + vMs);
            }
        } finally {
            sign.recycle();
        }
    }

    private static Bitmap signBitmap() {
        Bitmap sign = Bitmap.createBitmap(960, 360, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(sign);
        canvas.drawColor(Color.WHITE);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(Color.BLACK);
        paint.setTextSize(88);
        canvas.drawText("SPOOR", 80, 140, paint);
        canvas.drawText("4", 470, 140, paint);
        canvas.drawText("GEEN TOEGANG", 80, 270, paint);
        return sign;
    }

    private static float[] resample(float[] samples, int rate) {
        float[] output = new float[samples.length * Microphone.SAMPLE_RATE / rate];
        for (int i = 0; i < output.length; i++) {
            double index = (double) i * rate / Microphone.SAMPLE_RATE;
            int left = (int) index;
            int right = Math.min(left + 1, samples.length - 1);
            output[i] = (float) (samples[left] + (samples[right] - samples[left]) * (index - left));
        }
        return output;
    }
}
