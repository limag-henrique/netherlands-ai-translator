package br.com.tradutor;

import android.graphics.Bitmap;

final class ImageEnhancer {
    private ImageEnhancer() {}

    static Bitmap enhanceForOcr(Bitmap source) {
        int width = source.getWidth();
        int height = source.getHeight();
        int total = width * height;
        int[] pixels = new int[total];
        source.getPixels(pixels, 0, width, 0, 0, width, height);

        int[] hist = new int[256];
        int step = Math.max(1, total / 80_000);
        int sampled = 0;
        for (int i = 0; i < total; i += step) {
            int c = pixels[i];
            int r = (c >> 16) & 0xff;
            int g = (c >> 8) & 0xff;
            int b = c & 0xff;
            int lum = (77 * r + 150 * g + 29 * b) >> 8;
            hist[lum]++;
            sampled++;
        }

        int lowCut = Math.max(1, (int) (sampled * 0.02));
        int highCut = Math.max(1, (int) (sampled * 0.98));
        int acc = 0;
        int lo = 0;
        int hi = 255;
        int median = 128;
        int midCut = sampled / 2;
        boolean foundLo = false;
        boolean foundMid = false;
        for (int v = 0; v < 256; v++) {
            acc += hist[v];
            if (!foundLo && acc >= lowCut) { lo = v; foundLo = true; }
            if (!foundMid && acc >= midCut) { median = v; foundMid = true; }
            if (acc >= highCut) { hi = v; break; }
        }
        int span = Math.max(32, hi - lo);
        double gamma = median < 95 ? 0.78 : (median > 195 ? 1.15 : 1.0);
        int[] lut = new int[256];
        for (int v = 0; v < 256; v++) {
            double norm = Math.max(0.0, Math.min(1.0, (double) (v - lo) / span));
            norm = Math.pow(norm, gamma);
            // Slight S-curve for sharper printed lettering against glare or shadows
            norm = norm * norm * (3.0 - 2.0 * norm);
            int out = (int) Math.round(norm * 255.0);
            lut[v] = Math.max(0, Math.min(255, out));
        }

        for (int i = 0; i < total; i++) {
            int c = pixels[i];
            int r = (c >> 16) & 0xff;
            int g = (c >> 8) & 0xff;
            int b = c & 0xff;
            int lum = (77 * r + 150 * g + 29 * b) >> 8;
            int e = lut[lum];
            // Keep subtle tint (70% luminance boost + 30% original color) for readable sign display
            int outR = Math.max(0, Math.min(255, (e * 7 + lut[r] * 3) / 10));
            int outG = Math.max(0, Math.min(255, (e * 7 + lut[g] * 3) / 10));
            int outB = Math.max(0, Math.min(255, (e * 7 + lut[b] * 3) / 10));
            pixels[i] = 0xff000000 | (outR << 16) | (outG << 8) | outB;
        }

        // Lightweight luminance unsharp pass to crisp up small or slightly blurred lettering
        int[] sharpened = new int[total];
        System.arraycopy(pixels, 0, sharpened, 0, total);
        for (int y = 1; y < height - 1; y++) {
            int row = y * width;
            for (int x = 1; x < width - 1; x++) {
                int idx = row + x;
                int c = pixels[idx];
                int r = (c >> 16) & 0xff;
                int g = (c >> 8) & 0xff;
                int b = c & 0xff;
                int lCenter = (77 * r + 150 * g + 29 * b) >> 8;
                int lUp = luma(pixels[idx - width]);
                int lDown = luma(pixels[idx + width]);
                int lLeft = luma(pixels[idx - 1]);
                int lRight = luma(pixels[idx + 1]);
                int boost = (lCenter * 4 - lUp - lDown - lLeft - lRight) / 6;
                int outR = Math.max(0, Math.min(255, r + boost));
                int outG = Math.max(0, Math.min(255, g + boost));
                int outB = Math.max(0, Math.min(255, b + boost));
                sharpened[idx] = 0xff000000 | (outR << 16) | (outG << 8) | outB;
            }
        }

        Bitmap enhanced = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        enhanced.setPixels(sharpened, 0, width, 0, 0, width, height);
        return enhanced;
    }

    private static int luma(int argb) {
        return (77 * ((argb >> 16) & 0xff) + 150 * ((argb >> 8) & 0xff) + 29 * (argb & 0xff)) >> 8;
    }
}
