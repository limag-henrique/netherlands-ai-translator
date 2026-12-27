package br.com.tradutor;

import java.util.Arrays;
import java.util.Locale;
import java.util.regex.Pattern;

final class AudioChunks {
    static final int RATE = 16_000;
    private static final int WINDOW = 22 * RATE;
    private static final int OVERLAP = RATE * 3 / 4;
    private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{N}]+");

    interface Decoder { void decode(float[] samples) throws Exception; }

    private final float[] samples = new float[WINDOW];
    private final Decoder decoder;
    private int length;
    private boolean carriedOverlap;

    AudioChunks(Decoder decoder) { this.decoder = decoder; }

    void add(float value) throws Exception {
        samples[length++] = value;
        if (length < WINDOW) return;
        int cut = pause();
        decoder.decode(Arrays.copyOf(samples, cut));
        int start = cut - OVERLAP;
        length -= start;
        System.arraycopy(samples, start, samples, 0, length);
        carriedOverlap = true;
    }

    void finish() throws Exception {
        if (length > (carriedOverlap ? OVERLAP : 0)) decoder.decode(Arrays.copyOf(samples, length));
    }

    private int pause() {
        int window = RATE / 4;
        int cut = WINDOW - RATE / 2;
        double lowest = Double.POSITIVE_INFINITY;
        for (int end = cut; end >= WINDOW - RATE * 4; end -= RATE / 10) {
            double energy = 0;
            for (int i = end - window; i < end; i++) energy += samples[i] * samples[i];
            if (energy < lowest * 0.85) {
                lowest = energy;
                cut = end - window / 2;
            }
        }
        return cut;
    }

    static void appendTranscript(StringBuilder text, String part) {
        String next = part.strip();
        if (next.isEmpty()) return;
        if (text.length() == 0) {
            text.append(next);
            return;
        }
        String previous = text.substring(Math.max(0, text.length() - 180));
        var end = WORD.matcher(previous.toLowerCase(Locale.ROOT));
        var start = WORD.matcher(next);
        var tail = new java.util.ArrayList<String>();
        while (end.find()) tail.add(end.group());
        var head = new java.util.ArrayList<String>();
        var positions = new java.util.ArrayList<Integer>();
        while (head.size() < 8 && start.find()) {
            head.add(start.group().toLowerCase(Locale.ROOT));
            positions.add(start.end());
        }
        for (int count = Math.min(head.size(), tail.size()); count >= 2; count--) {
            if (tail.subList(tail.size() - count, tail.size()).equals(head.subList(0, count))) {
                next = next.substring(positions.get(count - 1)).stripLeading();
                break;
            }
        }
        if (next.isEmpty()) return;
        if (Character.isLetterOrDigit(next.codePointAt(0))) text.append(' ');
        text.append(next);
    }
}
