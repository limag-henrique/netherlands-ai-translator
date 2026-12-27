package br.com.tradutor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import org.junit.Test;

public final class AudioChunksTest {
    @Test public void preservesAudioBeyondTheFormerRecordingLimit() throws Exception {
        var segments = new ArrayList<float[]>();
        var chunks = new AudioChunks(segments::add);
        for (int i = 0; i < 75 * AudioChunks.RATE; i++) {
            chunks.add(i == 75 * AudioChunks.RATE - 1 ? 0.75f : 0.25f);
        }
        chunks.finish();
        assertTrue(segments.size() >= 4);
        assertEquals(0.25f, segments.get(0)[0], 0f);
        float[] last = segments.get(segments.size() - 1);
        assertEquals(0.75f, last[last.length - 1], 0f);
        assertTrue(segments.stream().allMatch(part -> part.length <= 22 * AudioChunks.RATE));
    }

    @Test public void joinsSpeechWithoutDuplicatingTheOverlap() {
        StringBuilder text = new StringBuilder("A gente vai de trem");
        AudioChunks.appendTranscript(text, "Vai de trem, de ônibus.");
        assertEquals("A gente vai de trem, de ônibus.", text.toString());
    }
}
