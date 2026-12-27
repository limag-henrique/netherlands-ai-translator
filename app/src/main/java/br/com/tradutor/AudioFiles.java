package br.com.tradutor;

import android.content.Context;
import android.media.AudioFormat;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;
import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

final class AudioFiles {
    private AudioFiles() {}

    static void readRecording(File file, AudioChunks sink) throws Exception {
        try (var input = new BufferedInputStream(new FileInputStream(file))) {
            int low;
            while ((low = input.read()) != -1) {
                int high = input.read();
                if (high < 0) throw new IOException("Gravação incompleta.");
                sink.add((short) ((high << 8) | low) / 32768f);
            }
        }
        sink.finish();
    }

    static void readFile(Context context, Uri uri, AudioChunks sink) throws Exception {
        MediaExtractor extractor = new MediaExtractor();
        MediaCodec codec = null;
        try {
            extractor.setDataSource(context, uri, null);
            for (int track = 0; track < extractor.getTrackCount(); track++) {
                MediaFormat format = extractor.getTrackFormat(track);
                String type = format.getString(MediaFormat.KEY_MIME);
                if (type == null || !type.startsWith("audio/")) continue;
                extractor.selectTrack(track);
                codec = MediaCodec.createDecoderByType(type);
                codec.configure(format, null, null, 0);
                codec.start();
                decode(extractor, codec, sink);
                sink.finish();
                return;
            }
            throw new IOException("O arquivo não contém áudio.");
        } finally {
            if (codec != null) codec.release();
            extractor.release();
        }
    }

    private static void decode(MediaExtractor parser, MediaCodec codec, AudioChunks sink) throws Exception {
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        Pcm pcm = null;
        boolean inputDone = false;
        while (true) {
            if (!inputDone) {
                int index = codec.dequeueInputBuffer(10_000);
                if (index >= 0) {
                    ByteBuffer input = codec.getInputBuffer(index);
                    int size = parser.readSampleData(input, 0);
                    if (size < 0) {
                        codec.queueInputBuffer(index, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                        inputDone = true;
                    } else {
                        codec.queueInputBuffer(index, 0, size, parser.getSampleTime(), 0);
                        parser.advance();
                    }
                }
            }
            int index = codec.dequeueOutputBuffer(info, 10_000);
            if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) pcm = new Pcm(codec.getOutputFormat());
            if (index < 0) continue;
            try {
                if (info.size > 0 && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                    if (pcm == null) pcm = new Pcm(codec.getOutputFormat());
                    ByteBuffer output = codec.getOutputBuffer(index).order(ByteOrder.nativeOrder());
                    output.limit(info.offset + info.size);
                    output.position(info.offset);
                    pcm.read(output, sink);
                }
            } finally {
                codec.releaseOutputBuffer(index, false);
            }
            if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) return;
        }
    }

    private static final class Pcm {
        private final int channels;
        private final boolean floating;
        private final double step;
        private long frame;
        private double next;
        private float previous;

        Pcm(MediaFormat format) throws IOException {
            channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
            int rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE);
            int encoding = format.getInteger(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT);
            floating = encoding == AudioFormat.ENCODING_PCM_FLOAT;
            if (channels <= 0 || rate <= 0 || (!floating && encoding != AudioFormat.ENCODING_PCM_16BIT)) {
                throw new IOException("Formato de áudio incompatível.");
            }
            step = (double) rate / AudioChunks.RATE;
        }

        void read(ByteBuffer data, AudioChunks sink) throws Exception {
            int bytesPerFrame = channels * (floating ? Float.BYTES : Short.BYTES);
            while (data.remaining() >= bytesPerFrame) {
                float value = 0;
                for (int i = 0; i < channels; i++) value += floating ? data.getFloat() : data.getShort() / 32768f;
                value /= channels;
                while (next <= frame) {
                    double weight = next - frame + 1;
                    sink.add((float) (previous + (value - previous) * weight));
                    next += step;
                }
                previous = value;
                frame++;
            }
        }
    }
}
