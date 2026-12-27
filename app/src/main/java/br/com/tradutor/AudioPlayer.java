package br.com.tradutor;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

final class AudioPlayer {
    static final float[] END_OF_STREAM = new float[0];
    private AudioTrack track;
    private final AtomicBoolean cancelled = new AtomicBoolean();

    synchronized void stop() {
        cancelled.set(true);
        if (track != null) {
            try {
                track.pause();
                track.flush();
                track.stop();
            } catch (IllegalStateException ignored) {
            }
        }
    }

    void resetCancel() {
        cancelled.set(false);
    }

    boolean isCancelled() {
        return cancelled.get();
    }

    void playStream(float[] firstSamples, int sampleRate, BlockingQueue<float[]> remaining, Runnable onStarted) {
        if (cancelled.get() || firstSamples == null || firstSamples.length == 0 || sampleRate <= 0) return;
        AudioTrack local = openTrack(sampleRate);
        if (local == null) return;
        try {
            local.play();
            if (onStarted != null && !cancelled.get()) onStarted.run();
            writeSamples(local, firstSamples);
            if (remaining != null) {
                int pauseSamples = Math.round(sampleRate * 0.14f);
                float[] pause = new float[pauseSamples];
                while (!cancelled.get()) {
                    float[] next;
                    try {
                        next = remaining.poll(50, TimeUnit.MILLISECONDS);
                    } catch (InterruptedException ignored) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                    if (next == null) continue;
                    if (next == END_OF_STREAM) break;
                    if (next.length > 0) {
                        writeSamples(local, pause);
                        writeSamples(local, next);
                    }
                }
            }
            if (!cancelled.get()) {
                long waitMs = Math.min(300L, Math.max(80L, (long) (1000L * 2048 / sampleRate)));
                try {
                    Thread.sleep(waitMs);
                } catch (InterruptedException ignored) {
                    Thread.currentThread().interrupt();
                }
            }
        } finally {
            closeTrack(local);
        }
    }

    void playBlocking(float[] samples, int sampleRate, Runnable onStarted) {
        playStream(samples, sampleRate, null, onStarted);
    }

    private AudioTrack openTrack(int sampleRate) {
        int minBytes = AudioTrack.getMinBufferSize(
            sampleRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_FLOAT);
        int bufferBytes = Math.max(minBytes, sampleRate * 4 / 5); // ~200ms buffer
        synchronized (this) {
            if (cancelled.get()) return null;
            AudioTrack local = new AudioTrack.Builder()
                .setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build())
                .setAudioFormat(new AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build())
                .setBufferSizeInBytes(bufferBytes)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build();
            track = local;
            return local;
        }
    }

    private void writeSamples(AudioTrack local, float[] samples) {
        int offset = 0;
        int chunk = 2048;
        while (!cancelled.get() && offset < samples.length) {
            int len = Math.min(chunk, samples.length - offset);
            int written = local.write(samples, offset, len, AudioTrack.WRITE_BLOCKING);
            if (written <= 0) break;
            offset += written;
        }
    }

    private void closeTrack(AudioTrack local) {
        synchronized (this) {
            if (track == local) {
                track = null;
            }
        }
        try {
            local.stop();
        } catch (IllegalStateException ignored) {
        }
        local.release();
    }
}
