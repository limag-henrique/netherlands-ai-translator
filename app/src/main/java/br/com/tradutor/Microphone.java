package br.com.tradutor;

import android.annotation.SuppressLint;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.Arrays;

final class Microphone {
    static final int SAMPLE_RATE = AudioChunks.RATE;
    private volatile boolean stop;

    interface Progress {
        void update(float level, int elapsedSeconds);
    }

    void finish() {
        stop = true;
    }

    @SuppressLint("MissingPermission")
    void capture(File destination, Progress progress) throws IOException {
        int size = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
        if (size <= 0) throw new IOException("O microfone está indisponível.");
        AudioRecord record = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(size, SAMPLE_RATE / 2));
        try (var output = new BufferedOutputStream(new FileOutputStream(destination))) {
            if (record.getState() != AudioRecord.STATE_INITIALIZED) throw new IOException("O microfone está indisponível.");
            record.startRecording();
            short[] block = new short[SAMPLE_RATE / 10];
            byte[] pcm = new byte[2 * block.length];
            long count = 0;
            while (!stop) {
                int read = record.read(block, 0, block.length);
                if (read < 0) throw new IOException("A gravação foi interrompida.");
                double energy = 0;
                for (int i = 0; i < read; i++) {
                    short value = block[i];
                    pcm[2 * i] = (byte) value;
                    pcm[2 * i + 1] = (byte) (value >> 8);
                    float sample = value / 32768f;
                    energy += sample * sample;
                }
                output.write(pcm, 0, read * 2);
                count += read;
                if (read > 0) progress.update(Math.min(1f, 8f * (float) Math.sqrt(energy / read)), (int) (count / SAMPLE_RATE));
            }
        } finally {
            record.release();
        }
    }

    static float[] preprocess(float[] samples, int sampleRate) {
        if (samples.length == 0) return samples;
        // 1-pole high-pass (~65 Hz) to attenuate wind and station rumble while keeping male voice fundamentals
        float rc = (float) (1.0 / (2.0 * Math.PI * 65.0));
        float dt = 1f / sampleRate;
        float alpha = rc / (rc + dt);
        float[] filtered = new float[samples.length];
        float prevX = 0f;
        float prevY = 0f;
        for (int i = 0; i < samples.length; i++) {
            float x = samples[i];
            float y = alpha * (prevY + x - prevX);
            prevX = x;
            prevY = y;
            filtered[i] = y;
        }

        // Trim leading/trailing silence (20ms frames, keep 250ms margin)
        int frame = Math.max(1, sampleRate / 50);
        int numFrames = (filtered.length + frame - 1) / frame;
        float[] energies = new float[numFrames];
        float peakEnergy = 0f;
        for (int f = 0; f < numFrames; f++) {
            int start = f * frame;
            int end = Math.min(filtered.length, start + frame);
            double sum = 0;
            for (int i = start; i < end; i++) sum += filtered[i] * filtered[i];
            float rms = (float) Math.sqrt(sum / Math.max(1, end - start));
            energies[f] = rms;
            if (rms > peakEnergy) peakEnergy = rms;
        }
        float threshold = Math.max(0.005f, peakEnergy * 0.025f);
        int first = -1;
        int last = -1;
        for (int f = 0; f < numFrames; f++) {
            if (energies[f] >= threshold) {
                if (first < 0) first = f;
                last = f;
            }
        }
        int pad = Math.round(0.35f * sampleRate);
        int startIdx = first >= 0 ? Math.max(0, first * frame - pad) : 0;
        int endIdx = last >= 0 ? Math.min(filtered.length, (last + 1) * frame + pad) : filtered.length;
        float[] trimmed = (startIdx > 0 || endIdx < filtered.length)
            ? Arrays.copyOfRange(filtered, startIdx, endIdx)
            : filtered;

        // Gentle peak normalization (max 4x boost toward 0.85 peak)
        float peak = 0f;
        for (float v : trimmed) {
            float abs = Math.abs(v);
            if (abs > peak) peak = abs;
        }
        if (peak > 0.01f) {
            float gain = Math.min(4f, 0.85f / peak);
            for (int i = 0; i < trimmed.length; i++) {
                float scaled = trimmed[i] * gain;
                trimmed[i] = Math.max(-0.98f, Math.min(0.98f, scaled));
            }
        }
        return trimmed;
    }
}
